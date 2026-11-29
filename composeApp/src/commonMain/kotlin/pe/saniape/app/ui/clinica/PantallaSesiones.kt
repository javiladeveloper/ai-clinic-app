package pe.saniape.app.ui.clinica

import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import pe.saniape.app.ui.theme.tocable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.layout.FlowRow
import pe.saniape.app.data.staff.AccionSesion
import pe.saniape.app.data.staff.ACCIONES_ESTADO_SESION
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.ROJAS_SESION
import pe.saniape.app.data.staff.estadoDeAccionSesion
import pe.saniape.app.data.staff.repartirAccionesSesion
import pe.saniape.app.data.staff.textoAccionSesion
import pe.saniape.app.ui.componentes.BotonTarjeta
import pe.saniape.app.ui.componentes.MenuMas
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.RefNombre
import pe.saniape.app.data.staff.SesionGlobal
import pe.saniape.app.data.staff.SesionesRepo
import pe.saniape.app.ui.clinica.agenda.hoyIso
import pe.saniape.app.ui.clinica.pacientes.DialogoForm
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.clinica.pacientes.TarjetaForm
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.data.staff.simboloMoneda

/**
 * Módulo Sesiones (lista global, fuera de la ficha). Espeja `app/(app)/sesiones`
 * de la web: stats (Completadas/En progreso/Planificadas), filtros (búsqueda/estado/
 * servicio/fecha/profesional) y acciones (✓ Completar, ⋯ estados/reasignar, revertir/
 * reactivar). Respeta el scope del profesional (solo sus sesiones) y reusa los
 * endpoints de /api/staff/sesion vía PacientesRepo (misma lógica que la ficha y la web).
 *
 * [onAbrirPaciente] permite tocar el nombre del paciente para ir a su ficha (opcional).
 */
