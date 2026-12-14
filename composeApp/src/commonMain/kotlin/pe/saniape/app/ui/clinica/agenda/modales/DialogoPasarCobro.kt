package pe.saniape.app.ui.clinica.agenda.modales

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.CitaStaff
import pe.saniape.app.data.staff.CobroATratamientoRepo
import pe.saniape.app.data.staff.TratamientoParaCobro
import pe.saniape.app.data.staff.formatearDinero
import pe.saniape.app.data.staff.monedaDeFila
import pe.saniape.app.ui.theme.Sania

/**
 * «➡ Pasar el cobro a un tratamiento» (14/12/2026, gemelo de
 * components/citas/PasarCobroATratamiento.tsx): la consulta se cobró normal y el
 * paciente decidió tratarse. Recepción elige el tratamiento y lo pagado pasa a
 * ser su abono. La caja no cambia.
 */
@Composable
fun DialogoPasarCobro(
    cita: CitaStaff,
    guardando: Boolean,
    onCancelar: () -> Unit,
    onConfirmar: (tratamientoId: String, nombre: String?) -> Unit,
) {
    val c = Sania.colors
    val moneda = monedaDeFila(cita.sedeId)
    val monto = formatearDinero(cita.costo ?: 0.0, moneda, 2)
    val tipo = (cita.tipo ?: "cita").lowercase()
    var opciones by remember(cita.id) { mutableStateOf<List<TratamientoParaCobro>?>(null) }
    var errorLectura by remember(cita.id) { mutableStateOf(false) }
    var elegido by remember(cita.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(cita.id) {
        val pid = cita.pacienteId
        val lista = if (pid == null) emptyList() else CobroATratamientoRepo.tratamientos(pid, cita.id)
        if (lista == null) errorLectura = true
        opciones = lista ?: emptyList()
        elegido = lista?.firstOrNull()?.id
    }

    AlertDialog(
        onDismissRequest = { if (!guardando) onCancelar() },
        title = { Text("➡ Pasar el cobro a un tratamiento", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Lo que pagó en esta $tipo ($monto) pasa a ser abono del tratamiento que elijas. " +
                        "La caja no cambia: el dinero ya entró.",
                    color = c.textoSuave, fontSize = 13.sp,
                )
                val lista = opciones
                when {
                    lista == null -> Text("Cargando tratamientos…", fontSize = 13.sp, color = c.texto)
                    errorLectura -> Text("No se pudieron leer los tratamientos. Revisa la conexión.", fontSize = 13.sp, color = c.error)
                    lista.isEmpty() -> Text(
                        "No tiene un tratamiento todavía. Créalo primero y vuelve a esta opción.",
                        fontSize = 13.sp, color = c.texto,
                    )
                    else -> lista.forEach { t ->
                        val marcado = elegido == t.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .border(1.dp, if (marcado) c.navy else c.borde, RoundedCornerShape(12.dp))
                                .clickable(enabled = !guardando) { elegido = t.id }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            RadioButton(selected = marcado, onClick = { elegido = t.id }, enabled = !guardando)
                            Column {
                                Text(t.nombre ?: "Tratamiento", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = c.texto)
                                Text(
                                    if (t.citaOrigenId == cita.id) "creado desde esta cita" else t.estado.orEmpty(),
                                    fontSize = 11.sp, color = c.textoSuave,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val id = elegido
            TextButton(
                enabled = !guardando && id != null,
                onClick = { if (id != null) onConfirmar(id, opciones?.firstOrNull { it.id == id }?.nombre) },
            ) { Text(if (guardando) "Pasando…" else "Abonar $monto", fontWeight = FontWeight.Bold, color = c.navy) }
        },
        dismissButton = {
            TextButton(enabled = !guardando, onClick = onCancelar) { Text("Cancelar", color = c.textoSuave) }
        },
        containerColor = c.superficie,
    )
}
