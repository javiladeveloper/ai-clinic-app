package pe.saniape.app.ui.clinica.agenda

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.AgendaRepo
import pe.saniape.app.data.staff.CitaManana
import pe.saniape.app.data.staff.FlujoClinica
import pe.saniape.app.data.staff.NivelRiesgo
import pe.saniape.app.ui.ManejarAtras
import pe.saniape.app.ui.hora12
import pe.saniape.app.ui.recordarAcciones
import pe.saniape.app.ui.theme.Sania

/**
 * 📋 Confirmar las de mañana (07/12/2026, gemelo de components/citas/ConfirmarManana.tsx):
 * solo las que faltan, la de más riesgo arriba. Cada fila: 💬 Escribir (el WhatsApp ya
 * escrito de la cita) o 📞, y «✓ Confirmó». La lista no se reordena: lo confirmado queda
 * en su lugar, en verde. Con el WhatsApp de la clínica conectado, en vez de 💬 va
 * 📲 Recordatorio: le llega con «Sí, asistiré / No podré ir / Reprogramar» y el «Sí»
 * confirma la cita solo (12/12/2026).
 */
@Composable
fun PantallaConfirmarManana(filas: List<CitaManana>, flujo: FlujoClinica, onCerrar: () -> Unit) {
    val c = Sania.colors
    ManejarAtras(activo = true, onAtras = onCerrar)
    val acciones = recordarAcciones()
    val scope = rememberCoroutineScope()
    var confirmadas by remember { mutableStateOf(setOf<String>()) }
    var escritas by remember { mutableStateOf(setOf<String>()) }
    var enviando by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val total = filas.size
    val directo = pe.saniape.app.ui.clinica.agenda.componentes.recordarRecordatorioDirecto()
    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().background(c.navyDark).padding(horizontal = Sania.dim.xl, vertical = Sania.dim.lg)) {
                Text("← Volver", color = c.sobreNavy, fontSize = Sania.txt.pequeno,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable(onClick = onCerrar).padding(vertical = 2.dp))
                Spacer(Modifier.height(2.dp))
                Text("📋 Confirmar las de mañana", color = c.sobreNavy, fontSize = Sania.txt.subtitulo, fontWeight = FontWeight.Bold)
                Text("Confirmadas ${confirmadas.size} de $total", color = c.sobreNavy.copy(alpha = 0.85f), fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                // Barra de avance.
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(c.sobreNavy.copy(alpha = 0.2f))) {
                    if (total > 0) Box(Modifier.fillMaxWidth(confirmadas.size.toFloat() / total).fillMaxHeight().clip(RoundedCornerShape(50)).background(c.okBg))
                }
            }
            error?.let { Text(it, color = c.error, fontSize = 12.sp, modifier = Modifier.padding(horizontal = Sania.dim.lg, vertical = 6.dp)) }
            if (filas.isEmpty()) {
                Text("No queda ninguna por confirmar. ✓", color = c.textoSuave, fontSize = 13.sp, modifier = Modifier.padding(Sania.dim.lg))
            } else LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Sania.dim.lg),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filas, key = { it.cita.id }) { item ->
                    val cita = item.cita
                    val lista = cita.id in confirmadas
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (lista) c.okBg else c.superficie)
                            .border(1.dp, if (lista) c.ok else c.borde, RoundedCornerShape(14.dp)).padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(hora12(cita.hora), color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cita.pacienteNombre ?: "Paciente", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val det = listOfNotNull(cita.tipo?.let { flujo.nombreTipo(it) }, cita.terapeutaNombre).joinToString(" · ")
                                if (det.isNotBlank()) Text(det, color = c.textoSuave, fontSize = 12.sp)
                            }
                            if (item.riesgo.nivel == NivelRiesgo.Alto && !lista) {
                                Text("⚠ riesgo", color = c.error, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(c.errorBg).padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val tel = cita.pacienteTelefono?.takeIf { it.isNotBlank() }
                            if (tel == null) {
                                Text("sin teléfono", color = c.textoSuave, fontSize = 12.sp)
                            } else {
                                val escrita = cita.id in escritas
                                // 📲 Desde el número de la clínica, con botones (si lo tiene conectado).
                                if (directo) pe.saniape.app.ui.clinica.agenda.componentes.BotonRecordatorio(cita.id)
                                else Boton(if (escrita) "💬 Escrito" else "💬 Escribir", Color(0xFF128C7E)) {
                                    val n = pe.saniape.app.data.staff.numeroWhatsApp(tel, pe.saniape.app.data.staff.paisActivo())
                                    acciones.abrirUrl(pe.saniape.app.ui.urlWhatsApp(n, pe.saniape.app.ui.clinica.agenda.componentes.mensajeWhatsAppDeCita(cita, flujo)))
                                    escritas = escritas + cita.id
                                }
                                Boton("📞", c.navy) { acciones.abrirUrl("tel:${tel.filter { it.isDigit() || it == '+' }}") }
                            }
                            Spacer(Modifier.weight(1f))
                            if (lista) {
                                Text("✓ Confirmada", color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Boton(if (enviando == cita.id) "Guardando…" else "✓ Confirmó", c.ok, habilitado = enviando == null) {
                                    enviando = cita.id; error = null
                                    scope.launch {
                                        if (AgendaRepo.confirmar(cita.id)) confirmadas = confirmadas + cita.id
                                        else error = "No se pudo confirmar la cita de ${cita.pacienteNombre ?: "este paciente"}. Revisa tu conexión."
                                        enviando = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Boton(texto: String, color: Color, habilitado: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(enabled = habilitado, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    ) { Text(texto, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
}
