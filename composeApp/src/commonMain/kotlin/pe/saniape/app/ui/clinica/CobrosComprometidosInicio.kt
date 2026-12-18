package pe.saniape.app.ui.clinica

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.CobrosComprometidos
import pe.saniape.app.data.staff.cuandoCobroComprometido
import pe.saniape.app.data.staff.enlaceWhatsAppSede
import pe.saniape.app.data.staff.mensajeCobroComprometido
import pe.saniape.app.data.staff.resumenCobrosComprometidos
import pe.saniape.app.ui.recordarAcciones
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.theme.tocable

/**
 * 💸 «Prometieron pagar» (García 18/12/2026; gemelo de CobrosComprometidos.tsx).
 * Una sola línea que se abre: el Inicio ya tiene mucho. Sin nada pendiente no se
 * pinta (quien llama no lo pone si `vacio`).
 */
@Composable
internal fun CobrosComprometidosInicio(datos: CobrosComprometidos, dinero: (Double) -> String) {
    val c = Sania.colors
    val acciones = recordarAcciones()
    var abierto by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(Sania.shape.sm.dp)
    Column(
        Modifier.fillMaxWidth().clip(forma).background(c.superficie).border(1.dp, c.borde, forma),
    ) {
        Row(
            Modifier.fillMaxWidth().tocable { abierto = !abierto }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("💸", fontSize = 15.sp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Prometieron pagar", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(resumenCobrosComprometidos(datos), color = c.textoSuave, fontSize = 12.sp, maxLines = 1)
            }
            Text(dinero(datos.total), color = c.pend, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text(if (abierto) "▴" else "▾", color = c.textoSuave, fontSize = 14.sp)
        }
        if (abierto) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                datos.todos.forEach { cobro ->
                    val wa = enlaceWhatsAppSede(
                        cobro.celular,
                        mensajeCobroComprometido(cobro, datos.clinica.ifBlank { "la clínica" }, dinero),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cobro.nombre, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(
                                "${cuandoCobroComprometido(cobro)} · debe ${dinero(cobro.saldo)}",
                                color = if (cobro.atraso > 0) c.error else c.textoSuave,
                                fontSize = 12.sp, fontWeight = if (cobro.atraso > 0) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
                            )
                        }
                        if (wa != null) {
                            Text(
                                "💬 Escribir", color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                    .tocable { acciones.abrirUrl(wa) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
