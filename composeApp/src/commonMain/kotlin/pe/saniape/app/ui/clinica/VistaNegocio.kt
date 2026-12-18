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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.FilaDelDia
import pe.saniape.app.data.staff.FilaMetodo
import pe.saniape.app.data.staff.InicioNegocio
import pe.saniape.app.data.staff.MetaDelMes
import pe.saniape.app.data.staff.lineaAvance
import pe.saniape.app.data.staff.lineaPremio
import pe.saniape.app.data.staff.visible
import pe.saniape.app.data.staff.ResumenDelDia
import pe.saniape.app.data.staff.ResumenDinero
import pe.saniape.app.data.staff.VistaInicio
import pe.saniape.app.ui.clinica.reportes.VistaReportes
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.theme.tarjeta
import pe.saniape.app.ui.theme.tocable

/**
 * 📊 INICIO «NEGOCIO» DEL ADMIN (15/12/2026, CLINICA GARCIA). En el celular el dueño
 * mira números — ingresos, salidas, quién debe, cuántos vinieron —, no la agenda
 * de recepción ni la del médico. Compacto: todo número se toca y abre su detalle.
 * Datos: [pe.saniape.app.data.staff.InicioNegocioRepo] + lo que el Inicio ya lee
 * («Hoy en caja», «Cómo va el día»), métodos de pago y pacientes nuevos.
 */
