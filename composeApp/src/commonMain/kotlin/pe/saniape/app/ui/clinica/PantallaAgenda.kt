package pe.saniape.app.ui.clinica

import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.CitaStaff
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.ui.hora12
import pe.saniape.app.data.staff.zonaDeSede
import pe.saniape.app.ui.clinica.agenda.AccionCita
import pe.saniape.app.ui.clinica.agenda.AgendaViewModel
import pe.saniape.app.data.staff.AccionTarjeta
import pe.saniape.app.ui.clinica.agenda.componentes.FiltrosAgenda
import pe.saniape.app.ui.clinica.agenda.componentes.TarjetaCita
import pe.saniape.app.ui.clinica.agenda.componentes.TiraDias
import pe.saniape.app.ui.clinica.agenda.componentes.CalendarioMes
import pe.saniape.app.ui.clinica.agenda.componentes.EncabezadoMesAgenda
import pe.saniape.app.ui.clinica.agenda.modales.ConfirmacionAccion
import pe.saniape.app.ui.clinica.agenda.modales.DialogoAbonarPaquete
import pe.saniape.app.ui.clinica.agenda.modales.ModalCobrarCita
import pe.saniape.app.ui.clinica.agenda.modales.ModalCompletar
import pe.saniape.app.ui.clinica.agenda.modales.ModalEditarCita
import pe.saniape.app.ui.clinica.agenda.modales.ModalPasarEvaluacion
import pe.saniape.app.ui.clinica.agenda.modales.ResumenClinicoSheet
import pe.saniape.app.ui.clinica.pacientes.PantallaFichaPaciente
import pe.saniape.app.data.staff.PacienteStaff
import pe.saniape.app.data.staff.PacientesRepo
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import pe.saniape.app.ui.CargandoLista
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.data.staff.FlujoClinica
import pe.saniape.app.tutoriales.tourAncla

/**
 * Una apertura de "▶ Atender". [apertura] hace única cada vez que se abre la
 * misma cita: es parte de la key del AtencionViewModel, así reabrir trae un VM
 * NUEVO (borrador, paso y datos frescos; y un `terminada` en false — con el VM
 * viejo, `terminada == true` sacaba de la pantalla apenas entraba). Los VMs de
 * aperturas anteriores quedan en el store de la Activity hasta que ésta muere:
 * son chicos y pocos por jornada, aceptable.
 */
private data class Atendiendo(
    val citaId: String,
    val apertura: Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
)

