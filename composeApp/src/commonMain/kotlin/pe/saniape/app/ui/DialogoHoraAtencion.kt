package pe.saniape.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.FormatoHora
import pe.saniape.app.data.HorarioAtencion
import pe.saniape.app.data.conHoraActual
import pe.saniape.app.data.horaEnFormato
import pe.saniape.app.data.horasDeAtencion
import pe.saniape.app.ui.theme.Sania

/**
 * LA HORA PARA AGENDAR (19/12/2026, gemelo del HoraInput `agenda` de la web).
 *
 * Jonathan: «¿quién se atiende a las 3 am?». El reloj circular de Android ofrecía
 * las 24 horas. Ahora se elige de una lista con las horas de atención de ESE día
 * (de la apertura a la última antes del cierre, sin la pausa), con la actual marcada.
 * «Otra hora» abre el reloj de siempre (regularizar una atención, una urgencia).
 * Sin horario de la clínica (servidor viejo), directo el reloj.
 *
 * `hora` y lo que devuelve `onElegir`: "HH:MM" en 24 h, como se guarda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoHoraAtencion(
    hora: String,
    fecha: String?,
    onElegir: (String) -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val dias = HorarioAtencion.dias
    val horas = remember(dias, fecha, hora) { horasDeAtencion(dias, fecha)?.let { conHoraActual(it, hora) } }
    var reloj by remember { mutableStateOf(horas == null) }

    if (reloj || horas == null) {
        val partes = hora.split(":")
        val estado = rememberTimePickerState(
            initialHour = partes.getOrNull(0)?.toIntOrNull() ?: 9,
            initialMinute = partes.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0,
            is24Hour = FormatoHora.es24,
        )
        DatePickerDialog(
            onDismissRequest = onCerrar,
            confirmButton = {
                TextButton(onClick = {
                    onElegir("${estado.hour.toString().padStart(2, '0')}:${estado.minute.toString().padStart(2, '0')}")
                    onCerrar()
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { TextButton(onClick = onCerrar) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { TimePicker(state = estado) } }
        return
    }

    val actual = hora.take(5)
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Elige la hora", fontWeight = FontWeight.Bold, color = c.texto) },
        text = {
            // Filas de 3 en un Column con scroll: nada de listas perezosas dentro del
            // diálogo (medición intrínseca del AlertDialog, ver app-intrinsic-lazyrow-crash).
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                horas.chunked(3).forEach { fila ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fila.forEach { h ->
                            val elegida = h == actual
                            Surface(
                                modifier = Modifier.weight(1f).clickable { onElegir(h); onCerrar() },
                                shape = RoundedCornerShape(10.dp),
                                color = if (elegida) c.navy else c.superficie,
                                border = if (elegida) null else BorderStroke(1.dp, c.borde),
                            ) {
                                Text(
                                    horaEnFormato(h),
                                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                    color = if (elegida) c.sobreNavy else c.texto,
                                    fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        repeat(3 - fila.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { reloj = true }) { Text("Otra hora", color = c.navy) } },
        dismissButton = { TextButton(onClick = onCerrar) { Text("Cancelar", color = c.textoSuave) } },
    )
}