@Composable
internal fun VistaNegocio(
    ctx: ContextoStaff,
    datos: InicioNegocio?,
    fallo: Boolean,
    cajaHoy: ResumenDinero?,
    dia: ResumenDelDia,
    controles: List<FilaDelDia>,
    citasHoy: Int,
    metodosHoy: List<FilaMetodo>?,
    nuevosMes: Int?,
    metaMes: MetaDelMes?,
    dinero: (Double) -> String,
    onCaja: (() -> Unit)?,
    onReporte: ((VistaReportes) -> Unit)?,
    onAgenda: () -> Unit,
) {
    val c = Sania.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
        if (datos == null) {
            if (fallo) {
                Text("No se pudieron leer los números. Desliza hacia abajo para reintentar.", color = c.textoSuave, fontSize = 12.sp)
            } else {
                Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) {
                    CircularProgressIndicator(color = c.navy, modifier = Modifier.size(28.dp))
                }
            }
        }

        // ── Hoy: lo que entró, lo que salió y lo que queda ──
        datos?.dinero?.let { d ->
            BloqueCifras(
                titulo = "HOY",
                cifras = listOf(
                    Triple("Ingresos", dinero(d.hoy.ingresos), c.ok),
                    Triple("Salidas", dinero(d.hoy.salidas), c.error),
                    Triple("Queda", dinero(d.hoy.queda), c.navy),
                ),
                pie = cajaHoy?.takeIf { it.porCobrar > 0.005 || it.deben > 0.005 }?.let {
                    listOfNotNull(
                        it.porCobrar.takeIf { v -> v > 0.005 }?.let { v -> "Por cobrar hoy ${dinero(v)}" },
                        it.deben.takeIf { v -> v > 0.005 }?.let { v -> "Deben ${dinero(v)}" },
                    ).joinToString("  ·  ")
                },
                onClick = onCaja,
            )
            BloqueCifras(
                titulo = "ESTE MES",
                cifras = listOf(
                    Triple("Ingresos", dinero(d.mes.ingresos), c.ok),
                    Triple("Salidas", dinero(d.mes.salidas), c.error),
                    Triple("Neto", dinero(d.mes.neto), if (d.mes.neto < 0) c.error else c.navy),
                ),
                pie = null,
                onClick = onReporte?.let { { it(VistaReportes.MesAMes) } },
            )
        }

        // ── 🏆 Meta del mes (solo si la clínica la configuró) ──
        metaMes?.takeIf { it.visible() }?.let { m -> TarjetaMetaMes(m, dinero, onCaja) }

        // ── Cómo va el día (los mismos contadores de siempre; «Atendidos» sin controles) ──
        ComoVaElDia(dia, controles, onReporte?.let { ir -> { nuevos -> ir(if (nuevos) VistaReportes.Nuevos else VistaReportes.MesAMes) } })

        // ── Accesos con número ──
        Text("REPORTES", color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
        val tarjetas = buildList<@Composable (Modifier) -> Unit> {
            datos?.let { d ->
                add { m ->
                    Acceso(
                        "💸", "Deudores",
                        if (d.deudores.pacientes == 0) "Nadie" else dinero(d.deudores.total),
                        if (d.deudores.pacientes == 0) "todo cobrado" else "${d.deudores.pacientes} ${if (d.deudores.pacientes == 1) ctx.terminologiaPaciente.paciente else ctx.terminologiaPaciente.pacientes}",
                        if (d.deudores.pacientes == 0) c.ok else c.error, m,
                        onReporte?.let { { it(VistaReportes.Deudores) } },
                    )
                }
            }
            if (datos?.finanzas == true && ctx.puede("finanzas")) {
                add { m ->
                    val total = metodosHoy?.sumOf { it.total } ?: 0.0
                    val mayor = metodosHoy?.groupBy { it.metodo }?.mapValues { e -> e.value.sumOf { it.total } }?.maxByOrNull { it.value }?.key
                    Acceso(
                        "💳", "Métodos de pago", if (metodosHoy == null) "—" else dinero(total),
                        when { metodosHoy == null -> "hoy"; mayor == null -> "hoy, sin cobros"; else -> "hoy · más por $mayor" },
                        c.navy, m, onReporte?.let { { it(VistaReportes.Metodos) } },
                    )
                }
            }
            add { m ->
                Acceso(
                    "🌱", "${ctx.terminologiaPaciente.Pacientes} nuevos", nuevosMes?.toString() ?: "—", "este mes",
                    c.navy, m, onReporte?.let { { it(VistaReportes.Nuevos) } },
                )
            }
            if (datos?.finanzas == true && ctx.puede("finanzas")) {
                add { m -> Acceso("🧮", "Cierre de caja", "Ver", "de hoy y anteriores", c.navy, m, onReporte?.let { { it(VistaReportes.Cierres) } }) }
            }
        }
        tarjetas.chunked(2).forEach { fila ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                fila.forEach { it(Modifier.weight(1f)) }
                if (fila.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        // ── La agenda, en una línea: el detalle está a un toque ──
        Row(
            Modifier.fillMaxWidth().tarjeta().tocable { onAgenda() }.padding(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("📅", fontSize = 18.sp)
            Spacer(Modifier.size(10.dp))
            Text(
                if (citasHoy == 0) "Sin citas hoy" else "Ver agenda de hoy ($citasHoy ${if (citasHoy == 1) "cita" else "citas"})",
                color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            Text("→", color = c.navy, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Tres cifras en una tarjeta («Ingresos · Salidas · Queda»). Toda la tarjeta se toca. */
@Composable
private fun BloqueCifras(titulo: String, cifras: List<Triple<String, String, Color>>, pie: String?, onClick: (() -> Unit)?) {
    val c = Sania.colors
    Column(
        Modifier.fillMaxWidth().tarjeta()
            .let { if (onClick != null) it.tocable { onClick() } else it }
            .padding(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (onClick != null) Text("→", color = c.navy, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            cifras.forEach { (etiqueta, valor, color) ->
                Column(Modifier.weight(1f)) {
                    Text(valor, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(etiqueta, color = c.textoSuave, fontSize = 11.sp)
                }
            }
        }
        if (!pie.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(pie, color = c.pend, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 🏆 Meta del mes: barra de avance hacia el siguiente bloque, lo que falta y el premio. */
@Composable
private fun TarjetaMetaMes(m: MetaDelMes, dinero: (Double) -> String, onClick: (() -> Unit)?) {
    val c = Sania.colors
    val avance = (if (m.ultimo) 100 else m.progreso).coerceIn(0, 100) / 100f
    Column(
        Modifier.fillMaxWidth().tarjeta()
            .let { if (onClick != null) it.tocable { onClick() } else it }
            .padding(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "🏆 META DEL MES" + (m.nombre.takeIf { it.isNotBlank() }?.let { " · ${it.uppercase()}" } ?: ""),
                color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            Text(if (m.ultimo) "100%" else "${m.progreso}%", color = if (m.ultimo) c.ok else c.navy, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.borde)) {
            Box(Modifier.fillMaxWidth(avance).height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (m.ultimo) c.ok else c.navy))
        }
        Spacer(Modifier.height(8.dp))
        Text(m.lineaAvance(dinero), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        m.lineaPremio(dinero)?.let { Text(it, color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Acceso(emoji: String, titulo: String, valor: String, detalle: String, color: Color, modifier: Modifier, onClick: (() -> Unit)?) {
    val c = Sania.colors
    Column(
        modifier.tarjeta()
            .let { if (onClick != null) it.tocable { onClick() } else it }
            .padding(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 15.sp)
            Spacer(Modifier.size(6.dp))
            Text(titulo, color = c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(4.dp))
        Text(valor, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detalle, color = c.textoSuave, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** «Negocio | Mi agenda» para quien dirige y además atiende. */
@Composable
internal fun SelectorVistaInicio(vista: VistaInicio, onCambiar: (VistaInicio) -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(3.dp),
    ) {
        listOf(VistaInicio.NEGOCIO to "📊 Negocio", VistaInicio.MI_AGENDA to "🩺 Mi agenda").forEach { (v, texto) ->
            val activo = v == vista
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(if (activo) c.navy else Color.Transparent)
                    .tocable { if (!activo) onCambiar(v) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(texto, color = if (activo) c.sobreNavy else c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