/**
 * Agenda del staff. Pantalla DELGADA: solo observa el [AgendaViewModel] y dispara
 * intents. La lógica vive en el ViewModel; los componentes (TarjetaCita, TiraDias,
 * banners, modales) están en archivos propios. Escalable y fácil de mantener.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PantallaAgenda(
    ctx: ContextoStaff,
    /**
     * Día (ISO) en el que abrir, cuando se llegó tocando el aviso de una cita.
     * null = comportamiento normal (hoy, o el día que ya estuviera elegido).
     */
    fechaInicial: String? = null,
    /** Se llama al posicionarse: así no vuelve a esa fecha en cada recomposición. */
    onFechaConsumida: () -> Unit = {},
    /**
     * Id de la cita cuyo DETALLE abrir (aviso de cita nueva, «siguiente» o fila de la
     * agenda de hoy en el Inicio). Va con [fechaInicial]: primero se posiciona el
     * día, luego se abre la cita. null = solo la agenda.
     */
    citaInicial: String? = null,
    /** Se llama al tomar [citaInicial]: se abre una sola vez. */
    onCitaConsumida: () -> Unit = {},
    /**
     * Avisa si hay un flujo a pantalla completa abierto (crear cita, "▶ Atender"):
     * el contenedor de tabs oculta la barra inferior mientras tanto. Si no, tocar
     * un tab destruía el flujo a medias sin pasar por su "¿salir sin guardar?".
     */
    onPantallaCompleta: (Boolean) -> Unit = {},
) {
    val c = Sania.colors
    val vm: AgendaViewModel = viewModel(key = ctx.clinicaId) { AgendaViewModel(ctx) }
    // Permiso 'historia_clinica': sin él la agenda agenda, completa y cobra, pero no
    // abre lo clínico (consulta guiada, triaje, odontograma, evaluaciones, diagnóstico).
    val verHc = pe.saniape.app.data.staff.verHistoriaClinica(ctx)

    // El profesional tocó "Nueva cita agendada": la agenda abre en el día de ESA
    // cita, no en hoy. Sin esto, una cita de la semana que viene no se ve.
    // Y además abre ESA cita (reporte DALU 24/10/2026: «la ve, la toca y no la lleva
    // a ningún lado»). Se guarda aquí y se suelta arriba: se resuelve cuando cargue
    // el día (ver el efecto junto al detalle).
    var citaPedida by remember { mutableStateOf<pe.saniape.app.data.staff.CitaPedida?>(null) }
    LaunchedEffect(fechaInicial, citaInicial) {
        if (citaInicial != null) {
            citaPedida = pe.saniape.app.data.staff.CitaPedida(citaInicial, fechaInicial)
            onCitaConsumida()
        }
        if (fechaInicial != null) {
            vm.seleccionarDia(fechaInicial)
            onFechaConsumida()
        }
    }

    // Sub-pantalla: crear cita (con o sin pre-llenado de → Evaluación)
    var creandoCita by remember { mutableStateOf(false) }
    // Sub-pantalla: la consulta guiada ("▶ Atender") de esta cita, nativa.
    var atendiendo by remember { mutableStateOf<Atendiendo?>(null) }
    // ⚡ Atención directa (psicología, cita sin tratamiento): «▶ Atender» / «📝 Evolución».
    var atencionDirectaId by remember { mutableStateOf<String?>(null) }
    var prefillEval by remember { mutableStateOf<PrefillCita?>(null) }
    // 🧠 Evaluación psicológica: (cita, apertura) del espacio abierto y el plan a crear.
    var evalPsico by remember { mutableStateOf<Pair<CitaStaff, Long>?>(null) }
    var planPsico by remember { mutableStateOf<Triple<CitaStaff, String, pe.saniape.app.data.staff.PrefillPlanPsico>?>(null) }
    // Servicios de evaluación psicológica (consulta aparte; vacío = la agenda no cambia).
    var procsEvalPsico by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) { procsEvalPsico = pe.saniape.app.data.staff.EvaluacionPsicoRepo.procedimientosEvaluacion() }
    // 📞 Los teleoperadores de la clínica: para el chip «Teleoperador» de sus citas.
    LaunchedEffect(Unit) { pe.saniape.app.data.staff.TeleoperadoresRepo.cargar() }
    // Crear cita y Atender tapan la agenda entera: sin barra de tabs encima. Al
    // salir de la agenda por otro camino (onDispose) la barra vuelve sí o sí.
    val pantallaCompleta = creandoCita || prefillEval != null || atendiendo != null || evalPsico != null
    DisposableEffect(pantallaCompleta) {
        onPantallaCompleta(pantallaCompleta)
        onDispose { onPantallaCompleta(false) }
    }
    // Modales (la cita objetivo, o null)
    var completar by remember { mutableStateOf<CitaStaff?>(null) }
    // Odontología: la cita cuyo odontograma ya se revisó pero que NO se pudo
    // completar en un paso (varios odontólogos, o sin diagnóstico que redactar):
    // sigue la ventana de completar de siempre, con lo que salió de la revisión.
    var revisada by remember { mutableStateOf<RevisionHecha?>(null) }
    // Evaluación dental completándose en un paso (crea tratamiento + completa).
    var completandoEval by remember { mutableStateOf(false) }
    var odontogramaCita by remember { mutableStateOf<CitaStaff?>(null) }
    var confirmar by remember { mutableStateOf<Pair<CitaStaff, AccionCita>?>(null) }
    var editar by remember { mutableStateOf<CitaStaff?>(null) }
    var pasarEval by remember { mutableStateOf<CitaStaff?>(null) }
    // "💰 Cobrar" de una Consulta/Evaluación (método + fecha del pago).
    var cobrar by remember { mutableStateOf<CitaStaff?>(null) }
    // 🦷 Cobro de la visita dental entera (consulta + servicios de la atención puntual).
    var cobroVisita by remember { mutableStateOf<CitaStaff?>(null) }
    // "↺ Anular cobro" (cobro dividido, solo Admin): se confirma antes de borrar de caja.
    var anularCobroCita by remember { mutableStateOf<CitaStaff?>(null) }
    // ➡ La cita cuyo cobro «normal» pasa a un tratamiento (recepción elige cuál).
    var pasarCobroCita by remember { mutableStateOf<CitaStaff?>(null) }
    // "💲 Poner precio" de una cita sin costo.
    var ponerPrecioCita by remember { mutableStateOf<CitaStaff?>(null) }
    // 💰 del saldo del paquete en una sesión ya atendida (abono al tratamiento).
    var abonarPaqueteCita by remember { mutableStateOf<CitaStaff?>(null) }
    // 🧾 Pedido para recepción: armarlo / corregirlo (cita, pedido) y cobrarlo.
    var pedidoEditar by remember { mutableStateOf<Pair<CitaStaff?, pe.saniape.app.data.staff.PedidoRecepcion?>?>(null) }
    var pedidoCobrar by remember { mutableStateOf<pe.saniape.app.data.staff.PedidoRecepcion?>(null) }
    var pedidoNotas by remember { mutableStateOf<String?>(null) }
    // Quien cobra lo abre para cobrar; el profesional, para revisarlo o corregirlo.
    fun abrirPedido(p: pe.saniape.app.data.staff.PedidoRecepcion) {
        if (ctx.puede("pagos")) pedidoCobrar = p else pedidoEditar = null to p
    }
    // "✗ No vino" de una vencida (o «🚫 No vino» del ⋯ de la de hoy): confirmación con motivo + "📅 Reponer".
    var noVino by remember { mutableStateOf<CitaStaff?>(null) }
    // 🏷️ Cambiar especialidad de una consulta/evaluación por atender (se agendó en la equivocada).
    var cambiarEspecialidadCita by remember { mutableStateOf<CitaStaff?>(null) }
    // 📄 Informe / descanso / constancia del ⋯ de una cita atendida (prellenado con ESA atención).
    var docCita by remember { mutableStateOf<Pair<CitaStaff, pe.saniape.app.data.staff.DocumentoCita>?>(null) }
    // «✓ Se realizó en esta visita» (ServicioEnVisita.kt): la cita y los servicios de
    // una vez de la clínica (solo para quien puede crear tratamientos; DALU no vende ninguno).
    var servicioEnVisitaCita by remember { mutableStateOf<CitaStaff?>(null) }
    // Abierto desde la hoja del plan del cierre de la evaluación: el servicio elegido
    // (y el cobro de la evaluación ya decidido al cerrarla).
    var servicioEnVisitaDesdePlan by remember { mutableStateOf<String?>(null) }
    var serviciosUnaVez by remember { mutableStateOf<List<pe.saniape.app.data.staff.ServicioUnaVez>>(emptyList()) }
    LaunchedEffect(Unit) {
        if (ctx.puede("sesiones")) serviciosUnaVez = pe.saniape.app.data.staff.ServicioEnVisitaRepo.servicios()
    }
    // 🧮 Cerrar mi caja (quien cobra, hoy): la pestaña de cierre a pantalla completa.
    var cerrandoCaja by remember { mutableStateOf(false) }
    // 🕘 Horarios y 💰 Cobros de hoy a un toque (20/11/2026, gemelo de la web).
    var verHorarios by remember { mutableStateOf(false) }
    // 📋 Confirmar las de mañana: los ids de la lista, fijados al abrir (no se reordena).
    var confirmarMananaIds by remember { mutableStateOf<List<String>?>(null) }
    var verCobrosHoy by remember { mutableStateOf(false) }
    // Derivación cuya evaluación se está agendando: se marca procesada SOLO si la
    // cita se guarda (antes se marcaba al abrir el form, aunque se cancelara).
    var derivacionPendiente by remember { mutableStateOf<String?>(null) }
    // ⏳ Lista de espera (04/12/2026): la entrada que se está agendando sale de la
    // lista al GUARDAR la cita (si se cancela el formulario, sigue esperando).
    var esperaAgendando by remember { mutableStateOf<String?>(null) }
    var anotandoEspera by remember { mutableStateOf(false) }
    var recargaEspera by remember { mutableStateOf(0) }
    var espera by remember { mutableStateOf<pe.saniape.app.data.staff.DatosListaEspera?>(null) }
    var esperaTerapeutas by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var esperaServicios by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val verEspera = ctx.puede("agendar") || ctx.puede("citas")
    val puedeEditarEspera = ctx.puede("agendar")
    // Se relee al recargarse la agenda (una cancelación nueva entra sola).
    LaunchedEffect(verEspera, recargaEspera, vm.citasVisibles) {
        if (!verEspera) return@LaunchedEffect
        espera = pe.saniape.app.data.staff.ListaEsperaRepo.cargar(pe.saniape.app.data.staff.hoyClinicaIso())
        val d = espera ?: return@LaunchedEffect
        if (esperaTerapeutas.isEmpty() && (d.lista.isNotEmpty() || puedeEditarEspera)) {
            esperaTerapeutas = runCatching { pe.saniape.app.data.staff.AgendaRepo.terapeutasActivos() }.getOrDefault(emptyList()).map { it.id to it.nombre }
        }
        if (esperaServicios.isEmpty() && (d.lista.any { it.procedimientoId != null } || puedeEditarEspera)) {
            esperaServicios = runCatching { pe.saniape.app.data.staff.PacientesRepo.procedimientos() }.getOrDefault(emptyList()).map { it.id to it.nombre }
        }
    }
    // Resumen clínico (popup al tocar el nombre) + ficha completa que abre desde ahí.
    var resumenPacienteId by remember { mutableStateOf<String?>(null) }
    // La cita desde la que se tocó el nombre: si la ficha no abre, se vuelve a su detalle.
    var resumenDeCita by remember { mutableStateOf<CitaStaff?>(null) }
    // Detalle de la cita (tocar la tarjeta): observaciones + lo clínico para quien atiende.
    var detalleCita by remember { mutableStateOf<pe.saniape.app.data.staff.CitaStaff?>(null) }
    // 🧾 Comprobante: la cita cobrada cuyo recibo se reimprime (A4 / ticket).
    var comprobanteCita by remember { mutableStateOf<pe.saniape.app.data.staff.CitaStaff?>(null) }
    // …y el de una SESIÓN pagada: el id del pago (de la sesión o, si no, el último del tratamiento).
    var comprobantePagoId by remember { mutableStateOf<String?>(null) }
    var buscandoPagoSesion by remember { mutableStateOf(false) }
    var fichaPaciente by remember { mutableStateOf<PacienteStaff?>(null) }
    // La ficha se abre en la pestaña 🏠 Ejercicios (se cerró una sesión de fisio con "dejarle ejercicios").
    var fichaEjercicios by remember { mutableStateOf<pe.saniape.app.ui.clinica.fisio.IndicarEjercicios?>(null) }
    // La ficha se abre en ⚖️ Medidas / 🥗 Plan alimentario (nutrición), con la cita vinculada.
    var fichaNutricion by remember { mutableStateOf<pe.saniape.app.ui.clinica.nutricion.AperturaNutricion?>(null) }
    // La ficha se abre en la pestaña 🤰 Embarazo (gineco-obstetricia).
    var fichaEmbarazo by remember { mutableStateOf(false) }
    // ESA cita: el control prenatal nuevo queda vinculado a ella (rutaFichaEmbarazo(pacienteId, citaId) de la web).
    var fichaEmbarazoCita by remember { mutableStateOf<String?>(null) }
    // La ficha se abre en 📝 Indicaciones con una hoja nueva (plantilla sugerida + cita vinculada).
    var fichaIndicaciones by remember { mutableStateOf<pe.saniape.app.data.staff.AperturaIndicaciones?>(null) }
    // 🧾 "Arma un presupuesto" (formulario de crear plan): la ficha abre el editor nuevo vinculado a la cita.
    var fichaPresupuestoCita by remember { mutableStateOf<String?>(null) }
    var fichaPresupuesto by remember { mutableStateOf(false) }
    var fichaPresupuestosVer by remember { mutableStateOf(false) }
    // 🗺 El plan de la doctora armado encima de «Completar evaluación».
    var planDeCita by remember { mutableStateOf<CitaStaff?>(null) }
    // La ficha se abre en 😁 Ortodoncia con el control vinculado a la cita.
    var fichaOrtodoncia by remember { mutableStateOf<pe.saniape.app.ui.clinica.ortodoncia.AperturaOrtodoncia?>(null) }
    // 🦶 "Evaluar el pie": la ficha en la pestaña del pie con una evaluación nueva vinculada a la cita.
    var fichaPie by remember { mutableStateOf<pe.saniape.app.ui.clinica.podologia.AperturaPie?>(null) }
    // «＋ Ampliar» / «✓ Dar de alta» desde la sesión que cerró el plan.
    var fichaAccionTratamiento by remember { mutableStateOf<pe.saniape.app.data.staff.AperturaAccionTratamiento?>(null) }
    // 💉 «Mapa de aplicación» del ⋯: la ficha en la pestaña 💉 con el mapa de ESA cita.
    var fichaAplicacionesCita by remember { mutableStateOf<String?>(null) }
    var cargandoFicha by remember { mutableStateOf(false) }
    // «✓ Dar de alta» aquí mismo (INHALA 07/12/2026, gemelo de la web): la cita a confirmar,
    // el rechazo del servidor (p. ej. saldo por cobrar) y si se está enviando.
    var altaAgenda by remember { mutableStateOf<CitaStaff?>(null) }
    var altaAgendaRechazo by remember { mutableStateOf<pe.saniape.app.data.offline.RechazoServidor?>(null) }
    var dandoAltaAgenda by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val acciones = pe.saniape.app.ui.recordarAcciones()
    // "📝 Dar…" de una tarjeta consultando si ya tiene receta (un doble toque no abre dos).
    var buscandoReceta by remember { mutableStateOf(false) }
    // Se emitió una receta (desde la barra o el menú): el indicador de las tarjetas se actualiza.
    val recetasEmitidas = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.emitidas
    LaunchedEffect(recetasEmitidas) { if (recetasEmitidas > 0) vm.cargarRecetasVinculadas(forzar = true) }
    /**
     * Cierre con "dejarle ejercicios de apoyo" (fisio): a la ficha del paciente, pestaña
     * 🏠, con ESA sesión elegida (gemelo de `irAEjercicios` en /citas web). La sesión
     * puede nacer al completar: se lee del vínculo que deja la cita; si aún no se conoce,
     * va el tratamiento y el destino cae en la última atendida.
     */
    fun abrirFichaConEjercicios(cita: CitaStaff) {
        val pid = cita.pacienteId ?: return
        cargandoFicha = true
        scope.launch {
            val (sesionId, pac) = coroutineScope {
                val sesionD = async { pe.saniape.app.data.staff.AgendaRepo.sesionDeCita(cita.id)?.first }
                val pacD = async { runCatching { PacientesRepo.porId(pid) }.getOrNull() }
                sesionD.await() to pacD.await()
            }
            cargandoFicha = false
            if (pac == null) {
                // Sin señal (la sesión quedó en la cola) o la ficha no cargó: no se pierde nada.
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Déjale los ejercicios desde su ficha (pestaña 🏠) cuando tengas conexión.")
                return@launch
            }
            fichaEjercicios = pe.saniape.app.ui.clinica.fisio.IndicarEjercicios(sesionId, cita.tratamientoId)
            fichaPaciente = pac
        }
    }
    /**
     * Nutrición: a la ficha en ⚖️ Medidas (formulario abierto, vinculado a la
     * cita) o en 🥗 Plan alimentario. Gemelo de `rutaFichaNutricion` de /citas.
     */
    fun abrirFichaNutricion(cita: CitaStaff, tab: String, abrirFormulario: Boolean) {
        val pid = cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaNutricion = pe.saniape.app.ui.clinica.nutricion.AperturaNutricion(tab, cita.id, abrirFormulario, cita.tratamientoId)
            fichaPaciente = pac
        }
    }
    /**
     * Gineco-obstetricia: a la ficha en 🤰 Embarazo con un control nuevo vinculado a
     * ESA cita (gemelo de `rutaFichaEmbarazo(pacienteId, citaId)` de /citas).
     */
    fun abrirFichaEmbarazo(cita: CitaStaff) {
        val pid = cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaEmbarazo = true
            fichaEmbarazoCita = cita.id
            fichaPaciente = pac
        }
    }
    /**
     * 📝 "Dejar indicaciones": a la ficha en la pestaña 📝 con una hoja nueva, la
     * plantilla que sugirió el servicio precargada y la cita vinculada (gemelo de
     * `rutaFichaIndicaciones(pacienteId, citaId)` de /citas).
     */
    fun abrirFichaIndicaciones(of: AgendaViewModel.OfertaIndicaciones) {
        val pid = of.cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaIndicaciones = pe.saniape.app.data.staff.AperturaIndicaciones(
                citaId = of.cita.id, plantillaClave = of.plantilla.clave,
                especialidadId = of.especialidadId, servicio = of.servicio,
            )
            fichaPaciente = pac
        }
    }
    /**
     * 🧾 "¿Lo está pensando? Arma un presupuesto": a la ficha en la pestaña 🧾 con el
     * editor nuevo abierto y vinculado a la cita (gemelo de `rutaFichaPresupuestoNuevo`).
     */
    fun abrirFichaPresupuesto(pacienteId: String, citaId: String?) {
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pacienteId) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaPresupuestoCita = citaId
            fichaPresupuesto = true
            fichaPaciente = pac
        }
    }
    /** 🧾 El chip del plan en la tarjeta: a la ficha en la pestaña 🧾, sin abrir un presupuesto nuevo. */
    fun abrirFichaPresupuestos(pacienteId: String) {
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pacienteId) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaPresupuestosVer = true
            fichaPaciente = pac
        }
    }
    /** Quien arma presupuestos (sesiones o pagos), con plan o con el candado a la vista. */
    val ofrecePresupuesto = pe.saniape.app.data.staff.puedeArmarPresupuesto { ctx.puede(it) }
    /**
     * 😁 "Registrar control": a la ficha en la pestaña 😁 con el control vinculado a
     * esta cita (el suyo si ya lo tiene; sin plan, primero el plan). Gemelo de
     * `rutaFichaOrtodoncia(pacienteId, citaId)` de /citas.
     */
    fun abrirFichaPie(cita: CitaStaff) {
        val pid = cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaPie = pe.saniape.app.ui.clinica.podologia.AperturaPie(cita.id)
            fichaPaciente = pac
        }
    }
    /**
     * 🧾 de una SESIÓN pagada (gemelo de `elegirReciboDeSesion` de la web): se busca
     * al tocar el pago de la sesión (o el último del tratamiento) y se abre su
     * recibo como el de cualquier pago (A4/ticket, o la boleta SUNAT si hay facturación).
     */
    fun abrirComprobanteSesion(cita: CitaStaff) {
        if (buscandoPagoSesion) return
        buscandoPagoSesion = true
        scope.launch {
            try {
                pe.saniape.app.data.staff.ReciboRepo.pagoDeSesion(cita.sesionId, cita.tratamientoId)
                    .onSuccess { id ->
                        if (id != null) comprobantePagoId = id
                        else pe.saniape.app.ui.Toaster.info("Esta sesión no tiene un pago registrado.")
                    }
                    .onFailure { pe.saniape.app.ui.Toaster.error("Sin conexión: no se pudo buscar el pago de la sesión.") }
            } finally { buscandoPagoSesion = false }
        }
    }
    /**
     * «＋ Ampliar» / «✓ Dar de alta» de la sesión que cerró el plan: a la ficha con
     * el flujo de ESE tratamiento abierto (gemelo de rutaAccionTratamiento de la web).
     */
    fun abrirFichaAccionTratamiento(cita: CitaStaff, accion: pe.saniape.app.data.staff.AccionTratamientoFicha) {
        val pid = cita.pacienteId ?: return
        val tid = cita.tratamientoId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaAccionTratamiento = pe.saniape.app.data.staff.AperturaAccionTratamiento(tid, accion)
            fichaPaciente = pac
        }
    }
    /**
     * «✓ Dar de alta» desde la agenda (07/12/2026, gemelo de `darAltaDesdeAgenda` de la
     * web): «solo debe cambiar el estado de alta y listo». Confirma y da el alta por
     * /api/staff/tratamiento/alta (con saldo por cobrar NO hay alta: lo dice y ofrece
     * cobrar en la ficha). Un servicio con PROTOCOLO de controles sigue yendo a la ficha.
     */
    fun darAltaDesdeAgenda(cita: CitaStaff) {
        val tid = cita.tratamientoId ?: return
        if (cita.pacienteId == null || cargandoFicha || dandoAltaAgenda) return
        cargandoFicha = true
        scope.launch {
            val protocolo = PacientesRepo.tieneProtocoloControles(tid)
            cargandoFicha = false
            if (protocolo != false) {
                abrirFichaAccionTratamiento(cita, pe.saniape.app.data.staff.AccionTratamientoFicha.ALTA)
                return@launch
            }
            altaAgendaRechazo = null
            altaAgenda = cita
        }
    }
    /** 💉 Estética: a la ficha en la pestaña 💉 con el mapa de ESA cita (gemelo de `rutaFichaAplicaciones`). */
    fun abrirFichaAplicaciones(cita: CitaStaff) {
        val pid = cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaAplicacionesCita = cita.id
            fichaPaciente = pac
        }
    }
    fun abrirFichaOrtodoncia(of: AgendaViewModel.OfertaControlOrto) {
        val pid = of.cita.pacienteId ?: return
        if (cargandoFicha) return
        cargandoFicha = true
        scope.launch {
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            cargandoFicha = false
            if (pac == null) {
                pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
                return@launch
            }
            fichaOrtodoncia = pe.saniape.app.ui.clinica.ortodoncia.AperturaOrtodoncia(of.cita.id)
            fichaPaciente = pac
        }
    }
    // Sala de espera: la cita a la que se le toma el triaje, y un reloj para el
    // "· 12 min" de quien espera (solo con sala de espera; DALU no lo arranca).
    var triajeCita by remember { mutableStateOf<CitaStaff?>(null) }
    var ahora by remember { mutableStateOf(kotlinx.datetime.Clock.System.now()) }
    // También con la sala de TODAS las clínicas (desde el primer «Llegó» del día).
    LaunchedEffect(vm.salaEsperaOn, vm.usaSalaHoy) {
        while (vm.salaEsperaOn || vm.usaSalaHoy) {
            kotlinx.coroutines.delay(30_000)
            ahora = kotlinx.datetime.Clock.System.now()
        }
    }

    // ── Crear el tratamiento desde la cita (gemelo de /citas web) ──
    // Desde "🩺 Crear tratamiento" o al completar una Evaluación. Si el paciente YA
    // tiene tratamientos abiertos se muestran primero (crear otro es posible, pero
    // no lo primero: así nacen los duplicados); sin ninguno, el form directo.
    var tratCita by remember { mutableStateOf<CitaStaff?>(null) }
    var tratDiag by remember { mutableStateOf<String?>(null) }
    var tratPac by remember { mutableStateOf<PacienteStaff?>(null) }
    // La próxima cita de cada tratamiento abierto («📅 … agendada», como la web).
    var tratProximas by remember { mutableStateOf<Map<String, pe.saniape.app.data.staff.ProximaCitaPlan>>(emptyMap()) }
    var tratForm by remember { mutableStateOf(false) }
    // Tras crear un tratamiento sin su primera cita: ofrecer agendarla.
    var ofertaPrimera by remember { mutableStateOf<pe.saniape.app.ui.clinica.pacientes.OfertaPrimeraCita?>(null) }
    // Evaluación dental que no se pudo completar sola (falta quién atendió o el
    // diagnóstico): la oferta espera a que se cierre la ventana de completar.
    var ofertaTrasCompletar by remember { mutableStateOf<pe.saniape.app.ui.clinica.pacientes.OfertaPrimeraCita?>(null) }
    LaunchedEffect(completar) {
        if (completar == null) ofertaTrasCompletar?.let { ofertaPrimera = it; ofertaTrasCompletar = null }
    }
    // «Más opciones» desde la hoja del plan: el formulario de siempre con el servicio ya elegido.
    var tratPrefill by remember { mutableStateOf<pe.saniape.app.data.staff.PrefillPlanPsico?>(null) }
    // 🩺 «Plan de tratamiento» tras completar la evaluación (T3): la hoja corta
    // (HojaPlanTrasEvaluacion) y, al crear, el plan entero de sus sesiones.
    // Triple: (cita, diagnóstico, pendiente = la evaluación aún sin completar).
    var planEval by remember { mutableStateOf<Triple<CitaStaff, String?, Boolean>?>(null) }
    var planEnteroAgenda by remember { mutableStateOf<pe.saniape.app.ui.clinica.pacientes.PlanEnteroInicial?>(null) }
    fun cerrarTratamiento() { tratCita = null; tratDiag = null; tratPac = null; tratProximas = emptyMap(); tratForm = false; tratPrefill = null }
    fun abrirTratamientoDeCita(cita: CitaStaff, diagnostico: String?) {
        val pid = cita.pacienteId ?: return
        if (!ctx.puede("sesiones")) return
        tratCita = cita; tratDiag = diagnostico; tratPac = null; tratProximas = emptyMap(); tratForm = false
        cargandoFicha = true
        scope.launch {
            // El paciente y la próxima cita de cada plan, en paralelo.
            val proximasD = async { runCatching { PacientesRepo.proximasCitasPorTratamiento(pid) }.getOrDefault(emptyMap()) }
            val pac = runCatching { PacientesRepo.porId(pid) }.getOrNull()
            tratProximas = proximasD.await()
            cargandoFicha = false
            tratPac = pac
            // Solo los de la especialidad de la cita: uno de otra no es el que se viene a agendar.
            val espCita = cita.especialidadId ?: cita.especialidadServicioId
            if (pac?.tratamientos.orEmpty().none { it.estado == "Activo" && pe.saniape.app.data.staff.esDeLaEspecialidad(it.especialidadId, espCita) }) tratForm = true
        }
    }
    // ── Evaluación dental en UN paso (29/09/2026, gemelo de la web del 28/09) ──
    // Quién atendió, sin preguntar si se puede saber: el de la cita → el del
    // usuario → el único odontólogo activo. null = ambiguo (se preguntará).
    fun profesionalEvaluacion(cita: CitaStaff): String? =
        pe.saniape.app.data.staff.profesionalDeEvaluacionDental(
            cita.terapeutaId, ctx.miTerapeutaId, vm.terapeutas, ctx.mapaDental,
        )
    fun nombreProfesional(cita: CitaStaff, id: String?): String? = when {
        id == null -> null
        id == cita.terapeutaId -> cita.terapeutaNombre ?: vm.terapeutas.find { it.id == id }?.nombre ?: "Profesional de la cita"
        id == ctx.miTerapeutaId -> vm.terapeutas.find { it.id == id }?.nombre ?: ctx.nombre ?: "Tú"
        else -> vm.terapeutas.find { it.id == id }?.nombre ?: "Profesional"
    }
    /**
     * "✓ Completar evaluación" de la revisión dental (desde Completar o desde
     * 🦷 Odontograma de la tarjeta):
     *  1. el tratamiento, ANTES de completar: si no se puede crear, la cita
     *     queda sin completar y la revisión abierta — nada a medias. Idempotente
     *     por `cita_origen_id` (si ya existe, no crea otro);
     *  2. la cita, con el MISMO camino que la ventana de completar
     *     (vm.ejecutar → /api/staff/cita/completar), el diagnóstico redactado de
     *     los hallazgos y quien atendió ya resuelto.
     * Si falta quién atendió (varios odontólogos) o no hay diagnóstico que
     * redactar, sigue la ventana de completar de siempre, que los pide.
     */
    fun completarEvaluacionDental(
        cita: CitaStaff,
        diagnostico: String,
        registro: pe.saniape.app.ui.clinica.odontologia.RegistroPresupuesto,
        /** «✓ Acepta hoy» crea lo marcado; «Lo pensará» no crea nada y manda el enlace (como la web). */
        decision: pe.saniape.app.ui.clinica.odontologia.DecisionPresupuesto,
        cerrar: () -> Unit,
    ) {
        val pac = cita.pacienteId ?: return
        if (completandoEval) return
        completandoEval = true
        scope.launch {
            // «Lo pensará»: el enlace para aceptar (congela lo marcado) y su WhatsApp,
            // ANTES de completar, como la web. Si no se pudo, se completa igual y se avisa.
            var enlaceEnviado = false
            if (decision == pe.saniape.app.ui.clinica.odontologia.DecisionPresupuesto.LO_PENSARA) {
                try {
                    when (val r = registro.enviarEnlace?.invoke()) {
                        is pe.saniape.app.data.staff.ResultadoEnlacePresupuesto.Listo -> {
                            acciones.abrirUrl(r.urlWhatsApp)
                            enlaceEnviado = true
                            if (r.reuso) pe.saniape.app.ui.Toaster.info("Se reenvía el enlace que ya estaba vigente")
                        }
                        is pe.saniape.app.data.staff.ResultadoEnlacePresupuesto.NoSe -> pe.saniape.app.ui.Toaster.error(r.motivo)
                        null -> pe.saniape.app.ui.Toaster.error("El presupuesto todavía está cargando: el enlace no se envió.")
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    completandoEval = false
                    throw e
                } catch (e: Exception) {
                    pe.saniape.app.ui.Toaster.error("No se pudo generar el enlace: ${e.message ?: "error inesperado"}")
                }
            }
            val res = try {
                pe.saniape.app.ui.clinica.odontologia.asegurarTratamientoDeEvaluacion(pac, cita.id, registro, decision)
            } catch (e: pe.saniape.app.ui.clinica.odontologia.ErrorEvaluacionDental) {
                pe.saniape.app.ui.Toaster.error("No se completó la evaluación: ${e.message}")
                completandoEval = false
                return@launch
            } catch (e: kotlinx.coroutines.CancellationException) {
                completandoEval = false
                throw e
            } catch (e: Exception) {
                // Lo inesperado tampoco deja la revisión colgada en "Guardando…".
                pe.saniape.app.ui.Toaster.error("No se completó la evaluación: ${e.message ?: "error inesperado"}")
                completandoEval = false
                return@launch
            }
            val detalle = if (res == pe.saniape.app.ui.clinica.odontologia.ResultadoTratamientoEvaluacion.SinAceptar && enlaceEnviado)
                "el presupuesto va por WhatsApp y queda «sin aceptar» hasta que el paciente lo acepte"
            else pe.saniape.app.ui.clinica.odontologia.textoTratamientoEvaluacion(res)
            val creados = res is pe.saniape.app.ui.clinica.odontologia.ResultadoTratamientoEvaluacion.Creado
            val terId = profesionalEvaluacion(cita)
            val diag = diagnostico.trim()
            if (terId == null || diag.isBlank()) {
                // No se puede completar solo: la ventana de siempre, con el
                // diagnóstico que haya. El tratamiento ya quedó resuelto (no
                // se vuelve a ofrecer el form de crear otro).
                completandoEval = false
                cerrar()
                revisada = RevisionHecha(cita.id, diag, tratamientoResuelto = true)
                // El tratamiento ya existe: su primera cita se ofrece igual, al cerrar esta ventana.
                (res as? pe.saniape.app.ui.clinica.odontologia.ResultadoTratamientoEvaluacion.Creado)
                    ?.oferta?.let { of -> ofertaTrasCompletar = of.copy(pacienteNombre = cita.pacienteNombre) }
                completar = cita
                val falta = if (terId == null) "indica quién atendió" else "escribe el diagnóstico"
                pe.saniape.app.ui.Toaster.info(
                    if (creados) "$detalle. Para completar, $falta." else "Para completar la evaluación, $falta.",
                )
                return@launch
            }
            vm.ejecutar(
                AccionCita.Completar, cita, diagnostico = diag,
                // Foto fija del odontograma del día (la primera es la inicial).
                congelarOdontograma = true,
                // Solo si la cita no tiene: el servidor asigna quién atendió.
                terapeutaId = terId.takeIf { cita.terapeutaId.isNullOrBlank() },
                textoExito = listOf("Evaluación completada", detalle).filter { it.isNotBlank() }.joinToString(" · "),
                ofrecerPlan = false,
                alTerminar = { ok ->
                    completandoEval = false
                    if (ok) {
                        cerrar()
                        // Evaluación dental con tratamiento(s) creado(s): agendar su primera cita.
                        (res as? pe.saniape.app.ui.clinica.odontologia.ResultadoTratamientoEvaluacion.Creado)
                            ?.oferta?.let { of -> ofertaPrimera = of.copy(pacienteNombre = cita.pacienteNombre) }
                    }
                    // El error del servidor ya se mostró (vm.ejecutar); aquí,
                    // que el tratamiento SÍ quedó y no se duplicará al reintentar.
                    else if (creados) pe.saniape.app.ui.Toaster.info(
                        "El tratamiento ya quedó creado: al volver a completar no se duplica.",
                    )
                },
            )
        }
    }

    var ofertaPlanPsico by remember { mutableStateOf<AgendaViewModel.OfertaTratamiento?>(null) }

    // Evaluación recién completada → se ofrece el plan (como la web).
    LaunchedEffect(vm.ofrecerTratamiento) {
        vm.ofrecerTratamiento?.let { o ->
            vm.cerrarOfertaTratamiento()
            if (vm.esPsicologia(o.cita)) ofertaPlanPsico = o
            // T3: la hoja corta del plan (servicio, sesiones y precio propuestos);
            // lo dental lo resuelve su revisión con el popup de siempre.
            else if (!vm.esDental(o.cita)) planEval = Triple(o.cita, o.diagnostico, false)
            else abrirTratamientoDeCita(o.cita, o.diagnostico)
        }
    }

    if (creandoCita || prefillEval != null) {
        PantallaCrearCita(
            // El día que se está mirando en la tira (buscando un espacio); si ya
            // pasó, hoy. Gemelo de fechaParaNuevaCita de la web.
            ctx = ctx, fechaInicial = pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, pe.saniape.app.data.staff.hoyClinicaIso()),
            prefill = prefillEval,
            onGuardada = { fecha ->
                derivacionPendiente?.let { vm.marcarDerivacion(it) }
                derivacionPendiente = null
                // Agendada desde la lista de espera: sale de la lista con su cita.
                esperaAgendando?.let { id -> scope.launch { pe.saniape.app.data.staff.ListaEsperaRepo.marcarAgendado(id); recargaEspera++ } }
                esperaAgendando = null
                vm.citaGuardadaEn(fecha)
            },
            // Guardada ya atendida: «📅 Agendar próxima», como tras «✓ Completar».
            onAtencionCerrada = { id -> vm.ofrecerProximaPorId(id) },
            onListo = { creandoCita = false; prefillEval = null; vm.refrescar() },
            onCancelar = { creandoCita = false; prefillEval = null; derivacionPendiente = null; esperaAgendando = null },
        )
        return
    }

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Barra con marca de la clínica (logo white-label) + "Agenda" + "+ Nueva"
            Row(
                Modifier.fillMaxWidth().background(c.navyDark)
                    .padding(horizontal = Sania.dim.xl, vertical = Sania.dim.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    LogoMarcaChica(ctx)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Agenda", color = c.sobreNavy, fontSize = Sania.txt.subtitulo, fontWeight = FontWeight.Bold)
                        // Multisede: la agenda es la de esta sede. Sin multisede no pinta nada.
                        ChipSede(Modifier.padding(top = 2.dp))
                    }
                }
                // Agendar (crear cita) solo con permiso 'agendar' (recepción/admin). El profesional
                // que solo atiende ve su agenda pero no agenda.
                pe.saniape.app.ui.tutoriales.BotonAyuda("Agenda")
                if (ctx.puede("agendar")) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.tourAncla("agenda.nueva_cita").clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .background(c.sobreNavy.copy(alpha = 0.15f))
                            .clickable { creandoCita = true }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) { Text("+ Nueva", color = c.sobreNavy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }

            ofertaPlanPsico?.let { oferta ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 6.dp),
                    color = c.purpleBg, shape = RoundedCornerShape(Sania.shape.sm.dp),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Evaluación completada", color = c.texto, fontWeight = FontWeight.SemiBold)
                        Text("Puedes crear un tratamiento si lo necesitas. Las evoluciones también se registran directamente en la historia clínica.",
                            color = c.textoSuave, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.TextButton(onClick = {
                                ofertaPlanPsico = null
                                abrirTratamientoDeCita(oferta.cita, oferta.diagnostico)
                            }) { Text("Crear tratamiento") }
                            androidx.compose.material3.TextButton(onClick = { ofertaPlanPsico = null }) { Text("Ahora no") }
                        }
                    }
                }
            }

            // La tira de días solo aplica en modo "día" (no en la lista/historial).
            // Encima, el mes ("◀ Octubre 2026 ▶ · Hoy") que despliega el calendario
            // del mes con el conteo de citas por día (como la web).
            if (!vm.modoLista) {
                EncabezadoMesAgenda(
                    mes = vm.mesVisible,
                    abierto = vm.calendarioAbierto,
                    mostrarHoy = vm.fechaSel != vm.hoy || vm.calendarioAbierto,
                    onAnterior = { vm.mesAnterior() },
                    onSiguiente = { vm.mesSiguiente() },
                    onAlternar = { vm.alternarCalendario() },
                    onHoy = { vm.irAHoy() },
                )
                // Con el calendario abierto la tira sobra (el mes ya muestra los días):
                // el calendario va DENTRO de la lista, así se desplaza con ella y la
                // línea de tiempo no queda aplastada (ni con letra grande).
                if (!vm.calendarioAbierto) {
                    TiraDias(hoy = vm.hoy, seleccionado = vm.fechaSel, onSeleccionar = { vm.seleccionarDia(it) },
                        conteos = vm.conteosTira, onRango = { a, b -> vm.asegurarMesesTira(a, b) })
                }
                // Recepción, a un toque: el día de cada profesional, lo cobrado hoy y la caja.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = Sania.dim.lg, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BotonRecepcion("🕘 Horarios") { verHorarios = true }
                    if (ctx.puede("pagos")) BotonRecepcion("💰 Cobros de hoy") { verCobrosHoy = true }
                    if (pe.saniape.app.data.staff.ofreceCerrarMiCaja(ctx.puede("pagos"), ctx.puede("finanzas"), ctx.can("finanzas"))) BotonRecepcion("🧮 Caja") { cerrandoCaja = true }
                }
            }

            FiltrosAgenda(
                flujo = ctx.flujo,
                busqueda = vm.busqueda, onBusqueda = { vm.cambiarBusqueda(it) },
                filtroEstado = vm.filtroEstado, onEstado = { vm.cambiarFiltroEstado(it) },
                filtroTipo = vm.filtroTipo, onTipo = { vm.cambiarFiltroTipo(it) },
                especialidades = vm.especialidades,
                muestraEspecialidad = vm.muestraFiltroEspecialidad,
                seleccionEspecialidades = vm.seleccionEspecialidades,
                onEspecialidades = { vm.cambiarSeleccionEspecialidades(it) },
                verHistorial = vm.verHistorial, onVerHistorial = { vm.alternarHistorial() },
            )

            vm.mensaje?.let {
                Text(it, color = c.navy, fontSize = Sania.txt.pequeno,
                    modifier = Modifier.padding(horizontal = Sania.dim.lg, vertical = 4.dp))
            }

            // Se agendó una cita en OTRO día del que se mira: atajo para ir a verla.
            vm.citaAgendadaEn?.let { f ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 4.dp)
                        .clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.okBg)
                        .padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("✓ Agendada para el ${pe.saniape.app.data.staff.fechaLegibleCorta(f)}",
                        color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("Ver día →", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .clickable { vm.seleccionarDia(f) }.padding(horizontal = 10.dp, vertical = 8.dp))
                    Text("✕", color = c.textoSuave, fontSize = 13.sp,
                        modifier = Modifier.clickable { vm.cerrarAvisoCitaAgendada() }.padding(8.dp))
                }
            }

            // Al abrir el calendario (primer ítem) la lista sube para que se vea.
            val estadoLista = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(vm.calendarioAbierto) {
                if (vm.calendarioAbierto) estadoLista.scrollToItem(0)
            }
            // Lo que hace cada acción de la tarjeta: lo usan la tarjeta y la franja de la sala de espera.
            // Se arma en cada recomposición (lee el estado de ahora); las tarjetas reciben
            // [alAccionTarjeta], una instancia estable que lo llama: así no se recomponen todas.
            val alAccionTarjetaAhora: (CitaStaff, AccionTarjeta) -> Unit = { cita, accion ->
                when (accion) {
                    AccionTarjeta.Confirmar -> vm.ejecutar(AccionCita.Confirmar, cita)
                    AccionTarjeta.Completar ->
                        // La cita que EVALÚA pide el diagnóstico del profesional
                        // (también la Consulta de medicina general, que no tiene
                        // Evaluación aparte); antes solo "Evaluación" y la consulta
                        // médica se cerraba sin diagnóstico.
                        // El CONTROL de nutrición no: se cierra como consulta de
                        // seguimiento y ofrece "⚖️ Registrar medidas" (decidirCompletar).
                        vm.decidirCompletar(cita) { abreEvaluacion ->
                            if (pe.saniape.app.data.staff.abreVentanaAlCompletar(abreEvaluacion, cita.tipo)) completar = cita
                            else vm.ejecutar(AccionCita.Completar, cita)
                        }
                    AccionTarjeta.Cancelar -> confirmar = cita to AccionCita.Cancelar
                    AccionTarjeta.Revertir -> confirmar = cita to AccionCita.Revertir
                    AccionTarjeta.Editar -> editar = cita
                    AccionTarjeta.PasarEvaluacion -> pasarEval = cita
                    // La fecha y la hora de la regla única (sin red: +7 de siempre).
                    AccionTarjeta.Repetir -> scope.launch {
                        prefillEval = vm.propuestaParaRepetir(cita)?.let { pr ->
                            repetirDesde(cita).copy(fecha = pr.fecha, hora = pr.hora, terapeutaId = pr.terapeutaId ?: cita.terapeutaId)
                        } ?: repetirDesde(cita)
                    }
                    AccionTarjeta.Odontograma -> odontogramaCita = cita
                    // UN SOLO plan de tratamiento (20/11/2026, gemelo de la web): la hoja corta
                    // también con la evaluación sin completar. Psicología, dental y una cita de
                    // un tratamiento existente siguen en su formulario (tienen pasos propios).
                    AccionTarjeta.CrearTratamiento -> if (cita.estado != "Cancelada" && vm.flujoDe(cita).esCitaQueEvalua(cita.tipo) &&
                        !vm.esPsicologia(cita) && !vm.esDental(cita)) planEval = Triple(cita, null, cita.estado != "Completada")
                    else abrirTratamientoDeCita(cita, null)
                    AccionTarjeta.Llego -> vm.marcarLlegada(cita)
                    AccionTarjeta.Triaje -> triajeCita = cita
                    // 🦷 Visita dental con servicios por cobrar: se cobra todo junto (como la web).
                    AccionTarjeta.Cobrar -> if (vm.cobraVisita(cita)) cobroVisita = cita else cobrar = cita
                    // La consulta guiada, nativa (antes se abría en la web).
                    AccionTarjeta.Atender -> atendiendo = Atendiendo(cita.id)
                    AccionTarjeta.EvaluacionPsico -> evalPsico = cita to kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                    AccionTarjeta.AnularCobro -> anularCobroCita = cita
                    AccionTarjeta.PasarCobro -> pasarCobroCita = cita
                    // La sesión se paga en su tratamiento: el recibo es el de ESE pago.
                    AccionTarjeta.Comprobante -> if (cita.tipo == "Sesión") abrirComprobanteSesion(cita)
                        else comprobanteCita = cita
                    AccionTarjeta.PonerPrecio -> ponerPrecioCita = cita
                    AccionTarjeta.AbonarPaquete -> abonarPaqueteCita = cita
                    AccionTarjeta.Ampliar -> abrirFichaAccionTratamiento(cita, pe.saniape.app.data.staff.AccionTratamientoFicha.AMPLIAR)
                    AccionTarjeta.DarAlta -> darAltaDesdeAgenda(cita)
                    AccionTarjeta.Pedido -> vm.pedidosPorCita[cita.id]?.firstOrNull()?.let { abrirPedido(it) }
                        ?: run { pedidoEditar = cita to null }
                    // 📝 Ya tiene receta → verla/imprimirla; si no → darla, prellenada.
                    // Primero se confirma si ya tiene (aunque el indicador no haya
                    // cargado): si tiene, el aviso 🖨 Ver / reimprimir · Emitir otra.
                    AccionTarjeta.Receta -> vm.prefillReceta(cita)?.let { pf ->
                        if (!buscandoReceta) {
                            buscandoReceta = true
                            scope.launch {
                                try {
                                    pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.abrir(pf, yaTiene = vm.recetaVinculadaDe(cita))
                                } finally { buscandoReceta = false }
                            }
                        }
                    }
                    AccionTarjeta.Medidas -> abrirFichaNutricion(cita, "medidas", abrirFormulario = true)
                    AccionTarjeta.PlanAlimentario -> abrirFichaNutricion(cita, "plan", abrirFormulario = false)
                    AccionTarjeta.Embarazo -> abrirFichaEmbarazo(cita)
                    AccionTarjeta.AtenderDirecto, AccionTarjeta.Evolucion -> atencionDirectaId = cita.id
                    // 🚫 La falta del mismo día: el modal de siempre (motivo + reponer).
                    AccionTarjeta.NoVino -> noVino = cita
                    AccionTarjeta.CambiarEspecialidad -> cambiarEspecialidadCita = cita
                    // 📢 El televisor de la sala de espera: el servidor arma el nombre y el consultorio.
                    AccionTarjeta.LlamarPantalla -> vm.llamarEnPantalla(cita)
                    AccionTarjeta.DocInforme, AccionTarjeta.DocDescanso, AccionTarjeta.DocOrden, AccionTarjeta.DocConstancia ->
                        vm.documentosDe(cita, verHc)
                            .firstOrNull { pe.saniape.app.data.staff.accionDeDocumento(it.clave) == accion }
                            ?.let { docCita = cita to it }
                    AccionTarjeta.MapaAplicacion -> abrirFichaAplicaciones(cita)
                    AccionTarjeta.ServicioEnVisita -> servicioEnVisitaCita = cita
                }
            }
            val alAccionTarjetaVigente = androidx.compose.runtime.rememberUpdatedState(alAccionTarjetaAhora)
            val alAccionTarjeta: (CitaStaff, AccionTarjeta) -> Unit = remember {
                { cita, accion -> alAccionTarjetaVigente.value(cita, accion) }
            }
            // Una vez por recomposición (no por tarjeta): ¿«🔔 Llegó» sin sala médica va a la vista?
            val llegoVista = vm.llegoALaVista
            LazyColumn(
                Modifier.fillMaxSize(),
                state = estadoLista,
                contentPadding = PaddingValues(bottom = Sania.dim.xl),
            ) {
                // 📅 Calendario del mes (desplegado desde el encabezado del mes).
                if (!vm.modoLista && vm.calendarioAbierto) {
                    item(key = "calendario-mes") {
                        CalendarioMes(
                            mes = vm.mesVisible,
                            hoy = vm.hoy,
                            seleccionado = vm.fechaSel,
                            conteos = vm.conteosMes,
                            cargando = vm.cargandoMes,
                            error = vm.errorMes,
                            parcial = vm.mesParcial,
                            onElegir = { vm.elegirDiaDelCalendario(it) },
                            onAnterior = { vm.mesAnterior() },
                            onSiguiente = { vm.mesSiguiente() },
                            onReintentar = { vm.reintentarMes() },
                        )
                    }
                }
                // 📋 Resumen del día (07/12/2026, como la web): lo importante de HOY en una línea.
                val resumenHoy = vm.resumenDelDia { hora12(it) }
                if (resumenHoy.isNotEmpty()) item(key = "resumen-dia") {
                    pe.saniape.app.ui.clinica.agenda.componentes.ResumenDiaLinea(
                        items = resumenHoy,
                        activo = vm.filtroResumen,
                        onFiltrar = { vm.alternarFiltroResumen(it) },
                        onAusentes = { verHorarios = true },
                    )
                }
                // Avisos de la agenda en UNA fila de chips (03/12/2026, igual que la web):
                // pedidos, sin cobrar, derivaciones, sin cerrar, mañana y sin próxima cita.
                // El que se toca se abre a lo ancho debajo (uno a la vez).
                val avisoPedidos = if (ctx.puede("pagos")) vm.pedidos?.takeIf { it.disponible && it.pedidos.isNotEmpty() } else null
                val avisoSinCobrar = if (ctx.puede("pagos") && vm.fechaSel == vm.hoy && vm.busqueda.isBlank() && !vm.verHistorial)
                    pe.saniape.app.data.staff.atendidasSinCobrar(vm.citasVisibles, vm.hoy).first.takeIf { it.isNotEmpty() } else null
                val avisoBanners = vm.bannersVisibles
                val avisoSinProxima = vm.sinProxima?.takeIf { it.items.isNotEmpty() && vm.busqueda.isBlank() && ctx.puede("agendar") }
                val avisoEspera = espera?.takeIf { verEspera && vm.busqueda.isBlank() && (it.lista.isNotEmpty() || puedeEditarEspera) }
                val huecosEspera = avisoEspera?.let { d ->
                    val ahora = kotlinx.datetime.Clock.System.now().toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA)
                    pe.saniape.app.data.staff.ReglasListaEspera.huecosLiberados(d.canceladas, d.activas, d.lista, vm.hoy,
                        "${ahora.hour.toString().padStart(2, '0')}:${ahora.minute.toString().padStart(2, '0')}")
                } ?: emptyList()
                val hayAvisos = avisoPedidos != null || avisoSinCobrar != null || avisoSinProxima != null || avisoEspera != null ||
                    (avisoBanners != null && (avisoBanners.derivaciones.isNotEmpty() || avisoBanners.vencidas.isNotEmpty() || avisoBanners.manana.isNotEmpty()))
                if (hayAvisos) item(key = "avisos-agenda") {
                    var avisoAbierto by remember { mutableStateOf<String?>(null) }
                    val alternar: (String) -> Unit = { id -> avisoAbierto = if (avisoAbierto == id) null else id }
                    @Composable
                    fun avisos(soloChips: Boolean) {
                        val ver: (String) -> Boolean = { id -> if (soloChips) avisoAbierto != id else avisoAbierto == id }
                        avisoPedidos?.takeIf { ver("pedidos") }?.let { pp ->
                            pe.saniape.app.ui.clinica.pedidos.BannerPedidosPorCobrar(pp.pedidos, pp.total,
                                abierto = !soloChips, onAlternar = { alternar("pedidos") }) { pedidoCobrar = it }
                        }
                        avisoSinCobrar?.takeIf { ver("sin-cobrar") }?.let { sinCobrar ->
                            pe.saniape.app.ui.clinica.agenda.componentes.BannerSinCobrar(
                                filas = sinCobrar,
                                nombreTipo = { vm.flujoDe(it).nombreTipo(it.tipo) },
                                onCobrar = { cobrar = it },
                                onCerrarCaja = { cerrandoCaja = true }.takeIf {
                                    pe.saniape.app.data.staff.ofreceCerrarMiCaja(ctx.puede("pagos"), ctx.puede("finanzas"), ctx.can("finanzas"))
                                },
                                abierto = !soloChips, onAlternar = { alternar("sin-cobrar") },
                            )
                        }
                        avisoBanners?.let { b ->
                            BannersAgendaUI(
                                banners = b,
                                onVerCitaManana = { vm.seleccionarDia(it.fecha) },
                                // "✓ Sí vino" = el mismo cierre que "✓ Completar" (como la web): la
                                // cita que evalúa pide diagnóstico (dental: revisión previa), el
                                // control de nutrición no; la Sesión, su ventana. Antes la Consulta
                                // se cerraba directo, sin diagnóstico, también la primera.
                                decidiendoId = vm.decidiendoCita,
                                onCerrarVencida = { cita, vino ->
                                    if (vino) {
                                        vm.decidirCompletar(cita) { abreEvaluacion ->
                                            if (pe.saniape.app.data.staff.abreVentanaAlCompletar(abreEvaluacion, cita.tipo)) completar = cita
                                            else vm.ejecutar(AccionCita.Completar, cita)
                                        }
                                    } else noVino = cita   // confirma y registra "No asistió" (no cancela de un toque)
                                },
                                onReagendarVencida = { editar = it },   // abre el modal de fecha/hora
                                // Agendar la evaluación de la derivación: form pre-llenado con el
                                // paciente + tipo Evaluación + especialidad de destino. El profesional
                                // queda opcional (en rayos X puede no haber uno propio). Se marca
                                // procesada al GUARDAR la cita (si se cancela, sigue pendiente).
                                onAgendarDerivacion = { d ->
                                    derivacionPendiente = d.id
                                    prefillEval = PrefillCita(
                                        tipo = "Evaluación",
                                        pacienteId = d.pacienteId,
                                        pacienteNombre = d.pacienteNombre,
                                        // Como "+ Nueva": el día mirado si es futuro; si no, hoy.
                                        fecha = pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, pe.saniape.app.data.staff.hoyClinicaIso()),
                                        hora = pe.saniape.app.data.staff.horaInicialNuevaCita(
                                            pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, pe.saniape.app.data.staff.hoyClinicaIso()),
                                            pe.saniape.app.data.staff.hoyClinicaIso(), pe.saniape.app.ui.proximaHoraEnPunto()),
                                        terapeutaId = null,
                                        especialidadId = d.especialidadDestinoId,
                                    )
                                },
                                onMarcarDerivacion = { vm.marcarDerivacion(it.id) },
                                avisoAbierto = avisoAbierto,
                                soloChips = soloChips,
                                onAlternar = alternar,
                                onConfirmarManana = if (ctx.puede("agendar")) {
                                    { confirmarMananaIds = pe.saniape.app.data.staff.listaParaConfirmar(b.manana) }
                                } else null,
                            )
                        }
                        avisoEspera?.takeIf { ver("lista-espera") }?.let { d ->
                            pe.saniape.app.ui.clinica.agenda.componentes.AvisoListaEspera(
                                datos = d, huecos = huecosEspera,
                                terapeutas = esperaTerapeutas, servicios = esperaServicios,
                                clinicaNombre = ctx.clinicaNombre.ifBlank { "la clínica" },
                                puedeEditar = puedeEditarEspera,
                                abierto = !soloChips, onAlternar = { alternar("lista-espera") },
                                onAgendar = { a ->
                                    val hoyClin = pe.saniape.app.data.staff.hoyClinicaIso()
                                    val fecha = a.fecha ?: pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, hoyClin)
                                    esperaAgendando = a.entradaId
                                    prefillEval = PrefillCita(
                                        tipo = "Consulta",
                                        pacienteId = a.pacienteId, pacienteNombre = a.pacienteNombre,
                                        fecha = fecha,
                                        hora = a.hora ?: pe.saniape.app.data.staff.horaInicialNuevaCita(fecha, hoyClin, pe.saniape.app.ui.proximaHoraEnPunto()),
                                        terapeutaId = a.terapeutaId,
                                    )
                                },
                                onAnotar = { anotandoEspera = true },
                                onCambio = { recargaEspera++ },
                            )
                        }
                        avisoSinProxima?.takeIf { ver(AVISO_SIN_PROXIMA) }?.let { sp ->
                            BannerSinProximaCita(
                                datos = sp,
                                puedeQuitar = true,
                                onQuitar = { vm.quitarSinProxima(it) },
                                // «📅 Agendar»: la cita nueva prellenada como la cancelada o como
                                // la siguiente sesión del plan; la fecha la elige recepción.
                                onAgendar = { it ->
                                    val hoyClin = pe.saniape.app.data.staff.hoyClinicaIso()
                                    val fecha = pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, hoyClin)
                                    prefillEval = PrefillCita(
                                        tipo = pe.saniape.app.data.staff.tipoParaAgendar(it),
                                        pacienteId = it.pacienteId, pacienteNombre = it.pacienteNombre,
                                        fecha = fecha,
                                        hora = it.hora ?: pe.saniape.app.data.staff.horaInicialNuevaCita(fecha, hoyClin, pe.saniape.app.ui.proximaHoraEnPunto()),
                                        terapeutaId = it.terapeutaId,
                                        especialidadId = it.especialidadId,
                                        tratamientoId = it.tratamientoId,
                                        sedeId = it.sedeId,
                                    )
                                },
                                abierto = !soloChips,
                                onAlternar = { alternar(AVISO_SIN_PROXIMA) },
                            )
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = Sania.dim.sm / 2)) {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) { avisos(soloChips = true) }
                        if (avisoAbierto != null) {
                            Spacer(Modifier.height(8.dp))
                            avisos(soloChips = false)
                        }
                    }
                }

                // Aviso de citas sin profesional asignado (origen web sin terapeuta).
                if (vm.citasSinProfesional.isNotEmpty()) {
                    item {
                        BannerSinProfesional(
                            citas = vm.citasSinProfesional,
                            flujoDe = vm::flujoDe,
                            onAsignar = { editar = it },
                        )
                    }
                }

                // Aviso sutil al cambiar de día / refrescar: mantiene la lista visible
                // (no parpadea a spinner completo).
                if (vm.recargando) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(color = c.navy, strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Actualizando…", color = c.textoSuave, fontSize = Sania.txt.mini)
                        }
                    }
                }

                // 🪑 Sala de espera de HOY (todas las clínicas, 09/11/2026): quién espera
                // y quién sigue, por profesional, con el nombre del paciente. Solo con
                // sala médica o desde el primer «Llegó» del día (DALU: nada nuevo si nadie lo toca).
                if (vm.usaSalaHoy && !vm.cargando) {
                    item(key = "sala-espera") {
                        val deFila: (pe.saniape.app.data.staff.FilaSala) -> CitaStaff? = { f -> vm.citas.firstOrNull { it.id == f.citaId } }
                        pe.saniape.app.ui.clinica.agenda.componentes.FranjaSalaEspera(
                            grupos = vm.gruposSala(ahora),
                            zona = vm.zonaSala,
                            // También mientras «✓ Completar» decide si abre la evaluación (como la web).
                            moviendo = vm.moviendoSala + listOfNotNull(vm.decidiendoCita),
                            botonDe = { f, estado -> deFila(f)?.let { vm.botonFranja(it, estado) } },
                            menuDe = { f -> deFila(f)?.let { vm.menuFranja(it) } == true },
                            triajeDe = { f -> deFila(f)?.let { vm.triajeOpcionalFranja(it) } == true },
                            onBoton = { f, b ->
                                deFila(f)?.let { cita ->
                                    when (b) {
                                        // «▶ Pasar» solo existe sin sala médica (botonFilaSala lo garantiza).
                                        pe.saniape.app.data.staff.BotonFilaSala.PASAR -> vm.accionSala(cita, pe.saniape.app.data.staff.AccionSala.PASAR)
                                        // El MISMO cierre de la tarjeta (cobro, receta, evaluación…).
                                        pe.saniape.app.data.staff.BotonFilaSala.COMPLETAR -> alAccionTarjeta(cita, AccionTarjeta.Completar)
                                        pe.saniape.app.data.staff.BotonFilaSala.ATENDER,
                                        pe.saniape.app.data.staff.BotonFilaSala.CONTINUAR -> alAccionTarjeta(cita, AccionTarjeta.Atender)
                                        pe.saniape.app.data.staff.BotonFilaSala.ATENDER_DIRECTO -> alAccionTarjeta(cita, AccionTarjeta.AtenderDirecto)
                                        pe.saniape.app.data.staff.BotonFilaSala.TRIAJE -> alAccionTarjeta(cita, AccionTarjeta.Triaje)
                                    }
                                }
                            },
                            onAccionSala = { f, a -> deFila(f)?.let { vm.accionSala(it, a) } },
                        )
                    }
                }

                // Sala de espera (triaje o flujo médico): filtro rápido del día de hoy.
                // Sin sala de espera (DALU, RENOVA) no aparece.
                if (vm.mirandoHoy && !vm.cargando) {
                    item { ChipSalaEspera(vm.enEspera.size, vm.soloEspera) { vm.alternarSoloEspera() } }
                }

                when {
                    // Andamio con la forma de las tarjetas de cita: dice qué viene
                    // y evita el salto al llegar los datos.
                    vm.cargando -> item { CargandoLista(filas = 5) }
                    vm.citasVisibles.isEmpty() -> item {
                        Box(Modifier.fillMaxWidth().padding(Sania.dim.lg)) {
                            when {
                                vm.mirandoHoy && vm.soloEspera -> pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🪑", titulo = "Nadie en sala de espera ahora",
                                    // Con triaje, «🔔 Llegó» es el botón principal de la cita; sin él, va en ⋯ Más.
                                    subtitulo = if (vm.triajeOn) "Toca \"🔔 Marcar llegada\" en la cita cuando el ${LocalTerminologiaPaciente.current.paciente} llegue."
                                    else "Toca \"🔔 Marcar llegada\" (en ⋯ Más de la cita) cuando el ${LocalTerminologiaPaciente.current.paciente} llegue.",
                                )
                                vm.citas.isEmpty() && vm.verHistorial -> pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🗂", titulo = "Historial vacío",
                                    subtitulo = "Aún no hay citas registradas.",
                                )
                                vm.citas.isEmpty() -> pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🌤", titulo = "Sin citas este día",
                                    subtitulo = if (ctx.puede("agendar")) "Agenda la primera cita del día." else "No hay nada programado.",
                                    textoAccion = if (ctx.puede("agendar")) "+ Nueva cita" else null,
                                    onAccion = { creandoCita = true },
                                )
                                else -> pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🔍", titulo = "Sin resultados",
                                    subtitulo = "No hay citas con esos filtros.",
                                )
                            }
                        }
                    }
                    else -> items(vm.citasVisibles, key = { it.id }) { cita ->
                        // Separador: de acá para abajo, lo ya atendido del día.
                        if (cita.id == vm.primeraAtendidaId) {
                            val n = vm.citasVisibles.count { vm.citaYaAtendida(it) }
                            Text("✓ Ya atendidas ($n)", color = Sania.colors.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = Sania.dim.lg + 4.dp, end = Sania.dim.lg, top = Sania.dim.lg, bottom = Sania.dim.xs))
                        }
                        Box(Modifier.padding(horizontal = Sania.dim.lg, vertical = Sania.dim.sm / 2)) {
                            TarjetaCita(
                                cita = cita,
                                puedeVerCosto = ctx.puede("pagos"),
                                accionando = vm.accionando,
                                decidiendo = vm.decidiendoCita == cita.id,
                                onAccion = { accion -> alAccionTarjeta(cita, accion) },
                                onVerResumen = { resumenDeCita = cita; resumenPacienteId = it },
                                onAbrirDetalle = { detalleCita = cita },
                                conteoFranja = vm.conteosFranja[cita.id] ?: 1,
                                odontologia = vm.esDental(cita),
                                // Crear el plan desde la cita que EVALÚA (esCitaQueEvalua de la
                                // web), solo con permiso 'sesiones' — no 'agendar'.
                                crearTratamiento = ctx.puede("sesiones") && vm.flujoDe(cita).esCitaQueEvalua(cita.tipo),
                                flujo = vm.flujoDe(cita),
                                puedeCobrar = ctx.puede("pagos"),
                                estadoPago = vm.estadoPagoVisible(cita),
                                cobrarVisita = vm.cobraVisita(cita),
                                mediosPago = vm.mediosPago[cita.id],
                                anularCobro = vm.puedeAnularCobro(cita),
                                // 📝 Receta / indicaciones de la cita atendida (con el módulo y el permiso).
                                // El texto, por la especialidad de ESTA atención (odontología receta aunque la clínica dé indicaciones).
                                textoReceta = if (cita.estado == "Completada" && vm.recetaAplica(cita))
                                    pe.saniape.app.data.staff.textoDarReceta(ctx.modulosClinicos,
                                        pe.saniape.app.data.staff.especialidadDeCitaReceta(cita)) else null,
                                recetaVinculada = vm.recetasPorCita[cita.id]?.let {
                                    pe.saniape.app.data.staff.etiquetaRecetaVinculada(it)
                                },
                                // Solo cuando queda algo por hacer: un plan ya cerrado no ocupa la tarjeta.
                                chipPlan = vm.planesPorCita[cita.id]?.takeIf { it.pendiente },
                                onPlan = { cita.pacienteId?.let { abrirFichaPresupuestos(it) } },
                                faltaFirmar = vm.faltaFirmarPorCita[cita.id]?.let { pe.saniape.app.data.staff.textoFaltaFirmar(it) },
                                nutricion = vm.nutricionEnTarjeta(cita),
                                embarazo = vm.embarazoEnTarjeta(cita),
                                pedidos = vm.pedidosPorCita[cita.id],
                                textoPedido = if (vm.puedePedir && vm.pedidosDisponibles) {
                                    if (vm.pedidosPorCita.containsKey(cita.id)) (if (ctx.puede("pagos")) "🧾 Cobrar pedido" else "🧾 Ver pedido")
                                    else "🧾 Pedido para recepción"
                                } else null,
                                onPedido = { abrirPedido(it) },
                                // La última sesión del plan ya se atendió: ＋ Ampliar / ✓ Dar de alta
                                // (gemelo de accionesSesionTerminada de /citas web).
                                terminado = pe.saniape.app.data.staff.accionesSesionTerminada(
                                    tipo = cita.tipo, estado = cita.estado, tratamiento = cita.tratamientoParaTerminar,
                                    puedeSesiones = ctx.puede("sesiones"),
                                    pacienteInactivo = pe.saniape.app.data.staff.fichaInactiva(cita.pacienteEstado),
                                    esEvaluacionPsico = cita.procedimientoId != null && cita.procedimientoId in procsEvalPsico,
                                    numero = cita.numeroSesion,
                                ).takeIf { it.alguna },
                                // 💰 del paquete: en la sesión YA atendida con deuda; en las pendientes,
                                // solo si la clínica encendió abono_paquete_agenda (apagado por defecto).
                                abonarPaquete = pe.saniape.app.data.staff.paqueteCobrableEnAgenda(
                                    cita.tipo, cita.tratamientoId, cita.estado, cita.tratamientoModalidad, vm.estadosPago[cita.id],
                                    abonoEnPendientes = ctx.abonoPaqueteAgenda,
                                ),
                                // Gemelo de evalPsicoDe (/citas web): servicio de evaluación + Admin o
                                // quien atiende la cita. La base decide al abrir.
                                evaluacionPsico = cita.procedimientoId != null && cita.procedimientoId in procsEvalPsico &&
                                    pe.saniape.app.data.staff.puedeVerEvaluacionPsico(ctx.rol, ctx.miTerapeutaId, null, listOf(cita.terapeutaId)),
                                medica = vm.esMedicaGuiada(cita),
                                atencionDirecta = vm.atencionDirectaDe(cita),
                                botonEvolucion = pe.saniape.app.data.staff.botonEvolucionCita(
                                    vm.atencionDirectaDe(cita), vm.evolucionPorCita[cita.id],
                                ),
                                // 🚫 No vino el mismo día (hoy ya empezada o días anteriores; permiso 'citas').
                                noVino = vm.ofreceNoVinoEn(cita),
                                cambiarEspecialidad = vm.ofreceCambiarEspecialidadEn(cita),
                                // 📢 Llamar en la pantalla de la sala (hoy, en curso, con pantalla activa).
                                llamarPantalla = vm.ofreceLlamarEn(cita),
                                // 📄 Documentos y 💉 mapa de ESTA atención (con sus permisos).
                                documentos = vm.documentosDe(cita, verHc),
                                // ✓ El servicio de una vez hecho en esta evaluación/consulta (no dental).
                                servicioEnVisita = pe.saniape.app.data.staff.ofreceServicioEnVisita(
                                    tipo = cita.tipo, estado = cita.estado, fecha = cita.fecha, hoy = vm.hoy,
                                    dental = vm.esDental(cita), puedeSesiones = ctx.puede("sesiones"), soloLectura = false,
                                    pacienteInactivo = pe.saniape.app.data.staff.fichaInactiva(cita.pacienteEstado),
                                    hayServicios = pe.saniape.app.data.staff.hayServicioDeUnaVez(
                                        serviciosUnaVez, cita.especialidadId ?: cita.especialidadServicioId),
                                ),
                                // «🔔 Llegó» sin sala médica (todas las clínicas y planes): a «⋯ Más»,
                                // o a la vista con el plan con avisos / la sala en uso hoy.
                                llegoSimple = vm.ofreceLlegoSimple(cita),
                                llegoALaVista = llegoVista,
                                soloAtencion = ctx.soloAtencion,
                                sala = vm.etapaDe(cita)?.let { etapa ->
                                    // La misma llegada que la franja (atención + la de la cita).
                                    val a = vm.atencionSalaDe(cita)
                                    pe.saniape.app.ui.clinica.agenda.componentes.SalaTarjeta(
                                        etapa = etapa, atencion = a, triajeOn = vm.triajeEnCita(cita),
                                        medica = vm.esMedicaGuiada(cita),
                                        marcando = vm.marcandoLlegada == cita.id,
                                        minutos = if (pe.saniape.app.data.staff.enSalaDeEspera(etapa))
                                            pe.saniape.app.data.staff.minutosEsperando(a?.llegadaAt ?: a?.triajeAt, ahora) else null,
                                        // «🔔 Llegó» principal: por el triaje de la CLÍNICA, como la web.
                                        clinicaConTriaje = vm.triajeOn,
                                    )
                                },
                            )
                        }
                    }
                }

                // Paginación (solo en modo lista/historial).
                if (vm.modoLista && !vm.cargando && (vm.pagina > 0 || vm.hayMasPaginas)) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(Sania.dim.lg),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BotonPagina("← Anterior", habilitado = vm.pagina > 0) { vm.paginaAnterior() }
                            Text("Página ${vm.pagina + 1}", color = c.textoSuave, fontSize = Sania.txt.pequeno)
                            BotonPagina("Siguiente →", habilitado = vm.hayMasPaginas) { vm.paginaSiguiente() }
                        }
                    }
                }
            }
        }
    }

    // "▶ Atender": la consulta guiada a pantalla completa, ENCIMA de la agenda (no
    // con return como crear cita): así el resumen/ficha del paciente y el
    // odontograma que abre desde adentro se dibujan sobre ella con los mismos
    // modales de la agenda.
    atendiendo?.takeIf { verHc }?.let { a ->
        pe.saniape.app.tutoriales.PantallaTutorial("Consulta") { pe.saniape.app.ui.clinica.atencion.PantallaAtencion(
            ctx = ctx, citaId = a.citaId, apertura = a.apertura, acciones = acciones,
            onSalir = { atendiendo = null; vm.refrescar() },
            onVerFicha = { resumenPacienteId = it },
            onOdontograma = { id -> vm.citas.firstOrNull { it.id == id }?.let { odontogramaCita = it } },
        ) }
    }

    // ⚡ Atención directa: evolución + completar + cobro en UNA pantalla (o la
    // evolución de la ya atendida), encima de la agenda.
    atencionDirectaId?.takeIf { verHc }?.let { id ->
        pe.saniape.app.ui.clinica.agenda.modales.PantallaAtencionDirecta(
            ctx = ctx, citaId = id,
            onCerrar = { atencionDirectaId = null },
            onGuardado = { con -> vm.trasAtencionDirecta(id, con) },
            onSiguiente = { tipo, cId, servicioId ->
                val ci = vm.citas.firstOrNull { it.id == cId }
                when {
                    ci == null -> Unit
                    // Quien cobra arma el paquete aquí mismo (el mismo form de la ficha).
                    ctx.puede("pagos") -> {
                        tratCita = ci
                        tratPrefill = if (tipo == "evaluacion" && servicioId != null)
                            pe.saniape.app.data.staff.PrefillPlanPsico(procedimientoId = servicioId, terapeutaId = ci.terapeutaId, respetarModalidad = true)
                        else null
                        tratForm = true
                    }
                    // Con recepción: el pedido, con la indicación escrita.
                    else -> {
                        pedidoNotas = if (tipo == "evaluacion") "Indicado en la primera consulta: evaluación psicológica con informe."
                            else "Indicado en la primera consulta: terapia (sesiones)."
                        pedidoEditar = ci to null
                    }
                }
            },
        )
    }

    // 🧠 Evaluación psicológica de la cita (su tratamiento), a pantalla completa.
    evalPsico?.takeIf { verHc }?.let { (cita, apertura) ->
        // Por la CITA (GET ?citaId=): quien la atiende puede no ver el tratamiento.
        run {
            pe.saniape.app.tutoriales.PantallaTutorial("EvaluacionPsico") { pe.saniape.app.ui.clinica.psico.PantallaEvaluacionPsico(
                ctx = ctx, tratamientoId = null, citaId = cita.id, apertura = apertura, acciones = acciones,
                onSalir = { evalPsico = null; vm.refrescar() },
                onCrearTratamiento = if (ctx.puede("sesiones") && cita.pacienteId != null) { evId, prefill ->
                    evalPsico = null
                    planPsico = Triple(cita, evId, prefill)
                } else null,
            ) }
        }
    }
    planPsico?.let { (cita, evId, prefill) ->
        val pid = cita.pacienteId
        if (pid != null) {
            pe.saniape.app.ui.clinica.pacientes.ModalCrearTratamiento(
                pacienteId = pid,
                miTerapeutaId = ctx.profesionalFijo, terapeutaInicialId = ctx.miTerapeutaId,
                diagnosticoPrevio = prefill.diagnostico,
                prefillPlan = prefill,
                onCancelar = { planPsico = null },
                onArmarPresupuesto = if (ofrecePresupuesto) ({ citaOrigen ->
                    planPsico = null
                    abrirFichaPresupuesto(pid, citaOrigen ?: cita.id)
                }) else null,
                presupuestoBloqueado = !ctx.can("presupuestos"),
                onGuardar = { nuevo ->
                    planPsico = null
                    scope.launch {
                        ofertaPrimera = pe.saniape.app.ui.clinica.pacientes.crearTratamientoDelPlan(pid, nuevo, evId, cita.pacienteNombre).oferta
                        vm.refrescar()
                    }
                },
            )
        }
    }

    // ── Modales ──
    // ⏳ «＋ Anotar en lista de espera».
    if (anotandoEspera) {
        pe.saniape.app.ui.clinica.agenda.componentes.DialogoAnotarEspera(
            terapeutas = esperaTerapeutas, servicios = esperaServicios,
            onCerrar = { anotandoEspera = false },
            onGuardado = { anotandoEspera = false; recargaEspera++ },
        )
    }
    // "🩺 Triaje": solo las mediciones que toma la clínica. Se cierra al quedar
    // registrado (servidor o cola); el "no" del servidor se muestra adentro.
    triajeCita?.takeIf { verHc }?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.ModalTriaje(
            cita = cita,
            campos = vm.camposTriaje,
            flujoMedico = vm.esMedicaGuiada(cita),
            guardando = vm.guardandoTriaje,
            onCancelar = { triajeCita = null },
            onGuardar = { valores, motivo, onRechazo ->
                vm.guardarTriaje(cita, valores, motivo) { error ->
                    if (error == null) triajeCita = null else onRechazo(error)
                }
            },
        )
    }
    completar?.let { cita ->
        // Misma regla que ModalCompletar: la cita que evalúa pide diagnóstico.
        // El control de nutrición nunca llega aquí: vm.decidirCompletar lo cierra
        // directo como consulta de seguimiento.
        val flujoCita = vm.flujoDe(cita)
        val evalua = flujoCita.esCitaQueEvalua(cita.tipo)
        val pac = cita.pacienteId
        // SOLO la cita dental que evalúa: primero el odontograma. Se decide por
        // CITA: en una clínica con fisio y odontología, la evaluación de fisio
        // va directo al modal de siempre.
        // Sin 'historia_clinica' la evaluación dental no pasa por el odontograma: el modal de siempre.
        // La cita dental de TRATAMIENTO sin tratamiento previo («cita directa»: el
        // paso de una secuencia, la próxima visita de lo que continúa, o «viene a
        // una corona»): también se atiende con «🦷 Atender», sin revisión de boca.
        val dentalDirecta = pe.saniape.app.data.staff.esCitaDentalDirecta(cita.tipo, cita.tratamientoId, cita.sesionId, vm.esDental(cita))
        if (verHc && vm.esDental(cita) && (evalua || dentalDirecta) && pac != null && revisada?.citaId != cita.id) {
            // «Atender» (vino por algo concreto) o «Revisar toda la boca»: dos
            // pestañas de la misma ventana; las dos escriben el mismo odontograma.
            // Abre en «Atender» (05/12/2026): ningún odontólogo pasaba de la
            // revisión completa la primera vez (como la web).
            var puntual by remember(cita.id) { mutableStateOf(true) }
            if (puntual || dentalDirecta) {
                pe.saniape.app.ui.clinica.odontologia.DialogoAtencionPuntual(
                    pacienteId = pac,
                    pacienteNombre = cita.pacienteNombre,
                    citaId = cita.id,
                    mapaDental = ctx.mapaDental,
                    terapeutaId = profesionalEvaluacion(cita),
                    atendio = nombreProfesional(cita, profesionalEvaluacion(cita)),
                    // La nota de la cita directa dice a qué viene (y qué pieza entra elegida).
                    motivo = cita.notas.takeIf { dentalDirecta },
                    costoConsulta = cita.costo?.takeIf { it > 0 && cita.pagadaAt == null },
                    tipoCita = cita.tipo,
                    puedeCobrar = ctx.puede("pagos"),
                    onVolverARevision = if (dentalDirecta) null else ({ puntual = false }),
                    // El servidor ya completó la cita: solo refrescar la agenda.
                    onRegistrada = { vm.refrescar() },
                    onCerrar = { completar = null; revisada = null },
                    // Quedó algo «para otra cita»: Nueva cita con el paciente, el
                    // profesional y la especialidad de esta (como la web).
                    onAgendarProxima = if (!ctx.puede("agendar")) null else {
                        {
                            completar = null; revisada = null
                            val hoyClin = pe.saniape.app.data.staff.hoyClinicaIso()
                            val fecha = pe.saniape.app.data.staff.fechaParaNuevaCita(vm.fechaSel, hoyClin)
                            prefillEval = PrefillCita(
                                tipo = "Evaluación",
                                pacienteId = pac, pacienteNombre = cita.pacienteNombre,
                                fecha = fecha,
                                hora = pe.saniape.app.data.staff.horaInicialNuevaCita(fecha, hoyClin, pe.saniape.app.ui.proximaHoraEnPunto()),
                                terapeutaId = cita.terapeutaId,
                                especialidadId = cita.especialidadId,
                                sedeId = cita.sedeId,
                            )
                        }
                    },
                    // 📝 Receta o indicaciones de lo que se hizo (QA 06/12/2026, como la web).
                    // La ventana se cierra y se abre la receta (el host va debajo de los
                    // diálogos); lo que no se cobró queda por cobrar en el 💰 de la cita.
                    onReceta = vm.prefillReceta(cita, profesionalEvaluacion(cita))
                        ?.takeIf { vm.recetaAplica(cita, profesionalEvaluacion(cita)) }
                        ?.let { pf ->
                            {
                                completar = null; revisada = null
                                scope.launch {
                                    pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.abrir(pf, yaTiene = vm.recetaVinculadaDe(cita))
                                }
                            }
                        },
                )
            } else {
                // Un solo paso: la revisión completa la evaluación (ver
                // completarEvaluacionDental). La ventana de abajo solo si falta algo.
                pe.saniape.app.ui.clinica.odontologia.RevisionPrevia(
                puedeCrearTratamientos = ctx.puede("sesiones"),
                    pacienteId = pac,
                    pacienteNombre = cita.pacienteNombre,
                    citaId = cita.id,
                    mapaDental = ctx.mapaDental,
                    atendio = nombreProfesional(cita, profesionalEvaluacion(cita)),
                    guardando = completandoEval,
                    onCompletar = { diag, registro, decision ->
                        completarEvaluacionDental(cita, diag, registro, decision) { completar = null; revisada = null }
                    },
                    onCancelar = { if (!completandoEval) { completar = null; revisada = null } },
                    onAtencionPuntual = { puntual = true },
                )
            }
        } else {
            // La revisión dental ya resolvió el tratamiento: no ofrecer otro plan.
            val planResuelto = revisada?.takeIf { it.citaId == cita.id }?.tratamientoResuelto == true
            // Fisioterapia (M5): la evaluación estructurada de ESTA cita. Holder sin
            // estado: escribir en él no recompone la agenda. Nunca en una cita dental.
            val evalFisio = remember(cita.id) { pe.saniape.app.ui.clinica.fisio.RefBorradorFisio() }
            val conEvalFisio = verHc && evalua && vm.esFisio(cita) && !vm.esDental(cita) && cita.pacienteId != null
            // Cobro en el mismo cierre de una SESIÓN (como la ficha), solo con permiso de pagos.
            val metodoCobro = pe.saniape.app.ui.clinica.pacientes.rememberMetodoPagoInicial(cita.pacienteId)
            // Monto propuesto: lo que se debe de ESTA sesión (la regla del 💰 de la web:
            // paquete → su saldo; suelta → su costo sin pasar de la deuda). Antes salía
            // de `cita.costo`, que en las sesiones agendadas desde la app era 0.
            val estadoPagoCita = vm.estadosPago[cita.id]
            fun montoPropuesto(): String = pe.saniape.app.data.staff.textoPrecioCampo(
                pe.saniape.app.data.staff.montoPropuestoCierreSesion(
                    cita.costo, estadoPagoCita,
                    esPaquete = estadoPagoCita?.esPaquete == true || cita.tratamientoModalidad == "Paquete",
                ),
            )
            val cobro = remember(cita.id) {
                pe.saniape.app.ui.clinica.agenda.modales.CobroCierreAgenda(
                    montoInicial = montoPropuesto(),
                    metodo = metodoCobro,
                )
            }
            // El estado de pago llegó después de abrir: se propone, sin pisar lo que ya se tocó.
            androidx.compose.runtime.LaunchedEffect(cita.id, estadoPagoCita) {
                if (!cobro.cobrar && cobro.monto.isBlank()) cobro.monto = montoPropuesto()
                // Chips «Todo / 50 % / Saldo»: la sesión suelta (su costo) o el paquete (lo que debe).
                val paquete = estadoPagoCita?.esPaquete == true || cita.tratamientoModalidad == "Paquete"
                cobro.chipsTotal = if (paquete) null else cita.costo?.takeIf { it > 0 }
                cobro.chipsSaldo = estadoPagoCita?.deuda
            }
            // «💵 ¿Pagó la evaluación?» (T3): la cita que evalúa, con 'pagos', con precio y sin cobrar.
            val cobroEval = remember(cita.id) {
                pe.saniape.app.ui.clinica.agenda.modales.CobroCierreAgenda(
                    montoInicial = pe.saniape.app.data.staff.textoPrecioCampo(cita.costo), metodo = metodoCobro,
                )
            }
            val conCobroEval = evalua && cita.tipo != "Sesión" && ctx.puede("pagos") && cita.pagadaAt == null &&
                (cita.costo ?: 0.0) > 0 && vm.estadosPago[cita.id]?.estado != "pagado"
            // Tras completar, el cobro de cita de siempre (precio acordado si se negoció). Nunca frena.
            fun cobrarEvalTrasCompletar(): ((Boolean) -> Unit)? {
                val pago = (if (conCobroEval) cobroEval.pago() else null) ?: return null
                val acordado = pago.first.takeIf { kotlin.math.abs(it - (cita.costo ?: 0.0)) > 0.005 }
                return { ok ->
                    if (ok) vm.cobrar(cita, pago.second, "cobrar",
                        pe.saniape.app.data.staff.hoyEnIso(ctx.zonaDeSede(cita.sedeId)), costoAcordado = acordado)
                }
            }
            // Sin saldo (paquete pagado completo, o esta sesión suelta ya pagada: el
            // "¿Ya pagó?" del servidor dice "pagado") no se pregunta "¿pagó esta sesión?".
            val conCobro = !evalua && cita.tipo == "Sesión" && cita.tratamientoId != null && ctx.puede("pagos") &&
                vm.estadosPago[cita.id]?.estado != "pagado"
            // 📷 Fotos de la sesión: Sesión de un tratamiento + plan con fotos + clínica sin apagarlas.
            // Estética/capilar: la foto del cierre es la del «Después» (comparador); el resto, «Durante».
            val fotosSesion = remember(cita.id) {
                val esp = vm.especialidades.firstOrNull { it.id == (cita.especialidadId ?: cita.especialidadServicioId) }
                val (etiqueta, momento) = pe.saniape.app.data.staff.fotoCierreDeEspecialidad(esp?.rubro, esp?.nombre)
                pe.saniape.app.ui.clinica.pacientes.FotosSesionPendientes(etiqueta, momento)
            }
            val conFotos = verHc && !evalua && cita.tipo == "Sesión" && cita.tratamientoId != null && cita.pacienteId != null &&
                pe.saniape.app.ui.clinica.pacientes.recordarFotosActivas(ctx.can("fotosEvolutivas")) == true
            // Tras completar: subir las fotos ligadas a la sesión que quedó vinculada a la cita.
            // Sin señal (encolada) o sin completar: se avisa en vez de perderlas.
            fun alCompletarConFotos(): ((Boolean, Boolean) -> Unit)? {
                val fotos = if (conFotos) fotosSesion.copia() else emptyList()
                val pacId = cita.pacienteId
                val tratId = cita.tratamientoId
                if (fotos.isEmpty() || pacId == null || tratId == null) return null
                val visibles = fotosSesion.visiblePaciente
                return { ok, encolada ->
                    pe.saniape.app.ui.clinica.pacientes.fotosTrasCompletar(ok, encolada, pacId, tratId, fotos, visibles,
                        citaIdOffline = cita.id, momento = fotosSesion.momento) {
                        pe.saniape.app.data.staff.AgendaRepo.sesionDeCita(cita.id)?.first
                    }
                }
            }
            // 📋 Escalas marcadas en el cierre: se guardan tras completar, ligadas a la cita.
            val escalasCierre = remember(cita.id) { mutableStateOf<Map<String, List<Int?>>>(emptyMap()) }
            // 🩺 Signos vitales (opcional): el triaje de esta cita, si la clínica lo toma aquí.
            val vitalesCierre = pe.saniape.app.ui.clinica.fisio.recordarVitalesCierre(
                activo = verHc && vm.triajeEnCita(cita), citaId = cita.id, sesionId = null,
                pacienteId = cita.pacienteId, camposClinica = vm.camposTriaje,
            )
            fun alCompletar(): ((Boolean, Boolean) -> Unit)? {
                val fotos = alCompletarConFotos()
                val marcadas = escalasCierre.value
                val pacId = cita.pacienteId
                val vit = vitalesCierre?.takeIf { verHc && it.valores != null }
                val conEscalas = verHc && marcadas.isNotEmpty() && pacId != null
                if (!conEscalas && vit == null && !pe.saniape.app.ui.clinica.fisio.ConsumoCierre.activo) return fotos
                val espId = vm.especialidadDeCita(cita)
                return { ok, encolada ->
                    fotos?.invoke(ok, encolada)
                    if (conEscalas) pe.saniape.app.ui.clinica.escalas.escalasTrasCompletar(ok, encolada, pacId!!, cita.id, espId, marcadas)
                    pe.saniape.app.ui.clinica.fisio.vitalesTrasCompletar(ok, vit)
                    // 🧰 Lo usado del inventario (el servidor elige el consultorio de quien atendió).
                    pe.saniape.app.ui.clinica.fisio.consumoTrasCompletar(ok, cita.id, null)
                }
            }
            // 🏠 "¿Le dejas ejercicios de apoyo?" (como la web y la ficha): solo en una sesión
            // de fisio, con permiso de sesiones y con paciente al que abrirle la ficha.
            val dejarEjercicios = remember(cita.id) { mutableStateOf(false) }
            val ofreceEjercicios = verHc && vm.esFisio(cita) && ctx.puede("sesiones") && cita.pacienteId != null
            ModalCompletar(
                planDeCita = if (vm.ofrecePlanEnEvaluacion(cita)) (
                    (vm.planesPorCita[cita.id]?.takeIf { it.pendiente }?.let { "${it.texto} — ver o editar" }
                        ?: if (vm.planesPorCita[cita.id] != null) "🗺 Armar otro plan en la careta" else "🗺 Armar el plan en la careta")
                        to { planDeCita = cita }
                ) else null,
                fotosSesion = if (conFotos) fotosSesion else null,
                dejarEjercicios = if (ofreceEjercicios) dejarEjercicios else null,
                escalas = if (verHc && ctx.can("escalas") && cita.pacienteId != null) escalasCierre else null,
                vitales = vitalesCierre,
                cita = cita, especialidades = vm.especialidades, flujo = flujoCita,
                especialidadId = vm.especialidadDeCita(cita),
                esDental = verHc && vm.esDental(cita),
                esFisio = verHc && vm.esFisio(cita),
                bloqueEvaluacionFisio = if (conEvalFisio) { diag ->
                    pe.saniape.app.ui.clinica.fisio.EvaluacionFisioForm(
                        citaId = cita.id,
                        textoRegion = "$diag ${cita.procedimiento ?: ""}",
                        onCambio = { evalFisio.valor = it },
                    )
                } else null,
                cobro = if (conCobro) cobro else null,
                cobroEvaluacion = if (conCobroEval) cobroEval else null,
                estadoPago = vm.estadosPago[cita.id],
                onConfirmarFisio = { obs, piezas, mejorias, eva ->
                    completar = null
                    revisada = null
                    // Con "dejarle ejercicios": si se completó, a la ficha (pestaña 🏠) y sin el
                    // "¿Agendar la siguiente?", que se abriría encima. Si falla, no se navega.
                    val conEjercicios = ofreceEjercicios && dejarEjercicios.value
                    vm.ejecutar(AccionCita.Completar, cita, obs, piezas = piezas, mejorias = mejorias, eva = eva,
                        pago = if (conCobro) cobro.pago() else null,
                        ofrecerSiguienteSesion = !conEjercicios,
                        otraEntrega = conEjercicios,
                        alTerminar = if (conEjercicios) ({ ok -> if (ok) abrirFichaConEjercicios(cita) }) else null,
                        alCompletarSesion = alCompletar())
                },
                diagnosticoInicial = revisada?.takeIf { it.citaId == cita.id }?.diagnostico ?: "",
                onCancelar = { completar = null; revisada = null },
                onConfirmar = { obs, diag, espId, piezas ->
                    completar = null
                    revisada = null
                    vm.ejecutar(
                        AccionCita.Completar, cita, obs, diag, espId, piezas = piezas,
                        // Evaluación dental: foto fija del odontograma del día (como la web).
                        congelarOdontograma = verHc && vm.esDental(cita) && evalua,
                        evaluacionFisio = if (conEvalFisio) evalFisio.valor else null,
                        pago = if (conCobro) cobro.pago() else null,
                        ofrecerPlan = !planResuelto,
                        // Cerrada por la ventana de la evaluación: se ofrece el plan (no el control).
                        evaluada = evalua,
                        alTerminar = cobrarEvalTrasCompletar(),
                        alCompletarSesion = alCompletar(),
                    )
                },
                // Recepción completando una evaluación SIN profesional: se pide quién
                // atendió ANTES de enviar (el servidor la rechaza con SIN_PROFESIONAL).
                profesionales = if (evalua && pe.saniape.app.data.staff.pideProfesionalAlCompletar(
                        cita.tipo, cita.terapeutaId, ctx.miTerapeutaId)) vm.terapeutas.takeIf { it.isNotEmpty() } else null,
                onConfirmarConProfesional = { obs, diag, espId, piezas, terId ->
                    completar = null
                    revisada = null
                    vm.ejecutar(
                        AccionCita.Completar, cita, obs, diag, espId, piezas = piezas,
                        congelarOdontograma = verHc && vm.esDental(cita) && evalua,
                        terapeutaId = terId,
                        evaluacionFisio = if (conEvalFisio) evalFisio.valor else null,
                        // Lo mismo que onConfirmar: si algún día este camino cierra
                        // una sesión, el cobro y las fotos no se pueden perder
                        // (bug PodoBlack 2026-10-08, ver rutaCompletar).
                        pago = if (conCobro) cobro.pago() else null,
                        ofrecerPlan = !planResuelto,
                        // Cerrada por la ventana de la evaluación: se ofrece el plan (no el control).
                        evaluada = evalua,
                        alTerminar = cobrarEvalTrasCompletar(),
                        alCompletarSesion = alCompletar(),
                    )
                },
            )
        }
    }
    // Odontograma abierto desde una cita dental: lo que se marque
    // queda atado a esa atención.
    odontogramaCita?.takeIf { verHc && vm.esDental(it) }?.let { cita ->
        val pac = cita.pacienteId ?: return@let
        // La cita que EVALÚA y sigue abierta: desde aquí mismo se completa la
        // evaluación en un paso (29/09/2026, como la web). Solo a quien puede
        // completar citas (el permiso del endpoint y de esta agenda).
        val completable = vm.flujoDe(cita).esCitaQueEvalua(cita.tipo) &&
            (cita.estado == "Pendiente" || cita.estado == "Confirmada") && ctx.puede("citas")
        if (completable) {
            pe.saniape.app.ui.clinica.odontologia.RevisionPrevia(
                puedeCrearTratamientos = ctx.puede("sesiones"),
                pacienteId = pac,
                pacienteNombre = cita.pacienteNombre,
                citaId = cita.id,
                mapaDental = ctx.mapaDental,
                atendio = nombreProfesional(cita, profesionalEvaluacion(cita)),
                guardando = completandoEval,
                onCompletar = { diag, registro, decision ->
                    completarEvaluacionDental(cita, diag, registro, decision) { odontogramaCita = null }
                },
                // "Cerrar" solo cierra: lo marcado ya quedó guardado.
                onCancelar = { if (!completandoEval) odontogramaCita = null },
                titulo = "🦷 Odontograma",
                textoCancelar = "Cerrar",
            )
        } else run {
            pe.saniape.app.ui.clinica.pacientes.DialogoForm(
                titulo = "🦷 Odontograma",
                subtitulo = cita.pacienteNombre,
                textoAccion = "Listo",
                onCancelar = { odontogramaCita = null },
                onAccion = { odontogramaCita = null },
                textoCancelar = "Cerrar",
            ) {
                pe.saniape.app.ui.clinica.odontologia.OdontogramaVista(
                    pacienteId = pac, citaId = cita.id, mapaDental = ctx.mapaDental,
                    puedeCrearTratamientos = ctx.puede("sesiones"),
                    // Tras "Crear tratamiento(s)": agendar la primera cita (cierra el odontograma).
                    onOfrecerAgendar = { of -> odontogramaCita = null; ofertaPrimera = of.copy(pacienteNombre = cita.pacienteNombre) },
                )
            }
        }
    }
    confirmar?.let { (cita, accion) ->
        ConfirmacionAccion(
            cita = cita, accion = accion,
            onCancelar = { confirmar = null },
            onConfirmar = { confirmar = null; vm.ejecutar(accion, cita) },
            onCambiarFecha = { confirmar = null; editar = cita }.takeIf {
                accion == AccionCita.Cancelar && ctx.puede("citas") && (cita.estado == "Pendiente" || cita.estado == "Confirmada")
            },
        )
    }
    editar?.let { cita ->
        ModalEditarCita(
            cita = cita,
            flujo = vm.flujoDe(cita),
            // Reasignar profesional: solo quien gestiona la agenda de todos (igual que el filtro).
            profesionales = if (vm.puedeFiltrarPorPersonal && ctx.puede("citas")) vm.terapeutas else null,
            guardando = vm.accionando,
            onCancelar = { editar = null },
            // Solo se cierra si quedó registrado: "sin cupo" deja elegir otra hora ahí mismo.
            onGuardar = { fecha, hora, terId, motivo, duracion ->
                vm.reprogramar(cita, fecha, hora, terapeutaId = terId, motivo = motivo, duracion = duracion) { ok -> if (ok) editar = null }
            },
        )
    }
    // «✓ Se realizó en esta visita»: el servicio, el precio y el cobro en un guardado.
    servicioEnVisitaCita?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.DialogoServicioEnVisita(
            cita = cita, servicios = serviciosUnaVez,
            moneda = pe.saniape.app.data.staff.monedaDeFila(cita.sedeId),
            nombreCita = vm.flujoDe(cita).nombreTipo(cita.tipo),
            puedeCobrar = ctx.puede("pagos"), verClinico = verHc,
            onCerrar = { servicioEnVisitaCita = null; servicioEnVisitaDesdePlan = null },
            onRegistrado = { vm.refrescar() },
            servicioInicialId = servicioEnVisitaDesdePlan,
            consultaResuelta = servicioEnVisitaDesdePlan != null,
        )
    }
    // "✗ No vino": confirmar la falta (con motivo) o reponerla en otra fecha.
    noVino?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.ModalNoAsistio(
            cita = cita, flujo = vm.flujoDe(cita), guardando = vm.accionando,
            onCancelar = { noVino = null },
            onMarcar = { motivo -> vm.noAsistio(cita, motivo) { ok -> if (ok) noVino = null } },
            onReponer = { noVino = null; editar = cita },
        )
    }
    // 📄 Informe / descanso / constancia del ⋯: el formulario de la ficha, prellenado
    // con la atención de ESA cita; emitido → la hoja para imprimir (como la web).
    docCita?.takeIf { verHc }?.let { (cita, doc) ->
        pe.saniape.app.ui.clinica.atencion.DialogoInformeMedico(
            ctx = ctx,
            tipoInicial = doc.tipo ?: pe.saniape.app.data.staff.DOC_INFORME,
            pacienteId = cita.pacienteId.orEmpty(),
            pacienteNombre = cita.pacienteNombre.orEmpty(),
            prefill = null,
            hoy = pe.saniape.app.data.staff.hoyEnIso(ctx.zonaDeSede(cita.sedeId)),
            zonaAhora = ctx.zonaDeSede(cita.sedeId),
            onCancelar = { docCita = null },
            desdeFicha = true,
            citaOrigenId = cita.id,
            tituloInicial = doc.titulo,
            psico = doc.psico,
            onEmitido = { id, numero ->
                docCita = null
                if (id.isNotBlank()) scope.launch {
                    pe.saniape.app.data.staff.AtencionRepo.htmlImprimible("informe", id)?.let { acciones.abrirHtml(it, numero) }
                        ?: pe.saniape.app.ui.Toaster.error("Se emitió, pero no se pudo abrir la impresión. Reimprímelo desde la ficha.")
                }
            },
        )
    }
    // Cobro que no entró tras completar la sesión: reintentar SOLO el cobro.
    vm.cobroFallido?.let { cf ->
        pe.saniape.app.ui.clinica.pacientes.DialogoCobroFallido(
            numeroSesion = cf.numero, monto = cf.monto, metodo = cf.metodo, motivo = cf.motivo,
            reintentando = vm.reintentandoCobro,
            onReintentar = { vm.reintentarCobro() },
            onCerrar = { vm.cerrarCobroFallido() },
        )
    }
    // «📅 Agendar próxima» tras cerrar una atención (después del cobro fallido, si lo
    // hubo): UN toque con la propuesta de la regla única, u «Otra fecha» prellenada.
    vm.ofrecerSiguiente?.takeIf { vm.cobroFallido == null }?.let { os ->
        val p = os.propuesta
        val otraFecha = {
            vm.cerrarOfertaSiguiente()
            prefillEval = PrefillCita(
                tipo = p.cita.tipo,
                pacienteId = p.cita.pacienteId, pacienteNombre = os.cita.pacienteNombre ?: p.pacienteNombre,
                fecha = p.fecha, hora = p.hora,
                terapeutaId = p.terapeutaId,
                especialidadId = p.cita.especialidadId ?: os.cita.especialidadId,
                tratamientoId = p.cita.tratamientoId,
            )
        }
        pe.saniape.app.ui.clinica.agenda.modales.DialogoProximaCita(
            pacienteNombre = os.cita.pacienteNombre ?: p.pacienteNombre,
            propuesta = p,
            agendando = vm.agendandoProxima,
            onAgendar = { vm.agendarProxima(os) { error -> pe.saniape.app.ui.Toaster.error(error) } },
            onOtraFecha = otraFecha,
            onCerrar = { vm.cerrarOfertaSiguiente() },
        )
    }
    // Estética: el tratamiento terminó con esta atención → «📅 ¿Agendar su control?» (15 días).
    vm.ofrecerControl?.takeIf { vm.cobroFallido == null && vm.ofrecerSiguiente == null }?.let { cc ->
        val dias = pe.saniape.app.data.staff.DIAS_CONTROL_TRAS_CIERRE
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.cerrarOfertaControl() },
            title = { androidx.compose.material3.Text("📅 ¿Agendar su control?", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
            text = {
                androidx.compose.material3.Text(
                    "${cc.pacienteNombre ?: "El paciente"} terminó su tratamiento. Puedes dejarle el control en $dias días; la fecha se puede cambiar.")
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    vm.cerrarOfertaControl()
                    val hoyCtl = pe.saniape.app.data.staff.hoyClinicaIso()
                    val fechaCtl = pe.saniape.app.data.staff.sumarDiasIso(hoyCtl, dias)
                    prefillEval = PrefillCita(
                        tipo = pe.saniape.app.ui.clinica.podologia.tipoEntradaFlujo(ctx.flujo.usaConsulta, ctx.flujo.usaEvaluacion),
                        pacienteId = cc.pacienteId, pacienteNombre = cc.pacienteNombre,
                        fecha = fechaCtl, hora = cc.hora.takeIf { it.isNotBlank() } ?: "09:00",
                        terapeutaId = cc.terapeutaId,
                        especialidadId = cc.especialidadId ?: cc.especialidadServicioId,
                    )
                }) { androidx.compose.material3.Text("Agendar en $dias días") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { vm.cerrarOfertaControl() }) { androidx.compose.material3.Text("Ahora no") }
            },
        )
    }
    // El servidor pidió quién atendió (SIN_PROFESIONAL): selector y reintento, sin cola.
    vm.pedirProfesional?.let { pedido ->
        pe.saniape.app.ui.clinica.agenda.modales.ModalElegirProfesional(
            cita = pedido.cita,
            profesionales = vm.terapeutas,
            onCancelar = { vm.cerrarPedidoProfesional() },
            onElegir = { vm.completarConProfesional(it) },
        )
    }
    pedidoEditar?.let { (cita, pedido) ->
        pe.saniape.app.ui.clinica.pedidos.DialogoPedidoRecepcion(
            citaId = cita?.id, pacienteId = null, pacienteNombre = cita?.pacienteNombre, pedido = pedido,
            onCerrar = { pedidoEditar = null; pedidoNotas = null; vm.recargarPedidos() },
            onGuardado = { pedidoEditar = null; pedidoNotas = null; vm.recargarPedidos() },
            notasIniciales = pedidoNotas,
        )
    }
    pedidoCobrar?.let { p ->
        androidx.compose.runtime.key(p.id) {
            pe.saniape.app.ui.clinica.pedidos.DialogoCobrarPedido(
                pedidoInicial = p,
                onCerrar = { pedidoCobrar = null; vm.recargarPedidos() },
                onEditar = { x -> pedidoCobrar = null; pedidoEditar = null to x },
                onCobrado = { conCita -> pedidoCobrar = null; vm.recargarPedidos(); if (conCita) vm.refrescar() },
                puedeCrearTratamiento = ctx.puede("sesiones") || ctx.puede("citas") || ctx.puede("agendar"),
            )
        }
    }
    abonarPaqueteCita?.let { cita ->
        DialogoAbonarPaquete(
            cita = cita,
            deuda = vm.estadosPago[cita.id]?.deuda ?: 0.0,
            guardando = vm.accionando,
            onCancelar = { if (!vm.accionando) abonarPaqueteCita = null },
            onConfirmar = { monto, metodo -> vm.abonarPaquete(cita, monto, metodo) { ok -> if (ok) abonarPaqueteCita = null } },
        )
    }
    cambiarEspecialidadCita?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.DialogoCambiarEspecialidad(
            cita = cita,
            especialidades = vm.especialidades,
            actualId = cita.especialidadId ?: cita.especialidadServicioId,
            especialidadesDelProfesional = vm.especialidadesDeProfesional(cita.terapeutaId),
            guardando = vm.accionando,
            onCancelar = { if (!vm.accionando) cambiarEspecialidadCita = null },
            onGuardar = { espId -> vm.cambiarEspecialidad(cita, espId) { ok -> if (ok) cambiarEspecialidadCita = null } },
        )
    }
    ponerPrecioCita?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.DialogoPonerPrecio(
            cita = cita,
            guardando = vm.accionando,
            onCancelar = { if (!vm.accionando) ponerPrecioCita = null },
            onGuardar = { monto -> vm.ponerPrecio(cita, monto) { ok -> if (ok) ponerPrecioCita = null } },
        )
    }
    pasarCobroCita?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.DialogoPasarCobro(
            cita = cita,
            guardando = vm.accionando,
            onCancelar = { pasarCobroCita = null },
            onConfirmar = { tratId, nombre -> vm.pasarCobroATratamiento(cita, tratId, nombre) { ok -> if (ok) pasarCobroCita = null } },
        )
    }
    anularCobroCita?.let { cita ->
        val medios = vm.mediosPago[cita.id]
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!vm.accionando) anularCobroCita = null },
            title = { Text("↩ ¿Revertir este cobro?", fontWeight = FontWeight.Bold) },
            text = {
                val soloAdelanto = cita.pagadaAt == null && cita.abonado > 0
                val monto = if (soloAdelanto) cita.abonado else cita.costo ?: 0.0
                Text(
                    "${cita.pacienteNombre ?: "El ${LocalTerminologiaPaciente.current.paciente}"} " +
                        (if (soloAdelanto) "dejó un adelanto de " else "pagó ") +
                        pe.saniape.app.ui.clinica.agenda.modales.textoSoles(monto, pe.saniape.app.data.staff.monedaDeFila(cita.sedeId)) +
                        (medios?.let { " con $it" } ?: "") + ". Se borra de la caja lo cobrado y la cita vuelve a " +
                        "\"por cobrar\". La atención, el diagnóstico y el historial no cambian.",
                    color = c.textoSuave, fontSize = 13.sp,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = !vm.accionando,
                    onClick = { vm.anularCobro(cita) { anularCobroCita = null } },
                ) { Text(if (vm.accionando) "Revirtiendo…" else "Sí, revertir cobro", color = c.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(enabled = !vm.accionando, onClick = { anularCobroCita = null }) {
                    Text("No, dejarlo", color = c.textoSuave)
                }
            },
            containerColor = c.superficie,
        )
    }
    // 💰 SALDO PENDIENTE AL LLEGAR (04/12/2026, gemelo de la web): cuánto debe y,
    // si la agenda deja cobrar esa cita, el mismo 💰 de la tarjeta. Nunca bloquea.
    vm.deudaAlLlegar?.let { (cita, aviso) ->
        val via = pe.saniape.app.data.staff.cobroAlLlegar(
            cita.tipo, cita.costo, cita.pagadaAt, cita.estado,
            paqueteCobrable = pe.saniape.app.data.staff.paqueteCobrableEnAgenda(
                cita.tipo, cita.tratamientoId, cita.estado, cita.tratamientoModalidad, vm.estadosPago[cita.id],
                abonoEnPendientes = ctx.abonoPaqueteAgenda,
            ),
        )
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.cerrarDeudaAlLlegar() },
            title = { Text("💰 ${aviso.titulo}", fontWeight = FontWeight.Bold) },
            text = { Text(aviso.descripcion, color = c.textoSuave, fontSize = 13.sp) },
            confirmButton = {
                if (via != pe.saniape.app.data.staff.CobroAlLlegar.NINGUNO) {
                    androidx.compose.material3.TextButton(onClick = {
                        vm.cerrarDeudaAlLlegar()
                        if (via == pe.saniape.app.data.staff.CobroAlLlegar.CITA) cobrar = cita else abonarPaqueteCita = cita
                    }) { Text("💰 Cobrar", color = c.teal, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { vm.cerrarDeudaAlLlegar() }) {
                    Text(if (via == pe.saniape.app.data.staff.CobroAlLlegar.NINGUNO) "Entendido" else "Después", color = c.textoSuave)
                }
            },
            containerColor = c.superficie,
        )
    }
    altaAgenda?.let { cita ->
        val rechazo = altaAgendaRechazo
        val conDeuda = rechazo?.codigo != null
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!dandoAltaAgenda) altaAgenda = null },
            title = {
                Text(
                    if (rechazo != null) "No se pudo dar de alta"
                    else "¿Dar de alta${cita.pacienteNombre?.let { " a $it" } ?: ""}?",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    rechazo?.error?.ifBlank { null } ?: if (rechazo != null) "No se pudo dar de alta."
                    else "Se cierra el tratamiento. El historial se conserva.",
                    color = if (rechazo != null) c.error else c.textoSuave, fontSize = 13.sp,
                )
            },
            confirmButton = {
                if (conDeuda) {
                    // Con saldo: a la ficha, que muestra cuánto falta y deja registrar el pago.
                    androidx.compose.material3.TextButton(onClick = {
                        altaAgenda = null
                        abrirFichaAccionTratamiento(cita, pe.saniape.app.data.staff.AccionTratamientoFicha.ALTA)
                    }) { Text("💵 Cobrar", color = c.teal, fontWeight = FontWeight.Bold) }
                } else if (rechazo == null) {
                    androidx.compose.material3.TextButton(
                        enabled = !dandoAltaAgenda,
                        onClick = {
                            val tid = cita.tratamientoId ?: return@TextButton
                            dandoAltaAgenda = true
                            scope.launch {
                                val r = PacientesRepo.darDeAltaDetalle(tid)
                                dandoAltaAgenda = false
                                if (r.registrada) {
                                    altaAgenda = null
                                    if (!r.encolada) pe.saniape.app.ui.Toaster.exito(
                                        cita.pacienteNombre?.let { "$it: tratamiento dado de alta" } ?: "Tratamiento dado de alta"
                                    )
                                    vm.refrescar()
                                } else {
                                    altaAgendaRechazo = r.rechazo
                                        ?: pe.saniape.app.data.offline.RechazoServidor("No se pudo dar de alta")
                                }
                            }
                        },
                    ) { Text(if (dandoAltaAgenda) "Dando de alta…" else "Dar de alta", color = c.teal, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(enabled = !dandoAltaAgenda, onClick = { altaAgenda = null }) {
                    Text(if (rechazo != null) "Cerrar" else "Cancelar", color = c.textoSuave)
                }
            },
            containerColor = c.superficie,
        )
    }
    cobroVisita?.let { cita ->
        val pac = cita.pacienteId
        if (pac == null) cobroVisita = null
        else pe.saniape.app.ui.clinica.odontologia.DialogoCobroVisita(
            citaId = cita.id,
            pacienteId = pac,
            pacienteNombre = cita.pacienteNombre,
            total = vm.estadoPagoVisible(cita)?.deuda ?: 0.0,
            onCerrar = { cobroVisita = null },
            onCobrado = { vm.refrescar() },
        )
    }
    cobrar?.let { cita ->
        // Vuelto con otro medio: el modal lo deja aquí justo antes de confirmar.
        val vueltoCobro = remember(cita.id) { mutableStateOf<pe.saniape.app.data.staff.VueltoCobro?>(null) }
        ModalCobrarCita(
            cita = cita,
            onCancelar = { cobrar = null },
            onVuelto = { vueltoCobro.value = it },
            onConfirmar = { metodo, modo, fecha, pagos, acordado, adelanto ->
                vm.cobrar(cita, metodo, modo, fecha, pagos, costoAcordado = acordado, adelanto = adelanto, vuelto = vueltoCobro.value) { ok -> if (ok) cobrar = null }
            },
            guardando = vm.accionando,
            nombreTipo = vm.flujoDe(cita).nombreTipo(cita.tipo),
        )
    }
    pasarEval?.let { cita ->
        ModalPasarEvaluacion(
            cita = cita,
            onCancelar = { pasarEval = null },
            onElegir = { fecha, hora ->
                // Igual que la web: abre el formulario de Evaluación pre-llenado.
                // Al guardar se completa la consulta origen (citaOrigenId) y se crea la cita.
                prefillEval = PrefillCita(
                    tipo = "Evaluación",
                    pacienteId = cita.pacienteId,
                    pacienteNombre = cita.pacienteNombre,
                    fecha = fecha, hora = hora,
                    terapeutaId = cita.terapeutaId,
                    citaOrigenId = cita.id,
                )
                pasarEval = null
            },
        )
    }

    // Detalle de la cita (tocar la tarjeta): las observaciones (dirección del
    // domicilio con Maps) y, para quien atiende, diagnóstico y notas de la sesión.
    comprobanteCita?.let { cita ->
        pe.saniape.app.ui.clinica.comprobante.DialogoComprobante("cita", cita.id) { comprobanteCita = null }
    }
    comprobantePagoId?.let { pagoId ->
        pe.saniape.app.ui.clinica.comprobante.DialogoComprobante("pago", pagoId) { comprobantePagoId = null }
    }
    detalleCita?.let { cita ->
        pe.saniape.app.ui.clinica.agenda.modales.DetalleCitaSheet(
            cita = cita,
            flujo = vm.flujoDe(cita),
            puedeVerCosto = ctx.puede("pagos"),
            verClinico = pe.saniape.app.data.staff.veClinicoEnDetalleCita(ctx.puede("sesiones"), verHc),
            onCerrar = { detalleCita = null },
            onVerResumen = { pid -> detalleCita = null; resumenDeCita = cita; resumenPacienteId = pid },
            // Como la web: permiso `citas`. La app no recibe el flag de solo
            // lectura (soporte): el servidor lo corta con 403 SOLO_LECTURA.
            puedeEditarNotas = pe.saniape.app.data.staff.puedeEditarObservaciones(ctx.puede("citas")),
            // Tras guardar, la agenda se recarga (tarjetas y banners al día).
            onNotasGuardadas = { vm.refrescar() },
            puedeEditarVideollamada = ctx.puede("citas") || ctx.puede("agendar") || ctx.puede("sesiones"),
            onVideollamadaCambiada = { vm.refrescar() },
            avisaConsentimiento = true,
            atencionDirecta = when (vm.atencionDirectaDe(cita)) {
                pe.saniape.app.data.staff.OfertaAtencionDirecta.ATENDER -> "▶ Atender" to false
                pe.saniape.app.data.staff.OfertaAtencionDirecta.EVOLUCION -> pe.saniape.app.data.staff.botonEvolucionCita(
                    pe.saniape.app.data.staff.OfertaAtencionDirecta.EVOLUCION, vm.evolucionPorCita[cita.id],
                )?.let { it.texto to it.resaltado }
                null -> null
            }?.takeIf { verHc },
            onAtencionDirecta = { detalleCita = null; atencionDirectaId = cita.id },
        )
    }

    /**
     * Abre la ficha del paciente. Si no se puede (no existe, sin permiso, sin señal)
     * no se queda en silencio: vuelve al detalle de la cita de la que venía, o avisa.
     * Antes un null (o un fallo de red) dejaba la pantalla «sin hacer nada».
     */
    fun abrirFichaDesdeResumen(pid: String) {
        val origen = resumenDeCita
        resumenDeCita = null
        cargandoFicha = true
        // En el scope de la pantalla: el efecto que lo pide sale de la composición al soltar el id.
        scope.launch {
            val pac = try { PacientesRepo.porId(pid) }
                catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
                catch (_: Exception) { null }
            cargandoFicha = false
            if (pac != null) fichaPaciente = pac
            else {
                pe.saniape.app.ui.Toaster.error(pe.saniape.app.data.staff.AVISO_FICHA_NO_DISPONIBLE)
                if (origen != null) detalleCita = origen
            }
        }
    }
    // Popup de resumen clínico (tocar el nombre en una tarjeta). "Ver ficha" carga el
    // paciente por id y abre la ficha completa como overlay (misma pantalla que la web).
    // Sin 'historia_clinica' el resumen clínico no se muestra (el servidor lo niega):
    // tocar el nombre lleva directo a la ficha, que ya oculta lo clínico.
    resumenPacienteId?.takeIf { !verHc }?.let { pid ->
        LaunchedEffect(pid) {
            resumenPacienteId = null
            abrirFichaDesdeResumen(pid)
        }
    }
    resumenPacienteId?.takeIf { verHc }?.let { pid ->
        ResumenClinicoSheet(
            pacienteId = pid,
            // «🗒 La última vez» en la especialidad de la cita tocada (sin contarla a ella).
            especialidadId = resumenDeCita?.especialidadId ?: resumenDeCita?.especialidadServicioId,
            citaId = resumenDeCita?.id,
            onCerrar = { resumenPacienteId = null; resumenDeCita = null },
            onVerFicha = {
                resumenPacienteId = null
                abrirFichaDesdeResumen(pid)
            },
        )
    }

    // La cita pedida (aviso de cita nueva, Inicio): cuando el día cargue, se abre su
    // detalle; si no vino en la lista (filtro de profesional, equipo, otra sede, se
    // movió de día), se lee por id; si tampoco, un aviso claro — nunca «nada».
    LaunchedEffect(citaPedida, vm.diaCargado, vm.citas) {
        val p = citaPedida ?: return@LaunchedEffect
        when (val paso = pe.saniape.app.data.staff.resolverCitaPedida(p, vm.diaCargado, vm.citas)) {
            pe.saniape.app.data.staff.PasoCitaPedida.Esperar -> Unit
            is pe.saniape.app.data.staff.PasoCitaPedida.Abrir -> { citaPedida = null; detalleCita = paso.cita }
            pe.saniape.app.data.staff.PasoCitaPedida.BuscarPorId -> {
                citaPedida = null
                cargandoFicha = true
                // En el scope de la pantalla: soltar citaPedida reinicia este efecto.
                scope.launch {
                    val leida = try {
                        val cita = pe.saniape.app.data.staff.AgendaRepo.citaPorId(p.id)
                        val equipo = if (pe.saniape.app.data.staff.hayQueLeerEquipo(cita, ctx.profesionalFijo))
                            pe.saniape.app.data.staff.AgendaRepo.equipoDeCita(p.id) else emptyList()
                        pe.saniape.app.data.staff.destinoCitaLeida(cita, ctx.profesionalFijo, equipo)
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
                    catch (_: Exception) {
                        pe.saniape.app.data.staff.DestinoCitaLeida.Avisar(pe.saniape.app.data.staff.AVISO_CITA_SIN_CONEXION)
                    }
                    cargandoFicha = false
                    when (leida) {
                        is pe.saniape.app.data.staff.DestinoCitaLeida.Abrir -> {
                            // El aviso no traía la fecha: la agenda se pone en el día de la cita.
                            if (p.fecha == null && leida.cita.fecha != vm.fechaSel) vm.seleccionarDia(leida.cita.fecha)
                            detalleCita = leida.cita
                        }
                        is pe.saniape.app.data.staff.DestinoCitaLeida.Avisar -> pe.saniape.app.ui.Toaster.info(leida.mensaje)
                    }
                }
            }
        }
    }
    if (cargandoFicha) {
        Box(Modifier.fillMaxSize().background(c.fondo.copy(alpha = 0.6f)), Alignment.Center) {
            CircularProgressIndicator(color = c.navy)
        }
    }
    // Ya tiene tratamientos abiertos: se listan antes de crear otro.
    val pacTrat = tratPac
    if (tratCita != null && !tratForm && pacTrat != null) {
        val espCitaTrat = tratCita?.let { it.especialidadId ?: it.especialidadServicioId }
        val activos = pacTrat.tratamientos.filter { it.estado == "Activo" && pe.saniape.app.data.staff.esDeLaEspecialidad(it.especialidadId, espCitaTrat) }
        if (activos.isNotEmpty()) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { cerrarTratamiento() },
                title = { Text("Tratamiento del ${LocalTerminologiaPaciente.current.paciente}", fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text(
                            pacTrat.nombre + " ya tiene " +
                                (if (activos.size == 1) "un tratamiento abierto" else "${activos.size} tratamientos abiertos") + ":",
                            color = c.textoSuave, fontSize = 13.sp,
                        )
                        Spacer(Modifier.size(8.dp))
                        activos.forEach { t ->
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.chipBg)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(t.procedimiento ?: "Tratamiento", color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                if (t.totalSesiones > 0 && !t.esConsulta) {
                                    Text("${t.sesionesCompletadas} de ${t.totalSesiones} sesiones", color = c.textoSuave, fontSize = 11.sp)
                                }
                                // Ya tiene su cita en la agenda: se ve antes de crear otro plan
                                // o de ir a la ficha a agendar de nuevo (como la web).
                                tratProximas[t.id]?.let { prox ->
                                    Text(
                                        pe.saniape.app.data.staff.textoCitaAgendada(t.modalidad, t.totalSesiones, t.esConsulta, prox),
                                        color = c.ok, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { tratForm = true }) {
                        Text("+ Crear otro", color = c.navy, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { fichaPaciente = pacTrat; cerrarTratamiento() }) {
                        Text("Ver ficha", color = c.textoSuave)
                    }
                },
                containerColor = c.superficie,
            )
        }
    }
    // El MISMO form de la ficha, con la cita como origen y su profesional puesto.
    val citaTrat = tratCita
    val pidTrat = citaTrat?.pacienteId
    if (citaTrat != null && pidTrat != null && tratForm) {
        pe.saniape.app.ui.clinica.pacientes.ModalCrearTratamiento(
            pacienteId = pidTrat,
            miTerapeutaId = ctx.profesionalFijo,
            diagnosticoPrevio = tratDiag ?: tratPac?.diagnostico,
            citaOrigenId = citaTrat.id,
            terapeutaInicialId = citaTrat.terapeutaId,
            prefillPlan = tratPrefill,
            onCancelar = { cerrarTratamiento() },
            onArmarPresupuesto = if (ofrecePresupuesto) ({ citaOrigen ->
                cerrarTratamiento()
                abrirFichaPresupuesto(pidTrat, citaOrigen ?: citaTrat.id)
            }) else null,
            presupuestoBloqueado = !ctx.can("presupuestos"),
            onGuardar = { nuevo ->
                cerrarTratamiento()
                scope.launch {
                    // Toast, plantilla y diagnóstico van adentro; sin primera cita, se ofrece agendarla.
                    ofertaPrimera = pe.saniape.app.ui.clinica.pacientes.guardarTratamientoNuevo(pidTrat, nuevo, citaTrat.pacienteNombre).oferta
                    vm.refrescar()
                }
            },
        )
    }
    // 🩺 Plan de tratamiento tras la evaluación (T3, gemelo de la web): todo propuesto;
    // «Crear plan y agendar» sigue con el plan entero de sus sesiones.
    planEval?.let { (cita, diag, pendiente) ->
        pe.saniape.app.ui.clinica.agenda.modales.HojaPlanTrasEvaluacion(
            ctx = ctx, cita = cita, diagnostico = diag,
            onMasOpciones = { servicioId, modalidad ->
                planEval = null
                abrirTratamientoDeCita(cita, diag)
                tratPrefill = servicioId?.let {
                    pe.saniape.app.data.staff.PrefillPlanPsico(
                        procedimientoId = it, terapeutaId = cita.terapeutaId, diagnostico = diag,
                        modalidad = modalidad ?: "Paquete", respetarModalidad = true,
                    )
                }
            },
            onYaTienePlan = { planEval = null; abrirTratamientoDeCita(cita, diag) },
            onCerrar = { cambio -> planEval = null; if (cambio) vm.refrescar() },
            onCreado = { plan, agendar ->
                planEval = null
                vm.refrescar()
                if (agendar) planEnteroAgenda = pe.saniape.app.ui.clinica.pacientes.PlanEnteroInicial(
                    plan.tratamientoId, plan.nombre, plan.desde, plan.hora, plan.terapeutaId, plan.faltan,
                    // «La 1.ª sesión es hoy»: el día de la evaluación (si no pasó ya).
                    diaAtencion = cita.fecha.take(10).takeIf { it >= vm.hoy },
                    serieIntervaloDias = plan.serieIntervaloDias,
                )
            },
            // El MISMO «✓ Se realizó en esta visita» de la tarjeta (un solo camino,
            // toque recepción primero «✓ Completar» o esa acción).
            pendiente = pendiente,
            onArmarPresupuesto = if (ofrecePresupuesto) ({
                planEval = null
                cita.pacienteId?.let { abrirFichaPresupuesto(it, cita.id) }
            }) else null,
            presupuestoBloqueado = !ctx.can("presupuestos"),
            enVisita = !pendiente && pe.saniape.app.data.staff.ofreceServicioEnVisita(
                tipo = cita.tipo, estado = "Completada", fecha = cita.fecha, hoy = vm.hoy,
                dental = vm.esDental(cita), puedeSesiones = ctx.puede("sesiones"), soloLectura = false,
                pacienteInactivo = pe.saniape.app.data.staff.fichaInactiva(cita.pacienteEstado),
                hayServicios = pe.saniape.app.data.staff.hayServicioDeUnaVez(
                    serviciosUnaVez, cita.especialidadId ?: cita.especialidadServicioId),
            ),
            serviciosUnaVez = serviciosUnaVez,
            onServicioEnVisita = { servicioId ->
                planEval = null
                servicioEnVisitaDesdePlan = servicioId
                servicioEnVisitaCita = cita.copy(estado = "Completada")
            },
        )
    }
    planEnteroAgenda?.let { inicial ->
        pe.saniape.app.ui.clinica.pacientes.ModalPlanEntero(
            inicial = inicial,
            onCancelar = { planEnteroAgenda = null },
            onListo = { planEnteroAgenda = null; vm.refrescar() },
        )
    }

    // Tratamiento creado sin su primera cita: "📅 Agendar la primera sesión" → el
    // formulario nativo de crear cita, prellenado.
    ofertaPrimera?.let { of ->
        pe.saniape.app.ui.clinica.pacientes.DialogoAgendarPrimera(
            oferta = of,
            onAgendar = { pf -> ofertaPrimera = null; prefillEval = pf },
            onCerrar = { ofertaPrimera = null },
        )
    }

    // Nutrición: "⚖️ Registrar medidas" tras completar un control. Aviso abajo que
    // NO bloquea: "📅 Agendar siguiente" sale a la vez, como siempre.
    // Tras una Evaluación se abre primero el tratamiento: el aviso espera a que se cierre
    // (como la web, que lo ofrece al cerrar ese popup) y recién entonces corre su tiempo.
    vm.ofrecerMedidas?.let { cm ->
        // La barra de la receta va en el mismo lugar: la de medidas sale cuando esa se fue.
        // Y su tiempo no corre detrás de "¿Agendar la siguiente?" ni del cobro fallido.
        val recetaEnPantalla = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.oferta != null &&
            ctx.modulosClinicos.recetas && ctx.puede("sesiones")
        val visible = fichaPaciente == null && tratCita == null && vm.ofrecerTratamiento == null && planEval == null && planEnteroAgenda == null &&
            !recetaEnPantalla && vm.ofrecerSiguiente == null && vm.cobroFallido == null
        LaunchedEffect(cm, visible) {
            if (!visible) return@LaunchedEffect
            kotlinx.coroutines.delay(pe.saniape.app.ui.clinica.nutricion.VIDA_OFERTA_MEDIDAS_MS)
            if (vm.ofrecerMedidas === cm) vm.cerrarOfertaMedidas()
        }
        if (visible) {
            pe.saniape.app.ui.clinica.agenda.modales.BarraOfertaMedidas(
                pacienteNombre = cm.pacienteNombre,
                cargando = cargandoFicha,
                onRegistrar = {
                    vm.cerrarOfertaMedidas()
                    abrirFichaNutricion(cm, "medidas", abrirFormulario = true)
                },
                onCerrar = { vm.cerrarOfertaMedidas() },
            )
        }
    }

    // 🦶 "Evaluar el pie" (podología): el mismo lugar que la barra de medidas, después de ella.
    vm.ofrecerPie?.let { cp ->
        val recetaEnPantalla = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.oferta != null &&
            ctx.modulosClinicos.recetas && ctx.puede("sesiones")
        val visible = fichaPaciente == null && tratCita == null && vm.ofrecerTratamiento == null && planEval == null && planEnteroAgenda == null &&
            !recetaEnPantalla && vm.ofrecerSiguiente == null && vm.cobroFallido == null && vm.ofrecerMedidas == null
        LaunchedEffect(cp, visible) {
            if (!visible) return@LaunchedEffect
            kotlinx.coroutines.delay(pe.saniape.app.ui.clinica.nutricion.VIDA_OFERTA_MEDIDAS_MS)
            if (vm.ofrecerPie === cp) vm.cerrarOfertaPie()
        }
        if (visible) {
            pe.saniape.app.ui.clinica.agenda.modales.BarraOfertaPie(
                pacienteNombre = cp.pacienteNombre,
                cargando = cargandoFicha,
                oferta = vm.ofertaPie,
                onEvaluar = { vm.cerrarOfertaPie(); abrirFichaPie(cp) },
                onCerrar = { vm.cerrarOfertaPie() },
            )
        }
    }

    // 📝 "Dejar indicaciones" tras completar: el mismo lugar que la barra de medidas o
    // la de la receta, NUNCA encima de ellas, ni de "¿Agendar la siguiente?" (sale
    // cuando ese diálogo se cierra), ni del cobro fallido; su tiempo no corre detrás.
    vm.ofrecerIndicaciones?.let { oi ->
        val recetaEnPantalla = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.oferta != null &&
            ctx.modulosClinicos.recetas && ctx.puede("sesiones")
        val visible = fichaPaciente == null && tratCita == null && vm.ofrecerTratamiento == null && planEval == null && planEnteroAgenda == null &&
            !recetaEnPantalla && vm.ofrecerSiguiente == null && vm.cobroFallido == null &&
            vm.ofrecerMedidas == null && vm.ofrecerPie == null && ofertaPrimera == null && completar == null
        LaunchedEffect(oi, visible) {
            if (!visible) return@LaunchedEffect
            kotlinx.coroutines.delay(pe.saniape.app.data.staff.VIDA_OFERTA_INDICACIONES_MS)
            if (vm.ofrecerIndicaciones === oi) vm.cerrarOfertaIndicaciones()
        }
        if (visible) {
            pe.saniape.app.ui.clinica.agenda.modales.BarraOfertaIndicaciones(
                pacienteNombre = oi.cita.pacienteNombre,
                tituloSugerida = oi.plantilla.titulo,
                cargando = cargandoFicha,
                onDejar = {
                    vm.cerrarOfertaIndicaciones()
                    abrirFichaIndicaciones(oi)
                },
                onCerrar = { vm.cerrarOfertaIndicaciones() },
            )
        }
    }

    // 😁 "Registrar control" (ortodoncia): el MISMO lugar y las mismas reglas que la
    // barra 📝 (a la que reemplaza para esa cita); su tiempo no corre detrás de diálogos.
    vm.ofrecerControlOrto?.let { oo ->
        val recetaEnPantalla = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.oferta != null &&
            ctx.modulosClinicos.recetas && ctx.puede("sesiones")
        val visible = fichaPaciente == null && tratCita == null && vm.ofrecerTratamiento == null && planEval == null && planEnteroAgenda == null &&
            !recetaEnPantalla && vm.ofrecerSiguiente == null && vm.cobroFallido == null &&
            vm.ofrecerMedidas == null && vm.ofrecerPie == null && ofertaPrimera == null && completar == null
        LaunchedEffect(oo, visible) {
            if (!visible) return@LaunchedEffect
            kotlinx.coroutines.delay(pe.saniape.app.data.staff.VIDA_OFERTA_INDICACIONES_MS)
            if (vm.ofrecerControlOrto === oo) vm.cerrarOfertaControlOrto()
        }
        if (visible) {
            pe.saniape.app.ui.clinica.agenda.modales.BarraOfertaControlOrto(
                pacienteNombre = oo.cita.pacienteNombre,
                instalacion = oo.tipo == "instalacion",
                cargando = cargandoFicha,
                onRegistrar = {
                    vm.cerrarOfertaControlOrto()
                    abrirFichaOrtodoncia(oo)
                },
                onCerrar = { vm.cerrarOfertaControlOrto() },
            )
        }
    }

    if (verHorarios) {
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            // 🕘 Tocar un horario libre (o un «¿Quién puede?») abre la Nueva cita prellenada (07/12/2026).
            pe.saniape.app.ui.clinica.agenda.PantallaHorariosDia(
                fechaInicial = vm.fechaSel, hoy = vm.hoy,
                onAgendar = if (ctx.puede("agendar")) { ter, f, h ->
                    verHorarios = false
                    prefillEval = PrefillCita(tipo = "Consulta", pacienteId = null, pacienteNombre = null, fecha = f, hora = h, terapeutaId = ter, hueco = true)
                } else null,
            ) { verHorarios = false }
        }
    }
    confirmarMananaIds?.let { ids ->
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            val porId = vm.bannersVisibles?.manana.orEmpty().associateBy { it.cita.id }
            pe.saniape.app.ui.clinica.agenda.PantallaConfirmarManana(
                filas = ids.mapNotNull { porId[it] },
                flujo = ctx.flujo,
                onCerrar = { confirmarMananaIds = null; vm.refrescar() },
            )
        }
    }
    if (verCobrosHoy) {
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            pe.saniape.app.ui.clinica.agenda.PantallaCobrosHoy(vm.hoy, if (vm.fechaSel == vm.hoy) vm.citas else emptyList()) { verCobrosHoy = false }
        }
    }
    planDeCita?.let { cita ->
        pe.saniape.app.ui.clinica.presupuestos.PlanDeCita(ctx, cita, careta = true) { guardado ->
            planDeCita = null
            if (guardado) vm.refrescar()
        }
    }
    if (cerrandoCaja) {
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            pe.saniape.app.ui.clinica.finanzas.PantallaCerrarMiCaja(ctx) { cerrandoCaja = false }
        }
    }
    fichaPaciente?.let { pac ->
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            pe.saniape.app.tutoriales.PantallaTutorial("Ficha") { PantallaFichaPaciente(
                ctx = ctx, pacienteInicial = pac,
                onCerrar = { fichaPaciente = null; fichaEjercicios = null; fichaNutricion = null; fichaEmbarazo = false; fichaEmbarazoCita = null; fichaIndicaciones = null; fichaOrtodoncia = null; fichaPresupuesto = false; fichaPresupuestosVer = false; fichaPresupuestoCita = null; fichaPie = null; fichaAccionTratamiento = null; fichaAplicacionesCita = null },
                ejerciciosAlAbrir = fichaEjercicios,
                nutricionAlAbrir = fichaNutricion,
                embarazoAlAbrir = fichaEmbarazo,
                embarazoCitaId = fichaEmbarazoCita,
                indicacionesAlAbrir = fichaIndicaciones,
                ortodonciaAlAbrir = fichaOrtodoncia,
                pieAlAbrir = fichaPie,
                accionTratamientoAlAbrir = fichaAccionTratamiento,
                aplicacionesCitaId = fichaAplicacionesCita,
                presupuestoNuevoCitaId = fichaPresupuestoCita,
                presupuestoNuevo = fichaPresupuesto,
                presupuestosAlAbrir = fichaPresupuestosVer,
            ) }
        }
    }
}

