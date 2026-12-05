package pe.saniape.app.ui.clinica.pacientes

import kotlinx.serialization.json.contentOrNull
import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.ui.hora12
import pe.saniape.app.data.staff.EspecialidadClinica
import pe.saniape.app.data.staff.EvaluacionRef
import pe.saniape.app.data.staff.FilaOtroServicio
import pe.saniape.app.data.staff.DURACIONES_OTRO_SERVICIO
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.PlantillaRef
import pe.saniape.app.data.staff.ProcedimientoRef
import pe.saniape.app.data.staff.TarifarioRef
import pe.saniape.app.data.staff.TerapeutaConEsp
import pe.saniape.app.ui.clinica.CampoConFrases
import pe.saniape.app.ui.clinica.recordarFrasesCampos
import pe.saniape.app.data.staff.rubroFrasesDe
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.tutoriales.tourAncla
import pe.saniape.app.data.staff.simboloMoneda
import pe.saniape.app.data.staff.monedaDeSede
import pe.saniape.app.data.staff.zonaDeSede

/** Resultado del form de tratamiento (lo que se envía al endpoint crear). */
data class TratamientoNuevo(
    val procedimientoId: String,
    val terapeutaId: String?,
    val modalidad: String,
    val totalSesiones: Int?,
    val precioPaquete: Double?,
    val precioPorSesion: Double?,
    val precioAcordado: Double?,
    val diagnostico: String?,
    val citaOrigenId: String?,
    val medicacion: String?,
    val proximoControl: String?,
    // Modalidad Unidades (injerto capilar, botox…): cantidad × precio unitario.
    val cantidadUnidades: Int? = null,
    val precioUnitario: Double? = null,
    // Plantilla usada (si se eligió): técnicas por sesión + contador de usos.
    val tecnicasSugeridas: String? = null,
    val plantillaId: String? = null,
    // Campaña aplicada, motivo del descuento y fecha de inicio (paridad web 2026-09-02).
    val campaniaId: String? = null,
    val motivoPrecio: String? = null,
    val fechaInicio: String? = null,
    // Primera sesión en el mismo paso (opcional, 28/09/2026). null = no se agenda.
    val primeraFecha: String? = null,
    val primeraHora: String? = null,
    /**
     * Diagnóstico a APRENDER (sugerencias por especialidad) y su especialidad: solo
     * si es nuevo o cambió respecto del precargado. Se registra DESPUÉS de crear
     * ([aprenderDiagnosticoDe]); null = nada que aprender.
     */
    val diagnosticoAprender: String? = null,
    val especialidadDiagnostico: String? = null,
    /**
     * Las indicaciones (`medicacion`) con que se abrió el formulario (las que puso
     * la plantilla, o vacío): lo que trae la plantilla no es "escrito por el
     * profesional" y no se aprende; solo lo NUEVO ([aprenderIndicacionesDe]).
     */
    val indicacionesAntes: String? = null,
    /** Tipo del tratamiento (decide qué cita ofrecer agendar tras crearlo). */
    val tipo: pe.saniape.app.data.staff.TipoTratamientoNuevo = pe.saniape.app.data.staff.TipoTratamientoNuevo.SESIONES,
    /**
     * Varios servicios en este tratamiento (2+ líneas, la primera el principal),
     * desde la Nueva cita. Vacío = el de siempre. [precioAcordado] ya es la suma.
     */
    val servicios: List<pe.saniape.app.data.staff.LineaServicio> = emptyList(),
    /** Plan desde una evaluación AÚN sin completar: avisar al profesional (20/11/2026). */
    val avisarEvaluacionPendiente: Boolean = false,
    /** 🦷 Odontología, tratamiento directo: las piezas del odontograma que cubre (las ata el servidor). */
    val hallazgoIds: List<String> = emptyList(),
    /** ¿Quién cerró la venta del paquete? (comisión por venta). null = la que atiende. */
    val vendidoPor: String? = null,
) {
    /** Cuánto dura la cita con todos sus servicios (null = sin servicios agregados). */
    val duracionServicios: Int? get() = servicios.takeIf { it.size > 1 }?.sumOf { it.duracion ?: 30 }
}

/**
 * La cita que se está creando en «Nueva cita», para crear el tratamiento Y
 * agendarla en un solo toque (data/staff/CitaUnPaso.kt). Solo la pasa
 * PantallaCrearCita: desde la ficha no llega y el formulario queda exactamente
 * igual. Gemelo de `CitaEnUnPaso` (TratamientoForm web).
 */
class CitaEnUnPaso(
    /** El bloque «📅 La cita» (lo pinta Nueva cita con su propio estado: fecha, hora, profesional…). */
    val bloque: @Composable () -> Unit,
    /** LISTO → «Crear tratamiento y agendar cita»; FALTA → apagado; NO → «Crear tratamiento» de siempre. */
    val estado: pe.saniape.app.data.staff.EstadoCitaUnPaso.Estado,
    /** Creando el tratamiento o guardando la cita: los botones esperan. */
    val ocupado: Boolean,
    /** El profesional, el servicio y la modalidad elegidos aquí (la cita los sigue: videollamada, profesional…). */
    val onCambio: (terapeutaId: String?, procedimientoId: String?, modalidad: String?) -> Unit,
    /** Cambiaron a mano la fecha de inicio. */
    val onFechaInicio: (String) -> Unit,
    /** «Crear tratamiento y agendar cita»: el tratamiento armado, para crearlo y agendar. */
    val onCrearYAgendar: (TratamientoNuevo) -> Unit,
    /** Duración elegida para la cita: la del servicio principal si se agregan otros. */
    val duracion: Int = 30,
    /**
     * «✓ Se atendió ahora» (02/12/2026, igual que la web): la cita pasa a hoy y
     * ahora (true) o vuelve a como estaba (false). null = la opción no se ofrece.
     */
    val onAtenderAhora: ((Boolean) -> Unit)? = null,
    /** Crear el tratamiento, guardar la cita (hoy, ahora) y cerrarla como atendida con «qué se hizo». */
    val onCrearYAtender: ((TratamientoNuevo, String) -> Unit)? = null,
)

/** Tras crear el tratamiento con éxito: aprende su diagnóstico (en segundo plano, una vez). */
fun aprenderDiagnosticoDe(nuevo: TratamientoNuevo, nombrePaciente: String?) {
    nuevo.diagnosticoAprender?.let {
        pe.saniape.app.data.staff.DiagnosticosRepo.registrar(it, nuevo.especialidadDiagnostico, nombrePaciente)
    }
}

/**
 * Tras crear el tratamiento: aprende las 💊 Indicaciones NUEVAS (autocompletado
 * abierto, `tratamiento.indicaciones`) con su especialidad y el paciente. En
 * segundo plano y una sola vez (la cola offline reintenta el crear, no esto).
 */
fun aprenderIndicacionesDe(nuevo: TratamientoNuevo, pacienteId: String, nombrePaciente: String?) {
    val m = nuevo.medicacion?.trim().orEmpty()
    if (m.isEmpty() || m == nuevo.indicacionesAntes?.trim()) return
    pe.saniape.app.data.staff.FrasesCampoRepo.registrar(
        pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES, m, antes = nuevo.indicacionesAntes,
        especialidadId = nuevo.especialidadDiagnostico, pacienteId = pacienteId, nombrePaciente = nombrePaciente,
    )
}

