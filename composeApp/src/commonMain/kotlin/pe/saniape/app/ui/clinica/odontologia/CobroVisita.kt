package pe.saniape.app.ui.clinica.odontologia

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.AtencionPuntualRepo
import pe.saniape.app.data.staff.ReciboRepo
import pe.saniape.app.data.staff.RespuestaPuntual
import pe.saniape.app.data.staff.dineroActivo
import pe.saniape.app.data.staff.nuevoUuid
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.ChipsMetodoPago
import pe.saniape.app.ui.clinica.pacientes.DialogoForm
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.clinica.pacientes.rememberMetodoPagoInicial
import pe.saniape.app.ui.theme.Sania

/**
 * 💰 Cobrar la VISITA dental entera (07/12/2026, gemelo de components/odontologia/CobroVisita.tsx):
 * la atención puntual salió «sin cobrar» y recepción la cobra después desde la agenda. Antes el
 * 💰 cobraba solo la consulta y la curación quedaba colgada en la ficha. El servidor cobra todo
 * con UN medio (POST /api/staff/atencion-puntual/cobrar) y devuelve lo cobrado; después, el recibo.
 */
@Composable
fun DialogoCobroVisita(
    citaId: String,
    pacienteId: String,
    pacienteNombre: String?,
    /** Lo que falta (consulta + servicios), para mostrarlo: el monto real lo decide el servidor. */
    total: Double,
    onCerrar: () -> Unit,
    /** Cobrado: refrescar la agenda. */
    onCobrado: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    val acciones = pe.saniape.app.ui.recordarAcciones()
    var metodo by rememberMetodoPagoInicial(pacienteId)
    var cobrando by remember { mutableStateOf(false) }
    var cobrado by remember { mutableStateOf<Double?>(null) }
    var bajando by remember { mutableStateOf(false) }
    val idem = remember { mutableStateOf<String?>(null) }

    fun cobrar() {
        if (cobrando || metodo.isBlank()) return
        cobrando = true
        val clave = idem.value ?: nuevoUuid().also { idem.value = it }
        scope.launch {
            when (val r = AtencionPuntualRepo.cobrar(citaId, metodo, clave)) {
                is RespuestaPuntual.Ok -> { cobrado = r.valor; onCobrado() }
                is RespuestaPuntual.Error -> { idem.value = null; Toaster.error(r.mensaje) }
            }
            cobrando = false
        }
    }
    fun recibo(formato: String) {
        if (bajando) return
        bajando = true
        scope.launch {
            val pdf = ReciboRepo.pdf("atencion", citaId, formato)
            bajando = false
            if (pdf == null) Toaster.error("No se pudo generar el recibo. Revisa tu conexión.")
            else acciones.abrirPdf("recibo-atencion-$formato.pdf", pdf)
        }
    }

    DialogoForm(
        titulo = "💰 Cobrar la visita",
        subtitulo = pacienteNombre,
        textoAccion = when {
            cobrado != null -> "Listo"
            cobrando -> "Cobrando…"
            else -> "Cobrar ${dineroActivo(total)}"
        },
        accionHabilitada = !cobrando && (cobrado != null || metodo.isNotBlank()),
        onCancelar = { if (!cobrando) onCerrar() },
        onAccion = { if (cobrado != null) onCerrar() else cobrar() },
        textoCancelar = if (cobrado != null) "Cerrar" else "Cancelar",
    ) {
        val hecho = cobrado
        if (hecho == null) {
            Text("La consulta y lo que se hizo en esta visita, todo junto.", color = c.textoSuave, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { EtqForm("Medio de pago") }
                Text(dineroActivo(total), color = c.navy, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            }
            ChipsMetodoPago(metodo) { metodo = it }
        } else {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.okBg).padding(12.dp)) {
                Text("✓ Cobrado ${dineroActivo(hecho)} · $metodo", color = c.ok, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.activa) {
                    BotonComprobante("🧾 Boleta", Modifier.weight(1f)) { pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.abrir("atencion", citaId, "03") }
                    BotonComprobante("🏢 Factura", Modifier.weight(1f)) { pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.abrir("atencion", citaId, "01") }
                } else {
                    BotonComprobante("🧾 Recibo A4", Modifier.weight(1f)) { recibo("a4") }
                    BotonComprobante("🎫 Ticket", Modifier.weight(1f)) { recibo("ticket") }
                }
            }
        }
    }
}

@Composable
private fun BotonComprobante(texto: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).border(1.dp, c.navy, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
}