/**
 * "🪑 En sala de espera (N)" (gemelo del filtro de /citas): con el filtro,
 * solo quienes llegaron, por orden de llegada.
 */
@Composable
private fun ChipSalaEspera(n: Int, activo: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                .background(if (activo) c.pendBg else c.superficie)
                .bordePill(if (activo) c.pend else c.borde)
                .clickable { onClick() }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text("🪑 En sala de espera ($n)", color = if (activo) c.pend else c.texto,
                fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (activo) {
            Spacer(Modifier.width(8.dp))
            Text("Por orden de llegada · ver todas", color = c.textoSuave, fontSize = 11.sp,
                modifier = Modifier.clickable { onClick() })
        }
    }
}

private fun Modifier.bordePill(color: androidx.compose.ui.graphics.Color): Modifier =
    this.then(Modifier.border(1.5.dp, color, RoundedCornerShape(Sania.shape.pill.dp)))

/** Aviso de citas sin profesional asignado (origen web). Tocar una abre el editor para asignar. */
@Composable
private fun BannerSinProfesional(citas: List<CitaStaff>, flujoDe: (CitaStaff) -> FlujoClinica, onAsignar: (CitaStaff) -> Unit) {
    val c = Sania.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = Sania.dim.sm)
            .clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.pendBg)
            .padding(Sania.dim.md),
    ) {
        Text("⚠ ${citas.size} cita${if (citas.size == 1) "" else "s"} sin profesional asignado",
            color = c.pend, fontSize = Sania.txt.pequeno, fontWeight = FontWeight.Bold)
        Text("No aparecen en ninguna agenda. Asígnales un profesional.",
            color = c.pend, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
        citas.forEach { cita ->
            Row(
                Modifier.fillMaxWidth().clickable { onAsignar(cita) }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${hora12(cita.hora)} · ${cita.pacienteNombre ?: "${LocalTerminologiaPaciente.current.Paciente}"} · ${flujoDe(cita).nombreTipo(cita.tipo)}",
                    color = c.texto, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.pend)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("Asignar", color = c.sobreNavy, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun BotonPagina(texto: String, habilitado: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
            .background(if (habilitado) c.navy else c.chipBg)
            .then(if (habilitado) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(texto, color = if (habilitado) c.sobreNavy else c.textoSuave,
            fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
/**
 * Construye el prefill para REPETIR una cita: mismo paciente, profesional, tipo,
 * tratamiento y especialidad, con la fecha propuesta a +7 días de la original (o de
 * hoy si la original ya pasó). El staff solo confirma/ajusta y guarda: 1 toque para
 * citar la próxima sesión/control.
 */
private fun repetirDesde(cita: pe.saniape.app.data.staff.CitaStaff): pe.saniape.app.ui.clinica.PrefillCita {
    // "Hoy" de la sede activa, no del teléfono.
    val hoy = kotlinx.datetime.Clock.System.now()
        .toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA).date
    val base = runCatching { kotlinx.datetime.LocalDate.parse(cita.fecha) }.getOrDefault(hoy)
    val desde = if (base < hoy) hoy else base
    val proxima = desde.plus(7, kotlinx.datetime.DateTimeUnit.DAY)
    return pe.saniape.app.ui.clinica.PrefillCita(
        tipo = cita.tipo ?: "Sesión",
        pacienteId = cita.pacienteId,
        pacienteNombre = cita.pacienteNombre,
        fecha = proxima.toString(),
        hora = cita.hora.takeIf { it.isNotBlank() } ?: "09:00",
        terapeutaId = cita.terapeutaId,
        especialidadId = cita.especialidadId,
        tratamientoId = cita.tratamientoId,
    )
}

/**
 * Revisión dental que no pudo completar sola (29/09/2026): pasa a la ventana de
 * completar con el diagnóstico redactado. [tratamientoResuelto] = la revisión
 * ya creó (o encontró) el tratamiento: no se ofrece el form de crear otro.
 */
private data class RevisionHecha(
    val citaId: String,
    val diagnostico: String,
    val tratamientoResuelto: Boolean,
)

/** Botón de recepción de la cabecera de la agenda (Horarios / Cobros / Caja). */
@Composable
private fun BotonRecepcion(texto: String, onClick: () -> Unit) {
    val c = Sania.colors
    Text(
        texto, color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.pill.dp)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}
