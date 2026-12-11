package pe.saniape.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pe.saniape.app.actualizacion.ActualizadorFlexible
import pe.saniape.app.push.SaniaFcmService
import pe.saniape.app.ui.CitaPendienteDeAbrir

class MainActivity : ComponentActivity() {

    // LA ACTUALIZACIÓN QUE SE BAJA SOLA (Jonathan, 2026-09-11): Play la
    // descarga en segundo plano y recién con el APK listo se ofrece
    // "Instalar", sin salir de Sania. Ver ActualizadorFlexible.
    private var actualizacionDescargando by mutableStateOf(false)
    private var actualizacionLista by mutableStateOf(false)
    private lateinit var actualizador: ActualizadorFlexible

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sania está escrita en español y sus clínicas son peruanas. Sin esto, los
        // diálogos NATIVOS de Android (calendario, selector de hora) salen en el
        // idioma del teléfono: en un celular en inglés el paciente veía
        // "Select date" dentro de una app en español.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getSystemService(LocaleManager::class.java)
                ?.applicationLocales = LocaleList.forLanguageTags("es")
        }
        // La app pudo arrancar porque el paciente tocó un recordatorio de cita.
        CitaPendienteDeAbrir.pedir(
            intent?.getStringExtra(SaniaFcmService.EXTRA_CITA),
            intent?.getStringExtra(SaniaFcmService.EXTRA_CITA_FECHA),
        )
        abrirConversacionSiToca(intent)
        // 🕘 La app pudo abrirse al escanear el QR de asistencia de la recepción.
        pe.saniape.app.ui.QrAsistenciaPendiente.pedir(intent?.dataString)
        enableEdgeToEdge()
        // En onCreate y no después: el launcher interno del flujo de Play se
        // registra al construir, y eso tiene que pasar antes de RESUMED.
        actualizador = ActualizadorFlexible(this) { descargando, lista ->
            actualizacionDescargando = descargando
            actualizacionLista = lista
        }
        actualizador.arrancar()
        // Reseña en Play Store: la ventana la dibuja Play (y decide si la muestra).
        // En un APK instalado a mano no aparece nada; nunca rompe.
        pe.saniape.app.data.ResenaTienda.lanzador = {
            val resenas = com.google.android.play.core.review.ReviewManagerFactory.create(this)
            resenas.requestReviewFlow().addOnCompleteListener { pedido ->
                if (pedido.isSuccessful && !isFinishing && !isDestroyed) resenas.launchReviewFlow(this, pedido.result)
            }
        }
        setContent {
            App(
                actualizacionDescargando = actualizacionDescargando,
                actualizacionLista = actualizacionLista,
                alInstalarActualizacion = { actualizador.instalar() },
            )
        }
    }

    /** Con la app ya abierta, tocar la notificación llega por aquí, no por onCreate. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        CitaPendienteDeAbrir.pedir(
            intent.getStringExtra(SaniaFcmService.EXTRA_CITA),
            intent.getStringExtra(SaniaFcmService.EXTRA_CITA_FECHA),
        )
        abrirConversacionSiToca(intent)
        pe.saniape.app.ui.QrAsistenciaPendiente.pedir(intent.dataString)
    }

    /**
     * El aviso de «un paciente pide hablar con alguien» trae la conversación
     * (`/mensajes?lead=…`): se abre en la web, donde vive la bandeja de Sani. El
     * extra se consume para que girar la pantalla o volver no la reabra.
     */
    private fun abrirConversacionSiToca(intent: Intent?) {
        val ruta = intent?.getStringExtra(SaniaFcmService.EXTRA_URL) ?: return
        intent.removeExtra(SaniaFcmService.EXTRA_URL)
        // «Tu campaña … corre en Meta» (01/12/2026): Campañas es nativa, se abre en la app.
        if (pe.saniape.app.ui.CampaniaMetaPendiente.idDeUrl(ruta) != null) {
            pe.saniape.app.ui.CampaniaMetaPendiente.pedirDesdeUrl(ruta)
            return
        }
        if (!SaniaFcmService.esUrlConversacion(ruta)) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("${pe.saniape.app.data.Supabase.SITE_URL}$ruta"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /**
     * Volver al frente refresca los datos de las pantallas.
     *
     * Sin esto, `LaunchedEffect(Unit)` solo corría al montar: se agendaba una
     * cita, llegaba el aviso al celular, se abría la app… y la agenda seguía
     * mostrando lo de antes hasta refrescar a mano.
     */
    override fun onResume() {
        super.onResume()
        pe.saniape.app.ui.Reanudacion.volvioAlFrente()
        // "Quitar animaciones" del sistema (escala en 0): los tutoriales no rebotan ni pulsan.
        pe.saniape.app.tutoriales.Movimiento.reducido = runCatching {
            android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
        // La descarga pudo terminar con la app en segundo plano: se pregunta
        // de nuevo para no dejar una actualización lista sin ofrecer.
        if (::actualizador.isInitialized) actualizador.alVolverAPrimerPlano()
    }

    /** Sin la app a la vista se paran los sondeos (bandeja de Sani). */
    override fun onStop() {
        super.onStop()
        pe.saniape.app.ui.Reanudacion.seFueAlFondo()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::actualizador.isInitialized) actualizador.soltar()
    }
}