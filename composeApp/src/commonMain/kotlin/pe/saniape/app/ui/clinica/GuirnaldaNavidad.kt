package pe.saniape.app.ui.clinica

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val FOCOS = listOf(Color(0xFFE23B3B), Color(0xFFF5C542), Color(0xFF2FA86B), Color(0xFF4A8CFF))

/**
 * 🎄 Guirnalda finita de lucecitas para el Inicio (temporada de Navidad, versión
 * SUTIL de la app). Las luces titilan suave, de a una.
 */
@Composable
fun GuirnaldaNavidad(colorCable: Color, modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "guirnalda").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "titilar",
    )
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val tramo = 56.dp.toPx()
        val ondas = (size.width / tramo).toInt() + 1
        val baja = 6.dp.toPx()
        val cable = Path().apply {
            moveTo(0f, 2f)
            for (i in 0 until ondas) quadraticTo(i * tramo + tramo / 2, 2f + baja * 2, (i + 1) * tramo, 2f)
        }
        drawPath(cable, colorCable.copy(alpha = 0.35f), style = Stroke(width = 1.dp.toPx()))
        var k = 0
        for (i in 0 until ondas) for (j in 0 until 2) {
            val f = (j + 0.5f) / 2f
            val x = i * tramo + f * tramo
            if (x > size.width) continue
            val y = 2f + baja * 4 * f * (1 - f) + 3.dp.toPx()
            // Cada luz brilla en su momento: un desfase por luz.
            val fase = ((t + k * 0.23f) % 1f)
            val brillo = 0.55f + 0.45f * ((sin(fase * 2 * PI).toFloat() + 1f) / 2f)
            drawCircle(FOCOS[k % FOCOS.size].copy(alpha = brillo), radius = 2.6.dp.toPx(), center = Offset(x, y))
            k++
        }
    }
}