/**
 * Modal de crear tratamiento (igual que TratamientoForm web): servicio → especialidad
 * decide si usa sesiones. Si usa sesiones: modalidad Paquete (N+precio) o Sesión suelta
 * (precio/sesión). Si es Consulta (especialidad sin sesiones): solo costo de la consulta.
 * El profesional puede venir fijado (profesional vinculado).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModalCrearTratamiento(
    pacienteId: String,
    miTerapeutaId: String?,
    diagnosticoPrevio: String?,   // del paciente/evaluación, para precargar
    onCancelar: () -> Unit,
    onGuardar: (TratamientoNuevo) -> Unit,
    /**
     * Fisioterapia (M3) · "📦 Nuevo paquete": el tratamiento que se acaba. Prellena
     * el MISMO servicio, profesional, modalidad y tamaño del paquete ORIGINAL (sin
     * ampliaciones), con sus precios; todo se puede cambiar antes de crear.
     */
    renovacion: pe.saniape.app.data.staff.TratamientoPaciente? = null,
    /**
     * Creación rápida DESDE LA AGENDA (gemelo de /citas web): la cita que evaluó es
     * el origen del plan y su profesional quien lo lleva. Vienen ya puestos.
     */
    citaOrigenId: String? = null,
    terapeutaInicialId: String? = null,
    /**
     * Evaluación psicológica · "Crear tratamiento con este plan": servicio,
     * profesional, Paquete, sesiones y precio que propuso el plan (el
     * `planPrefill` que arma el servidor). Todo editable; se crea por el camino
     * de siempre. El diagnóstico llega por [diagnosticoPrevio].
     */
    prefillPlan: pe.saniape.app.data.staff.PrefillPlanPsico? = null,
    /** La especialidad que ya se eligió donde se abrió (p. ej. la cita que se está agendando). */
    especialidadInicialId: String? = null,
    /**
     * Se abre DESDE el formulario de una cita de Sesión (paciente sin tratamiento):
     * la sesión #1 es esa cita, así que no se ofrece "Agendarla ahora" (duplicaría).
     */
    desdeCita: Boolean = false,
    /**
     * Fecha de inicio al crear (p. ej. la de la cita desde la que se crea: el
     * tratamiento empieza ese día, OMER 24/10/2026); null = hoy.
     */
    fechaInicioInicial: String? = null,
    /**
     * 🧾 "¿Lo está pensando o son varios servicios? Arma un presupuesto": al crear,
     * quien llama lo ofrece para cambiar el plan único por un presupuesto con varios
     * servicios y precio de paquete (gemelo de `onArmarPresupuesto` de TratamientoForm).
     * Recibe la cita de origen (la evaluación elegida o la de la agenda) para vincular
     * el presupuesto. null = no se ofrece.
     */
    onArmarPresupuesto: ((citaOrigen: String?) -> Unit)? = null,
    /** Plan sin presupuestos (Básico / vencido): el atajo se ve con 🔒 y lleva a mejorar el plan. */
    presupuestoBloqueado: Boolean = false,
    /** Desde «Nueva cita»: la cita, para crear y agendar en un toque (ver [CitaEnUnPaso]). */
    citaEnUnPaso: CitaEnUnPaso? = null,
    /**
     * HOJA ÚNICA (02/12/2026, Jonathan: «ese formulario viejo ya no debe aparecer,
     * puede confundir»; gemelo de la hoja compacta de la web). Abre solo con lo
     * esencial: servicio, cobro, precio, profesional, diagnóstico y «¿Nació de…?».
     * Plantilla, fecha de inicio, primera sesión y varios servicios quedan tras
     * «Más opciones →», que muestra el resto SIN perder lo escrito. Nada
     * obligatorio se esconde: dental abre completo.
     */
    compacto: Boolean = false,
) {
    val unPaso = citaEnUnPaso
    var completo by remember { mutableStateOf(!compacto) }
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    // Sin 'historia_clinica' se crea el plan (servicio, profesional, precio) sin ver
    // el diagnóstico ni las indicaciones; lo precargado viaja igual, sin tocarlo.
    val verHc = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current
    var procedimientos by remember { mutableStateOf<List<ProcedimientoRef>>(emptyList()) }
    var terapeutas by remember { mutableStateOf<List<TerapeutaConEsp>>(emptyList()) }
    var especialidades by remember { mutableStateOf<List<EspecialidadClinica>>(emptyList()) }
    var evaluaciones by remember { mutableStateOf<List<EvaluacionRef>>(emptyList()) }
    var especialidad by remember { mutableStateOf<EspecialidadClinica?>(null) }
    var proc by remember { mutableStateOf<ProcedimientoRef?>(null) }
    var terapeuta by remember { mutableStateOf<TerapeutaConEsp?>(null) }
    var evaluacion by remember { mutableStateOf<EvaluacionRef?>(null) }
    var modalidad by remember { mutableStateOf("Paquete") }
    // ¿Quién cerró la venta? (paquete, 2+ profesionales). null = la misma que atiende.
    var vendidoPor by remember { mutableStateOf<TerapeutaConEsp?>(null) }
    var totalSesiones by remember { mutableStateOf("10") }
    var precioPaquete by remember { mutableStateOf("") }
    var precioPorSesion by remember { mutableStateOf("") }
    var precioAcordado by remember { mutableStateOf("") }
    var cantidadUnidades by remember { mutableStateOf("") }   // modo unidades
    var precioUnitario by remember { mutableStateOf("") }     // modo unidades
    // 🦷 Tratamiento dental directo (24/11/2026): las piezas del odontograma que cubre.
    var piezasIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var diagnostico by remember { mutableStateOf(diagnosticoPrevio ?: "") }
    // Plantillas ("combos" de la clínica): elegir una autocompleta servicio + comercial + clínico.
    // Se aplica AL INSTANTE (también si su servicio ya estaba elegido) sobre los
    // valores frescos del servicio: lo que no trae queda como lo pone el servicio.
    var plantillas by remember { mutableStateOf<List<PlantillaRef>>(emptyList()) }
    var plantilla by remember { mutableStateOf<PlantillaRef?>(null) }
    // Lo que había ANTES de la primera plantilla: "Sin plantilla" (o una que no
    // trae diagnóstico/profesional) vuelve a esto.
    var dxSinPlantilla by remember { mutableStateOf(diagnosticoPrevio ?: "") }
    var terSinPlantilla by remember { mutableStateOf<TerapeutaConEsp?>(null) }
    // Indicaciones → medicación y "control en X días" → próximo control (de la plantilla).
    var medicacion by remember { mutableStateOf("") }
    // Lo que puso la plantilla en las indicaciones: no se aprende (solo lo que se escriba encima).
    var medicacionPlantilla by remember { mutableStateOf("") }
    // La tarjeta 💊 queda a la vista una vez que la plantilla trajo indicaciones,
    // aunque se vacíen (p. ej. al quitar con el chip la única frase): como la web.
    var verIndicaciones by remember { mutableStateOf(false) }
    var proximoControl by remember { mutableStateOf<String?>(null) }
    var mostrarFechaControl by remember { mutableStateOf(false) }
    // Aviso si los precios de la plantilla no se copiaron (moneda / precio de la sede).
    var avisoPlantilla by remember { mutableStateOf<String?>(null) }
    // Servicio cuyos precios ya se pusieron: el autollenado no vuelve a pisarlos
    // (la plantilla los pone ella misma; ver elegirPlantilla).
    var autollenadoDe by remember { mutableStateOf<String?>(null) }
    // Multisede: precio propio / servicio apagado en la sede donde se venderá.
    var serviciosSede by remember { mutableStateOf<Map<String, Pair<Double?, Boolean>>>(emptyMap()) }
    // Igual que la plantilla: la renovación se aplica DESPUÉS del prefill del servicio.
    var renovPend by remember { mutableStateOf(renovacion) }
    // El plan de la evaluación psicológica, igual: después del prefill del servicio.
    var planPend by remember { mutableStateOf(prefillPlan) }
    // medicación y próximo control: no se piden al crear (se llenan al editar tras atender).
    // Campañas de descuento vigentes (⚡ promos): se ofrecen al elegir el servicio.
    var campanias by remember { mutableStateOf<List<pe.saniape.app.data.staff.CampaniaApp>>(emptyList()) }
    var campaniaAplicada by remember { mutableStateOf<pe.saniape.app.data.staff.CampaniaApp?>(null) }
    // «＋ Agregar otro servicio» (pago único desde la Nueva cita): las filas extra.
    var otrosServicios by remember { mutableStateOf<List<FilaOtroServicio>>(emptyList()) }
    // Auditoría de descuentos: si el acordado queda por DEBAJO de la referencia, se pide el porqué.
    var motivoPrecio by remember { mutableStateOf("") }
    // Cuándo empieza (pasada si ya venía atendiéndose, futura si está programado). Default hoy.
    var fechaInicio by remember { mutableStateOf(fechaInicioInicial ?: pe.saniape.app.ui.clinica.agenda.hoyIso()) }
    var mostrarFechaInicio by remember { mutableStateOf(false) }
    // Desde «Nueva cita» (un toque): la fecha de inicio sigue a la de la cita
    // mientras nadie la toque aquí (la cita se puede mover en su bloque).
    var inicioTocado by remember { mutableStateOf(false) }
    LaunchedEffect(fechaInicioInicial) {
        if (unPaso != null && !inicioTocado && fechaInicioInicial != null) fechaInicio = fechaInicioInicial
    }
    // Primera sesión en el mismo paso: arranca DESMARCADA (decisión del dueño,
    // 2026-10-09): nunca se crea una cita sin que alguien elija fecha y hora. Al
    // crear el tratamiento se OFRECE "📅 Agendar la primera sesión" (DialogoAgendarPrimera).
    var conPrimera by remember { mutableStateOf(false) }
    // Propuesta: la próxima hora en punto de hoy si cabe en el horario de atención;
    // si no (ya cerró), el próximo día que atiende a su apertura. Nunca una hora
    // pasada. Arranca con el horario por defecto y se ajusta al de la sede al cargar.
    val propuestaInicial = remember {
        val a = pe.saniape.app.data.staff.ahoraEn(pe.saniape.app.data.staff.zonaActivaId())
        pe.saniape.app.data.staff.primeraSesionPropuesta(a.fecha, a.minutos, a.diaIdx, pe.saniape.app.data.staff.HORARIO_ATENCION_DEFAULT)
    }
    var fechaPrimera by remember { mutableStateOf(propuestaInicial.first) }
    var horaPrimera by remember { mutableStateOf(propuestaInicial.second) }
    // Si el usuario ya eligió fecha u hora, la propuesta del horario no la pisa.
    var primeraTocada by remember { mutableStateOf(false) }
    var mostrarFechaPrimera by remember { mutableStateOf(false) }
    var mostrarHoraPrimera by remember { mutableStateOf(false) }

    // ── Multipaís / multisede: dónde se venderá y en qué moneda ──
    // La sede del tratamiento la pone el servidor (cita de origen → sede activa del
    // usuario → la del profesional → la principal); acá se estima con la activa
    // (o la principal). Las plantillas son de la clínica: sus montos están en la
    // moneda de la clínica.
    val ctxStaff = pe.saniape.app.data.staff.StaffContextoRepo.actual
    val multiSede = ctxStaff?.multiSede == true
    val sedeActivaId = remember { pe.saniape.app.data.staff.SedeActiva.estado.value.sedeId.ifBlank { null } }
    // Mismo orden que el servidor: cita de origen → sede activa → principal.
    var sedeDestino by remember {
        mutableStateOf(pe.saniape.app.data.staff.sedeDestinoTratamiento(multiSede, null, sedeActivaId, ctxStaff?.sedePrincipalId))
    }
    // La cita de origen con la que se calculó la sede (para recalcular si cambia).
    var origenDeSede by remember { mutableStateOf<String?>(null) }
    var sedeIniciada by remember { mutableStateOf(false) }
    suspend fun resolverSede(citaOrigen: String?) {
        origenDeSede = citaOrigen
        val nueva = pe.saniape.app.data.staff.sedeDestinoTratamiento(
            multiSede, citaOrigen?.let { PacientesRepo.sedeDeCita(it) }, sedeActivaId, ctxStaff?.sedePrincipalId,
        )
        if (nueva != sedeDestino || !sedeIniciada) {
            sedeDestino = nueva
            serviciosSede = nueva?.let { PacientesRepo.serviciosDeSede(it) } ?: emptyMap()
        }
        sedeIniciada = true
    }
    val monedaClinica = ctxStaff?.moneda ?: pe.saniape.app.data.staff.MONEDA_POR_DEFECTO
    val monedaSede = ctxStaff?.monedaDeSede(sedeDestino) ?: moneda
    val monedasDestino = setOf(moneda, monedaSede)
    // ¿Se cobra en la moneda de la clínica? Si no, los precios del servicio, sus
    // paquetes y las plantillas (escritos en la moneda de la clínica) no sirven.
    val mismaMonedaSede = pe.saniape.app.data.staff.mismaMonedaQueLaClinica(monedaClinica, monedasDestino)
    fun hoySede(): String = ctxStaff?.let { pe.saniape.app.data.staff.hoyEnIso(it.zonaDeSede(sedeDestino)) }
        ?: pe.saniape.app.data.staff.hoyClinicaIso()
    fun precioSedeDe(procId: String?): Double? = procId?.let { serviciosSede[it]?.first }
    // Lo que el servicio pone en el formulario; en una sede de otra moneda, solo su precio propio.
    fun camposServicio(p: ProcedimientoRef, modalidadActual: String = "Paquete"): pe.saniape.app.data.staff.CamposComerciales {
        val ps = precioSedeDe(p.id)
        val c = pe.saniape.app.data.staff.camposDeServicio(p, ps, modalidadActual)
        return if (mismaMonedaSede) c else pe.saniape.app.data.staff.camposEnOtraMoneda(c, pe.saniape.app.data.staff.tipoTratamientoDe(p, ps), ps)
    }

    LaunchedEffect(pacienteId) {
        // Antes que nada (la renovación elige servicio acá abajo y su prefill lo usa).
        if (multiSede) resolverSede(citaOrigenId ?: renovacion?.citaOrigenId) else sedeIniciada = true
        // Horario de atención de la sede (o de la clínica) → propuesta de la primera sesión.
        launch {
            val horario = pe.saniape.app.data.staff.parsearHorariosAtencion(PacientesRepo.horarioAtencionCrudo(sedeDestino))
            val a = pe.saniape.app.data.staff.ahoraEn(ctxStaff?.zonaDeSede(sedeDestino))
            val (f, h) = pe.saniape.app.data.staff.primeraSesionPropuesta(a.fecha, a.minutos, a.diaIdx, horario)
            if (!primeraTocada) { fechaPrimera = f; horaPrimera = h }
        }
        campanias = runCatching { pe.saniape.app.data.staff.CatalogosCobroRepo.campaniasVigentes() }.getOrDefault(emptyList())
        procedimientos = runCatching { PacientesRepo.procedimientos() }.getOrDefault(emptyList())
        terapeutas = runCatching { PacientesRepo.terapeutasConEspecialidad() }.getOrDefault(emptyList())
        val esps = runCatching { PacientesRepo.especialidadesClinica() }.getOrDefault(emptyList())
        val ters = runCatching { PacientesRepo.terapeutasConEspecialidad() }.getOrDefault(terapeutas)
        especialidades = esps
        terapeutas = ters
        evaluaciones = runCatching { PacientesRepo.evaluacionesDe(pacienteId) }.getOrDefault(emptyList())
        plantillas = runCatching { PacientesRepo.plantillas() }.getOrDefault(emptyList())
        // Si la clínica tiene 1 sola especialidad, se autoselecciona.
        if (especialidad == null && esps.size == 1) especialidad = esps.first()
        // La que ya venía elegida (el formulario de cita que abrió este).
        especialidadInicialId?.let { eId -> esps.find { it.id == eId }?.let { especialidad = it } }
        // Profesional vinculado: fijar su(s) especialidad(es) si tiene una sola.
        if (miTerapeutaId != null) {
            val miTer = ters.find { it.id == miTerapeutaId }
            terapeuta = miTer
            miTer?.especialidadIds?.singleOrNull()?.let { espId ->
                especialidad = esps.find { it.id == espId } ?: especialidad
            }
        }
        // Desde la agenda: la cita de origen (si es una Evaluación completada, se
        // elige en la lista y trae su especialidad) y el profesional que atendió.
        if (miTerapeutaId == null) terapeutaInicialId?.let { tId -> terapeuta = ters.find { it.id == tId } ?: terapeuta }
        citaOrigenId?.let { cId ->
            evaluaciones.find { it.id == cId }?.let { ev ->
                evaluacion = ev
                ev.especialidadId?.let { eId -> especialidad = esps.find { it.id == eId } ?: especialidad }
                if (miTerapeutaId == null) ev.terapeutaId?.let { tId -> terapeuta = ters.find { it.id == tId } ?: terapeuta }
            }
        }
        // Nuevo paquete: mismo servicio/profesional/evaluación de origen que el que se acaba.
        renovacion?.let { r ->
            if (miTerapeutaId == null) r.terapeutaId?.let { tId -> terapeuta = ters.find { it.id == tId } ?: terapeuta }
            r.citaOrigenId?.let { cId -> evaluacion = evaluaciones.find { it.id == cId } }
            val pr = procedimientos.find { it.id == r.procedimientoId }
            if (pr != null) {
                pr.especialidadId?.let { eId -> especialidad = esps.find { it.id == eId } ?: especialidad }
                proc = pr   // dispara el prefill del servicio; luego se aplica renovPend
            } else renovPend = null
        }
        // Plan de la evaluación psicológica: su servicio y quien evaluó (suele seguir la terapia).
        prefillPlan?.let { pp ->
            if (miTerapeutaId == null) pp.terapeutaId?.let { tId -> terapeuta = ters.find { it.id == tId } ?: terapeuta }
            procedimientos.find { it.id == pp.procedimientoId }?.let { pr ->
                pr.especialidadId?.let { eId -> especialidad = esps.find { it.id == eId } ?: especialidad }
                proc = pr   // dispara el prefill del servicio; luego se aplica planPend
            }
            // Sin servicio en el plan: las sesiones y el precio se aplican al elegir uno.
        }
    }

    // Otra evaluación de origen (elegida a mano): su cita decide la sede, como en el servidor.
    LaunchedEffect(evaluacion?.id, sedeIniciada) {
        if (!multiSede || !sedeIniciada) return@LaunchedEffect
        val origen = evaluacion?.id ?: citaOrigenId
        if (origen != origenDeSede) resolverSede(origen)
    }

    // Profesionales de la especialidad elegida (o todos si no hay especialidad).
    val terapeutasFiltrados = especialidad?.let { e ->
        terapeutas.filter { e.id in it.especialidadIds }
    } ?: terapeutas
    // Servicios de la especialidad elegida (o del profesional, o todos).
    val espId = especialidad?.id
    val terId = if (miTerapeutaId != null) miTerapeutaId else terapeuta?.id
    val espsDelProf = terapeutas.find { it.id == terId }?.especialidadIds ?: emptyList()
    // Desde una cita de Sesión: TODOS los servicios (sesiones, pago único, unidades)
    // de la especialidad de la cita; la cita es su primera atención (costoPrimeraSesion).
    val procsPermitidos = if (desdeCita) pe.saniape.app.data.staff.serviciosParaCita(procedimientos, especialidadInicialId)
        else procedimientos
    val procsVisibles = procsPermitidos.filter { p ->
        // Un tipo de consulta (Consulta oftalmológica…) no nace tratamiento: el
        // servidor lo rechaza (SERVICIO_ES_CONSULTA). La web ya no lo lista.
        p.tipoCita == null && when {
            espId != null -> p.especialidadId == null || p.especialidadId == espId
            terId != null -> p.especialidadId == null || p.especialidadId in espsDelProf
            else -> true
        }
    }

    // Pone los campos comerciales de una vez (prefill del servicio / plantilla).
    fun ponerCampos(f: pe.saniape.app.data.staff.CamposComerciales) {
        modalidad = f.modalidad; totalSesiones = f.totalSesiones
        precioPaquete = f.precioPaquete; precioPorSesion = f.precioPorSesion
        cantidadUnidades = f.cantidadUnidades; precioUnitario = f.precioUnitario
        precioAcordado = f.precioAcordado
    }

    // Al elegir servicio: autocompletar precios + tarifario (si hay). Una vez por
    // servicio elegido: si ya se pusieron (p. ej. los puso la plantilla), no se pisan.
    LaunchedEffect(proc?.id) {
        val p = proc
        if (p != null && autollenadoDe != p.id) {
            autollenadoDe = p.id
            campaniaAplicada = null   // otra promo puede aplicar al nuevo servicio
            // Los servicios agregados siguen solo si son de la misma especialidad del nuevo principal.
            val validos = pe.saniape.app.data.staff.candidatosOtroServicio(procedimientos, p).map { it.id }.toSet()
            otrosServicios = otrosServicios.filter { it.procedimientoId.isBlank() || it.procedimientoId in validos }
            // Servicio único: el acordado NO se prellena (igual que la web): el precio base se
            // muestra aparte y como ayuda en el campo; vacío = se cobra el base. Cambiar de
            // servicio conserva la cantidad de unidades y la elección Paquete/Suelta.
            var f = camposServicio(p, modalidad).copy(
                // Zonas, piezas, uñas…: se saben al agendar y nacen en 1 (24/11/2026; antes vacía
                // = «por definir», S/ 0 en la cita). Lo ya escrito se conserva.
                cantidadUnidades = cantidadUnidades.ifBlank { pe.saniape.app.data.staff.cantidadInicialUnidades(p.unidadLabel) },
            )
            // "Nuevo paquete": SUS valores mandan sobre el prefill del servicio.
            renovPend?.let { r ->
                r.modalidad?.takeIf { it == "Paquete" || it == "Sesión suelta" }?.let { f = f.copy(modalidad = it) }
                (r.sesionesBase ?: r.totalSesiones).takeIf { it > 0 }?.let { f = f.copy(totalSesiones = it.toString()) }
                r.precioPaquete?.let { f = f.copy(precioPaquete = it.toString()) }
                r.precioPorSesion?.let { f = f.copy(precioPorSesion = it.toString()) }
                renovPend = null
            }
            planPend?.let { pp ->
                if (pp.respetarModalidad && pp.modalidad == "Unidades") {
                    // La tricoscopía: N UF al precio c/u del servicio (todo editable).
                    f = f.copy(modalidad = "Unidades")
                    pp.cantidadUnidades?.takeIf { it > 0 }?.let { f = f.copy(cantidadUnidades = it.toString()) }
                    pp.precioUnitario?.let { f = f.copy(precioUnitario = formatoNum(it)) }
                } else {
                    // Paquete (la evaluación psicológica); la del plan de la agenda (T3) si lo pide.
                    f = f.copy(modalidad = pp.modalidad.takeIf { pp.respetarModalidad && (it == "Paquete" || it == "Sesión suelta") } ?: "Paquete")
                    pp.totalSesiones?.takeIf { it > 0 }?.let { f = f.copy(totalSesiones = it.toString()) }
                    pp.precioPaquete?.let { f = f.copy(precioPaquete = formatoNum(it)) }
                }
                planPend = null
            }
            ponerCampos(f)
        }
    }

    /**
     * Elegir plantilla (o "Sin plantilla" = null). Se aplica YA, aunque su servicio
     * sea el que ya estaba elegido (antes quedaba pendiente y caía sobre el SIGUIENTE
     * servicio). Parte de los valores frescos del servicio: lo que la plantilla no
     * trae vuelve a lo del servicio, no a lo de la plantilla anterior.
     */
    fun elegirPlantilla(pl: PlantillaRef?) {
        if (pl == null && plantilla == null) return
        if (plantilla == null) { dxSinPlantilla = diagnostico; terSinPlantilla = terapeuta }
        plantilla = pl
        // Servicio: el de la plantilla (las que se ofrecen siempre tienen uno activo);
        // "Sin plantilla" conserva el que estaba elegido.
        val pr = pl?.procedimientoId?.let { id -> procedimientos.find { it.id == id } } ?: proc
        if (pl != null) pr?.especialidadId?.let { eId -> especialidad = especialidades.find { it.id == eId } ?: especialidad }
        val avisos = mutableListOf<String>()
        if (miTerapeutaId == null) {
            // El de la plantilla si sigue activo; si no, el que había antes de las plantillas.
            val sugerido = pl?.terapeutaId?.let { tId -> terapeutas.find { it.id == tId } }
            if (pl?.terapeutaId != null && sugerido == null) avisos += "El profesional sugerido por la plantilla ya no está activo."
            terapeuta = sugerido ?: terSinPlantilla
            // Quien no atiende ese servicio no queda puesto (la misma regla que filtra los servicios).
            val t = terapeuta
            if (pl != null && pr != null && t != null &&
                !pe.saniape.app.data.staff.profesionalAtiende(pr.especialidadId, t.especialidadIds)
            ) {
                avisos += "${t.nombre} no atiende \"${pr.nombre}\": elige quién lo atenderá."
                terapeuta = null
            }
        }
        diagnostico = pl?.diagnostico?.takeIf { it.isNotBlank() } ?: dxSinPlantilla
        medicacion = pe.saniape.app.data.staff.medicacionDePlantilla(pl?.indicaciones).orEmpty()
        medicacionPlantilla = medicacion
        verIndicaciones = medicacion.isNotBlank() || proximoControl != null
        proximoControl = pe.saniape.app.data.staff.proximoControlDePlantilla(
            pl?.controlDias, hoySede(), servicioConProtocolo = pr?.controlesDias?.isNotEmpty() == true,
        )
        motivoPrecio = ""
        if (pr != null) {
            val ps = precioSedeDe(pr.id)
            val base = camposServicio(pr)
            val aplicada = if (pl == null) pe.saniape.app.data.staff.PlantillaAplicada(base, preciosOmitidos = false)
            else pe.saniape.app.data.staff.aplicarPlantilla(
                base, pl, pe.saniape.app.data.staff.tipoTratamientoDe(pr, ps), pr.tarifarios,
                mismaMoneda = mismaMonedaSede,
                precioSede = ps,
            )
            ponerCampos(aplicada.campos)
            pe.saniape.app.data.staff.avisoPreciosPlantilla(
                aplicada.preciosOmitidos, monedaClinica,
                monedasDestino.firstOrNull {
                    pe.saniape.app.data.staff.normalizarMoneda(it) != pe.saniape.app.data.staff.normalizarMoneda(monedaClinica)
                } ?: monedaSede,
                ps,
            )?.let { avisos += it }
            campaniaAplicada = null
            autollenadoDe = pr.id   // el autollenado del servicio ya no la pisa
            proc = pr
        }
        avisoPlantilla = avisos.joinToString("\n").ifBlank { null }
    }

    // TIPO del tratamiento a crear (mismo criterio que la web / TipoTratamiento):
    //  - UNIDADES:       servicio con modo_cobro 'unidades' (injerto, botox × cantidad)
    //  - SERVICIO ÚNICO: modo_cobro 'simple' con precio > 0 (blanqueamiento, profilaxis)
    //  - CONSULTA:       modo 'simple' sin precio (medicina/nutrición)
    //  - SESIONES:       el resto (fisio, ortodoncia…)
    //  (Modo de cobro EFECTIVO del servicio: el del procedimiento o el heredado de
    //  su especialidad — pe.saniape.app.data.staff.tipoTratamientoDe.)
    val precioSede = precioSedeDe(proc?.id)
    // Precio base del servicio EN LA SEDE donde se vende (el propio de la sede si tiene).
    // En una sede de OTRA moneda sin precio propio, el del servicio (moneda de la
    // clínica) no es respaldo: null = hay que escribirlo.
    val precioBaseONull: Double? = precioSede ?: proc?.precio?.takeIf { mismaMonedaSede }
    val precioBase = precioBaseONull ?: 0.0
    val tipoTrat = proc?.let { pe.saniape.app.data.staff.tipoTratamientoDe(it, precioSede) }
    val esUnidades = tipoTrat == pe.saniape.app.data.staff.TipoTratamientoNuevo.UNIDADES
    val esServUnico = tipoTrat == pe.saniape.app.data.staff.TipoTratamientoNuevo.SERVICIO_UNICO
    val esConsulta = tipoTrat == pe.saniape.app.data.staff.TipoTratamientoNuevo.CONSULTA
    val usaSesiones = tipoTrat == pe.saniape.app.data.staff.TipoTratamientoNuevo.SESIONES
    // Unidades: exige el precio por unidad (> 0); la CANTIDAD es opcional (E3): se
    // completa luego en el mapa o al editar. Sin ella el tratamiento nace sin monto
    // (ver UnidadesAlCrear.kt: nada de "Pagado" ni cobros de más).
    // Paquete SIN precio: nacía en S/ 0 y la ficha decía "nada que cobrar" (demo
    // dental, 28/09/2026: el servicio no tenía precio de paquete y nadie lo
    // escribió). Gratis se puede, escribiendo 0. Gemelo de TratamientoForm (web).
    val faltaPrecioPaquete = usaSesiones && modalidad == "Paquete" &&
        precioPaquete.isBlank() && precioAcordado.isBlank()
    // Pista: N sesiones × precio por sesión (no se rellena solo: el paquete suele llevar descuento).
    val referenciaPaquete = if (usaSesiones) (totalSesiones.toIntOrNull() ?: 10) * precioBase else 0.0
    // Sesión suelta / servicio único sin precio en la moneda de la sede: no se crea.
    val faltaPrecioMoneda = pe.saniape.app.data.staff.faltaPrecioEnMonedaSede(
        sinPrecioEnMoneda = proc != null && precioBaseONull == null && !mismaMonedaSede,
        tipo = tipoTrat, modalidad = modalidad, precioPorSesion = precioPorSesion, precioAcordado = precioAcordado,
    )
    val avisoMoneda = "Esta sede cobra en ${pe.saniape.app.data.staff.normalizarMoneda(monedaSede)} y el servicio " +
        "no tiene precio propio aquí: escribe el precio para poder crearlo."
    // Varios servicios en un tratamiento: pago único, no dental, desde la Nueva cita
    // (la cita dura lo que suman). Gemelo de `ofreceExtras` en la web.
    val ofreceOtros = unPaso != null && unPaso.estado != pe.saniape.app.data.staff.EstadoCitaUnPaso.Estado.NO &&
        pe.saniape.app.data.staff.ofreceOtrosServicios(
            tipoTrat, proc, pe.saniape.app.data.staff.StaffContextoRepo.actual?.mapaDental ?: pe.saniape.app.data.staff.MapaDental(),
        )
    val candidatosOtros = if (ofreceOtros) pe.saniape.app.data.staff.candidatosOtroServicio(procedimientos, proc) else emptyList()
    /** Las líneas (principal + agregados); vacía = el tratamiento de siempre. */
    fun lineasAGuardar(): List<pe.saniape.app.data.staff.LineaServicio> {
        val p = proc ?: return emptyList()
        if (!ofreceOtros) return emptyList()
        return pe.saniape.app.data.staff.lineasDelFormulario(
            principal = pe.saniape.app.data.staff.LineaServicio(
                procedimientoId = p.id, nombre = p.nombre, precioLista = precioBaseONull,
                precioAcordado = precioAcordado.toDoubleOrNull() ?: precioBaseONull ?: 0.0,
                duracion = unPaso?.duracion,
            ),
            filas = otrosServicios, procs = procedimientos, camps = campanias,
        )
    }
    // 🦷 Contexto dental desde la ESPECIALIDAD (de la cita o elegida), aunque aún no haya servicio.
    val mapaDentalCtx = pe.saniape.app.data.staff.StaffContextoRepo.actual?.mapaDental ?: pe.saniape.app.data.staff.MapaDental()
    val espCtxId = proc?.especialidadId ?: especialidad?.id
    val dentalCtx = mapaDentalCtx.solo || (espCtxId != null && espCtxId in mapaDentalCtx.ids)
    // Lo dental tiene sus pasos (piezas): ahí la hoja abre completa, como la web.
    LaunchedEffect(dentalCtx) { if (dentalCtx) completo = true }
    val puedeCrear = proc != null && !faltaPrecioPaquete && !faltaPrecioMoneda && (!esUnidades ||
        pe.saniape.app.data.staff.puedeCrearPorUnidades(precioUnitario))

    // La cita sigue al profesional, el servicio y la modalidad elegidos aquí
    // (quién la atiende, si es por videollamada, cómo se llama su cita).
    val modalidadUnPaso = tipoTrat?.let { pe.saniape.app.data.staff.modalidadAGuardar(it, modalidad) }
    val avisarCambio by androidx.compose.runtime.rememberUpdatedState(unPaso?.onCambio)
    LaunchedEffect(unPaso != null, terId, proc?.id, modalidadUnPaso) {
        avisarCambio?.invoke(terId, proc?.id, modalidadUnPaso)
    }

    // Lo mismo al elegir en el selector que con «Hoy».
    fun elegirFechaInicio(f: String) {
        fechaInicio = f
        // Un inicio programado para más adelante lleva la cita a ese día (CitaUnPaso.kt).
        if (unPaso != null) { inicioTocado = true; unPaso.onFechaInicio(f) }
    }
    if (mostrarFechaInicio) DialogoFecha(
        onElegir = { elegirFechaInicio(it) },
        onCerrar = { mostrarFechaInicio = false },
    )
    if (mostrarFechaPrimera) DialogoFecha(onElegir = { fechaPrimera = it; primeraTocada = true }, onCerrar = { mostrarFechaPrimera = false }, inicial = fechaPrimera)
    if (mostrarHoraPrimera) DialogoHora(horaPrimera, onElegir = { horaPrimera = it; primeraTocada = true }, onCerrar = { mostrarHoraPrimera = false })
    if (mostrarFechaControl) DialogoFecha(onElegir = { proximoControl = it }, onCerrar = { mostrarFechaControl = false }, inicial = proximoControl ?: hoySede())

    // 💊 Indicaciones que aprenden: base del rubro del servicio + lo de su especialidad.
    // Se piden solo cuando la tarjeta está a la vista (la plantilla trajo indicaciones).
    val espIndicaciones = proc?.especialidadId
    val frasesIndicaciones = recordarFrasesCampos(
        listOf(pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES),
        especialidadId = espIndicaciones,
        rubro = pe.saniape.app.data.staff.StaffContextoRepo.actual.rubroFrasesDe(espIndicaciones),
        activo = proc != null && (verIndicaciones || medicacion.isNotBlank() || proximoControl != null),
    )
    // Crear: la misma acción desde el pie y desde la cabecera (con teclado).
    var enviado by remember { mutableStateOf(false) }
    /** El tratamiento tal como quedó en el formulario (null = falta el servicio). */
    fun armarNuevo(): TratamientoNuevo? {
                            val p = proc ?: return null
                            // Diagnóstico a aprender solo si es nuevo o cambió (el precargado de la
                            // evaluación ya se aprendió ahí). Se registra tras crear, no ahora.
                            val dxNuevo = diagnostico.trim()
                            val dxAprender = dxNuevo.takeIf {
                                it.isNotEmpty() && pe.saniape.app.data.staff.claveChip(it) !=
                                    pe.saniape.app.data.staff.claveChip(diagnosticoPrevio.orEmpty())
                            }
                            // Unidades: si no se negoció un acordado, el total = cantidad × precio;
                            // sin cantidad (opcional), ni cantidad ni acordado: nace sin monto.
                            val cantidadUAGuardar = pe.saniape.app.data.staff.cantidadUnidadesAGuardar(cantidadUnidades)
                            val tipoFinal = tipoTrat ?: pe.saniape.app.data.staff.tipoTratamientoDe(p, precioSede)
                            // Nunca una modalidad que contradiga el modo de cobro del servicio.
                            val modalidadFinal = pe.saniape.app.data.staff.modalidadAGuardar(tipoFinal, modalidad)
                            val lineas = lineasAGuardar()
                            return TratamientoNuevo(
                                    servicios = lineas,
                                    procedimientoId = p.id,
                                    terapeutaId = if (miTerapeutaId != null) miTerapeutaId else terapeuta?.id,
                                    modalidad = modalidadFinal,
                                    totalSesiones = if (usaSesiones && modalidadFinal == "Paquete") totalSesiones.toIntOrNull() ?: 10
                                        else if (usaSesiones) 1 else null,
                                    precioPaquete = if (usaSesiones && modalidadFinal == "Paquete") precioPaquete.toDoubleOrNull() else null,
                                    // Suelta vacía = el precio del servicio en la sede (como la web:
                                    // precioPorSesionAGuardar); antes valía 0.
                                    precioPorSesion = if (usaSesiones && modalidadFinal == "Sesión suelta")
                                        precioPorSesion.toDoubleOrNull() ?: precioBaseONull else null,
                                    // Vacío = precio de lista (igual que la web): unidades → cantidad ×
                                    // precio; servicio único → el precio base del servicio.
                                    // Con varios servicios: la suma (el servidor la vuelve a calcular).
                                    precioAcordado = if (lineas.size > 1) pe.saniape.app.data.staff.totalLineas(lineas)
                                    else if (esUnidades) pe.saniape.app.data.staff.acordadoUnidadesAlCrear(
                                        precioAcordado, cantidadUAGuardar, precioUnitario.toDoubleOrNull(),
                                    ) else precioAcordado.toDoubleOrNull()
                                        ?: if (esServUnico) precioBaseONull else null,
                                    diagnostico = diagnostico.trim().ifBlank { null },
                                    // La cita de la agenda cuenta aunque no esté en la lista
                                    // (una Consulta que evalúa, en flujos sin Evaluación).
                                    citaOrigenId = evaluacion?.id ?: citaOrigenId,
                                    // Medicación y próximo control: solo los que trae la plantilla
                                    // (indicaciones / "control en X días"), en todos los tipos. Sin
                                    // plantilla se llenan al editar, tras atender.
                                    medicacion = medicacion.trim().ifBlank { null },
                                    // Con protocolo de controles, el próximo lo programa el protocolo.
                                    proximoControl = proximoControl.takeIf { p.controlesDias.isEmpty() },
                                    cantidadUnidades = if (esUnidades) cantidadUAGuardar else null,
                                    precioUnitario = if (esUnidades) precioUnitario.toDoubleOrNull() else null,
                                    tecnicasSugeridas = plantilla?.tecnicasSesion?.takeIf { it.isNotBlank() },
                                    plantillaId = plantilla?.id,
                                    campaniaId = campaniaAplicada?.id,
                                    motivoPrecio = motivoPrecio.trim().ifBlank { null },
                                    // Desde una cita, la Sesión #1 ES esa cita: nunca se manda otra.
                                    primeraFecha = if (usaSesiones && conPrimera && !desdeCita) fechaPrimera else null,
                                    primeraHora = if (usaSesiones && conPrimera && !desdeCita) horaPrimera else null,
                                    tipo = tipoFinal,
                                    diagnosticoAprender = dxAprender,
                                    especialidadDiagnostico = p.especialidadId,
                                    indicacionesAntes = medicacionPlantilla,
                                    fechaInicio = if (esUnidades) null else fechaInicio,
                                    hallazgoIds = if (dentalCtx) piezasIds else emptyList(),
                                    vendidoPor = vendidoPor?.id?.takeIf {
                                        usaSesiones && modalidadFinal == "Paquete" &&
                                            it != (if (miTerapeutaId != null) miTerapeutaId else terapeuta?.id)
                                    },
                                )
    }

    fun crear() {
        // Un solo envío: un doble toque no crea (ni aprende) dos veces.
        if (enviado || unPaso?.ocupado == true) return
        val nuevo = armarNuevo() ?: return
        enviado = true
        onGuardar(nuevo)
    }

    // «Crear tratamiento y agendar cita»: con lo que falte en la cita, el de siempre.
    val agendaEnUnPaso = unPaso != null && unPaso.estado != pe.saniape.app.data.staff.EstadoCitaUnPaso.Estado.NO
    val puedeCrearYAgendar = puedeCrear && unPaso != null && !unPaso.ocupado &&
        unPaso.estado == pe.saniape.app.data.staff.EstadoCitaUnPaso.Estado.LISTO
    fun crearYAgendar() {
        // El doble toque lo frena quien agenda (ocupado): si la cita no se puede,
        // el formulario sigue abierto para corregirla y volver a tocar.
        if (!puedeCrearYAgendar) return
        val nuevo = armarNuevo() ?: return
        unPaso!!.onCrearYAgendar(nuevo)
    }
    // «✓ Se atendió ahora»: el paso corto que solo pide qué se hizo.
    var atendiendo by remember { mutableStateOf(false) }
    var queSeHizo by remember { mutableStateOf("") }
    val ofreceAtenderAhora = unPaso?.onAtenderAhora != null && unPaso.onCrearYAtender != null
    fun empezarAtendida(si: Boolean) { unPaso?.onAtenderAhora?.invoke(si); atendiendo = si }
    fun crearYAtender() {
        if (!puedeCrear || unPaso == null || unPaso.ocupado) return
        val nuevo = armarNuevo() ?: return
        unPaso.onCrearYAtender?.invoke(nuevo, queSeHizo.trim())
    }

    // Con el teclado abierto el cuerpo se achica y el botón Crear queda a la
    // vista: ver DialogoConTeclado (29/09/2026).
    pe.saniape.app.ui.DialogoConTeclado(onCancelar) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 720.dp).tourAncla("tratamiento_form")
                .clip(RoundedCornerShape(Sania.shape.lg.dp)).background(c.fondo),
        ) {
            // ── Header navy (el "negro" de la marca) ──────────────────────
            Row(Modifier.fillMaxWidth().background(c.navyDark).padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (renovacion != null) "📦 Nuevo paquete" else if (prefillPlan != null) "🎯 Tratamiento del plan" else "Nuevo tratamiento", color = c.sobreNavy, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        esUnidades -> "Por unidades · ${proc?.unidadLabel ?: "unidades"} × precio"
                        esServUnico -> "Servicio único · un solo acto"
                        esConsulta -> "Consulta médica · sin sesiones"
                        usaSesiones -> "Plan por sesiones"
                        else -> "Elige el servicio para empezar"
                    },
                    color = c.sobreNavy.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
            // Con el teclado abierto el pie puede quedar tapado: el botón sube acá.
            if (pe.saniape.app.ui.LocalTecladoEnDialogo.current) {
                // Desde «Nueva cita»: el mismo botón principal del pie (crear Y agendar).
                val habilitado = if (agendaEnUnPaso) puedeCrearYAgendar else puedeCrear && unPaso?.ocupado != true
                Box(
                    Modifier.clip(RoundedCornerShape(Sania.shape.md.dp))
                        .background(if (habilitado) c.sobreNavy else c.sobreNavy.copy(alpha = 0.35f))
                        .clickable(enabled = habilitado) { if (agendaEnUnPaso) crearYAgendar() else crear() }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(if (agendaEnUnPaso) "Crear y agendar" else if (esConsulta) "Crear consulta" else "Crear",
                        color = c.navyDark, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            }

            // ── Cuerpo scroll ─────────────────────────────────────────────
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                // 🧾 Atajo a un presupuesto (solo al crear; no en "Nuevo paquete").
                if (onArmarPresupuesto != null && renovacion == null) {
                    val accionesPresu = pe.saniape.app.ui.recordarAcciones()
                    val formaPresu = RoundedCornerShape(Sania.shape.sm.dp)
                    // iOS (guideline 3.1.1): bloqueado se informa, pero sin "Mejorar plan →" ni enlace.
                    val enlacePlan = presupuestoBloqueado && pe.saniape.app.data.permiteEnlacesDePago
                    Text(
                        if (presupuestoBloqueado) {
                            if (enlacePlan) "🔒 Presupuestos con precio de paquete — en Premium y Plus. Mejorar plan →"
                            else "🔒 Presupuestos con precio de paquete — en Premium y Plus."
                        }
                        else "🧾 ¿Lo está pensando o son varios servicios? Arma un presupuesto con precio de paquete y envíaselo.",
                        color = if (presupuestoBloqueado) c.textoSuave else c.texto, fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(formaPresu).background(c.chipBg)
                            .border(1.dp, c.lav, formaPresu)
                            .clickable(enabled = !presupuestoBloqueado || enlacePlan) {
                                if (presupuestoBloqueado) accionesPresu.abrirUrl("${pe.saniape.app.data.Supabase.SITE_URL}/suscripcion")
                                else onArmarPresupuesto(evaluacion?.id ?: citaOrigenId)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                // Bloque 1 · ATENCIÓN ─────────────────────────────────────
                Tarjeta(titulo = "Atención", icono = "🩺") {
                    // ⚡ Plantilla ("combo" de la clínica): autocompleta servicio + comercial + clínico.
                    // Solo las que tienen un servicio ACTIVO (las copiadas de la biblioteca nacen
                    // sin servicio hasta que la clínica le asigna uno) y no apagado en la sede.
                    val ofrecibles = pe.saniape.app.data.staff.plantillasOfrecibles(
                        plantillas, procsPermitidos,
                        apagadosEnSede = serviciosSede.filterValues { !it.second }.keys,
                    )
                    if (completo && ofrecibles.isNotEmpty()) {
                        Etq("⚡ Usar plantilla (opcional)")
                        SelectorLista(listOf<PlantillaRef?>(null) + ofrecibles, plantilla,
                            { it?.nombre ?: "Sin plantilla — armar manualmente" }, "Armar manualmente…") { pl ->
                            elegirPlantilla(pl)
                        }
                        avisoPlantilla?.let { av ->
                            Text("⚠ $av", color = c.error, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // ¿Nació de una evaluación? (primero — autocompleta especialidad y médico)
                    if (evaluaciones.isNotEmpty()) {
                        val pasoPrevio = pe.saniape.app.data.staff.nombrePasoPrevio(dentalCtx, null)
                        Etq("¿Nació de ${if (pasoPrevio.first().lowercaseChar() in "aeiouáéíóú") "una" else "un"} ${pasoPrevio.lowercase()}? (opcional)")
                        SelectorLista(evaluaciones, evaluacion,
                            { "$pasoPrevio ${it.fecha}" + (it.terapeutaNombre?.let { n -> " · $n" } ?: "") },
                            "Sin ${pasoPrevio.lowercase()} previo (viene directo)") { ev ->
                            evaluacion = ev
                            ev.especialidadId?.let { espId -> especialidad = especialidades.find { it.id == espId } ?: especialidad }
                            ev.terapeutaId?.let { tId -> terapeuta = terapeutas.find { it.id == tId } ?: terapeuta }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    if (verHc) {
                    Etq("Diagnóstico")
                    // Typeahead + chips como la web (TratamientoForm): las patologías de la
                    // especialidad del servicio (las personalizadas mandan) y lo aprendido
                    // en esa especialidad + su rubro. Sin servicio elegido, sin chips.
                    // Siempre los de la especialidad en pantalla: la del servicio o, sin servicio,
                    // la de la cita / la elegida (regla del 24/11/2026).
                    val espDx = proc?.especialidadId?.let { id -> especialidades.find { it.id == id } } ?: especialidad
                    val chipsDx = remember(espDx) {
                        espDx?.let {
                            pe.saniape.app.ui.clinica.chipsDeEspecialidad(
                                pe.saniape.app.ui.clinica.EspecialidadChips(it.nombre, chipsTipos = it.chipsTipos),
                            ).tipos
                        }.orEmpty()
                    }
                    // Sin servicio elegido: ni chips ni viaje (maxExtras = 0 no pide nada).
                    pe.saniape.app.ui.clinica.agenda.componentes.DiagnosticoInput(
                        value = diagnostico, onChange = { diagnostico = it }, opciones = chipsDx,
                        placeholder = "Diagnóstico que motiva este tratamiento",
                        especialidadId = proc?.especialidadId ?: especialidad?.id,
                        activo = proc != null || especialidad != null,
                    )
                    if (!diagnosticoPrevio.isNullOrBlank() || evaluacion != null) {
                        Text("🔍 Tomado de la evaluación — puedes ajustarlo", color = c.textoSuave, fontSize = 10.sp,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    }

                    if (especialidades.size > 1 && miTerapeutaId == null) {
                        Etq("Especialidad")
                        SelectorLista(especialidades, especialidad, { it.nombre }, "Elegir especialidad") { e ->
                            especialidad = e
                            terapeuta?.let { t -> if (e.id !in t.especialidadIds) terapeuta = null }
                            proc?.let { p -> if (p.especialidadId != null && p.especialidadId != e.id) proc = null }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Etq("Profesional que atenderá")
                    if (miTerapeutaId != null) {
                        SelectorBox("${terapeuta?.nombre ?: "Tú"} (tú)", bloqueado = true) {}
                    } else {
                        SelectorLista(terapeutasFiltrados, terapeuta, { it.nombre }, "Sin asignar") { t ->
                            terapeuta = t
                            proc?.let { p -> if (p.especialidadId != null && p.especialidadId !in t.especialidadIds) proc = null }
                        }
                    }
                    Spacer(Modifier.height(10.dp))

                    Etq("Servicio")
                    Column(Modifier.tourAncla("tratamiento_form.servicio", valor = proc?.nombre ?: "")) {
                        // Con buscador (sin tildes, palabras en cualquier orden) y el precio de
                        // lista en gris: con decenas de servicios ya no se recorre a ojo (web 24/10).
                        pe.saniape.app.ui.clinica.SelectorBuscable(
                            items = procsVisibles, elegido = proc, etiqueta = { it.nombre },
                            placeholder = if (especialidad == null && terId == null) "Elige especialidad o profesional" else "Seleccionar…",
                            onElegir = { proc = it },
                            // La sede que cobra en otra moneda: su precio propio; si no, el del catálogo.
                            detalle = { p ->
                                val precio = precioSedeDe(p.id) ?: p.precio.takeIf { mismaMonedaSede }
                                precio?.takeIf { it > 0 }?.let { pe.saniape.app.data.staff.formatearDinero(it, monedaSede) }
                            },
                        )
                    }
                }

                // ⚡ Promoción vigente (campañas): aplicar con un toque, como la web.
                // La campaña es una capa de precio — pisa los campos, nunca el precio base.
                val campsDelServicio = proc?.let { p ->
                    pe.saniape.app.data.staff.CatalogosCobroRepo.paraProcedimiento(campanias, p.id)
                } ?: emptyList()
                if (campsDelServicio.isNotEmpty() || campaniaAplicada != null) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Promoción vigente", icono = "⚡") {
                        campaniaAplicada?.let { ca ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                                    .background(c.chipBg).padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("⚡ ${ca.nombre}: ${ca.etiqueta()}", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (pe.saniape.app.data.staff.campaniaIncluyeEntrada(ca.alcance, ca.incluyeEntrada)) {
                                        val n = pe.saniape.app.data.staff.nombreCitaEntrada(pe.saniape.app.data.staff.StaffContextoRepo.actual?.flujo)
                                        Text("🩺 Incluye ${pe.saniape.app.data.staff.conArticulo(n)}: lo pagado en ella se descuenta al guardar el plan creado desde esa cita",
                                            color = c.teal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Text("✕ Quitar", color = c.error, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        // Quitar = volver a los precios del servicio (mismo prefill).
                                        campaniaAplicada = null
                                        proc?.let { p ->
                                            ponerCampos(camposServicio(p, modalidad).copy(cantidadUnidades = cantidadUnidades))
                                        }
                                    }.padding(4.dp))
                            }
                        }
                        if (campaniaAplicada == null) campsDelServicio.forEach { camp ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    .clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.fondo)
                                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(camp.nombre, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(camp.etiqueta(), color = c.textoSuave, fontSize = 11.sp)
                                    if (pe.saniape.app.data.staff.campaniaIncluyeEntrada(camp.alcance, camp.incluyeEntrada)) {
                                        val n = pe.saniape.app.data.staff.nombreCitaEntrada(pe.saniape.app.data.staff.StaffContextoRepo.actual?.flujo)
                                        Text("🩺 Incluye ${pe.saniape.app.data.staff.conArticulo(n)}: lo pagado en ella se descuenta al guardar el plan creado desde esa cita",
                                            color = c.teal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                Box(
                                    Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.navy)
                                        .clickable {
                                            // Port de aplicarCampania (web): a qué campo va el precio promo.
                                            val p = proc ?: return@clickable
                                            when (camp.tipo) {
                                                "paquete_fijo" -> {
                                                    modalidad = "Paquete"
                                                    camp.cantidad?.let { totalSesiones = it.toString() }
                                                    camp.precio?.let { precioPaquete = it.toString() }
                                                    precioAcordado = ""
                                                }
                                                "precio_fijo" -> when {
                                                    esUnidades -> { precioUnitario = (camp.precio ?: 0.0).toString(); precioAcordado = "" }
                                                    usaSesiones && modalidad == "Paquete" -> { precioPaquete = (camp.precio ?: 0.0).toString(); precioAcordado = "" }
                                                    usaSesiones -> { precioPorSesion = (camp.precio ?: 0.0).toString(); precioAcordado = "" }
                                                    else -> precioAcordado = (camp.precio ?: 0.0).toString()
                                                }
                                                else -> when {   // porcentaje / monto_fijo: descuentan el base
                                                    esUnidades -> { precioUnitario = camp.precioCon(precioUnitario.toDoubleOrNull() ?: precioBase).toString(); precioAcordado = "" }
                                                    usaSesiones && modalidad == "Paquete" -> { precioPaquete = camp.precioCon(precioPaquete.toDoubleOrNull() ?: 0.0).toString(); precioAcordado = "" }
                                                    usaSesiones -> { precioPorSesion = camp.precioCon(precioPorSesion.toDoubleOrNull() ?: precioBase).toString(); precioAcordado = "" }
                                                    else -> precioAcordado = camp.precioCon(precioBase).toString()
                                                }
                                            }
                                            campaniaAplicada = camp
                                        }.padding(horizontal = 14.dp, vertical = 7.dp),
                                ) { Text("Aplicar", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }

                // 🦷 Odontología: las piezas del odontograma y el odontograma ahí mismo (24/11/2026).
                if (dentalCtx) {
                    Spacer(Modifier.height(12.dp))
                    pe.saniape.app.ui.clinica.odontologia.PiezasDeTratamiento(
                        pacienteId = pacienteId, pacienteNombre = null,
                        procedimientoId = proc?.id, precioLista = precioBaseONull, moneda = moneda,
                        elegidas = piezasIds, onCambio = { piezasIds = it },
                        onUsarPrecio = if (esUnidades) null else { total -> precioAcordado = formatoNum(total) },
                        onServicioSugerido = { id -> procedimientos.find { it.id == id }?.let { proc = it } },
                        mapaDental = mapaDentalCtx,
                    )
                }

                // Bloque 2 · adaptado al tipo de servicio ─────────────────
                if (esUnidades) {
                    Spacer(Modifier.height(12.dp))
                    val etiquetaU = proc?.unidadLabel ?: "unidades"
                    Tarjeta(titulo = "Cobro por $etiquetaU", icono = "🔢") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Etq("Cantidad de $etiquetaU" + if (pe.saniape.app.data.staff.unidadSeCuentaAntes(proc?.unidadLabel)) "" else " — opcional")
                                CampoNum(cantidadUnidades) { cantidadUnidades = it }
                            }
                            Column(Modifier.weight(1f)) { Etq("Precio por unidad (${simboloMoneda(moneda)})"); CampoNum(precioUnitario) { precioUnitario = it } }
                        }
                        // Total en vivo (cantidad × precio unitario) — es el acordado por defecto.
                        val total = (pe.saniape.app.data.staff.cantidadUnidadesAGuardar(cantidadUnidades) ?: 0) *
                            (precioUnitario.toDoubleOrNull() ?: 0.0)
                        // Sin cantidad no hay total: se dice qué pasa con el cobro (es dinero).
                        if (pe.saniape.app.data.staff.cantidadUnidadesAGuardar(cantidadUnidades) == null && precioAcordado.toDoubleOrNull() == null) {
                            Text("⚠ Sin la cantidad el tratamiento queda con el precio por definir: en la cita se verá S/ 0 " +
                                "hasta que la completes (mapa de aplicación o editar el tratamiento).",
                                color = c.pend, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (total > 0) {
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .background(c.chipBg).padding(10.dp)) {
                                Text("Total: ${simboloMoneda(moneda)} ${if (total % 1.0 == 0.0) total.toInt() else total}",
                                    color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Etq("Precio acordado (${simboloMoneda(moneda)}) — opcional")
                        CampoNum(precioAcordado, ayuda = if (total > 0) "Vacío = total ${simboloMoneda(moneda)} ${formatoNum(total)}" else "Vacío = cantidad × precio") { precioAcordado = it }
                        Text("Solo si se negoció distinto al total (cantidad × precio).",
                            color = c.textoSuave, fontSize = 10.sp)
                    }
                } else if (esServUnico) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Servicio único", icono = "✨") {
                        Etq("Precio base del servicio")
                        SelectorBox(precioBaseONull?.let { "${simboloMoneda(moneda)} $it" } ?: "— (sin precio en esta sede)", bloqueado = true) {}
                        Spacer(Modifier.height(10.dp))
                        Etq(if (precioBaseONull == null) "Precio acordado (${simboloMoneda(moneda)})" else "Precio acordado (${simboloMoneda(moneda)}) — opcional")
                        // Vacío = se cobra la lista: se ve el precio como valor (web e2b218b7).
                        CampoNum(
                            precioAcordado, ayuda = precioBaseONull?.let { "${simboloMoneda(moneda)} ${formatoNum(it)}" },
                            ayudaComoValor = precioBaseONull != null,
                        ) { precioAcordado = it }
                        if (faltaPrecioMoneda) {
                            Text(avisoMoneda, color = c.error, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp))
                        }
                        if (precioBaseONull != null && precioAcordado.isBlank()) {
                            Text("Se cobra el precio de lista. Escribe otro si lo negocian.",
                                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        Text("El servicio se registra al realizarse (paso “Por hacer”).",
                            color = c.textoSuave, fontSize = 10.sp)
                    }
                    if (ofreceOtros && completo) {
                        Spacer(Modifier.height(12.dp))
                        FilaOtrosServicios(
                            filas = otrosServicios, onFilas = { otrosServicios = it },
                            candidatos = candidatosOtros, campanias = campanias, moneda = moneda,
                            precioPrincipal = precioAcordado.toDoubleOrNull() ?: precioBase,
                            duracionPrincipal = unPaso?.duracion ?: 30,
                            duracionFilaPorDefecto = unPaso?.duracion ?: 30,
                        )
                    }
                } else if (usaSesiones) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Pago del plan", icono = "💳") {
                        Etq("Modalidad de pago")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChipMod("📦", "Paquete", "Precio fijo por N sesiones", modalidad == "Paquete", Modifier.weight(1f)) { modalidad = "Paquete" }
                            ChipMod("🎫", "Suelta", "Se cobra por sesión", modalidad == "Sesión suelta", Modifier.weight(1f)) { modalidad = "Sesión suelta" }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (modalidad == "Paquete") {
                            val tarifs = proc?.tarifarios ?: emptyList()
                            if (tarifs.isNotEmpty()) {
                                Etq("Elegir paquete del tarifario")
                                SelectorLista(tarifs, null as TarifarioRef?,
                                    { "${it.cantidadSesiones} sesiones — ${simboloMoneda(moneda)} ${it.precioTotal}" },
                                    "Personalizado o manual…") { t -> totalSesiones = t.cantidadSesiones.toString(); precioPaquete = t.precioTotal.toString() }
                                Spacer(Modifier.height(8.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) { Etq("N° sesiones"); CampoNum(totalSesiones) { totalSesiones = it } }
                                Column(Modifier.weight(1f)) {
                                    Etq("Precio paquete")
                                    CampoNum(precioPaquete, ayuda = if (referenciaPaquete > 0) "Ej. ${formatoNum(referenciaPaquete)}" else null) { precioPaquete = it }
                                }
                            }
                            // Quién cerró la venta (comisión por venta): con 2+ profesionales.
                            // Vacío = la que atiende; casi siempre es la misma (como la web).
                            if (terapeutas.size > 1) {
                                val atiendeId = if (miTerapeutaId != null) miTerapeutaId else terapeuta?.id
                                val atiende = terapeutas.find { it.id == atiendeId }?.nombre
                                val misma = if (atiende != null) "La misma que atiende ($atiende)" else "La que atiende"
                                Spacer(Modifier.height(8.dp))
                                Etq("¿Quién cerró la venta?")
                                SelectorLista(
                                    listOf(TerapeutaConEsp("", misma, emptyList())) + terapeutas.filter { it.id != atiendeId },
                                    vendidoPor?.takeIf { it.id != atiendeId }, { it.nombre }, misma,
                                ) { t -> vendidoPor = t.takeIf { it.id.isNotEmpty() } }
                                Text("Para la comisión por venta del paquete.", color = c.textoSuave, fontSize = 11.sp)
                            }
                            if (faltaPrecioPaquete) {
                                Text("Pon el precio del paquete para poder crearlo. Si es gratis, escribe 0.",
                                    color = c.error, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                            Text("Puedes ajustar sesiones y precio; el tarifario solo los pre-llena.",
                                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        } else {
                            Etq("Precio por sesión")
                            CampoNum(precioPorSesion) { precioPorSesion = it }
                            if (faltaPrecioMoneda) {
                                Text(avisoMoneda, color = c.error, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 4.dp))
                            }
                            Text("Se cobra por cada sesión realizada.", color = c.textoSuave, fontSize = 10.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Etq("Precio acordado (${simboloMoneda(moneda)}) — opcional")
                        CampoNum(precioAcordado, ayuda = "Vacío = precio base") { precioAcordado = it }
                        Text("Solo si se negoció un precio distinto al base.", color = c.textoSuave, fontSize = 10.sp)
                    }
                } else if (esConsulta) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Consulta", icono = "📋") {
                        // La medicación/receta NO se pide al crear: el médico aún no atendió.
                        // Se registra al EDITAR el tratamiento, después de la atención.
                        Etq("Costo de la consulta (${simboloMoneda(moneda)}) — opcional")
                        CampoNum(precioAcordado, ayuda = "Ej. 80 — vacío si es gratis") { precioAcordado = it }
                        Text("Déjalo vacío si es gratis. La medicación y el próximo control se " +
                            "registran al editar, después de atender.", color = c.textoSuave, fontSize = 10.sp)
                    }
                }

                // ¿Por qué este precio? — SOLO cuando el acordado va a la BAJA respecto
                // de la referencia (auditoría de descuentos, igual que la web).
                val referencia = when {
                    esUnidades -> (cantidadUnidades.toIntOrNull() ?: 0) * (precioUnitario.toDoubleOrNull() ?: 0.0)
                    usaSesiones && modalidad == "Paquete" -> precioPaquete.toDoubleOrNull() ?: 0.0
                    else -> precioBase
                }
                val acordadoNum = precioAcordado.toDoubleOrNull() ?: 0.0
                val hayDescuento = referencia > 0 && acordadoNum > 0 && (referencia - acordadoNum) > 0.005
                if (hayDescuento) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "¿Por qué este precio?", icono = "💬") {
                        OutlinedTextField(colors = coloresCampoForm(), value = motivoPrecio,
                            onValueChange = { motivoPrecio = it.take(200) },
                            placeholder = { Text("Ej. Promoción acordada, ${LocalTerminologiaPaciente.current.paciente} frecuente…", color = c.textoSuave) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Queda registrado: ${simboloMoneda(moneda)} ${formatoNum(referencia)} → ${simboloMoneda(moneda)} ${formatoNum(acordadoNum)}",
                            color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }

                // Indicaciones y control que trajo la plantilla (editables; se guardan al crear
                // como medicación y próximo control, en cualquier tipo de tratamiento).
                if (verHc && proc != null && (verIndicaciones || medicacion.isNotBlank() || proximoControl != null)) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Indicaciones de la plantilla", icono = "💊") {
                        Etq("Medicación / cuidados")
                        // Chips + autocompletado que aprende (base del rubro del servicio + lo
                        // que la clínica escribe para esa especialidad). Se aprende al crear.
                        CampoConFrases(
                            label = "Medicación / cuidados", valor = medicacion,
                            onChange = { medicacion = it.take(2000) },
                            frases = frasesIndicaciones[pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES],
                            minLineas = 2, chipsVisibles = 6, mostrarEtiqueta = false,
                            campo = pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES,
                        )
                        if (proc?.controlesDias?.isNotEmpty() == true) {
                            Text("Los controles los programa el protocolo del servicio.",
                                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                        } else {
                        Spacer(Modifier.height(10.dp))
                        Etq("Próximo control")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                CajaSelectorForm(proximoControl ?: "Sin fecha") { mostrarFechaControl = true }
                            }
                            if (proximoControl != null) {
                                Text("✕", color = c.textoSuave, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { proximoControl = null }.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                        }
                    }
                }

                // Fecha de inicio (no aplica a unidades — igual que la web, donde el
                // protocolo de controles la gobierna).
                if (completo && proc != null && !esUnidades) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Fecha de inicio", icono = "📅") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) { CajaSelectorForm(fechaInicio) { mostrarFechaInicio = true } }
                            pe.saniape.app.ui.componentes.BotonAhora(
                                modo = pe.saniape.app.ui.componentes.ModoAhora.FECHA,
                                zona = ctxStaff?.zonaDeSede(sedeDestino),
                                onAhora = { a -> elegirFechaInicio(a.fecha) },
                            )
                        }
                        Text("Anterior si ya empezó, futura si está programado.",
                            color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }

                // PRIMERA SESIÓN en el mismo paso: sin esto había que crear el
                // tratamiento y después buscarlo para agendar (28/09/2026).
                if (unPaso != null) {
                    // 📅 La cita de «Nueva cita» (CitaUnPaso.kt): se ve y se ajusta aquí,
                    // y se agenda con el mismo toque que crea el tratamiento.
                    Spacer(Modifier.height(12.dp))
                    unPaso.bloque()
                    // Con otros servicios la cita se guarda con la duración de TODOS;
                    // el bloque muestra la del primero (revisión en pantalla 10/11).
                    val agregados = if (ofreceOtros) otrosServicios.filter { it.procedimientoId.isNotBlank() } else emptyList()
                    if (agregados.isNotEmpty()) {
                        Text(
                            "⏱ La cita se guarda con ${unPaso.duracion + agregados.sumOf { it.duracion }} min: " +
                                "${unPaso.duracion} del primer servicio" + agregados.joinToString("") { " + ${it.duracion}" } + ".",
                            color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                        )
                    }
                } else if (tipoTrat != null && desdeCita) {
                    // Desde la cita: esa cita es su Sesión #1 / su primera atención / su intervención.
                    val nombreCita = pe.saniape.app.data.staff.nombreCitaDelTratamiento(
                        pe.saniape.app.data.staff.modalidadAGuardar(tipoTrat, modalidad),
                    ).replaceFirstChar { it.uppercase() }
                    Spacer(Modifier.height(8.dp))
                    Text("$nombreCita es la cita que estás agendando: al crear, queda elegido en ella.",
                        color = c.textoSuave, fontSize = 11.sp)
                } else if (usaSesiones && completo) {
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = "Primera sesión", icono = "📅") {
                        Row(Modifier.fillMaxWidth().clickable { conPrimera = !conPrimera },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (conPrimera) "☑" else "☐", fontSize = 20.sp,
                                color = if (conPrimera) c.navy else c.textoSuave)
                            Spacer(Modifier.width(8.dp))
                            Text("Agendarla ahora", color = c.texto, fontWeight = FontWeight.SemiBold)
                        }
                        if (!conPrimera) {
                            Text("Sin fecha todavía: al crear te ofreceremos agendarla.",
                                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (conPrimera) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(Modifier.weight(1f)) { Etq("Fecha"); CajaSelectorForm(fechaPrimera) { mostrarFechaPrimera = true } }
                                Column(Modifier.weight(1f)) {
                                    // «Ahora» = lo mismo que elegir fecha y hora en los selectores.
                                    pe.saniape.app.ui.componentes.EtiquetaConAhora(
                                        zona = ctxStaff?.zonaDeSede(sedeDestino),
                                        onAhora = { a -> fechaPrimera = a.fecha; horaPrimera = a.hora; primeraTocada = true },
                                    ) { Etq("Hora") }
                                    CajaSelectorForm(horaPrimera) { mostrarHoraPrimera = true }
                                }
                            }
                            Text("Se crea la sesión #1 con su cita. Las siguientes se agendan como siempre.",
                                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                // Hoja única: lo demás, a un toque (sin perder lo escrito).
                if (!completo) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Más opciones (plantilla, fecha de inicio" +
                            (if (unPaso == null && usaSesiones) ", primera sesión" else "") +
                            (if (ofreceOtros) ", varios servicios" else "") + ") →",
                        color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .clickable { completo = true }.padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                }
            }

            // ── Footer fijo: Cancelar + Crear a ancho completo ────────────
            // Con el teclado abierto "Crear" ya está en la cabecera (no duplicar).
            if (!pe.saniape.app.ui.LocalTecladoEnDialogo.current && agendaEnUnPaso) {
                // Desde «Nueva cita» (CitaUnPaso.kt): el principal crea el tratamiento Y
                // guarda la cita; «Solo crear tratamiento», discreto, vuelve a la cita
                // como antes. Si la cita no se puede terminar aquí, el pie de siempre.
                val ocupado = unPaso?.ocupado == true
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
                if (atendiendo) {
                    // ✓ Se atendió ahora: lo único que falta es qué se hizo.
                    Column(
                        Modifier.fillMaxWidth().background(c.superficie).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("✓ Se atendió ahora", color = c.texto, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Se crea el tratamiento, la cita queda en hoy a esta hora y se cierra como atendida.",
                            color = c.textoSuave, fontSize = 12.sp)
                        OutlinedTextField(
                            colors = coloresCampoForm(), value = queSeHizo, onValueChange = { queSeHizo = it },
                            placeholder = { Text("¿Qué se hizo? Técnicas, zona, cómo respondió… (opcional)", color = c.textoSuave) },
                            modifier = Modifier.fillMaxWidth(), minLines = 3,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { empezarAtendida(false) }, enabled = !ocupado) {
                                Text("← Volver", color = c.textoSuave, fontWeight = FontWeight.Bold)
                            }
                            val habil = puedeCrear && !ocupado
                            Box(
                                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(Sania.shape.md.dp))
                                    .background(if (habil) c.ok else c.borde)
                                    .clickable(enabled = habil) { crearYAtender() }.padding(10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (ocupado) "Guardando…" else "✓ Guardar como atendida",
                                    color = if (habil || ocupado) androidx.compose.ui.graphics.Color.White else c.textoSuave,
                                    fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                } else
                Column(
                    Modifier.fillMaxWidth().background(c.superficie).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(onClick = onCancelar, enabled = !ocupado) {
                            Text("Cancelar", color = c.textoSuave, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp).tourAncla("tratamiento_form.guardar")
                                .clip(RoundedCornerShape(Sania.shape.md.dp))
                                .background(if (puedeCrearYAgendar) c.navy else if (ocupado) c.navy.copy(alpha = 0.5f) else c.borde)
                                .clickable(enabled = puedeCrearYAgendar) { crearYAgendar() }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (ocupado) "Guardando…" else "Crear tratamiento y agendar cita",
                                color = if (puedeCrearYAgendar || ocupado) c.sobreNavy else c.textoSuave,
                                fontWeight = FontWeight.Bold, fontSize = 14.sp, textAlign = TextAlign.Center,
                            )
                        }
                    }
                    val soloCrear = puedeCrear && !ocupado
                    if (ofreceAtenderAhora) {
                        // Tres caminos (02/12/2026, igual que la web): agendar · atendido ahora · solo crear.
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotonCaminoPie("✓ Se atendió ahora", soloCrear, Modifier.weight(1f)) { empezarAtendida(true) }
                            BotonCaminoPie("Solo crear tratamiento", soloCrear, Modifier.weight(1f)) { crear() }
                        }
                    } else Text(
                        "Solo crear tratamiento",
                        color = if (soloCrear) c.navy else c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .clickable(enabled = soloCrear) { crear() }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            } else if (!pe.saniape.app.ui.LocalTecladoEnDialogo.current) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
                Row(
                    Modifier.fillMaxWidth().background(c.superficie)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(onClick = onCancelar) { Text("Cancelar", color = c.textoSuave, fontWeight = FontWeight.Bold) }
                    Box(
                        Modifier.weight(1f).tourAncla("tratamiento_form.guardar").clip(RoundedCornerShape(Sania.shape.md.dp))
                            .background(if (puedeCrear) c.navy else c.borde)
                            .clickable(enabled = puedeCrear) { crear() }.padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (esConsulta) "Crear consulta" else "Crear tratamiento",
                            color = if (puedeCrear) c.sobreNavy else c.textoSuave, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

/** El cuerpo de `accion: crear` para un [TratamientoNuevo] (una sola fuente). */
private fun cuerpoDe(pacienteId: String, nuevo: TratamientoNuevo) = PacientesRepo.cuerpoCrearTratamiento(
    pacienteId = pacienteId, procedimientoId = nuevo.procedimientoId,
    terapeutaId = nuevo.terapeutaId, modalidad = nuevo.modalidad,
    totalSesiones = nuevo.totalSesiones, precioPaquete = nuevo.precioPaquete,
    precioPorSesion = nuevo.precioPorSesion, precioAcordado = nuevo.precioAcordado,
    diagnostico = nuevo.diagnostico, citaOrigenId = nuevo.citaOrigenId,
    medicacion = nuevo.medicacion, proximoControl = nuevo.proximoControl,
    cantidadUnidades = nuevo.cantidadUnidades, precioUnitario = nuevo.precioUnitario,
    tecnicasSugeridas = nuevo.tecnicasSugeridas,
    campaniaId = nuevo.campaniaId, motivoPrecio = nuevo.motivoPrecio,
    fechaInicio = nuevo.fechaInicio,
    primeraFecha = nuevo.primeraFecha, primeraHora = nuevo.primeraHora,
    hallazgoIds = nuevo.hallazgoIds,
    servicios = nuevo.servicios,
    avisarEvaluacionPendiente = nuevo.avisarEvaluacionPendiente,
    vendidoPor = nuevo.vendidoPor,
)

/**
 * Tras crear un tratamiento SIN su primera sesión (se desmarcó "Agendarla ahora",
 * o el tipo no la tiene: unidades / servicio único / consulta): agendar su
 * primera cita, prellenada con el profesional, la especialidad, el tratamiento
 * (servicio y "Sesión #N") y su sede. Requisito del dueño: siempre se ofrece.
 */
data class OfertaPrimeraCita(
    val tratamientoId: String,
    val pacienteId: String,
    val pacienteNombre: String?,
    val tipo: pe.saniape.app.data.staff.TipoTratamientoNuevo,
    val terapeutaId: String?,
    val especialidadId: String?,
    /** La sede que el servidor le puso al tratamiento (multisede); null = la de siempre. */
    val sedeId: String?,
    /** Fecha y hora propuestas (nunca pasadas: si ya cerró, el próximo día que atiende). */
    val fecha: String = pe.saniape.app.data.staff.hoyClinicaIso(),
    val hora: String = pe.saniape.app.ui.proximaHoraEnPunto(),
) {
    val titulo: String get() = pe.saniape.app.data.staff.textoAgendarPrimera(tipo)

    /** El formulario nativo de crear cita, prellenado. */
    fun prefill(): pe.saniape.app.ui.clinica.PrefillCita {
        return pe.saniape.app.ui.clinica.PrefillCita(
            tipo = pe.saniape.app.data.staff.tipoCitaPrimera(tipo),
            pacienteId = pacienteId, pacienteNombre = pacienteNombre,
            fecha = fecha, hora = hora,
            terapeutaId = terapeutaId, especialidadId = especialidadId,
            tratamientoId = tratamientoId, sedeId = sedeId,
        )
    }
}

/** Lo que dejó crear un tratamiento: si quedó creado y, si corresponde, la oferta de agendar. */
data class ResultadoCrearTratamiento(
    val creado: Boolean,
    val oferta: OfertaPrimeraCita? = null,
    /** El id del tratamiento creado (null si quedó en la cola offline o el servidor no lo dijo). */
    val tratamientoId: String? = null,
    /** Quedó en la cola offline: se creará al volver la señal (aún sin id). */
    val encolada: Boolean = false,
    /** El tratamiento existe, pero no todo se guardó (el servidor lo dijo y ya se avisó). */
    val parcial: Boolean = false,
)

/** El id del tratamiento creado: de la respuesta, o del rechazo PARCIAL (se creó, falló lo demás). */
private fun idCreado(r: pe.saniape.app.data.offline.ResultadoEscritura): String? =
    if (r.registrada) pe.saniape.app.data.staff.idDeRespuesta(r.cuerpo)
    else r.rechazo?.datos?.let { d ->
        (d["tratamientoId"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
            ?: pe.saniape.app.data.staff.idDeRespuesta(d)
    }

/**
 * Después de crear (con id): contar la plantilla, aprender el diagnóstico y las
 * indicaciones y armar la oferta. [encolada] = quedó en la cola offline: todavía
 * no existe (y puede rechazarse), así que no se aprende nada de lo que escribió.
 */
private suspend fun trasCrear(
    pacienteId: String, nuevo: TratamientoNuevo, nombrePaciente: String?, id: String?, primeraAgendada: Boolean,
    respuesta: kotlinx.serialization.json.JsonObject? = null, encolada: Boolean = false,
): OfertaPrimeraCita? {
    // El contador de la plantilla cuenta SOLO tratamientos guardados.
    nuevo.plantillaId?.let { runCatching { PacientesRepo.contarUsoPlantilla(it) } }
    if (!encolada) {
        aprenderDiagnosticoDe(nuevo, nombrePaciente)
        aprenderIndicacionesDe(nuevo, pacienteId, nombrePaciente)
    }
    if (!pe.saniape.app.data.staff.ofrecerAgendarTrasCrear(id, primeraAgendada) || id == null) return null
    return ofertaPrimeraCitaDe(
        tratamientoId = id, pacienteId = pacienteId, pacienteNombre = nombrePaciente, tipo = nuevo.tipo,
        terapeutaId = nuevo.terapeutaId, especialidadId = nuevo.especialidadDiagnostico,
        respuesta = respuesta,
    )
}

/** La oferta de agendar para un tratamiento recién creado (con multisede, lee su sede). */
suspend fun ofertaPrimeraCitaDe(
    tratamientoId: String, pacienteId: String, pacienteNombre: String?,
    tipo: pe.saniape.app.data.staff.TipoTratamientoNuevo, terapeutaId: String?, especialidadId: String?,
    /** La respuesta del crear: el servidor nuevo devuelve `sedeId` (sin él, se lee aparte). */
    respuesta: kotlinx.serialization.json.JsonObject? = null,
): OfertaPrimeraCita {
    val multiSede = pe.saniape.app.data.staff.StaffContextoRepo.actual?.multiSede == true
    val sede = when {
        !multiSede -> null
        respuesta?.containsKey("sedeId") == true ->
            (respuesta["sedeId"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
        else -> PacientesRepo.sedeDeTratamiento(tratamientoId)
    }
    // Propuesta según el horario de atención de su sede (o de la clínica), en su zona.
    val horario = pe.saniape.app.data.staff.parsearHorariosAtencion(PacientesRepo.horarioAtencionCrudo(sede))
    val a = pe.saniape.app.data.staff.ahoraEn(
        pe.saniape.app.data.staff.StaffContextoRepo.actual?.zonaDeSede(sede) ?: pe.saniape.app.data.staff.zonaActivaId(),
    )
    val (fecha, hora) = pe.saniape.app.data.staff.primeraSesionPropuesta(a.fecha, a.minutos, a.diaIdx, horario)
    return OfertaPrimeraCita(
        tratamientoId = tratamientoId, pacienteId = pacienteId, pacienteNombre = pacienteNombre, tipo = tipo,
        terapeutaId = terapeutaId, especialidadId = especialidadId, sedeId = sede, fecha = fecha, hora = hora,
    )
}

/**
 * Guarda el tratamiento del form (mismo endpoint y campos en TODOS los lugares
 * que lo crean: ficha, agenda, nuevo paquete). Avisa con su toast, cuenta el uso
 * de la plantilla y devuelve la oferta de agendar la primera cita si no se agendó.
 */
suspend fun guardarTratamientoNuevo(
    pacienteId: String, nuevo: TratamientoNuevo, nombrePaciente: String? = null,
    /** El aviso de éxito si no es el de siempre (desde la cita: "esta cita será su Sesión #1"). */
    textoExito: String? = null,
    /**
     * false = sin el aviso de éxito: lo da quien llama al terminar (crear y agendar
     * la cita en un toque, un solo aviso). Los errores se avisan igual.
     */
    avisarExito: Boolean = true,
): ResultadoCrearTratamiento {
    val r = PacientesRepo.crearTratamientoDetalle(cuerpoDe(pacienteId, nuevo))
    val id = idCreado(r)
    if (!r.registrada && id == null) {
        pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo crear el tratamiento")
        return ResultadoCrearTratamiento(creado = false)
    }
    when {
        // Parcial: el tratamiento existe, falló su primera sesión (o sus regalos): el texto del servidor lo dice.
        !r.registrada -> pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "El tratamiento se creó, pero no todo se guardó")
        r.encolada -> Unit   // la cola ya avisó ("se registrará al volver la señal")
        !avisarExito -> Unit
        nuevo.primeraFecha != null -> pe.saniape.app.ui.Toaster.exito("Tratamiento creado con su primera sesión")
        else -> pe.saniape.app.ui.Toaster.exito(textoExito ?: "Tratamiento creado")
    }
    // Campaña con «incluye la evaluación»: si no se pudo descontar (o se descontará al
    // cobrarla), el servidor lo dice en `avisoEntrada`.
    ((r.cuerpo?.get("avisoEntrada")) as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        ?.takeIf { it.isNotBlank() }?.let { pe.saniape.app.ui.Toaster.info(it) }
    // En la cola offline aún no hay id: no hay qué agendar todavía.
    val oferta = trasCrear(pacienteId, nuevo, nombrePaciente, if (r.encolada) null else id,
        primeraAgendada = r.registrada && nuevo.primeraFecha != null, respuesta = r.cuerpo ?: r.rechazo?.datos,
        encolada = r.encolada)
    return ResultadoCrearTratamiento(
        creado = true, oferta = oferta, tratamientoId = if (r.encolada) null else id, encolada = r.encolada,
        parcial = !r.registrada,
    )
}

/**
 * "Crear tratamiento con este plan" (evaluación psicológica): se crea por el
 * camino de SIEMPRE (`/api/staff/tratamiento/accion`, `crear`) pero directo,
 * para leer el `id` y atarlo al plan (`/plan-tratamiento`: "✓ Tratamiento
 * creado" y los objetivos a objetivos_tratamiento). Sin señal no se crea (no
 * habría id que atar).
 */
suspend fun crearTratamientoDelPlan(
    pacienteId: String, nuevo: TratamientoNuevo, evaluacionId: String, nombrePaciente: String? = null,
): ResultadoCrearTratamiento {
    val cuerpo = cuerpoDe(pacienteId, nuevo)
    val r = pe.saniape.app.ui.conIndicador { pe.saniape.app.data.staff.EvaluacionPsicoRepo.crearTratamientoConId(cuerpo) }
    if (!r.registrada) {
        pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo crear el tratamiento")
        return ResultadoCrearTratamiento(creado = false)
    }
    val id = pe.saniape.app.data.staff.idDeRespuesta(r.cuerpo)
    val atado = id != null && pe.saniape.app.data.staff.EvaluacionPsicoRepo.vincularPlan(evaluacionId, id).registrada
    if (atado) pe.saniape.app.ui.Toaster.exito("Tratamiento creado con el plan de la evaluación")
    else pe.saniape.app.ui.Toaster.error("Se creó el tratamiento, pero no se pudo marcar en el plan de la evaluación")
    val oferta = trasCrear(pacienteId, nuevo, nombrePaciente, id, primeraAgendada = nuevo.primeraFecha != null, respuesta = r.cuerpo)
    return ResultadoCrearTratamiento(creado = true, oferta = oferta)
}

/**
 * "📅 Agendar la primera sesión / la cita": se ofrece al terminar de crear un
 * tratamiento sin su primera cita. "Agendar" abre el formulario nativo de crear
 * cita, prellenado ([OfertaPrimeraCita.prefill]).
 */
@Composable
fun DialogoAgendarPrimera(
    oferta: OfertaPrimeraCita,
    onAgendar: (pe.saniape.app.ui.clinica.PrefillCita) -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val sesiones = oferta.tipo == pe.saniape.app.data.staff.TipoTratamientoNuevo.SESIONES
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(oferta.titulo, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                if (sesiones) "El tratamiento quedó creado sin sesiones agendadas. ¿Agendamos la primera ahora? " +
                    "Se abre la cita con el profesional y el tratamiento ya puestos; eliges fecha y hora."
                else "El tratamiento quedó creado. ¿Agendamos su cita ahora? Se abre con el profesional y el " +
                    "tratamiento ya puestos; eliges fecha y hora.",
                color = c.textoSuave, fontSize = 13.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = { onAgendar(oferta.prefill()) }) {
                Text("Agendar", color = c.navy, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCerrar) { Text("Ahora no", color = c.textoSuave) } },
        containerColor = c.superficie,
    )
}

/** "80" o "79.50" — para mostrar montos sin colas de decimales. */
private fun formatoNum(n: Double): String =
    if (n % 1.0 == 0.0) n.toInt().toString() else {
        val cent = kotlin.math.round(n * 100).toLong()
        "${cent / 100}.${(cent % 100).toString().padStart(2, '0')}"
    }

/** Tarjeta de sección con título e ícono — agrupa campos relacionados. */
@Composable
private fun Tarjeta(titulo: String, icono: String, contenido: @Composable () -> Unit) {
    val c = Sania.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
            Text(icono, fontSize = 15.sp)
            Spacer(Modifier.width(7.dp))
            Text(titulo, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        contenido()
    }
}

/** Ampliar tratamiento: +sesiones, +monto opcional, nota. */
@Composable
fun ModalAmpliarTratamiento(
    t: pe.saniape.app.data.staff.TratamientoPaciente,
    onCancelar: () -> Unit,
    onConfirmar: (sesionesExtra: Int, montoExtra: Double, nota: String?) -> Unit,
    /** Las que sugirió «💡 Analizar evolución» (se pueden cambiar). null = vacío. */
    sesionesSugeridas: Int? = null,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    var sesiones by remember { mutableStateOf(sesionesSugeridas?.toString() ?: "") }
    var monto by remember { mutableStateOf("") }
    var nota by remember { mutableStateOf("") }
    // Precio de lista de la ampliación (como la web): N × el precio de la sesión.
    val n = sesiones.toIntOrNull() ?: 0
    val unitario = (if (t.esSuelta) t.precioPorSesion else t.precioBase)?.takeIf { it > 0 }
    val lista = if (n > 0 && (t.modalidad == "Paquete" || t.esSuelta)) unitario?.let { kotlin.math.round(it * n * 100) / 100 } else null
    // A un precio distinto al de lista, el motivo es obligatorio (DALU, 01/11).
    val motivoObligatorio = pe.saniape.app.data.staff.motivoAmpliacionObligatorio(lista, monto.toDoubleOrNull() ?: 0.0)
    val valido = n > 0 && !(motivoObligatorio && nota.isBlank())
    DialogoForm(
        titulo = "Ampliar tratamiento",
        subtitulo = t.procedimiento ?: "Tratamiento",
        textoAccion = "Ampliar",
        accionHabilitada = valido,
        onCancelar = onCancelar,
        onAccion = {
            val n = sesiones.toIntOrNull() ?: 0
            if (n > 0) onConfirmar(n, monto.toDoubleOrNull() ?: 0.0, nota.trim().ifBlank { null })
        },
    ) {
        TarjetaForm(titulo = "Sesiones adicionales", icono = "➕") {
            Text("Quedará en ${t.totalSesiones} + las que agregues.", color = c.textoSuave, fontSize = 11.sp,
                modifier = Modifier.padding(bottom = 10.dp))
            // Sesión suelta: ampliar es pactar N sesiones por un monto; el pacto
            // cubre sus N sesiones. Así se registra una CORTESÍA (como la web).
            if (t.esSuelta) {
                Text("🎁 ¿Sesiones de cortesía? Amplía +N sesiones por ${simboloMoneda(moneda)} 0: quedan dentro de lo pactado y no generan deuda. " +
                    "Poner costo 0 en una sesión no la hace gratis: se cobra al precio de la sesión.",
                    color = c.texto, fontSize = 11.sp,
                    modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.chipBg).padding(horizontal = 10.dp, vertical = 8.dp))
            }
            EtqForm("Sesiones adicionales"); CampoNum(sesiones) { sesiones = it }
            Spacer(Modifier.height(10.dp))
            EtqForm("Monto adicional (${simboloMoneda(moneda)}) — opcional"); CampoNum(monto) { monto = it }
            Spacer(Modifier.height(10.dp))
            EtqForm(if (motivoObligatorio) "Motivo / acuerdo — obligatorio (no es el precio de lista; se verá en los pagos)" else "Motivo / acuerdo — opcional")
            OutlinedTextField(colors = coloresCampoForm(), value = nota, onValueChange = { nota = it }, minLines = 2,
                modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Lo que manda la corrección del Admin (además de sesiones/precios del editar de siempre). */
data class CorreccionTratamiento(
    val totalSesiones: Int?, val precioPaquete: Double?, val precioPorSesion: Double?, val precioAcordado: Double?,
    val cantidadUnidades: Int?, val precioUnitario: Double?,
    val diagnostico: String, val terapeutaId: String?,
)

/**
 * Editar tratamiento: N° sesiones + precios (según modalidad).
 * Con [onCorregir] (solo el ADMIN sobre un tratamiento cerrado o de una ficha de
 * baja) muestra el aviso "Estás corrigiendo un registro cerrado" y suma diagnóstico
 * y profesional; sin él, es exactamente el modal de siempre.
 */
@Composable
fun ModalEditarTratamiento(
    t: pe.saniape.app.data.staff.TratamientoPaciente,
    onCancelar: () -> Unit,
    onGuardar: (totalSesiones: Int?, precioPaquete: Double?, precioPorSesion: Double?, precioAcordado: Double?,
                diagnostico: String?, medicacion: String?, proximoControl: String?,
                cantidadUnidades: Int?, precioUnitario: Double?) -> Unit,
    onCorregir: ((CorreccionTratamiento) -> Unit)? = null,
    /**
     * Pago único SIN atender: guardar con su lista COMPLETA de servicios (la
     * primera, el principal; una sola = vuelve a ser de un servicio). null = la
     * fila «＋ Agregar otro servicio» no se ofrece.
     */
    onGuardarConServicios: ((List<pe.saniape.app.data.staff.LineaServicio>) -> Unit)? = null,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    val correccion = onCorregir != null
    // ── Varios servicios (gemelo de `editaLineas` en la web) ──
    val mapaDental = pe.saniape.app.data.staff.StaffContextoRepo.actual?.mapaDental ?: pe.saniape.app.data.staff.MapaDental()
    val editaServicios = !correccion && onGuardarConServicios != null && t.esServicioUnico &&
        t.sesionesCompletadas == 0 && t.estado == "Activo" && t.procedimientoId != null &&
        !(mapaDental.activo && pe.saniape.app.data.staff.esServicioDental(t.especialidadId, mapaDental))
    var procsE by remember { mutableStateOf<List<ProcedimientoRef>>(emptyList()) }
    var campaniasE by remember { mutableStateOf<List<pe.saniape.app.data.staff.CampaniaApp>>(emptyList()) }
    if (editaServicios) LaunchedEffect(Unit) {
        procsE = runCatching { PacientesRepo.procedimientos() }.getOrDefault(emptyList())
        campaniasE = runCatching { pe.saniape.app.data.staff.CatalogosCobroRepo.campaniasVigentes() }.getOrDefault(emptyList())
    }
    val candidatosE = pe.saniape.app.data.staff.candidatosOtroServicio(procsE, procsE.find { it.id == t.procedimientoId })
    var filasE by remember {
        mutableStateOf(t.servicios.drop(1).map { FilaOtroServicio(it.procedimientoId, formatoNum(it.precioAcordado), it.duracion ?: 30) })
    }
    val verHcC = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current
    var diagnosticoC by remember { mutableStateOf(t.diagnostico ?: "") }
    var terapeutaC by remember { mutableStateOf(t.terapeutaId) }
    var terapeutasC by remember { mutableStateOf<List<pe.saniape.app.data.staff.RefNombre>?>(null) }
    if (correccion) LaunchedEffect(Unit) {
        terapeutasC = runCatching { pe.saniape.app.data.staff.PacientesRepo.terapeutasActivos() }.getOrDefault(emptyList())
    }
    var totalSesiones by remember { mutableStateOf(t.totalSesiones.toString()) }
    var precioPaquete by remember { mutableStateOf(t.precioPaquete?.toString() ?: "") }
    var precioPorSesion by remember { mutableStateOf(t.precioPorSesion?.toString() ?: "") }
    // Con varios servicios el acordado del tratamiento es la suma: si se editan sus
    // servicios, el campo es el del PRINCIPAL; si no (ya atendido, corrección), el total.
    var precioAcordado by remember {
        mutableStateOf(
            t.servicios.firstOrNull()?.takeIf { editaServicios }?.precioAcordado?.let { formatoNum(it) }
                ?: t.precioAcordado?.toString() ?: "",
        )
    }
    var cantidadUnidades by remember { mutableStateOf(t.cantidadUnidades?.toString() ?: "") }
    var precioUnitario by remember { mutableStateOf(t.precioUnitario?.toString() ?: "") }
    val esPaquete = t.modalidad == "Paquete"
    val esUnidades = t.tipo == pe.saniape.app.data.staff.TipoTratamiento.UNIDADES
    /** La lista a guardar; null = no se tocan los servicios (guardado de siempre). */
    fun serviciosAGuardar(): List<pe.saniape.app.data.staff.LineaServicio>? {
        if (!editaServicios) return null
        val principal = pe.saniape.app.data.staff.LineaServicio(
            procedimientoId = t.procedimientoId ?: return null, nombre = null, precioLista = t.precioBase,
            precioAcordado = precioAcordado.toDoubleOrNull() ?: t.precioBase ?: 0.0,
            duracion = t.servicios.firstOrNull()?.duracion,
        )
        val lineas = pe.saniape.app.data.staff.lineasDelFormulario(principal, filasE, procsE, campaniasE)
        return when {
            lineas.isNotEmpty() -> lineas
            t.servicios.size > 1 -> listOf(principal)   // se quitaron todos: vuelve a ser de un servicio
            else -> null
        }
    }
    // No se puede bajar el N° de sesiones por debajo de las ya completadas.
    val nuevoTotal = totalSesiones.toIntOrNull() ?: 0
    val errorSesiones = !t.esConsulta && !esUnidades && !t.esServicioUnico && nuevoTotal < t.sesionesCompletadas

    Dialog(onDismissRequest = onCancelar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 720.dp)
                .clip(RoundedCornerShape(Sania.shape.lg.dp)).background(c.fondo),
        ) {
            // Header navy (mismo formato que crear)
            Column(Modifier.fillMaxWidth().background(c.navyDark).padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("Editar tratamiento", color = c.sobreNavy, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(t.procedimiento ?: "Tratamiento", color = c.sobreNavy.copy(alpha = 0.7f),
                    fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }

            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (correccion) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.pendBg)
                        .padding(Sania.dim.md)) {
                        Text("⚠ ${pe.saniape.app.data.staff.AVISO_CORRECCION}", color = c.pend, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(pe.saniape.app.data.staff.DETALLE_CORRECCION, color = c.pend, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Tarjeta(titulo = if (verHcC) "Datos clínicos" else "Profesional", icono = "🩺") {
                        // Sin 'historia_clinica' el diagnóstico no se ve (viaja el de siempre).
                        if (verHcC) {
                            Etq("Diagnóstico")
                            OutlinedTextField(colors = coloresCampoForm(), value = diagnosticoC, onValueChange = { diagnosticoC = it },
                                minLines = 2, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                        }
                        Etq("Profesional")
                        val lista = terapeutasC
                        if (lista == null) Text("Cargando…", color = c.textoSuave, fontSize = 12.sp)
                        else lista.forEach { ter ->
                            val elegido = ter.id == terapeutaC
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                    .background(if (elegido) c.navy.copy(alpha = 0.12f) else c.fondo)
                                    .border(1.dp, if (elegido) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                    .clickable { terapeutaC = ter.id }.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) { Text((if (elegido) "✓ " else "") + ter.nombre, color = c.texto, fontSize = 13.sp) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                // Estado actual (lo realizado no se pierde)
                if (t.sesionesCompletadas > 0) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.chipBg)
                        .padding(Sania.dim.md)) {
                        Text("Ya realizadas: ${t.sesionesCompletadas} sesión(es). El total no puede ser menor.",
                            color = c.texto, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (esUnidades) {
                    val etiquetaU = t.unidadLabel ?: "unidades"
                    Tarjeta(titulo = "Cobro por $etiquetaU", icono = "🔢") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) { Etq("Cantidad de $etiquetaU"); CampoNum(cantidadUnidades) { cantidadUnidades = it } }
                            Column(Modifier.weight(1f)) { Etq("Precio por unidad (${simboloMoneda(moneda)})"); CampoNum(precioUnitario) { precioUnitario = it } }
                        }
                        Spacer(Modifier.height(10.dp))
                        Etq("Precio acordado (${simboloMoneda(moneda)})"); CampoNum(precioAcordado) { precioAcordado = it }
                        Text("El acordado manda sobre cantidad × precio si se negoció distinto.",
                            color = c.textoSuave, fontSize = 10.sp)
                    }
                } else if (t.esServicioUnico) {
                    Tarjeta(titulo = "Servicio único", icono = "✨") {
                        Etq(if (editaServicios && (t.servicios.size > 1 || filasE.isNotEmpty())) "Precio acordado del primer servicio (${simboloMoneda(moneda)})"
                            else if (t.servicios.size > 1) "Precio acordado — total (${simboloMoneda(moneda)})"
                            else "Precio acordado (${simboloMoneda(moneda)})")
                        CampoNum(precioAcordado) { precioAcordado = it }
                        Text("Precio base del servicio: ${simboloMoneda(moneda)} ${t.precioBase ?: 0.0}.",
                            color = c.textoSuave, fontSize = 10.sp)
                    }
                    if (editaServicios) {
                        Spacer(Modifier.height(12.dp))
                        FilaOtrosServicios(
                            filas = filasE, onFilas = { filasE = it },
                            candidatos = candidatosE, campanias = campaniasE, moneda = moneda,
                            precioPrincipal = precioAcordado.toDoubleOrNull() ?: t.precioBase ?: 0.0,
                            duracionPrincipal = t.servicios.firstOrNull()?.duracion ?: 30,
                            duracionFilaPorDefecto = 30,
                            conMinutos = false,
                        )
                    }
                } else if (!t.esConsulta) {
                    Tarjeta(titulo = "Plan por sesiones", icono = if (esPaquete) "📦" else "🎫") {
                        Etq("N° de sesiones"); CampoNum(totalSesiones) { totalSesiones = it }
                        if (errorSesiones) Text("⚠ No puede ser menor a ${t.sesionesCompletadas} (ya completadas).",
                            color = c.error, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        Spacer(Modifier.height(10.dp))
                        if (esPaquete) { Etq("Precio del paquete"); CampoNum(precioPaquete) { precioPaquete = it } }
                        else { Etq("Precio por sesión"); CampoNum(precioPorSesion) { precioPorSesion = it } }
                        Spacer(Modifier.height(10.dp))
                        Etq("Precio acordado (${simboloMoneda(moneda)}) — opcional"); CampoNum(precioAcordado) { precioAcordado = it }
                        Text("Solo si se negoció un precio distinto al base.", color = c.textoSuave, fontSize = 10.sp)
                    }
                } else {
                    // EDITAR (ajuste administrativo) = solo el costo. Lo clínico (diagnóstico/
                    // medicación/próximo control) se registra en "Registrar atención" (paso Control).
                    Tarjeta(titulo = "Ajuste de la consulta", icono = "💲") {
                        Etq("Costo de la consulta (${simboloMoneda(moneda)})"); CampoNum(precioAcordado) { precioAcordado = it }
                        Text("El diagnóstico, medicación y próximo control se registran al atender " +
                            "(paso “Control” del recorrido).", color = c.textoSuave, fontSize = 10.sp)
                    }
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
            Row(
                Modifier.fillMaxWidth().background(c.superficie).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = onCancelar) { Text("Cancelar", color = c.textoSuave, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(Sania.shape.md.dp))
                        .background(if (errorSesiones) c.borde else c.navy)
                        .clickable(enabled = !errorSesiones) {
                            val esSesiones = !t.esConsulta && !esUnidades && !t.esServicioUnico
                            if (onCorregir != null) {
                                onCorregir(CorreccionTratamiento(
                                    totalSesiones = if (esSesiones) totalSesiones.toIntOrNull() else null,
                                    precioPaquete = if (esSesiones && esPaquete) precioPaquete.toDoubleOrNull() else null,
                                    precioPorSesion = if (esSesiones && !esPaquete) precioPorSesion.toDoubleOrNull() else null,
                                    precioAcordado = precioAcordado.toDoubleOrNull(),
                                    cantidadUnidades = if (esUnidades) cantidadUnidades.toIntOrNull() else null,
                                    precioUnitario = if (esUnidades) precioUnitario.toDoubleOrNull() else null,
                                    diagnostico = diagnosticoC.trim(),
                                    terapeutaId = terapeutaC,
                                ))
                                return@clickable
                            }
                            serviciosAGuardar()?.let { lineas ->
                                onGuardarConServicios?.invoke(lineas)
                                return@clickable
                            }
                            onGuardar(
                                if (esSesiones) totalSesiones.toIntOrNull() else null,
                                if (esSesiones && esPaquete) precioPaquete.toDoubleOrNull() else null,
                                if (esSesiones && !esPaquete) precioPorSesion.toDoubleOrNull() else null,
                                precioAcordado.toDoubleOrNull(),
                                // Editar = solo costo; lo clínico va en "Registrar atención".
                                null, null, null,
                                if (esUnidades) cantidadUnidades.toIntOrNull() else null,
                                if (esUnidades) precioUnitario.toDoubleOrNull() else null,
                            )
                        }.padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Guardar cambios", color = if (errorSesiones) c.textoSuave else c.sobreNavy,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

/** Lo que se guarda al editar una consulta (cita + clínico + costo en un solo modal). */
data class EdicionConsulta(
    val fecha: String, val hora: String,
    val diagnostico: String, val medicacion: String, val proximoControl: String, val costo: Double?,
)

/**
 * Editar una consulta/control TODO en un solo modal (sin confundir "editar cita" vs
 * "registrar atención"): la cita (fecha/hora), lo clínico (diagnóstico/medicación/próximo
 * control) y el costo. Llega tanto desde el ✏ de la bolita como desde "Registrar atención".
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ModalEditarConsulta(
    t: pe.saniape.app.data.staff.TratamientoPaciente,
    cita: pe.saniape.app.data.staff.CitaHito?,   // la cita de la consulta (fecha/hora), si existe
    esGestor: Boolean,
    puedePagos: Boolean,
    onCancelar: () -> Unit,
    onGuardar: (EdicionConsulta) -> Unit,
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    val verHc = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current
    var fecha by remember { mutableStateOf(cita?.fecha ?: "") }
    var hora by remember { mutableStateOf(cita?.hora ?: "09:00") }
    var diagnostico by remember { mutableStateOf(t.diagnostico ?: "") }
    var medicacion by remember { mutableStateOf(t.medicacion ?: "") }
    var proximoControl by remember { mutableStateOf(t.proximoControl ?: "") }
    var costo by remember { mutableStateOf(t.precioAcordado?.toString() ?: "") }
    // 💊 Indicaciones que aprenden (base del rubro + lo de la especialidad de la
    // consulta). Se aprenden al guardar (PantallaFichaPaciente), solo lo nuevo.
    val frasesIndicaciones = recordarFrasesCampos(
        listOf(pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES),
        especialidadId = t.especialidadId,
        rubro = pe.saniape.app.data.staff.StaffContextoRepo.actual.rubroFrasesDe(t.especialidadId),
    )
    var mostrarFechaCita by remember { mutableStateOf(false) }
    var mostrarHoraCita by remember { mutableStateOf(false) }
    var mostrarProxControl by remember { mutableStateOf(false) }
    var enviadoConsulta by remember { mutableStateOf(false) }

    fun msISO(ms: Long): String {
        val d = kotlinx.datetime.Instant.fromEpochMilliseconds(ms).toLocalDateTime(kotlinx.datetime.TimeZone.UTC).date
        return "${d.year}-${d.monthNumber.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
    }

    if (mostrarFechaCita || mostrarProxControl) {
        val esCita = mostrarFechaCita
        // Abre en la fecha que ya tiene el campo (la de la cita o el próximo control).
        val estadoP = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(if (esCita) fecha else proximoControl))
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarFechaCita = false; mostrarProxControl = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoP.selectedDateMillis?.let { ms -> if (esCita) fecha = msISO(ms) else proximoControl = msISO(ms) }
                    mostrarFechaCita = false; mostrarProxControl = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { TextButton(onClick = { mostrarFechaCita = false; mostrarProxControl = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { androidx.compose.material3.DatePicker(state = estadoP) }
    }
    if (mostrarHoraCita) {
        val p = hora.split(":")
        val estadoP = androidx.compose.material3.rememberTimePickerState(
            initialHour = p.getOrNull(0)?.toIntOrNull() ?: 9, initialMinute = p.getOrNull(1)?.toIntOrNull() ?: 0, is24Hour = pe.saniape.app.data.FormatoHora.es24)
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { mostrarHoraCita = false },
            confirmButton = {
                TextButton(onClick = {
                    hora = "${estadoP.hour.toString().padStart(2, '0')}:${estadoP.minute.toString().padStart(2, '0')}"
                    mostrarHoraCita = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { TextButton(onClick = { mostrarHoraCita = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { androidx.compose.material3.TimePicker(state = estadoP) } }
    }

    fun guardar() {
        // Un solo envío: un doble toque no guarda (ni aprende) dos veces.
        if (enviadoConsulta) return
        enviadoConsulta = true
        onGuardar(EdicionConsulta(
            fecha = fecha.trim(), hora = hora.trim(),
            diagnostico = diagnostico.trim(), medicacion = medicacion.trim(),
            proximoControl = proximoControl.trim(), costo = costo.toDoubleOrNull(),
        ))
    }

    // DialogoForm (Android 16): con el teclado abierto el cuerpo se achica y
    // "Guardar" pasa a la cabecera; el autocompletado de las indicaciones queda
    // a la vista encima del teclado.
    DialogoForm(
        titulo = "Editar consulta",
        subtitulo = t.procedimiento ?: "Consulta",
        textoAccion = "Guardar",
        accionHabilitada = !enviadoConsulta,
        onCancelar = onCancelar,
        onAccion = { guardar() },
    ) {
        // Cita: fecha/hora (solo si la consulta tiene una cita).
        if (cita != null) {
            Tarjeta(titulo = "Cita", icono = "📅") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Etq("Fecha")
                        SelectorCajita(fecha.ifBlank { "Elegir…" }) { mostrarFechaCita = true }
                    }
                    Column(Modifier.weight(1f)) {
                        pe.saniape.app.ui.componentes.EtiquetaConAhora(
                            zona = t.sedeId?.let { pe.saniape.app.ui.componentes.zonaParaAhora(it) },
                            onAhora = { a -> fecha = a.fecha; hora = a.hora },
                        ) { Etq("Hora") }
                        SelectorCajita(pe.saniape.app.ui.hora12(hora)) { mostrarHoraCita = true }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Tarjeta(titulo = "Atención", icono = "📝") {
            // Diagnóstico y medicación son clínicos: sin 'historia_clinica' no se ven
            // (se guardan los de siempre, sin tocarlos). Fecha, control y costo, sí.
            if (verHc) {
            Etq("Diagnóstico")
            OutlinedTextField(colors = coloresCampoForm(), value = diagnostico, onValueChange = { diagnostico = it },
                placeholder = { Text("Hallazgos / diagnóstico", color = c.textoSuave) },
                minLines = 2, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Etq("Medicación / receta")
            CampoConFrases(
                label = "Medicación / receta", valor = medicacion, onChange = { medicacion = it.take(2000) },
                frases = frasesIndicaciones[pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES],
                placeholder = "Indicaciones, receta…", minLineas = 2, chipsVisibles = 6, mostrarEtiqueta = false,
                campo = pe.saniape.app.data.staff.ClaveFrase.TRATAMIENTO_INDICACIONES,
            )
            Spacer(Modifier.height(10.dp))
            }
            Etq("Próximo control (opcional)")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SelectorCajita(proximoControl.ifBlank { "📅 Elegir fecha…" }, vacio = proximoControl.isBlank()) { mostrarProxControl = true } }
                if (proximoControl.isNotBlank()) {
                    Text("✕", color = c.textoSuave, fontSize = 14.sp, modifier = Modifier.heightIn(min = 44.dp)
                        .clickable { proximoControl = "" }.padding(horizontal = 12.dp, vertical = 12.dp))
                }
            }
            Text(
                if (esGestor) "Fecha tentativa — luego confirma horario/disponibilidad al agendar."
                else "Referencial (ej. “vuelve en ~1 mes”). No agenda la cita.",
                color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp),
            )
            if (puedePagos) {
                Spacer(Modifier.height(10.dp))
                Etq("Costo de la consulta (${simboloMoneda(moneda)}) — opcional")
                CampoNum(costo) { costo = it }
                Text("Déjalo vacío si es gratis (p. ej. un control sin cobro).",
                    color = c.textoSuave, fontSize = 10.sp)
            }
        }
    }
}

/** Cajita seleccionable (abre un picker). */
@Composable
private fun SelectorCajita(valor: String, vacio: Boolean = false, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 11.dp),
    ) { Text(valor, color = if (vacio) c.textoSuave else c.texto, fontSize = Sania.txt.cuerpo) }
}

@Composable
private fun Etq(t: String) {
    Text(t.uppercase(), color = Sania.colors.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp, modifier = Modifier.padding(bottom = 5.dp))
}

@Composable
private fun CampoNum(
    value: String, ayuda: String? = null,
    /**
     * Vacío VALE la [ayuda] (el precio de lista): se pinta como un valor, no en gris
     * (OMER, 24/10/2026: en gris parecía que «no jaló el precio»). No se guarda igual.
     */
    ayudaComoValor: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(colors = coloresCampoForm(),
        value = value, onValueChange = { onChange(it.filter { ch -> ch.isDigit() || ch == '.' }) },
        // Ayuda gris (placeholder): se ve mientras el campo está vacío y NUNCA se guarda.
        placeholder = ayuda?.let { a -> { Text(a, color = if (ayudaComoValor) Sania.colors.texto else Sania.colors.textoSuave) } },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ChipMod(icono: String, titulo: String, desc: String, activo: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Sania.colors
    Column(
        modifier.clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(if (activo) c.navy.copy(alpha = 0.10f) else c.superficie)
            .border(if (activo) 2.dp else 1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .clickable { onClick() }.padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icono, fontSize = 20.sp)
        Spacer(Modifier.height(3.dp))
        Text(titulo, color = if (activo) c.navy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(desc, color = c.textoSuave, fontSize = 9.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun SelectorBox(valor: String, bloqueado: Boolean = false, onClick: () -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
            .background(if (bloqueado) c.chipBg else c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(enabled = !bloqueado) { onClick() }.padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(valor, color = c.texto, fontSize = Sania.txt.cuerpo)
        Text(if (bloqueado) "🔒" else "▾", color = c.navy, fontSize = 12.sp)
    }
}

@Composable
private fun <T> SelectorLista(items: List<T>, elegido: T?, etiqueta: (T) -> String, placeholder: String, onElegir: (T) -> Unit) {
    val c = Sania.colors
    var abierto by remember { mutableStateOf(false) }
    Column {
        SelectorBox(elegido?.let(etiqueta) ?: placeholder) { abierto = !abierto }
        if (abierto) {
            // Column normal (no LazyColumn): un LazyColumn dentro de un Column con
            // verticalScroll colapsa a altura 0 y "no se despliega". Las listas son cortas.
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp)
                    .clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)),
            ) {
                if (items.isEmpty()) {
                    Text("(Sin opciones)", color = c.textoSuave, fontSize = Sania.txt.pequeno,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp))
                }
                items.forEach { item ->
                    Text(etiqueta(item), color = c.texto, fontSize = Sania.txt.cuerpo,
                        modifier = Modifier.fillMaxWidth().clickable { onElegir(item); abierto = false }
                            .padding(horizontal = 12.dp, vertical = 11.dp))
                }
            }
        }
    }
}

/**
 * «＋ Agregar otro servicio» de un pago único (gemelo de `servicios-extra` en
 * TratamientoForm web): cada fila = servicio (misma especialidad), precio
 * (vacío = campaña o lista) y duración. Todos quedan en ESTE tratamiento: una
 * sola cita que dura lo que suman, un solo cobro y un recibo con cada servicio.
 */
@Composable
private fun FilaOtrosServicios(
    filas: List<FilaOtroServicio>,
    onFilas: (List<FilaOtroServicio>) -> Unit,
    candidatos: List<ProcedimientoRef>,
    campanias: List<pe.saniape.app.data.staff.CampaniaApp>,
    moneda: String,
    /** Lo que vale el principal (acordado o lista) y cuánto dura su parte. */
    precioPrincipal: Double,
    duracionPrincipal: Int,
    duracionFilaPorDefecto: Int,
    /** ¿Decir cuánto dura la cita? (al editar no se sabe la del primer servicio). */
    conMinutos: Boolean = true,
) {
    val c = Sania.colors
    val sim = simboloMoneda(moneda)
    Tarjeta(titulo = "Otros servicios en este tratamiento", icono = "➕") {
        filas.forEachIndexed { i, f ->
            val p = candidatos.find { it.id == f.procedimientoId }
            val camp = p?.let { pe.saniape.app.data.staff.precioCampaniaOtroServicio(campanias, it) }
            fun cambiar(nueva: FilaOtroServicio) = onFilas(filas.mapIndexed { j, x -> if (j == i) nueva else x })
            Column(Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Etq("Servicio ${i + 2}")
                    Spacer(Modifier.weight(1f))
                    Text("✕ Quitar", color = c.error, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onFilas(filas.filterIndexed { j, _ -> j != i }) }.padding(4.dp))
                }
                pe.saniape.app.ui.clinica.SelectorBuscable(
                    // Sin los ya elegidos en otra fila.
                    items = candidatos.filter { cand -> cand.id == f.procedimientoId || filas.none { it.procedimientoId == cand.id } },
                    elegido = p, etiqueta = { it.nombre }, placeholder = "Elige el servicio…",
                    onElegir = { cambiar(f.copy(procedimientoId = it.id, precio = "")) },
                    detalle = { pe.saniape.app.data.staff.formatearDinero(it.precio, moneda) },
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        CampoNum(
                            f.precio,
                            ayuda = (camp?.second ?: p?.precio)?.let { "$sim ${formatoNum(it)}" } ?: "Precio",
                            ayudaComoValor = p != null,
                        ) { cambiar(f.copy(precio = it)) }
                    }
                    Column(Modifier.weight(1f)) {
                        SelectorLista(DURACIONES_OTRO_SERVICIO, f.duracion, { "$it min" }, "${f.duracion} min") {
                            cambiar(f.copy(duracion = it))
                        }
                    }
                }
                if (camp != null && f.precio.isBlank()) {
                    Text("🏷️ ${camp.first.nombre}: $sim ${formatoNum(camp.second)} (lista $sim ${formatoNum(p.precio)})",
                        color = c.teal, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "＋ Agregar otro servicio",
                color = if (candidatos.isEmpty()) c.textoSuave else c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(enabled = candidatos.size > filas.size) {
                    onFilas(filas + FilaOtroServicio(duracion = duracionFilaPorDefecto))
                }.padding(vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            if (filas.isNotEmpty()) {
                val total = precioPrincipal + filas.filter { it.procedimientoId.isNotBlank() }.sumOf { f ->
                    val p = candidatos.find { it.id == f.procedimientoId }
                    f.precio.toDoubleOrNull()
                        ?: p?.let { pe.saniape.app.data.staff.precioCampaniaOtroServicio(campanias, it)?.second ?: it.precio } ?: 0.0
                }
                Text("Total: $sim ${formatoNum(total)}", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (candidatos.isEmpty()) {
            Text("No hay otros servicios de pago único en esta especialidad.", color = c.textoSuave, fontSize = 11.sp)
        } else if (filas.isNotEmpty()) {
            val minutos = duracionPrincipal + filas.filter { it.procedimientoId.isNotBlank() }.sumOf { it.duracion }
            Text(
                if (conMinutos) "Todos en este mismo tratamiento: una sola cita de $minutos min, un solo cobro y un recibo con cada servicio."
                else "Todos en este mismo tratamiento: un solo cobro (su total) y un recibo con cada servicio.",
                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}


/** Botón secundario del pie de la hoja (contorno, a medio ancho). */
@Composable
private fun BotonCaminoPie(texto: String, habilitado: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(Sania.shape.md.dp))
            .border(1.5.dp, if (habilitado) c.navy else c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .clickable(enabled = habilitado) { onClick() }.padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = if (habilitado) c.navy else c.textoSuave, fontWeight = FontWeight.Bold,
            fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
