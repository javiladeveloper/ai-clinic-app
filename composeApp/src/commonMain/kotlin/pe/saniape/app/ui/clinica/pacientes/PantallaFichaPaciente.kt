package pe.saniape.app.ui.clinica.pacientes

import pe.saniape.app.data.staff.zonaDeSede
import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import pe.saniape.app.ui.theme.aparecer
import pe.saniape.app.ui.theme.desaparecer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import pe.saniape.app.ui.theme.tocable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import pe.saniape.app.data.staff.AccionFicha
import pe.saniape.app.ui.componentes.MenuMas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.AvisoRx
import pe.saniape.app.data.staff.AgendaRepo
import pe.saniape.app.data.staff.EspecialidadRef
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.PacienteStaff
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.SesionFicha
import pe.saniape.app.data.staff.TecnicasRepo
import pe.saniape.app.data.staff.TratamientoPaciente
import pe.saniape.app.ui.ManejarAtras
import pe.saniape.app.ui.hora12
import pe.saniape.app.ui.recordarAcciones
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.ui.theme.EstadosColor
import pe.saniape.app.ui.CargandoFicha
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.data.staff.FlujoClinica
import pe.saniape.app.tutoriales.tourAncla
import pe.saniape.app.data.staff.simboloMoneda

/**
 * Petición de subir un archivo: documento suelto o resultado de una solicitud. [tipo] = el tipo de documento elegido (Audiometría…;
 * null = sin tipo); [camara] = «📸 Tomar foto». [intento] distingue dos toques iguales
 * seguidos (si la cámara o el selector se cancelaron, el segundo toque vuelve a abrir).
 */
data class SubidaDoc(
    val categoria: String, val solicitudId: String?, val tratamientoId: String? = null,
    val tipo: String? = null, val camara: Boolean = false,
    val intento: Long = kotlin.random.Random.nextLong(),
)

/** Datos para el modal de completar sesión: la sesión, la anterior (evolución), las técnicas del plan y el tratamiento (para ofrecer agendar la próxima). */
data class CompletarSesionReq(val ses: SesionFicha, val anterior: SesionFicha?, val tecnicasSugeridas: String?, val trat: TratamientoPaciente)

/**
 * Ficha del paciente (staff). Resumen + tratamientos con su progreso. Acciones de
 * sesiones/pagos se agregan en el siguiente paso (reusan endpoints de la web).
 */
