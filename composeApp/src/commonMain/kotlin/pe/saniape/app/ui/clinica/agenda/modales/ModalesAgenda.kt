package pe.saniape.app.ui.clinica.agenda.modales

import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.data.staff.CitaStaff
import pe.saniape.app.data.staff.EspecialidadRef
import pe.saniape.app.data.staff.aChips
import pe.saniape.app.ui.clinica.agenda.AccionCita
import pe.saniape.app.ui.hora12
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.data.staff.FlujoClinica
import pe.saniape.app.tutoriales.tourAncla

/**
 * Modal de completar Evaluación/Sesión (como la web):
 *  - Evaluación: diagnóstico + opción de derivar a especialidad.
 *  - Sesión: observaciones (procedimientos realizados).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ModalCompletar(
    cita: CitaStaff,
    especialidades: List<EspecialidadRef>,
    onCancelar: () -> Unit,
    /** piezas = ids de hallazgos hechos hoy (solo sesión dental; null = no tocar el odontograma). */
    onConfirmar: (observaciones: String?, diagnostico: String?, derivarEspId: String?, piezas: List<String>?) -> Unit,
    flujo: FlujoClinica = FlujoClinica(),
    /** La cita es dental (citaEsDental): la sesión muestra "¿Qué se le hizo hoy?". */
    esDental: Boolean = false,
    /**
     * Odontología: el diagnóstico ya redactado a partir del odontograma que se
     * marcó en el paso previo. El odontólogo lo corrige o lo acepta tal cual.
     */
    diagnosticoInicial: String = "",
    /**
     * Profesionales para "¿Quién atendió?": no-null SOLO cuando hace falta
     * (cita que evalúa, sin profesional, y quien completa no es uno — ver
     * pideProfesionalAlCompletar). El servidor la rechaza sin él (SIN_PROFESIONAL).
     */
    profesionales: List<pe.saniape.app.data.staff.TerapeutaRef>? = null,
    /** Variante de [onConfirmar] con quién atendió (id), para cuando se pidió [profesionales]. */
    onConfirmarConProfesional: ((observaciones: String?, diagnostico: String?, derivarEspId: String?, piezas: List<String>?, terapeutaId: String?) -> Unit)? = null,
    /**
     * Sesión de FISIOTERAPIA (`citaEsFisio`): EVA al entrar/salir, mejorías con los
     * chips de fisio (desde la sesión #2) y dictado 🎤. En false, como siempre.
     */
    esFisio: Boolean = false,
    /** Cierre de la sesión de fisio: observaciones, piezas, mejorías (null = no tocar) y EVA. */
    onConfirmarFisio: ((observaciones: String?, piezas: List<String>?, mejorias: String?, eva: Pair<Int?, Int?>) -> Unit)? = null,
    /**
     * Fisioterapia (M5): bloque plegado "Evaluación estructurada (opcional)" dentro de
     * la cita que EVALÚA. Recibe el diagnóstico escrito (ordena los catálogos por
     * región). null = no aparece (dental, otros rubros): el modal queda como siempre.
     */
    bloqueEvaluacionFisio: (@Composable (diagnostico: String) -> Unit)? = null,
    /**
     * Cobro en el mismo cierre ("¿El paciente pagó esta sesión?"), como la ficha.
     * Solo lo pasa la agenda para una Sesión de un tratamiento y con permiso
     * 'pagos'; null = no aparece (el modal queda como siempre). Quien llama lee
     * [CobroCierreAgenda.pago] al confirmar.
     */
    cobro: CobroCierreAgenda? = null,
    /**
     * «💵 ¿Pagó la evaluación?» en la misma ventana (T3, gemelo de la web): la cita
     * que evalúa, con permiso 'pagos' y sin cobrar. Quien llama la cobra tras
     * completar (cobro de cita de siempre). null = no aparece.
     */
    cobroEvaluacion: CobroCierreAgenda? = null,
    /**
     * "¿Ya pagó?" de esta cita (servidor: estado y deuda, nunca lo pagado). La
     * agenda ya lo tiene cargado: no se pide de nuevo. null = no se muestra.
     */
    estadoPago: pe.saniape.app.data.staff.EstadoPagoCita? = null,
    /**
     * 📷 Fotos de la sesión (como la web y la ficha). Solo en una Sesión de un
     * tratamiento, con el plan y la clínica con fotos; null = no aparece. Quien
     * llama las sube tras completar (subirFotosSesion).
     */
    fotosSesion: pe.saniape.app.ui.clinica.pacientes.FotosSesionPendientes? = null,
    /**
     * Fisioterapia: "🏠 ¿Le dejas ejercicios de apoyo?" (como la ficha y la web). Solo
     * se pinta en la Sesión de fisio (el mismo candado que la EVA); null = no aparece.
     * Quien llama lee su valor al confirmar y, si la sesión se completó, abre la
     * ficha del paciente en la pestaña 🏠.
     */
    dejarEjercicios: androidx.compose.runtime.MutableState<Boolean>? = null,
    /**
     * Especialidad de la cita para los chips (cita → servicio → profesional; ver
     * AgendaViewModel.especialidadDeCita): filtra técnicas y diagnósticos
     * sugeridos a esa especialidad + su rubro. null = la de la cita, si tiene.
     */
    especialidadId: String? = cita.especialidadId,
    /**
     * Permiso 'historia_clinica'. Sin él (recepción) la cita se completa —quién
     * atendió y el cobro— sin diagnóstico, técnicas, evolución, EVA, piezas, fotos,
     * derivación ni la referencia de la sesión anterior: todo eso viaja en null.
     */
    verClinico: Boolean = pe.saniape.app.data.staff.LocalVerHistoriaClinica.current,
    /**
     * 📋 Escalas de la especialidad (EVA, Fitzpatrick, Glogau…), marcadas a un toque
     * en el mismo cierre (gemelo de EscalasEnCierre web). Quien llama las guarda tras
     * completar (EscalasCierreRepo.guardar). null = no aparece.
     */
    escalas: androidx.compose.runtime.MutableState<Map<String, List<Int?>>>? = null,
    /**
     * 🩺 Signos vitales (opcional) de esta sesión o evaluación: el triaje de la cita
     * (gemelo de SignosVitalesCierre web). Quien llama guarda tras completar
     * ([pe.saniape.app.ui.clinica.fisio.EstadoVitalesCierre.guardar]). null = no aparece.
     */
    vitales: pe.saniape.app.ui.clinica.fisio.EstadoVitalesCierre? = null,
    /**
     * 🗺 «Armar el plan» encima de esta ventana (12/12/2026, como la web): el plan de
     * la doctora, con la careta si la cita es de estética, ligado a la cita. El texto
     * lo decide la pantalla («🗺 Armar el plan en la careta» / «🧾 Plan por aceptar · S/ … — editar»).
     * null = no aplica (sin plan de presupuestos, sin permiso, otro rubro).
     */
    planDeCita: Pair<String, () -> Unit>? = null,
) {
    val c = Sania.colors
    var terapeutaElegido by remember { mutableStateOf<String?>(null) }
    // Aviso de UNA vez al completar la evaluación sin diagnóstico (como la web):
    // el diagnóstico es opcional, pero olvidarlo deja la ficha sin motivo clínico.
    var avisoSinDiagnostico by remember { mutableStateOf(false) }
    // La cita que EVALÚA pide diagnóstico: la Evaluación siempre, y la Consulta
    // cuando el flujo no tiene Evaluación aparte (estética: su "Evaluación" es
    // una Consulta con otro nombre). Antes García la cerraba como sesión sin
    // poder poner diagnóstico (reporte de Jonathan, demo 2026-09-05).
    // La misma regla de toda la app (salón: la «Atención» no evalúa).
    val esEvaluacion = flujo.esCitaQueEvalua(cita.tipo)
    var texto by remember { mutableStateOf(diagnosticoInicial) }
    var derivar by remember { mutableStateOf(false) }
    var espElegida by remember { mutableStateOf<EspecialidadRef?>(null) }
    var piezas by remember { mutableStateOf<List<String>>(emptyList()) }
    // true = la lista de piezas cargó; solo entonces se mandan (ver PiezasTratadas).
    var piezasListas by remember { mutableStateOf(false) }
    val conPiezas = verClinico && esDental && !esEvaluacion && cita.tipo == "Sesión" && cita.pacienteId != null
    // Fisioterapia: solo en citas de Sesión (no en la evaluación) y con su callback.
    val fisioSesion = verClinico && esFisio && !esEvaluacion && cita.tipo == "Sesión" && onConfirmarFisio != null
    val psicoSesion = verClinico && !esEvaluacion && cita.tipo == "Sesión" && pe.saniape.app.data.staff.esCierrePsicologia(esFisio, esDental, especialidadId, especialidades.map { Triple(it.id, it.rubro, it.nombre) })
    // Sesión de un tratamiento: se trae la sesión anterior (referencia + "↩ Repetir"),
    // el plan de técnicas y cuántas van completadas — igual que /citas web. Antes el
    // cierre desde la agenda no tenía ninguno de esos atajos y las mejorías dependían
    // de que la cita trajera el número de sesión.
    val sesionDeTratamiento = verClinico && !esEvaluacion && cita.tipo == "Sesión" && cita.tratamientoId != null
    var cierre by remember { mutableStateOf<pe.saniape.app.data.staff.ContextoCierreCita?>(null) }
    androidx.compose.runtime.LaunchedEffect(cita.id) {
        val tId = cita.tratamientoId
        if (sesionDeTratamiento && tId != null) {
            cierre = pe.saniape.app.data.staff.contextoCierreCita(tId, cita.fecha, cita.hora, cita.numeroSesion)
        }
    }
    // «📋 Contexto del caso» (lo anotado en la consulta / evaluación): en el cierre de
    // una Sesión, con «Historia clínica» (el servidor lo exige igual). Gemelo de la web.
    val caso = pe.saniape.app.ui.clinica.recordarContextoCaso(
        activo = verClinico && !esEvaluacion && cita.tipo == "Sesión",
        pacienteId = cita.pacienteId, tratamientoId = cita.tratamientoId, especialidadId = especialidadId,
    )
    val pideMejorias = psicoSesion || fisioSesion &&
        (cierre?.pideMejorias(cita.numeroSesion) ?: ((cita.numeroSesion ?: 0) > 1))
    var dolorInicio by remember { mutableStateOf<Int?>(null) }
    var dolorFin by remember { mutableStateOf<Int?>(null) }
    var mejorias by remember { mutableStateOf("") }
    val dictado = if (fisioSesion) pe.saniape.app.ui.clinica.fisio.recordarDictadoCampos { campo, dicho ->
        if (campo == "tecnicas") texto = pe.saniape.app.data.staff.sumarTecnicasDictadas(texto, dicho)
        else mejorias = pe.saniape.app.data.staff.unirDictado(mejorias, dicho)
    } else null

    // Respeta el teclado (AlertDialog quedaba tapado en Android 16): ver AlertaConTeclado.
    pe.saniape.app.ui.AlertaConTeclado(
        onDismissRequest = onCancelar,
        title = {
            Column {
                Text(if (psicoSesion) "Evolución de la sesión" else if (esEvaluacion) "🔍 Completar ${flujo.nombreTipo(cita.tipo).lowercase()}" else "🏃 Completar sesión",
                    fontWeight = FontWeight.Bold)
                cita.pacienteNombre?.let {
                    Text(it, color = c.textoSuave, fontSize = Sania.txt.pequeno,
                        modifier = Modifier.padding(top = 2.dp))
                }
                // Informativo: nunca bloquea completar.
                if (estadoPago?.mostrable == true) {
                    pe.saniape.app.ui.clinica.agenda.componentes.BadgeEstadoPago(
                        estadoPago, cita.estado, Modifier.padding(top = 6.dp))
                }
            }
        },
        text = {
            // El cuerpo se desplaza siempre: con el teclado abierto se achica.
            Column(Modifier.tourAncla("cierre_sesion").verticalScroll(rememberScrollState())) {
                // Sin 'historia_clinica': se dice una vez por qué no hay campos clínicos.
                if (!verClinico) {
                    pe.saniape.app.ui.clinica.AvisoHistoriaClinicaOculta()
                    Spacer(Modifier.height(Sania.dim.lg))
                }
                // Lo que se LEE mientras se escribe: contexto del caso y sesión anterior,
                // arriba y plegables (el contexto abierto en la #1; la anterior, en fisio).
                val previa = cierre?.anterior
                if (caso.cargando || caso.contexto?.tieneDatos == true) {
                    pe.saniape.app.ui.clinica.BloqueContextoCaso(
                        caso, pe.saniape.app.data.staff.contextoAbiertoInicial(
                            cierre?.sesion?.numero ?: cita.numeroSesion, previa != null,
                        ),
                    )
                    Spacer(Modifier.height(Sania.dim.md))
                }
                if (previa != null) {
                    pe.saniape.app.ui.clinica.BloqueSesionAnterior(
                        numero = previa.numero, fecha = previa.fecha, notas = previa.notas, mejorias = previa.mejorias,
                        psicologia = psicoSesion,
                        eva = if (fisioSesion) pe.saniape.app.data.staff.textoEva(previa.dolorInicio, previa.dolorFin) else null,
                        abiertoInicial = pe.saniape.app.data.staff.anteriorAbiertaInicial(fisioSesion),
                    )
                    Spacer(Modifier.height(Sania.dim.lg))
                }
                if (fisioSesion) {
                    pe.saniape.app.ui.clinica.fisio.BloqueEva(
                        dolorInicio, dolorFin, onInicio = { dolorInicio = it }, onFin = { dolorFin = it },
                    )
                    Spacer(Modifier.height(Sania.dim.lg))
                }
                if (verClinico && vitales != null) {
                    pe.saniape.app.ui.clinica.fisio.BloqueSignosVitalesCierre(vitales)
                }
                // 🧰 Inventario clínico: lo usado en la sesión (solo con el agregado activo).
                pe.saniape.app.ui.clinica.fisio.BloqueConsumoCierre(clave = cita.id, procedimientoId = cita.procedimientoId)
                if (!verClinico) {
                    // Nada clínico que escribir: solo quién atendió y el cobro (abajo).
                } else if (esEvaluacion) {
                    // Por qué vino (lo que recepción anotó al agendar): referencia para
                    // redactar el diagnóstico. Antes no se veía aquí (reporte DALU 2026-10-16).
                    pe.saniape.app.data.staff.motivoDeNotasCita(cita.notas)?.let { motivo ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .background(c.chipBg).padding(10.dp),
                        ) {
                            Text("🩺 Motivo de la consulta", color = c.navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(motivo, color = c.texto, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
                        }
                        Spacer(Modifier.height(Sania.dim.lg))
                    }
                    Text("Diagnóstico / Motivo", color = c.textoSuave, fontSize = Sania.txt.mini,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                    // Campo con TYPEAHEAD + chips, igual que la web: al escribir sugiere las
                    // patologías de la especialidad que coinciden; tocar una la completa.
                    // Los chips PERSONALIZADOS de la especialidad (/especialidades) mandan
                    // sobre los del código; sin especialidad, la unión de las activas (web).
                    val esp = especialidades.find { it.id == especialidadId }
                        ?: especialidades.singleOrNull()
                    val chips = remember(esp, especialidades) {
                        if (esp != null) pe.saniape.app.ui.clinica.chipsDeEspecialidad(esp.aChips()).tipos
                        else pe.saniape.app.ui.clinica.chipsDeClinica(especialidades.map { it.aChips() }).tipos
                    }
                    pe.saniape.app.ui.clinica.agenda.componentes.DiagnosticoInput(
                        value = texto, onChange = { texto = it }, opciones = chips,
                        especialidadId = esp?.id ?: especialidadId,
                    )
                    Text("Se guardará en la ficha del ${LocalTerminologiaPaciente.current.paciente}.", color = c.textoSuave,
                        fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                    // Fisioterapia: evaluación estructurada, plegada y opcional (M5).
                    bloqueEvaluacionFisio?.let { bloque ->
                        Spacer(Modifier.height(Sania.dim.md))
                        bloque(texto)
                    }
                    // 🩺 Datos de salud de la ficha, acá mismo (12/12/2026): sin salir a la ficha.
                    if (verClinico) cita.pacienteId?.let { pid -> DatosSaludEnCierre(pid, cita.pacienteNombre) }
                    planDeCita?.let { (textoPlan, abrirPlan) ->
                        Box(
                            Modifier.fillMaxWidth().padding(top = Sania.dim.md).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .border(1.dp, c.navy, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable { abrirPlan() }.padding(horizontal = 12.dp, vertical = 11.dp),
                        ) { Text(textoPlan, color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                } else if (psicoSesion) {
                    pe.saniape.app.ui.clinica.psico.EvolucionSesionCampos(mejorias) { mejorias = it }
                } else {
                    // Odontología: de todo lo pendiente del paciente, qué se le hizo
                    // hoy. Lo marcado suma su procedimiento a lo realizado.
                    if (conPiezas) {
                        pe.saniape.app.ui.clinica.odontologia.PiezasTratadas(
                            // La sesión de la cita: lo planificado para ella sale marcado
                            // (antes iba null y desde la agenda nunca se preseleccionaba nada).
                            pacienteId = cita.pacienteId!!, tratamientoId = cita.tratamientoId, sesionId = cita.sesionId,
                            seleccion = piezas, onSeleccion = { piezas = it },
                            onCargado = { piezasListas = it },
                            onProcedimiento = { nombre -> texto = pe.saniape.app.data.staff.sumarTecnica(texto, nombre) },
                        )
                        Spacer(Modifier.height(Sania.dim.lg))
                    }
                    Text("Procedimientos realizados", color = c.textoSuave, fontSize = Sania.txt.mini,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                    pe.saniape.app.ui.clinica.agenda.componentes.TecnicasInput(
                        value = texto, onChange = { texto = it }, especialidadId = especialidadId,
                    )
                    // Fisioterapia: volver a lo de la sesión anterior o al plan del
                    // tratamiento en un toque (`puedeRepetirTecnicas` de la web).
                    if (fisioSesion) {
                        fun distinto(a: String?) = !a.isNullOrBlank() &&
                            pe.saniape.app.data.staff.TecnicasNormalizar.clave(a) != pe.saniape.app.data.staff.TecnicasNormalizar.clave(texto)
                        val ant = cierre?.anterior
                        val plan = cierre?.tecnicasPlan
                        val repetir = ant?.notas?.takeIf { distinto(it) }
                        val volverPlan = plan?.takeIf { distinto(it) }
                        if (repetir != null || volverPlan != null) {
                            Spacer(Modifier.height(6.dp))
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (repetir != null && ant != null) ChipAtajo("↩ Repetir técnicas de la sesión #${ant.numero}", c.navy) { texto = repetir }
                                if (volverPlan != null) ChipAtajo("📋 Plan del tratamiento", c.textoSuave) { texto = volverPlan }
                            }
                        }
                    }
                    if (dictado != null && dictado.disponible) {
                        Spacer(Modifier.height(6.dp))
                        pe.saniape.app.ui.clinica.fisio.BotonDictar(dictado, "tecnicas")
                    }
                    if (pideMejorias) {
                        Spacer(Modifier.height(Sania.dim.lg))
                        Text("Mejorías / evolución", color = c.textoSuave, fontSize = Sania.txt.mini,
                            fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                        OutlinedTextField(
                            colors = pe.saniape.app.ui.clinica.pacientes.coloresCampoForm(),
                            value = mejorias, onValueChange = { mejorias = it },
                            placeholder = { Text("Ej: Menos dolor al caminar…", color = c.textoSuave) },
                            modifier = Modifier.fillMaxWidth(), minLines = 2,
                        )
                        Spacer(Modifier.height(8.dp))
                        pe.saniape.app.ui.clinica.fisio.ChipsMejoriaFisio(mejorias) { mejorias = it }
                        if (dictado != null && dictado.disponible) {
                            Spacer(Modifier.height(8.dp))
                            pe.saniape.app.ui.clinica.fisio.BotonDictar(dictado, "mejorias")
                        }
                    }
                }
                if (verClinico && escalas != null && !psicoSesion) {
                    // Sin escalas en la especialidad, el bloque no ocupa nada.
                    pe.saniape.app.ui.clinica.escalas.BloqueEscalasCierre(especialidadId, cita.pacienteId, escalas)
                }
                if (esEvaluacion && profesionales != null) {
                    Spacer(Modifier.height(Sania.dim.lg))
                    Text("¿Quién atendió? *", color = c.textoSuave, fontSize = Sania.txt.mini,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                    SelectorProfesional(profesionales, terapeutaElegido) { terapeutaElegido = it }
                }
                if (verClinico && esEvaluacion && avisoSinDiagnostico && texto.isBlank()) {
                    Spacer(Modifier.height(Sania.dim.sm))
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.pendBg).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text("⚠ Sin diagnóstico, la ficha queda sin motivo clínico. Escríbelo, o toca de nuevo para completar sin él.",
                            color = c.pend, fontSize = 11.sp)
                    }
                }
                if (verClinico && fotosSesion != null && !esEvaluacion && !psicoSesion && cita.tipo == "Sesión") {
                    Spacer(Modifier.height(Sania.dim.lg))
                    pe.saniape.app.ui.clinica.pacientes.BloqueFotosSesion(fotosSesion)
                }
                // Fisioterapia: dejarle ejercicios de apoyo para casa (se eligen después, en la ficha).
                if (fisioSesion && dejarEjercicios != null) {
                    Spacer(Modifier.height(Sania.dim.lg))
                    pe.saniape.app.ui.clinica.fisio.BloqueDejarEjercicios(dejarEjercicios)
                }
                if (cobro != null && !esEvaluacion && cita.tipo == "Sesión") {
                    Spacer(Modifier.height(Sania.dim.lg))
                    Column(Modifier.tourAncla("cierre_sesion.pago")) {
                        pe.saniape.app.ui.clinica.pacientes.BloqueCobroSesion(
                            cobrar = cobro.cobrar, onCobrar = { cobro.cobrar = it },
                            monto = cobro.monto, onMonto = { cobro.monto = it },
                            metodo = cobro.metodo.value, onMetodo = { cobro.metodo.value = it },
                            chipsTotal = cobro.chipsTotal, chipsSaldo = cobro.chipsSaldo,
                        )
                    }
                }
                if (cobroEvaluacion != null && esEvaluacion) {
                    Spacer(Modifier.height(Sania.dim.lg))
                    BloqueCobroEvaluacion(cobroEvaluacion, cita, flujo.nombreTipo(cita.tipo).lowercase())
                }
                // Derivar es una decisión clínica: solo con 'historia_clinica'.
                if (verClinico && esEvaluacion && especialidades.size > 1) {
                    Spacer(Modifier.height(Sania.dim.lg))
                    // Tarjeta de derivación (más clara que el checkbox suelto).
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .background(if (derivar) c.purpleBg else c.chipBg)
                            .border(1.dp, if (derivar) c.purple else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                            .padding(Sania.dim.md),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { derivar = !derivar }) {
                            Text(if (derivar) "☑" else "☐", fontSize = 18.sp,
                                color = if (derivar) c.purple else c.textoSuave)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("↗ Derivar a otra especialidad", color = c.texto,
                                    fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.SemiBold)
                                Text("Recepción agendará con el especialista", color = c.textoSuave, fontSize = 11.sp)
                            }
                        }
                        if (derivar) {
                            Spacer(Modifier.height(Sania.dim.sm))
                            especialidades.forEach { esp ->
                                val activa = espElegida?.id == esp.id
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                        .clip(RoundedCornerShape(Sania.shape.sm.dp))
                                        .background(if (activa) c.purple else c.superficie)
                                        .border(1.dp, if (activa) c.purple else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                        .clickable { espElegida = if (activa) null else esp }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text(esp.nombre, color = if (activa) c.sobreNavy else c.texto,
                                        fontSize = Sania.txt.pequeno,
                                        fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            // Botón principal grande (full-width via padding del AlertDialog).
            val faltaProfesional = esEvaluacion && profesionales != null && terapeutaElegido == null
            // Cobro activado sin monto: no se deja confirmar (como la ficha).
            val faltaMonto = (cobro != null && !esEvaluacion && !cobro.valido) ||
                (cobroEvaluacion != null && esEvaluacion && !cobroEvaluacion.valido)
            // Fotos comprimiéndose: se espera un instante para no perderlas.
            val preparandoFotos = (fotosSesion?.preparando ?: 0) > 0
            val bloqueado = faltaProfesional || faltaMonto || preparandoFotos
            Box(
                Modifier.tourAncla("cierre_sesion.guardar").clip(RoundedCornerShape(Sania.shape.md.dp))
                    .background(if (bloqueado) c.borde else c.navy)
                    .clickable(enabled = !bloqueado) {
                        if (verClinico && esEvaluacion && texto.isBlank() && !avisoSinDiagnostico) {
                            avisoSinDiagnostico = true
                            return@clickable
                        }
                        // Sin 'historia_clinica' no viaja nada clínico (null = no tocar).
                        val obs = texto.trim().ifBlank { null }?.takeIf { verClinico }
                        val diag = if (esEvaluacion && verClinico) texto.trim().ifBlank { null } else null
                        val esp = if (esEvaluacion && derivar && verClinico) espElegida?.id else null
                        val pz = if (conPiezas && piezasListas) piezas else null
                        val conProf = onConfirmarConProfesional
                        val fisio = onConfirmarFisio
                        when (rutaCompletar((fisioSesion || psicoSesion) && fisio != null, esEvaluacion && profesionales != null, conProf != null)) {
                            RutaCompletar.Fisio -> fisio!!(obs, pz, if (pideMejorias) mejorias.trim().ifBlank { null } else null, dolorInicio to dolorFin)
                            RutaCompletar.ConProfesional -> conProf!!(obs, diag, esp, pz, terapeutaElegido)
                            RutaCompletar.Normal -> onConfirmar(obs, diag, esp, pz)
                        }
                    }.padding(horizontal = 20.dp, vertical = 11.dp),
            ) {
                Text(if (psicoSesion) "Guardar evolución y completar" else if ((cobro?.cobrar == true && !esEvaluacion) || (cobroEvaluacion?.cobrar == true && esEvaluacion)) "✓ Completar y cobrar" else "✓ Guardar y completar",
                    color = c.sobreNavy, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar", color = c.textoSuave) } },
        containerColor = c.superficie,
        shape = RoundedCornerShape(Sania.shape.lg.dp),
    )
}

/**
 * «💵 ¿Pagó la evaluación?» (T3): el precio de la cita propuesto y negociable
 * («↺ Precio de la cita»), y el método. Gemelo de CobroEvaluacionCierre (web).
 */
@Composable
private fun BloqueCobroEvaluacion(cobro: CobroCierreAgenda, cita: CitaStaff, nombreCita: String) {
    val c = Sania.colors
    val moneda = pe.saniape.app.data.staff.monedaDeFila(cita.sedeId)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
            .background(if (cobro.cobrar) c.tealBg else c.chipBg)
            .border(1.dp, if (cobro.cobrar) c.teal else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
            .padding(Sania.dim.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { cobro.cobrar = !cobro.cobrar }) {
            Text(if (cobro.cobrar) "☑" else "☐", fontSize = 18.sp, color = if (cobro.cobrar) c.teal else c.textoSuave)
            Spacer(Modifier.width(8.dp))
            Text("💵 ¿Pagó la " + nombreCita + "?", color = c.texto, fontSize = Sania.txt.cuerpo,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (!cobro.cobrar) cita.costo?.takeIf { it > 0 }?.let {
                Text(pe.saniape.app.data.staff.formatearDinero(it, moneda), color = c.textoSuave, fontSize = 12.sp)
            }
        }
        if (cobro.cobrar) {
            Spacer(Modifier.height(Sania.dim.sm))
            pe.saniape.app.ui.clinica.presupuestos.CampoPrecioPresu(
                etiqueta = "Precio acordado", valor = cobro.monto, onCambio = { cobro.monto = it },
                lista = cita.costo?.takeIf { it > 0 }, moneda = moneda, habilitado = true,
                textoBoton = "↺ Precio de la cita",
            )
            Spacer(Modifier.height(8.dp))
            pe.saniape.app.ui.clinica.pacientes.ChipsMetodoPago(cobro.metodo.value) { cobro.metodo.value = it }
        }
    }
}

/** Por cuál callback de [ModalCompletar] sale "✓ Completar". */
enum class RutaCompletar { Fisio, ConProfesional, Normal }

/**
 * Bug 2026-10-08 (PodoBlack, S/ 60 en efectivo perdidos): el modal salía por
 * `onConfirmarConProfesional` de [ModalCompletar] en TODA cita que no fuera
 * sesión de fisio, porque la agenda siempre lo pasa — y ese callback no lleva
 * el cobro ("¿El paciente pagó esta sesión?") ni las fotos: la sesión quedaba
 * Completada y el pago nunca salía del teléfono. Ese callback es SOLO para
 * cuando el modal pidió "¿Quién atendió?" (evaluación sin profesional).
 */
fun rutaCompletar(fisioSesion: Boolean, pideProfesional: Boolean, hayConProfesional: Boolean): RutaCompletar = when {
    fisioSesion -> RutaCompletar.Fisio
    pideProfesional && hayConProfesional -> RutaCompletar.ConProfesional
    else -> RutaCompletar.Normal
}

/**
 * Estado del cobro en el cierre de una sesión desde la agenda. Holder con estado
 * propio para no cambiar las firmas de los callbacks de [ModalCompletar]: la
 * agenda lo crea por cita y lee [pago] al confirmar. [metodo] viene de
 * `rememberMetodoPagoInicial` (arranca en el último método del paciente).
 */
class CobroCierreAgenda(montoInicial: String, val metodo: androidx.compose.runtime.MutableState<String>) {
    var cobrar by mutableStateOf(false)
    var monto by mutableStateOf(montoInicial)
    /** Chips «Todo / 50 % / Saldo» (data/staff/ChipsCobro): precio de referencia y lo que falta. */
    var chipsTotal by mutableStateOf<Double?>(null)
    var chipsSaldo by mutableStateOf<Double?>(null)
    val valido: Boolean get() = !cobrar || (monto.toDoubleOrNull() ?: 0.0) > 0
    /** (monto, método) si se activó y el monto es válido; null = no se cobra. */
    fun pago(): Pair<Double, String>? =
        if (cobrar) monto.toDoubleOrNull()?.takeIf { it > 0 }?.let { it to metodo.value } else null
}

/**
 * "✗ No vino" de una cita vencida: ya NO cancela de un toque. Pide confirmar y
 * registra la falta ("No asistió", con motivo opcional) — la sesión no se borra —
 * u ofrece reponerla en otra fecha/hora (el modal de reprogramar de siempre).
 */
@Composable
fun ModalNoAsistio(
    cita: CitaStaff,
    flujo: FlujoClinica = FlujoClinica(),
    guardando: Boolean = false,
    onCancelar: () -> Unit,
    onMarcar: (motivo: String?) -> Unit,
    onReponer: () -> Unit,
) {
    val c = Sania.colors
    var motivo by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!guardando) onCancelar() },
        title = { Text("🚫 ¿El ${LocalTerminologiaPaciente.current.paciente} no vino?", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${cita.pacienteNombre ?: "${LocalTerminologiaPaciente.current.Paciente}"} · ${flujo.nombreTipo(cita.tipo)} del ${cita.fecha} ${hora12(cita.hora)}",
                    color = c.textoSuave, fontSize = Sania.txt.pequeno)
                Spacer(Modifier.height(Sania.dim.sm))
                Text(
                    if (cita.tipo == "Sesión") "Se registra la falta: la sesión queda como \"No asistió\" (no se borra) y cuenta para el riesgo de inasistencia."
                    else "Se registra la falta: la cita queda como \"No asistió\" y cuenta para el riesgo de inasistencia.",
                    color = c.texto, fontSize = 12.sp,
                )
                Spacer(Modifier.height(Sania.dim.md))
                Text("Motivo (opcional)", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = motivo, onValueChange = { motivo = it },
                    placeholder = { Text("Ej. No contestó, avisó tarde…", color = c.textoSuave) },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                    colors = pe.saniape.app.ui.clinica.pacientes.coloresCampoForm(),
                )
                Spacer(Modifier.height(Sania.dim.lg))
                BotonModal(if (guardando) "Guardando…" else "🚫 Marcar \"No asistió\"", c.error, c.sobreNavy, lleno = true) {
                    if (!guardando) onMarcar(motivo.trim().ifBlank { null })
                }
                Spacer(Modifier.height(Sania.dim.sm))
                BotonModal("📅 Reponer en otra fecha", c.navy, c.navy, lleno = false) { if (!guardando) onReponer() }
                Spacer(Modifier.height(Sania.dim.sm))
                BotonModal("Volver", c.textoSuave, c.textoSuave, lleno = false) { if (!guardando) onCancelar() }
            }
        },
        confirmButton = {},   // botones dentro del cuerpo, a ancho completo
        containerColor = c.superficie,
    )
}

/** Chip de atajo del cierre de sesión ("↩ Repetir…", "📋 Plan…"). */
@Composable
private fun ChipAtajo(texto: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.superficie)
            .border(1.dp, color, RoundedCornerShape(Sania.shape.pill.dp))
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp),
    ) { Text(texto, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}

/** Confirmación antes de cancelar/revertir (evita miss-clicks, como la web). */
@Composable
fun ConfirmacionAccion(
    cita: CitaStaff, accion: AccionCita, onCancelar: () -> Unit, onConfirmar: () -> Unit,
    /**
     * «📅 Cambiar fecha» al CANCELAR (02/12/2026, igual que la web): si el paciente
     * solo no puede ese día, mover la cita es mejor que cancelarla (el 73 % de las
     * cancelaciones no tenía otra cita en dos semanas). null = no se ofrece.
     */
    onCambiarFecha: (() -> Unit)? = null,
) {
    val c = Sania.colors
    val esCancelar = accion == AccionCita.Cancelar
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(if (esCancelar) "¿Cancelar esta cita?" else "¿Revertir esta cita?") },
        text = {
            Text(
                if (esCancelar) {
                    (if (cita.tipo == "Sesión") "Se eliminará la sesión vinculada." else "La cita quedará como cancelada y, si estaba cobrada, el cobro se anula.") +
                        (if (onCambiarFecha != null) " Si solo no puede ese día, mejor cámbiala de fecha." else "")
                // "Cobrar ≠ atender": revertir ya NO toca el cobro (servidor, 2026-10-08).
                } else "Volverá a confirmada para poder completarla. El cobro no se toca.",
                color = c.texto, fontSize = Sania.txt.cuerpo,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmar) {
                Text(if (esCancelar) "Sí, cancelar" else "Sí, revertir",
                    color = if (esCancelar) c.error else c.pend, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = onCancelar) { Text("No", color = c.textoSuave) }
                if (esCancelar && onCambiarFecha != null) {
                    TextButton(onClick = onCambiarFecha) { Text("📅 Cambiar fecha", color = c.navy, fontWeight = FontWeight.Bold) }
                }
            }
        },
        containerColor = c.superficie,
    )
}

/**
 * Editar/Reprogramar cita: fecha y hora con pickers nativos, profesional (solo
 * quien gestiona la agenda de todos) y, si es una sesión, el motivo (queda en la
 * sesión, que pasa a "Reprogramada" — igual que el menú ⋯ de la ficha web).
 * El cupo lo valida el servidor: si no hay, el modal sigue abierto para elegir otra hora.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ModalEditarCita(
    cita: CitaStaff,
    flujo: FlujoClinica = FlujoClinica(),
    /** Profesionales para reasignar; null = quien mira no gestiona la agenda de otros. */
    profesionales: List<pe.saniape.app.data.staff.TerapeutaRef>? = null,
    guardando: Boolean = false,
    onCancelar: () -> Unit,
    /** [duracion] = minutos nuevos, o null si no se tocó. */
    onGuardar: (fecha: String, hora: String, terapeutaId: String?, motivo: String?, duracion: Int?) -> Unit,
) {
    val c = Sania.colors
    var fecha by remember { mutableStateOf(cita.fecha) }
    var hora by remember { mutableStateOf(cita.hora.take(5)) }
    var terapeutaId by remember { mutableStateOf(cita.terapeutaId) }
    var motivo by remember { mutableStateOf("") }
    var mostrarFecha by remember { mutableStateOf(false) }
    var mostrarHora by remember { mutableStateOf(false) }
    val esSesion = cita.tipo == "Sesión"
    val cambiaHorario = fecha != cita.fecha || hora != cita.hora.take(5)
    val cambiaProfesional = terapeutaId != null && terapeutaId != cita.terapeutaId
    // ⏱ Duración (12/12/2026): en la web se estira el bloque; acá se elige.
    val ofreceDuracion = pe.saniape.app.data.staff.puedeCambiarDuracion(cita.estado)
    var duracion by remember { mutableStateOf(cita.duracion?.takeIf { it > 0 }) }
    val cambiaDuracion = ofreceDuracion && duracion != null && duracion != cita.duracion
    val hayCambios = cambiaHorario || cambiaProfesional || cambiaDuracion

    if (mostrarFecha) {
        // Abre en la fecha que ya tiene el campo, no en hoy.
        val estado = rememberDatePickerState(initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(fecha))
        DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = {
                TextButton(onClick = {
                    estado.selectedDateMillis?.let { fecha = millisISO(it) }; mostrarFecha = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { TextButton(onClick = { mostrarFecha = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { DatePicker(state = estado) }
    }
    if (mostrarHora) {
        val p = hora.split(":")
        val estado = rememberTimePickerState(p.getOrNull(0)?.toIntOrNull() ?: 9, p.getOrNull(1)?.toIntOrNull() ?: 0, pe.saniape.app.data.FormatoHora.es24)
        DatePickerDialog(
            onDismissRequest = { mostrarHora = false },
            confirmButton = {
                TextButton(onClick = {
                    hora = "${estado.hour.toString().padStart(2, '0')}:${estado.minute.toString().padStart(2, '0')}"; mostrarHora = false
                }) { Text("Aceptar", color = c.navy) }
            },
            dismissButton = { TextButton(onClick = { mostrarHora = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { TimePicker(state = estado) } }
    }

    AlertDialog(
        onDismissRequest = { if (!guardando) onCancelar() },
        title = { Text(if (esSesion) "📅 Reprogramar sesión" else "✏ Editar cita") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Cita de ${cita.pacienteNombre ?: "${LocalTerminologiaPaciente.current.paciente}"} · ${flujo.nombreTipo(cita.tipo)}",
                    color = c.textoSuave, fontSize = Sania.txt.pequeno)
                if (esSesion) {
                    Text("La sesión vinculada también se mueve y queda como Reprogramada.",
                        color = c.textoSuave, fontSize = 11.sp)
                }
                Spacer(Modifier.height(Sania.dim.md))
                SelectorBotonModal("Fecha", fecha) { mostrarFecha = true }
                Spacer(Modifier.height(Sania.dim.sm))
                SelectorBotonModal(
                    "Hora", hora12(hora),
                    ahora = { a -> fecha = a.fecha; hora = a.hora },
                    zonaAhora = pe.saniape.app.ui.componentes.zonaParaAhora(cita.sedeId),
                ) { mostrarHora = true }
                if (ofreceDuracion) {
                    Spacer(Modifier.height(Sania.dim.md))
                    Text("Duración", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pe.saniape.app.data.staff.opcionesDuracion(cita.duracion ?: 0, listOf(15, 20, 30, 45, 60, 90, 120)).forEach { m ->
                            val sel = duracion == m
                            Box(
                                Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                                    .background(if (sel) c.navy else c.superficie)
                                    .border(1.dp, if (sel) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
                                    .clickable(enabled = !guardando) { duracion = m }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(pe.saniape.app.data.staff.textoDuracionCita(m),
                                    color = if (sel) c.sobreNavy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (profesionales != null && profesionales.isNotEmpty()) {
                    Spacer(Modifier.height(Sania.dim.md))
                    Text("Profesional", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    SelectorProfesional(profesionales, terapeutaId) { terapeutaId = it }
                }
                if (esSesion && cambiaHorario) {
                    Spacer(Modifier.height(Sania.dim.md))
                    Text("Motivo (opcional)", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = motivo, onValueChange = { motivo = it },
                        placeholder = { Text("Ej. El ${LocalTerminologiaPaciente.current.paciente} pidió cambiar la fecha…", color = c.textoSuave) },
                        modifier = Modifier.fillMaxWidth(), minLines = 2,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = hayCambios && !guardando,
                onClick = { onGuardar(fecha, hora, terapeutaId.takeIf { cambiaProfesional }, motivo.trim().ifBlank { null }, duracion.takeIf { cambiaDuracion }) },
            ) {
                Text(if (guardando) "Guardando…" else "Guardar cambios",
                    color = if (hayCambios && !guardando) c.navy else c.textoSuave, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCancelar, enabled = !guardando) { Text("Cancelar", color = c.textoSuave) } },
        containerColor = c.superficie,
    )
}

/**
 * "¿Quién atendió?" cuando el servidor rechazó el completar con SIN_PROFESIONAL:
 * se elige y se reintenta (el servidor asigna el profesional y completa).
 */
@Composable
fun ModalElegirProfesional(
    cita: CitaStaff,
    profesionales: List<pe.saniape.app.data.staff.TerapeutaRef>,
    onCancelar: () -> Unit,
    onElegir: (String) -> Unit,
) {
    val c = Sania.colors
    var elegido by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("👤 ¿Quién atendió?", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Esta cita de ${cita.pacienteNombre ?: "el ${LocalTerminologiaPaciente.current.paciente}"} no tiene profesional asignado. " +
                    "Indica quién la atendió para completarla.", color = c.textoSuave, fontSize = 12.sp)
                Spacer(Modifier.height(Sania.dim.md))
                if (profesionales.isEmpty()) {
                    Text("No hay profesionales activos para elegir.", color = c.error, fontSize = 12.sp)
                } else {
                    SelectorProfesional(profesionales, elegido) { elegido = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = elegido != null, onClick = { elegido?.let(onElegir) }) {
                Text("Completar", color = if (elegido != null) c.navy else c.textoSuave, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar", color = c.textoSuave) } },
        containerColor = c.superficie,
    )
}

/** Lista de profesionales tocables (el elegido resaltado). */
@Composable
private fun SelectorProfesional(
    profesionales: List<pe.saniape.app.data.staff.TerapeutaRef>,
    elegido: String?,
    onElegir: (String) -> Unit,
) {
    val c = Sania.colors
    Column {
        profesionales.forEach { p ->
            val activo = p.id == elegido
            Box(
                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(if (activo) c.navy else c.superficie)
                    .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                    .clickable { onElegir(p.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(p.nombre, color = if (activo) c.sobreNavy else c.texto, fontSize = Sania.txt.pequeno,
                    fontWeight = if (activo) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** "Pasar a Evaluación": elegir mismo horario o nueva hora (como la web). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalPasarEvaluacion(cita: CitaStaff, onCancelar: () -> Unit, onElegir: (fecha: String, hora: String) -> Unit) {
    val c = Sania.colors
    var eligiendoNueva by remember { mutableStateOf(false) }
    var fecha by remember { mutableStateOf(cita.fecha) }
    var hora by remember { mutableStateOf(cita.hora.take(5)) }
    var mostrarFecha by remember { mutableStateOf(false) }
    var mostrarHora by remember { mutableStateOf(false) }

    if (mostrarFecha) {
        val estado = rememberDatePickerState(initialSelectedDateMillis = pe.saniape.app.data.staff.isoAMillisUtc(fecha))
        DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = { TextButton(onClick = { estado.selectedDateMillis?.let { fecha = millisISO(it) }; mostrarFecha = false }) { Text("Aceptar", color = c.navy) } },
            dismissButton = { TextButton(onClick = { mostrarFecha = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { DatePicker(state = estado) }
    }
    if (mostrarHora) {
        val p = hora.split(":")
        val estado = rememberTimePickerState(p.getOrNull(0)?.toIntOrNull() ?: 9, p.getOrNull(1)?.toIntOrNull() ?: 0, pe.saniape.app.data.FormatoHora.es24)
        DatePickerDialog(
            onDismissRequest = { mostrarHora = false },
            confirmButton = { TextButton(onClick = { hora = "${estado.hour.toString().padStart(2, '0')}:${estado.minute.toString().padStart(2, '0')}"; mostrarHora = false }) { Text("Aceptar", color = c.navy) } },
            dismissButton = { TextButton(onClick = { mostrarHora = false }) { Text("Cancelar", color = c.textoSuave) } },
        ) { Box(Modifier.fillMaxWidth().padding(Sania.dim.lg), Alignment.Center) { TimePicker(state = estado) } }
    }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("🔍 Pasar a Evaluación", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.errorBg).padding(Sania.dim.md)) {
                    Text("⚠ El horario ${cita.fecha} ${hora12(cita.hora)} ya está separado para la consulta de ${cita.pacienteNombre ?: "el ${LocalTerminologiaPaciente.current.paciente}"}.",
                        color = c.error, fontSize = 12.sp)
                }
                Spacer(Modifier.height(Sania.dim.md))
                Text("¿La evaluación será en el mismo horario o en una nueva hora?",
                    color = c.texto, fontSize = Sania.txt.cuerpo)

                if (eligiendoNueva) {
                    // Paso 2: elegir nueva fecha/hora.
                    Spacer(Modifier.height(Sania.dim.md))
                    SelectorBotonModal("Fecha", fecha) { mostrarFecha = true }
                    Spacer(Modifier.height(Sania.dim.sm))
                    SelectorBotonModal(
                        "Hora", hora12(hora),
                        ahora = { a -> fecha = a.fecha; hora = a.hora },
                        zonaAhora = pe.saniape.app.ui.componentes.zonaParaAhora(cita.sedeId),
                    ) { mostrarHora = true }
                    Spacer(Modifier.height(Sania.dim.lg))
                    BotonModal("✓ Agendar evaluación", c.navy, c.sobreNavy, lleno = true) { onElegir(fecha, hora) }
                    Spacer(Modifier.height(Sania.dim.sm))
                    BotonModal("Cancelar", c.textoSuave, c.textoSuave, lleno = false) { onCancelar() }
                } else {
                    // Paso 1: dos opciones grandes, apiladas (como la web).
                    Spacer(Modifier.height(Sania.dim.lg))
                    BotonModal("✓ Mismo horario (${hora12(cita.hora)})", c.ok, c.sobreNavy, lleno = true) {
                        onElegir(cita.fecha, cita.hora.take(5))
                    }
                    Spacer(Modifier.height(Sania.dim.sm))
                    BotonModal("📅 Agendar nueva hora", c.navy, c.navy, lleno = false) { eligiendoNueva = true }
                    Spacer(Modifier.height(Sania.dim.sm))
                    BotonModal("Cancelar", c.textoSuave, c.textoSuave, lleno = false) { onCancelar() }
                }
            }
        },
        confirmButton = {},   // botones dentro del cuerpo, full-width, sin amontonar
        containerColor = c.superficie,
    )
}

/** Botón de modal a ancho completo: relleno (lleno=true) o de borde (lleno=false). */
@Composable
private fun BotonModal(texto: String, color: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, lleno: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(if (lleno) color else c.superficie)
            .let { if (!lleno) it.border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)) else it }
            .clickable { onClick() }.padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = if (lleno) fg else fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SelectorBotonModal(
    label: String,
    valor: String,
    /** «Ahora» junto a la etiqueta (zona de la sede de la cita); null = sin botón. */
    ahora: ((pe.saniape.app.data.staff.AhoraEnZona) -> Unit)? = null,
    zonaAhora: String? = null,
    onClick: () -> Unit,
) {
    val c = Sania.colors
    Column {
        if (ahora != null) {
            pe.saniape.app.ui.componentes.EtiquetaConAhora(zona = zonaAhora, onAhora = ahora) {
                Text(label, color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        } else Text(label, color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(valor, color = c.texto, fontSize = Sania.txt.cuerpo)
            Text("▾", color = c.navy)
        }
    }
}

private fun millisISO(millis: Long): String {
    val d = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date
    return "${d.year}-${d.monthNumber.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
}
/** "2026-09-18" → "18/09" (día/mes, como la referencia corta de la web). */
/**
 * Nutrición: "⚖️ Registrar medidas" tras completar un control (gemelo del aviso
 * de /citas web). Barra abajo que NO bloquea: la agenda sigue usable y "📅
 * Agendar siguiente" sale igual que siempre. Se va sola (ver la pantalla) o con ✕.
 */
@Composable
fun BarraOfertaMedidas(
    pacienteNombre: String?,
    cargando: Boolean,
    onRegistrar: () -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)   // sobre la barra de tabs, como el toast
                .fillMaxWidth()
                .shadow(6.dp, forma)
                .clip(forma)
                .background(c.superficie)
                .border(1.dp, c.borde, forma)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("¿Registramos sus medidas?", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        (pacienteNombre?.takeIf { it.isNotBlank() }?.let { "$it: " } ?: "") +
                            "peso, talla y medidas de hoy; luego, su plan alimentario.",
                        color = c.textoSuave, fontSize = 12.sp,
                    )
                }
                Text(
                    "✕", color = c.textoSuave, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable(onClick = onCerrar)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                    .clickable(enabled = !cargando, onClick = onRegistrar).padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (cargando) "Abriendo la ficha…" else "⚖️ Registrar medidas", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * 🦶 "Evaluar el pie" tras completar con diagnóstico de pie diabético (gemelo del
 * aviso de /citas web). Barra abajo que NO bloquea; se va sola o con ✕.
 */
@Composable
fun BarraOfertaPie(
    pacienteNombre: String?,
    cargando: Boolean,
    oferta: pe.saniape.app.data.staff.OfertaPie = pe.saniape.app.data.staff.OfertaPie.Tamizaje,
    onEvaluar: () -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .shadow(6.dp, forma)
                .clip(forma)
                .background(c.superficie)
                .border(1.dp, c.borde, forma)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    val (titulo, detalle) = pe.saniape.app.data.staff.textoOfertaPie(oferta)
                    Text(titulo, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        (pacienteNombre?.takeIf { it.isNotBlank() }?.let { "$it: " } ?: "") + detalle,
                        color = c.textoSuave, fontSize = 12.sp,
                    )
                }
                Text(
                    "✕", color = c.textoSuave, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable(onClick = onCerrar)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                    .clickable(enabled = !cargando, onClick = onEvaluar).padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (cargando) "Abriendo la ficha…" else "🦶 Evaluar el pie", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * 📝 "Dejar indicaciones" tras completar (gemelo del aviso de /citas web): barra
 * abajo que NO bloquea, en el mismo lugar que la de medidas o la receta (nunca
 * encima de ellas). Se va sola (ver la pantalla) o con ✕.
 */
@Composable
fun BarraOfertaIndicaciones(
    pacienteNombre: String?,
    tituloSugerida: String,
    cargando: Boolean,
    onDejar: () -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)   // sobre la barra de tabs, como el toast
                .fillMaxWidth()
                .shadow(6.dp, forma)
                .clip(forma)
                .background(c.superficie)
                .border(1.dp, c.borde, forma)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "¿Le dejas indicaciones para casa?" +
                            (pacienteNombre?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()),
                        color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Sugerida: $tituloSugerida. Se imprime, va por WhatsApp y la ve en su app.",
                        color = c.textoSuave, fontSize = 12.sp,
                    )
                }
                Text(
                    "✕", color = c.textoSuave, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable(onClick = onCerrar)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                    .clickable(enabled = !cargando, onClick = onDejar).padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (cargando) "Abriendo la ficha…" else "📝 Dejar indicaciones", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/**
 * 😁 "Registrar control" tras cerrar un control o la instalación de ortodoncia
 * (gemelo del aviso de /citas web): barra abajo que NO bloquea, en el lugar de
 * la de 📝 indicaciones (nunca las dos). Se va sola (ver la pantalla) o con ✕.
 */
@Composable
fun BarraOfertaControlOrto(
    pacienteNombre: String?,
    instalacion: Boolean,
    cargando: Boolean,
    onRegistrar: () -> Unit,
    onCerrar: () -> Unit,
) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)   // sobre la barra de tabs, como el toast
                .fillMaxWidth()
                .shadow(6.dp, forma)
                .clip(forma)
                .background(c.superficie)
                .border(1.dp, c.borde, forma)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "¿Registramos el control de ortodoncia?" +
                            (pacienteNombre?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()),
                        color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (instalacion) "Arcos, ligaduras y elásticos de la instalación; luego, los cuidados con brackets."
                        else "Arcos, ligaduras, elásticos y brackets despegados — con «Copiar el anterior».",
                        color = c.textoSuave, fontSize = 12.sp,
                    )
                }
                Text(
                    "✕", color = c.textoSuave, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).clickable(onClick = onCerrar)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                    .clickable(enabled = !cargando, onClick = onRegistrar).padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (cargando) "Abriendo la ficha…" else "😁 Registrar control", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
