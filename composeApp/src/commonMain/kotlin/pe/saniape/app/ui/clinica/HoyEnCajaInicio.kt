package pe.saniape.app.ui.clinica

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.CitaAgenda
import pe.saniape.app.data.staff.ChipDinero
import pe.saniape.app.data.staff.DineroCita
import pe.saniape.app.data.staff.ResumenDinero
import pe.saniape.app.data.staff.TonoDinero
import pe.saniape.app.data.staff.textoAsistencia
import pe.saniape.app.ui.hora12
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.theme.tocable

/**
 * 💵 Hoy en caja (14/12/2026, CLINICA GARCIA; gemelo de components/dashboard/HoyEnCaja.tsx).
 * Arriba del Inicio: cobrado / por cobrar / deben. Cada fila de la agenda de hoy
 * lleva si vino y su dinero; tocarla abre el detalle sin entrar a la ficha.
 */
@Composable
internal fun HoyEnCajaResumen(r: ResumenDinero?, dinero: (Double) -> String, onAbrirCaja: (() -> Unit)?) {
    val c = Sania.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("HOY EN CAJA", color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
            if (onAbrirCaja != null) {
                Text("Ver caja →", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.tocable { onAbrirCaja() })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Triple("Cobrado", r?.cobrado, c.ok),
                Triple("Por cobrar", r?.porCobrar, c.pend),
                Triple("Deben", r?.deben, c.error),
            ).forEach { (etiqueta, valor, tono) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                        .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        valor?.let(dinero) ?: "…",
                        color = if ((valor ?: 0.0) > 0.005) tono else c.texto,
                        fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    )
                    Text(etiqueta, color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun colorTonoDinero(t: TonoDinero): Color {
    val c = Sania.colors
    return when (t) {
        TonoDinero.OK -> c.ok
        TonoDinero.DEBE -> c.error
        TonoDinero.PEND -> c.pend
        TonoDinero.NEUTRO -> c.textoSuave
    }
}

/** La pastilla de asistencia (vino / no vino / canceló…). */
@Composable
internal fun PastillaAsistencia(asistencia: String) {
    val c = Sania.colors
    val (fg, bg) = when (asistencia) {
        "atendido" -> c.ok to c.okBg
        "no_vino", "cancelo" -> c.error to c.errorBg
        "reprogramo" -> c.pend to c.pendBg
        else -> c.navy to c.chipBg
    }
    Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(textoAsistencia(asistencia), color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Fila de la agenda de hoy para quien cobra: hora, si vino y su dinero; el nombre, chico. */
@Composable
internal fun FilaAgendaDinero(cita: CitaAgenda, d: DineroCita, chip: ChipDinero?, onClick: () -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
            .tocable { onClick() }.padding(Sania.dim.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(hora12(cita.hora), color = c.navy, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PastillaAsistencia(d.asistencia)
                if (chip != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(chip.texto, color = colorTonoDinero(chip.tono), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            Text("${cita.paciente} · ${cita.procedimiento}", color = c.textoSuave, fontSize = 11.sp, maxLines = 1)
        }
        Text("›", color = c.textoSuave, fontSize = 18.sp)
    }
}

/** El detalle rápido de una cita: esta atención, su tratamiento y, aparte, los otros saldos. */
@Composable
internal fun DialogoDineroCita(
    cita: CitaAgenda,
    d: DineroCita,
    dinero: (Double) -> String,
    onAbrirEnAgenda: () -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    @Composable
    fun fila(etiqueta: String, valor: String, tono: Color = c.texto) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(etiqueta, color = c.textoSuave, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(valor, color = tono, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
    @Composable
    fun titulo(t: String) {
        Text(t, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
    }
    val caida = d.asistencia == "cancelo" || d.asistencia == "reprogramo"
    AlertDialog(
        onDismissRequest = onCerrar,
        title = {
            Column {
                Text("${hora12(cita.hora)} · ${cita.paciente}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                PastillaAsistencia(d.asistencia)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (!caida) {
                    titulo("Esta atención")
                    if (d.esPaquete) fila("Se paga en el paquete", "")
                    else fila("Precio", if (d.costo > 0.005) dinero(d.costo) else "Sin costo")
                    if (d.pagado > 0.005) fila("Pagó" + (d.metodo?.let { " · $it" } ?: ""), dinero(d.pagado), c.ok)
                    if (d.debe > 0.005) fila("Falta", dinero(d.debe), c.error)
                }
                d.tratamiento?.let { t ->
                    titulo(t.nombre)
                    fila("Acordado", dinero(t.acordado))
                    fila("Pagado", dinero(t.pagado), c.ok)
                    fila("Debe", dinero(t.debe), if (t.debe > 0.005) c.error else c.texto)
                }
                if (d.otros.isNotEmpty()) {
                    titulo("Debe en otros tratamientos")
                    d.otros.forEach { o -> fila(o.nombre, dinero(o.debe), c.error) }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
                Spacer(Modifier.height(6.dp))
                fila("Debe en total", if (d.debeTotal > 0.005) dinero(d.debeTotal) else "Nada", if (d.debeTotal > 0.005) c.error else c.ok)
            }
        },
        confirmButton = {
            TextButton(onClick = onAbrirEnAgenda) {
                Text(if (d.debe > 0.005) "Cobrar en la agenda" else "Abrir en la agenda", color = c.navy, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cerrar", color = c.textoSuave) }
        },
    )
}