@Composable
fun PantallaFichaPaciente(
    ctx: ContextoStaff, pacienteInicial: PacienteStaff, onCerrar: () -> Unit,
    /**
     * Se abre desde la agenda o desde Sesiones tras cerrar una sesión de fisio con
     * "dejarle ejercicios": la ficha arranca en la pestaña 🏠 con esa sesión elegida.
     * null = la ficha de siempre (pestaña Atenciones).
     */
    ejerciciosAlAbrir: pe.saniape.app.ui.clinica.fisio.IndicarEjercicios? = null,
    /**
     * Nutrición (desde la agenda): la ficha arranca en ⚖️ Medidas o 🥗 Plan
     * alimentario, con la cita vinculada y, si se pide, el formulario abierto.
     */
    nutricionAlAbrir: pe.saniape.app.ui.clinica.nutricion.AperturaNutricion? = null,
    /**
     * 📝 Indicaciones para casa (desde la agenda, "📝 Dejar indicaciones"): la
     * ficha arranca en la pestaña 📝 con una hoja nueva, la plantilla que sugirió
     * el servicio y la cita vinculada.
     */
    indicacionesAlAbrir: pe.saniape.app.data.staff.AperturaIndicaciones? = null,
    /**
     * 😁 Ortodoncia (desde la agenda, "😁 Registrar control"): la ficha arranca en
     * la pestaña 😁 con el control vinculado a esa cita (el suyo si ya lo tiene).
     */
    ortodonciaAlAbrir: pe.saniape.app.ui.clinica.ortodoncia.AperturaOrtodoncia? = null,
    /** 🤰 Desde la agenda ("🤰 Embarazo"): la ficha arranca en la pestaña Embarazo. */
    embarazoAlAbrir: Boolean = false,
    /** …con un control prenatal nuevo vinculado a ESA cita. */
    embarazoCitaId: String? = null,
    /** 🧾 Desde Más → Presupuestos pendientes: la ficha arranca en la pestaña 🧾. */
    presupuestosAlAbrir: Boolean = false,
    /**
     * 🧾 "Arma un presupuesto" desde la agenda (tras la valoración / consulta): la
     * pestaña 🧾 abre el editor nuevo UNA vez, vinculado a esa cita.
     */
    presupuestoNuevoCitaId: String? = null,
    presupuestoNuevo: Boolean = false,
    /** 🦶 Desde la agenda ("🦶 Evaluar el pie"): la pestaña del pie con una evaluación nueva vinculada a la cita. */
    pieAlAbrir: pe.saniape.app.ui.clinica.podologia.AperturaPie? = null,
    /**
     * «＋ Ampliar» / «✓ Dar de alta» desde la agenda (la sesión que cerró el plan):
     * la ficha abre el MISMO modal de ampliar o la MISMA confirmación de alta de
     * ese tratamiento, una vez cargada. Gemelo de `?tratamiento=&accion=` (web).
     */
    accionTratamientoAlAbrir: pe.saniape.app.data.staff.AperturaAccionTratamiento? = null,
    /**
     * 💉 «Mapa de aplicación» del ⋯ de una cita (estética): la ficha arranca en la
     * pestaña 💉 con el mapa de ESA cita abierto (el suyo, o uno nuevo vinculado).
     */
    aplicacionesCitaId: String? = null,
    /**
     * Se llama cuando en la ficha se CAMBIÓ algo (completar, cobrar, editar…). La
     * lista de Pacientes lo usa para releer solo ese paciente al volver, en vez de
     * bajar la lista entera cada vez (DALU, 23/10/2026).
     */
    onHuboCambios: () -> Unit = {},
) {
    // Multipaís: el dinero de la ficha va en la moneda de la sede del paciente
    // (solo con "pacientes por sede"; si no, la de la sede activa). Una clínica de
    // un solo local no consulta nada y sigue en soles.
    var sedePaciente by remember(pacienteInicial.id) { mutableStateOf<String?>(null) }
    if (ctx.multiSede) {
        LaunchedEffect(pacienteInicial.id) {
            sedePaciente = pe.saniape.app.data.staff.AgendaRepo.sedeDePaciente(pacienteInicial.id)
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        pe.saniape.app.ui.LocalMoneda provides pe.saniape.app.data.staff.monedaDeFila(sedePaciente),
    ) {
        PantallaFichaPacienteContenido(ctx, pacienteInicial, onCerrar, ejerciciosAlAbrir, nutricionAlAbrir, indicacionesAlAbrir, ortodonciaAlAbrir, sedePaciente, embarazoAlAbrir, embarazoCitaId, presupuestosAlAbrir || presupuestoNuevo, presupuestoNuevoCitaId, presupuestoNuevo, pieAlAbrir, accionTratamientoAlAbrir, onHuboCambios, aplicacionesCitaId)
    }
}

@Composable
private fun PantallaFichaPacienteContenido(
    ctx: ContextoStaff, pacienteInicial: PacienteStaff, onCerrar: () -> Unit,
    ejerciciosAlAbrir: pe.saniape.app.ui.clinica.fisio.IndicarEjercicios?,
    nutricionAlAbrir: pe.saniape.app.ui.clinica.nutricion.AperturaNutricion?,
    indicacionesAlAbrir: pe.saniape.app.data.staff.AperturaIndicaciones?,
    ortodonciaAlAbrir: pe.saniape.app.ui.clinica.ortodoncia.AperturaOrtodoncia?,
    /** Multipaís: la sede del paciente (null = sin multisede o sin sede). */
    sedePaciente: String? = null,
    embarazoAlAbrir: Boolean = false,
    embarazoCitaId: String? = null,
    presupuestosAlAbrir: Boolean = false,
    presupuestoNuevoCitaId: String? = null,
    presupuestoNuevo: Boolean = false,
    pieAlAbrir: pe.saniape.app.ui.clinica.podologia.AperturaPie? = null,
    accionTratamientoAlAbrir: pe.saniape.app.data.staff.AperturaAccionTratamiento? = null,
    onHuboCambios: () -> Unit = {},
    aplicacionesCitaId: String? = null,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val tpl = LocalTerminologiaPaciente.current
    val c = Sania.colors
    val acciones = recordarAcciones()
    ManejarAtras(activo = true, onAtras = onCerrar)
    // Permiso 'historia_clinica': sin él (recepción de salud mental, p. ej.) la ficha
    // queda operativa —tratamientos, progreso, citas, pagos, presupuestos— y lo
    // clínico (notas de sesión, diagnóstico, exámenes, evaluaciones, recetas, IA,
    // historia/PDF…) no se muestra. El servidor lo protege igual (403 / ignora campos).
    val verHc = pe.saniape.app.data.staff.verHistoriaClinica(ctx)

    val scope = rememberCoroutineScope()
    // Recarga fresca por id (el inicial viene de la lista; aquí traemos lo último).
    var paciente by remember { mutableStateOf(pacienteInicial) }
    var cargando by remember { mutableStateOf(true) }
    // true mientras se re-carga la ficha tras una acción (crear sesión, pago, etc.).
    // A diferencia de `cargando` (primer load), esto mantiene visible el contenido y
    // solo muestra un aviso "Actualizando…", para que nunca parezca que la app se colgó.
    var actualizando by remember { mutableStateOf(false) }
    // Sesión a completar + su anterior (referencia de evolución) + técnicas del plan (precarga).
    var completarSesion by remember { mutableStateOf<CompletarSesionReq?>(null) }
    // Tras completar una sesión con paquete no terminado: ofrecer agendar la próxima en 1 tap.
    var ofrecerAgendarProxima by remember { mutableStateOf<OfertaProximaFicha?>(null) }
    var agendandoProxima by remember { mutableStateOf(false) }
    // «📅 Agendar las N restantes» (plan entero con patrón de días).
    var planEnteroEn by remember { mutableStateOf<PlanEnteroInicial?>(null) }
    // La sesión se completó pero el cobro no entró: se ofrece reintentar SOLO el cobro.
    var cobroFallido by remember { mutableStateOf<CobroFallido?>(null) }
    var reintentandoCobro by remember { mutableStateOf(false) }
    // Tras dar de alta (con teléfono y enlace de encuesta): ofrecer pedir la calificación.
    var ofrecerEncuesta by remember { mutableStateOf<String?>(null) }   // enlace de WhatsApp listo
    var editandoPaciente by remember { mutableStateOf(false) }
    // 📋 Filiación (hoja de la HC) desde el ⋯ de la ficha (pedido de clínica 10/11/2026).
    var verFiliacion by remember { mutableStateOf(false) }
    /** «📱 QR datos»: el paciente corrige su contacto desde su celular. */
    var verQrDatos by remember { mutableStateOf(false) }
    // ✍ Consentimiento y 🔀 Fusionar (paridad web, 11/11/2026).
    var verConsentimiento by remember { mutableStateOf(false) }
    var verFusionar by remember { mutableStateOf(false) }
    /** Lo que le falta a la hoja de filiación («📋 Filiación ⚠ N» y la lista del diálogo). */
    var faltantesFicha by remember { mutableStateOf(emptyList<String>()) }
    // «Dar de baja» del ⋯ esperando confirmación.
    var confirmarBaja by remember { mutableStateOf(false) }
    // 💰 El resumen de pagos (antes, la pestaña Pagos): se abre tocando la tarjeta SALDO.
    var pagosAbierto by remember { mutableStateOf(false) }
    // Recordatorio de recepción a borrar (id del tratamiento), esperando confirmación.
    var borrarRecordatorio by remember { mutableStateOf<String?>(null) }
    var crearSesionEn by remember { mutableStateOf<TratamientoPaciente?>(null) }
    // Tras crear un tratamiento sin su primera cita: "📅 Agendar la primera sesión".
    var ofertaPrimera by remember { mutableStateOf<OfertaPrimeraCita?>(null) }
    var creandoTratamiento by remember { mutableStateOf(false) }
    var ampliarTratamiento by remember { mutableStateOf<TratamientoPaciente?>(null) }
    // Sesiones que sugirió «💡 Analizar evolución» (null = el ampliar de siempre, vacío).
    var ampliarSugeridas by remember { mutableStateOf<Int?>(null) }
    // «✓ Dar de alta» pedido desde la agenda: (tratamiento, señal) para su tarjeta.
    var altaPedida by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // «💰 Cobrar N U» del mapa de estética (flujo #1): (tratamiento, señal) → «Registrar pago» en su tarjeta.
    var pagoPedido by remember { mutableStateOf<Pair<String, Int>?>(null) }
    // El cobro pedido que espera que la ficha recargue el acordado nuevo: (tratamiento, monto).
    var cobroUnidadesPend by remember { mutableStateOf<Pair<String, Double>?>(null) }
    // La acción de la agenda se abre UNA vez, con la ficha ya cargada.
    var accionPendiente by remember { mutableStateOf(accionTratamientoAlAbrir) }
    var editarTratamiento by remember { mutableStateOf<TratamientoPaciente?>(null) }
    var registrarAtencion by remember { mutableStateOf<TratamientoPaciente?>(null) }
    var recargarToken by remember { mutableStateOf(0) }   // fuerza recarga de las tarjetas
    var tab by remember {
        mutableStateOf(
            if (ejerciciosAlAbrir != null) "ejercicios"
            else if (indicacionesAlAbrir != null) "indicaciones"
            else if (ortodonciaAlAbrir != null) "ortodoncia"
            else if (embarazoAlAbrir) "embarazo"
            else if (pieAlAbrir != null) "evaluacion_pie"
            else if (aplicacionesCitaId != null) "aplicaciones"
            else if (presupuestosAlAbrir && pe.saniape.app.data.staff.puedeVerPresupuestos { ctx.puede(it) }) "presupuestos"
            else nutricionAlAbrir?.tab ?: "atenciones",
        )
    }
    /** «💰 Cobrar N U» (flujo #1): a Atenciones con «Registrar pago» abierto en ese tratamiento. */
    fun abrirCobroUnidades(tratamientoId: String) {
        cobroUnidadesPend = null
        tab = "atenciones"
        pagoPedido = tratamientoId to ((pagoPedido?.second ?: 0) + 1)
    }
    // Sin 'historia_clinica', una apertura hacia una pestaña clínica (desde la
    // agenda: 🏠, 📝, 😁, 🦶…) cae en Atenciones en vez de montar lo clínico.
    val tabVisible = if (verHc || tab in PESTANAS_SIN_HISTORIA) tab else "atenciones"
    // 📝 Indicaciones: la cita de la agenda y "abrir de una" (vale una vez; la cita
    // se olvida al guardar la primera hoja).
    var flujoInd by remember {
        mutableStateOf(pe.saniape.app.data.staff.FlujoIndicacionesFicha.desde(indicacionesAlAbrir))
    }
    // 😁 Ortodoncia: la cita de la agenda (vale una vez: se suelta al registrar su
    // control o al pasar a otra pestaña).
    var flujoOrto by remember { mutableStateOf(ortodonciaAlAbrir) }
    // 🦶 Pie: "abrir una evaluación nueva" vale una vez (la cita queda en la pestaña).
    var flujoPie by remember { mutableStateOf(pieAlAbrir) }
    // 🧾 Presupuestos: "🧾 Arma un presupuesto" (formulario de crear tratamiento) abre
    // el editor nuevo UNA vez, vinculado a la cita de la que se venía (si la hay).
    var flujoPresu by remember { mutableStateOf<Pair<String?, Boolean>>(presupuestoNuevoCitaId to presupuestoNuevo) }
    // Nutrición: el flujo medidas → plan con la cita de la que se viene (los
    // "abrir de una" valen una vez: al pasar a otra pestaña se apagan).
    var flujoNutri by remember {
        mutableStateOf(pe.saniape.app.ui.clinica.nutricion.FlujoNutricionFicha.desde(nutricionAlAbrir))
    }
    // Ejercicios de apoyo: se viene de cerrar una sesión con "dejarle ejercicios" (aquí,
    // o desde la agenda / Sesiones con [ejerciciosAlAbrir]) → la pestaña 🏠 abre con ESA
    // sesión elegida. Se olvida al pasar a otra pestaña.
    var indicarEjercicios by remember { mutableStateOf(ejerciciosAlAbrir) }
    var hitos by remember { mutableStateOf<pe.saniape.app.data.staff.HitosPaciente?>(null) }
    var saldoPendiente by remember { mutableStateOf<Double?>(null) }
    // Lo pagado de más (Σ por tratamiento). Solo informativo: no toca la deuda.
    var saldoAFavor by remember { mutableStateOf(0.0) }
    var editarCitaHito by remember { mutableStateOf<pe.saniape.app.data.staff.CitaHito?>(null) }
    // Subida de documento/resultado: categoria "Documento" (suelto) o "Resultado" (de una solicitud).
    var subirDoc by remember { mutableStateOf<SubidaDoc?>(null) }
    var subiendo by remember { mutableStateOf(false) }
    var editarClinico by remember { mutableStateOf(false) }
    var derivarTrat by remember { mutableStateOf<TratamientoPaciente?>(null) }
    // Editar recordatorio de recepción: (tratamientoId, texto actual).
    var notaRecModal by remember { mutableStateOf<Pair<String, String>?>(null) }
    var crearCita by remember { mutableStateOf<pe.saniape.app.ui.clinica.PrefillCita?>(null) }
    var especialidadesClinica by remember { mutableStateOf<List<pe.saniape.app.data.staff.EspecialidadClinica>>(emptyList()) }
    LaunchedEffect(Unit) {
        // Recordadas unos minutos: en una tanda de cierres la ficha se abre decenas de veces.
        especialidadesClinica = runCatching { PacientesRepo.especialidadesClinicaRecientes() }.getOrDefault(emptyList())
    }
    // ── 🧠 Salud mental (certificado), por el RUBRO guardado de cada especialidad
    // (mapaSaludMental de la web; nunca por preset). Las especialidades con rubro
    // se leen una vez por sesión (caché); sin ellas, el mapa queda vacío y nada nuevo aparece.
    var espsRubro by remember { mutableStateOf<List<pe.saniape.app.data.staff.EspecialidadNombre>>(emptyList()) }
    LaunchedEffect(Unit) { espsRubro = pe.saniape.app.data.staff.InformesMedicosRepo.especialidadesSesion() }
    val mapaSaludMental = remember(espsRubro) {
        pe.saniape.app.data.staff.mapaSaludMental(
            espsRubro.filter { (it.estado ?: "Activa") == "Activa" }.map { Triple(it.id, it.nombre, it.rubro) },
        )
    }
    val mixtaSaludMental = mapaSaludMental.ids.isNotEmpty() && !mapaSaludMental.solo
    // ── Odontología, por PACIENTE ──
    // En una clínica con fisio y odontología, el paciente de fisio no ve la
    // pestaña 🦷 (Jonathan, 23/09/2026). Solo en ese caso hace falta mirar sus
    // citas y hallazgos; en una solo dental o sin odontología ya se sabe.
    val mixtaDental = ctx.mapaDental.ids.isNotEmpty() && !ctx.mapaDental.solo
    var datosDentales by remember { mutableStateOf(pe.saniape.app.data.staff.DatosDentalesPaciente()) }
    // También en una clínica mixta con podología o estética: de ahí sale de qué
    // especialidades es quien mira (el podólogo / el de estética ve la pestaña en un
    // paciente nuevo). No cambia lo dental: sin mapa mixto dental, la 🦷 no depende de esto.
    // Y con especialidades de ortodoncia: el ortodoncista ve la 😁 en un paciente nuevo.
    val mixtaMapas = (ctx.mapaPodologia.ids.isNotEmpty() && !ctx.mapaPodologia.solo) ||
        (ctx.mapaEstetica.ids.isNotEmpty() && !ctx.mapaEstetica.solo) ||
        (ctx.mapaOrtodoncia.ids.isNotEmpty() && !ctx.mapaDental.solo) ||
        (ctx.mapaPediatria.ids.isNotEmpty() && !ctx.mapaPediatria.solo) ||
        (ctx.mapaGineco.ids.isNotEmpty() && !ctx.mapaGineco.solo) ||
        mixtaSaludMental
    LaunchedEffect(paciente.id, mixtaDental, mixtaMapas, recargarToken) {
        if (mixtaDental || mixtaMapas) datosDentales = pe.saniape.app.data.staff.OdontogramaRepo
            .datosDentalesPaciente(paciente.id, ctx.miTerapeutaId)
    }
    val esOdontologia = pe.saniape.app.data.staff.pacienteEsDental(
        ctx.mapaDental,
        especialidadIds = datosDentales.especialidadesDeCitas + paciente.tratamientos.map { t ->
            t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
        },
        tieneHallazgos = datosDentales.tieneHallazgos,
        especialidadesDeQuienMira = datosDentales.especialidadesDeQuienMira,
    )
    // ¿Este tratamiento es dental? Gemelo de `tratEsDental` en la ficha web: el
    // paciente es dental Y el servicio es de una especialidad dental (en una
    // clínica mixta, el tratamiento de fisio del mismo paciente queda igual).
    val tratEsDental = { t: TratamientoPaciente ->
        esOdontologia && pe.saniape.app.data.staff.esServicioDental(
            t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
            ctx.mapaDental,
        )
    }
    // ¿Este tratamiento es de FISIOTERAPIA? (EVA, curva de dolor, renovación, "No
    // volvió", dictado). Misma cadena que la web: servicio → profesional. Sin el mapa
    // (backend viejo o clínica sin fisio) da false y la ficha queda como siempre.
    val tratEsFisio = { t: TratamientoPaciente ->
        pe.saniape.app.data.staff.citaEsFisio(
            ctx.mapaFisio,
            especialidadServicioId = t.especialidadId
                ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
            especialidadesProfesional = t.especialidadesProfesional,
        )
    }
    // ¿Pestaña 📏 Evaluación? (M5/M6/M8, gemelo de `pacienteEsFisio`). Con los datos que
    // la ficha YA tiene (tratamientos + citas de los hitos): sin consultas extra. Un
    // paciente dental nunca la ve, aunque quien mire sea fisio.
    val esPacienteFisio = pe.saniape.app.data.staff.pacienteEsFisio(
        ctx.mapaFisio,
        atenciones = paciente.tratamientos.map { t ->
            pe.saniape.app.data.staff.AtencionFisio(
                especialidadServicioId = t.especialidadId
                    ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                especialidadesProfesional = t.especialidadesProfesional,
            )
        } + (hitos?.let { it.evaluaciones + it.consultas }.orEmpty()).map {
            pe.saniape.app.data.staff.AtencionFisio(especialidadId = it.especialidadId)
        },
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // ¿Pestaña ⚖️ Medidas? (nutrición, gemelo de `pacienteEsNutricion`). Misma receta
    // que la de fisio: con lo que la ficha ya tiene, sin consultas extra. Un backend sin
    // `especialidadesNutricion`/`soloNutricion` deja el mapa vacío y no aparece.
    // Se llegó desde una cita de nutrición de la agenda: el paciente ES de nutrición.
    val esPacienteNutricion = nutricionAlAbrir != null || pe.saniape.app.data.staff.pacienteEsNutricion(
        ctx.mapaNutricion,
        atenciones = paciente.tratamientos.map { t ->
            pe.saniape.app.data.staff.AtencionFisio(
                especialidadServicioId = t.especialidadId
                    ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                especialidadesProfesional = t.especialidadesProfesional,
            )
        } + (hitos?.let { it.evaluaciones + it.consultas }.orEmpty()).map {
            pe.saniape.app.data.staff.AtencionFisio(especialidadId = it.especialidadId)
        },
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // ── 💇 Tricoscopía, 🦶 Podología y 💉 Estética, por PACIENTE (gemelos de
    // `pacienteEsCapilar` / `pacienteEsPodologia` / `pacienteEsEstetica`). Sin el
    // mapa (backend viejo o clínica sin el rubro) → ni la pestaña ni una consulta.
    // Solo en una clínica MIXTA se pregunta, liviano, si ya tiene evaluaciones /
    // mapas (así no pierde la pestaña si cambió la especialidad de sus citas); las
    // lecturas que hagan falta van EN PARALELO. Tricoscopía: con solo 'citas' la RLS
    // escondería todo, sin permiso de pacientes ni de sesiones no hay pestaña (como la web).
    val atencionesPaciente = paciente.tratamientos.map { t ->
        pe.saniape.app.data.staff.AtencionFisio(
            especialidadServicioId = t.especialidadId
                ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
            especialidadesProfesional = t.especialidadesProfesional,
        )
    } + (hitos?.let { it.evaluaciones + it.consultas }.orEmpty()).map {
        pe.saniape.app.data.staff.AtencionFisio(especialidadId = it.especialidadId)
    }
    val puedeTricoscopia = ctx.puede("pacientes") || ctx.puede("sesiones")
    val mixtaCapilar = puedeTricoscopia && ctx.mapaCapilar.ids.isNotEmpty() && !ctx.mapaCapilar.solo
    val mixtaPodo = ctx.mapaPodologia.ids.isNotEmpty() && !ctx.mapaPodologia.solo
    val mixtaReuma = ctx.mapaReumatologia.ids.isNotEmpty() && !ctx.mapaReumatologia.solo
    val mixtaEstetica = ctx.mapaEstetica.ids.isNotEmpty() && !ctx.mapaEstetica.solo
    val mixtaGineco = ctx.mapaGineco.ids.isNotEmpty() && !ctx.mapaGineco.solo
    var tieneEmbarazos by remember(paciente.id) { mutableStateOf(false) }
    var datosCapilar by remember(paciente.id) { mutableStateOf(false to emptyList<String>()) }
    var tieneEvalPodo by remember(paciente.id) { mutableStateOf(false) }
    var tieneEvalReuma by remember(paciente.id) { mutableStateOf(false) }
    // 💉 Infiltraciones: en clínica mixta o con la opción apagada en alguna especialidad se pregunta si ya tiene registros.
    val conteoInfilt = ctx.can("evaluacionArticular") && pe.saniape.app.data.staff.infiltracionesNecesitaConteo(ctx.mapaInfiltraciones)
    var tieneInfilt by remember(paciente.id) { mutableStateOf(false) }
    var tieneAplicaciones by remember(paciente.id) { mutableStateOf(false) }
    LaunchedEffect(paciente.id, mixtaCapilar, mixtaPodo, mixtaEstetica, mixtaGineco, mixtaReuma, conteoInfilt) {
        coroutineScope {
            val infiltD = async { if (conteoInfilt) pe.saniape.app.data.staff.InfiltracionesRepo.tieneRegistros(paciente.id) else null }
            val ginecoD = async { if (mixtaGineco) pe.saniape.app.data.staff.EmbarazoRepo.tieneEmbarazos(paciente.id) else null }
            val capilarD = async { if (mixtaCapilar) pe.saniape.app.data.staff.TricoscopiaRepo.datosMixta(paciente.id, ctx.miTerapeutaId) else null }
            val podoD = async { if (mixtaPodo) pe.saniape.app.data.staff.EvaluacionPodologicaRepo.tieneEvaluaciones(paciente.id) else null }
            val reumaD = async { if (mixtaReuma) pe.saniape.app.data.staff.EvaluacionReumatologicaRepo.tieneEvaluaciones(paciente.id) else null }
            val esteticaD = async { if (mixtaEstetica) pe.saniape.app.data.staff.AplicacionesEsteticasRepo.tieneAplicaciones(paciente.id) else null }
            capilarD.await()?.let { datosCapilar = it }
            podoD.await()?.let { tieneEvalPodo = it }
            reumaD.await()?.let { tieneEvalReuma = it }
            infiltD.await()?.let { tieneInfilt = it }
            esteticaD.await()?.let { tieneAplicaciones = it }
            ginecoD.await()?.let { tieneEmbarazos = it }
        }
    }
    val esPacienteCapilar = puedeTricoscopia && pe.saniape.app.data.staff.pacienteEsCapilar(
        ctx.mapaCapilar,
        atenciones = atencionesPaciente,
        tieneEvaluaciones = datosCapilar.first,
        especialidadesDeQuienMira = datosCapilar.second,
    )
    // Podología y estética también cuentan las especialidades de sus citas (de la
    // lectura liviana que ya se hace en las clínicas mixtas).
    val atencionesConCitas = atencionesPaciente +
        datosDentales.especialidadesDeCitas.map { pe.saniape.app.data.staff.AtencionFisio(especialidadId = it) }
    val esPacientePodologia = pieAlAbrir != null || pe.saniape.app.data.staff.pacienteEsPodologia(
        ctx.mapaPodologia, atenciones = atencionesConCitas, tieneEvaluaciones = tieneEvalPodo,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // 🦴 Reumatología (evaluación articular): misma cadena que podología.
    val esPacienteReuma = pe.saniape.app.data.staff.pacienteEsReumatologia(
        ctx.mapaReumatologia, atenciones = atencionesConCitas, tieneEvaluaciones = tieneEvalReuma,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // 💉 Infiltraciones (25/11/2026): por especialidad (opción propia en Especialidades) o por un
    // servicio «Infiltración…» (salvo especialidad apagada). Apagada con registros → solo lectura.
    // Gemelo de `accesoInfilt` en app/(app)/pacientes/[id]/page.tsx.
    val accesoInfilt = if (!ctx.can("evaluacionArticular")) null else pe.saniape.app.data.staff.accesoInfiltraciones(
        ctx.mapaInfiltraciones, atenciones = atencionesConCitas,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
        tieneRegistros = tieneInfilt,
        activoPorOtraVia = paciente.tratamientos.any { t ->
            t.estado != "Eliminado" && pe.saniape.app.data.staff.servicioActivaInfiltracion(ctx.mapaInfiltraciones, t.procedimiento, t.especialidadId)
        },
    )
    // 👂 Audiología (evaluación auditiva, 24/11/2026): misma cadena, por el nombre de la especialidad.
    val esPacienteAudiologia = pe.saniape.app.data.staff.pacienteEsReumatologia(
        ctx.mapaAudiologia, atenciones = atencionesConCitas,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // 🤰 Gineco-obstetricia (carné perinatal): misma cadena, solo por el rubro guardado.
    val esPacienteGineco = embarazoAlAbrir || pe.saniape.app.data.staff.pacienteEsGineco(
        ctx.mapaGineco, atenciones = atencionesConCitas, tieneEmbarazos = tieneEmbarazos,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // 💉 Abierta desde el ⋯ de una cita de estética: la pestaña está, como 🤰 Embarazo.
    // La cita de la agenda vale una vez (se suelta al abrir su mapa).
    var flujoApli by remember { mutableStateOf(aplicacionesCitaId) }
    val esPacienteEstetica = aplicacionesCitaId != null || pe.saniape.app.data.staff.pacienteEsEstetica(
        ctx.mapaEstetica, atenciones = atencionesConCitas, tieneAplicaciones = tieneAplicaciones,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    // ── 😁 Ortodoncia, por PACIENTE (gemelo de `pacienteEsOrtodoncia`) ──
    // Dentro de lo dental (la regla de la 🦷): los tratamientos cuyo SERVICIO o
    // especialidad es de ortodoncia (por nombre). Solo si no se ve ninguno se
    // pregunta, liviano, si ya tiene un plan guardado. Sin nada → ni pestaña ni consulta.
    val tratEsOrto = { t: TratamientoPaciente ->
        val esp = t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
        pe.saniape.app.data.staff.esServicioDental(esp, ctx.mapaDental) &&
            pe.saniape.app.data.staff.esAtencionOrtodoncia(ctx.mapaOrtodoncia, servicio = t.procedimiento, especialidadServicioId = esp)
    }
    val hayAtencionOrto = esOdontologia && (paciente.tratamientos.any { it.estado != "Eliminado" && tratEsOrto(it) } ||
        datosDentales.especialidadesDeCitas.any { it in ctx.mapaOrtodoncia.ids })
    var tienePlanOrto by remember(paciente.id) { mutableStateOf(false) }
    LaunchedEffect(paciente.id, esOdontologia, hayAtencionOrto) {
        if (esOdontologia && !hayAtencionOrto) tienePlanOrto = pe.saniape.app.data.staff.OrtodonciaRepo.tienePlan(paciente.id) == true
    }
    // Se llegó desde una cita de ortodoncia de la agenda: el paciente ES de ortodoncia.
    val esPacienteOrtodoncia = ortodonciaAlAbrir != null || pe.saniape.app.data.staff.pacienteEsOrtodoncia(
        ctx.mapaOrtodoncia, esDental = esOdontologia, tienePlan = hayAtencionOrto || tienePlanOrto,
        especialidadesDeQuienMira = datosDentales.especialidadesDeQuienMira,
    )
    // ── 👶 Pediatría, por PACIENTE (gemelo de `pacienteEsPediatria`): sin el mapa
    // (backend viejo o clínica sin pediatría: DALU, RENOVA…) ni la pestaña ni una
    // consulta. Mixta: cita/tratamiento de pediatría, vacunas ya registradas, quien
    // mira es pediatra o (señal secundaria) es menor de 18.
    val mixtaPediatria = ctx.mapaPediatria.ids.isNotEmpty() && !ctx.mapaPediatria.solo
    var tieneVacunas by remember(paciente.id) { mutableStateOf(false) }
    LaunchedEffect(paciente.id, mixtaPediatria) {
        if (mixtaPediatria) tieneVacunas = pe.saniape.app.data.staff.PediatriaRepo.tieneVacunas(paciente.id)
    }
    val esPacientePediatria = pe.saniape.app.data.staff.pacienteEsPediatria(
        ctx.mapaPediatria, atenciones = atencionesConCitas, tieneVacunas = tieneVacunas,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
        edadAnios = pe.saniape.app.data.staff.edadDe(paciente.fechaNacimiento, paciente.edad, pe.saniape.app.data.staff.hoyClinicaIso()),
    )
    // Sexo de la ficha (curvas OMS): lectura aparte y a prueba de fallos, solo en
    // clínicas con pediatría. El aviso de la pestaña y el formulario lo actualizan.
    // 🍼 La edad gestacional viene en el MISMO select: si falla, sin sexo no hay curva.
    var sexoPaciente by remember(paciente.id) { mutableStateOf<String?>(null) }
    var egPaciente by remember(paciente.id) { mutableStateOf<pe.saniape.app.data.staff.EdadGestacional?>(null) }
    // null = leyendo (la pestaña no evalúa todavía); false = falló; true = leída.
    var datosCurvaLeidos by remember(paciente.id) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(paciente.id, ctx.mapaPediatria.activo, recargarToken) {
        if (ctx.mapaPediatria.activo) {
            val d = pe.saniape.app.data.staff.PediatriaRepo.datosCurvaDe(paciente.id)
            sexoPaciente = d.sexo
            egPaciente = d.eg
            datosCurvaLeidos = d.leida
        }
    }
    // ── 💊 Recetas, por PACIENTE (gemelo de `pacienteRecibeRecetas`) ──
    // Con el interruptor apagado (DALU, RENOVA) el mapa llega vacío: ni la
    // pestaña ni una sola consulta. Solo en una clínica MIXTA se pregunta,
    // liviano, si ya tiene recetas y de qué especialidades es quien mira.
    val mapaReceta = ctx.modulosClinicos.mapaReceta
    val mapaMedico = ctx.modulosClinicos.mapaMedico
    // Documentos médicos (informe/descanso/orden): también por PACIENTE, con el
    // mapa del flujo médico. Lo de quién mira se pregunta si cualquiera es mixto.
    val docsActivos = pe.saniape.app.data.staff.documentosMedicosActivos(ctx.modulosClinicos)
    val mixtaReceta = (mapaReceta.ids.isNotEmpty() && !mapaReceta.solo) ||
        (docsActivos && mapaMedico.ids.isNotEmpty() && !mapaMedico.solo)
    var datosReceta by remember { mutableStateOf(false to emptyList<String>()) }
    LaunchedEffect(paciente.id, mixtaReceta, recargarToken) {
        if (mixtaReceta) datosReceta = pe.saniape.app.data.staff.RecetasStaffRepo.datosMixta(paciente.id, ctx.miTerapeutaId)
    }
    val esPacienteReceta = ctx.modulosClinicos.recetas && pe.saniape.app.data.staff.pacienteRecibeRecetas(
        mapaReceta,
        especialidadIds = paciente.tratamientos.map { t ->
            t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
        } + (hitos?.let { it.evaluaciones + it.consultas }.orEmpty()).map { it.especialidadId },
        especialidadesDeQuienMira = datosReceta.second,
        tieneRecetas = datosReceta.first,
    )
    // Gemelos de esPacienteMedico / esPacienteDocs de la ficha web: DALU (recetas
    // como indicaciones) y RENOVA no ven nada nuevo (documentosMedicosActivos = false).
    val esPacienteMedico = docsActivos && pe.saniape.app.data.staff.pacienteRecibeRecetas(
        mapaMedico,
        especialidadIds = paciente.tratamientos.map { t ->
            t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
        } + (hitos?.let { it.evaluaciones + it.consultas }.orEmpty()).map { it.especialidadId },
        especialidadesDeQuienMira = datosReceta.second,
    )
    val esPacienteDocs = pe.saniape.app.data.staff.pacienteRecibeDocumentos(ctx.modulosClinicos, esPacienteMedico, esPacienteReceta)
    // 🧠 Certificado de salud mental (pacienteEsSaludMental de la ficha web): por
    // cita, tratamiento, certificados ya emitidos o quien mira. Y solo si el
    // servidor ya tiene /api/staff/certificado (un backend viejo responde 404:
    // ni pestaña ni tarjeta).
    var tieneCertificados by remember(paciente.id) { mutableStateOf(false) }
    LaunchedEffect(paciente.id, mixtaSaludMental, recargarToken) {
        if (mixtaSaludMental) tieneCertificados = pe.saniape.app.data.staff.CertificadoRepo.tieneCertificados(paciente.id)
    }
    val saludMentalBase = pe.saniape.app.data.staff.pacienteEsSaludMental(
        mapaSaludMental, atenciones = atencionesConCitas, tieneCertificados = tieneCertificados,
        especialidadesDeQuienMira = if (esOdontologia) null else datosDentales.especialidadesDeQuienMira,
    )
    var certificadoDisponible by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(saludMentalBase, recargarToken) {
        if (saludMentalBase && certificadoDisponible != true) {
            certificadoDisponible = pe.saniape.app.data.staff.CertificadoRepo.disponible()
        }
    }
    val esPacienteSaludMental = saludMentalBase && certificadoDisponible == true
    // ── 📝 Receta / indicaciones por ATENCIÓN (tras completar y desde el menú) ──
    // Solo con recetas en el paciente; la lectura (por paciente, con índice) es liviana
    // y se repite al emitir una (RecetaTrasAtencion.emitidas) para el indicador.
    val recetasEmitidas = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.emitidas
    var recetasVinc by remember(paciente.id) { mutableStateOf<List<pe.saniape.app.data.staff.RecetaVinculada>>(emptyList()) }
    LaunchedEffect(paciente.id, esPacienteReceta, recargarToken, recetasEmitidas) {
        // Las de este paciente atadas a una cita o sesión (columnas livianas, por su índice).
        if (esPacienteReceta) pe.saniape.app.data.staff.RecetaAtencionRepo.atadasDelPaciente(paciente.id)?.let { recetasVinc = it }
    }
    // ¿Este tratamiento puede llevar receta / indicaciones? (módulo + permiso + especialidad).
    // Sin 'historia_clinica' no se dan ni se ofrecen (la receta es clínica).
    // La especialidad del tratamiento (la del servicio, o por su nombre): decide si aplica
    // y, en el modo «indicaciones», si la atención receta medicamentos (odontología, otorrino…).
    val especialidadTrat = { t: TratamientoPaciente ->
        t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
    }
    val recetaAplicaTrat = { t: TratamientoPaciente ->
        verHc && esPacienteReceta && !pe.saniape.app.data.staff.fichaInactiva(paciente.estado) &&
            pe.saniape.app.data.staff.recetaAplicaAtencion(
                ctx.modulosClinicos, ctx.puede("sesiones"),
                especialidadServicioId = especialidadTrat(t),
                especialidadesProfesional = t.especialidadesProfesional,
                especialidadesDeQuienMira = datosReceta.second,
            )
    }
    // Prellenado de una sesión (su cita si se agendó, quien la atendió, el diagnóstico).
    val prefillRecetaSesion = { t: TratamientoPaciente, ses: SesionFicha ->
        pe.saniape.app.data.staff.prefillRecetaDeSesion(
            pacienteId = paciente.id, pacienteNombre = paciente.nombre,
            sesionId = ses.id, numero = ses.numero, tratamientoId = t.id,
            citaId = hitos?.citaPorSesion?.get(ses.id),
            terapeutaSesion = ses.terapeutaId, terapeutaTratamiento = t.terapeutaId,
            diagnostico = t.diagnostico ?: paciente.diagnostico,
            especialidadId = especialidadTrat(t),
        )
    }
    // Prellenado del tratamiento entero (consulta / servicio único / el "📝" del menú, como la web).
    val prefillRecetaTrat = { t: TratamientoPaciente ->
        pe.saniape.app.data.staff.prefillRecetaDeTratamiento(
            pacienteId = paciente.id, pacienteNombre = paciente.nombre,
            tratamientoId = t.id, esConsulta = t.esConsulta, citaOrigenId = t.citaOrigenId,
            terapeutaId = t.terapeutaId, diagnostico = t.diagnostico ?: paciente.diagnostico,
            atencion = null, medicacion = t.medicacion,
            especialidadId = especialidadTrat(t),
        )
    }
    val recetaEnTarjeta = { t: TratamientoPaciente ->
        if (!recetaAplicaTrat(t)) null else RecetaEnTarjeta(
            textoDar = pe.saniape.app.data.staff.textoDarReceta(ctx.modulosClinicos, especialidadTrat(t)),
            vinculadas = recetasVinc,
            citaDeSesion = { sid -> hitos?.citaPorSesion?.get(sid) },
            onDar = { ses ->
                // Una sesión que ya tiene su hoja: primero el aviso (ver / emitir otra).
                pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.abrir(
                    if (ses != null) prefillRecetaSesion(t, ses) else prefillRecetaTrat(t),
                    yaTiene = ses?.let { pe.saniape.app.data.staff.recetaDeAtencion(recetasVinc, hitos?.citaPorSesion?.get(it.id), it.id) },
                )
            },
            onOfrecer = { pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.ofrecer(prefillRecetaTrat(t)) },
        )
    }
    // "Nuevo paquete" (M3): abre el form de tratamiento prellenado con este.
    var renovarDesde by remember { mutableStateOf<TratamientoPaciente?>(null) }
    // ── 🧠 Evaluación psicológica (servicios con tipo_clinico) ──
    // Consulta chica y APARTE: sin la columna en la base o sin servicios así
    // (DALU y casi todas) queda vacío y la ficha no cambia.
    var procsEvalPsico by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) { procsEvalPsico = pe.saniape.app.data.staff.EvaluacionPsicoRepo.procedimientosEvaluacion() }
    // (tratamiento, apertura) del espacio abierto; y el plan a convertir en tratamiento.
    var evalPsicoAbierta by remember { mutableStateOf<Pair<String, Long>?>(null) }
    // 📂 Historia clínica nativa (por especialidad) a pantalla completa.
    var historiaAbierta by remember { mutableStateOf(false) }
    // 🩺 Una consulta guiada abierta desde la tarjeta del tratamiento (su cita de origen).
    var consultaAbierta by remember { mutableStateOf<String?>(null) }
    var planPsico by remember { mutableStateOf<Pair<String, pe.saniape.app.data.staff.PrefillPlanPsico>?>(null) }
    // 🧮 Tricoscopía → «Crear plan con N UF» (flujo #4): Nuevo tratamiento prellenado.
    var planUF by remember { mutableStateOf<pe.saniape.app.data.staff.PrefillPlanPsico?>(null) }
    // Cuándo empezó la última carga (reloj monótono) y la ráfaga de Realtime que
    // quedó esperando mientras estaba abierto el cierre de sesión. Sin estado de
    // Compose: no se pintan, solo deciden si recargar (ver accionRealtime).
    val relojCarga = remember { RelojCargaFicha() }
    LaunchedEffect(pacienteInicial.id, recargarToken) {
        relojCarga.iniciada = pe.saniape.app.data.staff.relojMonotonoMs()
        actualizando = true
        // conIndicador solo en las RECARGAS (token > 0), no en la carga inicial: al abrir
        // la ficha ya hay un spinner propio, y mostrar "Guardando…" ahí confundiría. Tras
        // una gestión, en cambio, esta recarga es la espera larga que quedaba muda.
        val recarga = recargarToken > 0
        if (recarga) pe.saniape.app.ui.EstadoGuardando.inicio(pe.saniape.app.ui.Gestion.CARGANDO)
        try {
        // porId (paciente + sus tratamientos) e hitosDe son INDEPENDIENTES entre sí, así
        // que se piden EN PARALELO (async) en vez de una tras otra. Antes, tras cada
        // acción (crear sesión, etc.) la recarga encadenaba porId → hitos → saldo, y la
        // ficha se sentía congelada hasta terminar.
        //
        // Los PAGOS también van en paralelo (por paciente_id, sin esperar sus
        // tratamientos: el saldo se calcula al final con los dos), y solo con el
        // permiso 'pagos': el saldo y el "a favor" solo
        // se muestran con él (DALU, 23/10/2026: la ficha del fisio esperaba una ronda
        // más por un dato que no pinta).
        val verPagosFicha = ctx.puede("pagos")
        pe.saniape.app.data.staff.medirEnDepuracion<Unit>(if (recarga) "recargar ficha" else "abrir ficha") {
            coroutineScope {
                val pacienteD = async { runCatching { PacientesRepo.porId(pacienteInicial.id) }.getOrNull() }
                val hitosD = async { runCatching { PacientesRepo.hitosDe(pacienteInicial.id) }.getOrNull() }
                val pagosD = if (verPagosFicha) async { runCatching { PacientesRepo.pagosDelPaciente(pacienteInicial.id) }.getOrNull() } else null
                paciente = pacienteD.await() ?: pacienteInicial
                hitos = hitosD.await()
                // Saldo general (todos los tratamientos del paciente): acordado − pagado.
                val resumenPagos = when {
                    pagosD == null -> null
                    else -> pagosD.await()?.let { PacientesRepo.resumenPagosCon(paciente.tratamientos, it) }
                        // Si la lectura por paciente falló, la de siempre (por los ids de sus tratamientos).
                        ?: runCatching { PacientesRepo.resumenPagosDe(paciente.tratamientos) }.getOrNull()
                }
                saldoPendiente = resumenPagos?.saldo
                saldoAFavor = resumenPagos?.aFavor ?: 0.0
            }
        }
        cargando = false
        actualizando = false
        } finally {
            if (recarga) pe.saniape.app.ui.EstadoGuardando.fin(pe.saniape.app.ui.Gestion.CARGANDO)
        }
    }
    // Recarga tras una gestión PROPIA (completar, cobrar, editar…): avisa a la lista.
    fun recargar() { recargarToken++; onHuboCambios() }
    // Recarga por un aviso de afuera (volvió la red, Realtime): no es un cambio propio.
    fun recargarPorAviso() { recargarToken++ }

    /**
     * Nutrición: "📅 Agendar siguiente control" tras guardar el plan (sin una
     * próxima cita). El formulario de crear cita de siempre, prellenado como el
     * "Agendar control" del tratamiento: el de nutrición de la cita de la que se
     * vino (o el activo más reciente), con su próximo control anotado y su
     * profesional; si aún le quedan sesiones, la siguiente Sesión. Sin
     * tratamiento de nutrición, una Consulta de siempre.
     */
    val agendarControlNutri: () -> Unit = {
        // Se sale a crear la cita (la pestaña se desmonta): al volver no se reabre nada.
        flujoNutri = flujoNutri.consumido()
        val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
        val activos = paciente.tratamientos.filter { tr ->
            tr.estado == "Activo" && pe.saniape.app.data.staff.citaEsNutricion(
                ctx.mapaNutricion,
                especialidadServicioId = tr.especialidadId
                    ?: especialidadesClinica.firstOrNull { it.nombre == tr.especialidadNombre }?.id,
                especialidadesProfesional = tr.especialidadesProfesional,
            )
        }
        val t = activos.firstOrNull { it.id == flujoNutri.tratamientoId } ?: activos.firstOrNull()
        val fechaCtl = pe.saniape.app.data.staff.fechaParaAgendarControl(t?.proximoControl, hoyCtl)
        // Sin 'agendar' (la nutricionista) el control es SUYO y de nutrición: el
        // mismo criterio con que /api/staff/cita/crear acepta la excepción
        // (permiteControlPropioNutricion). Sin tratamiento, la especialidad de
        // nutrición de quien mira (o la de la clínica).
        val yo = if (!ctx.puede("agendar")) ctx.miTerapeutaId else null
        val espTrat = t?.let { tr -> tr.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == tr.especialidadNombre }?.id }
        val espNutri = espTrat
            ?: datosDentales.especialidadesDeQuienMira.orEmpty().firstOrNull { it in ctx.mapaNutricion.ids }
            ?: ctx.mapaNutricion.ids.firstOrNull()
        crearCita = pe.saniape.app.ui.clinica.PrefillCita(
            tipo = if (t != null && t.usaSesiones && t.sesionesCompletadas < t.totalSesiones) "Sesión" else "Consulta",
            pacienteId = paciente.id, pacienteNombre = paciente.nombre,
            fecha = fechaCtl,
            hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fechaCtl, hoyCtl, pe.saniape.app.ui.proximaHoraEnPunto()),
            terapeutaId = yo ?: t?.terapeutaId ?: ctx.miTerapeutaId,
            especialidadId = espNutri,
            tratamientoId = t?.id,
        )
    }
    // "¿Esta profesional ya atendió al paciente?" para ofrecerle agendar su
    // siguiente control sin 'agendar' (ofreceAgendarControlNutri). Solo al abrir
    // 🥗 Plan alimentario y solo si hace falta: con 'agendar' no se pregunta, y
    // un tratamiento suyo ya cargado basta. Lo que no se pudo leer es NO.
    // Guardado por paciente: un "sí" ya no se relee al volver a la pestaña. Un
    // "no" sí (guardar ahí su primer plan alimentario lo vuelve "sí", como el SWR
    // de la web).
    var atendioNutri by remember(paciente.id) { mutableStateOf(false) }
    val miTerNutri = ctx.miTerapeutaId
    LaunchedEffect(tab, paciente.id, paciente.tratamientos, miTerNutri) {
        if (atendioNutri) return@LaunchedEffect
        if (tab != "plan" || ctx.puede("agendar") || !ctx.puede("sesiones") || miTerNutri.isNullOrBlank()) return@LaunchedEffect
        atendioNutri = pe.saniape.app.data.staff.atendioAlPaciente(
            miTerNutri,
            tratamientos = paciente.tratamientos.map { pe.saniape.app.data.staff.FilaAtendio(it.terapeutaId, it.estado) },
        ) || pe.saniape.app.data.staff.NutricionControlRepo.atendio(paciente.id, miTerNutri)
    }

    // Se llegó a la pestaña 🏠 (desde la agenda o Sesiones) pero, ya cargada la ficha, el
    // paciente no resultó ser de fisioterapia: esa pestaña no existe para él. Cae en
    // Atenciones en vez de quedar en blanco.
    LaunchedEffect(cargando, esPacienteFisio) {
        if (!cargando && !esPacienteFisio && tab == "ejercicios") { tab = "atenciones"; indicarEjercicios = null }
    }

    // Al volver la señal, repoblar la ficha: si se abrió (o se recargó) sin red, quedó
    // con datos a medias y no se arreglaba sola hasta salir y entrar.
    val tokenRed by pe.saniape.app.data.offline.EstadoRed.token.collectAsState()
    LaunchedEffect(tokenRed) { if (tokenRed > 0) recargarPorAviso() }

    // Realtime: si el fisio crea/completa sesiones (o cambia un tratamiento) desde la web
    // u otro dispositivo, la ficha ABIERTA se refresca sola — antes el cambio solo se veía
    // saliendo y volviendo a entrar. Best-effort (si Realtime no conecta, no pasa nada);
    // se corta al cerrar la ficha.
    // Solo lo de ESTE paciente y una recarga por ráfaga (RealtimeFicha). Si la ráfaga
    // ya está incluida en una carga que empezó después (el propio completar), no se
    // recarga otra vez; con el cierre de sesión abierto se espera a que se cierre,
    // para no rehacer la ficha debajo del diálogo mientras se escribe.
    fun alAvisoRealtime(ultimoEvento: Long) {
        when (pe.saniape.app.data.staff.accionRealtime(ultimoEvento, relojCarga.iniciada, dialogoAbierto = completarSesion != null)) {
            pe.saniape.app.data.staff.AccionRealtime.RECARGAR -> recargarPorAviso()
            pe.saniape.app.data.staff.AccionRealtime.POSPONER -> relojCarga.pendienteRealtime = ultimoEvento
            pe.saniape.app.data.staff.AccionRealtime.YA_INCLUIDO -> Unit
        }
    }
    DisposableEffect(pacienteInicial.id) {
        val job = pe.saniape.app.data.staff.RealtimeFicha.suscribir(
            scope, pacienteInicial.id,
            tratamientosDelPaciente = { paciente.tratamientos.map { it.id }.toSet() },
        ) { alAvisoRealtime(it) }
        onDispose { job.cancel() }
    }
    // Se cerró el cierre de sesión con una ráfaga esperando: se decide ahora (si se
    // completó, la recarga propia ya la incluye y no se recarga otra vez).
    val cierreAbierto = completarSesion != null
    LaunchedEffect(cierreAbierto) {
        if (!cierreAbierto) relojCarga.pendienteRealtime?.let { p ->
            relojCarga.pendienteRealtime = null
            alAvisoRealtime(p)
        }
    }

    // 🧠 Evaluación psicológica a pantalla completa (encima de la ficha). Es clínica.
    evalPsicoAbierta?.takeIf { verHc }?.let { (tId, apertura) ->
        pe.saniape.app.tutoriales.PantallaTutorial("EvaluacionPsico") { pe.saniape.app.ui.clinica.psico.PantallaEvaluacionPsico(
            ctx = ctx, tratamientoId = tId, apertura = apertura, acciones = acciones,
            onSalir = { evalPsicoAbierta = null; recargar() },
            // "Crear tratamiento con este plan": el formulario de SIEMPRE, pre-llenado.
            onCrearTratamiento = if (ctx.puede("sesiones")) { evId, prefill ->
                evalPsicoAbierta = null
                planPsico = evId to prefill
            } else null,
        ) }
        return
    }

    // 🩺 La consulta que indicó un plan, a pantalla completa (encima de la ficha).
    consultaAbierta?.takeIf { verHc }?.let { citaId ->
        pe.saniape.app.ui.clinica.atencion.PantallaAtencion(
            ctx = ctx, citaId = citaId, apertura = 0L, acciones = acciones,
            onSalir = { consultaAbierta = null; recargar() },
            onVerFicha = { consultaAbierta = null },
            onOdontograma = {},
        )
        return
    }

    // 📂 Historia clínica nativa a pantalla completa (encima de la ficha).
    if (historiaAbierta && verHc) {
        pe.saniape.app.ui.clinica.historia.PantallaHistoriaClinica(
            pacienteId = pacienteInicial.id, pacienteNombre = pacienteInicial.nombre,
            acciones = acciones, onSalir = { historiaAbierta = false },
        )
        return
    }

    // Crear cita (control que nace de un tratamiento) — pantalla completa.
    crearCita?.let { prefill ->
        pe.saniape.app.ui.clinica.PantallaCrearCita(
            ctx = ctx, fechaInicial = prefill.fecha, prefill = prefill,
            // Guardada ya atendida («ya ocurrió» / «✓ Se atendió ahora»): la próxima, como al completar.
            onAtencionCerrada = { citaId ->
                if (ctx.puede("agendar") || ctx.puede("sesiones")) scope.launch {
                    val r = pe.saniape.app.data.staff.ProximaCitaRepo.proponer(citaId = citaId) ?: return@launch
                    val p = r.propuesta?.takeIf { r.puedeAgendar } ?: return@launch
                    val tr = paciente.tratamientos.firstOrNull { it.id == (p.cita.tratamientoId ?: prefill.tratamientoId) }
                    ofrecerAgendarProxima = OfertaProximaFicha(tr = tr, propuesta = p)
                }
            },
            onListo = { crearCita = null; recargar() },
            onCancelar = { crearCita = null },
        )
        return
    }

    // Selector de archivo nativo para subir documentos/resultados. Al elegir: sube al
    // bucket privado (vía endpoint) y registra el documento o lo adjunta a la solicitud.
    val pedido = subirDoc
    // Archivo elegido o foto tomada: sube y registra (o adjunta al examen).
    val alElegir: (pe.saniape.app.ui.ArchivoSeleccionado) -> Unit = alElegir@{ archivo ->
        val p = pedido ?: return@alElegir
        subirDoc = null
        scope.launch {
            subiendo = true
            val prefijo = if (p.categoria == "Resultado") "res" else "doc"
            // Documentos en TODOS los planes; el Básico tiene tope de espacio. Si no
            // entra, el servidor (o el trigger de la base) dice por qué y se muestra
            // tal cual ("Se llenó el espacio… borra o pasa a Premium/Plus").
            when (val subido = pe.saniape.app.data.staff.SolicitudesRepo.subirArchivoDetalle(
                paciente.id, archivo.nombre, archivo.bytes, archivo.mime, prefijo,
                tratamientoId = p.tratamientoId,
            )) {
                is pe.saniape.app.data.staff.SubidaArchivo.Ok -> {
                    val error = if (p.solicitudId != null) {
                        // Adjuntar como resultado del examen (conserva la nota existente vacía aquí).
                        pe.saniape.app.data.staff.SolicitudesRepo.registrarResultado(p.solicitudId, null, subido.path)
                        null
                    } else {
                        // Con tipo: «Audiometría 02-11-2026.jpg» y la categoría del tipo (como la web).
                        val ext = pe.saniape.app.data.staff.extensionDe(archivo.nombre) ?: subido.tipo.takeIf { it.isNotBlank() }
                        val (nombre, categoria) = pe.saniape.app.data.staff.nombreYCategoriaDocumento(p.tipo, archivo.nombre, ext)
                        pe.saniape.app.data.staff.SolicitudesRepo.registrarDocumentoDetalle(
                            paciente.id, nombre, subido.path, subido.tipo, tratamientoId = p.tratamientoId, categoria = categoria)
                    }
                    if (error == null) pe.saniape.app.ui.Toaster.exito("Documento subido")
                    else pe.saniape.app.ui.Toaster.error(error)
                }
                is pe.saniape.app.data.staff.SubidaArchivo.Error -> pe.saniape.app.ui.Toaster.error(subido.mensaje)
            }
            subiendo = false
            recargar()
        }
    }
    val abrirSelector = pe.saniape.app.ui.recordarSelectorArchivo(onElegido = alElegir)
    val abrirCamara = pe.saniape.app.ui.recordarCamaraFoto(alElegir)
    LaunchedEffect(subirDoc) { subirDoc?.let { if (it.camara) abrirCamara() else abrirSelector() } }

    // = !accesoClinico de la web (app/(app)/pacientes/[id]/page.tsx): sin el permiso
    // 'datos_personales' (Fisios, Médico, Enfermera por defecto) la ficha es CLÍNICA:
    // sin teléfono/DNI/correo, sin WhatsApp ni portal, sin Editar ni dar de baja/reactivar.
    val verContacto = pe.saniape.app.data.staff.verDatosPersonalesFicha(ctx)
    val flagColor = when (paciente.flag) {
        "rojo" -> c.error; "amarillo" -> c.pend; else -> c.ok
    }
    val estado = EstadosColor.paciente(paciente.estado)

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Toolbar nativa
            Row(
                Modifier.fillMaxWidth().background(c.navyDark)
                    .padding(horizontal = Sania.dim.lg, vertical = Sania.dim.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Sin flecha "←": en táctil el gesto/botón ATRÁS del sistema ya cierra la ficha
                // (ManejarAtras arriba). Dibujarla era redundante y comía espacio del header.
                Text("Ficha del ${ctx.terminologiaPaciente.paciente}", color = c.sobreNavy, fontSize = Sania.txt.subtitulo,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                // Un solo ⋯ del paciente (con 'datos_personales', no con 'pacientes', como la
                // web): ✏ Editar · ↻ Reactivar · Portal · «Dar de baja» en rojo al final, con
                // confirmación. Antes: ✏ suelto + una columna que empujaba la ficha hacia
                // abajo, no se cerraba al tocar afuera y daba de baja de un toque.
                // Todas las opciones de la cabecera web (10/11/2026). Sin 'datos_personales'
                // el médico igual ve 📂 Historia y 📋 Filiación (Editar/Portal/Baja, no).
                val inactivo = paciente.estado == "Inactivo"
                // Invitar al portal: el paciente entra con su correo y ve sus citas/tratamiento.
                // Requiere feature reservas (Plus) + email o teléfono.
                val puedeInvitar = ctx.can("reservas") &&
                    (!paciente.email.isNullOrBlank() || !paciente.telefono.isNullOrBlank())
                // «📋 Filiación ⚠ N» (paridad web): cuántos datos le faltan a la hoja.
                val conFiliacionMenu = esPacienteMedico && verHc
                LaunchedEffect(paciente.id, recargarToken, conFiliacionMenu) {
                    faltantesFicha = if (conFiliacionMenu) pe.saniape.app.data.staff.cargarFaltantesFiliacion(paciente).orEmpty() else emptyList()
                }
                val planFicha = pe.saniape.app.data.staff.accionesMenuFicha(
                    inactivo = inactivo, puedeInvitar = puedeInvitar, conTelefono = !paciente.telefono.isNullOrBlank(),
                    // 📋 Filiación: paciente médico y con historia clínica visible (como la web).
                    conFiliacion = esPacienteMedico && verHc,
                    conHistoria = verHc,
                    puedeAgendar = ctx.puede("agendar"),
                    conDatos = verContacto,
                    puedeEditarPacientes = ctx.puede("pacientes"),
                    puedeFusionar = ctx.esAdmin,
                    // La especialista también pide la firma (web 14/12/2026, ADONAI).
                    puedePedirFirma = ctx.puede("pacientes") || ctx.puede("sesiones"),
                )
                if (planFicha.enMenu.isNotEmpty()) {
                    val base = pe.saniape.app.data.Supabase.SITE_URL
                    val link = paciente.email?.takeIf { it.isNotBlank() }
                        ?.let { "$base/paciente/login?email=$it" } ?: "$base/paciente/login"
                    MenuMas(
                        grupos = planFicha.menu,
                        texto = { a ->
                            when (a) {
                                AccionFicha.Agendar -> "📅 Agendar cita"
                                AccionFicha.Historia -> "📂 Historia clínica"
                                AccionFicha.Editar -> "✏ Editar datos del ${ctx.terminologiaPaciente.paciente}"
                                AccionFicha.Filiacion -> pe.saniape.app.data.staff.etiquetaFiliacion(faltantesFicha.size)
                                AccionFicha.QrDatos -> "📱 QR para que actualice sus datos"
                                AccionFicha.Consentimiento -> "✍ Consentimiento (firma en su celular)"
                                AccionFicha.Fusionar -> "🔀 Fusionar con otra ficha"
                                AccionFicha.Reactivar -> "↻ Reactivar ${ctx.terminologiaPaciente.paciente}"
                                AccionFicha.InvitarWhatsApp -> "💬 Invitar al portal por WhatsApp"
                                AccionFicha.CopiarPortal -> "🔗 Copiar enlace del portal"
                                AccionFicha.DarDeBaja -> "Dar de baja al ${ctx.terminologiaPaciente.paciente}"
                            }
                        },
                        rojo = { it == AccionFicha.DarDeBaja },
                        descripcion = "Más acciones del ${ctx.terminologiaPaciente.paciente}",
                        onAccion = { a ->
                            when (a) {
                                AccionFicha.Agendar -> {
                                    // Nueva cita con el paciente ya elegido (como «📅 Agendar ▾» web).
                                    val hoy = pe.saniape.app.data.staff.hoyClinicaIso()
                                    crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                        tipo = "Consulta", pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                        fecha = hoy,
                                        hora = pe.saniape.app.data.staff.horaInicialNuevaCita(hoy, hoy, pe.saniape.app.ui.proximaHoraEnPunto()),
                                        terapeutaId = ctx.miTerapeutaId,
                                    )
                                }
                                AccionFicha.Historia -> historiaAbierta = true
                                AccionFicha.Editar -> editandoPaciente = true
                                AccionFicha.Filiacion -> verFiliacion = true
                                AccionFicha.QrDatos -> verQrDatos = true
                                AccionFicha.Consentimiento -> verConsentimiento = true
                                AccionFicha.Fusionar -> verFusionar = true
                                AccionFicha.InvitarWhatsApp -> {
                                    val msg = "Hola ${paciente.nombre.split(" ").first()}, accede a tu portal para ver tus citas y tu tratamiento: $link"
                                    val tel = paciente.telefono.orEmpty().filter { it.isDigit() }
                                    val wa = pe.saniape.app.data.staff.numeroWhatsApp(tel, pe.saniape.app.data.staff.paisActivo())
                                    acciones.abrirUrl(pe.saniape.app.ui.urlWhatsApp(wa, msg))
                                }
                                AccionFicha.CopiarPortal -> acciones.copiarTexto(link, "Enlace del portal")
                                AccionFicha.Reactivar -> scope.launch {
                                    // Reactivar por el endpoint compartido con la web: el
                                    // estado de vuelta lo decide el servidor por su historia
                                    // (antes era siempre 'Nuevo', aunque tuviera un plan en curso).
                                    val r = pe.saniape.app.data.staff.ReactivarRepo.reactivar(paciente.id)
                                    if (r.ok) pe.saniape.app.ui.Toaster.exito("${tpl.Paciente} reactivado" + (r.estado?.let { " · $it" } ?: ""))
                                    else pe.saniape.app.ui.Toaster.error(r.error ?: "No se pudo reactivar")
                                    recargar()
                                }
                                // Dar de baja se confirma (antes se ejecutaba de un toque).
                                AccionFicha.DarDeBaja -> confirmarBaja = true
                            }
                        },
                        disparador = { abrir ->
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(c.sobreNavy.copy(alpha = 0.15f))
                                    .semantics { contentDescription = "Más acciones del ${ctx.terminologiaPaciente.paciente}"; role = Role.Button }
                                    .clickable { abrir() },
                                contentAlignment = Alignment.Center,
                            ) { Text("⋯", color = c.sobreNavy, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                        },
                    )
                }
            }


            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sania.dim.xl)) {
                // ── Cabecera: nombre + semáforo + estado ──
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(flagColor))
                    Spacer(Modifier.width(Sania.dim.sm))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(paciente.nombre, color = c.texto, fontSize = Sania.txt.titulo, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f, fill = false))
                        // "Menor" / "Con apoderado" junto al nombre.
                        paciente.badgeApoderado?.let {
                            Spacer(Modifier.width(6.dp))
                            BadgeApoderado(it)
                        }
                        if (paciente.esEjemplo) {
                            Spacer(Modifier.width(6.dp))
                            BadgeEjemplo()
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(estado.bg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(paciente.estado ?: "—", color = estado.fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Ficha dada de baja: aviso rojo arriba (como la web). Se consulta, no se registra.
                if (pe.saniape.app.data.staff.fichaInactiva(paciente.estado)) {
                    Spacer(Modifier.height(Sania.dim.sm))
                    AvisoFichaInactiva(puedeReactivar = verContacto)
                }

                // 🏷️ Etiquetas (grupos del paciente; en Pacientes se filtra por ellas). Como la web.
                val editaEtiquetas = ctx.puede("pacientes") && !pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                if (paciente.etiquetas.isNotEmpty() || editaEtiquetas) {
                    Spacer(Modifier.height(Sania.dim.sm))
                    EtiquetasFicha(paciente.id, paciente.etiquetas, editaEtiquetas) { nuevas ->
                        paciente = paciente.copy(etiquetas = nuevas)
                        onHuboCambios()
                    }
                }

                // Estética: fototipo y contraindicaciones a la vista desde cualquier pestaña
                // (gemelo de AlertasEstetica.tsx). Sale de los campos propios de la clínica.
                if (esPacienteEstetica && verHc) {
                    var camposAlerta by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
                    // El fototipo también sale de la escala Fitzpatrick aplicada (manda sobre el campo).
                    var fototipoEscala by remember(paciente.id) { mutableStateOf<String?>(null) }
                    LaunchedEffect(paciente.id) {
                        if (paciente.camposCustom.isNotEmpty()) {
                            camposAlerta = runCatching { PacientesRepo.camposPaciente() }.getOrDefault(emptyList()).map { it.id to it.nombre }
                        }
                        fototipoEscala = pe.saniape.app.data.staff.EscalasCierreRepo.fototipoDelPaciente(paciente.id)
                    }
                    val alertas = pe.saniape.app.data.staff.alertasEstetica(camposAlerta, paciente.camposCustom, fototipoEscala)
                    if (alertas.isNotEmpty()) {
                        Spacer(Modifier.height(Sania.dim.sm))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            alertas.forEach { a ->
                                val (fg, bg) = when (a.tono) {
                                    pe.saniape.app.data.staff.TonoAlerta.RIESGO -> c.error to c.errorBg
                                    pe.saniape.app.data.staff.TonoAlerta.AVISO -> c.pend to c.pendBg
                                    pe.saniape.app.data.staff.TonoAlerta.INFO -> c.info to c.infoBg
                                }
                                Text("${a.icono} ${a.texto}", color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(bg)
                                        .padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                }

                // «En tratamiento» sin nada en curso: el tratamiento terminó y falta el alta
                // (gemelo de lib/tratamiento-sin-alta.ts). No cambia el estado: lo dice y ofrece el alta.
                pe.saniape.app.data.staff.tratamientoPendienteDeAlta(
                    paciente.estado, paciente.tratamientos.map { Triple(it.id, it.estado, it.fechaInicio) },
                )?.let { idAlta ->
                    Spacer(Modifier.height(Sania.dim.sm))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.pendBg)
                            .border(1.dp, c.pend, RoundedCornerShape(Sania.shape.sm.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Tratamiento terminado · falta dar de alta", color = c.texto, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (ctx.puede("sesiones")) {
                            Text("✓ Dar de alta", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                    .clickable { tab = "atenciones"; altaPedida = idAlta to ((altaPedida?.second ?: 0) + 1) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp))
                        }
                    }
                }

                // Fisio (M10): faltas SIN aviso ("No asistió"). Solo visibilidad; los datos
                // ya vienen con las citas de los hitos (sin consulta extra).
                val faltas = hitos?.faltasSinAviso ?: 0
                if (faltas > 0 && (ctx.mapaFisio.solo || paciente.tratamientos.any { tratEsFisio(it) })) {
                    Spacer(Modifier.height(Sania.dim.sm))
                    pe.saniape.app.ui.clinica.fisio.AvisoFaltasSinAviso(faltas)
                }

                // Datos: edad · ocupación
                val datos = listOfNotNull(
                    paciente.edad?.let { "$it años" },
                    paciente.ocupacion,
                ).joinToString(" · ")
                if (datos.isNotBlank()) {
                    Text(datos, color = c.textoSuave, fontSize = Sania.txt.cuerpo,
                        modifier = Modifier.padding(top = 4.dp))
                }

                // Apoderado (menor / adulto con representante) + aviso si falta.
                if (paciente.badgeApoderado != null || !paciente.apoderadoNombre.isNullOrBlank()) {
                    Spacer(Modifier.height(Sania.dim.sm))
                    TarjetaApoderadoFicha(paciente, verContacto)
                }

                // Contacto (con 'datos_personales'): teléfono con 📞/💬
                if (verContacto) {
                    paciente.telefono?.takeIf { it.isNotBlank() }?.let { tel ->
                        Spacer(Modifier.height(Sania.dim.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotonContacto("📞 Llamar", c.navy) { acciones.abrirUrl("tel:${tel.filter { ch -> ch.isDigit() }}") }
                            BotonContacto("💬 WhatsApp", androidx.compose.ui.graphics.Color(0xFF25D366)) {
                                val n = pe.saniape.app.data.staff.numeroWhatsApp(tel, pe.saniape.app.data.staff.paisActivo())
                                acciones.abrirUrl("https://wa.me/$n")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Sania.dim.lg))

                // ── Stat cards: Progreso · Saldo · Próxima cita · Última atención ──
                // Saldo GENERAL del paciente (todos sus tratamientos): acordado − pagado.
                val saldo = saldoPendiente
                // Stat card ADAPTATIVA (evita un número sumado confuso con multi-tratamiento):
                //  - 1 solo tratamiento por sesiones activo → PROGRESO "N/M ses."
                //  - varios tratamientos activos → ATENCIONES "N activos"
                //  - solo consultas (sin sesiones) → EN CONTROL
                //  - nada → ESTADO del paciente
                val activos = paciente.tratamientos.filter { it.estado == "Activo" }
                val activosSesion = activos.filter { !it.esConsulta }
                val (statLabel, statValor, statColor) = when {
                    activosSesion.size == 1 -> {
                        val t = activosSesion.first()
                        Triple("PROGRESO", "${t.sesionesCompletadas}/${t.totalSesiones} ses.",
                            if (t.sesionesCompletadas >= t.totalSesiones) c.ok else c.navy)
                    }
                    activos.size > 1 -> Triple("ATENCIONES", "${activos.size} activos", c.navy)
                    activos.size == 1 && activos.first().esConsulta -> Triple("ATENCIÓN", "En control", c.navy)
                    else -> Triple("ESTADO", paciente.estado ?: "—", c.navy)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard(statLabel, statValor, statColor, Modifier.weight(1f))
                    if (ctx.puede("pagos")) {
                        // Tocable: abre el resumen de pagos (lo que era la pestaña 💰 Pagos).
                        StatCard(
                            "SALDO PENDIENTE",
                            when { saldo == null -> "…"; saldo > 0.005 -> "${simboloMoneda(moneda)} ${formatoMonto(saldo)}"; else -> "${simboloMoneda(moneda)} 0.00" },
                            if (saldo != null && saldo > 0.005) c.error else c.ok, Modifier.weight(1f),
                            onClick = { pagosAbierto = true }, pista = "Ver pagos ›",
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
                // Pagó de más en algún tratamiento: se ve, sin mezclarlo con la deuda.
                if (ctx.puede("pagos") && saldoAFavor > 0.005) {
                    Spacer(Modifier.height(6.dp))
                    Text("💚 A favor ${simboloMoneda(moneda)} ${formatoMonto(saldoAFavor)}", color = c.ok, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
                if (ctx.puede("citas")) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard("PRÓXIMA CITA",
                            hitos?.proximaCitaFecha?.let { "$it ${hitos?.proximaCitaHora ?: ""}".trim() } ?: "Sin citas",
                            c.navy, Modifier.weight(1f))
                        StatCard("ÚLTIMA ATENCIÓN", hitos?.ultimaAtencionFecha ?: "—", c.textoSuave, Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(Sania.dim.lg))

                // ── Recordatorios de recepción (banner ámbar por tratamiento, solo gestor) ──
                if (ctx.esGestor) {
                    paciente.tratamientos.filter { !it.notaRecepcion.isNullOrBlank() }.forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = Sania.dim.sm)
                                .clip(RoundedCornerShape(Sania.shape.md.dp))
                                .background(c.pendBg).border(1.dp, c.pend, RoundedCornerShape(Sania.shape.md.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text("📌", fontSize = 16.sp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("RECORDATORIO · ${t.procedimiento ?: t.especialidadNombre ?: "Tratamiento"}",
                                    color = c.pend, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                                Text(t.notaRecepcion ?: "", color = c.texto, fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 2.dp))
                            }
                            Text("✏", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp)
                                .clickable { notaRecModal = t.id to (t.notaRecepcion ?: "") })
                            // Borrar el recordatorio se confirma (antes, el ✕ borraba de un toque).
                            Text("✕", fontSize = 14.sp, color = c.textoSuave, modifier = Modifier
                                .semantics { contentDescription = "Borrar recordatorio"; role = Role.Button }
                                .clickable { borrarRecordatorio = t.id }.padding(horizontal = 6.dp))
                        }
                    }
                }

                val fotosFicha = esPacienteEstetica && verHc && recordarFotosActivas(ctx.can("fotosEvolutivas")) == true
                // ── Tabs: Atenciones · Exámenes · Pagos(perm) · Resumen ──
                val tabs = buildList {
                    add("atenciones" to "🩺 Atenciones")
                    add("examenes" to "🔬 Exámenes")
                    // SOLO pacientes dentales (`esOdontologia`, arriba). Una
                    // clínica de fisio o estética nunca ve esta pestaña, y en
                    // una mixta tampoco el paciente que solo es de fisio.
                    if (esOdontologia) add("odontograma" to "🦷 Odontograma")
                    // 😁 SOLO ortodoncia (dental + servicio/especialidad de ortodoncia o plan guardado).
                    if (esPacienteOrtodoncia) add("ortodoncia" to "😁 Ortodoncia")
                    // SOLO pacientes de fisioterapia (`esPacienteFisio`, arriba).
                    if (esPacienteFisio) add("evaluacion" to "📏 Evaluación")
                    // 🏠 Ejercicios de apoyo: mismo candado que la 📏 (solo fisioterapia).
                    if (esPacienteFisio) add("ejercicios" to "🏠 Ejercicios")
                    // SOLO pacientes de nutrición (`esPacienteNutricion`, arriba).
                    if (esPacienteNutricion) add("medidas" to "⚖️ Medidas")
                    // 🥗 Plan alimentario: mismo candado que ⚖️ Medidas (solo nutrición).
                    if (esPacienteNutricion) add("plan" to "🥗 Plan alimentario")
                    // SOLO pacientes de estética (`esPacienteEstetica`): el mapa facial de cada sesión.
                    if (esPacienteEstetica) add("aplicaciones" to "💉 Aplicaciones")
                    // 📷 Fotos (estética): el antes/después de todos sus tratamientos en un solo lugar.
                    if (fotosFicha) add("fotos" to "📷 Fotos")
                    // SOLO pacientes de podología (`esPacientePodologia`): mapa del pie + riesgo IWGDF.
                    if (esPacientePodologia) add("evaluacion_pie" to "🦶 Evaluación del pie")
                    // SOLO pacientes de reumatología: mapa articular + actividad (CDAI / DAS28).
                    if (esPacienteReuma) add("evaluacion_articular" to "🦴 Evaluación articular")
                    // 💉 Infiltraciones articulares: mapa para elegir varias + sustancia, dosis, EVA, lote.
                    if (accesoInfilt != null) add("infiltraciones" to "💉 Infiltraciones")
                    // SOLO pacientes de audiología: el recorrido de la evaluación auditiva y su audiograma.
                    if (esPacienteAudiologia) add("evaluacion_auditiva" to "👂 Evaluación auditiva")
                    // SOLO pacientes de pediatría (`esPacientePediatria`): curvas OMS + 💉 carné de vacunas.
                    if (esPacientePediatria) add("crecimiento" to "👶 Crecimiento")
                    // SOLO pacientes de gineco-obstetricia (`esPacienteGineco`): el carné perinatal.
                    if (esPacienteGineco) add("embarazo" to "🤰 Embarazo")
                    // SOLO pacientes de especialidades que recetan (`esPacienteReceta`).
                    // + documentos médicos (informe/descanso/orden) en clínicas médicas.
                    // + 🧠 certificados de salud mental (psiquiatría / psicología).
                    if (esPacienteReceta || esPacienteDocs || esPacienteSaludMental) {
                        add("recetas" to pe.saniape.app.data.staff.etiquetaPestanaRecetas(esPacienteReceta, esPacienteDocs, esPacienteSaludMental))
                    }
                    // SOLO pacientes capilares (`esPacienteCapilar`). 💇 y no 🔬: 🔬 ya es Exámenes.
                    if (esPacienteCapilar) add("tricoscopia" to "💇 Tricoscopía")
                    // 📝 Indicaciones para casa: TODO paciente (todas las especialidades),
                    // después de las de la especialidad y antes de Pagos/Resumen (como la web).
                    // 📝 y no 📋: 📋 ya es Resumen en esta misma barra.
                    add("indicaciones" to "📝 Indicaciones")
                    // 🧾 Presupuestos: TODAS las especialidades (ver: sesiones, pagos o
                    // pacientes, como el API). Sin plan Premium se ve con 🔒.
                    if (pe.saniape.app.data.staff.puedeVerPresupuestos { ctx.puede(it) }) add("presupuestos" to "🧾 Presupuestos")
                    // 🛍️ Compras: los productos recomendados y su proforma (24/11/2026, como la web:
                    // pagos o sesiones, y el plan con productos).
                    if ((ctx.puede("pagos") || ctx.puede("sesiones")) && ctx.can("productos")) add("compras" to "🛍️ Compras")
                    // (💰 Pagos ya no es pestaña: solo resumía y decía «el detalle… en Atenciones».
                    //  El resumen se abre tocando la tarjeta SALDO; el cobro sigue en Atenciones.)
                    add("resumen" to "📋 Resumen")
                }.let { todas ->
                    // Sin 'historia_clinica' quedan solo las pestañas operativas: las
                    // clínicas (🔬, 🦷, 📏, recetas, evaluaciones…) no se ofrecen vacías.
                    if (verHc) todas else todas.filter { (k, _) -> k in PESTANAS_SIN_HISTORIA }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tabs.forEach { (key, label) ->
                        val activo = tabVisible == key
                        val anclaTab = when (key) {
                            "odontograma" -> "ficha.tab_odontograma"
                            "evaluacion" -> "ficha.tab_evaluacion"
                            else -> null
                        }
                        Box(
                            (if (anclaTab != null) Modifier.tourAncla(anclaTab) else Modifier)
                                .clip(RoundedCornerShape(Sania.shape.pill.dp))
                                .background(if (activo) c.navy else c.superficie)
                                .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
                                .clickable {
                                    tab = key
                                    if (key != "ejercicios") indicarEjercicios = null
                                    flujoNutri = flujoNutri.alCambiarTab(key)
                                    flujoInd = flujoInd.alCambiarTab(key)
                                    if (key != "ortodoncia") flujoOrto = null
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text(label, color = if (activo) c.sobreNavy else c.texto, fontSize = 12.sp,
                            fontWeight = if (activo) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(Sania.dim.md))

                // Lo clínico oculto se avisa UNA vez, aquí, y no en cada tarjeta.
                if (!verHc) {
                    pe.saniape.app.ui.clinica.AvisoHistoriaClinicaOculta()
                    Spacer(Modifier.height(Sania.dim.md))
                }

                // Aviso discreto mientras se re-carga tras una acción: el contenido sigue
                // visible (no se vacía la ficha), solo señalamos que hay algo en curso para
                // que no dé la impresión de que la app se quedó pegada.
                if (actualizando && !cargando) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        CircularProgressIndicator(color = c.navy, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Actualizando…", color = c.textoSuave, fontSize = Sania.txt.pequeno)
                    }
                }

                // «＋ Ampliar» / «✓ Dar de alta» desde la agenda: se vuelve a comprobar
                // aquí (permiso, ficha activa, tratamiento sin alta), como la web.
                LaunchedEffect(cargando, accionPendiente) {
                    val ap = accionPendiente ?: return@LaunchedEffect
                    if (cargando) return@LaunchedEffect
                    accionPendiente = null
                    val t = paciente.tratamientos.find { it.id == ap.tratamientoId }
                    if (t == null || !pe.saniape.app.data.staff.puedeAbrirAccionTratamiento(
                            t.estado, ctx.puede("sesiones"), pe.saniape.app.data.staff.fichaInactiva(paciente.estado))
                    ) {
                        pe.saniape.app.ui.Toaster.info("Ese tratamiento ya no admite este cambio: revísalo en la ficha.")
                        return@LaunchedEffect
                    }
                    when (ap.accion) {
                        pe.saniape.app.data.staff.AccionTratamientoFicha.AMPLIAR -> { ampliarSugeridas = null; ampliarTratamiento = t }
                        pe.saniape.app.data.staff.AccionTratamientoFicha.ALTA -> altaPedida = t.id to ((altaPedida?.second ?: 0) + 1)
                    }
                }
                if (cargando) {
                    // Andamio de la ficha (encabezado + las 4 tarjetas + contenido)
                    // en vez de un aro: la ficha es la pantalla más pesada y su
                    // espera es la que más se nota.
                    CargandoFicha()
                } else AnimatedContent(
                    targetState = tabVisible,
                    // Cambiar de pestaña con desvanecido: el contenido de una ficha
                    // clínica es denso, y el corte seco hace perder el punto donde
                    // uno estaba mirando.
                    transitionSpec = { aparecer() togetherWith desaparecer() },
                    label = "tabFicha",
                ) { actual -> when (actual) {
                    "atenciones" -> ContenidoAtenciones(
                        ctx = ctx, paciente = paciente, hitos = hitos,
                        recargaToken = recargarToken,
                        onVerConsulta = { consultaAbierta = it },
                        tratEsDental = tratEsDental,
                        tratEsFisio = tratEsFisio,
                        onNuevoPaquete = { renovarDesde = it },
                        procsEvalPsico = procsEvalPsico,
                        onEvaluacionPsico = { evalPsicoAbierta = it.id to kotlinx.datetime.Clock.System.now().toEpochMilliseconds() },
                        onCompletarSesion = { ses, anterior, tecSug, trat -> completarSesion = CompletarSesionReq(ses, anterior, tecSug, trat) },
                        recetaDe = recetaEnTarjeta,
                        onRecargar = { recargar() },
                        onEditarTrat = { editarTratamiento = it },
                        onAmpliarTrat = { ampliarSugeridas = null; ampliarTratamiento = it },
                        onAmpliarTratCon = { t, n -> ampliarSugeridas = n; ampliarTratamiento = t },
                        onCambiarEstadoTrat = { tId, est -> scope.launch {
                            val ok = PacientesRepo.cambiarEstadoTratamiento(tId, est)
                            if (ok) pe.saniape.app.ui.Toaster.exito("Tratamiento actualizado") else pe.saniape.app.ui.Toaster.error("No se pudo actualizar")
                            recargar()
                        } },
                        onCrearSesion = { crearSesionEn = it },
                        onNuevoTratamiento = { creandoTratamiento = true },
                        onEditarCita = { editarCitaHito = it },
                        onDerivar = { derivarTrat = it },
                        // Derivar solo si hay plan Premium Y la clínica tiene >1 especialidad.
                        puedeDerivar = ctx.can("derivaciones") && especialidadesClinica.size > 1,
                        // Agendar control: cita vinculada AL TRATAMIENTO de origen (trazabilidad).
                        onAgendarControl = { t ->
                            // La fecha del próximo control anotado en el tratamiento (si
                            // no hay o ya pasó, hoy) y su profesional.
                            val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
                            val fechaCtl = pe.saniape.app.data.staff.fechaParaAgendarControl(t.proximoControl, hoyCtl)
                            crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                tipo = "Consulta",
                                pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                fecha = fechaCtl,
                                hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fechaCtl, hoyCtl, pe.saniape.app.ui.proximaHoraEnPunto()),
                                terapeutaId = t.terapeutaId,
                                especialidadId = especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                                tratamientoId = t.id,
                            )
                        },
                        // Registrar atención (clínico): diagnóstico/medicación/próximo control.
                        onRegistrarAtencion = { registrarAtencion = it },
                        soloLectura = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                        altaPedida = altaPedida,
                        pagoPedido = pagoPedido,
                        // Alta hecha → ofrecer la encuesta (solo con teléfono y enlace, como la web).
                        onAltaHecha = { t ->
                            scope.launch {
                                val tel = paciente.telefono
                                if (pe.saniape.app.data.staff.enlaceWhatsAppSede(tel) == null) return@launch
                                val token = PacientesRepo.encuestaToken(t.id) ?: return@launch
                                ofrecerEncuesta = pe.saniape.app.data.staff.enlaceWhatsAppSede(
                                    tel, pe.saniape.app.data.staff.textoEncuestaAlta(paciente.nombre, token),
                                )
                            }
                        },
                    )
                    "examenes" -> {
                        if (subiendo) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                                CircularProgressIndicator(color = c.navy, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Subiendo archivo…", color = c.textoSuave, fontSize = Sania.txt.pequeno)
                            }
                        }
                        ContenidoExamenes(
                            ctx = ctx, paciente = paciente, acciones = acciones,
                            onAbrirSubida = { categoria, solId, tratId, tipo, camara -> subirDoc = SubidaDoc(categoria, solId, tratId, tipo, camara) },
                            recargaToken = recargarToken,
                        )
                    }
                    "compras" -> if ((ctx.puede("pagos") || ctx.puede("sesiones")) && ctx.can("productos")) {
                        ContenidoCompras(pacienteId = paciente.id)
                    }
                    "resumen" -> ContenidoResumen(
                        ctx = ctx, paciente = paciente, acciones = acciones,
                        onEditarClinico = { editarClinico = true },
                        procsEvalPsico = procsEvalPsico,
                        onVerHistoria = { historiaAbierta = true },
                    )
                    // Doble candado, como la 🦷: sin recetas en el paciente no se monta.
                    "recetas" -> if (esPacienteReceta || esPacienteDocs || esPacienteSaludMental) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (esPacienteReceta) ContenidoRecetasFicha(
                                ctx = ctx, pacienteId = paciente.id,
                                fichaInactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                                acciones = acciones,
                            )
                            if (esPacienteDocs) ContenidoDocumentosMedicos(
                                ctx = ctx, pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                fichaInactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                                acciones = acciones,
                            )
                            if (esPacienteSaludMental) pe.saniape.app.ui.clinica.certificados.ContenidoCertificadosSaludMental(
                                ctx = ctx, pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                fichaInactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                                acciones = acciones,
                            )
                        }
                    }
                    // Doble candado: aunque `tab` quedara en "odontograma" por
                    // un estado viejo, sin odontología no se monta.
                    // 📏 Evaluación fisio: consulta SOLO al abrirse (la monta este `when`).
                    "evaluacion" -> if (esPacienteFisio) {
                        pe.saniape.app.ui.clinica.fisio.EvaluacionFisioTab(
                            pacienteId = paciente.id,
                            tratamientos = paciente.tratamientos.map {
                                pe.saniape.app.ui.clinica.fisio.TratamientoEval(
                                    it.id, it.procedimiento ?: it.especialidadNombre ?: "Tratamiento", it.citaOrigenId,
                                )
                            },
                            textoRegion = paciente.diagnostico,
                            puedeEditar = ctx.puede("sesiones") && !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            miTerapeutaId = ctx.miTerapeutaId,
                        )
                    }
                    // ⚖️ Medidas (nutrición): consulta SOLO al abrirse. Escribe quien puede
                    // 'pacientes' o 'sesiones' (como el API); el resto la ve en solo lectura.
                    "medidas" -> if (esPacienteNutricion) {
                        pe.saniape.app.ui.clinica.nutricion.MedidasNutricionTab(
                            pacienteId = paciente.id,
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) &&
                                !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            edad = pe.saniape.app.data.staff.edadDe(
                                paciente.fechaNacimiento, paciente.edad, pe.saniape.app.data.staff.hoyClinicaIso(),
                            ),
                            citaId = flujoNutri.citaId,
                            abrirAlInicio = flujoNutri.abrirMedidas,
                            onAbiertoAlInicio = { flujoNutri = flujoNutri.consumido() },
                            onContinuarPlan = {
                                flujoNutri = flujoNutri.continuarConPlan()
                                tab = "plan"
                            },
                        )
                    }
                    // 🥗 Plan alimentario (nutrición): consulta SOLO al abrirse, como ⚖️ Medidas.
                    // Mismo permiso que el API; el resto lo ve (e imprime) en solo lectura.
                    "plan" -> if (esPacienteNutricion) {
                        pe.saniape.app.ui.clinica.nutricion.PlanAlimentarioTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            edad = pe.saniape.app.data.staff.edadDe(
                                paciente.fechaNacimiento, paciente.edad, pe.saniape.app.data.staff.hoyClinicaIso(),
                            ),
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) &&
                                !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            // El del apoderado si recibe los avisos (gemelo de `telefonoParaAvisos`).
                            telefono = pe.saniape.app.data.staff.telefonoParaAvisos(
                                paciente.telefono, paciente.apoderadoTelefono, paciente.apoderadoRecibeAvisos,
                            ),
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            citaId = flujoNutri.citaId,
                            abrirNuevo = flujoNutri.abrirPlan,
                            onAbiertoNuevo = { flujoNutri = flujoNutri.consumido() },
                            clinicaId = ctx.clinicaId,
                            // Sin una próxima cita: "📅 Agendar siguiente control" (el agendar de siempre).
                            // Recepción ('agendar') o la nutricionista con SU paciente: el mismo
                            // criterio que /api/staff/cita/crear (ofreceAgendarControlNutri).
                            onAgendarControl = agendarControlNutri.takeIf {
                                hitos != null && pe.saniape.app.data.staff.ofreceAgendarControlNutri(
                                    puedeAgendar = ctx.puede("agendar"),
                                    puedeSesiones = ctx.puede("sesiones"),
                                    miTerapeutaId = ctx.miTerapeutaId,
                                    atendioAntes = atendioNutri,
                                    soloLectura = false,
                                    inactivo = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                                    citasPorDelante = if (hitos?.proximaCitaFecha != null) 1 else 0,
                                )
                            },
                        )
                    }
                    // 📝 Indicaciones para casa (todas las especialidades): consulta SOLO al
                    // abrirse. Mismo permiso que el API; el resto la ve (e imprime) en solo lectura.
                    // 🧾 Presupuestos (todas las especialidades): consulta SOLO al abrirse.
                    "presupuestos" -> if (pe.saniape.app.data.staff.puedeVerPresupuestos { ctx.puede(it) }) {
                        pe.saniape.app.ui.clinica.presupuestos.PresupuestosTab(
                            ctx = ctx,
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            telefono = pe.saniape.app.data.staff.telefonoParaAvisos(
                                paciente.telefono, paciente.apoderadoTelefono, paciente.apoderadoRecibeAvisos,
                            ),
                            pais = pe.saniape.app.data.staff.paisDeFila(sedePaciente),
                            moneda = moneda,
                            zona = ctx.zonaDeSede(sedePaciente),
                            inactivo = pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            citaId = flujoPresu.first,
                            especialidadId = paciente.tratamientos.mapNotNull { it.especialidadId }.distinct().singleOrNull(),
                            abrirNuevo = flujoPresu.second,
                            onAbiertoNuevo = { flujoPresu = flujoPresu.first to false },
                            onCambioFuerte = { recargar() },
                            onAgendar = { pf -> crearCita = pf },
                            careta = esPacienteEstetica,
                        )
                    }
                    "indicaciones" -> {
                        // La especialidad de la hoja: la de la cita de la agenda o, si el
                        // paciente tiene UNA sola entre sus tratamientos, esa.
                        val espsPac = paciente.tratamientos.mapNotNull { t ->
                            t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id
                        }.distinct()
                        pe.saniape.app.ui.clinica.indicaciones.IndicacionesTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) &&
                                !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            telefono = pe.saniape.app.data.staff.telefonoParaAvisos(
                                paciente.telefono, paciente.apoderadoTelefono, paciente.apoderadoRecibeAvisos,
                            ),
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            clinicaId = ctx.clinicaId,
                            especialidadId = flujoInd.especialidadId ?: espsPac.singleOrNull(),
                            citaId = flujoInd.citaId,
                            servicio = flujoInd.servicio,
                            plantillaClave = flujoInd.plantillaClave,
                            abrirNuevo = flujoInd.abrirNuevo,
                            onAbiertoNuevo = { flujoInd = flujoInd.consumido() },
                            onGuardadaNueva = { flujoInd = flujoInd.trasGuardar() },
                        )
                    }
                    // 💇 Tricoscopía (capilar): consulta SOLO al abrirse. Escribe quien puede
                    // 'pacientes' o 'sesiones' (como el API) con la ficha activa.
                    "tricoscopia" -> if (esPacienteCapilar) {
                        // Los tratamientos capilares (el activo más reciente primero): la
                        // evaluación se vincula al primero, como la web.
                        val capilares = paciente.tratamientos
                            .filter { t ->
                                t.estado != "Eliminado" && pe.saniape.app.data.staff.citaEsCapilar(
                                    ctx.mapaCapilar,
                                    especialidadServicioId = t.especialidadId
                                        ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                                    especialidadesProfesional = t.especialidadesProfesional,
                                )
                            }
                            .sortedWith(compareByDescending<TratamientoPaciente> { it.estado == "Activo" }
                                .thenByDescending { it.fechaInicio ?: it.createdAt.orEmpty() })
                        pe.saniape.app.ui.clinica.capilar.TricoscopiaTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            puedeEditar = puedeTricoscopia && !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            tratamientos = capilares.map { t ->
                                pe.saniape.app.ui.clinica.capilar.TratamientoCapilar(
                                    id = t.id,
                                    nombre = listOfNotNull(
                                        t.procedimiento ?: "Tratamiento",
                                        t.fechaInicio?.let { "desde ${pe.saniape.app.ui.clinica.historia.fechaHc(it)}" },
                                    ).joinToString(" · "),
                                    activo = t.estado == "Activo",
                                )
                            },
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            // Flujo #4 (gemelo web): las UF de la estimación abren Nuevo tratamiento
                            // con el servicio de trasplante, por Unidades, cantidad y precio.
                            onCrearPlanUF = if (ctx.puede("sesiones")) ({ uf ->
                                scope.launch {
                                    val procs = runCatching { PacientesRepo.procedimientos() }.getOrDefault(emptyList())
                                    planUF = pe.saniape.app.data.staff.planDesdeTricoscopia(uf, procs)
                                }
                            }) else null,
                        )
                    }
                    // 🏠 Ejercicios de apoyo (fisio): consulta SOLO al abrirse, como la 📏.
                    "ejercicios" -> if (esPacienteFisio) {
                        // Los tratamientos de fisioterapia del paciente. Si ninguno se reconoce
                        // como tal (servicio sin especialidad: el paciente es de fisio por su cita
                        // o por quien lo mira), valen todos — como la web: mejor ofrecer de más
                        // que dejar al fisio sin sesiones a las que indicarle.
                        val deFisio = paciente.tratamientos.filter { tratEsFisio(it) }.ifEmpty { paciente.tratamientos }
                        pe.saniape.app.ui.clinica.fisio.EjerciciosApoyoTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            // Para "Enviar por WhatsApp" (como la web y la encuesta del alta);
                            // sin un celular válido se copia el mensaje con el enlace.
                            pacienteTelefono = paciente.telefono,
                            clinicaId = ctx.clinicaId,
                            clinicaNombre = ctx.clinicaNombre,
                            puedeEditar = ctx.puede("sesiones") && !pe.saniape.app.data.staff.fichaInactiva(paciente.estado),
                            tratamientos = deFisio.map {
                                pe.saniape.app.data.staff.TratamientoDestino(
                                    it.id, it.procedimiento ?: it.especialidadNombre ?: "Tratamiento", it.estado.orEmpty(),
                                )
                            },
                            recargaToken = recargarToken,
                            indicarAlAbrir = indicarEjercicios,
                            // Cabecera de la hoja "🖨 Imprimir / PDF" (como la web).
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            pacienteDocumento = paciente.dni,
                        )
                    }
                    // 🦴 Evaluación articular (reumatología): consulta SOLO al abrirse.
                    "evaluacion_auditiva" -> if (esPacienteAudiologia) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        pe.saniape.app.ui.clinica.audiologia.ContenidoEvaluacionAuditiva(
                            pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva,
                        )
                    } else Unit
                    "infiltraciones" -> if (accesoInfilt != null) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        pe.saniape.app.ui.clinica.reumatologia.InfiltracionesTab(
                            pacienteId = paciente.id,
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva &&
                                accesoInfilt == pe.saniape.app.data.staff.AccesoModulo.EDITAR,
                        )
                    } else Unit
                    "evaluacion_articular" -> if (esPacienteReuma) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        pe.saniape.app.ui.clinica.reumatologia.EvaluacionReumaTab(
                            pacienteId = paciente.id,
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva,
                        )
                    } else Unit
                    // 🦶 Evaluación del pie (podología): consulta SOLO al abrirse. Escribe quien
                    // puede 'pacientes' o 'sesiones' (como el API); el resto la ve e imprime.
                    "evaluacion_pie" -> if (esPacientePodologia) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        val editable = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva
                        pe.saniape.app.ui.clinica.podologia.EvaluacionPieTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            antecedentes = paciente.antecedentes,
                            diagnostico = paciente.diagnostico,
                            puedeEditar = editable,
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            clinicaId = ctx.clinicaId,
                            citaId = pieAlAbrir?.citaId,
                            abrirNuevo = flujoPie != null,
                            onNuevoAbierto = { flujoPie = null },
                            // "📅 Agendar próximo control": la fecha la pone la categoría IWGDF; va como
                            // la entrada del flujo, con quien evaluó y la especialidad de podología
                            // (gemelo de `agendarControlPodo`), en el formulario de cita de siempre.
                            onAgendarControl = { fechaCtl: String, ev: pe.saniape.app.data.staff.EvaluacionPodologica ->
                                val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
                                val espPodo = datosDentales.especialidadesDeQuienMira.firstOrNull { it in ctx.mapaPodologia.ids }
                                    ?: ctx.mapaPodologia.ids.firstOrNull()
                                crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                    tipo = pe.saniape.app.ui.clinica.podologia.tipoEntradaFlujo(ctx.flujo.usaConsulta, ctx.flujo.usaEvaluacion),
                                    pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                    fecha = fechaCtl,
                                    hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fechaCtl, hoyCtl, pe.saniape.app.ui.proximaHoraEnPunto()),
                                    terapeutaId = ev.terapeutaId ?: ctx.miTerapeutaId,
                                    especialidadId = espPodo,
                                )
                            }.takeIf { (ctx.puede("agendar") || ctx.puede("sesiones")) && !inactiva },
                            // "📝 Cuidado diario del pie diabético" (riesgo ≥ 2): la pestaña 📝 con la
                            // plantilla que sugiere ese servicio (se abre UNA vez).
                            onIndicacionesPieDiabetico = {
                                flujoInd = pe.saniape.app.data.staff.FlujoIndicacionesFicha(abrirNuevo = true, servicio = "Cuidado de pie diabético")
                                tab = "indicaciones"
                            }.takeIf { editable },
                        )
                    }
                    // 👶 Crecimiento (pediatría): consulta SOLO al abrirse (mediciones + vacunas).
                    // Escribe quien puede 'pacientes' o 'sesiones' (como los API); el resto la ve e imprime.
                    "crecimiento" -> if (esPacientePediatria) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        pe.saniape.app.ui.clinica.pediatria.CrecimientoTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            fechaNacimiento = paciente.fechaNacimiento,
                            sexo = sexoPaciente,
                            edadGestacional = egPaciente,
                            datosCurvaLeidos = datosCurvaLeidos,
                            onEgGuardada = { egPaciente = it },
                            onReintentarDatos = { recargar() },
                            puedeEditar = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva,
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            onSexoGuardado = { sexoPaciente = it },
                            onNacimientoGuardado = { f -> paciente = paciente.copy(fechaNacimiento = f); recargar() },
                        )
                    }
                    // 🤰 Embarazo (gineco-obstetricia): consulta SOLO al abrirse. Escribe quien
                    // puede 'pacientes' o 'sesiones' (como el API); el resto lo ve e imprime.
                    "embarazo" -> if (esPacienteGineco) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        val editable = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva
                        val espGineco = datosDentales.especialidadesDeQuienMira.firstOrNull { it in ctx.mapaGineco.ids }
                            ?: ctx.mapaGineco.ids.singleOrNull()
                        pe.saniape.app.ui.clinica.obstetricia.EmbarazoTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            pacienteEdad = paciente.edad,
                            pacienteTelefono = paciente.telefono,
                            pacienteTalla = paciente.talla,
                            puedeEditar = editable,
                            mapaGineco = ctx.mapaGineco,
                            especialidadId = espGineco,
                            // "Hoy" en la zona de la sede de la paciente (multipaís), como la API.
                            hoyDeSede = { sedeId -> pe.saniape.app.data.staff.hoyEnIso(ctx.zonaDeSede(sedeId)) },
                            clinicaId = ctx.clinicaId,
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            citaId = embarazoCitaId,
                            // "📅 Agendar próximo control" (gemelo de `agendarControlGineco`): la entrada del
                            // flujo, con la especialidad de gineco de quien mira (o la primera de la clínica).
                            onAgendarControl = { fechaCtl: String ->
                                val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
                                crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                    tipo = pe.saniape.app.ui.clinica.podologia.tipoEntradaFlujo(ctx.flujo.usaConsulta, ctx.flujo.usaEvaluacion),
                                    pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                    fecha = fechaCtl,
                                    hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fechaCtl, hoyCtl, pe.saniape.app.ui.proximaHoraEnPunto()),
                                    terapeutaId = ctx.miTerapeutaId,
                                    especialidadId = espGineco ?: ctx.mapaGineco.ids.firstOrNull(),
                                )
                            }.takeIf { (ctx.puede("agendar") || ctx.puede("sesiones")) && !inactiva },
                        )
                    }
                    // 💉 Aplicaciones (estética): consulta SOLO al abrirse. Mismo permiso que el API.
                    "aplicaciones" -> if (esPacienteEstetica) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        val editable = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva
                        val deEstetica = paciente.tratamientos.filter { t ->
                            pe.saniape.app.data.staff.citaEsEstetica(
                                ctx.mapaEstetica,
                                especialidadServicioId = t.especialidadId
                                    ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                                especialidadesProfesional = t.especialidadesProfesional,
                            )
                        }
                        pe.saniape.app.ui.clinica.estetica.AplicacionesTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            puedeEditar = editable,
                            mapaEstetica = ctx.mapaEstetica,
                            tratamientos = deEstetica.map {
                                pe.saniape.app.data.staff.TratamientoParaMapa(
                                    it.id, it.procedimiento ?: it.especialidadNombre ?: "Tratamiento", it.estado.orEmpty(),
                                    it.modalidad, it.unidadLabel, it.cantidadUnidades, it.precioUnitario,
                                )
                            },
                            nombresServicio = paciente.tratamientos.mapNotNull { t -> t.procedimientoId?.let { id -> t.procedimiento?.let { id to it } } }.toMap(),
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            clinicaId = ctx.clinicaId,
                            // 📝 Dejar indicaciones: la pestaña 📝 con la plantilla base del producto.
                            onDejarIndicaciones = { servicio: String?, citaId: String? ->
                                flujoInd = pe.saniape.app.data.staff.FlujoIndicacionesFicha(citaId = citaId, abrirNuevo = true, servicio = servicio)
                                tab = "indicaciones"
                            }.takeIf { editable },
                            // 🔢 Solo PRE-LLENA el formulario de editar tratamiento de siempre (como la
                            // web): el usuario revisa y guarda; el dinero no se toca acá. Mismo
                            // permiso que "✏ Editar" del tratamiento.
                            onUsarUnidades = { tratamientoId: String, cantidad: Int ->
                                paciente.tratamientos.firstOrNull {
                                    it.id == tratamientoId && it.tipo == pe.saniape.app.data.staff.TipoTratamiento.UNIDADES
                                }?.let { editarTratamiento = it.copy(cantidadUnidades = cantidad) }
                                Unit
                            }.takeIf { ctx.puede("sesiones") && !inactiva },
                            // 💰 Flujo #1 (gemelo web): fija cantidad y acordado (N × c/u) y abre el cobro
                            // en la tarjeta del tratamiento, con el saldo (editable al cobrar).
                            onCobrarUnidades = { tratamientoId: String, cantidad: Int, monto: Double ->
                                scope.launch {
                                    val ok = runCatching {
                                        PacientesRepo.editarTratamiento(tratamientoId, null, null, null, monto, cantidadUnidades = cantidad)
                                    }.getOrDefault(false)
                                    if (!ok) { pe.saniape.app.ui.Toaster.error("No se pudo preparar el cobro"); return@launch }
                                    // El cobro se abre cuando la ficha ya trae el acordado nuevo (su saldo
                                    // se precarga con él); si no llega a tiempo, se abre igual.
                                    cobroUnidadesPend = tratamientoId to monto
                                    recargar()
                                    kotlinx.coroutines.delay(3000)
                                    if (cobroUnidadesPend?.first == tratamientoId) abrirCobroUnidades(tratamientoId)
                                }
                                Unit
                            }.takeIf { ctx.puede("pagos") && ctx.puede("sesiones") && !inactiva },
                            citaInicial = flujoApli,
                            onCitaInicialUsada = { flujoApli = null },
                            // 📅 Agendar control tras el mapa (gemelo web): Nueva cita a N días.
                            onAgendarControl = { dias: Int, tratamientoId: String? ->
                                val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
                                val fechaCtl = pe.saniape.app.data.staff.sumarDiasIso(hoyCtl, dias)
                                val t = paciente.tratamientos.firstOrNull { it.id == tratamientoId }
                                val sigue = t != null && t.estado == "Activo" && t.usaSesiones && t.sesionesCompletadas < t.totalSesiones
                                crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                    tipo = if (sigue) "Sesión" else pe.saniape.app.ui.clinica.podologia.tipoEntradaFlujo(ctx.flujo.usaConsulta, ctx.flujo.usaEvaluacion),
                                    pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                    fecha = fechaCtl,
                                    hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fechaCtl, hoyCtl, pe.saniape.app.ui.proximaHoraEnPunto()),
                                    terapeutaId = t?.terapeutaId ?: ctx.miTerapeutaId,
                                    especialidadId = t?.especialidadId
                                        ?: especialidadesClinica.firstOrNull { it.nombre == t?.especialidadNombre }?.id
                                        ?: ctx.mapaEstetica.ids.firstOrNull(),
                                    tratamientoId = t?.id?.takeIf { sigue },
                                )
                            }.takeIf { ctx.puede("agendar") && !inactiva },
                        )
                    }
                    // 📷 Fotos (estética): la galería de cada tratamiento, el más reciente primero.
                    "fotos" -> if (fotosFicha) {
                        val ids = pe.saniape.app.data.staff.tratamientosParaFotos(
                            paciente.tratamientos.map { Triple(it.id, it.estado, it.fechaInicio) })
                        if (ids.isEmpty()) {
                            Text("Aún no hay tratamientos: las fotos se guardan dentro de cada tratamiento.",
                                color = c.textoSuave, fontSize = Sania.txt.cuerpo)
                        }
                        ids.forEach { id ->
                            val t = paciente.tratamientos.first { it.id == id }
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = Sania.dim.md).clip(RoundedCornerShape(Sania.shape.md.dp))
                                    .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
                            ) {
                                Text(t.procedimiento ?: t.especialidadNombre ?: "Tratamiento", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(listOfNotNull(t.estado, t.fechaInicio?.take(10)).joinToString(" · "), color = c.textoSuave, fontSize = 12.sp)
                                GaleriaFotos(pacienteId = paciente.id, tratamientoId = t.id, sesiones = emptyList())
                            }
                        }
                    }
                    // 😁 Ortodoncia: consulta SOLO al abrirse. Mismo permiso que el API.
                    "ortodoncia" -> if (esPacienteOrtodoncia) {
                        val inactiva = pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
                        val editable = (ctx.puede("pacientes") || ctx.puede("sesiones")) && !inactiva
                        val deOrto = paciente.tratamientos.filter { it.estado != "Eliminado" && tratEsOrto(it) }
                        // Multipaís (como la web): TODAS las sedes de la clínica, leídas una vez por
                        // sesión al abrir la pestaña; mientras tanto (o si falla), las del contexto.
                        var sedesTodas by remember(ctx.clinicaId) {
                            mutableStateOf(pe.saniape.app.data.staff.SedesClinicaRepo.enCache(ctx.clinicaId) ?: ctx.sedes)
                        }
                        if (ctx.multiSede) LaunchedEffect(ctx.clinicaId) {
                            pe.saniape.app.data.staff.SedesClinicaRepo.todas(ctx.clinicaId)?.let { sedesTodas = it }
                        }
                        val regPac = pe.saniape.app.data.staff.regionalDePaciente(ctx, sedesTodas, sedePaciente)
                        pe.saniape.app.ui.clinica.ortodoncia.OrtodonciaTab(
                            pacienteId = paciente.id,
                            pacienteNombre = paciente.nombre,
                            pacienteDocumento = paciente.dni,
                            puedeEditar = editable,
                            mapaDental = ctx.mapaDental,
                            mapaOrtodoncia = ctx.mapaOrtodoncia,
                            tratamientos = deOrto.map { t ->
                                pe.saniape.app.data.staff.TratamientoOrto(
                                    id = t.id, nombre = t.procedimiento ?: t.especialidadNombre ?: "Tratamiento", estado = t.estado,
                                    terapeutaId = t.terapeutaId,
                                    especialidadId = t.especialidadId ?: especialidadesClinica.firstOrNull { it.nombre == t.especialidadNombre }?.id,
                                    // Multipaís: su sede → la del paciente → la principal (nunca la activa).
                                    moneda = pe.saniape.app.data.staff.regionalDeTratamiento(ctx, sedesTodas, t.sedeId, sedePaciente).moneda,
                                )
                            },
                            nombresServicio = paciente.tratamientos.mapNotNull { t -> t.procedimientoId?.let { id -> t.procedimiento?.let { id to it } } }.toMap(),
                            clinicaNombre = ctx.clinicaNombre,
                            clinicaDireccion = ctx.clinicaDireccion,
                            logoUrl = ctx.logoUrl,
                            colorPrincipal = ctx.colorPrincipal,
                            clinicaId = ctx.clinicaId,
                            apertura = flujoOrto,
                            onAperturaConsumida = { flujoOrto = null },
                            // 💰 Cuotas del tratamiento (solo lectura), como `verCuotas={puede('pagos')}` de la web.
                            puedePagos = ctx.puede("pagos"),
                            onVerPagos = { pagosAbierto = true },
                            // Flujo #2 (gemelo web): «📅 Guardar y agendar en N sem.» abre la cita
                            // siguiente con el tratamiento de ortodoncia activo y quien atendió.
                            onAgendarProximo = if (ctx.puede("agendar") || ctx.puede("sesiones")) ({ fecha, ctl ->
                                val t = deOrto.firstOrNull { it.estado == "Activo" }
                                crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                                    tipo = if (t != null && t.usaSesiones) "Sesión" else "Consulta",
                                    pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                                    fecha = fecha,
                                    hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fecha, pe.saniape.app.data.staff.hoyEnIso(regPac.zona), pe.saniape.app.ui.proximaHoraEnPunto()),
                                    terapeutaId = ctl.terapeutaId ?: t?.terapeutaId ?: ctx.miTerapeutaId,
                                    especialidadId = t?.especialidadId,
                                    tratamientoId = t?.id,
                                )
                            }) else null,
                            hoyFicha = pe.saniape.app.data.staff.hoyEnIso(regPac.zona),
                            // Tras la instalación: 📝 con la plantilla base "Cuidados con brackets" (por su clave
                            // del catálogo), vinculada a la cita del control. Se abre UNA vez.
                            onDejarCuidados = { citaId: String?, espId: String? ->
                                flujoInd = pe.saniape.app.data.staff.FlujoIndicacionesFicha(
                                    citaId = citaId, abrirNuevo = true,
                                    plantillaClave = pe.saniape.app.data.staff.PLANTILLA_CUIDADOS_BRACKETS,
                                    especialidadId = espId,
                                    servicio = pe.saniape.app.data.staff.SERVICIO_CUIDADOS_BRACKETS,
                                )
                                flujoOrto = null
                                tab = "indicaciones"
                            }.takeIf { editable },
                        )
                    }
                    "odontograma" -> if (esOdontologia) {
                        pe.saniape.app.ui.clinica.odontologia.OdontogramaVista(
                            pacienteId = paciente.id,
                            mapaDental = ctx.mapaDental,
                            puedeCrearTratamientos = ctx.puede("sesiones"),
                            // Paciente dado de baja: se mira, no se marca.
                            soloLectura = paciente.estado == "Inactivo",
                            // Tras "Crear tratamiento(s)": agendar la primera cita.
                            onOfrecerAgendar = { of -> ofertaPrimera = of.copy(pacienteNombre = paciente.nombre) },
                        )
                    }
                } }

                Spacer(Modifier.height(Sania.dim.xxl))
            }
        }
    }

    // Modal crear tratamiento (o "📦 Nuevo paquete" prellenado con el que se acaba — M3).
    val renovar = renovarDesde
    if (creandoTratamiento || renovar != null) {
        ModalCrearTratamiento(
            pacienteId = paciente.id,
            miTerapeutaId = ctx.profesionalFijo, terapeutaInicialId = ctx.miTerapeutaId,
            diagnosticoPrevio = renovar?.diagnostico ?: paciente.diagnostico,
            renovacion = renovar,
            // Crear = la hoja única (lo esencial + «Más opciones →»); renovar, completo.
            compacto = renovar == null,
            onCancelar = { creandoTratamiento = false; renovarDesde = null },
            // 🧾 "Arma un presupuesto": a la pestaña 🧾 con el editor nuevo abierto.
            onArmarPresupuesto = if (renovar == null && pe.saniape.app.data.staff.puedeArmarPresupuesto { ctx.puede(it) } &&
                !pe.saniape.app.data.staff.fichaInactiva(paciente.estado)
            ) ({ citaOrigen ->
                creandoTratamiento = false
                // Vinculado a la cita de la que nació el plan (si la hay).
                flujoPresu = citaOrigen to true
                tab = "presupuestos"
            }) else null,
            presupuestoBloqueado = !ctx.can("presupuestos"),
            onGuardar = { nuevo ->
                creandoTratamiento = false
                renovarDesde = null
                scope.launch {
                    // Toast, contador de la plantilla y diagnóstico aprendido van adentro.
                    val r = guardarTratamientoNuevo(paciente.id, nuevo, paciente.nombre)
                    ofertaPrimera = r.oferta
                    recargar()
                }
            },
        )
    }

    // «💰 Cobrar N U»: en cuanto la ficha recargada trae el acordado nuevo, se abre el cobro.
    LaunchedEffect(paciente, cobroUnidadesPend) {
        val (id, monto) = cobroUnidadesPend ?: return@LaunchedEffect
        val t = paciente.tratamientos.firstOrNull { it.id == id } ?: return@LaunchedEffect
        if (kotlin.math.abs(t.montoAcordado - monto) < 0.01) abrirCobroUnidades(id)
    }

    planUF?.let { prefill ->
        ModalCrearTratamiento(
            pacienteId = paciente.id,
            miTerapeutaId = ctx.profesionalFijo, terapeutaInicialId = ctx.miTerapeutaId,
            diagnosticoPrevio = prefill.diagnostico ?: paciente.diagnostico,
            prefillPlan = prefill,
            onCancelar = { planUF = null },
            onGuardar = { nuevo ->
                planUF = null
                scope.launch {
                    val r = guardarTratamientoNuevo(paciente.id, nuevo, paciente.nombre)
                    ofertaPrimera = r.oferta
                    recargar()
                }
            },
        )
    }

    // "Crear tratamiento con este plan" (evaluación psicológica): el mismo formulario,
    // pre-llenado; al crearlo se ata al plan ("✓ Tratamiento creado").
    planPsico?.let { (evId, prefill) ->
        ModalCrearTratamiento(
            pacienteId = paciente.id,
            miTerapeutaId = ctx.profesionalFijo, terapeutaInicialId = ctx.miTerapeutaId,
            diagnosticoPrevio = prefill.diagnostico ?: paciente.diagnostico,
            prefillPlan = prefill,
            onCancelar = { planPsico = null },
            onGuardar = { nuevo ->
                planPsico = null
                scope.launch {
                    ofertaPrimera = crearTratamientoDelPlan(paciente.id, nuevo, evId, paciente.nombre).oferta
                    recargar()
                }
            },
        )
    }

    // Tratamiento creado sin su primera cita: ofrecer agendarla (formulario nativo prellenado).
    ofertaPrimera?.let { of ->
        DialogoAgendarPrimera(
            oferta = of,
            onAgendar = { pf -> ofertaPrimera = null; crearCita = pf },
            onCerrar = { ofertaPrimera = null },
        )
    }

    // Modal crear sesión para un tratamiento (esencial de la web).
    crearSesionEn?.let { t ->
        ModalCrearSesion(
            t = t,
            miTerapeutaId = ctx.profesionalFijo,
            puedePagos = ctx.puede("pagos"),
            pacienteId = paciente.id,
            completarPasadas = ctx.can("protocolos"),
            onCancelar = { crearSesionEn = null },
            onPlanEntero = { desde, hora, terId, faltan ->
                crearSesionEn = null
                // Sin ninguna agendada todavía y con «sesiones programadas»: solo la 1.ª
                // (el servidor programa la serie solo cuando queda exactamente una).
                val serie = pe.saniape.app.data.staff.serieAutoDelServicio(
                    t.serieIntervaloDias != null, t.serieIntervaloDias, ctx.can("protocolos"),
                )?.takeIf { faltan >= t.totalSesiones }
                planEnteroEn = PlanEnteroInicial(t.id, t.procedimiento, desde, hora, terId, faltan, serieIntervaloDias = serie)
            },
            onGuardar = { fecha, hora, dur, terapeutaId, estado, costo, notas, pago ->
                crearSesionEn = null
                scope.launch {
                    val ok = PacientesRepo.crearSesion(
                        paciente.id, t.id, terapeutaId, fecha, hora,
                        duracion = dur, estado = estado, costo = costo, notas = notas,
                    )
                    if (ok) pe.saniape.app.ui.Toaster.exito("Sesión registrada")
                    else pe.saniape.app.ui.Toaster.error("No se pudo crear la sesión")
                    // Pago anticipado (momento 1 del cobro, como la web). La sesión
                    // recién creada aún no tiene id aquí (viaja por la cola offline),
                    // así que el pago entra como abono del TRATAMIENTO con nota de la
                    // fecha — el dinero cae igual en caja y el saldo cuadra.
                    if (ok && pago != null) {
                        val okPago = PacientesRepo.registrarPago(
                            t.id, pago.first, pago.second, "Pago de la sesión del $fecha")
                        if (okPago) pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(paciente.id, pago.second)
                        if (okPago) pe.saniape.app.ui.clinica.comprobante.ofrecerPagoSunat("Pago registrado (${pago.second})", t.id, pago.first)
                        else pe.saniape.app.ui.Toaster.error("La sesión se creó pero el PAGO no se registró — usa la sección Pagos")
                    }
                    recargar()
                }
            },
        )
    }

    planEnteroEn?.let { inicial ->
        ModalPlanEntero(
            inicial = inicial,
            onCancelar = { planEnteroEn = null },
            onListo = { planEnteroEn = null; recargar() },
        )
    }

    // Modal ampliar tratamiento
    ampliarTratamiento?.let { t ->
        ModalAmpliarTratamiento(
            t = t,
            sesionesSugeridas = ampliarSugeridas,
            onCancelar = { ampliarTratamiento = null },
            onConfirmar = { sesionesExtra, montoExtra, nota ->
                ampliarTratamiento = null
                scope.launch {
                    val ok = PacientesRepo.ampliarTratamiento(t.id, sesionesExtra, montoExtra, nota)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Tratamiento ampliado") else pe.saniape.app.ui.Toaster.error("No se pudo ampliar")
                    recargar()
                }
            },
        )
    }

    // Modal editar tratamiento (precio/sesiones)
    editarTratamiento?.let { t ->
        // Admin + tratamiento cerrado (o ficha de baja) → corrección por el endpoint
        // 'corregir' (el servidor valida el rol). Cualquier otro caso: igual que siempre.
        val esCorreccion = pe.saniape.app.data.staff.esCorreccionTratamiento(
            ctx.esAdmin, t.estado, pe.saniape.app.data.staff.fichaInactiva(paciente.estado))
        ModalEditarTratamiento(
            t = t,
            onCorregir = if (!esCorreccion) null else { k ->
                editarTratamiento = null
                scope.launch {
                    val valores = kotlinx.serialization.json.buildJsonObject {
                        k.totalSesiones?.let { put("total_sesiones", kotlinx.serialization.json.JsonPrimitive(it)) }
                        k.precioPaquete?.let { put("precio_paquete", kotlinx.serialization.json.JsonPrimitive(it)) }
                        k.precioPorSesion?.let { put("precio_por_sesion", kotlinx.serialization.json.JsonPrimitive(it)) }
                        k.precioAcordado?.let { put("precio_acordado", kotlinx.serialization.json.JsonPrimitive(it)) }
                        k.cantidadUnidades?.let { put("cantidad_unidades", kotlinx.serialization.json.JsonPrimitive(it)) }
                        k.precioUnitario?.let { put("precio_unitario", kotlinx.serialization.json.JsonPrimitive(it)) }
                        put("diagnostico", kotlinx.serialization.json.JsonPrimitive(k.diagnostico))
                        k.terapeutaId?.let { put("terapeuta_id", kotlinx.serialization.json.JsonPrimitive(it)) }
                    }
                    val r = pe.saniape.app.ui.conIndicador(pe.saniape.app.ui.Gestion.ACTUALIZANDO) {
                        PacientesRepo.corregirTratamiento(t.id, valores)
                    }
                    if (r.registrada) { if (!r.encolada) pe.saniape.app.ui.Toaster.exito("Tratamiento corregido") }
                    else pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo corregir el tratamiento")
                    recargar()
                }
            },
            onCancelar = { editarTratamiento = null },
            onGuardar = { totalSes, precioPaq, precioSes, precioAcord, diag, medic, proxControl, cantU, precioU ->
                editarTratamiento = null
                scope.launch {
                    val ok = PacientesRepo.editarTratamiento(t.id, totalSes, precioPaq, precioSes, precioAcord,
                        diag, medic, proxControl, cantU, precioU)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Tratamiento actualizado") else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                }
            },
            // Pago único sin atender: sus servicios (el servidor pone el principal,
            // el total y ajusta la cita por atender).
            onGuardarConServicios = { lineas ->
                editarTratamiento = null
                scope.launch {
                    val ok = PacientesRepo.editarTratamiento(t.id, null, null, null, null, servicios = lineas)
                    if (ok) pe.saniape.app.ui.Toaster.exito(if (lineas.size > 1) "Servicios del tratamiento actualizados" else "Tratamiento actualizado")
                    else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                }
            },
        )
    }

    // Modal "Editar consulta" (todo en uno): cita (fecha/hora) + clínico + costo.
    registrarAtencion?.let { t ->
        // La cita de ESTA consulta (su especialidad), para editar fecha/hora.
        val citaConsulta = hitos?.consultas?.firstOrNull { it.tratamientoId == t.id }
            ?: hitos?.consultas?.firstOrNull { t.especialidadId != null && it.especialidadId == t.especialidadId }
            ?: hitos?.evaluaciones?.firstOrNull { it.tratamientoId == t.id }
            ?: hitos?.evaluaciones?.firstOrNull { t.especialidadId != null && it.especialidadId == t.especialidadId }
        ModalEditarConsulta(
            t = t, cita = citaConsulta,
            esGestor = ctx.esGestor, puedePagos = ctx.puede("pagos"),
            onCancelar = { registrarAtencion = null },
            onGuardar = { e ->
                registrarAtencion = null
                scope.launch {
                    // Clínico + costo en el tratamiento; fecha/hora/notas en la cita (si hay).
                    val ok = PacientesRepo.editarTratamiento(t.id, null, null, null, e.costo,
                        e.diagnostico, e.medicacion, e.proximoControl)
                    // Aprende el diagnóstico de la consulta (si cambió) DESPUÉS de guardarlo.
                    if (ok && e.diagnostico.isNotBlank() && pe.saniape.app.data.staff.claveChip(e.diagnostico) !=
                        pe.saniape.app.data.staff.claveChip(t.diagnostico.orEmpty())) {
                        pe.saniape.app.data.staff.DiagnosticosRepo.registrar(e.diagnostico, t.especialidadId, paciente.nombre)
                    }
                    // Y las 💊 indicaciones NUEVAS (autocompletado que aprende), en segundo plano.
                    if (ok && e.medicacion.isNotBlank() && e.medicacion.trim() != t.medicacion?.trim()) {
                        pe.saniape.app.data.staff.FrasesCampoRepo.registrar(
                            pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES, e.medicacion,
                            antes = t.medicacion, especialidadId = t.especialidadId,
                            pacienteId = paciente.id, nombrePaciente = paciente.nombre,
                        )
                    }
                    citaConsulta?.let { ci ->
                        if (e.fecha.isNotBlank()) PacientesRepo.editarCitaHito(ci.id, e.fecha, e.hora, ci.notas)
                    }
                    if (ok) pe.saniape.app.ui.Toaster.exito("Atención registrada") else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                    // La receta formal de esta consulta (con la medicación anotada como referencia).
                    // Solo si se anotó medicación nueva: editar la fecha de la consulta no la ofrece.
                    if (ok && recetaAplicaTrat(t) && e.medicacion.isNotBlank() && e.medicacion.trim() != t.medicacion?.trim()) {
                        pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.ofrecer(
                            prefillRecetaTrat(t).copy(
                                citaId = citaConsulta?.id ?: t.citaOrigenId,
                                diagnostico = e.diagnostico.ifBlank { null } ?: t.diagnostico ?: paciente.diagnostico,
                                medicacionRef = e.medicacion.ifBlank { null },
                            ),
                        )
                    }
                }
            },
        )
    }

    // Modal editar cita-hito (Consulta/Evaluación realizada): fecha/hora/notas.
    editarCitaHito?.let { cita ->
        ModalEditarCitaHito(
            flujo = ctx.flujo,
            cita = cita,
            onCancelar = { editarCitaHito = null },
            onGuardar = { fecha, hora, notas ->
                editarCitaHito = null
                scope.launch {
                    val ok = PacientesRepo.editarCitaHito(cita.id, fecha, hora, notas)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Atención actualizada") else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                }
            },
        )
    }

    // Modal "Derivar tratamiento" a otra especialidad (nace del tratamiento, no del paciente).
    derivarTrat?.let { t ->
        val actual = t.especialidadNombre
        val destinos = especialidadesClinica.filter { it.nombre != actual }
        ModalDerivar(
            especialidadActual = actual,
            destinos = destinos,
            onCancelar = { derivarTrat = null },
            onGuardar = { desc, espDestinoId ->
                derivarTrat = null
                scope.launch {
                    val ok = pe.saniape.app.data.staff.SolicitudesRepo.crearSolicitud(
                        paciente.id, "Derivacion", desc, ctx.miTerapeutaId, espDestinoId, tratamientoId = t.id,
                    )
                    if (ok) pe.saniape.app.ui.Toaster.exito("Derivación registrada") else pe.saniape.app.ui.Toaster.error("No se pudo derivar")
                    recargar()
                }
            },
        )
    }

    // Modal "Editar datos clínicos" (diagnóstico/alergias/medicación/antecedentes).
    if (editarClinico) {
        ModalDatosClinicos(
            paciente = paciente,
            onCancelar = { editarClinico = false },
            onGuardar = { diag, alergias, medic, antec ->
                editarClinico = false
                scope.launch {
                    val ok = PacientesRepo.editarDatosClinicos(paciente.id, diag, alergias, medic, antec)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Datos clínicos guardados") else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                }
            },
        )
    }

    // «Dar de baja» (del ⋯ de la cabecera): con confirmación.
    if (confirmarBaja) {
        pe.saniape.app.ui.componentes.DialogoConfirmar(
            titulo = "¿Dar de baja al ${tpl.paciente}?",
            texto = "${paciente.nombre} queda Inactivo: su historial se puede consultar, pero la ficha no acepta " +
                "sesiones, citas ni pagos nuevos. Puedes reactivarlo desde ⋯.",
            textoConfirmar = "Sí, dar de baja",
            onCancelar = { confirmarBaja = false },
            onConfirmar = {
                confirmarBaja = false
                scope.launch {
                    val ok = PacientesRepo.cambiarEstadoPaciente(paciente.id, "Inactivo")
                    if (ok) pe.saniape.app.ui.Toaster.exito("${tpl.Paciente} dado de baja")
                    else pe.saniape.app.ui.Toaster.error("No se pudo actualizar")
                    recargar()
                }
            },
        )
    }

    // 📱 QR datos (paridad web, 11/11/2026): el paciente escanea y corrige su
    // teléfono/correo/dirección en SU celular (24 h). Desde el celular de recepción
    // también se le puede mandar el enlace por WhatsApp.
    if (verQrDatos) {
        var qr by remember { mutableStateOf<pe.saniape.app.data.staff.QrDatosRepo.R?>(null) }
        LaunchedEffect(paciente.id) { qr = pe.saniape.app.data.staff.QrDatosRepo.generar(paciente.id) }
        val cerrarQr = { verQrDatos = false; recargar() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = cerrarQr,
            title = { Text("📱 Que actualice sus datos") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                    Text("${paciente.nombre.split(" ").first()} escanea este código con su celular y corrige su teléfono, correo y dirección. Vale por 24 horas.",
                        color = c.texto, fontSize = Sania.txt.cuerpo)
                    when (val r = qr) {
                        null -> Text("Generando…", color = c.textoSuave, fontSize = Sania.txt.cuerpo)
                        is pe.saniape.app.data.staff.QrDatosRepo.R.Error -> Text(r.mensaje, color = c.error, fontSize = Sania.txt.cuerpo)
                        is pe.saniape.app.data.staff.QrDatosRepo.R.Ok -> {
                            pe.saniape.app.ui.clinica.equipo.DibujoQr(r.url, Modifier.fillMaxWidth(0.8f))
                            val tel = paciente.telefono.orEmpty().filter { it.isDigit() }
                            if (tel.isNotEmpty()) {
                                androidx.compose.material3.OutlinedButton(onClick = {
                                    val wa = pe.saniape.app.data.staff.numeroWhatsApp(tel, pe.saniape.app.data.staff.paisActivo())
                                    acciones.abrirUrl(pe.saniape.app.ui.urlWhatsApp(wa, pe.saniape.app.data.staff.QrDatosRepo.mensajeWhatsApp(paciente.nombre, r.url)))
                                }, modifier = Modifier.fillMaxWidth()) { Text("💬 Enviarle el enlace por WhatsApp") }
                            }
                            androidx.compose.material3.TextButton(onClick = { acciones.copiarTexto(r.url, "Enlace para actualizar datos") }) {
                                Text("🔗 Copiar enlace")
                            }
                        }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = cerrarQr) { Text("Listo") } },
        )
    }

    if (verConsentimiento) {
        // Vista clínica (sin datos personales): solo el QR; el WhatsApp mostraría su número.
        DialogoConsentimientoFirma(paciente.id, paciente.nombre, if (verContacto) paciente.telefono else null, acciones) { firmo ->
            verConsentimiento = false
            if (firmo) recargar()
        }
    }
    if (verFusionar) {
        DialogoFusionarFicha(paciente.id, paciente.nombre, tpl.paciente) { fusiono ->
            verFusionar = false
            if (fusiono) recargar()
        }
    }

    // ✕ del recordatorio de recepción: con confirmación.
    borrarRecordatorio?.let { tratId ->
        pe.saniape.app.ui.componentes.DialogoConfirmar(
            titulo = "¿Borrar el recordatorio?",
            texto = "El aviso de recepción de este tratamiento deja de mostrarse.",
            textoConfirmar = "Sí, borrar",
            onCancelar = { borrarRecordatorio = null },
            onConfirmar = {
                borrarRecordatorio = null
                scope.launch {
                    val ok = PacientesRepo.guardarNotaRecepcion(tratId, null)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Recordatorio borrado") else pe.saniape.app.ui.Toaster.error("No se pudo borrar")
                    recargar()
                }
            },
        )
    }

    // 💰 Resumen de pagos (antes, la pestaña «💰 Pagos», que solo resumía): al tocar
    // la tarjeta SALDO. El cobro sigue en cada tratamiento (pestaña Atenciones).
    if (pagosAbierto && ctx.puede("pagos")) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pagosAbierto = false },
            title = { Text("💰 Pagos", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ContenidoPagos(
                        ctx = ctx, paciente = paciente, recargaToken = recargarToken,
                        onVerEnAtenciones = { pagosAbierto = false; tab = "atenciones" },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { pagosAbierto = false; tab = "atenciones" }) {
                    Text("Cobrar en Atenciones", color = c.navy, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { pagosAbierto = false }) { Text("Cerrar", color = c.textoSuave) } },
            containerColor = c.superficie,
        )
    }

    // Modal editar recordatorio de recepción.
    notaRecModal?.let { (tratId, textoActual) ->
        ModalNotaRecepcion(
            textoInicial = textoActual,
            onCancelar = { notaRecModal = null },
            onGuardar = { texto ->
                notaRecModal = null
                scope.launch {
                    val ok = PacientesRepo.guardarNotaRecepcion(tratId, texto)
                    if (ok) pe.saniape.app.ui.Toaster.exito("Recordatorio guardado") else pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    recargar()
                }
            },
        )
    }

    // Modal "Editar paciente" (gestor): datos esenciales + semáforo.
    if (verFiliacion) {
        // La misma hoja que en la atención (DialogoFiliacion): prellena con la HC y
        // guarda solo lo tocado. Los faltantes salen de la misma regla que la web.
        pe.saniape.app.ui.clinica.atencion.DialogoFiliacion(
            pacienteId = paciente.id,
            faltantes = faltantesFicha,
            menorDeEdad = (paciente.edad ?: 99) < 18,
            onCancelar = { verFiliacion = false },
            onGuardada = { verFiliacion = false; recargar() },
        )
    }
    if (editandoPaciente) {
        ModalEditarPaciente(
            paciente = paciente,
            sexoInicial = sexoPaciente,
            onCancelar = { editandoPaciente = false },
            onGuardar = { e ->
                editandoPaciente = false
                scope.launch {
                    val ok = PacientesRepo.actualizarPaciente(
                        paciente.id, e.nombre, e.telefono, e.ocupacion, e.edad, e.flag, e.diagnostico,
                        dni = e.dni, email = e.email, patologias = e.patologias, tipoPatologia = e.tipoPatologia,
                        talla = e.talla, peso = e.peso, observaciones = e.observaciones,
                        tocarExtra = true, apoderado = e.apoderado, fechaIngreso = e.fechaIngreso,
                        tocarTipoDocumento = e.tocarTipoDocumento, tipoDocumento = e.tipoDocumento)
                    // Sexo (curvas OMS): por el endpoint de la web, solo si cambió. Un servidor
                    // viejo no lo guarda (lo avisa): el resto de la ficha ya quedó.
                    var sexoFallo = false
                    if (ok && e.tocarSexo) {
                        val rs = pe.saniape.app.data.staff.PediatriaRepo.actualizarFicha(paciente.id, sexo = e.sexo, tocarSexo = true)
                        if (rs.registrada) sexoPaciente = e.sexo
                        else {
                            sexoFallo = true
                            pe.saniape.app.ui.Toaster.error(rs.rechazo?.error ?: "No se pudo guardar el sexo")
                        }
                    }
                    if (!ok) pe.saniape.app.ui.Toaster.error("No se pudo guardar")
                    else if (!sexoFallo) pe.saniape.app.ui.Toaster.exito("${tpl.Paciente} actualizado")
                    recargar()
                }
            },
        )
    }

    // Modal "Completar sesión": técnicas (autocomplete) + mejorías (desde la #2).
    completarSesion?.let { req ->
        val ses = req.ses
        val anterior = req.anterior
        // 📷 Fotos de la sesión (como la web): plan con fotos + la clínica no las apagó.
        // Estética/capilar: la foto del cierre es la del «Después» (comparador); el resto, «Durante».
        val fotosSesion = remember(ses.id) {
            val nombreEsp = req.trat.especialidadNombre
                ?: especialidadesClinica.firstOrNull { it.id == req.trat.especialidadId }?.nombre
            val (etiqueta, momento) = pe.saniape.app.data.staff.fotoCierreDeEspecialidad(null, nombreEsp)
            FotosSesionPendientes(etiqueta, momento)
        }
        // Las fotos de la sesión son clínicas: sin 'historia_clinica' no se ofrecen.
        val conFotos = verHc && recordarFotosActivas(ctx.can("fotosEvolutivas")) == true
        // 🏠 "¿Le dejas ejercicios de apoyo?" (como el cierre de la web): solo en una
        // sesión de fisioterapia y con permiso de sesiones (y de historia clínica).
        val dejarEjercicios = remember(ses.id) { mutableStateOf(false) }
        val ofreceEjercicios = verHc && esPacienteFisio && tratEsFisio(req.trat) && ctx.puede("sesiones")
        // 📋 Escalas marcadas en el cierre: se guardan tras completar, ligadas a la cita.
        val escalasCierre = remember(ses.id) { mutableStateOf<Map<String, List<Int?>>>(emptyMap()) }
        val citaDeSesion = hitos?.citaPorSesion?.get(ses.id)
        // 🩺 Signos vitales (opcional): el triaje de la cita de la sesión, si la clínica lo toma aquí.
        val vitalesCierre = pe.saniape.app.ui.clinica.fisio.recordarVitalesCierre(
            activo = verHc && pe.saniape.app.data.staff.triajeEnCitaDe(ctx.modulosClinicos, req.trat.especialidadId, null, false),
            citaId = citaDeSesion, sesionId = ses.id, pacienteId = paciente.id, camposClinica = ctx.modulosClinicos.camposTriaje,
        )
        ModalCompletarSesion(
            ses = ses,
            anterior = anterior,
            escalas = if (verHc && ctx.can("escalas")) escalasCierre else null,
            vitales = vitalesCierre,
            fotosSesion = if (conFotos) fotosSesion else null,
            tecnicasSugeridas = req.tecnicasSugeridas,
            // Paquete ya pagado completo: no se pregunta "¿pagó esta sesión?". En una
            // SUELTA cuenta la sesión que se cierra (la 2ª no queda "saldada" por la 1ª).
            puedePagos = ctx.puede("pagos") && !req.trat.sinSaldoCon(null, ses.id, ses.costo),
            // Odontología: "¿Qué se le hizo hoy?" solo en tratamientos dentales.
            pacienteId = paciente.id,
            tratamientoId = req.trat.id,
            procedimientoId = req.trat.procedimientoId,
            esDental = tratEsDental(req.trat),
            esFisio = tratEsFisio(req.trat),
            especialidadId = req.trat.especialidadId,
            citaId = citaDeSesion,
            dejarEjercicios = if (ofreceEjercicios) dejarEjercicios else null,
            onCancelar = { completarSesion = null },
            onConfirmar = { tecnicas, mejorias, dejoRx, pago, piezas, eva ->
                completarSesion = null
                val escalasMarcadas = if (verHc) escalasCierre.value else emptyMap()
                val fotosElegidas = if (conFotos) fotosSesion.copia() else emptyList()
                val fotosVisibles = fotosSesion.visiblePaciente
                val conEjercicios = ofreceEjercicios && dejarEjercicios.value
                scope.launch {
                    // Evolución: solo desde la sesión #2 ("" limpia, null = no tocar),
                    // igual que la web. El aviso de RX viaja aparte, en su propia columna.
                    // Sin 'historia_clinica' no se manda nada clínico (null = no tocar).
                    val r = PacientesRepo.cambiarEstadoSesionDetalle(
                        ses.id, "Completada",
                        notas = tecnicas,
                        mejorias = if (!verHc) null else if (ses.numero > 1 || mejorias != null) mejorias.orEmpty() else null,
                        rxPendiente = dejoRx.takeIf { verHc },
                        piezas = piezas,
                        eva = eva,
                    )
                    val ok = r.registrada
                    if (ok) pe.saniape.app.ui.Toaster.exito("Sesión #${ses.numero} completada")
                    else pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo completar la sesión")
                    // 📝 "¿Le dejas indicaciones?" DESPUÉS del éxito (completar sigue siendo un
                    // viaje). Sin señal (en la cola) no: la receta necesita red.
                    if (ok && !r.encolada && recetaAplicaTrat(req.trat)) {
                        pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.ofrecer(prefillRecetaSesion(req.trat, ses))
                    }
                    // Fotos de la sesión: en segundo plano, ligadas a esta sesión y su
                    // tratamiento. Sin señal (encolada) o sin completar: se avisa.
                    fotosTrasCompletar(ok, r.encolada, paciente.id, req.trat.id, fotosElegidas, fotosVisibles,
                        sesionIdOffline = ses.id, momento = fotosSesion.momento) { ses.id }
                    pe.saniape.app.ui.clinica.escalas.escalasTrasCompletar(ok, r.encolada, paciente.id, citaDeSesion,
                        req.trat.especialidadId, escalasMarcadas)
                    // 🩺 Signos vitales de la sesión: el triaje de su cita.
                    pe.saniape.app.ui.clinica.fisio.vitalesTrasCompletar(ok, vitalesCierre?.takeIf { verHc })
                    // 🧰 Lo usado del inventario: el servidor lo descuenta del consultorio de quien atendió.
                    pe.saniape.app.ui.clinica.fisio.consumoTrasCompletar(ok, null, ses.id)
                    // Cobro en el mismo paso (si lo activó): vinculado a la sesión. No hay un
                    // endpoint que haga las dos cosas juntas, así que si el cobro falla se
                    // dice claro y se ofrece reintentar SOLO el cobro (no volver a completar).
                    if (ok && pago != null) {
                        val rPago = PacientesRepo.cobrarSesionDetalle(req.trat.id, ses.id, pago.first, pago.second, null, fecha = null)
                        if (rPago.registrada) {
                            pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(paciente.id, pago.second)
                            if (!rPago.encolada) pe.saniape.app.ui.clinica.comprobante.ofrecerPagoSunat("Pago registrado (${pago.second})", req.trat.id, pago.first, ses.id)
                        } else {
                            cobroFallido = CobroFallido(req.trat.id, ses.id, ses.numero, pago.first, pago.second, rPago.rechazo?.error)
                        }
                    }
                    // Aprender las técnicas para sugerirlas la próxima vez, en la especialidad
                    // del tratamiento (en segundo plano; sin señal se descarta).
                    if (ok && !r.encolada) tecnicas?.let { TecnicasRepo.registrar(it, req.trat.especialidadId, paciente.nombre) }
                    // "Dejarle ejercicios de apoyo": a la pestaña 🏠 con ESTA sesión elegida (o
                    // "al terminar" si con ella el tratamiento quedó terminado). La biblioteca no
                    // se abre sola: abajo puede salir "¿Agendar la siguiente?" y dos diálogos se tapan.
                    if (ok && conEjercicios) {
                        indicarEjercicios = pe.saniape.app.ui.clinica.fisio.IndicarEjercicios(ses.id, req.trat.id)
                        tab = "ejercicios"
                    }
                    recargar()
                    // Si aún quedan sesiones por hacer, ofrecer agendar la próxima en 1 tap
                    // (evita ir a agenda → +Nueva → buscar paciente → tipo → fecha): con el
                    // intervalo del servicio (o +7 días), a la MISMA hora y con el MISMO
                    // profesional de la sesión recién atendida. No se ofrece si ya tiene
                    // la siguiente agendada (crearía un duplicado) ni si no quedan.
                    // «📅 Agendar próxima» (2026-10-24): la propuesta de la regla única de
                    // la web (GET /api/staff/cita/proxima): intervalo del paciente →
                    // servicio → 7 d, misma hora y profesional si están libres. También en
                    // sesión suelta. Sin señal (encolada) no se ofrece: no se sabe si ya
                    // tiene la siguiente (mejor nada que un duplicado).
                    val tr = req.trat
                    if (ok && !r.encolada && tr.usaSesiones && ctx.puede("sesiones")) {
                        pe.saniape.app.data.staff.ProximaCitaRepo.proponer(tratamientoId = tr.id)
                            ?.takeIf { it.puedeAgendar }?.propuesta
                            ?.let { ofrecerAgendarProxima = OfertaProximaFicha(tr = tr, propuesta = it) }
                    }
                }
            },
        )
    }

    // «📅 Agendar próxima» tras completar: UN toque, u «Otra fecha» (el formulario prellenado).
    ofrecerAgendarProxima?.let { op ->
        val p = op.propuesta
        pe.saniape.app.ui.clinica.agenda.modales.DialogoProximaCita(
            pacienteNombre = paciente.nombre, propuesta = p, agendando = agendandoProxima,
            onAgendar = {
                if (!agendandoProxima) {
                    agendandoProxima = true
                    scope.launch {
                        val (okP, aviso) = pe.saniape.app.data.staff.ProximaCitaRepo.agendar(p)
                        agendandoProxima = false
                        if (okP) {
                            ofrecerAgendarProxima = null
                            pe.saniape.app.ui.Toaster.exito("Próxima cita agendada: ${p.etiqueta}")
                            aviso?.let { pe.saniape.app.ui.Toaster.error(it) }
                            recargar()
                        } else pe.saniape.app.ui.Toaster.error(aviso ?: "No se pudo agendar")
                    }
                }
            },
            onOtraFecha = {
                ofrecerAgendarProxima = null
                crearCita = pe.saniape.app.ui.clinica.PrefillCita(
                    tipo = p.cita.tipo,
                    pacienteId = paciente.id, pacienteNombre = paciente.nombre,
                    fecha = p.fecha, hora = p.hora,
                    terapeutaId = p.terapeutaId,
                    especialidadId = op.tr?.especialidadId ?: p.cita.especialidadId,
                    tratamientoId = op.tr?.id ?: p.cita.tratamientoId,
                )
            },
            onCerrar = { ofrecerAgendarProxima = null },
        )
    }

    // Cobro que no entró tras completar: reintentar SOLO el cobro.
    cobroFallido?.let { cf ->
        DialogoCobroFallido(
            numeroSesion = cf.numero, monto = cf.monto, metodo = cf.metodo, motivo = cf.motivo,
            reintentando = reintentandoCobro,
            onReintentar = {
                if (reintentandoCobro) return@DialogoCobroFallido
                reintentandoCobro = true
                scope.launch {
                    val r = PacientesRepo.cobrarSesionDetalle(cf.tratamientoId, cf.sesionId, cf.monto, cf.metodo, null, fecha = null)
                    reintentandoCobro = false
                    if (r.registrada) {
                        pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(paciente.id, cf.metodo)
                        cobroFallido = null
                        if (!r.encolada) pe.saniape.app.ui.clinica.comprobante.ofrecerPagoSunat("Pago registrado (${cf.metodo})", cf.tratamientoId, cf.monto, cf.sesionId)
                        recargar()
                    } else {
                        cobroFallido = cf.copy(motivo = r.rechazo?.error ?: cf.motivo)
                    }
                }
            },
            onCerrar = { cobroFallido = null },
        )
    }

    // Encuesta de satisfacción tras el alta (WhatsApp del celular, como la web).
    ofrecerEncuesta?.let { enlace ->
        DialogoEncuestaAlta(
            onPedir = { ofrecerEncuesta = null; acciones.abrirUrl(enlace) },
            onCerrar = { ofrecerEncuesta = null },
        )
    }
}

/**
 * Pestañas de la ficha que quedan sin el permiso 'historia_clinica': lo que
 * recepción necesita para agendar y cobrar. Resumen se queda con los datos del
 * paciente (lo clínico de adentro se oculta).
 */
private val PESTANAS_SIN_HISTORIA = setOf("atenciones", "presupuestos", "compras", "resumen")

/** «📅 Agendar próxima» pendiente de confirmar: el tratamiento y la propuesta del servidor. */
private data class OfertaProximaFicha(
    /** null: tratamiento recién creado que la ficha aún no recargó (se usa el de la propuesta). */
    val tr: TratamientoPaciente?,
    val propuesta: pe.saniape.app.data.staff.PropuestaProxima,
)

/**
 * «Agendar las N restantes»: desde dónde arranca el patrón (lo que tenía el
 * formulario de una sesión). También lo abre la agenda tras crear el plan de
 * una evaluación (HojaPlanTrasEvaluacion, T3).
 */
internal data class PlanEnteroInicial(
    val tratamientoId: String,
    val nombre: String?,
    val desde: String,
    val hora: String,
    val terapeutaId: String?,
    val faltan: Int,
    /**
     * El día de la atención que abrió el plan (la evaluación): con él se ofrece
     * «La 1.ª sesión es hoy/ese día» aunque no sea uno de los días marcados
     * (20/11/2026, gemelo de PlanEnteroAgendar web). null = no se ofrece.
     */
    val diaAtencion: String? = null,
    /**
     * El SERVICIO ya programa sus sesiones cada N días (serieAutoDelServicio,
     * 03/12/2026): el modal pide solo la 1.ª y el servidor agenda las demás.
     */
    val serieIntervaloDias: Int? = null,
)

/** Un cobro que falló justo después de completar su sesión (para reintentarlo solo). */
private data class CobroFallido(
    val tratamientoId: String, val sesionId: String, val numero: Int,
    val monto: Double, val metodo: String, val motivo: String?,
)

/**
 * Completar una sesión (igual que la web): "Procedimientos realizados" con chips +
 * autocompletado (TecnicasInput) y, desde la sesión #2, "Mejorías / evolución".
 * Muestra la sesión anterior como referencia.
 */
/** Chip pequeño tocable usado en el modal de completar (repetir técnicas / mejoría rápida). */
@Composable
private fun ChipCompletar(texto: String, onClick: () -> Unit) {
    val c = Sania.colors
    Text(
        texto, color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(Sania.shape.pill.dp))
            .background(c.chipBg)
            .tocable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ModalCompletarSesion(
    ses: SesionFicha,
    anterior: SesionFicha?,
    tecnicasSugeridas: String?,
    puedePagos: Boolean,
    pacienteId: String = "",
    tratamientoId: String? = null,
    /** Tratamiento dental: muestra "¿Qué se le hizo hoy?" (piezas del odontograma). */
    esDental: Boolean = false,
    /**
     * Sesión de FISIOTERAPIA (`citaEsFisio`): EVA al entrar/salir, chips de mejoría
     * de fisio y dictado 🎤. En false el modal queda exactamente como antes.
     */
    esFisio: Boolean = false,
    /**
     * Cita de esta sesión, si se conoce: muestra "¿ya pagó?" (estado y deuda, nunca
     * lo pagado; lo arma el servidor). null = no se muestra nada.
     */
    citaId: String? = null,
    /** Fotos de la sesión (📷). null = sin fotos (plan sin la función o la clínica las apagó). */
    fotosSesion: FotosSesionPendientes? = null,
    /**
     * Fisioterapia: ofrecer "🏠 ¿Le dejas ejercicios de apoyo?" (como el cierre de la web).
     * Quien lo pasa lee su valor tras completar y abre la pestaña 🏠 de la ficha.
     * null = no se ofrece (el modal queda como antes).
     */
    dejarEjercicios: androidx.compose.runtime.MutableState<Boolean>? = null,
    /** Especialidad del tratamiento: filtra las técnicas sugeridas (+ las del rubro). */
    especialidadId: String? = null,
    /**
     * Permiso 'historia_clinica'. Sin él (recepción) la sesión se completa igual —
     * asistencia y cobro— pero sin técnicas, evolución, EVA, odontograma, fotos ni
     * la referencia de la sesión anterior: [onConfirmar] devuelve null en todo eso.
     */
    verClinico: Boolean = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current,
    /**
     * 📋 Escalas marcadas en el cierre (como la agenda). Quien llama las guarda tras
     * completar (escalasTrasCompletar). null = no aparece.
     */
    escalas: androidx.compose.runtime.MutableState<Map<String, List<Int?>>>? = null,
    /** 🩺 Signos vitales (opcional): el triaje de la cita de la sesión. Quien llama guarda tras completar. */
    vitales: pe.saniape.app.ui.clinica.fisio.EstadoVitalesCierre? = null,
    /** 🧰 El servicio de la sesión: si tiene receta de insumos, viene ya puesta en «¿Se usó algo?». */
    procedimientoId: String? = null,
    onCancelar: () -> Unit,
    // pago = (monto, método) si activó "¿pagó esta sesión?" — el cobro sale en el
    // MISMO paso que el completar, como la web (antes eran 2 viajes: ✓ y luego 💳).
    // piezas = ids de hallazgos hechos hoy (solo dental; null = no tocar el odontograma).
    // eva = (dolor al entrar, al salir) solo en fisio; null = no se manda nada.
    onConfirmar: (tecnicas: String?, mejorias: String?, dejoRx: Boolean, pago: Pair<Double, String>?, piezas: List<String>?, eva: Pair<Int?, Int?>?) -> Unit,
) {
    val c = Sania.colors
    var cobrar by remember { mutableStateOf(false) }
    var pagoMonto by remember { mutableStateOf(ses.costo?.let { v -> if (v > 0) formatoMonto(v) else "" } ?: "") }
    var pagoMetodo by rememberMetodoPagoInicial(pacienteId)
    val muestraPago = puedePagos && !ses.pagada
    // Precarga de técnicas, por orden de utilidad real:
    //  1. lo que YA tenga esta sesión (se está editando),
    //  2. lo que se le hizo la SESIÓN ANTERIOR — es lo que de verdad se repite: el
    //     tratamiento evoluciona (cambian parámetros, se suman ejercicios) y el plan
    //     original queda viejo a la tercera sesión,
    //  3. las técnicas del plan del tratamiento (primera sesión, aún sin historia).
    // Así el caso normal es LEER y confirmar, no teclear.
    var tecnicas by remember {
        mutableStateOf(
            ses.notas?.takeIf { it.isNotBlank() }
                ?: anterior?.notas?.takeIf { it.isNotBlank() }
                ?: tecnicasSugeridas
                ?: ""
        )
    }
    var mejorias by remember { mutableStateOf(ses.mejorias.orEmpty()) }
    var dejoRx by remember { mutableStateOf(AvisoRx.dejoRx(ses)) }
    // Sugerencias de evolución del rubro de ESTA sesión (psicoterapia ≠ fisio). Fisio
    // y dental no necesitan nada más; el resto mira la especialidad (una lectura).
    // Sin lo clínico no hay formulario por rubro que esperar.
    var rubroListo by remember(especialidadId) { mutableStateOf(esFisio || esDental || !verClinico) }
    var errorRubro by remember(especialidadId) { mutableStateOf(false) }
    var intentoRubro by remember { mutableStateOf(0) }
    val especialidadesRubro by androidx.compose.runtime.produceState<List<Triple<String, String?, String?>>>(emptyList(), especialidadId, intentoRubro) {
        if (esFisio || esDental || !verClinico) return@produceState
        errorRubro = false
        rubroListo = false
        runCatching {
            val cache = pe.saniape.app.data.staff.InformesMedicosRepo.especialidadesSesion()
                .filter { (it.estado ?: "Activa") == "Activa" }
                .map { Triple(it.id, it.rubro, it.nombre) }
            if (cache.isNotEmpty()) cache else pe.saniape.app.data.staff.AgendaRepo.especialidades().map { Triple(it.id, it.rubro, it.nombre) }
        }.onSuccess { value = it; rubroListo = true }.onFailure { errorRubro = true }
    }
    val rubroCierre = pe.saniape.app.data.staff.rubroCierreSesion(esFisio, esDental, especialidadId, especialidadesRubro)
    val esPsico = verClinico && pe.saniape.app.data.staff.esCierrePsicologia(esFisio, esDental, especialidadId, especialidadesRubro)
    val muestraMejorias = ses.numero > 1 || esPsico
    var piezas by remember { mutableStateOf<List<String>>(emptyList()) }
    // Odontología: null = cargando la lista de piezas; false = falló la carga.
    // Solo con la lista a la vista (true) se mandan `piezas`: mandar [] antes de
    // tiempo le quitaría a la sesión las piezas que ya tenía.
    var piezasListas by remember { mutableStateOf<Boolean?>(null) }

    // Fisioterapia: EVA (opcional) + dictado a técnicas / mejorías.
    var dolorInicio by remember { mutableStateOf(ses.dolorInicio) }
    var dolorFin by remember { mutableStateOf(ses.dolorFin) }
    val dictado = if (esFisio && verClinico) pe.saniape.app.ui.clinica.fisio.recordarDictadoCampos { campo, texto ->
        if (campo == "tecnicas") tecnicas = pe.saniape.app.data.staff.sumarTecnicasDictadas(tecnicas, texto)
        else mejorias = pe.saniape.app.data.staff.unirDictado(mejorias, texto)
    } else null

    // Referencia de lo registrado en la sesión anterior (clínica: solo con el permiso).
    val notasPrev = anterior?.notas?.takeIf { it.isNotBlank() && verClinico }
    val mejoriasPrev = anterior?.mejorias?.takeIf { it.isNotBlank() && verClinico }

    // «📋 Contexto del caso» (lo anotado en la consulta / evaluación): con «Historia
    // clínica», una lectura al abrir. Gemelo de la web (PanelCasoCierre).
    val caso = pe.saniape.app.ui.clinica.recordarContextoCaso(
        activo = verClinico, pacienteId = pacienteId.ifBlank { null },
        tratamientoId = tratamientoId, especialidadId = especialidadId,
    )

    // ¿Ya pagó? Una lectura al abrir; si falla, simplemente no aparece.
    var estadoPago by remember(citaId) { mutableStateOf<pe.saniape.app.data.staff.EstadoPagoCita?>(null) }
    androidx.compose.runtime.LaunchedEffect(citaId) {
        estadoPago = pe.saniape.app.data.staff.CobroRepo.estadoPago(citaId)
    }

    DialogoForm(
        titulo = if (esPsico) "Evolución de la sesión #${ses.numero}" else "Completar sesión #${ses.numero}",
        subtitulo = if (esPsico) "Registro clínico de psicología" else if (!verClinico) "Asistencia y cobro de la sesión" else "Registra lo realizado en la sesión",
        textoAccion = if (esPsico) "Guardar evolución y completar" else if (cobrar) "✓ Completar y cobrar" else "✓ Completar",
        accionHabilitada = rubroListo && (!cobrar || (pagoMonto.toDoubleOrNull() ?: 0.0) > 0) &&
            // Fotos comprimiéndose: se espera (un instante) para no perderlas.
            (fotosSesion?.preparando ?: 0) == 0 &&
            // Dental: se espera a que cargue "¿Qué se le hizo hoy?" (un instante).
            !(verClinico && esDental && pacienteId.isNotBlank() && piezasListas == null),
        onCancelar = onCancelar,
        onAccion = {
            val pago = if (cobrar) pagoMonto.toDoubleOrNull()?.takeIf { it > 0 }?.let { it to pagoMetodo } else null
            // Sin el permiso, solo asistencia y cobro: nada clínico viaja (null = no tocar).
            if (!verClinico) onConfirmar(null, null, dejoRx, pago, null, null)
            else onConfirmar(if (esPsico) ses.notas else tecnicas.trim().ifBlank { null }, if (esPsico) mejorias.trim() else mejorias.trim().ifBlank { null }, dejoRx, pago,
                if (esDental && piezasListas == true) piezas else null,
                if (esFisio) dolorInicio to dolorFin else null)
        },
    ) {
        if (!rubroListo) {
            Text(if (errorRubro) "No se pudo identificar la especialidad. Reintenta para abrir el formulario correcto." else "Cargando formulario de la sesión…", color = c.textoSuave)
            if (errorRubro) TextButton(onClick = { intentoRubro++ }) { Text("Reintentar") }
            return@DialogoForm
        }
        // Informativo: nunca bloquea completar.
        if (estadoPago?.mostrable == true) {
            pe.saniape.app.ui.clinica.agenda.componentes.BadgeEstadoPago(estadoPago)
            Spacer(Modifier.height(12.dp))
        }
        // Sin 'historia_clinica': se completa sin lo clínico, y se dice una vez por qué.
        if (!verClinico) {
            pe.saniape.app.ui.clinica.AvisoHistoriaClinicaOculta()
            Spacer(Modifier.height(12.dp))
        }
        // Aviso: el paciente dejó RX pendiente en la sesión anterior (se recuerda aquí).
        if (anterior != null && AvisoRx.dejoRx(anterior)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.pendBg).border(1.dp, c.pend, RoundedCornerShape(Sania.shape.sm.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⚕️", fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Este ${LocalTerminologiaPaciente.current.paciente} dejaba RX", color = c.pend, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Quedó pendiente en la sesión #${anterior.numero}. Recuérdaselo.",
                        color = c.texto, fontSize = 11.sp, modifier = Modifier.padding(top = 1.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Lo que se LEE mientras se escribe: contexto del caso y sesión anterior,
        // arriba y plegables (el contexto abierto en la #1; la anterior, en fisio).
        if (caso.cargando || caso.contexto?.tieneDatos == true) {
            pe.saniape.app.ui.clinica.BloqueContextoCaso(
                caso, pe.saniape.app.data.staff.contextoAbiertoInicial(ses.numero, anterior != null),
            )
            Spacer(Modifier.height(12.dp))
        }
        // Referencia de la sesión anterior: se muestra SIEMPRE que exista (antes se
        // ataba a `muestraMejorias` y desaparecía en casos donde igual era útil).
        if (anterior != null && (notasPrev != null || mejoriasPrev != null)) {
            pe.saniape.app.ui.clinica.BloqueSesionAnterior(
                numero = anterior.numero, fecha = anterior.fecha, notas = notasPrev, mejorias = mejoriasPrev,
                psicologia = esPsico,
                eva = if (esFisio) pe.saniape.app.data.staff.textoEva(anterior.dolorInicio, anterior.dolorFin) else null,
                abiertoInicial = pe.saniape.app.data.staff.anteriorAbiertaInicial(esFisio),
            )
            Spacer(Modifier.height(12.dp))
        }

        // Odontología: de TODO lo pendiente del paciente, qué se le hizo hoy.
        // Lo marcado suma su procedimiento a lo realizado (sumarTecnica).
        if (verClinico && esDental && pacienteId.isNotBlank()) {
            TarjetaForm(titulo = "Odontograma", icono = "🦷") {
                pe.saniape.app.ui.clinica.odontologia.PiezasTratadas(
                    pacienteId = pacienteId, tratamientoId = tratamientoId, sesionId = ses.id,
                    seleccion = piezas, onSeleccion = { piezas = it },
                    onCargado = { piezasListas = it },
                    onProcedimiento = { nombre -> tecnicas = pe.saniape.app.data.staff.sumarTecnica(tecnicas, nombre) },
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        // Fisioterapia: dolor al entrar / al salir (opcional).
        if (esFisio && verClinico) {
            pe.saniape.app.ui.clinica.fisio.BloqueEva(
                dolorInicio, dolorFin, onInicio = { dolorInicio = it }, onFin = { dolorFin = it },
            )
            Spacer(Modifier.height(12.dp))
        }
        if (verClinico && vitales != null) {
            pe.saniape.app.ui.clinica.fisio.BloqueSignosVitalesCierre(vitales)
        }
        // 🧰 Inventario clínico: lo usado en la sesión (solo con el agregado activo).
        pe.saniape.app.ui.clinica.fisio.BloqueConsumoCierre(clave = ses.id, procedimientoId = procedimientoId)

        if (esPsico) {
            pe.saniape.app.ui.clinica.psico.EvolucionSesionCampos(mejorias) { mejorias = it }
        } else if (verClinico) {
        TarjetaForm(titulo = "Procedimientos realizados", icono = "🩹") {
            pe.saniape.app.ui.clinica.agenda.componentes.TecnicasInput(
                value = tecnicas, onChange = { tecnicas = it }, especialidadId = especialidadId,
            )
            // Fisioterapia: dictar las técnicas ("TENS y compresa caliente") → chips para revisar.
            if (dictado != null && dictado.disponible) {
                Spacer(Modifier.height(6.dp))
                pe.saniape.app.ui.clinica.fisio.BotonDictar(dictado, "tecnicas")
            }
            // De dónde viene lo que ya está escrito: que el fisio sepa que lo trajo el
            // sistema (para leerlo y ajustar), no que lo tecleó él.
            val vienePrevia = anterior?.notas?.takeIf { it.isNotBlank() } == tecnicas && tecnicas.isNotBlank()
            if (vienePrevia && anterior != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "↩ Es lo mismo de la sesión #${anterior.numero}. Ajusta si cambió algo.",
                    color = c.textoSuave, fontSize = 11.sp,
                )
            }
            // Atajos: volver a lo anterior (si lo borró) o al plan del tratamiento.
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                anterior?.notas?.takeIf { it.isNotBlank() && it != tecnicas }?.let { previas ->
                    ChipCompletar("↩ Repetir sesión #${anterior.numero}") { tecnicas = previas }
                }
                tecnicasSugeridas?.takeIf { it.isNotBlank() && it != tecnicas }?.let { plan ->
                    ChipCompletar("📋 Plan del tratamiento") { tecnicas = plan }
                }
            }
        }

        }

        if (muestraMejorias && !esPsico && verClinico) {
            Spacer(Modifier.height(12.dp))
            TarjetaForm(titulo = "Mejorías / evolución", icono = "↗") {
                androidx.compose.material3.OutlinedTextField(colors = coloresCampoForm(), 
                    value = mejorias, onValueChange = { mejorias = it },
                    placeholder = { Text(pe.saniape.app.data.staff.placeholderMejorias(rubroCierre), color = c.textoSuave) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                )
                // Chips rápidos: los añaden al texto en vez de teclear (evolución típica).
                Spacer(Modifier.height(8.dp))
                if (esFisio) {
                    // Fisioterapia: los mismos chips que la web (tocar agrega / quita) + dictado.
                    pe.saniape.app.ui.clinica.fisio.ChipsMejoriaFisio(mejorias) { mejorias = it }
                    if (dictado != null && dictado.disponible) {
                        Spacer(Modifier.height(8.dp))
                        pe.saniape.app.ui.clinica.fisio.BotonDictar(dictado, "mejorias")
                    }
                } else androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Nunca los de fisio fuera de fisio: psicoterapia tiene los suyos.
                    pe.saniape.app.data.staff.mejoriasRapidasNoFisio(rubroCierre).forEach { chip ->
                        ChipCompletar(chip) {
                            mejorias = if (mejorias.isBlank()) chip else "$mejorias, $chip"
                        }
                    }
                }
            }
        }

        if (!esPsico && verClinico) {
        // Toggle "El paciente dejó RX": marca que quedó con una RX pendiente, para
        // avisarlo al abrir su próxima sesión. Disponible en cualquier sesión (incl. #1).
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                .background(if (dejoRx) c.pendBg else c.fondo)
                .border(1.dp, if (dejoRx) c.pend else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .clickable { dejoRx = !dejoRx }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(if (dejoRx) c.pend else c.superficie)
                    .border(1.dp, if (dejoRx) c.pend else c.borde, RoundedCornerShape(Sania.shape.sm.dp)),
                contentAlignment = Alignment.Center,
            ) { if (dejoRx) Text("✓", color = c.sobreNavy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("El ${LocalTerminologiaPaciente.current.paciente} dejó RX", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("Se le avisará al abrir su próxima sesión", color = c.textoSuave, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 1.dp))
            }
            Text("⚕️", fontSize = 16.sp)
        }

        }

        // 📋 Escalas de la especialidad (EVA, Fitzpatrick, Glogau…): sin escalas no ocupa nada.
        if (escalas != null && !esPsico && verClinico && pacienteId.isNotBlank()) {
            pe.saniape.app.ui.clinica.escalas.BloqueEscalasCierre(especialidadId, pacienteId, escalas)
        }

        // 📷 Fotos de la sesión (como la web): se suben al completar.
        if (fotosSesion != null && !esPsico && verClinico) {
            Spacer(Modifier.height(12.dp))
            BloqueFotosSesion(fotosSesion)
        }

        // Fisioterapia: dejarle ejercicios de apoyo para casa. Aquí solo se pregunta;
        // se eligen después de completar, en la pestaña 🏠 de la ficha.
        // (El mismo interruptor que el cierre desde la agenda.)
        if (esFisio && dejarEjercicios != null && verClinico) {
            Spacer(Modifier.height(12.dp))
            pe.saniape.app.ui.clinica.fisio.BloqueDejarEjercicios(dejarEjercicios)
        }

        // Cobro en el mismo paso (paridad con la web): toggle "¿pagó esta sesión?".
        // El mismo bloque que el cierre de sesión desde la agenda (BloqueCobroSesion).
        if (muestraPago) {
            Spacer(Modifier.height(12.dp))
            BloqueCobroSesion(
                cobrar = cobrar, onCobrar = { cobrar = it },
                monto = pagoMonto, onMonto = { pagoMonto = it },
                metodo = pagoMetodo, onMetodo = { pagoMetodo = it },
            )
        }
    }
}

/**
 * Crear una sesión para un tratamiento (esencial de la web):
 *  - fecha/hora con pickers nativos + duración; avisa si la fecha/hora ya pasó.
 *  - profesional de la(s) misma(s) especialidad(es) del tratamiento (o fijo si vinculado).
 *  - número de sesión informativo (no editable).
 *  - estado (Planificada / En progreso / Completada).
 *  - costo: Sesión suelta = editable; Paquete = informativo (incluida en el paquete).
 *  - notas clínicas. El pago se registra aparte (en la sección Pagos).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ModalCrearSesion(
    t: TratamientoPaciente,
    miTerapeutaId: String?,
    puedePagos: Boolean,
    pacienteId: String? = null,
    onCancelar: () -> Unit,
    /** «📅 Agendar las N restantes»: (desde, hora, profesional, cuántas faltan). */
    onPlanEntero: ((String, String, String?, Int) -> Unit)? = null,
    /** Premium/Plus (03/12/2026): con fecha de un día anterior viene «Completada» de entrada. */
    completarPasadas: Boolean = false,
    // pago = (monto, método) si activó "¿el paciente pagó?" — momento 1 del cobro (web).
    onGuardar: (fecha: String, hora: String, duracion: Int, terapeutaId: String?, estado: String, costo: Double?, notas: String?, pago: Pair<Double, String>?) -> Unit,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    val esPaquete = t.modalidad == "Paquete"
    var cobrar by remember { mutableStateOf(false) }
    var pagoMonto by remember { mutableStateOf("") }
    var pagoMetodo by rememberMetodoPagoInicial(pacienteId)
    var fecha by remember { mutableStateOf(pe.saniape.app.ui.clinica.agenda.hoyIso()) }
    var hora by remember { mutableStateOf(pe.saniape.app.ui.proximaHoraEnPunto()) }
    var duracion by remember { mutableStateOf(45) }
    var estado by remember { mutableStateOf("Planificada") }
    // En suelta el costo se pre-llena con el precio por sesión; en paquete es informativo (0).
    var costo by remember { mutableStateOf(if (esPaquete) "" else (t.precioPorSesion?.toString() ?: "")) }
    var notas by remember { mutableStateOf("") }
    var terapeutaId by remember { mutableStateOf(miTerapeutaId ?: t.terapeutaId) }
    var mostrarFecha by remember { mutableStateOf(false) }
    var mostrarHora by remember { mutableStateOf(false) }
    // La fecha y la hora de la regla única (la misma de la web): antes abría en
    // HOY con la próxima hora en punto. `tocado` = quien agenda ya las cambió.
    var tocado by remember { mutableStateOf(false) }
    var sugerencia by remember { mutableStateOf<String?>(null) }
    var faltanPlan by remember { mutableStateOf(0) }
    LaunchedEffect(t.id) {
        val p = pe.saniape.app.data.staff.ProximaCitaRepo.proponer(tratamientoId = t.id, modo = "agendar")?.propuesta
            ?: return@LaunchedEffect
        faltanPlan = p.faltanPlan ?: 0
        if (tocado) return@LaunchedEffect
        fecha = p.fecha; hora = p.hora
        if (miTerapeutaId == null && p.terapeutaId != null) terapeutaId = p.terapeutaId
        sugerencia = "Fecha sugerida ${p.porQue}."
    }

    // Profesionales de la(s) especialidad(es) del tratamiento. (El número de sesión ya no
    // se calcula aquí: lo asigna el servidor por fecha al guardar; evita una consulta extra.)
    var terapeutas by remember { mutableStateOf<List<pe.saniape.app.data.staff.TerapeutaConEsp>>(emptyList()) }
    LaunchedEffect(t.id) {
        terapeutas = runCatching { PacientesRepo.terapeutasConEspecialidad() }.getOrDefault(emptyList())
    }
    // Especialidades del profesional actual del tratamiento → filtra colegas de la misma especialidad.
    val espsDelTrat = terapeutas.find { it.id == t.terapeutaId }?.especialidadIds ?: emptyList()
    val colegas = if (espsDelTrat.isEmpty()) terapeutas
        else terapeutas.filter { ter -> ter.especialidadIds.any { it in espsDelTrat } }

    // Aviso si la fecha/hora elegida ya pasó (solo advertencia, igual que la web).
    val hoy = pe.saniape.app.ui.clinica.agenda.hoyIso()
    val fechaPasada = fecha < hoy
    // Ya se atendió (gemelo de lib/atencion-pasada): un día anterior viene
    // «Completada»; elegir el estado a mano manda.
    var estadoTocado by remember { mutableStateOf(false) }
    LaunchedEffect(fechaPasada) {
        if (completarPasadas && !estadoTocado) estado = if (fechaPasada) "Completada" else "Planificada"
    }

    if (mostrarFecha) {
        // Abre en la fecha que ya tiene el campo, no en hoy.
        val estadoP = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(fecha))
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    estadoP.selectedDateMillis?.let { ms ->
                        val d = kotlinx.datetime.Instant.fromEpochMilliseconds(ms)
                            .toLocalDateTime(kotlinx.datetime.TimeZone.UTC).date
                        fecha = "${d.year}-${d.monthNumber.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
                        tocado = true
                    }
                    mostrarFecha = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarFecha = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { androidx.compose.material3.DatePicker(state = estadoP) }
    }
    if (mostrarHora) {
        val partes = hora.split(":")
        val estadoP = androidx.compose.material3.rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = pe.saniape.app.data.FormatoHora.es24,
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarHora = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    hora = "${estadoP.hour.toString().padStart(2, '0')}:${estadoP.minute.toString().padStart(2, '0')}"
                    tocado = true
                    mostrarHora = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarHora = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { androidx.compose.material3.TimePicker(state = estadoP) } }
    }

    DialogoForm(
        // Sin "#N": el número lo asigna el servidor por ORDEN CRONOLÓGICO al guardar
        // (renumerarSesionesPorFecha). Mostrarlo aquí engañaba: una sesión con fecha
        // anterior a otras ya creadas terminaba con un número distinto al del título.
        titulo = "Nueva sesión",
        subtitulo = if (esPaquete) "Incluida en el paquete" else "Sesión suelta",
        textoAccion = if (cobrar) "Agendar y cobrar" else "Agendar sesión",
        accionHabilitada = fecha.isNotBlank() && hora.isNotBlank() &&
            (!cobrar || (pagoMonto.toDoubleOrNull() ?: 0.0) > 0),
        onCancelar = onCancelar,
        onAccion = {
            val pago = if (cobrar) pagoMonto.toDoubleOrNull()?.takeIf { it > 0 }?.let { it to pagoMetodo } else null
            onGuardar(
                fecha.trim(), hora.trim(), duracion, terapeutaId, estado,
                if (esPaquete) null else costo.toDoubleOrNull(),
                notas.trim().ifBlank { null },
                pago,
            )
        },
    ) {
        TarjetaForm(titulo = "Programación", icono = "📅") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { EtqForm("Fecha"); SelectorBoxFicha(fecha) { mostrarFecha = true } }
                Column(Modifier.weight(1f)) {
                    // «Ahora» = lo mismo que elegir fecha y hora en los selectores.
                    pe.saniape.app.ui.componentes.EtiquetaConAhora(
                        zona = t.sedeId?.let { pe.saniape.app.ui.componentes.zonaParaAhora(it) },
                        onAhora = { a -> fecha = a.fecha; hora = a.hora; tocado = true },
                    ) { EtqForm("Hora") }
                    SelectorBoxFicha(hora12(hora)) { mostrarHora = true }
                }
            }
            sugerencia?.takeIf { !tocado }?.let {
                Text(it, color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            // El plan entero de una vez (días + hora + desde): no de a una.
            if (onPlanEntero != null && faltanPlan > 1) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .border(1.dp, c.navy, RoundedCornerShape(Sania.shape.sm.dp))
                        .clickable { onPlanEntero(fecha, hora, terapeutaId, faltanPlan) }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("📅 Agendar las $faltanPlan restantes", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(10.dp))
            EtqForm("Duración")
            ChipsDuracion(duracion, onChange = { duracion = it })
            if (fechaPasada) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.pendBg).padding(10.dp)) {
                    Text("⚠ La fecha elegida ya pasó. Si la sesión ya ocurrió, está bien registrarla.",
                        color = c.pend, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        TarjetaForm(titulo = "Atención", icono = "🩺") {
            EtqForm("Profesional")
            if (miTerapeutaId != null) {
                SelectorBoxFicha("${colegas.find { it.id == miTerapeutaId }?.nombre ?: "Tú"} (tú)", bloqueado = true) {}
            } else {
                SelectorListaFicha(colegas, colegas.find { it.id == terapeutaId },
                    { it.nombre }, "Sin asignar") { terapeutaId = it.id }
            }
            Spacer(Modifier.height(10.dp))
            EtqForm("Estado")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Planificada", "En progreso", "Completada").forEach { e ->
                    val activo = estado == e
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .background(if (activo) c.navy else c.superficie)
                            .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                            .clickable { estado = e; estadoTocado = true }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(e, color = if (activo) c.sobreNavy else c.texto, fontSize = 11.sp,
                        fontWeight = if (activo) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
                }
            }
            if (puedePagos) {
                Spacer(Modifier.height(10.dp))
                if (esPaquete) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.purpleBg).padding(10.dp)) {
                        Column {
                            Text("📦 Sesión incluida en el paquete", color = c.purple,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("El paquete se cobra aparte (puede pagarse en partes). Registra los abonos en Pagos.",
                                color = c.texto, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                } else {
                    EtqForm("Costo de la sesión (${simboloMoneda(moneda)})")
                    CampoFicha("", costo, soloNumero = true) { costo = it }
                }
            }
            // Notas clínicas: solo con 'historia_clinica' (sin él se agenda sin notas).
            if (pe.saniape.app.data.staff.LocalVerHistoriaClinica.current) {
                Spacer(Modifier.height(10.dp))
                EtqForm("Notas clínicas")
                CampoFicha("", notas, multilinea = true) { notas = it }
            }
        }

        // Pago anticipado (momento 1 del cobro, como el "¿pagó esta sesión?" web).
        // También en paquete: un abono al plan puede entrar aquí mismo.
        if (puedePagos) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(if (cobrar) c.chipBg else c.fondo)
                    .border(1.dp, if (cobrar) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                    .clickable {
                        cobrar = !cobrar
                        if (cobrar && pagoMonto.isBlank()) pagoMonto = costo.ifBlank { "" }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(if (cobrar) c.navy else c.superficie)
                        .border(1.dp, if (cobrar) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp)),
                    contentAlignment = Alignment.Center,
                ) { if (cobrar) Text("✓", color = c.sobreNavy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("¿El ${LocalTerminologiaPaciente.current.paciente} pagó esta sesión?", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (esPaquete) "Entra como abono del paquete" else "Se registra junto con la sesión",
                        color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 1.dp))
                }
                Text("💳", fontSize = 16.sp)
            }
            if (cobrar) {
                Spacer(Modifier.height(8.dp))
                TarjetaForm(titulo = "Cobro", icono = "💳") {
                    EtqForm("Monto (${simboloMoneda(moneda)})")
                    CampoFicha("", pagoMonto, soloNumero = true) { pagoMonto = it }
                    Spacer(Modifier.height(10.dp))
                    EtqForm("Método")
                    ChipsMetodoPago(pagoMetodo) { pagoMetodo = it }
                }
            }
        }
    }
}

/** Editar una cita-hito ya realizada (Consulta/Evaluación): fecha/hora/notas (no toca costo). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ModalEditarCitaHito(
    cita: pe.saniape.app.data.staff.CitaHito,
    flujo: FlujoClinica = FlujoClinica(),
    onCancelar: () -> Unit,
    onGuardar: (fecha: String, hora: String, notas: String?) -> Unit,
) {
    val c = Sania.colors
    var fecha by remember { mutableStateOf(cita.fecha) }
    var hora by remember { mutableStateOf(cita.hora ?: "09:00") }
    var notas by remember { mutableStateOf(cita.notas ?: "") }
    var mostrarFecha by remember { mutableStateOf(false) }
    var mostrarHora by remember { mutableStateOf(false) }

    if (mostrarFecha) {
        // Abre en la fecha que ya tiene el campo, no en hoy.
        val estadoP = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(fecha))
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    estadoP.selectedDateMillis?.let { ms ->
                        val d = kotlinx.datetime.Instant.fromEpochMilliseconds(ms)
                            .toLocalDateTime(kotlinx.datetime.TimeZone.UTC).date
                        fecha = "${d.year}-${d.monthNumber.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
                    }
                    mostrarFecha = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarFecha = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { androidx.compose.material3.DatePicker(state = estadoP) }
    }
    if (mostrarHora) {
        val partes = hora.split(":")
        val estadoP = androidx.compose.material3.rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0, is24Hour = pe.saniape.app.data.FormatoHora.es24,
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarHora = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    hora = "${estadoP.hour.toString().padStart(2, '0')}:${estadoP.minute.toString().padStart(2, '0')}"
                    mostrarHora = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarHora = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { androidx.compose.material3.TimePicker(state = estadoP) } }
    }

    DialogoForm(
        titulo = "Editar ${cita.tipo.lowercase()}",
        subtitulo = "${cita.fecha}${cita.hora?.let { " · ${hora12(it)}" } ?: ""}",
        textoAccion = "Guardar",
        onCancelar = onCancelar,
        onAccion = { onGuardar(fecha.trim(), hora.trim(), notas.trim().ifBlank { null }) },
    ) {
        TarjetaForm(titulo = flujo.nombreTipo(cita.tipo), icono = if (cita.tipo == "Consulta") "💬" else "🔍") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { EtqForm("Fecha"); SelectorBoxFicha(fecha) { mostrarFecha = true } }
                Column(Modifier.weight(1f)) {
                    pe.saniape.app.ui.componentes.EtiquetaConAhora(onAhora = { a -> fecha = a.fecha; hora = a.hora }) {
                        EtqForm("Hora")
                    }
                    SelectorBoxFicha(hora12(hora)) { mostrarHora = true }
                }
            }
            Spacer(Modifier.height(10.dp))
            EtqForm("Notas")
            CampoFicha("", notas, multilinea = true) { notas = it }
            Spacer(Modifier.height(4.dp))
            Text("El precio/cobro no se edita aquí (afecta caja). Hazlo desde la web si es necesario.",
                color = c.textoSuave, fontSize = 10.sp)
        }
    }
}

@Composable
private fun EtqMini(t: String) {
    Text(t.uppercase(), color = Sania.colors.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun SelectorBoxFicha(valor: String, bloqueado: Boolean = false, onClick: () -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
            .background(if (bloqueado) c.chipBg else c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(enabled = !bloqueado) { onClick() }.padding(horizontal = 12.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(valor, color = c.texto, fontSize = Sania.txt.cuerpo)
        Text(if (bloqueado) "🔒" else "▾", color = c.navy, fontSize = 12.sp)
    }
}

@Composable
private fun <T> SelectorListaFicha(items: List<T>, elegido: T?, etiqueta: (T) -> String, placeholder: String, onElegir: (T) -> Unit) {
    val c = Sania.colors
    var abierto by remember { mutableStateOf(false) }
    Column {
        SelectorBoxFicha(elegido?.let(etiqueta) ?: placeholder) { abierto = !abierto }
        if (abierto) {
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp)
                    .clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)),
            ) {
                if (items.isEmpty()) {
                    Text("(Sin opciones)", color = c.textoSuave, fontSize = Sania.txt.pequeno,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp))
                }
                items.forEach { item ->
                    Text(etiqueta(item), color = c.texto, fontSize = Sania.txt.cuerpo,
                        modifier = Modifier.fillMaxWidth().clickable { onElegir(item); abierto = false }
                            .padding(horizontal = 12.dp, vertical = 11.dp))
                }
            }
        }
    }
}

@Composable
private fun ModalEditarPaciente(
    paciente: PacienteStaff,
    /** "F" / "M" / null (ya leído por la ficha; si no, se lee al abrir). */
    sexoInicial: String?,
    onCancelar: () -> Unit,
    onGuardar: (EdicionPaciente) -> Unit,
) {
    val c = Sania.colors
    var nombre by remember { mutableStateOf(paciente.nombre) }
    var dni by remember { mutableStateOf(paciente.dni ?: "") }
    // Tipo del documento: se MUESTRA el guardado → el de la HC → el deducido
    // (Perú: 8 dígitos = DNI, si no RUT). Solo se escribe si se ELIGE a mano (o
    // se borra el documento de una ficha que tenía tipo): lo adivinado no se
    // guarda, y una base sin la columna no rompe la edición.
    var paisDoc by remember { mutableStateOf(pe.saniape.app.data.staff.paisActivo()) }
    val opcionesTipoDoc = remember(paisDoc) { pe.saniape.app.data.staff.todasOpcionesDocumento(paisDoc) }
    var tipoDoc by remember { mutableStateOf(pe.saniape.app.data.staff.deducirTipoDocumento(paciente.dni, paisDoc)) }
    var tipoTocado by remember { mutableStateOf(false) }
    var tipoGuardado by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(paciente.id) {
        val doc = PacientesRepo.documentoDe(paciente.id, paciente.dni)
        tipoGuardado = doc.tipo
        // El país de la SEDE del paciente (si la tiene), no el de la sede activa.
        if (doc.sedeId != null) paisDoc = pe.saniape.app.data.staff.paisDeFila(doc.sedeId)
        if (!tipoTocado) tipoDoc = pe.saniape.app.data.staff.deducirTipoDocumento(paciente.dni, paisDoc, doc.tipo, doc.tipoHc)
    }
    var telefono by remember { mutableStateOf(paciente.telefono ?: "") }
    var email by remember { mutableStateOf(paciente.email ?: "") }
    var ocupacion by remember { mutableStateOf(paciente.ocupacion ?: "") }
    var edad by remember { mutableStateOf(paciente.edad?.toString() ?: "") }
    // Sexo (opcional; las curvas OMS son por sexo). Solo se escribe si se cambia.
    var sexoOriginal by remember { mutableStateOf(sexoInicial) }
    var sexo by remember { mutableStateOf(sexoInicial) }
    var sexoTocado by remember { mutableStateOf(false) }
    LaunchedEffect(paciente.id) {
        if (sexoInicial == null) {
            val leido = pe.saniape.app.data.staff.PediatriaRepo.sexoDe(paciente.id)
            sexoOriginal = leido
            if (!sexoTocado) sexo = leido
        }
    }
    // Sin 'historia_clinica': ni talla/peso, ni motivo/diagnóstico, ni síntomas (sus
    // valores se guardan como estaban). Contacto, apoderado, notas y semáforo, sí.
    val verHcEd = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current
    var talla by remember { mutableStateOf(paciente.talla?.toString() ?: "") }
    var peso by remember { mutableStateOf(paciente.peso?.toString() ?: "") }
    var observaciones by remember { mutableStateOf(paciente.observaciones ?: "") }
    var diagnostico by remember { mutableStateOf(paciente.diagnostico ?: "") }
    var patologias by remember { mutableStateOf(paciente.patologias.joinToString(", ")) }
    var tipoPatologia by remember { mutableStateOf(paciente.tipoPatologia ?: "") }
    var flag by remember { mutableStateOf(paciente.flag ?: "verde") }
    var apoderado by remember { mutableStateOf(paciente.datosApoderado) }
    // Fecha de ingreso (DALU 2026-10-07): corregible para quien llegó antes de Sania.
    val ingresoOriginal = paciente.fechaIngreso?.take(10) ?: ""
    var fechaIngreso by remember { mutableStateOf(ingresoOriginal) }

    DialogoForm(
        titulo = "Editar ${LocalTerminologiaPaciente.current.paciente}",
        subtitulo = paciente.nombre,
        textoAccion = "Guardar",
        accionHabilitada = nombre.isNotBlank(),
        onCancelar = onCancelar,
        onAccion = {
            val pats = patologias.split(",").map { it.trim() }.filter { it.isNotBlank() }
            onGuardar(EdicionPaciente(
                nombre = nombre.trim(), telefono = telefono.trim().ifBlank { null },
                ocupacion = ocupacion.trim().ifBlank { null },
                edad = edad.toIntOrNull(), flag = flag,
                diagnostico = diagnostico.trim().ifBlank { null },
                dni = dni.trim().ifBlank { null }, email = email.trim().ifBlank { null },
                patologias = pats, tipoPatologia = tipoPatologia.trim().ifBlank { null },
                talla = talla.toIntOrNull(), peso = peso.toDoubleOrNull(),
                observaciones = observaciones.trim().ifBlank { null },
                apoderado = apoderado,
                // Solo si se cambió: no se reescribe lo que ya estaba.
                fechaIngreso = fechaIngreso.takeIf { it != ingresoOriginal && fechaIngresoValida(it) },
                tocarTipoDocumento = tipoTocado || (dni.isBlank() && tipoGuardado != null),
                tipoDocumento = pe.saniape.app.data.staff.tipoDocumentoAGuardar(tipoDoc, dni, tipoTocado),
                tocarSexo = sexoTocado && sexo != sexoOriginal,
                sexo = sexo,
            ))
        },
    ) {
        TarjetaForm(titulo = "Datos del ${LocalTerminologiaPaciente.current.paciente}", icono = "👤") {
            CampoFicha("Nombre", nombre) { nombre = it }
            Spacer(Modifier.height(8.dp))
            // "soloNumero" filtraba letras y guiones: un RUT chileno o pasaporte
            // no se podía escribir (mismo bug que tenía el alta).
            EtqForm("Tipo de documento")
            pe.saniape.app.ui.clinica.ajustes.ChipsEleccion(opcionesTipoDoc, tipoDoc) { if (it != tipoDoc) { tipoDoc = it; tipoTocado = true } }
            Spacer(Modifier.height(6.dp))
            CampoFicha("Documento", dni) { dni = it.take(20) }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Teléfono", telefono) { telefono = it }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Email", email) { email = it }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Ocupación", ocupacion) { ocupacion = it }
            Spacer(Modifier.height(8.dp))
            CampoFechaIngreso(fecha = fechaIngreso, onCambio = { fechaIngreso = it })
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { CampoFicha("Edad", edad, soloNumero = true) { edad = it.take(3) } }
                if (verHcEd) {
                    Column(Modifier.weight(1f)) { CampoFicha("Talla (cm)", talla, soloNumero = true) { talla = it.take(3) } }
                    Column(Modifier.weight(1f)) {
                        CampoFicha("Peso (kg)", peso) { peso = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EtqForm("Sexo — opcional")
            SelectorSexo(sexo) { sexo = it; sexoTocado = true }
            Spacer(Modifier.height(8.dp))
            if (verHcEd) {
                CampoFicha("Motivo / Diagnóstico", diagnostico, multilinea = true) { diagnostico = it }
                Spacer(Modifier.height(8.dp))
            }
            CampoFicha("Observaciones (notas libres)", observaciones, multilinea = true) { observaciones = it }
            Spacer(Modifier.height(10.dp))
            EtqForm("Comportamiento (semáforo)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("verde" to c.ok, "amarillo" to c.pend, "rojo" to c.error).forEach { (f, col) ->
                    val activo = flag == f
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .background(if (activo) col else c.superficie)
                            .border(1.dp, col, RoundedCornerShape(Sania.shape.pill.dp))
                            .clickable { flag = f }.padding(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text(f.replaceFirstChar { it.uppercase() }, color = if (activo) c.sobreNavy else col,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
        // Apoderado: con la fecha de nacimiento manda ella; si no, la edad escrita.
        Spacer(Modifier.height(4.dp))
        SeccionApoderado(
            esMenor = pe.saniape.app.data.staff.Apoderado.esMenor(paciente.fechaNacimiento, edad.toIntOrNull()),
            datos = apoderado,
            onChange = { apoderado = it },
        )
        if (verHcEd) {
        Spacer(Modifier.height(12.dp))
        TarjetaForm(titulo = "Síntomas / patologías", icono = "🩹") {
            // Chips: los de las especialidades activas (los personalizados mandan) +
            // unos pocos del rubro (pool), como el formulario de la web.
            val chipsPac = pe.saniape.app.ui.clinica.rememberChipsPaciente(activo = true)
            CampoFicha("Síntomas (separa con comas)", patologias, multilinea = true) { patologias = it }
            pe.saniape.app.ui.clinica.FilaChipsSugeridos(
                chipsPac.sintomas,
                puesto = { pe.saniape.app.data.staff.chipPuesto(patologias, it) },
                onToca = { patologias = pe.saniape.app.data.staff.alternarChip(patologias, it) },
            )
            Spacer(Modifier.height(8.dp))
            CampoFicha("Tipo / rubro (opcional)", tipoPatologia) { tipoPatologia = it }
            pe.saniape.app.ui.clinica.FilaChipsSugeridos(
                chipsPac.tipos,
                puesto = { pe.saniape.app.data.staff.claveChip(it) == pe.saniape.app.data.staff.claveChip(tipoPatologia) },
                onToca = { t ->
                    tipoPatologia = if (pe.saniape.app.data.staff.claveChip(t) == pe.saniape.app.data.staff.claveChip(tipoPatologia)) "" else t
                },
            )
        }
        }
    }
}

/** Lo que el modal "Editar paciente" devuelve al guardar (un solo objeto en vez
 *  de una lambda de 13 parámetros posicionales imposible de leer). */
private data class EdicionPaciente(
    val nombre: String, val telefono: String?, val ocupacion: String?,
    val edad: Int?, val flag: String?, val diagnostico: String?,
    val dni: String?, val email: String?,
    val patologias: List<String>, val tipoPatologia: String?,
    val talla: Int?, val peso: Double?, val observaciones: String?,
    val apoderado: pe.saniape.app.data.staff.DatosApoderado,
    /** null = no se tocó. */
    val fechaIngreso: String? = null,
    /** true = se escribe el tipo de documento (cambió él o el documento). */
    val tocarTipoDocumento: Boolean = false,
    val tipoDocumento: String? = null,
    /** true = se escribe [sexo] (cambió). */
    val tocarSexo: Boolean = false,
    val sexo: String? = null,
)

@Composable
private fun CampoFicha(
    label: String, value: String, soloNumero: Boolean = false, multilinea: Boolean = false, onChange: (String) -> Unit,
) {
    val c = Sania.colors
    Text(label, color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
    androidx.compose.material3.OutlinedTextField(colors = coloresCampoForm(), 
        value = value,
        onValueChange = { if (soloNumero) onChange(it.filter { ch -> ch.isDigit() }) else onChange(it) },
        singleLine = !multilinea, minLines = if (multilinea) 2 else 1,
        keyboardOptions = if (soloNumero) androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number) else androidx.compose.foundation.text.KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
}

@Composable
private fun Etiqueta(t: String) {
    Text(t, color = Sania.colors.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun BotonContacto(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(Sania.shape.sm.dp))
            .tocable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}

/** Formatea un monto a 2 decimales (sin depender de String.format, no disponible en common). */
private fun formatoMonto(n: Double): String {
    // Redondeo (no truncado: 0.29 × 100 = 28.999…) y con signo delante.
    val cent = kotlin.math.round(n * 100).toLong()
    val abs = kotlin.math.abs(cent)
    return (if (cent < 0) "-" else "") + "${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
}

/** Tarjeta de estadística (Estado / Saldo / Próxima cita / Última atención). */
@Composable
private fun StatCard(
    label: String, valor: String, valorColor: androidx.compose.ui.graphics.Color, modifier: Modifier,
    /** Tarjeta tocable (p. ej. SALDO → resumen de pagos); null = solo lectura. */
    onClick: (() -> Unit)? = null,
    /** Texto chico bajo el valor que dice que se puede tocar ("Ver pagos ›"). */
    pista: String? = null,
) {
    val c = Sania.colors
    Column(
        modifier.clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .then(if (onClick != null) Modifier.clickable(onClickLabel = pista) { onClick() } else Modifier)
            .padding(12.dp),
    ) {
        Text(label, color = c.textoSuave, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        Spacer(Modifier.height(4.dp))
        Text(valor, color = valorColor, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (onClick != null && pista != null) {
            Text(pista, color = c.navy, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Pestaña Atenciones: Recorrido (FlujoGuiado) + tarjetas de tratamiento + nuevo tratamiento. */
@Composable
private fun ContenidoAtenciones(
    ctx: ContextoStaff,
    paciente: PacienteStaff,
    hitos: pe.saniape.app.data.staff.HitosPaciente?,
    recargaToken: Int,
    /** «🩺 Ver la consulta»: abre la consulta guiada de esa cita (solo lectura si ya se cerró). */
    onVerConsulta: (citaId: String) -> Unit = {},
    tratEsDental: (TratamientoPaciente) -> Boolean = { false },
    tratEsFisio: (TratamientoPaciente) -> Boolean = { false },
    onNuevoPaquete: (TratamientoPaciente) -> Unit = {},
    /** Servicios de evaluación psicológica (vacío = nada cambia) y abrir su espacio. */
    procsEvalPsico: Set<String> = emptySet(),
    onEvaluacionPsico: (TratamientoPaciente) -> Unit = {},
    onCompletarSesion: (SesionFicha, SesionFicha?, String?, TratamientoPaciente) -> Unit,
    /** 📝 Receta / indicaciones de cada tratamiento (null = no aplica). */
    recetaDe: (TratamientoPaciente) -> RecetaEnTarjeta? = { null },
    onRecargar: () -> Unit,
    onEditarTrat: (TratamientoPaciente) -> Unit,
    onAmpliarTrat: (TratamientoPaciente) -> Unit,
    onAmpliarTratCon: ((TratamientoPaciente, Int) -> Unit)? = null,
    onCambiarEstadoTrat: (String, String) -> Unit,
    onCrearSesion: (TratamientoPaciente) -> Unit,
    onNuevoTratamiento: () -> Unit,
    onEditarCita: (pe.saniape.app.data.staff.CitaHito) -> Unit,
    onDerivar: (TratamientoPaciente) -> Unit,
    puedeDerivar: Boolean,
    onAgendarControl: (TratamientoPaciente) -> Unit,
    onRegistrarAtencion: (TratamientoPaciente) -> Unit,
    /** Paciente dado de baja: se consulta, no se registra (ni tratamientos, ni sesiones, ni pagos). */
    soloLectura: Boolean = false,
    onAltaHecha: (TratamientoPaciente) -> Unit = {},
    /** «✓ Dar de alta» pedido desde la agenda: (tratamiento, señal) → la confirmación de su tarjeta. */
    altaPedida: Pair<String, Int>? = null,
    /** «💰 Cobrar N U» del mapa (flujo #1): (tratamiento, señal) → abre «Registrar pago» en su tarjeta. */
    pagoPedido: Pair<String, Int>? = null,
) {
    val c = Sania.colors
    // Sin 'historia_clinica': la evaluación psicológica (su espacio de trabajo) no se ofrece.
    val verHc = pe.saniape.app.data.staff.verHistoriaClinica(ctx)
    // Profesional vinculado en modo "lo mío": separa SUS tratamientos (con acciones) de los
    // de otros profesionales (solo lectura, para contexto clínico) — igual que la web.
    val filtrarMio = ctx.modoClinico && ctx.miTerapeutaId != null
    val mios = if (filtrarMio) paciente.tratamientos.filter { it.terapeutaId == ctx.miTerapeutaId }
        else paciente.tratamientos
    val otros = if (filtrarMio) paciente.tratamientos.filter { it.terapeutaId != ctx.miTerapeutaId }
        else emptyList()

    // Vivos arriba; los CERRADOS (Alta/Cancelado/Suspendido/Completado) van a un historial
    // colapsado para no hacer ruido — mismo criterio que la web.
    // Realizado con saldo: sigue arriba hasta cobrarlo (pe.saniape.app.data.staff.vaAlHistorial).
    val vivos = mios.filter {
        it.estado == "Activo" || (it.estado == "Completado" && !pe.saniape.app.data.staff.vaAlHistorial(it.estado, it.estadoPago))
    }
    val cerrados = mios.filter { pe.saniape.app.data.staff.vaAlHistorial(it.estado, it.estadoPago) }
    var verHistorial by remember(paciente.id) { mutableStateOf(false) }
    // El alta pedida puede ser de un tratamiento ya Completado (va al historial): se abre.
    LaunchedEffect(altaPedida) {
        if (altaPedida != null && cerrados.any { it.id == altaPedida.first }) verHistorial = true
    }

    // Flujo POR TRATAMIENTO: cada uno sigue las etapas de la especialidad de su
    // servicio. En una clínica con fisioterapia y odontología, un paciente puede
    // tener un tratamiento de cada una y los recorridos no son iguales
    // (odontología entra por el Diagnóstico, sin consulta previa).
    // Sin especialidades cargadas, o sin flujo propio, manda el de la clínica:
    // es el caso de casi todas y no cambia nada.
    var especialidades by remember { mutableStateOf<List<EspecialidadRef>>(emptyList()) }
    LaunchedEffect(Unit) {
        especialidades = runCatching { AgendaRepo.especialidadesRecientes() }.getOrDefault(emptyList())
    }
    val flujoDe = { t: TratamientoPaciente ->
        especialidades.find { it.id == t.especialidadId }.let { e -> ctx.flujo.paraEspecialidad(e?.flujoPreset, e?.nombre) }
    }

    // Render de UNA tarjeta (vivo o del historial) — mismo componente y acciones.
    val renderTrat: @Composable (TratamientoPaciente) -> Unit = { t ->
        Spacer(Modifier.height(Sania.dim.sm))
        // La cita-hito de ESTE tratamiento: la vinculada por tratamiento_id, o de su
        // misma especialidad (no de otra). Así el recorrido no mezcla especialidades.
        fun citaDeEste(lista: List<pe.saniape.app.data.staff.CitaHito>?) =
            lista?.firstOrNull { it.tratamientoId == t.id }
                ?: lista?.firstOrNull { t.especialidadId != null && it.especialidadId == t.especialidadId }
        val citaC = citaDeEste(hitos?.consultas)
        val citaE = citaDeEste(hitos?.evaluaciones)
        // La cita que ORIGINÓ el plan, si fue una consulta médica (consulta guiada).
        val origen = t.citaOrigenId?.let { id ->
            (hitos?.consultas.orEmpty() + hitos?.evaluaciones.orEmpty()).firstOrNull { it.id == id }
        }?.takeIf { pe.saniape.app.data.staff.citaEsMedicaGuiada(ctx.modulosClinicos.mapaMedico, false, it.especialidadId, null, null) }
        TarjetaTratamiento(
            consultaOrigen = origen, onVerConsulta = onVerConsulta,
            t = t, flujo = flujoDe(t), verPagos = ctx.puede("pagos"), esAdmin = ctx.esAdmin,
            puedeSesiones = ctx.puede("sesiones"),
            pacienteId = paciente.id, pacienteNombre = paciente.nombre, puedeFotos = ctx.can("fotosEvolutivas"),
            puedeIA = ctx.can("ia"),
            esDental = tratEsDental(t),
            esFisio = tratEsFisio(t),
            onNuevoPaquete = onNuevoPaquete,
            citasFuturasPendientes = hitos?.citasFuturasPendientes.orEmpty()
                .filter { it.first == t.id }.map { it.second },
            hayCitaPorDelante = hitos?.proximaCitaFecha != null,
            recargaToken = recargaToken,
            consultaDone = citaC != null, evalDone = citaE != null,
            citaConsulta = citaC, citaEvaluacion = citaE,
            citasTrat = hitos?.citasPorTrat?.get(t.id).orEmpty(),
            hitosCargados = hitos != null,
            onEditarCita = onEditarCita,
            onCompletarSesion = onCompletarSesion,
            receta = recetaDe(t),
            onCambioRealizado = onRecargar,
            onEditar = onEditarTrat, onAmpliar = onAmpliarTrat, onAmpliarCon = onAmpliarTratCon,
            onCambiarEstadoTrat = onCambiarEstadoTrat,
            onCrearSesion = onCrearSesion,
            // Derivar: requiere plan Premium Y que la clínica tenga >1 especialidad
            // (si solo hay una, no hay a dónde derivar).
            onDerivar = onDerivar, puedeDerivar = puedeDerivar,
            onAgendarControl = onAgendarControl,
            onRegistrarAtencion = onRegistrarAtencion,
            soloLectura = soloLectura,
            onAltaHecha = onAltaHecha,
            pedirAltaToken = altaPedida?.takeIf { it.first == t.id }?.second ?: 0,
            pedirPagoToken = pagoPedido?.takeIf { it.first == t.id }?.second ?: 0,
            esEvaluacionPsico = t.procedimientoId != null && t.procedimientoId in procsEvalPsico,
            bloqueEvaluacionPsico = if (verHc && t.procedimientoId != null && t.procedimientoId in procsEvalPsico) {
                {
                    pe.saniape.app.ui.clinica.psico.AccionesEvaluacionPsico(
                        tratamientoId = t.id, terapeutaId = t.terapeutaId, estado = t.estado,
                        rol = ctx.rol, miTerapeutaId = ctx.miTerapeutaId,
                        puedeCitas = ctx.puede("citas"), puedeSesiones = ctx.puede("sesiones"),
                        fichaInactiva = soloLectura, recargaToken = recargaToken,
                        onAbrir = { onEvaluacionPsico(t) }, onCitaAgregada = onRecargar,
                    )
                }
            } else null,
        )
    }

    Column {
        // Tratamientos: cada tarjeta lleva SU barra de recorrido (sin duplicar arriba).
        Etiqueta("Tratamientos")
        // "➕ Nuevo tratamiento" ARRIBA, como el encabezado de "Planes de atención" en la
        // web: abajo de todo quedaba escondido tras las tarjetas y el médico no lo veía.
        if (ctx.puede("sesiones") && !soloLectura) {
            Box(
                Modifier.fillMaxWidth().tourAncla("ficha.nuevo_tratamiento").clip(RoundedCornerShape(Sania.shape.md.dp))
                    .background(c.navy).clickable { onNuevoTratamiento() }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("➕ Nuevo tratamiento", color = c.sobreNavy, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(Sania.dim.sm))
        }
        if (mios.isEmpty() && otros.isEmpty()) {
            Text("Sin tratamientos registrados.", color = c.textoSuave, fontSize = Sania.txt.cuerpo)
        } else {
            vivos.forEach { renderTrat(it) }
            if (vivos.isEmpty() && cerrados.isNotEmpty()) {
                Text("Sin tratamientos activos.", color = c.textoSuave, fontSize = Sania.txt.cuerpo,
                    modifier = Modifier.padding(vertical = 4.dp))
            }
            // 📁 Historial colapsado (dado de alta / cancelado / suspendido / completado).
            if (cerrados.isNotEmpty()) {
                Spacer(Modifier.height(Sania.dim.md))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .clickable { verHistorial = !verHistorial }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (verHistorial) "▼" else "▶", color = c.textoSuave, fontSize = 11.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("📁 Historial de tratamientos (${cerrados.size})",
                        color = c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                if (verHistorial) cerrados.forEach { renderTrat(it) }
            }
        }

        // Otros tratamientos en la clínica (a cargo de otro profesional) — solo lectura.
        if (otros.isNotEmpty()) {
            Spacer(Modifier.height(Sania.dim.md))
            OtrosTratamientos(otros, verClinico = verHc, alPie = { t ->
                if (verHc && t.procedimientoId != null && t.procedimientoId in procsEvalPsico) {
                    pe.saniape.app.ui.clinica.psico.AccionesEvaluacionPsico(
                        tratamientoId = t.id, terapeutaId = t.terapeutaId, estado = t.estado,
                        rol = ctx.rol, miTerapeutaId = ctx.miTerapeutaId,
                        // Solo abrir: agregar citas es de quien lleva el tratamiento.
                        puedeCitas = false, puedeSesiones = false,
                        fichaInactiva = soloLectura, recargaToken = recargaToken,
                        onAbrir = { onEvaluacionPsico(t) }, onCitaAgregada = onRecargar,
                    )
                }
            })
        }
    }
}

/**
 * "Otros tratamientos en esta clínica" — los del paciente a cargo de OTRO profesional.
 * Solo lectura (para el contexto clínico del profesional vinculado): nombre, estado,
 * progreso, profesional, diagnóstico, y al expandir, las sesiones completadas. Igual que la web.
 */
@Composable
private fun OtrosTratamientos(
    otros: List<TratamientoPaciente>,
    /** Sin 'historia_clinica': sin diagnóstico ni notas de sesión (solo nombre, progreso, estado). */
    verClinico: Boolean = true,
    /** Algo más bajo cada tratamiento (la evaluación psicológica que atendió). */
    alPie: @Composable (TratamientoPaciente) -> Unit = {},
) {
    val c = Sania.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
    ) {
        Text("📋 OTROS TRATAMIENTOS EN ESTA CLÍNICA", color = c.textoSuave, fontSize = 10.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        Text(if (verClinico) "A cargo de otro profesional · solo lectura, para tu contexto clínico"
            else "A cargo de otro profesional · solo lectura",
            color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 1.dp, bottom = 8.dp))
        otros.forEach { t ->
            var abierto by remember(t.id) { mutableStateOf(false) }
            var sesiones by remember(t.id) { mutableStateOf<List<SesionFicha>?>(null) }
            LaunchedEffect(abierto) {
                if (abierto && sesiones == null) {
                    sesiones = runCatching { PacientesRepo.sesionesDe(t.id) }
                        .getOrDefault(emptyList()).filter { it.estado == "Completada" }.sortedBy { it.numero }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.fondo).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                    .clickable { abierto = !abierto }.padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (abierto) "▼" else "▶", color = c.textoSuave, fontSize = 9.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(t.procedimiento ?: t.especialidadNombre ?: "Tratamiento",
                        color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${t.sesionesCompletadas}/${t.totalSesiones} ses.", color = c.textoSuave, fontSize = 11.sp)
                }
                Text(listOfNotNull(t.terapeutaNombre, t.estado).joinToString(" · "),
                    color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(start = 15.dp, top = 1.dp))
                if (verClinico) t.diagnostico?.takeIf { it.isNotBlank() }?.let {
                    Text("Dx: $it", color = c.texto, fontSize = 11.sp, modifier = Modifier.padding(start = 15.dp, top = 2.dp))
                }
                if (abierto) {
                    Spacer(Modifier.height(6.dp))
                    when (val s = sesiones) {
                        null -> Text("Cargando…", color = c.textoSuave, fontSize = 11.sp)
                        else -> if (s.isEmpty()) {
                            Text("Sin sesiones realizadas aún", color = c.textoSuave, fontSize = 11.sp)
                        } else s.forEach { ses ->
                            Column(Modifier.fillMaxWidth().padding(start = 15.dp, top = 3.dp)) {
                                Text("Sesión #${ses.numero} · ${ses.fecha}", color = c.texto, fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold)
                                if (verClinico) ses.notas?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, color = c.textoSuave, fontSize = 11.sp)
                                }
                                if (verClinico) ses.mejorias?.takeIf { it.isNotBlank() }?.let {
                                    Text("↗ $it", color = c.ok, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                alPie(t)
            }
        }
    }
}

/**
 * Pestaña Pagos: resumen financiero del paciente SIN duplicar la PagoCard de Atenciones.
 * Mini-resumen total (acordado/pagado/saldo) + una fila RESUMIDA por tratamiento (cifras +
 * barra + estado de pago). Cobrar/editar se hace en Atenciones (botón "Ver →" lleva ahí).
 */
@Composable
private fun ContenidoPagos(
    ctx: ContextoStaff, paciente: PacienteStaff, recargaToken: Int, onVerEnAtenciones: () -> Unit,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    var resumen by remember { mutableStateOf<pe.saniape.app.data.staff.ResumenPagos?>(null) }
    LaunchedEffect(paciente.id, recargaToken) {
        resumen = runCatching { PacientesRepo.resumenPagosDe(paciente.tratamientos) }.getOrNull()
    }

    val facturables = paciente.tratamientos.filter { it.estado != "Cancelado" && it.estado != "Eliminado" }
    val r = resumen

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Mini-resumen total
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Text("💰 RESUMEN DE PAGOS", color = c.textoSuave, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CifraPago("Acordado", r?.let { "${simboloMoneda(moneda)} ${formatoMonto(it.acordado)}" } ?: "…", c.texto, Modifier.weight(1f))
                CifraPago("Pagado", r?.let { "${simboloMoneda(moneda)} ${formatoMonto(it.pagado)}" } ?: "…", c.ok, Modifier.weight(1f))
                CifraPago("Saldo", r?.let { "${simboloMoneda(moneda)} ${formatoMonto(it.saldo)}" } ?: "…",
                    if (r != null && r.saldo > 0.005) c.error else c.ok, Modifier.weight(1f))
            }
            if (r != null && r.aFavor > 0.005) {
                Spacer(Modifier.height(8.dp))
                Text("💚 A favor ${simboloMoneda(moneda)} ${formatoMonto(r.aFavor)} (saldo disponible para pagar otro tratamiento)", color = c.ok,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (facturables.isEmpty()) {
            Text("Sin tratamientos facturables.", color = c.textoSuave, fontSize = Sania.txt.cuerpo)
        } else {
            // Resumen POR tratamiento (no la PagoCard completa — eso vive en Atenciones).
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                    .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
            ) {
                Text("POR TRATAMIENTO", color = c.textoSuave, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                facturables.forEachIndexed { i, t ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde).padding(vertical = 0.dp))
                    FilaPagoResumen(
                        t = t, pagado = r?.porTratamiento?.get(t.id) ?: 0.0,
                        aFavor = r?.aFavorPorTratamiento?.get(t.id) ?: 0.0,
                        onVer = onVerEnAtenciones,
                    )
                }
            }
            Text("El detalle de cada pago y el cobro se gestionan en la pestaña Atenciones.",
                color = c.textoSuave, fontSize = 10.sp)
        }
    }
}

/** Fila resumida de pagos de un tratamiento: nombre + acordado/pagado/saldo + barra + estado. */
@Composable
private fun FilaPagoResumen(t: TratamientoPaciente, pagado: Double, aFavor: Double, onVer: () -> Unit) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    val acordado = t.montoAcordado
    val saldo = (acordado - pagado).coerceAtLeast(0.0)
    val frac = if (acordado > 0) (pagado / acordado).toFloat().coerceIn(0f, 1f) else 0f
    // Suelta: el estado guardado puede ir un paso atrás de lo atendido → manda la cuenta en vivo.
    val estadoPagoMostrado = t.estadoPagoVivo(pagado)
    val pagoEst = EstadosColor.cita(when (estadoPagoMostrado) { "Pagado" -> "Confirmada"; "Parcial" -> "Pendiente"; else -> "Cancelada" })
    Column(Modifier.fillMaxWidth().clickable { onVer() }.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${if (t.esConsulta) "🩺" else if (t.modalidad == "Paquete") "📦" else "🎫"} ${t.procedimiento ?: "Plan de atención"}",
                color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(pagoEst.bg)
                .padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text(estadoPagoMostrado ?: "—", color = pagoEst.fg, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
            Text("Ver →", color = c.navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Acordado ${simboloMoneda(moneda)} ${formatoMonto(acordado)}", color = c.textoSuave, fontSize = 11.sp)
            Text("Pagado ${simboloMoneda(moneda)} ${formatoMonto(pagado)}", color = c.ok, fontSize = 11.sp)
            // A favor: ya calculado en resumenPagosDe (reglas en data/SaldoAFavor.kt;
            // en suelta/consulta cuenta lo realizado, no solo el acordado).
            if (aFavor > 0.0) {
                Text("A favor ${simboloMoneda(moneda)} ${formatoMonto(aFavor)}", color = c.ok, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            } else {
                Text("Saldo ${simboloMoneda(moneda)} ${formatoMonto(saldo)}", color = if (saldo > 0.005) c.error else c.ok, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(5.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.chipBg)) {
            Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.ok))
        }
    }
}

@Composable
private fun CifraPago(label: String, valor: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val c = Sania.colors
    Column(
        modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.fondo)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(10.dp),
    ) {
        Text(label.uppercase(), color = c.textoSuave, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(valor, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/**
 * Pestaña Resumen (espeja la web): info card (datos + IMC), datos clínicos importantes
 * (editables), Resumen IA (plan Plus, streaming→texto completo) e Historia clínica (PDF).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ContenidoResumen(
    ctx: ContextoStaff, paciente: PacienteStaff, acciones: pe.saniape.app.ui.AccionesNativas,
    onEditarClinico: () -> Unit,
    /** Servicios de evaluación psicológica: con uno, la historia puede llevar el informe (Admin/tratante). */
    procsEvalPsico: Set<String> = emptySet(),
    /** Abre la historia clínica nativa (por especialidad). */
    onVerHistoria: () -> Unit = {},
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    // Sin 'historia_clinica' el Resumen queda con los datos del paciente: lo clínico
    // (talla/peso/IMC, campos clínicos, alergias, vitales, síntomas, IA, historia) no.
    val verHc = pe.saniape.app.data.staff.verHistoriaClinica(ctx)
    // Resumen IA persistido: estado inicial desde el paciente (se generó antes y quedó guardado).
    var aiTexto by remember(paciente.id) { mutableStateOf(paciente.resumenIa) }
    var aiFecha by remember(paciente.id) { mutableStateOf(paciente.resumenIaFecha) }
    var aiEstado by remember(paciente.id) { mutableStateOf(paciente.resumenIaEstado) }   // generando|listo|error|null
    var aiAviso by remember(paciente.id) { mutableStateOf<String?>(null) }                // "ocupado" u otro

    // Mientras esté "generando" (la IA corre en el servidor ~1-2 min), hacemos polling suave:
    // revisamos cada 6s y, al terminar, mostramos el resultado SOLO — sin que el usuario tenga
    // que salir y volver a entrar a la ficha. Se reactiva cada vez que aiEstado pasa a generando.
    LaunchedEffect(paciente.id, aiEstado) {
        if (aiEstado == "generando") {
            repeat(30) {   // ~3 min máx
                kotlinx.coroutines.delay(6000)
                val (txt, fecha, est) = PacientesRepo.resumenIaDe(paciente.id)
                if (est != "generando") {
                    aiTexto = txt; aiFecha = fecha; aiEstado = est
                    return@LaunchedEffect
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Info card: datos del paciente + IMC
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Etiqueta("Datos del ${LocalTerminologiaPaciente.current.paciente}")
            val imcTxt = paciente.imc?.let { "${formatoMonto(it)}" }
            // Tipo del documento (pasaporte, carné, CI…; si no, el de su HC) y la
            // sede del paciente: se leen aparte y solo si pueden cambiar el rótulo —
            // una clínica de un local con DNI de 8 dígitos (DALU) no lee nada.
            val leerTipoDoc = pe.saniape.app.data.staff.hayQueLeerTipoDocumento(
                paciente.dni, pe.saniape.app.data.staff.StaffContextoRepo.actual?.multiSede == true)
            var docPac by remember(paciente.id) { mutableStateOf(pe.saniape.app.data.staff.DocumentoPaciente()) }
            LaunchedEffect(paciente.id, leerTipoDoc) {
                if (leerTipoDoc) docPac = PacientesRepo.documentoDe(paciente.id, paciente.dni)
            }
            val paisDoc = pe.saniape.app.data.staff.paisDeFila(docPac.sedeId)
            val datos = listOfNotNull(
                paciente.dni?.let { pe.saniape.app.data.staff.etiquetaDocumentoPaciente(docPac.tipo, paisDoc, it, docPac.tipoHc) to it },
                paciente.edad?.let { "Edad" to "$it años" },
                paciente.ocupacion?.let { "Ocupación" to it },
                paciente.talla?.takeIf { verHc }?.let { "Talla" to "$it cm" },
                paciente.peso?.takeIf { verHc }?.let { "Peso" to "${formatoMonto(it)} kg" },
                imcTxt?.takeIf { verHc }?.let { "IMC" to it },
                paciente.fechaIngreso?.let { "Ingreso" to it },
                paciente.apoderadoNombre?.takeIf { it.isNotBlank() }?.let { n ->
                    "Apoderado" to (n + (paciente.apoderadoParentesco?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""))
                },
                paciente.apoderadoDni?.takeIf { it.isNotBlank() }?.let { "DNI apod." to it },
                paciente.apoderadoTelefono?.takeIf { it.isNotBlank() }?.let { "Tel. apod." to it },
            )
            if (datos.isEmpty()) Text("Sin datos adicionales.", color = c.textoSuave, fontSize = Sania.txt.cuerpo)
            datos.forEach { (k, v) ->
                Row(Modifier.padding(vertical = 1.dp)) {
                    Text("$k:", color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.width(80.dp))
                    Text(v, color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Lo de abajo es clínico: sin 'historia_clinica' la pestaña termina aquí
        // (el aviso del candado ya está arriba de las pestañas).
        if (!verHc) return@Column

        // Campos personalizados de la clínica (capilar: densidad; estética: fototipo…) —
        // solo aparece si la clínica definió campos en su configuración.
        CamposCustomPaciente(
            pacienteId = paciente.id,
            valoresIniciales = paciente.camposCustom,
        )

        // Datos clínicos importantes (editables)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text("IMPORTANTE PARA EL TRATAMIENTO", color = c.textoSuave, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp, modifier = Modifier.weight(1f))
                Text("✏ Editar", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onEditarClinico() })
            }
            FilaClinica("Diagnóstico", paciente.diagnostico)
            FilaClinica("Alergias", paciente.alergias)
            FilaClinica("Medicación", paciente.medicacionActual)
            FilaClinica("Antecedentes", paciente.antecedentes)
        }

        // 📈 Signos vitales del triaje (última toma + evolución + tomas). Solo con
        // el triaje de la clínica encendido (`vitalesVisiblesEnFicha`) y si el
        // paciente tiene tomas; en DALU/RENOVA (apagado) no consulta nada.
        if (ctx.modulosClinicos.triaje) SignosVitalesFicha(pacienteId = paciente.id, edad = paciente.edad)

        // Síntomas / patologías (chips morados), con el tipo/rubro como subtítulo.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Text(
                "SÍNTOMAS" + (paciente.tipoPatologia?.let { " · $it" } ?: ""),
                color = c.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(8.dp))
            if (paciente.patologias.isEmpty()) {
                Text("Sin registrar", color = c.textoSuave, fontSize = 12.sp)
            } else {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    paciente.patologias.forEach { pat ->
                        Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.purpleBg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(pat, color = c.purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Resumen IA (plan Plus)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Text("✨ RESUMEN CLÍNICO CON IA", color = c.textoSuave, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(8.dp))
            if (!ctx.can("ia")) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.chipBg).padding(12.dp)) {
                    Text("🔒 El resumen con IA es una función del plan Plus.", color = c.textoSuave, fontSize = 11.sp)
                }
            } else {
                val generando = aiEstado == "generando"

                // Banner de estado mientras se genera (corre en el servidor, ~1-2 min).
                if (generando) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.chipBg).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = c.navy, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Generando el análisis… tarda 1-2 min. Aparecerá aquí al terminar.",
                            color = c.texto, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // Aviso "ocupado" (el VPS ya genera el de otro paciente).
                aiAviso?.let {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.pendBg).border(1.dp, c.pend, RoundedCornerShape(Sania.shape.sm.dp)).padding(12.dp)) {
                        Text("⏳ $it", color = c.texto, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // Texto del último resumen (si ya hay uno guardado).
                aiTexto?.takeIf { it.isNotBlank() }?.let { texto ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.chipBg).padding(12.dp)) {
                        Text(texto, color = c.texto, fontSize = 12.sp)
                    }
                    aiFecha?.let {
                        Text("Actualizado: ${it.take(16).replace("T", " ")}",
                            color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    // El análisis ya se guarda; "Copiar" se quitó. Solo Imprimir/Guardar PDF.
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                            .clickable { acciones.abrirHtml(htmlResumenIA(paciente, texto), paciente.nombre) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("🖨 Imprimir / Guardar PDF", color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.height(8.dp))
                }

                // Botón generar / regenerar (deshabilitado mientras genera).
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(if (generando) c.borde else c.navy)
                        .clickable(enabled = !generando) {
                            scope.launch {
                                aiAviso = null
                                when (val r = PacientesRepo.pedirResumenIA(paciente.id)) {
                                    is PacientesRepo.ResumenPedido.Generando -> aiEstado = "generando"
                                    is PacientesRepo.ResumenPedido.Ocupado -> aiAviso = r.mensaje
                                    is PacientesRepo.ResumenPedido.Error -> aiAviso = r.mensaje
                                }
                            }
                        }.padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (generando) "Generando…" else if (!aiTexto.isNullOrBlank()) "↺ Regenerar análisis" else "Generar análisis médico",
                        color = c.sobreNavy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        // Historia clínica: pantalla NATIVA armada por el servidor (apartados por especialidad
        // en Premium/Plus, formato estándar en Básico). Desde ahí se imprime/comparte el PDF.
        // Con una web vieja la pantalla cae sola al HTML imprimible de siempre.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        ) {
            Text("📂 HISTORIA CLÍNICA", color = c.textoSuave, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
            Text("Filiación, antecedentes, atenciones firmadas y un apartado por especialidad — para revisar aquí o imprimir/compartir en PDF.",
                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.navy)
                    .clickable { onVerHistoria() }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Ver historia clínica",
                    color = c.sobreNavy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // 🧠 La misma historia con el informe psicológico vigente y/o los puntajes de
        // tests (contrato §13.3). Solo Admin/tratante y con una evaluación psicológica.
        pe.saniape.app.ui.clinica.psico.HistoriaPsicoTarjeta(
            pacienteId = paciente.id, pacienteNombre = paciente.nombre,
            tratamientos = paciente.tratamientos, procsEvalPsico = procsEvalPsico,
            rol = ctx.rol, miTerapeutaId = ctx.miTerapeutaId, acciones = acciones,
        )
    }
}

@Composable
private fun FilaClinica(etq: String, valor: String?) {
    val c = Sania.colors
    Row(Modifier.padding(vertical = 2.dp)) {
        Text("$etq:", color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.width(90.dp))
        Text(valor?.takeIf { it.isNotBlank() } ?: "—",
            color = if (valor.isNullOrBlank()) c.textoSuave else c.texto, fontSize = 12.sp,
            fontWeight = if (valor.isNullOrBlank()) FontWeight.Normal else FontWeight.Medium)
    }
}

/**
 * HTML imprimible del resumen clínico IA (espeja imprimirResumenIA de la web): encabezado
 * con datos del paciente + el texto generado + sello de advertencia (la IA es apoyo, no
 * reemplaza el juicio clínico). Se abre en el visor nativo con "Imprimir / Guardar PDF".
 */
private fun htmlResumenIA(paciente: PacienteStaff, resumen: String): String {
    fun esc(s: String?): String = (s ?: "")
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val datos = listOfNotNull(
        paciente.dni?.let { "DNI: ${esc(it)}" },
        paciente.edad?.let { "Edad: $it años" },
        paciente.diagnostico?.let { "Diagnóstico: ${esc(it)}" },
    ).joinToString(" · ")
    return """<!doctype html><html lang="es"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Resumen clínico - ${esc(paciente.nombre)}</title>
<style>
 body{font-family:system-ui,-apple-system,sans-serif;color:#111827;max-width:760px;margin:0 auto;padding:24px;line-height:1.5}
 h1{color:#1e2d5e;font-size:1.4rem;margin:0 0 4px}
 .meta{color:#6b7280;font-size:0.85rem;margin-bottom:16px}
 .texto{white-space:pre-wrap;font-size:0.95rem;background:#f7f8fc;border:1px solid #dde1f0;border-radius:10px;padding:16px}
 .sello{margin-top:18px;font-size:0.78rem;color:#92400e;background:#fef3c7;border:1px solid #d97706;border-radius:8px;padding:10px}
 @media print{@page{margin:1.4cm}}
</style></head><body>
 <h1>Resumen clínico — ${esc(paciente.nombre)}</h1>
 <div class="meta">${esc(datos)}</div>
 <div class="texto">${esc(resumen)}</div>
 <p class="sello">⚠️ Resumen generado con asistencia de IA como apoyo al profesional. No reemplaza el juicio clínico ni constituye un diagnóstico. Revísalo antes de usarlo.</p>
</body></html>"""
}

/** Modal editar el recordatorio de recepción de un tratamiento. */
@Composable
private fun ModalNotaRecepcion(
    textoInicial: String,
    onCancelar: () -> Unit,
    onGuardar: (texto: String?) -> Unit,
) {
    val c = Sania.colors
    var texto by remember { mutableStateOf(textoInicial) }
    DialogoForm(
        titulo = "Recordatorio de recepción",
        subtitulo = "Una nota que verá quien atienda en recepción",
        textoAccion = "Guardar",
        onCancelar = onCancelar,
        onAccion = { onGuardar(texto.trim().ifBlank { null }) },
    ) {
        TarjetaForm(titulo = "Nota", icono = "📌") {
            androidx.compose.material3.OutlinedTextField(colors = coloresCampoForm(), 
                value = texto, onValueChange = { texto = it },
                placeholder = { Text("Ej. El ${LocalTerminologiaPaciente.current.paciente} debe traer su receta / pagó la mitad…", color = c.textoSuave) },
                modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
            Text("Se muestra como recordatorio en la ficha. Déjalo vacío para quitarlo.",
                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Modal editar datos clínicos: diagnóstico, alergias, medicación, antecedentes. */
@Composable
private fun ModalDatosClinicos(
    paciente: PacienteStaff,
    onCancelar: () -> Unit,
    onGuardar: (diag: String?, alergias: String?, medic: String?, antec: String?) -> Unit,
) {
    var diag by remember { mutableStateOf(paciente.diagnostico ?: "") }
    var alergias by remember { mutableStateOf(paciente.alergias ?: "") }
    var medic by remember { mutableStateOf(paciente.medicacionActual ?: "") }
    var antec by remember { mutableStateOf(paciente.antecedentes ?: "") }
    DialogoForm(
        titulo = "Datos clínicos",
        subtitulo = paciente.nombre,
        textoAccion = "Guardar",
        onCancelar = onCancelar,
        onAccion = {
            onGuardar(diag.trim().ifBlank { null }, alergias.trim().ifBlank { null },
                medic.trim().ifBlank { null }, antec.trim().ifBlank { null })
        },
    ) {
        TarjetaForm(titulo = "Importante para el tratamiento", icono = "📋") {
            CampoFicha("Diagnóstico", diag, multilinea = true) { diag = it }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Alergias", alergias, multilinea = true) { alergias = it }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Medicación actual", medic, multilinea = true) { medic = it }
            Spacer(Modifier.height(8.dp))
            CampoFicha("Antecedentes", antec, multilinea = true) { antec = it }
        }
    }
}

/** Marcas de la carga de la ficha (no se pintan: deciden si Realtime recarga). */
private class RelojCargaFicha {
    /** Cuándo empezó la última carga ([pe.saniape.app.data.staff.relojMonotonoMs]). */
    var iniciada: Long? = null
    /** Último evento de una ráfaga que llegó con el cierre de sesión abierto. */
    var pendienteRealtime: Long? = null
}

/**
 * «📅 Agendar las N restantes» (2026-10-24): el plan entero de una vez, gemelo
 * de PlanEnteroAgendar de la web. Días de la semana (L M X J V S D) + hora +
 * desde → la lista con los conflictos marcados (feriado, cierre, vacaciones del
 * profesional, fuera de horario, el paciente ya tiene otra cita, sin cupo) →
 * quitar alguna → guardar todas en un toque. La regla y el guardado son del
 * servidor (POST /api/staff/sesion/plan · ProximaCitaRepo); si una falla, las
 * demás quedan y se listan las que faltaron.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ModalPlanEntero(
    inicial: PlanEnteroInicial,
    onCancelar: () -> Unit,
    onListo: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    // El servicio ya programa sus sesiones: solo se elige la 1.ª (03/12/2026).
    val serie = inicial.serieIntervaloDias
    var dias by remember { mutableStateOf(setOf(pe.saniape.app.data.staff.diaSemanaPlan(inicial.desde))) }
    var hora by remember { mutableStateOf(inicial.hora) }
    var desde by remember { mutableStateOf(inicial.desde) }
    var cantidad by remember { mutableStateOf(if (serie != null) "1" else inicial.faltan.toString()) }
    var primeraEseDia by remember { mutableStateOf(false) }
    var filas by remember { mutableStateOf<List<pe.saniape.app.data.staff.FilaPlanSesion>?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var mostrarFecha by remember { mutableStateOf(false) }
    var mostrarHora by remember { mutableStateOf(false) }
    // Una clave por envío: reintentar el mismo envío no duplica (el servidor es idempotente).
    val claveEnvio = remember { pe.saniape.app.data.staff.ClaveEnvioPlan() }

    if (mostrarFecha) {
        val estadoP = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(desde))
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    estadoP.selectedDateMillis?.let { ms ->
                        val d = kotlinx.datetime.Instant.fromEpochMilliseconds(ms)
                            .toLocalDateTime(kotlinx.datetime.TimeZone.UTC).date
                        desde = "${d.year}-${d.monthNumber.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
                        filas = null
                    }
                    mostrarFecha = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarFecha = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { androidx.compose.material3.DatePicker(state = estadoP) }
    }
    if (mostrarHora) {
        val partes = hora.split(":")
        val estadoP = androidx.compose.material3.rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
            is24Hour = pe.saniape.app.data.FormatoHora.es24,
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarHora = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    hora = "${estadoP.hour.toString().padStart(2, '0')}:${estadoP.minute.toString().padStart(2, '0')}"
                    filas = null
                    mostrarHora = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { mostrarHora = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { androidx.compose.material3.TimePicker(state = estadoP) } }
    }

    // Las fechas se arman SOLAS al cambiar el patrón (2026-10-31, como la web: el
    // botón «Ver fechas» era un paso que nadie entendía). Cambiar el patrón cancela
    // el pedido anterior (LaunchedEffect), así una respuesta vieja no pisa la nueva.
    var errorFechas by remember { mutableStateOf<String?>(null) }
    // En serie el «patrón» es el día elegido: una sola fecha.
    val diasEf = if (serie != null) setOf(pe.saniape.app.data.staff.diaSemanaPlan(desde)) else dias
    LaunchedEffect(diasEf, hora, desde, cantidad, primeraEseDia) {
        filas = null; errorFechas = null
        if (diasEf.isEmpty() || desde.isBlank() || hora.isBlank()) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        trabajando = true
        try {
            // El mismo cálculo del servidor (horario, cupo, feriados, otra cita): para el
            // día de la atención (si se marcó) y para el patrón, que sigue desde el día
            // siguiente con una sesión menos.
            val total = (cantidad.toIntOrNull() ?: inicial.faltan).coerceIn(1, 40)
            val dia = inicial.diaAtencion?.takeIf { primeraEseDia }
            val repo = pe.saniape.app.data.staff.ProximaCitaRepo
            val ese = dia?.let { repo.previsualizarPlan(inicial.tratamientoId, inicial.terapeutaId, hora, it,
                listOf(pe.saniape.app.data.staff.diaSemanaPlan(it)), 1) }
            val restantes = total - (if (dia != null) 1 else 0)
            val desdePatron = if (dia != null && desde <= dia) pe.saniape.app.data.staff.sumarDiasIso(dia, 1) else desde
            val patron = if (restantes > 0) repo.previsualizarPlan(
                inicial.tratamientoId, inicial.terapeutaId, hora, desdePatron, diasEf.toList().sorted(), restantes,
            ) else pe.saniape.app.data.staff.ProximaCitaRepo.Previa.Ok(emptyList())
            val fallo = listOfNotNull(ese, patron).filterIsInstance<pe.saniape.app.data.staff.ProximaCitaRepo.Previa.Error>().firstOrNull()
            if (fallo != null) errorFechas = fallo.mensaje
            else filas = ((ese as? pe.saniape.app.data.staff.ProximaCitaRepo.Previa.Ok)?.filas.orEmpty().take(1)) +
                (patron as pe.saniape.app.data.staff.ProximaCitaRepo.Previa.Ok).filas
        } finally { trabajando = false }
    }
    // Hora de UNA fecha: el patrón pone la misma a todas, pero un día puede ir a otra.
    var editandoHora by remember { mutableStateOf<Int?>(null) }
    var horasCambiadas by remember { mutableStateOf(setOf<Int>()) }
    editandoHora?.let { idx ->
        val fila = filas?.getOrNull(idx)
        if (fila == null) { editandoHora = null } else {
            val partes = fila.hora.split(":")
            val estadoP = androidx.compose.material3.rememberTimePickerState(
                initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
                initialMinute = partes.getOrNull(1)?.toIntOrNull() ?: 0,
                is24Hour = pe.saniape.app.data.FormatoHora.es24,
            )
            androidx.compose.material3.DatePickerDialog(
                onDismissRequest = { editandoHora = null },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val h = "${estadoP.hour.toString().padStart(2, '0')}:${estadoP.minute.toString().padStart(2, '0')}"
                        // Los avisos (cupo, otra cita…) eran de la hora anterior: el servidor vuelve a mirar al guardar.
                        filas = filas?.mapIndexed { j, x -> if (j == idx) x.copy(hora = h, conflictos = emptyList()) else x }
                        horasCambiadas = horasCambiadas + idx
                        editandoHora = null
                    }) { Text("Aceptar", color = c.navy) }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { editandoHora = null }) { Text("Cancelar", color = c.textoSuave) } },
            ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { androidx.compose.material3.TimePicker(state = estadoP) } }
        }
    }

    val marcadas = filas?.count { it.incluida } ?: 0
    DialogoForm(
        titulo = if (serie != null) "Agendar la 1.ª sesión" else "Agendar las ${inicial.faltan} restantes",
        subtitulo = inicial.nombre,
        textoAccion = when {
            filas == null -> if (trabajando) "Armando las fechas…" else "Agendar"
            trabajando -> "Agendando…"
            serie != null && inicial.faltan > 1 -> "Agendar la 1.ª (y ${inicial.faltan - 1} más solas)"
            marcadas == 1 -> "Agendar 1 sesión"
            else -> "Agendar $marcadas sesiones"
        },
        accionHabilitada = !trabajando && diasEf.isNotEmpty() && filas != null && marcadas > 0,
        onCancelar = onCancelar,
        onAccion = {
            val actuales = filas
            if (actuales != null) {
                trabajando = true
                scope.launch {
                    val elegidas = actuales.filter { it.incluida }
                    val res = pe.saniape.app.data.staff.ProximaCitaRepo.agendarPlan(
                        inicial.tratamientoId, inicial.terapeutaId, elegidas, claveEnvio.para(inicial.tratamientoId, elegidas),
                    )
                    trabajando = false
                    if (res.creadas > 0) pe.saniape.app.ui.Toaster.exito(when {
                        res.serieCreadas > 0 -> "1.ª sesión agendada y ${res.serieCreadas} más programadas por el servicio"
                        res.creadas == 1 -> "Sesión agendada"
                        else -> "${res.creadas} sesiones agendadas"
                    })
                    if (res.yaExistian > 0) pe.saniape.app.ui.Toaster.exito(
                        if (res.yaExistian == 1) "1 ya estaba agendada: no se duplicó" else "${res.yaExistian} ya estaban agendadas: no se duplicaron")
                    if (res.fallidas.isNotEmpty()) pe.saniape.app.ui.Toaster.error(
                        "No se agendaron ${res.fallidas.size}:\n" + pe.saniape.app.data.staff.textoFallidas(res.fallidas))
                    else if (res.creadas == 0 && res.yaExistian == 0) pe.saniape.app.ui.Toaster.error(res.error ?: "No se agendó ninguna sesión")
                    if (res.creadas > 0 || res.yaExistian > 0) onListo()
                }
            }
        },
    ) {
        if (serie != null) {
            val restantes = inicial.faltan - 1
            Text(
                "📅 Este servicio ya programa sus sesiones. Elige solo la 1.ª" +
                    if (restantes > 0) ": las otras $restantes se agendan solas cada $serie día${if (serie == 1) "" else "s"}, en días que atiendes." else ".",
                color = c.texto, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp),
            )
            TarjetaForm(titulo = "La 1.ª sesión", icono = "📅") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) { EtqForm("Fecha de la 1.ª"); SelectorBoxFicha(desde) { mostrarFecha = true } }
                    Column(Modifier.weight(1f)) {
                        pe.saniape.app.ui.componentes.EtiquetaConAhora(
                            onAhora = { a -> desde = a.fecha; hora = a.hora; filas = null },
                        ) { EtqForm("Hora") }
                        SelectorBoxFicha(hora12(hora)) { mostrarHora = true }
                    }
                }
                inicial.diaAtencion?.let { dia ->
                    val esHoy = dia == pe.saniape.app.data.staff.hoyClinicaIso()
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { primeraEseDia = !primeraEseDia; horasCambiadas = emptySet() },
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = primeraEseDia,
                            onCheckedChange = { primeraEseDia = it; horasCambiadas = emptySet() },
                            colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = c.navy),
                        )
                        Text("La 1.ª sesión es ${if (esHoy) "hoy" else "ese día"} (${pe.saniape.app.ui.fechaDMA(dia)})",
                            color = c.texto, fontSize = 13.sp)
                    }
                }
            }
        } else {
        Text(
            "Marca qué días de la semana viene y a qué hora: Sania arma las fechas y las revisas abajo antes de guardar.",
            color = c.texto, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp),
        )
        TarjetaForm(titulo = "Patrón", icono = "📅") {
            EtqForm("¿Qué días viene?")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pe.saniape.app.data.staff.CHIPS_DIAS_PLAN.forEach { (dia, letra) ->
                    val activo = dia in dias
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .background(if (activo) c.navy else c.superficie)
                            .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
                            .clickable { dias = if (activo) dias - dia else dias + dia; horasCambiadas = emptySet() },
                        contentAlignment = Alignment.Center,
                    ) { Text(letra, color = if (activo) c.sobreNavy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { EtqForm("Desde"); SelectorBoxFicha(desde) { mostrarFecha = true } }
                Column(Modifier.weight(1f)) {
                    // «Ahora»: desde hoy a esta hora (lo mismo que los dos selectores).
                    pe.saniape.app.ui.componentes.EtiquetaConAhora(
                        onAhora = { a -> desde = a.fecha; hora = a.hora; filas = null },
                    ) { EtqForm("Hora") }
                    SelectorBoxFicha(hora12(hora)) { mostrarHora = true }
                }
            }
            Spacer(Modifier.height(10.dp))
            EtqForm("Sesiones")
            CampoFicha("", cantidad, soloNumero = true) { cantidad = it; horasCambiadas = emptySet() }
            inicial.diaAtencion?.let { dia ->
                val esHoy = dia == pe.saniape.app.data.staff.hoyClinicaIso()
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { primeraEseDia = !primeraEseDia; horasCambiadas = emptySet() },
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = primeraEseDia,
                        onCheckedChange = { primeraEseDia = it; horasCambiadas = emptySet() },
                        colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = c.navy),
                    )
                    Text(
                        "La 1.ª sesión es ${if (esHoy) "hoy" else "ese día"} (${pe.saniape.app.ui.fechaDMA(dia)}), aunque no sea uno de los días marcados",
                        color = c.texto, fontSize = 13.sp,
                    )
                }
            }
            val frase = pe.saniape.app.data.staff.fraseDelPatron(dias, hora12(hora), desde)
            if (frase.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val previo = inicial.diaAtencion?.takeIf { primeraEseDia }?.let { "${pe.saniape.app.ui.fechaDMA(it)} y luego: " }.orEmpty()
                Text("📅 $previo$frase", color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        }
        Spacer(Modifier.height(12.dp))
        val lista = filas
        when {
            diasEf.isEmpty() -> Text("Marca al menos un día de la semana.", color = c.error, fontSize = 12.sp)
            errorFechas != null -> Text(errorFechas.orEmpty(), color = c.error, fontSize = 12.sp)
            lista == null -> Text(if (trabajando) "Armando las fechas…" else "", color = c.textoSuave, fontSize = 12.sp)
            else -> TarjetaForm(
                titulo = "Estas son las fechas · $marcadas de ${lista.size}" + if (lista.any { it.conflictos.isNotEmpty() }) " · desmarca las que no van" else "",
                icono = "🗓",
            ) {
                lista.forEachIndexed { i, f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.size(22.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .background(if (f.incluida) c.navy else c.superficie)
                                .border(1.dp, if (f.incluida) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable { filas = lista.mapIndexed { j, x -> if (j == i) x.copy(incluida = !x.incluida) else x } },
                            contentAlignment = Alignment.Center,
                        ) { if (f.incluida) Text("✓", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${pe.saniape.app.data.staff.fechaLegibleCorta(f.fecha)} · ",
                                    color = if (f.incluida) c.texto else c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                // Tocar la hora la cambia solo para esta fecha.
                                Text("${hora12(f.hora)} ✎",
                                    color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable { editandoHora = i }
                                        .padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                            if (i in horasCambiadas) Text("Hora cambiada: el cupo se confirma al guardar.", color = c.textoSuave, fontSize = 11.sp)
                            if (f.conflictos.isNotEmpty()) Text(f.conflictos.joinToString(" · ") { it.mensaje },
                                color = c.error, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
