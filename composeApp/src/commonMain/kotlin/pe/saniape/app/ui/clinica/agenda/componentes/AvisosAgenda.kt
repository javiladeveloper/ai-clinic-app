package pe.saniape.app.ui.clinica.agenda.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.ui.theme.Sania

/**
 * Avisos de la agenda en UNA fila de chips (03/12/2026, igual que la web): con
 * cinco franjas a la vez la agenda quedaba abajo. Plegado = chip con el número;
 * se toca y se abre a lo ancho DEBAJO de la fila (uno a la vez, lo decide
 * PantallaAgenda con `avisoAbierto`).
 *
 * Cada banner recibe `abierto`: false → [ChipAviso], true → [TarjetaAviso] con su
 * lista. Los chips se emiten sueltos dentro del FlowRow de la pantalla.
 */
@Composable
fun ChipAviso(icono: String, titulo: String, color: Color, fondo: Color, onClick: () -> Unit) {
    val forma = RoundedCornerShape(Sania.shape.pill.dp)
    Row(
        Modifier.clip(forma).background(fondo).border(1.dp, color.copy(alpha = 0.4f), forma)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icono, fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Text(titulo, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(4.dp))
        Text("▼", color = color.copy(alpha = 0.7f), fontSize = 9.sp)
    }
}

@Composable
fun TarjetaAviso(
    icono: String,
    titulo: String,
    subtitulo: String?,
    color: Color,
    fondo: Color,
    onCerrar: () -> Unit,
    contenido: @Composable () -> Unit,
) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Column(Modifier.fillMaxWidth().clip(forma).border(1.dp, color, forma).background(c.superficie)) {
        Row(
            Modifier.fillMaxWidth().background(fondo).clickable(onClick = onCerrar).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(icono, fontSize = 17.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(titulo, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                subtitulo?.takeIf { it.isNotBlank() }?.let { Text(it, color = c.textoSuave, fontSize = 11.sp) }
            }
            Text("▲", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        contenido()
    }
}
