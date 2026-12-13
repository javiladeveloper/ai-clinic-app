package pe.saniape.app.ui.clinica.agenda.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.RecordatorioRepo
import pe.saniape.app.data.staff.ResultadoRecordatorio
import pe.saniape.app.data.staff.textoRecordatorioEnviado
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.theme.Sania

/**
 * ¿La clínica puede mandar el recordatorio con botones desde su WhatsApp?
 * Una lectura por sesión (RecordatorioRepo). Sin número propio → false: queda el 💬.
 */
@Composable
fun recordarRecordatorioDirecto(activo: Boolean = true): Boolean {
    var disponible by remember { mutableStateOf(false) }
    LaunchedEffect(activo) { disponible = activo && RecordatorioRepo.disponible() }
    return disponible
}

/**
 * 📲 Enviar recordatorio (gemelo de components/citas/BotonRecordatorio.tsx): le llega al
 * paciente desde el número de la clínica, con «Sí, asistiré / No podré ir / Reprogramar».
 * Si toca «Sí», la cita se confirma sola.
 */
@Composable
fun BotonRecordatorio(citaId: String, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var estado by remember(citaId) { mutableStateOf(0) } // 0 listo · 1 enviando · 2 enviado
    val verde = Color(0xFF128C7E)
    val color = if (estado == 2) Sania.colors.textoSuave else verde
    Box(
        modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(enabled = estado == 0) {
                estado = 1
                scope.launch {
                    when (val r = RecordatorioRepo.enviar(citaId)) {
                        is ResultadoRecordatorio.Ok -> { estado = 2; Toaster.exito(textoRecordatorioEnviado(r)) }
                        is ResultadoRecordatorio.Error -> { estado = 0; Toaster.error(r.mensaje) }
                    }
                }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(when (estado) { 1 -> "Enviando…"; 2 -> "✓ Enviado"; else -> "📲 Recordatorio" },
            color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