@Composable
fun PantallaSesiones(
    ctx: ContextoStaff,
    onAbrirPaciente: ((pacienteId: String) -> Unit)? = null,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()

    var cargando by remember { mutableStateOf(true) }
    var cargaFallo by remember { mutableStateOf(false) }
    var sesiones by remember { mutableStateOf<List<SesionGlobal>>(emptyList()) }
    var profesionales by remember { mutableStateOf<List<RefNombre>>(emptyList()) }
    var intento by remember { mutableStateOf(0) }
    // Anti-doble-tap: mientras una acción de sesión corre, no se dispara otra.
    var accionando by remember { mutableStateOf(false) }

    // ── 📝 Receta / indicaciones de las sesiones atendidas ──
    // Permiso 'historia_clinica': sin él se completa (asistencia y cobro) sin nada clínico.
    val verHc = pe.saniape.app.data.staff.verHistoriaClinica(ctx)
    // ¿Esta sesión puede llevar receta? (módulo + permiso + especialidad del servicio).
    val recetaAplica = { s: SesionGlobal ->
        verHc && !s.pacienteId.isNullOrBlank() && pe.saniape.app.data.staff.recetaAplicaAtencion(
            ctx.modulosClinicos, ctx.puede("sesiones"), especialidadServicioId = s.especialidadId,
        )
    }
    val prefillReceta = { s: SesionGlobal ->
        pe.saniape.app.data.staff.prefillRecetaDeSesion(
            pacienteId = s.pacienteId.orEmpty(), pacienteNombre = s.pacienteNombre,
            sesionId = s.id, numero = s.numero, tratamientoId = s.tratamientoId,
            terapeutaSesion = s.terapeutaId, terapeutaTratamiento = s.terapeutaTratamientoId,
            diagnostico = s.diagnostico,
            // La del servicio: decide «indicaciones» vs receta en el cierre y la hoja.
            especialidadId = s.especialidadId,
        )
    }
    // Indicador por sesión: UNA lectura liviana, en segundo plano, solo con el módulo
    // encendido; se repite al emitir una. Un fallo deja la lista sin indicador.
    val recetasEmitidas = pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.emitidas
    var recetasPorSesion by remember { mutableStateOf<Map<String, pe.saniape.app.data.staff.RecetaVinculada>>(emptyMap()) }
    var abriendoReceta by remember { mutableStateOf(false) }
    val accionesNat = pe.saniape.app.ui.recordarAcciones()

    // Filtros
    var busqueda by remember { mutableStateOf("") }
    var filtroEstado by remember { mutableStateOf<String?>(null) }
    var filtroServicio by remember { mutableStateOf<String?>(null) }
    var filtroFecha by remember { mutableStateOf<String?>(null) }
    // "Mi agenda" por defecto si el usuario está vinculado a un profesional.
    var filtroProf by remember { mutableStateOf(ctx.miTerapeutaId) }

    // Modales
    // Completar abre el MISMO diálogo de la ficha (técnicas, mejorías desde la #2,
    // RX, cobro y en dental "¿Qué se le hizo hoy?"). Antes era 1 toque sin nada.
    var completar by remember { mutableStateOf<Pair<SesionGlobal, pe.saniape.app.data.staff.ContextoCompletar>?>(null) }
    var abriendoCompletar by remember { mutableStateOf<String?>(null) }   // id de la sesión que carga su contexto
    var cambioEstado by remember { mutableStateOf<Pair<SesionGlobal, String>?>(null) }
    var reasignar by remember { mutableStateOf<SesionGlobal?>(null) }
    // Ficha del paciente abierta en la pestaña 🏠 Ejercicios (se cerró una sesión de fisio
    // con "dejarle ejercicios").
    var fichaEjercicios by remember {
        mutableStateOf<Pair<pe.saniape.app.data.staff.PacienteStaff, pe.saniape.app.ui.clinica.fisio.IndicarEjercicios>?>(null)
    }
    // «＋ Ampliar» / «✓ Dar de alta» de la sesión que cerró el plan: la ficha con ese flujo abierto.
    var fichaAccion by remember {
        mutableStateOf<Pair<pe.saniape.app.data.staff.PacienteStaff, pe.saniape.app.data.staff.AperturaAccionTratamiento>?>(null)
    }
    // Servicios de evaluación psicológica: esa no se amplía así (sí se da de alta).
    var procsEvalPsico by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(Unit) {
        procsEvalPsico = runCatching { pe.saniape.app.data.staff.EvaluacionPsicoRepo.procedimientosEvaluacion() }.getOrDefault(emptySet())
    }
    var abriendoFicha by remember { mutableStateOf(false) }
    fun abrirFichaAccion(s: SesionGlobal, accion: pe.saniape.app.data.staff.AccionTratamientoFicha) {
        val pacId = s.pacienteId?.takeIf { it.isNotBlank() } ?: return
        val tId = s.tratamientoId ?: return
        if (abriendoFicha) return
        abriendoFicha = true
        scope.launch {
            val pac = pe.saniape.app.ui.conIndicador(pe.saniape.app.ui.Gestion.CARGANDO) {
                runCatching { PacientesRepo.porId(pacId) }.getOrNull()
            }
            abriendoFicha = false
            if (pac == null) pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Revisa tu conexión.")
            else fichaAccion = pac to pe.saniape.app.data.staff.AperturaAccionTratamiento(tId, accion)
        }
    }

    /**
     * Cierre con "dejarle ejercicios de apoyo" (fisio): a la ficha del paciente, pestaña
     * 🏠, con ESA sesión elegida (gemelo de `irAEjercicios` en /sesiones web).
     */
    suspend fun abrirFichaConEjercicios(s: SesionGlobal) {
        val pacId = s.pacienteId?.takeIf { it.isNotBlank() } ?: return
        val pac = pe.saniape.app.ui.conIndicador(pe.saniape.app.ui.Gestion.CARGANDO) {
            runCatching { PacientesRepo.porId(pacId) }.getOrNull()
        }
        if (pac == null) {
            // Sin señal (la sesión quedó en la cola) o la ficha no cargó: no se pierde nada.
            pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha. Déjale los ejercicios desde su ficha (pestaña 🏠) cuando tengas conexión.")
            return
        }
        fichaEjercicios = pac to pe.saniape.app.ui.clinica.fisio.IndicarEjercicios(s.id, s.tratamientoId)
    }

    fun recargar() {
        scope.launch {
            cargando = true; cargaFallo = false
            val r = runCatching { SesionesRepo.listar(soloTerapeutaId = ctx.miTerapeutaId) }
            r.onSuccess { sesiones = it }.onFailure { cargaFallo = true }
            cargando = false
        }
    }

    // Ejecuta una acción de sesión con anti-doble-tap + toast de éxito/error + recarga.
    fun accion(exito: String, bloque: suspend () -> Boolean) {
        if (accionando) return
        accionando = true
        scope.launch {
            val ok = runCatching { bloque() }.getOrDefault(false)
            if (ok) pe.saniape.app.ui.Toaster.exito(exito)
            else pe.saniape.app.ui.Toaster.error("No se pudo completar la acción")
            accionando = false
            recargar()
        }
    }

    // Multisede: la lista es de la sede activa. Al cambiar de sede solo se
    // recarga la lista (los profesionales no dependen de la sede).
    val sedeActiva by pe.saniape.app.data.staff.SedeActiva.estado.collectAsState()
    var primeraSede by remember { mutableStateOf(true) }
    LaunchedEffect(sedeActiva.filtro) {
        if (primeraSede) { primeraSede = false; return@LaunchedEffect }
        recargar()
    }

    LaunchedEffect(intento) {
        recargar()
        if (ctx.esGestor) {
            profesionales = runCatching { PacientesRepo.terapeutasActivos() }.getOrDefault(emptyList())
        }
    }

    LaunchedEffect(sesiones, recetasEmitidas) {
        val conReceta = sesiones.filter { it.estado == "Completada" && recetaAplica(it) }
        if (conReceta.isEmpty()) { recetasPorSesion = emptyMap(); return@LaunchedEffect }
        // Solo las sesiones completadas que admiten receta, por su id (sin traer recetas de más).
        val r = pe.saniape.app.data.staff.RecetaAtencionRepo.deSesiones(conReceta.map { it.id }) ?: return@LaunchedEffect
        recetasPorSesion = conReceta.mapNotNull { s ->
            pe.saniape.app.data.staff.recetaDeAtencion(r, null, s.id)?.let { s.id to it }
        }.toMap()
    }

    // Stats sobre el conjunto YA acotado por scope (lo que devuelve el repo).
    val completadas = sesiones.count { it.estado == "Completada" }
    val enProgreso = sesiones.count { it.estado == "En progreso" }
    val planificadas = sesiones.count { it.estado == "Planificada" }

    val servicios = remember(sesiones) { SesionesRepo.serviciosDe(sesiones) }

    val filtradas = remember(sesiones, busqueda, filtroEstado, filtroServicio, filtroFecha, filtroProf) {
        val q = busqueda.trim().lowercase()
        sesiones.filter { s ->
            (q.isBlank() ||
                (s.pacienteNombre?.lowercase()?.contains(q) == true) ||
                (s.terapeutaNombre?.lowercase()?.contains(q) == true)) &&
                (filtroEstado == null || s.estado == filtroEstado) &&
                (filtroServicio == null || s.procedimiento == filtroServicio) &&
                (filtroFecha == null || s.fecha == filtroFecha) &&
                (filtroProf == null || s.terapeutaId == filtroProf)
        }
    }

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Header navy
            Box(Modifier.fillMaxWidth().background(c.navyDark)
                .padding(horizontal = Sania.dim.xl, vertical = Sania.dim.lg)) {
                pe.saniape.app.ui.tutoriales.BotonAyuda("Sesiones", modifier = Modifier.align(Alignment.TopEnd))
                Column {
                    Text("Sesiones", color = c.sobreNavy, fontSize = Sania.txt.subtitulo, fontWeight = FontWeight.Bold)
                    Text("${sesiones.size} sesiones registradas", color = c.sobreNavy.copy(alpha = 0.7f),
                        fontSize = Sania.txt.pequeno)
                    ChipSede(Modifier.padding(top = 4.dp))
                }
            }

            if (cargando) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = c.navy) }
                return@Column
            }
            if (cargaFallo) {
                Box(Modifier.fillMaxSize().padding(Sania.dim.xxl), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("⚠", fontSize = 40.sp)
                        Text("No se pudieron cargar las sesiones.", color = c.error,
                            fontSize = Sania.txt.cuerpo, modifier = Modifier.padding(vertical = 10.dp))
                        Box(Modifier.clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.navy)
                            .clickable { intento++ }.padding(horizontal = 24.dp, vertical = 12.dp)) {
                            Text("Reintentar", color = c.sobreNavy, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                return@Column
            }

            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = Sania.dim.lg),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = Sania.dim.lg),
                verticalArrangement = Arrangement.spacedBy(Sania.dim.sm),
            ) {
                // Stats 3-col
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Sania.dim.sm)) {
                        StatSesion("✅", completadas, "Completadas", c.ok, Modifier.weight(1f))
                        StatSesion("🔄", enProgreso, "En progreso", c.info, Modifier.weight(1f))
                        StatSesion("📋", planificadas, "Planificadas", c.navy, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(Sania.dim.sm))
                }

                // Filtros
                item {
                    OutlinedTextField(
                        value = busqueda, onValueChange = { busqueda = it },
                        placeholder = { Text("Buscar por ${LocalTerminologiaPaciente.current.paciente} o profesional…", color = c.textoSuave) },
                        leadingIcon = { Text("🔍") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                    Spacer(Modifier.height(Sania.dim.sm))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FiltroChip("Estado", filtroEstado, ESTADOS, { filtroEstado = it }, Modifier.weight(1f))
                        FiltroChip("Servicio", filtroServicio, servicios, { filtroServicio = it }, Modifier.weight(1f))
                    }
                    if (ctx.esGestor && profesionales.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FiltroProfesional(filtroProf, profesionales, ctx.miTerapeutaId) { filtroProf = it }
                    }
                    if (filtroFecha != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.chipBg)
                                .clickable { filtroFecha = null }.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                Text("📅 ${filtroFecha}  ✕", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(Sania.dim.xs))
                }

                if (filtradas.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("✨", fontSize = 34.sp)
                                Text(
                                    if (busqueda.isNotBlank() || filtroEstado != null || filtroServicio != null || filtroFecha != null)
                                        "No se encontraron sesiones con esos filtros"
                                    else "No hay sesiones registradas",
                                    color = c.textoSuave, fontSize = Sania.txt.cuerpo,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                } else {
                    items(filtradas, key = { it.id }) { s ->
                        TarjetaSesion(
                            s = s, ctx = ctx,
                            onAbrirPaciente = onAbrirPaciente,
                            onCompletar = {
                                if (accionando || abriendoCompletar != null) return@TarjetaSesion
                                abriendoCompletar = s.id
                                scope.launch {
                                    val ctxC = pe.saniape.app.ui.conIndicador(pe.saniape.app.ui.Gestion.CARGANDO) {
                                        runCatching { SesionesRepo.contextoCompletar(s) }.getOrNull()
                                    }
                                    abriendoCompletar = null
                                    if (ctxC != null) completar = s to ctxC
                                    else pe.saniape.app.ui.Toaster.error("No se pudo abrir la sesión. Revisa tu conexión.")
                                }
                            },
                            onEstado = { est -> cambioEstado = s to est },
                            onReasignar = { reasignar = s },
                            onRevertir = {
                                accion("Sesión reabierta") { PacientesRepo.cambiarEstadoSesion(s.id, "Planificada") }
                            },
                            onReactivar = {
                                accion("Sesión reactivada") { PacientesRepo.cambiarEstadoSesion(s.id, "Planificada", motivo = "") }
                            },
                            // La última sesión del plan ya se atendió (gemelo de /sesiones web).
                            terminado = pe.saniape.app.data.staff.accionesSesionTerminada(
                                tipo = null, estado = s.estado,
                                tratamiento = s.tratamientoId?.let {
                                    pe.saniape.app.data.staff.TratamientoParaTerminar(s.tratamientoEstado, s.tratamientoTotalSesiones, s.tratamientoCompletadas)
                                },
                                puedeSesiones = ctx.puede("sesiones"),
                                pacienteInactivo = pe.saniape.app.data.staff.fichaInactiva(s.pacienteEstado),
                                esEvaluacionPsico = s.procedimientoId != null && s.procedimientoId in procsEvalPsico,
                                numero = s.numero,
                            ).takeIf { it.alguna && s.pacienteId != null },
                            onAmpliar = { abrirFichaAccion(s, pe.saniape.app.data.staff.AccionTratamientoFicha.AMPLIAR) },
                            onDarAlta = { abrirFichaAccion(s, pe.saniape.app.data.staff.AccionTratamientoFicha.ALTA) },
                            textoReceta = if (s.estado == "Completada" && recetaAplica(s))
                                pe.saniape.app.data.staff.textoDarReceta(ctx.modulosClinicos, s.especialidadId) else null,
                            recetaVinculada = recetasPorSesion[s.id],
                            onReceta = { pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.abrir(prefillReceta(s), yaTiene = recetasPorSesion[s.id]) },
                            onVerReceta = { r ->
                                if (!abriendoReceta) {
                                    abriendoReceta = true
                                    scope.launch {
                                        try {
                                            val titulo = r.nombreHoja + " " + r.numeroTexto
                                            if (!pe.saniape.app.ui.clinica.recetas.abrirRecetaImpresa(accionesNat, r.id, titulo))
                                                pe.saniape.app.ui.Toaster.error("No se pudo abrir. Revisa tu conexión.")
                                        } finally { abriendoReceta = false }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // ── Modal: completar (el mismo de la ficha) ──
    completar?.let { (sg, cc) ->
        // esServicioDental da true cuando la clínica NO tiene odontología (DALU): sin
        // este chequeo, completar desde Sesiones mostraba "¿Qué se le hizo hoy?" en fisio.
        val esDental = verHc && ctx.haceOdontologia && pe.saniape.app.data.staff.esServicioDental(cc.especialidadId, ctx.mapaDental)
        // 📷 Fotos de la sesión (mismo bloque que la ficha), si el tratamiento se conoce.
        val fotosSesion = remember(sg.id) { pe.saniape.app.ui.clinica.pacientes.FotosSesionPendientes() }
        val conFotos = verHc && sg.tratamientoId != null && !sg.pacienteId.isNullOrBlank() &&
            pe.saniape.app.ui.clinica.pacientes.recordarFotosActivas(ctx.can("fotosEvolutivas")) == true
        // Fisioterapia (EVA, chips, dictado): por el servicio del tratamiento, como la web.
        val esFisio = verHc && pe.saniape.app.data.staff.citaEsFisio(ctx.mapaFisio, especialidadServicioId = cc.especialidadId)
        // 🏠 "¿Le dejas ejercicios de apoyo?" (como la web y la ficha): solo en una sesión de
        // fisio, con permiso de sesiones y con paciente al que abrirle la ficha.
        val dejarEjercicios = remember(sg.id) { mutableStateOf(false) }
        val ofreceEjercicios = esFisio && ctx.puede("sesiones") && !sg.pacienteId.isNullOrBlank()
        // 📋 Escalas marcadas en el cierre: se guardan tras completar.
        val escalasCierre = remember(sg.id) { mutableStateOf<Map<String, List<Int?>>>(emptyMap()) }
        // 🩺 Signos vitales (opcional): el triaje de la cita de la sesión, si la clínica lo toma aquí.
        val vitalesCierre = pe.saniape.app.ui.clinica.fisio.recordarVitalesCierre(
            activo = verHc && pe.saniape.app.data.staff.triajeEnCitaDe(ctx.modulosClinicos, cc.especialidadId, null, false),
            citaId = null, sesionId = sg.id, pacienteId = sg.pacienteId, camposClinica = ctx.modulosClinicos.camposTriaje,
        )
        pe.saniape.app.ui.clinica.pacientes.ModalCompletarSesion(
            escalas = if (verHc && ctx.can("escalas") && !sg.pacienteId.isNullOrBlank()) escalasCierre else null,
            vitales = vitalesCierre,
            fotosSesion = if (conFotos) fotosSesion else null,
            dejarEjercicios = if (ofreceEjercicios) dejarEjercicios else null,
            ses = cc.ses,
            anterior = cc.anterior,
            tecnicasSugeridas = cc.tecnicasSugeridas,
            puedePagos = ctx.puede("pagos"),
            pacienteId = sg.pacienteId.orEmpty(),
            tratamientoId = sg.tratamientoId,
            procedimientoId = sg.procedimientoId,
            esDental = esDental,
            esFisio = esFisio,
            especialidadId = cc.especialidadId,
            onCancelar = { completar = null },
            onConfirmar = { tecnicas, mejorias, dejoRx, pago, piezas, eva ->
                completar = null
                if (accionando) return@ModalCompletarSesion
                accionando = true
                val escalasMarcadas = if (verHc) escalasCierre.value else emptyMap()
                val fotosElegidas = if (conFotos) fotosSesion.copia() else emptyList()
                val fotosVisibles = fotosSesion.visiblePaciente
                val conEjercicios = ofreceEjercicios && dejarEjercicios.value
                scope.launch {
                    val r = PacientesRepo.cambiarEstadoSesionDetalle(
                        sg.id, "Completada",
                        notas = tecnicas,
                        // Sin 'historia_clinica' no se manda nada clínico (null = no tocar).
                        mejorias = if (!verHc) null else if (cc.ses.numero > 1 || mejorias != null) mejorias.orEmpty() else null,
                        rxPendiente = dejoRx.takeIf { verHc },
                        piezas = piezas,
                        eva = eva,
                    )
                    if (r.registrada) {
                        if (!r.encolada) pe.saniape.app.ui.Toaster.exito("Sesión #${cc.ses.numero} completada")
                        // 📝 "¿Le dejas indicaciones?" DESPUÉS del éxito (sin señal no: necesita red).
                        // La especialidad sale del contexto de completar (ya leída al abrir).
                        if (!r.encolada && recetaAplica(sg.copy(especialidadId = sg.especialidadId ?: cc.especialidadId))) {
                            pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.ofrecer(prefillReceta(sg))
                        }
                        // Aprender las técnicas en la especialidad del tratamiento (segundo
                        // plano; sin señal se descarta, no se encola).
                        if (!r.encolada) tecnicas?.let {
                            pe.saniape.app.data.staff.TecnicasRepo.registrar(it, cc.especialidadId, sg.pacienteNombre)
                        }
                        // 🩺 Signos vitales de la sesión: el triaje de su cita.
                        pe.saniape.app.ui.clinica.fisio.vitalesTrasCompletar(true, vitalesCierre?.takeIf { verHc })
                        // 🧰 Lo usado del inventario (el servidor elige el consultorio).
                        pe.saniape.app.ui.clinica.fisio.consumoTrasCompletar(true, null, sg.id)
                        val tratId = sg.tratamientoId
                        if (tratId != null) {
                            pe.saniape.app.ui.clinica.pacientes.fotosTrasCompletar(
                                true, r.encolada, sg.pacienteId.orEmpty(), tratId, fotosElegidas, fotosVisibles,
                                sesionIdOffline = sg.id) { sg.id }
                        }
                        if (pago != null && tratId != null) {
                            val rp = PacientesRepo.cobrarSesionDetalle(tratId, sg.id, pago.first, pago.second, null, fecha = null)
                            if (rp.registrada) pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(sg.pacienteId, pago.second)
                            if (!rp.registrada) pe.saniape.app.ui.Toaster.error(
                                "La sesión se completó, pero el cobro no se registró" +
                                    (rp.rechazo?.error?.let { ": $it" } ?: "") + ". Cóbrala desde la ficha (💳 Cobrar)."
                            )
                        }
                    } else {
                        pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo completar la sesión")
                        sg.tratamientoId?.let { tratId ->
                            pe.saniape.app.ui.clinica.pacientes.fotosTrasCompletar(
                                false, false, sg.pacienteId.orEmpty(), tratId, fotosElegidas, fotosVisibles) { sg.id }
                        }
                    }
                    sg.pacienteId?.takeIf { it.isNotBlank() }?.let { pacId ->
                        pe.saniape.app.ui.clinica.escalas.escalasTrasCompletar(r.registrada, r.encolada, pacId, null,
                            cc.especialidadId, escalasMarcadas)
                    }
                    accionando = false
                    recargar()
                    // "Dejarle ejercicios de apoyo": solo si la sesión quedó completada.
                    if (r.registrada && conEjercicios) abrirFichaConEjercicios(sg)
                }
            },
        )
    }

    // ── Modal: cambio de estado / reprogramar (el mismo de la ficha) ──
    cambioEstado?.let { (ses, est) ->
        pe.saniape.app.ui.clinica.pacientes.ModalEstadoSesion(
            numero = ses.numero, estado = est,
            fechaInicial = ses.fecha, horaInicial = ses.hora,
            subtitulo = ses.pacienteNombre,
            guardando = accionando,
            onCancelar = { if (!accionando) cambioEstado = null },
            onConfirmar = { motivo, fecha, hora ->
                if (accionando) return@ModalEstadoSesion
                accionando = true
                scope.launch {
                    val r = PacientesRepo.cambiarEstadoSesionDetalle(ses.id, est, motivo = motivo, fecha = fecha, hora = hora)
                    accionando = false
                    if (r.registrada) {
                        cambioEstado = null
                        if (!r.encolada) pe.saniape.app.ui.Toaster.exito(
                            if (est == "Reprogramada") "Sesión reprogramada" else "Sesión marcada como $est"
                        )
                        recargar()
                    } else {
                        // El modal queda abierto (p. ej. sin cupo: elegir otra hora).
                        pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo actualizar la sesión")
                    }
                }
            },
        )
    }

    // ── Modal: reasignar profesional ──
    reasignar?.let { ses ->
        ModalReasignarProfesional(
            ses = ses, profesionales = profesionales,
            onCancelar = { reasignar = null },
            onConfirmar = { profId ->
                reasignar = null
                accion("Profesional reasignado") { PacientesRepo.reasignarSesion(ses.id, profId) }
            },
        )
    }

    // ── Ficha del paciente en la pestaña 🏠 (tras "dejarle ejercicios de apoyo") ──
    // Encima de la lista, como la ficha que abre la agenda; al cerrarla se vuelve a Sesiones.
    fichaAccion?.let { (pac, ap) ->
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            pe.saniape.app.tutoriales.PantallaTutorial("Ficha") { pe.saniape.app.ui.clinica.pacientes.PantallaFichaPaciente(
                ctx = ctx, pacienteInicial = pac,
                onCerrar = { fichaAccion = null; recargar() },
                accionTratamientoAlAbrir = ap,
            ) }
        }
    }
    fichaEjercicios?.let { (pac, indicar) ->
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            pe.saniape.app.tutoriales.PantallaTutorial("Ficha") { pe.saniape.app.ui.clinica.pacientes.PantallaFichaPaciente(
                ctx = ctx, pacienteInicial = pac,
                onCerrar = { fichaEjercicios = null; recargar() },
                ejerciciosAlAbrir = indicar,
            ) }
        }
    }
}

private val ESTADOS = listOf(
    "Completada", "En progreso", "Planificada", "Reprogramada", "No asistió", "Cancelada", "Otro",
)

// ── Stat card compacta ──
@Composable
private fun StatSesion(icono: String, valor: Int, etq: String, color: Color, modifier: Modifier = Modifier) {
    val c = Sania.colors
    Column(
        modifier.clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp)).padding(12.dp),
    ) {
        Text(icono, fontSize = 18.sp)
        Text("$valor", color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(etq, color = c.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

// ── Filtro tipo dropdown (con opción "Todos") ──
@Composable
private fun FiltroChip(
    titulo: String, seleccion: String?, opciones: List<String>,
    onSeleccion: (String?) -> Unit, modifier: Modifier = Modifier,
) {
    val c = Sania.colors
    var abierto by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                .background(if (seleccion != null) c.chipBg else c.superficie)
                .border(1.dp, if (seleccion != null) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .clickable { abierto = true }.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                seleccion ?: titulo,
                color = if (seleccion != null) c.navy else c.textoSuave,
                fontSize = 12.sp, fontWeight = if (seleccion != null) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Text("▾", color = c.textoSuave, fontSize = 11.sp)
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            DropdownMenuItem(text = { Text("Todos") }, onClick = { onSeleccion(null); abierto = false })
            opciones.forEach { op ->
                DropdownMenuItem(text = { Text(op) }, onClick = { onSeleccion(op); abierto = false })
            }
        }
    }
}

@Composable
private fun FiltroProfesional(
    seleccion: String?, profesionales: List<RefNombre>, miTerapeutaId: String?,
    onSeleccion: (String?) -> Unit,
) {
    val c = Sania.colors
    var abierto by remember { mutableStateOf(false) }
    val nombreSel = profesionales.find { it.id == seleccion }?.nombre
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                .background(if (seleccion != null) c.chipBg else c.superficie)
                .border(1.dp, if (seleccion != null) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .clickable { abierto = true }.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                nombreSel?.let { if (seleccion == miTerapeutaId) "👤 Mi agenda — $it" else it } ?: "Todo el personal",
                color = if (seleccion != null) c.navy else c.textoSuave, fontSize = 12.sp,
                fontWeight = if (seleccion != null) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Text("▾", color = c.textoSuave, fontSize = 11.sp)
        }
        DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            DropdownMenuItem(text = { Text("Todo el personal") }, onClick = { onSeleccion(null); abierto = false })
            profesionales.forEach { p ->
                DropdownMenuItem(
                    text = { Text(if (p.id == miTerapeutaId) "👤 Mi agenda — ${p.nombre}" else p.nombre) },
                    onClick = { onSeleccion(p.id); abierto = false },
                )
            }
        }
    }
}

// ── Tarjeta de sesión ──
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TarjetaSesion(
    s: SesionGlobal,
    ctx: ContextoStaff,
    onAbrirPaciente: ((String) -> Unit)?,
    onCompletar: () -> Unit,
    onEstado: (String) -> Unit,
    onReasignar: () -> Unit,
    onRevertir: () -> Unit,
    onReactivar: () -> Unit,
    /** "📝 Dar indicaciones" (solo en la sesión completada); null = no aplica. */
    textoReceta: String? = null,
    /** Receta ya vinculada a esta sesión (indicador + "🖨 Ver"). */
    recetaVinculada: pe.saniape.app.data.staff.RecetaVinculada? = null,
    onReceta: () -> Unit = {},
    onVerReceta: (pe.saniape.app.data.staff.RecetaVinculada) -> Unit = {},
    /** Sesión que cerró el plan: ＋ Ampliar / ✓ Dar de alta (null = no aplica). */
    terminado: pe.saniape.app.data.staff.AccionesTerminado? = null,
    onAmpliar: () -> Unit = {},
    onDarAlta: () -> Unit = {},
) {
    val moneda = pe.saniape.app.ui.monedaUI()
    val c = Sania.colors
    val (badgeFg, badgeBg) = colorEstado(s.estado, c)

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // # de sesión
            Box(Modifier.width(34.dp), Alignment.CenterStart) {
                Text(
                    "#${s.numero}", color = if (s.estado == "Cancelada" || s.estado == "No asistió") c.textoSuave else c.navy,
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                )
            }
            Column(Modifier.weight(1f)) {
                val nombre = s.pacienteNombre ?: "—"
                if (onAbrirPaciente != null && s.pacienteId != null) {
                    Text(nombre, color = c.navy, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { onAbrirPaciente(s.pacienteId) })
                } else {
                    Text(nombre, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.fecha + (s.hora?.let { " · ${it.take(5)}" } ?: ""),
                        color = c.textoSuave, fontSize = 11.sp)
                    s.duracion?.let {
                        Text(" · $it min", color = c.textoSuave, fontSize = 11.sp)
                    }
                    recetaVinculada?.let {
                        Text(" · ${pe.saniape.app.data.staff.etiquetaRecetaVinculada(it)}", color = c.purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // Badge estado
            Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(badgeBg)
                .padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(s.estado, color = badgeFg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            s.procedimiento?.let {
                Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.tealBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(it, color = c.teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(6.dp))
            }
            s.terapeutaNombre?.let {
                Text(it, color = c.textoSuave, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            } ?: Spacer(Modifier.weight(1f))
            // Costo (solo con permiso de pagos y si no es paquete)
            if (ctx.puede("pagos")) {
                val costo = s.costoMostrar
                if (costo != null) {
                    Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.tealBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)) {
                        Text("${simboloMoneda(moneda)} ${fmt(costo)}", color = c.teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Motivo de estado (si lo hay)
        s.motivoEstado?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }

        // Acciones — solo si tiene permiso de sesiones. La misma regla que la fila de la
        // ficha (repartirAccionesSesion): la del momento (+ a lo sumo una) y el resto en
        // «⋯ Más». «↩ Revertir» ya no queda a la vista en cada completada: va al ⋯, en
        // rojo al final (con «✕ Canceló»). Cada acción conserva su handler de siempre.
        if (ctx.puede("sesiones")) {
            val acciones = buildList {
                if (s.pendiente) {
                    add(AccionSesion.Completar)
                    add(AccionSesion.Reasignar)
                    addAll(ACCIONES_ESTADO_SESION)
                }
                if (s.estado == "Completada") {
                    add(AccionSesion.Revertir)
                    // Receta / indicaciones de la sesión atendida: verla si ya tiene, si no darla.
                    when {
                        recetaVinculada != null -> add(AccionSesion.VerReceta)
                        textoReceta != null -> add(AccionSesion.Receta)
                    }
                }
                if (s.estado == "Cancelada" || s.estado == "No asistió" || s.estado == "Otro") add(AccionSesion.Reactivar)
                // ¿Más sesiones o alta? (la sesión que cerró el plan).
                if (terminado?.ampliar == true) add(AccionSesion.Ampliar)
                if (terminado?.alta == true) add(AccionSesion.Alta)
            }
            val plan = repartirAccionesSesion(s.estado, acciones)
            fun texto(a: AccionSesion): String = when (a) {
                AccionSesion.VerReceta -> recetaVinculada?.let { "🖨 ${it.nombreHoja}" } ?: textoAccionSesion(a)
                AccionSesion.Receta -> textoReceta ?: textoAccionSesion(a)
                else -> textoAccionSesion(a)
            }
            fun ejecutar(a: AccionSesion) {
                when (a) {
                    AccionSesion.Completar -> onCompletar()
                    AccionSesion.Reasignar -> onReasignar()
                    AccionSesion.Revertir -> onRevertir()
                    AccionSesion.VerReceta -> recetaVinculada?.let { onVerReceta(it) }
                    AccionSesion.Receta -> onReceta()
                    AccionSesion.Reactivar -> onReactivar()
                    AccionSesion.Ampliar -> onAmpliar()
                    AccionSesion.Alta -> onDarAlta()
                    // Reprogramar / No asistió / Canceló / Otro: el modal de siempre.
                    else -> estadoDeAccionSesion(a)?.let { onEstado(it) }
                }
            }
            if (plan.visibles.isNotEmpty() || plan.menu.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    plan.primaria?.let { a ->
                        BotonTarjeta(texto(a), colorAccionSesionGlobal(a), lleno = true) { ejecutar(a) }
                    }
                    plan.secundarias.forEach { a ->
                        BotonTarjeta(texto(a), colorAccionSesionGlobal(a)) { ejecutar(a) }
                    }
                    MenuMas(
                        grupos = plan.menu,
                        texto = { texto(it) },
                        onAccion = { ejecutar(it) },
                        rojo = { it in ROJAS_SESION },
                        descripcion = "Más acciones de la sesión ${s.numero}",
                    )
                }
            }
        }
    }
}

/** Color de cada acción de la sesión a la vista (el mismo criterio que la ficha). */
@Composable
private fun colorAccionSesionGlobal(a: AccionSesion): Color {
    val c = Sania.colors
    return when (a) {
        AccionSesion.Completar -> c.navy
        AccionSesion.VerReceta, AccionSesion.Receta -> c.purple
        AccionSesion.Alta -> c.ok
        AccionSesion.Ampliar -> c.info
        else -> c.textoSuave
    }
}

private fun colorEstado(estado: String, c: pe.saniape.app.ui.theme.SaniaColors): Pair<Color, Color> = when (estado) {
    "Completada" -> c.ok to c.okBg
    "En progreso" -> c.info to c.infoBg
    "Planificada" -> c.navy to c.chipBg
    "Reprogramada" -> c.pend to c.pendBg
    "No asistió", "Cancelada" -> c.error to c.errorBg
    else -> c.textoSuave to c.chipBg
}

private fun fmt(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else ((v * 100).toLong() / 100.0).toString()

// ── Modal reasignar profesional ──
@Composable
private fun ModalReasignarProfesional(
    ses: SesionGlobal, profesionales: List<RefNombre>,
    onCancelar: () -> Unit, onConfirmar: (String) -> Unit,
) {
    val c = Sania.colors
    var profId by remember { mutableStateOf(ses.terapeutaId ?: "") }
    var abierto by remember { mutableStateOf(false) }
    val nombreSel = profesionales.find { it.id == profId }?.nombre

    DialogoForm(
        titulo = "👤 Cambiar profesional",
        subtitulo = "Sesión #${ses.numero} · ${ses.fecha}",
        textoAccion = "Confirmar",
        accionHabilitada = profId.isNotBlank() && profId != ses.terapeutaId,
        onCancelar = onCancelar,
        onAccion = { onConfirmar(profId) },
    ) {
        Text("El nuevo profesional la verá en su agenda y el anterior dejará de verla.",
            color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp))
        TarjetaForm(titulo = "Profesional", icono = "👤") {
            Box {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                        .clickable { abierto = true }.padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(nombreSel ?: "Selecciona un profesional…",
                        color = if (nombreSel != null) c.texto else c.textoSuave, fontSize = 14.sp)
                    Text("▾", color = c.textoSuave)
                }
                DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                    profesionales.forEach { p ->
                        DropdownMenuItem(text = { Text(p.nombre) }, onClick = { profId = p.id; abierto = false })
                    }
                }
            }
        }
    }
}
