package pe.saniape.app.ui.clinica.finanzas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.EstadoMetaDia
import pe.saniape.app.data.staff.FinanzasRepo
import pe.saniape.app.data.staff.MetaDelDia
import pe.saniape.app.data.staff.PREMIO_META_POR_DEFECTO
import pe.saniape.app.data.staff.dineroActivo
import pe.saniape.app.data.staff.simboloActivo
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.theme.Sania

/**
 * El estado de la meta del día, leído FUERA de la tarjeta: así la pantalla solo
 * agrega la fila cuando hay algo que mostrar (si no, quedaba un hueco vacío en
 * el Inicio de todas las clínicas sin meta).
 */
class MetaDelDiaEstado {
    var estado by mutableStateOf<EstadoMetaDia?>(null)
    /** La invitación del Admin se puede cerrar (por esta vez). */
    var invitacionCerrada by mutableStateOf(false)
    /** Editando la meta: la tarjeta se ve aunque la invitación esté cerrada. */
    var editando by mutableStateOf(false)
    suspend fun leer() { FinanzasRepo.metaDelDia()?.let { estado = it } }
    fun mostrar(enInicio: Boolean): Boolean {
        val e = estado ?: return false
        if (!MetaDelDia.visible(e)) return false
        return e.activa || editando || !enInicio || !invitacionCerrada
    }
}

/** [recarga]: al cambiar se vuelve a leer (pull-to-refresh, un cobro nuevo). */
@Composable
fun rememberMetaDelDia(recarga: Int = 0): MetaDelDiaEstado {
    val m = remember { MetaDelDiaEstado() }
    LaunchedEffect(recarga) { m.leer() }
    return m
}

/**
 * META DEL DÍA (INHALA, 2026-12-04) — gemelo de components/finanzas/MetaDelDia.tsx.
 * Una tarjeta en Inicio y en la caja de hoy: todo el equipo ve cuánto falta
 * (el premio es de todas), quien cobra saca el premio con un botón y el Admin
 * la pone o la cambia AHÍ MISMO (un campo y «Listo»), sin ir a Ajustes.
 *
 * [recarga]: al cambiar se vuelve a leer (pull-to-refresh, un cobro nuevo).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TarjetaMetaDelDia(meta: MetaDelDiaEstado, enInicio: Boolean = true, onRetirado: () -> Unit = {}) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var metaTxt by remember { mutableStateOf("") }
    var premioTxt by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    suspend fun leer() = meta.leer()

    if (!meta.mostrar(enInicio)) return
    val e = meta.estado ?: return

    fun num(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    fun abrirEdicion() {
        metaTxt = e.meta?.let { num(it) } ?: ""
        premioTxt = num(e.premio.takeIf { it > 0 } ?: PREMIO_META_POR_DEFECTO)
        meta.editando = true
    }
    fun guardar(apagar: Boolean) {
        if (!apagar) MetaDelDia.validar(metaTxt, premioTxt)?.let { Toaster.error(it); return }
        val m = if (apagar) null else metaTxt.trim().replace(',', '.').toDouble()
        val p = if (apagar) e.premio else premioTxt.trim().replace(',', '.').toDouble()
        ocupado = true
        scope.launch {
            val ok = MetaDelDia.guardar(m, p)
            if (!ok) { ocupado = false; Toaster.error("No se pudo guardar"); return@launch }
            // Se cierra recién con la tarjeta nueva (si no, vuelve a asomar la invitación).
            leer()
            ocupado = false
            meta.editando = false
            Toaster.exito(if (apagar) "Meta del día apagada" else "Meta del día: ${dineroActivo(m)}")
        }
    }
    fun sacar() {
        ocupado = true
        scope.launch {
            val r = FinanzasRepo.sacarPremioMeta()
            val yaSalio = r.cuerpo?.get("codigo")?.toString()?.contains("YA_RETIRADO") == true
            ocupado = false
            if (!r.ok && !yaSalio) { Toaster.error(r.error ?: "No se pudo registrar el premio"); return@launch }
            Toaster.exito(if (r.ok) "${dineroActivo(e.premio)} para la cajita" else "El premio de hoy ya había salido")
            leer()
            onRetirado()
        }
    }

    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Column(
        Modifier.fillMaxWidth().clip(forma)
            .background(if (e.alcanzada || e.yaRetirado) c.okBg else c.superficie)
            .border(1.dp, if (e.alcanzada || e.yaRetirado) c.ok else c.borde, forma)
            .padding(Sania.dim.lg),
    ) {
        if (meta.editando) {
            // El formulario de una línea (Admin): meta + premio.
            Text("🎯 Meta del día", color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vender ${simboloActivo()} ", color = c.texto, fontSize = 13.sp)
                CampoMonto(metaTxt, "1000", Modifier.width(110.dp)) { metaTxt = it }
                Text("  al día", color = c.textoSuave, fontSize = 13.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Premio ${simboloActivo()} ", color = c.texto, fontSize = 13.sp)
                CampoMonto(premioTxt, "15", Modifier.width(90.dp)) { premioTxt = it }
                Text("  para la cajita", color = c.textoSuave, fontSize = 13.sp)
            }
            Text("El premio es para todo el equipo, no por persona.", color = c.textoSuave, fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonFin(if (ocupado) "Guardando…" else "Listo", habilitado = !ocupado) { guardar(false) }
                Enlace("Cancelar", c.textoSuave, !ocupado) { meta.editando = false }
                if (e.activa) Enlace("Quitar meta", c.error, !ocupado) { guardar(true) }
            }
            return@Column
        }

        if (!e.activa) {
            // Sin meta: solo el Admin ve la invitación.
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("🎯 Meta del día", color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Pon cuánto quieren vender al día y el equipo ve cuánto falta.", color = c.textoSuave, fontSize = 12.sp)
                }
                if (enInicio) {
                    Text("✕", color = c.textoSuave, fontSize = 16.sp,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { meta.invitacionCerrada = true }.padding(4.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            BotonFin("Poner meta") { abrirEdicion() }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🎯 Meta del día${e.meta?.let { " · ${dineroActivo(it)}" } ?: ""}",
                color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (e.puedeConfigurar) Enlace("Cambiar", c.textoSuave, !ocupado) { abrirEdicion() }
        }
        Text(MetaDelDia.estadoCorto(e), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            color = if (e.alcanzada || e.yaRetirado) c.ok else c.textoSuave, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.borde)) {
            Box(Modifier.fillMaxWidth((e.progreso.coerceIn(0, 100) / 100f).coerceAtLeast(0.02f)).height(8.dp)
                .clip(RoundedCornerShape(4.dp)).background(if (e.alcanzada) c.ok else c.navy))
        }
        if (e.conMontos || e.puedeRetirar) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (e.conMontos) "Vendido hoy: ${dineroActivo(e.venta ?: 0.0)}" else "",
                    color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f))
                if (e.puedeRetirar) {
                    BotonFin(if (ocupado) "Registrando…" else "Sacar ${dineroActivo(e.premio)} para la cajita",
                        color = c.ok, habilitado = !ocupado) { sacar() }
                }
            }
        }
    }
}

@Composable
private fun Enlace(texto: String, color: androidx.compose.ui.graphics.Color, habilitado: Boolean, onClick: () -> Unit) {
    Text(texto, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = habilitado, onClick = onClick).padding(4.dp))
}

@Composable
private fun CampoMonto(valor: String, placeholder: String, modifier: Modifier, onCambio: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> onCambio(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        singleLine = true,
        placeholder = { Text(placeholder, fontSize = 12.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = coloresCampoForm(),
        modifier = modifier,
    )
}
