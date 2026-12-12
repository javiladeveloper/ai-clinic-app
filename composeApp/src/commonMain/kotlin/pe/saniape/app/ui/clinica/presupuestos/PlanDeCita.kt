package pe.saniape.app.ui.clinica.presupuestos

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import pe.saniape.app.data.staff.CampaniaApp
import pe.saniape.app.data.staff.CitaStaff
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.PlantillaPresupuesto
import pe.saniape.app.data.staff.Presupuesto
import pe.saniape.app.data.staff.PresupuestosRepo
import pe.saniape.app.data.staff.ServicioPresupuesto
import pe.saniape.app.data.staff.esAutorPresupuesto
import pe.saniape.app.data.staff.hoyEnIso
import pe.saniape.app.data.staff.mensajeRechazoPresupuesto
import pe.saniape.app.data.staff.monedaDeFila
import pe.saniape.app.data.staff.puedeFijarPrecioPresupuesto
import pe.saniape.app.data.staff.servicioDe
import pe.saniape.app.data.staff.zonaDeSede
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.theme.Sania

/** El plan que la cita ya tiene abierto (borrador o enviado), para seguir editándolo en vez de crear otro. */
fun planAbiertoDeCita(planes: List<Presupuesto>, citaId: String): Presupuesto? =
    planes.firstOrNull { it.citaId == citaId && (it.estado == "Borrador" || it.estado == "Enviado") }

/**
 * 🗺 El PLAN de la doctora armado ENCIMA de «Completar evaluación» (12/12/2026,
 * como la web: «la careta se arma aquí, no se sale de la agenda»). Es el editor de
 * presupuestos de siempre (con la careta si la cita es de estética), ligado a la
 * cita: si ya tiene un plan abierto se edita ese; si no, nace uno. Al guardar
 * queda en borrador para que recepción lo cierre con el paciente (chip 🧾 de la cita).
 */
@Composable
fun PlanDeCita(
    ctx: ContextoStaff,
    cita: CitaStaff,
    careta: Boolean,
    onCerrar: (guardado: Boolean) -> Unit,
) {
    val c = Sania.colors
    val pacienteId = cita.pacienteId
    if (pacienteId == null) { onCerrar(false); return }
    var listo by remember(cita.id) { mutableStateOf(false) }
    var servicios by remember(cita.id) { mutableStateOf<List<ServicioPresupuesto>>(emptyList()) }
    var paquetes by remember(cita.id) { mutableStateOf<List<PlantillaPresupuesto>>(emptyList()) }
    var campanias by remember(cita.id) { mutableStateOf<List<CampaniaApp>>(emptyList()) }
    var inicial by remember(cita.id) { mutableStateOf<Presupuesto?>(null) }

    LaunchedEffect(cita.id) {
        val lectura = PresupuestosRepo.listar(pacienteId)
        if (lectura.items == null) {
            Toaster.error(lectura.error ?: "No se pudo abrir el plan")
            onCerrar(false)
            return@LaunchedEffect
        }
        inicial = planAbiertoDeCita(lectura.items, cita.id)
        servicios = runCatching { PacientesRepo.procedimientos().map(::servicioDe) }.getOrDefault(emptyList())
        paquetes = runCatching { PresupuestosRepo.plantillas() }.getOrDefault(emptyList())
        campanias = runCatching { pe.saniape.app.data.staff.CatalogosCobroRepo.campaniasVigentes() }.getOrDefault(emptyList())
        listo = true
    }

    if (!listo) {
        AlertDialog(onDismissRequest = { onCerrar(false) }, confirmButton = {},
            text = { Text("Abriendo el plan…", color = c.textoSuave) }, containerColor = c.superficie)
        return
    }
    val ini = inicial
    val moneda = ini?.moneda ?: monedaDeFila(cita.sedeId)
    val puede: (String) -> Boolean = { ctx.puede(it) }
    EditorPresupuesto(
        inicial = ini, moneda = moneda, otraMoneda = moneda != ctx.moneda,
        hoy = hoyEnIso(ctx.zonaDeSede(cita.sedeId)),
        servicios = servicios, paquetes = paquetes,
        puedePrecio = puedeFijarPrecioPresupuesto(puede, esAutorPresupuesto(ini, PresupuestosRepo.usuarioId(), ctx.miTerapeutaId)),
        onCerrar = { onCerrar(false) },
        onGuardar = { d, _ ->
            val r = if (ini != null) PresupuestosRepo.editar(ini.id, d)
            else PresupuestosRepo.crear(pacienteId, d, cita.id, cita.especialidadId ?: cita.especialidadServicioId)
            if (!r.registrada) mensajeRechazoPresupuesto(r)
            else {
                Toaster.exito(if (ini != null) "Plan actualizado" else "Plan guardado: recepción lo cierra con el paciente")
                onCerrar(true)
                null
            }
        },
        onGuardarPaquete = null,
        campanias = campanias,
        careta = careta,
    )
}
