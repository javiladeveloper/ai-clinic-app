package pe.saniape.app.ui.clinica.presupuestos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import pe.saniape.app.data.staff.Presupuesto
import pe.saniape.app.data.staff.PresupuestosRepo
import pe.saniape.app.data.staff.formatearDinero
import pe.saniape.app.data.staff.mensajeRechazoPresupuesto
import pe.saniape.app.data.staff.productosAVender
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.ChipsMetodoPago
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.clinica.pacientes.rememberMetodoPagoInicial
import pe.saniape.app.ui.theme.Sania

/**
 * 🛍 Los PRODUCTOS de un presupuesto aceptado (gemelo de ProductosDelPresupuesto.tsx,
 * 11–12/12/2026): los servicios se vuelven tratamientos; los productos se VENDEN
 * con el carrito de siempre (entra a caja y sale del stock), una sola vez por
 * presupuesto. Lo que se cobra lo dice el presupuesto, no esta pantalla.
 * «Ya no los lleva» deja de pedir el cobro sin tocar lo aceptado («Sí los lleva» lo retoma).
 */
@Composable
internal fun ProductosDelPresupuesto(
    presupuesto: Presupuesto,
    pacienteId: String,
    puedeCobrar: Boolean,
    /** Ya hay una venta de este presupuesto. */
    vendido: Boolean,
    onCambio: () -> Unit,
) {
    val p = presupuesto
    val v = remember(p) { productosAVender(p) }
    if (v.lineas.isEmpty()) return
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    fun din(n: Double) = formatearDinero(n, p.moneda)
    val metodo = rememberMetodoPagoInicial(pacienteId)
    var trabajando by remember { mutableStateOf(false) }
    var hecho by remember(p.id, vendido) { mutableStateOf(if (vendido) din(v.total) else null) }
    var soltado by remember(p.id, p.productosDescartadosAt) { mutableStateOf(!p.productosDescartadosAt.isNullOrBlank()) }

    fun cobrar() {
        if (trabajando) return
        trabajando = true
        val m = metodo.value
        scope.launch {
            val r = PresupuestosRepo.venderProductos(p.id, m)
            trabajando = false
            if (!r.registrada) { Toaster.error(mensajeRechazoPresupuesto(r, "No se pudo registrar la venta")); return@launch }
            val total = din((r.cuerpo?.get("total") as? JsonPrimitive)?.doubleOrNull ?: v.total)
            if ((r.cuerpo?.get("yaVendido") as? JsonPrimitive)?.booleanOrNull == true) {
                hecho = total
                Toaster.info("Esos productos ya estaban cobrados: no se cobró de nuevo")
            } else {
                hecho = "$total · $m"
                Toaster.exito("Productos cobrados y entregados: $total")
                (r.cuerpo?.get("aviso") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { Toaster.info(it) }
            }
            onCambio()
        }
    }

    fun soltar(si: Boolean) {
        if (trabajando) return
        trabajando = true
        scope.launch {
            val r = PresupuestosRepo.accion(p.id, if (si) "soltar_productos" else "retomar_productos")
            trabajando = false
            if (!r.registrada) { Toaster.error(mensajeRechazoPresupuesto(r, "No se pudo guardar")); return@launch }
            soltado = si
            Toaster.exito(if (si) "Anotado: ya no lleva los productos" else "Los productos vuelven a quedar por cobrar")
            onCambio()
        }
    }

    TarjetaPresu {
        Text("🛍 Productos", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        v.lineas.forEach { l ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("${l.nombre} × ${l.cantidad}", color = c.texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(din(l.monto), color = c.texto, fontSize = 13.sp)
            }
        }
        if (v.lineas.size > 1) {
            Spacer(Modifier.height(4.dp))
            FilaTotal("Total de productos", din(v.total), negrita = true)
        }
        Spacer(Modifier.height(8.dp))
        val listo = hecho
        when {
            listo != null -> Text("✓ Cobrados y entregados: $listo", color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            soltado -> {
                Text("Ya no los lleva: no se cobran ni se entregan.", color = c.textoSuave, fontSize = 13.sp)
                if (puedeCobrar) {
                    Text("Sí los lleva", color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.padding(top = 6.dp).clickable(enabled = !trabajando) { soltar(false) })
                }
            }
            puedeCobrar -> {
                EtqForm("Método")
                ChipsMetodoPago(metodo.value) { metodo.value = it }
                Spacer(Modifier.height(8.dp))
                BotonPresu(if (trabajando) "Registrando…" else "🛍 Cobrar y entregar ${din(v.total)}", ok = true,
                    habilitado = !trabajando, modifier = Modifier.fillMaxWidth()) { cobrar() }
                Text("Ya no los lleva", color = c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.padding(top = 10.dp).clickable(enabled = !trabajando) { soltar(true) })
            }
            else -> Text("Por cobrar: ${din(v.total)}. Los cobra quien tiene permiso de pagos.", color = c.textoSuave, fontSize = 12.sp)
        }
    }
}
