package pe.saniape.app.ui.clinica.finanzas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import pe.saniape.app.data.staff.CatalogosCobroRepo
import pe.saniape.app.data.staff.Finanzas
import pe.saniape.app.data.staff.FinanzasRepo
import pe.saniape.app.data.staff.MetodoPago
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.RefNombre
import pe.saniape.app.data.staff.Vale
import pe.saniape.app.data.staff.Vales
import pe.saniape.app.data.staff.formatearDinero
import pe.saniape.app.data.staff.simboloMoneda
import pe.saniape.app.ui.Gestion
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.conIndicador
import pe.saniape.app.ui.theme.Sania

/**
 * 🧾 Vales al personal dentro del arqueo del cierre de caja (gemelo de la
 * sección «🧾 Vales al personal» de components/finanzas/CierreCaja.tsx).
 *
 * INHALA (08/12/2026): «a veces las fisios sacan dinero de caja para una
 * merienda y se descuenta de su bono». Se anota acá, donde se cuadra el cajón:
 * sale como gasto de hoy (ya baja el efectivo esperado) y se le descuenta sola
 * del próximo pago a esa persona. La lista sale de /api/staff/vales y no del
 * listado de movimientos porque «Cerrar mi caja» sin finanzas no lo recibe.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeccionVales(
    fecha: String,
    sedeId: String?,
    moneda: String,
    /** Hoy, con la caja abierta y permiso para cobrar: se puede anotar uno. */
    puedeAnotar: Boolean,
    /** Sube cuando se recarga el cierre: se relee la lista. */
    recarga: Int,
    /** Se anotó uno: el cierre se recarga (el efectivo esperado baja). */
    onAnotado: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var vales by remember { mutableStateOf<List<Vale>>(emptyList()) }
    var equipo by remember { mutableStateOf<List<RefNombre>>(emptyList()) }
    var metodos by remember { mutableStateOf<List<MetodoPago>>(emptyList()) }
    LaunchedEffect(fecha, sedeId, recarga) {
        vales = Vales.delDia(FinanzasRepo.vales().orEmpty(), fecha, sedeId)
    }
    // El equipo y los métodos se piden una vez (nombres de la lista y el formulario).
    LaunchedEffect(Unit) {
        equipo = runCatching { PacientesRepo.terapeutasActivos() }.getOrDefault(emptyList())
        metodos = CatalogosCobroRepo.metodosPago()
    }

    var abierto by remember { mutableStateOf(false) }
    var quien by remember { mutableStateOf<String?>(null) }
    var monto by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var metodo by remember { mutableStateOf<String?>(null) }
    var guardando by remember { mutableStateOf(false) }
    fun limpiar() { abierto = false; quien = null; monto = ""; motivo = ""; metodo = null }

    if (vales.isEmpty() && !puedeAnotar) return
    val nombreDe = equipo.associate { it.id to it.nombre }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
            .background(c.fondo).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("🧾 Vales al personal", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text("Plata que alguien del equipo saca del cajón a cuenta de su pago. Se le descuenta sola de su próximo pago.",
            color = c.textoSuave, fontSize = 11.sp)
        vales.forEach { v ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${nombreDe[v.terapeutaId] ?: "Alguien del equipo"} · ${v.motivo}", color = c.texto, fontSize = 12.sp, maxLines = 1)
                    val sub = listOfNotNull(
                        v.createdAt?.let { horaFin(it) },
                        v.metodo.takeIf { it.isNotBlank() && !it.equals("Efectivo", ignoreCase = true) },
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) Text(sub, color = c.textoSuave, fontSize = 10.sp)
                }
                Text("−" + formatearDinero(v.monto, moneda), color = c.error, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (puedeAnotar && !abierto) {
            Text("+ Vale al personal", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable { abierto = true }.padding(vertical = 4.dp))
        }
        if (puedeAnotar && abierto) {
            val metodoElegido = metodo ?: Vales.metodoPorDefecto(metodos.map { it.nombre })
            Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("¿Quién?", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (equipo.isEmpty()) Text("Cargando el equipo…", color = c.textoSuave, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    equipo.forEach { t -> ChipVale(t.nombre, quien == t.id) { quien = t.id } }
                }
                OutlinedTextField(
                    colors = coloresCampoForm(), value = monto,
                    onValueChange = { monto = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(12) },
                    placeholder = { Text("0.00", color = c.textoSuave) }, singleLine = true,
                    label = { Text("¿Cuánto? (${simboloMoneda(moneda)})") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("¿Para qué?", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Vales.MOTIVOS.forEach { m -> ChipVale(m, motivo == m) { motivo = m } }
                }
                OutlinedTextField(
                    colors = coloresCampoForm(), value = motivo, onValueChange = { motivo = it.take(120) },
                    placeholder = { Text("O escribe otro motivo", color = c.textoSuave) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (metodos.size > 1) {
                    Text("¿De dónde sale?", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        metodos.forEach { m ->
                            ChipVale((m.icono?.let { "$it " } ?: "") + m.nombre, metodoElegido == m.nombre) { metodo = m.nombre }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonFin("Cancelar", Modifier.weight(1f), color = c.textoSuave, habilitado = !guardando) { limpiar() }
                    BotonFin(if (guardando) "Guardando…" else "Registrar vale", Modifier.weight(1f), habilitado = !guardando) {
                        val n = Finanzas.parsearMonto(monto)
                        Vales.validar(quien, n, motivo, metodoElegido)?.let { Toaster.error(it); return@BotonFin }
                        val persona = quien!!
                        guardando = true
                        scope.launch {
                            val r = conIndicador(Gestion.GUARDANDO) { FinanzasRepo.registrarVale(persona, n!!, motivo, metodoElegido!!) }
                            guardando = false
                            if (r.ok) {
                                Toaster.exito("Vale de ${formatearDinero(n!!, moneda)} para ${nombreDe[persona] ?: "la persona"}: se descuenta de su próximo pago")
                                limpiar(); onAnotado()
                            } else if (r.sinRed) {
                                // La respuesta se perdió: el vale PUDO entrar. Se relee antes de repetir.
                                Toaster.error("Sin conexión: puede haber entrado. Revisa la lista antes de repetir.")
                                limpiar(); onAnotado()
                            } else Toaster.error(r.error ?: "No se pudo registrar el vale")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipVale(texto: String, activo: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Text(texto, color = if (activo) c.sobreNavy else c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
            .background(if (activo) c.navy else c.chipBg)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}
