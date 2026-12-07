package pe.saniape.app.ui.clinica.agenda.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.ClaveResumen
import pe.saniape.app.data.staff.ItemResumen
import pe.saniape.app.ui.theme.Sania

/**
 * 📋 La línea del resumen del día (07/12/2026, gemela de la de /citas web): «Hoy 14 citas ·
 * primera 9:00 a. m. · 3 sin confirmar · 2 llegan con saldo · Diego de vacaciones». Los chips
 * de «sin confirmar» y «con saldo» filtran (tocar de nuevo = ver todas); el de ausentes abre
 * 🕘 Horarios. Una sola fila que se desliza: no empuja la agenda hacia abajo.
 */
@Composable
fun ResumenDiaLinea(
    items: List<ItemResumen>,
    activo: ClaveResumen?,
    onFiltrar: (ClaveResumen?) -> Unit,
    onAusentes: () -> Unit,
) {
    if (items.isEmpty()) return
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Sania.dim.lg, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (it in items) {
            val tocable = it.clave == ClaveResumen.SinConfirmar || it.clave == ClaveResumen.ConSaldo || it.clave == ClaveResumen.Ausentes
            val elegido = activo == it.clave
            val (fg, bg) = when {
                elegido -> c.sobreNavy to c.navy
                tocable -> c.pend to c.pendBg
                else -> c.texto to c.chipBg
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(bg)
                    .border(1.dp, if (tocable && !elegido) c.pend.copy(alpha = 0.35f) else bg, RoundedCornerShape(50))
                    .let { m ->
                        if (!tocable) m else m.clickable {
                            if (it.clave == ClaveResumen.Ausentes) onAusentes() else onFiltrar(it.clave)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(if (elegido) "${it.texto} ✕" else it.texto, color = fg, fontSize = 12.sp,
                    fontWeight = if (it.clave == ClaveResumen.Total) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
            }
        }
        if (activo != null) {
            Text("ver todas", color = c.textoSuave, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onFiltrar(null) }.padding(horizontal = 6.dp, vertical = 5.dp))
        }
    }
}
