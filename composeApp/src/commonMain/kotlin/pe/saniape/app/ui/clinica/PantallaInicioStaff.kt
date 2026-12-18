package pe.saniape.app.ui.clinica

import pe.saniape.app.data.staff.horaPrincipal
import pe.saniape.app.data.staff.resumen
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import pe.saniape.app.ui.theme.Movim
import pe.saniape.app.ui.theme.tarjeta
import androidx.compose.ui.draw.shadow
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.data.staff.CitaAgenda
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.DashboardRepo
import pe.saniape.app.data.staff.StatsDashboard
import pe.saniape.app.data.staff.AccionSala
import pe.saniape.app.data.staff.AgendaRepo
import pe.saniape.app.data.staff.FilaSala
import pe.saniape.app.data.staff.PendienteSala
import pe.saniape.app.data.staff.VIDA_PENDIENTE_MS
import pe.saniape.app.data.staff.aplicarAccionSala
import pe.saniape.app.data.staff.aplicarPendientes
import pe.saniape.app.data.staff.avisoAccionSala
import pe.saniape.app.data.staff.baseDeAccionSala
import pe.saniape.app.data.staff.entradaSalaDeAgenda
import pe.saniape.app.data.staff.gruposSalaDeAgenda
import pe.saniape.app.data.staff.nombrePacienteSala
import pe.saniape.app.data.staff.pasarEnInicio
import pe.saniape.app.data.staff.podarPendientes
import pe.saniape.app.data.staff.profesionalSala
import pe.saniape.app.data.staff.respuestaSala
import pe.saniape.app.data.staff.sigueVisibleEnInicio
import pe.saniape.app.data.staff.monedaDeSede
import pe.saniape.app.ui.hora12
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.nombreDeSaludo

/**
 * Inicio del staff: saludo con fecha, PRÓXIMA CITA destacada, stats, avisos tocables
 * (sin confirmar / sin profesional → Agenda), accesos rápidos y la agenda de hoy.
 * Los stats vienen ya filtrados por miTerapeutaId desde /api/dashboard/stats.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PantallaInicioStaff(
    ctx: ContextoStaff,
    onIrAgenda: () -> Unit = {},
    /**
     * Tocar UNA cita (la «siguiente» o una fila de la agenda de hoy): la agenda abre
     * en su detalle, no solo en la pestaña (DALU, 24/10/2026: «no la lleva a ningún
     * lado»). Sin él, cae en la agenda como antes.
     */
    onAbrirCita: (citaId: String) -> Unit = { onIrAgenda() },
    onIrPacientes: () -> Unit = {},
    onAbrirCaja: (() -> Unit)? = null,
    onBuscar: (() -> Unit)? = null,
    // Navegar a otra pantalla de la app (Primeros pasos: "Profesionales", "Agenda"…).
    onIr: (String) -> Unit = {},
    /** Inicio «Negocio» del admin: abrir un reporte (Deudores, Métodos, Nuevos, Cierres, Mes a mes). */
    onAbrirReporte: ((pe.saniape.app.ui.clinica.reportes.VistaReportes) -> Unit)? = null,
) = pe.saniape.app.tutoriales.PantallaTutorial("Inicio") {
    val c = Sania.colors
    // Muestra al instante lo último cargado (sobrevive al cambio de tab) y refresca en
    // segundo plano. Spinner de pantalla completa SOLO la primera vez (sin caché).
    // Memoria (cambio de tab) → disco (app recién abierta, incluso sin señal) → nada.
    // Multisede: las stats son de la sede activa. Al cambiar de sede se recargan
    // UNA vez (clave del efecto de abajo); sin multisede la sede es siempre "".
    val sedeActiva by pe.saniape.app.data.staff.SedeActiva.estado.collectAsState()
    val sedeFiltro = sedeActiva.filtro?.sedeId ?: ""
    var stats by remember(sedeFiltro) { mutableStateOf(DashboardRepo.cacheVigente ?: DashboardRepo.desdeDisco()) }
    var cargando by remember(sedeFiltro) { mutableStateOf(stats == null) }
    // 🔔 Notificaciones in-app (misma tabla que la campanita web). No es push (eso será FCM).
    var notifs by remember { mutableStateOf<List<pe.saniape.app.data.staff.NotificacionClinica>>(emptyList()) }
    var verNotifs by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // 📜 Términos nuevos sin aceptar (solo el Admin; el servidor decide). Una lectura al abrir.
    var terminosPendientes by remember { mutableStateOf<pe.saniape.app.data.staff.EstadoTerminos?>(null) }
    androidx.compose.runtime.LaunchedEffect(ctx.esAdmin) {
        if (ctx.esAdmin) terminosPendientes = pe.saniape.app.data.staff.LegalRepo.estado()
    }

    // 🪑 Sala de espera (todas las clínicas, 09/11/2026). Con sala médica (triaje o
    // flujo médico) también se pide la `cola` (llegada / triaje / consulta de la
    // atención), como el Inicio web. Sin sala médica (DALU) la URL es la de siempre.
    val conCola = ctx.modulosClinicos.salaEspera

    // Relectura con espera: una ráfaga de cambios (Realtime, ▶ Pasar y su propio
    // aviso Realtime) = una sola relectura, 1,2 s después del último y a lo sumo
    // 5 s después del primero (una clínica con mucho movimiento igual se pone al
    // día). Solo se reinicia la ESPERA: un stats() en vuelo nunca se cancela; lo
    // que llegue mientras tanto arma la ráfaga siguiente (resolución 6).
    val rafagaInicio = remember { pe.saniape.app.data.staff.RafagaEventos(esperaMs = 1_200, maxEsperaMs = 5_000) }
    val senalRelectura = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    val releerActual: () -> Unit = remember {
        {
            rafagaInicio.evento(pe.saniape.app.data.staff.relojMonotonoMs())
            senalRelectura.trySend(Unit)
        }
    }
    LaunchedEffect(sedeFiltro, conCola) {
        while (true) {
            senalRelectura.receive()
            while (true) {
                val falta = rafagaInicio.faltan(pe.saniape.app.data.staff.relojMonotonoMs()) ?: break
                if (falta <= 0L) break
                kotlinx.coroutines.delay(falta)
            }
            rafagaInicio.disparar() ?: continue
            runCatching { DashboardRepo.stats(conCola) }.getOrNull()?.let { stats = it }
        }
    }

    // Metas de comisión. Se autooculta si no tiene ninguna: solo comisiona quien
    // la clínica configuró, y a los demás no debe salirles un hueco vacío.
    var metas by remember { mutableStateOf<List<pe.saniape.app.data.staff.AvanceMeta>>(emptyList()) }

    // La clave es Reanudacion.contador, no Unit: con Unit esto corría UNA vez por
    // montaje, así que al volver a la app tras agendar una cita la agenda seguía
    // mostrando lo de antes y había que refrescar a mano. Ahora cada vuelta al
    // frente vuelve a consultar.
    // Cambio de sede: SOLO las stats (notificaciones y metas no son por sede).
    var primeraSede by remember { mutableStateOf(true) }
    LaunchedEffect(sedeFiltro) {
        if (primeraSede) { primeraSede = false; return@LaunchedEffect }
        try { DashboardRepo.stats(conCola)?.let { stats = it } } catch (_: Exception) {}
        cargando = false
    }
    LaunchedEffect(pe.saniape.app.ui.Reanudacion.contador) {
        // Refresca aunque haya caché (para traer lo nuevo), pero sin borrar la pantalla:
        // si ya hay stats visibles, el spinner no aparece (cargando ya es false).
        try { DashboardRepo.stats(conCola)?.let { stats = it } } catch (_: Exception) {}
        cargando = false
        notifs = runCatching { pe.saniape.app.data.staff.NotificacionesRepo.listar(ctx.puede("pagos")) }.getOrDefault(emptyList())
        metas = pe.saniape.app.data.staff.MetasRepo.mias()
    }

    // Realtime: "Agenda de hoy" se actualiza sola cuando alguien agenda o cambia
    // una cita desde el panel. La pantalla de Agenda ya estaba suscrita, pero el
    // Inicio NO — y es la primera que se ve al abrir la app, así que era justo
    // donde se notaba: llegaba el aviso al celular, se abría Sania y la cita
    // nueva no estaba hasta refrescar a mano (2026-08-11).
    // Es TAMBIÉN la escucha de la sala de espera del Inicio: no se abre otro canal.
    // Con espera (releerActual): una ráfaga de cambios = una relectura.
    LaunchedEffect(Unit) {
        pe.saniape.app.data.staff.RealtimeAgenda.suscribir(this) {
            // Solo las stats: recargar las notificaciones aquí las marcaría como
            // vistas sin que el usuario las haya visto.
            releerActual()
        }
    }

    // ── 🪑 Sala de espera: «Sigue» (resolución 6 del plan) ──
    // Solo con sala médica o desde la primera llegada de HOY que trae /stats
    // (sigueVisibleEnInicio). Sin eso (DALU sin «Llegó») no hay reloj ni nada más.
    // salaLocal: lo pasado en este teléfono, hasta que la agenda lo traiga.
    var salaLocal by remember { mutableStateOf<Map<String, PendienteSala>>(emptyMap()) }
    var moviendoSala by remember { mutableStateOf<Set<String>>(emptySet()) }
    var ahoraSala by remember { mutableStateOf(Clock.System.now()) }
    val zonaSala = pe.saniape.app.data.staff.zonaActivaId()
    val hoySala = pe.saniape.app.data.staff.hoyClinicaIso(ahoraSala)
    val entradasSala = remember(stats, hoySala) {
        stats?.agendaHoy.orEmpty().map { entradaSalaDeAgenda(it, hoySala) }
    }
    val sigueVisible = sigueVisibleEnInicio(conCola, aplicarPendientes(entradasSala, salaLocal), hoySala, zonaSala)
    LaunchedEffect(sigueVisible) {
        if (!sigueVisible) return@LaunchedEffect
        while (true) {
            ahoraSala = Clock.System.now()
            kotlinx.coroutines.delay(60_000)
        }
    }
    // Cada recarga poda lo que la agenda ya trae (o lo confirmado hace rato).
    LaunchedEffect(entradasSala) {
        salaLocal = podarPendientes(entradasSala, salaLocal, Clock.System.now().toEpochMilliseconds(), zonaSala)
    }
    // Sin señal: al vaciarse la cola, lo encolado ya se envió (o se rechazó
    // después, sin aviso aquí). Lo optimista sin confirmar vence solo y la agenda
    // del servidor vuelve a mandar.
    val agendaHoyActual by androidx.compose.runtime.rememberUpdatedState(stats?.agendaHoy.orEmpty())
    LaunchedEffect(Unit) {
        var habia = false
        pe.saniape.app.data.offline.EstadoSync.pendientes.collect { n ->
            if (n > 0) { habia = true; return@collect }
            if (!habia) return@collect
            habia = false
            val antes = salaLocal
            salaLocal = pe.saniape.app.data.staff.confirmarEncolados(
                salaLocal, Clock.System.now().toEpochMilliseconds(), moviendoSala,
            )
            if (salaLocal !== antes) launch {
                releerActual()
                kotlinx.coroutines.delay(VIDA_PENDIENTE_MS + 500)
                salaLocal = podarPendientes(
                    agendaHoyActual.map { entradaSalaDeAgenda(it, hoySala) }, salaLocal,
                    Clock.System.now().toEpochMilliseconds(), zonaSala,
                )
            }
        }
    }
    // ▶ Pasar: NUNCA con sala médica (pasarEnInicio, resolución 8: va por clínica).
    // `ctx` ya es el contexto cargado (el Inicio no se pinta sin él).
    val puedePasarSala = pasarEnInicio(ctx.modulosClinicos.mapaMedico, ctx.modulosClinicos.triaje, contextoListo = true) &&
        (ctx.puede("agendar") || ctx.puede("sesiones"))
    val miTerapeutaSala = ctx.miTerapeutaId.takeIf { stats?.esProfesional == true }
    val pasarSala: (FilaSala) -> Unit = pasar@{ f ->
        val cita = stats?.agendaHoy?.firstOrNull { it.id == f.citaId } ?: return@pasar
        if (!puedePasarSala || cita.id in moviendoSala) return@pasar
        val entrada = entradaSalaDeAgenda(cita, hoySala)
        val previa = salaLocal[cita.id]
        val optimista = aplicarAccionSala(AccionSala.PASAR, baseDeAccionSala(entrada, salaLocal, zonaSala), Clock.System.now().toString())
        moviendoSala = moviendoSala + cita.id
        salaLocal = salaLocal + (cita.id to PendienteSala(optimista, confirmadaEn = null))
        scope.launch {
            val r = try {
                AgendaRepo.accionSala(cita.id, AccionSala.PASAR)
            } finally {
                moviendoSala = moviendoSala - cita.id
            }
            if (!r.registrada) {
                salaLocal = if (previa != null) salaLocal + (cita.id to previa) else salaLocal - cita.id
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo pasar a consulta")
                // Lo que se ve pudo quedar viejo (otro equipo lo movió): se relee.
                releerActual()
                return@launch
            }
            // En la cola sin señal: enviarOEncolar ya avisó «se registrará al volver la señal».
            if (r.encolada) return@launch
            val resp = respuestaSala(r.cuerpo)
            salaLocal = salaLocal + (cita.id to PendienteSala(
                resp?.momentos ?: optimista, confirmadaEn = Clock.System.now().toEpochMilliseconds(),
            ))
            // Con el nombre del paciente y del profesional («Ana pasó a consulta con Dra. Ruiz»).
            pe.saniape.app.ui.Toaster.exito(avisoAccionSala(
                AccionSala.PASAR, nombrePacienteSala(cita.paciente),
                profesionalSala(entrada, miTerapeutaSala), resp?.avisoSolicitado == true,
            ))
            // Entra a la misma espera que el aviso Realtime de este cambio: una relectura.
            releerActual()
            kotlinx.coroutines.delay(VIDA_PENDIENTE_MS + 500)
            salaLocal = podarPendientes(
                stats?.agendaHoy.orEmpty().map { entradaSalaDeAgenda(it, hoySala) }, salaLocal,
                Clock.System.now().toEpochMilliseconds(), zonaSala,
            )
        }
    }
    val noLeidas = notifs.count { !it.leida }

    // "✓ Ya pagó" también en las SESIONES de hoy (gemelo de useEstadoPagoCitas del
    // Inicio web): UNA llamada agrupada al estado de pago con las citas de hoy, con
    // clave por ids ordenados — el refresco de las stats (realtime, volver a la app)
    // no vuelve a pedir si son las mismas. Si falla, queda el yaPago del endpoint.
    val idsHoy = stats?.agendaHoy?.filter { it.estado != "Cancelada" }?.map { it.id }?.sorted().orEmpty()
    var estadosPagoHoy by remember { mutableStateOf<Map<String, pe.saniape.app.data.staff.EstadoPagoCita>>(emptyMap()) }
    LaunchedEffect(idsHoy) {
        estadosPagoHoy = if (idsHoy.isEmpty()) emptyMap()
        else pe.saniape.app.data.staff.CobroRepo.estadosPago(idsHoy)
    }

    // 📊 Inicio «Negocio» (CLINICA GARCIA, 15/12/2026): el Admin (o quien ve
    // reportes) mira números, no la agenda de recepción. Si además atiende, elige
    // arriba «Negocio | Mi agenda» y se recuerda. Sin respuesta del servidor (caído
    // o viejo) y sin nada guardado, queda el Inicio de siempre.
    val negocioPosible = pe.saniape.app.data.staff.veInicioNegocio(ctx.esAdmin, ctx.puede("reportes"))
    val conSelector = negocioPosible && ctx.miTerapeutaId != null
    var vistaInicio by remember {
        mutableStateOf(
            if (pe.saniape.app.data.Preferencias.texto(CLAVE_VISTA_INICIO) == "mi_agenda") pe.saniape.app.data.staff.VistaInicio.MI_AGENDA
            else pe.saniape.app.data.staff.VistaInicio.NEGOCIO,
        )
    }
    val enNegocio = negocioPosible && (!conSelector || vistaInicio == pe.saniape.app.data.staff.VistaInicio.NEGOCIO)
    // Mi agenda del Admin que atiende: el servidor le manda la clínica entera; aquí, lo suyo.
    val miAgendaAdmin = conSelector && !enNegocio && stats?.esProfesional == false
    var negocio by remember(sedeFiltro) { mutableStateOf(pe.saniape.app.data.staff.InicioNegocioRepo.cache) }
    var falloNegocio by remember(sedeFiltro) { mutableStateOf(false) }
    var metodosHoy by remember(sedeFiltro) { mutableStateOf<List<pe.saniape.app.data.staff.FilaMetodo>?>(null) }
    var nuevosMes by remember(sedeFiltro) { mutableStateOf<Int?>(null) }
    var metaMes by remember(sedeFiltro) { mutableStateOf<pe.saniape.app.data.staff.MetaDelMes?>(null) }
    var recargaNegocio by remember { mutableStateOf(0) }
    var gruposAbiertos by remember { mutableStateOf(setOf<String>()) }
    val atendidasAhora = stats?.agendaHoy?.count { it.estado == "Completada" } ?: 0
    LaunchedEffect(enNegocio, sedeFiltro, pe.saniape.app.ui.Reanudacion.contador, recargaNegocio, atendidasAhora) {
        if (!enNegocio) return@LaunchedEffect
        val hoyIso = pe.saniape.app.data.staff.hoyClinicaIso()
        val sede = sedeFiltro.ifBlank { null }
        kotlinx.coroutines.coroutineScope {
            val n = async { pe.saniape.app.data.staff.InicioNegocioRepo.cargar(sede) }
            val m = async {
                if (ctx.puede("finanzas")) pe.saniape.app.data.staff.MetodosPagoRepo.leer(
                    pe.saniape.app.data.staff.Periodo(hoyIso, hoyIso), pe.saniape.app.data.staff.AgruparMetodos.DIA, sede,
                ) else null
            }
            val nu = async {
                (pe.saniape.app.data.staff.PacientesNuevosRepo.cargar(hoyIso.take(7), sede, null)
                    as? pe.saniape.app.data.staff.ResultadoPacientesNuevos.Ok)?.reporte?.filas?.size
            }
            val mm = async { pe.saniape.app.data.staff.MetaDelMesRepo.cargar(sede) }
            n.await()?.let { negocio = it; falloNegocio = false } ?: run { falloNegocio = true }
            m.await()?.let { metodosHoy = it }
            nu.await()?.let { nuevosMes = it }
            mm.await()?.let { metaMes = it }
        }
    }
    val mostrarNegocio = enNegocio && !(falloNegocio && negocio == null)

    // 💵 Hoy en caja (CLINICA GARCIA, 14/12/2026; gemelo de HoyEnCaja.tsx): quien
    // cobra y no es un profesional vinculado ve si cada uno vino y pagó, sin la ficha.
    // Se vuelve a pedir si cambia alguna cita (estado / no asistió) o la sede.
    val verCaja = ctx.puede("pagos") && stats?.esProfesional == false && !miAgendaAdmin
    val firmaCaja = stats?.agendaHoy?.map { "${it.id}:${it.estado}:${it.noAsistio}" }?.sorted()?.joinToString("|").orEmpty()
    var dineroHoy by remember(sedeFiltro) { mutableStateOf<pe.saniape.app.data.staff.DineroDelDia?>(null) }
    var citaDinero by remember { mutableStateOf<CitaAgenda?>(null) }
    LaunchedEffect(verCaja, firmaCaja, sedeFiltro) {
        if (!verCaja) { dineroHoy = null; return@LaunchedEffect }
        val ids = stats?.agendaHoy?.map { it.id }.orEmpty()
        pe.saniape.app.data.staff.DineroDelDiaRepo.cargar(ids, sedeFiltro.ifBlank { null })?.let { dineroHoy = it }
    }
    // 💸 Prometieron pagar (García 18/12/2026; gemelo de CobrosComprometidos.tsx):
    // quien cobra (admin o recepción), no el profesional. No es por sede.
    val verCobros = ctx.puede("pagos") && stats?.esProfesional == false
    var cobros by remember { mutableStateOf<pe.saniape.app.data.staff.CobrosComprometidos?>(null) }
    LaunchedEffect(verCobros, pe.saniape.app.ui.Reanudacion.contador) {
        if (!verCobros) { cobros = null; return@LaunchedEffect }
        pe.saniape.app.data.staff.CobrosComprometidosRepo.cargar()?.let { cobros = it }
    }
    val monedaCaja = ctx.monedaDeSede(sedeFiltro.ifBlank { null })
    val dineroTxt: (Double) -> String = { pe.saniape.app.data.staff.formatearDinero(it, monedaCaja) }

    // Sin el título: "Lic. Fisio Prueba" saludaba "Hola, Lic. 👋", que no es el
    // nombre de nadie. Pasa con casi todos los profesionales.
    val primerNombre = nombreDeSaludo(ctx.nombre)

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Barra de marca white-label compartida (logo de la clínica + nombre + campana).
            // SIN campana en el celular: para eso está la barra de notificaciones
            // del propio Android. Una campana dentro de la app obliga a abrirla
            // para enterarse, que es justo lo que un aviso debe evitar — y hacía
            // parecer que "las notificaciones llegan" cuando al celular no
            // llegaba nada (decisión del dueño 2026-08-11).
            HeaderMarcaClinica(
                ctx = ctx,
                onBuscar = onBuscar,
                onCaja = onAbrirCaja,
                pantallaAyuda = "Inicio",
            )

            if (cargando) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = c.navy) }
                return@Column
            }
            // Mi agenda del Admin que atiende: solo sus citas de hoy.
            val s = stats?.let { st ->
                if (!miAgendaAdmin) st else {
                    val mias = st.agendaHoy.filter { it.terapeutaId == ctx.miTerapeutaId }
                    st.copy(agendaHoy = mias, citasHoy = mias.count { it.estado != "Cancelada" })
                }
            }

            // Pull-to-refresh: deslizar hacia abajo recarga stats + notificaciones.
            var refrescando by remember { mutableStateOf(false) }
            // 🎯 Meta del día: se relee con el pull-to-refresh.
            var recargaMetaDia by remember { mutableStateOf(0) }
            val metaDelDia = pe.saniape.app.ui.clinica.finanzas.rememberMetaDelDia(recargaMetaDia)
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = refrescando,
                onRefresh = {
                    refrescando = true
                    scope.launch {
                        runCatching { DashboardRepo.stats(conCola) }.onSuccess { stats = it }
                        notifs = runCatching { pe.saniape.app.data.staff.NotificacionesRepo.listar(ctx.puede("pagos")) }.getOrDefault(notifs)
                        metas = pe.saniape.app.data.staff.MetasRepo.mias()
                        recargaMetaDia++
                        recargaNegocio++
                        refrescando = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = Sania.dim.lg),
                verticalArrangement = Arrangement.spacedBy(Sania.dim.md),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = Sania.dim.lg),
            ) {
                item {
                    // 🎄 Navidad, sutil: el 👋 pasa a 🎄, «¡Felices fiestas!» y una guirnalda finita.
                    val navidad by androidx.compose.runtime.produceState(false) { value = pe.saniape.app.data.staff.TemporadaRepo.navidad() }
                    Column {
                        Text(
                            if (primerNombre != null) "Hola, $primerNombre ${if (navidad) "🎄" else "👋"}" else "Hola ${if (navidad) "🎄" else "👋"}",
                            color = c.texto, fontSize = Sania.txt.titulo, fontWeight = FontWeight.Bold,
                        )
                        Text(fechaHumanaHoy() + if (navidad) " · ¡Felices fiestas!" else "", color = c.textoSuave, fontSize = Sania.txt.pequeno)
                        if (navidad) GuirnaldaNavidad(colorCable = c.textoSuave, modifier = Modifier.padding(top = 6.dp))
                    }
                }

                if (conSelector) {
                    item(key = "selector-inicio") {
                        SelectorVistaInicio(vistaInicio) { v ->
                            vistaInicio = v
                            pe.saniape.app.data.Preferencias.setTexto(CLAVE_VISTA_INICIO, if (v == pe.saniape.app.data.staff.VistaInicio.MI_AGENDA) "mi_agenda" else "negocio")
                        }
                    }
                }

                // Los avisos (términos, primeros pasos, metas, avisos apagados): en el
                // Inicio «Negocio» van DEBAJO de los números — el dueño abre para ver el
                // dinero, no un aviso (revisión en emulador 15/12/2026). En los demás,
                // arriba como siempre.
                val avisosInicio: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                // ── 📜 TÉRMINOS NUEVOS (solo el Admin; el servidor dice si falta aceptar) ──
                terminosPendientes?.takeIf { it.pendiente }?.let { t ->
                    item(key = "aviso-terminos") { AvisoTerminos(t) { terminosPendientes = null } }
                }

                // ── PRIMEROS PASOS (solo clínicas nuevas y solo el Admin; DALU nunca) ──
                if (ctx.esAdmin && ctx.primerosPasosActivos) {
                    item { TarjetaPrimerosPasos(ctx, onIr) }
                }

                // ── MI META ──
                // Arriba del todo, debajo del saludo: es lo que el profesional
                // viene a mirar cada mañana, igual que "citas hoy". Escondida en
                // un menú nadie la abre, y una meta que no se ve no motiva.
                //
                // Solo el avance, NUNCA el monto del bono: el endpoint ni
                // siquiera lo manda cuando pregunta un profesional (decisión del
                // dueño, 2026-08-14).
                items(metas) { meta ->
                    TarjetaMeta(meta)
                }

                // ── 🎯 META DEL DÍA (de todo el equipo): donde ya se mira, y el
                // Admin la pone ahí mismo. Sin meta solo el Admin ve la invitación.
                if (metaDelDia.mostrar(enInicio = true)) {
                    item(key = "meta-del-dia") {
                        pe.saniape.app.ui.clinica.finanzas.TarjetaMetaDelDia(metaDelDia)
                    }
                }

                // Avisos del celular apagados. Android deja de preguntar cuando ya
                // se negó una vez, así que sin esto la app se queda muda y no hay
                // NADA que lo explique: se ve como "las notificaciones no llegan"
                // (reporte del dueño 2026-08-11). Tocarlo abre los Ajustes.
                if (pe.saniape.app.ui.EstadoAvisos.apagados) {
                    item {
                        AvisoInicio(
                            "🔕", "Los avisos están apagados",
                            "No recibirás notificaciones de citas. Toca para activarlos",
                            c.error, c.errorBg,
                        ) { pe.saniape.app.ui.abrirAjustesDeNotificaciones() }
                    }
                }
                }
                if (!mostrarNegocio) avisosInicio()

                if (mostrarNegocio) {
                    // ── 📊 NEGOCIO: los números del dueño (todo se toca y abre su detalle) ──
                    item(key = "negocio") {
                        val base = pe.saniape.app.data.staff.resumenDelDia(s?.agendaHoy.orEmpty(), s?.reprogramadasHoy.orEmpty())
                        val (dia, controles) = pe.saniape.app.data.staff.separarSinCosto(base, negocio?.atendidos?.sinCostoIds.orEmpty().toSet())
                        VistaNegocio(
                            ctx = ctx, datos = negocio, fallo = falloNegocio,
                            cajaHoy = dineroHoy?.resumen, dia = dia, controles = controles,
                            citasHoy = s?.agendaHoy?.count { it.estado != "Cancelada" } ?: 0,
                            metodosHoy = metodosHoy, nuevosMes = nuevosMes, metaMes = metaMes, dinero = dineroTxt,
                            onCaja = onAbrirCaja, onReporte = onAbrirReporte, onAgenda = onIrAgenda,
                        )
                    }
                    cobros?.takeIf { verCobros && !it.vacio }?.let { cc ->
                        item(key = "cobros-comprometidos") { CobrosComprometidosInicio(cc, dineroTxt) }
                    }
                    avisosInicio()
                } else if (s != null) {
                    // ── 🪑 SALA DE ESPERA: quién sigue (con nombre), por profesional ──
                    if (sigueVisible) {
                        val gruposSala = gruposSalaDeAgenda(
                            s.agendaHoy, s.cola, hoySala, zonaSala, ahoraSala, miTerapeutaSala, salaLocal,
                        )
                        if (gruposSala.isNotEmpty()) {
                            item(key = "sala-espera-inicio") {
                                TarjetaSalaInicio(
                                    grupos = gruposSala,
                                    zona = zonaSala,
                                    moviendo = moviendoSala,
                                    puedePasar = puedePasarSala,
                                    onPasar = pasarSala,
                                    onAbrir = { onAbrirCita(it.citaId) },
                                )
                            }
                        }
                    }

                    // ── PRÓXIMA CITA destacada (la primera de hoy que aún no pasa) ──
                    val proxima = proximaCita(s.agendaHoy)
                    if (proxima != null) {
                        item {
                            Row(
                                Modifier.fillMaxWidth()
                                    .shadow(6.dp, RoundedCornerShape(Sania.shape.md.dp))
                                    .clip(RoundedCornerShape(Sania.shape.md.dp))
                                    .background(c.navy).tocable { onAbrirCita(proxima.id) }
                                    .padding(Sania.dim.lg),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("SIGUIENTE ${ctx.terminologiaPaciente.Paciente.uppercase()}", color = c.sobreNavy.copy(alpha = 0.7f),
                                        fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(proxima.paciente, color = c.sobreNavy, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text(proxima.procedimiento, color = c.sobreNavy.copy(alpha = 0.8f), fontSize = 12.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(hora12(proxima.hora), color = c.sobreNavy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                    Text("→ ver cita", color = c.sobreNavy.copy(alpha = 0.7f), fontSize = 10.sp)
                                }
                            }
                        }
                    }

                    // ── Avisos accionables (tocarlos lleva a la Agenda) ──
                    if (!s.esProfesional && (s.citasSinConfirmar > 0 || s.citasSinProfesional > 0)) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (s.citasSinConfirmar > 0) {
                                    AvisoInicio("❓", "${s.citasSinConfirmar} cita(s) sin confirmar",
                                        "Confírmalas o el ${ctx.terminologiaPaciente.paciente} puede no llegar", c.pend, c.pendBg) { onIrAgenda() }
                                }
                                if (s.citasSinProfesional > 0) {
                                    AvisoInicio("🧑‍⚕️", "${s.citasSinProfesional} cita(s) sin profesional",
                                        "Asigna quién atenderá", c.error, c.errorBg) { onIrAgenda() }
                                }
                            }
                        }
                    }
                    cobros?.takeIf { verCobros && !it.vacio }?.let { cc ->
                        item(key = "cobros-comprometidos") { CobrosComprometidosInicio(cc, dineroTxt) }
                    }

                    // ── Stats: profesional (2×2) vs gestor (KPIs) ──
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                            // Cada cifra lleva a la lista que hay detrás: leer
                            // "3 citas hoy" y tener que bajar a buscar el acceso
                            // es un paso de más en lo que más se mira del día.
                            if (s.esProfesional) {
                                Row(horizontalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                                    StatCard("Citas hoy", s.citasHoy.toString(), "📅", Modifier.weight(1f), onIrAgenda)
                                    StatCard("Pendientes", s.misCitasPendientes.toString(), "⏳", Modifier.weight(1f), onIrAgenda)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                                    StatCard("Mis ${ctx.terminologiaPaciente.pacientes}", s.totalPacientes.toString(), "👥", Modifier.weight(1f), onIrPacientes)
                                    // "Sesiones" es un acumulado histórico, no una
                                    // lista: no hay pantalla a la que llevar, así
                                    // que se queda sin toque en vez de fingir uno.
                                    StatCard("Sesiones", s.misSesionesCompletadas.toString(), "✅", Modifier.weight(1f))
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                                    StatCard("Total ${ctx.terminologiaPaciente.pacientes}", s.totalPacientes.toString(), "👥", Modifier.weight(1f), onIrPacientes)
                                    StatCard("Citas hoy", s.citasHoy.toString(), "📅", Modifier.weight(1f), onIrAgenda)
                                }
                            }
                        }
                    }

                    // ── Accesos rápidos (lo que se hace 20 veces al día) ──
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(Sania.dim.md)) {
                            AccesoRapido("📅", "Agenda", Modifier.weight(1f)) { onIrAgenda() }
                            AccesoRapido("👤", ctx.terminologiaPaciente.Pacientes, Modifier.weight(1f)) { onIrPacientes() }
                            if (onAbrirCaja != null) {
                                AccesoRapido("💰", "Caja", Modifier.weight(1f)) { onAbrirCaja() }
                            }
                        }
                    }

                    // ── Resumen de la semana (profesional): motiva y da sentido de avance ──
                    if (s.esProfesional && s.misSesionesSemana > 0) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                                    .background(c.chipBg).padding(Sania.dim.lg),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("🏆", fontSize = 22.sp)
                                Spacer(Modifier.width(Sania.dim.md))
                                Column {
                                    Text("Tu semana", color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${s.misSesionesSemana} sesión${if (s.misSesionesSemana == 1) "" else "es"} completada${if (s.misSesionesSemana == 1) "" else "s"} en los últimos 7 días",
                                        color = c.texto, fontSize = Sania.txt.pequeno, fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    // ── Hoy en caja: cobrado / por cobrar / deben ──
                    if (verCaja) item { HoyEnCajaResumen(dineroHoy?.resumen, dineroTxt, onAbrirCaja) }
                    // ── Cómo va el día: atendidos, por atender, no vinieron, reprogramaron, cancelaron ──
                    item {
                        ComoVaElDia(
                            pe.saniape.app.data.staff.resumenDelDia(s.agendaHoy, s.reprogramadasHoy),
                            onReporte = onAbrirReporte?.let { ir -> { nuevos -> ir(if (nuevos) pe.saniape.app.ui.clinica.reportes.VistaReportes.Nuevos else pe.saniape.app.ui.clinica.reportes.VistaReportes.MesAMes) } },
                        )
                    }
                    // ── Agenda de hoy ──
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(top = Sania.dim.sm),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("AGENDA DE HOY", color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
                            Text("Ver todo →", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.tocable { onIrAgenda() })
                        }
                    }
                    if (s.agendaHoy.isEmpty()) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                                    .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
                                    .padding(Sania.dim.xl),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("🌤", fontSize = 28.sp)
                                Spacer(Modifier.height(6.dp))
                                Text("Sin citas para hoy", color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold)
                                Text("Toca Agenda para programar la semana.", color = c.textoSuave, fontSize = 12.sp)
                            }
                        }
                    } else {
                        // Una cita: la fila de siempre (con su dinero si quien mira ve la caja).
                        val filaCita: @Composable (CitaAgenda) -> Unit = { cita ->
                            val d = if (verCaja) dineroHoy?.citas?.get(cita.id) else null
                            if (d != null) {
                                FilaAgendaDinero(cita, d, pe.saniape.app.data.staff.chipDinero(d, d.asistencia, dineroTxt)) { citaDinero = cita }
                            } else {
                                FilaAgenda(cita, onClick = { onAbrirCita(cita.id) },
                                    yaPago = pe.saniape.app.data.staff.yaPagoConRespaldo(cita.estado, estadosPagoHoy[cita.id]?.estado, cita.yaPago))
                            }
                        }
                        // 👥 Varias citas del mismo paciente hoy: una fila que se abre (García 15/12/2026).
                        val filasAgenda = pe.saniape.app.data.staff.agruparAgendaPorPaciente(s.agendaHoy)
                        items(filasAgenda, key = { f ->
                            when (f) {
                                is pe.saniape.app.data.staff.FilaAgendaHoy.Sola -> "cita-${f.cita.id}"
                                is pe.saniape.app.data.staff.FilaAgendaHoy.Grupo -> "grupo-${f.clave}"
                            }
                        }) { f ->
                            when (f) {
                                is pe.saniape.app.data.staff.FilaAgendaHoy.Sola -> filaCita(f.cita)
                                is pe.saniape.app.data.staff.FilaAgendaHoy.Grupo -> FilaGrupoAgenda(
                                    f, abierto = f.clave in gruposAbiertos,
                                    onAlternar = { gruposAbiertos = if (f.clave in gruposAbiertos) gruposAbiertos - f.clave else gruposAbiertos + f.clave },
                                    fila = filaCita,
                                )
                            }
                        }
                    }
                } else {
                    item { Text("No se pudieron cargar tus datos.", color = c.error, fontSize = Sania.txt.cuerpo) }
                }

                item { Spacer(Modifier.height(Sania.dim.xxl)) }
            }
            } // cierre PullToRefreshBox
        }
    }

    // 💵 Detalle rápido del dinero de una cita (sin entrar a la ficha).
    citaDinero?.let { cita ->
        dineroHoy?.citas?.get(cita.id)?.let { d ->
            DialogoDineroCita(
                cita, d, dineroTxt,
                onAbrirEnAgenda = { citaDinero = null; onAbrirCita(cita.id) },
                onCerrar = { citaDinero = null },
            )
        }
    }

    // 🔔 Panel de notificaciones (in-app). Al abrirlo se marcan leídas (como la campanita web).
    if (verNotifs) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { verNotifs = false },
            title = { Text("🔔 Notificaciones", fontWeight = FontWeight.Bold) },
            text = {
                if (notifs.isEmpty()) {
                    Text("Sin notificaciones por ahora.", color = c.textoSuave, fontSize = 13.sp)
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().height(380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(notifs) { n ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                                    .background(c.chipBg).padding(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(n.icono ?: "🔔", fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(n.titulo, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    n.cuerpo?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, color = c.textoSuave, fontSize = 12.sp)
                                    }
                                    n.createdAt?.take(16)?.replace("T", " · ")?.let {
                                        Text(it, color = c.textoSuave, fontSize = 10.sp,
                                            modifier = Modifier.padding(top = 2.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { verNotifs = false }) {
                    Text("Cerrar", color = c.navy, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = c.superficie,
        )
    }
}

/** "jueves 3 de julio" — la fecha de hoy en humano. */
private fun fechaHumanaHoy(): String {
    // La fecha de la sede activa, no la del teléfono.
    val d = Clock.System.now().toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA).date
    val dias = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
    val meses = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    val dia = dias[d.dayOfWeek.ordinal]
    return "${dia.replaceFirstChar { it.uppercase() }} ${d.dayOfMonth} de ${meses[d.monthNumber - 1]}"
}

/** La primera cita de hoy que aún no pasó (y no está cancelada). */
private fun proximaCita(agenda: List<CitaAgenda>): CitaAgenda? {
    val ahora = Clock.System.now().toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA)
    val horaAhora = "${ahora.hour.toString().padStart(2, '0')}:${ahora.minute.toString().padStart(2, '0')}"
    return agenda
        .filter { it.estado != "Cancelada" && it.estado != "Completada" }
        .sortedBy { it.hora }
        .firstOrNull { it.hora.take(5) >= horaAhora }
}

@Composable
private fun AvisoInicio(
    icono: String, titulo: String, detalle: String,
    fg: androidx.compose.ui.graphics.Color, bg: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(bg)
            .border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(Sania.shape.sm.dp))
            .tocable { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icono, fontSize = 16.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(detalle, color = c.textoSuave, fontSize = 11.sp)
        }
        Text("→", color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AccesoRapido(emoji: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Sania.colors
    Column(
        modifier.clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .tocable { onClick() }.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 20.sp)
        Spacer(Modifier.height(3.dp))
        Text(label, color = c.texto, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatCard(
    label: String,
    valor: String,
    emoji: String,
    modifier: Modifier = Modifier,
    // Una cifra que interesa lleva a la lista que hay detrás: ver "3 citas hoy"
    // y no poder tocarlo obliga a bajar a buscar el acceso. Sin onClick, la
    // tarjeta se queda como estaba (no todas las cifras tienen a dónde llevar).
    onClick: (() -> Unit)? = null,
) {
    val c = Sania.colors
    Column(
        modifier.tarjeta()
            .let { if (onClick != null) it.tocable { onClick() } else it }
            .padding(Sania.dim.lg),
    ) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.height(6.dp))
        // El número sube desde 0 al aparecer. No es adorno: hace mirar la cifra,
        // que es justo lo que uno viene a ver al abrir la app por la mañana.
        // Solo si es un número; "S/ 1,200" o "—" se muestran tal cual.
        val destino = valor.toIntOrNull()
        if (destino != null) {
            val animado by animateIntAsState(
                targetValue = destino,
                animationSpec = tween(Movim.largo, easing = Movim.salida),
                label = "stat",
            )
            Text(animado.toString(), color = c.navy, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        } else {
            Text(valor, color = c.navy, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Text(label, color = c.textoSuave, fontSize = 12.sp)
    }
}

/**
 * 📋 Cómo va el día (12/12/2026, gemelo de components/dashboard/ComoVaElDia.tsx).
 * Cinco contadores; tocar uno abre la lista con los nombres. Debajo, los mismos solo de
 * 🌱 clientes nuevos (primera visita — CLINICA GARCIA 18/12/2026: «para ver si mi marketing
 * da resultados»). La flechita cambia Hoy → Esta semana → Este mes, y cada bloque lleva a su
 * reporte (regla: en el Inicio todo lleva a algo).
 */
@Composable
internal fun ComoVaElDia(
    rHoy: pe.saniape.app.data.staff.ResumenDelDia,
    /** Inicio «Negocio»: atenciones de S/ 0 (controles), fuera de «Atendidos». Solo hoy. */
    controles: List<pe.saniape.app.data.staff.FilaDelDia> = emptyList(),
    /** «Ver reporte» de cada bloque (true = el de nuevos). null = sin permiso: no se muestra. */
    onReporte: ((nuevos: Boolean) -> Unit)? = null,
) {
    val c = Sania.colors
    var periodo by remember { mutableStateOf(pe.saniape.app.data.staff.PeriodoComoVa.HOY) }
    var delPeriodo by remember { mutableStateOf<pe.saniape.app.data.staff.ResumenDelDia?>(null) }
    var cargando by remember { mutableStateOf(false) }
    var fallo by remember { mutableStateOf(false) }
    LaunchedEffect(periodo) {
        delPeriodo = null; fallo = false
        val api = periodo.api ?: return@LaunchedEffect
        cargando = true
        val r = pe.saniape.app.data.staff.DashboardRepo.comoVaPeriodo(api)
        cargando = false
        if (r == null) fallo = true else delPeriodo = r
    }
    val r = if (periodo == pe.saniape.app.data.staff.PeriodoComoVa.HOY) rHoy else delPeriodo ?: rHoy
    if (rHoy.total == 0 && periodo == pe.saniape.app.data.staff.PeriodoComoVa.HOY && controles.isEmpty()) {
        // Sin citas hoy: igual se puede mirar la semana o el mes.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BotonPeriodoComoVa(periodo) { periodo = periodo.siguiente() }
        }
        return
    }
    val nuevos = pe.saniape.app.data.staff.soloNuevos(r)
    // Abierto = (bloque, grupo): la lista se abre pegada a su fila.
    var abierto by remember { mutableStateOf<Pair<Boolean, pe.saniape.app.data.staff.GrupoDelDia>?>(null) }
    var verControles by remember { mutableStateOf(false) }
    val enPeriodo = periodo != pe.saniape.app.data.staff.PeriodoComoVa.HOY

    @Composable
    fun contador(res: pe.saniape.app.data.staff.ResumenDelDia, deNuevos: Boolean, g: pe.saniape.app.data.staff.GrupoDelDia, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
        val n = res.de(g).size
        val activo = abierto == (deNuevos to g)
        Column(
            modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                .background(if (activo) c.chipBg else c.superficie)
                .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .then(if (n > 0) Modifier.tocable { abierto = if (activo) null else deNuevos to g } else Modifier)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(n.toString(), color = if (n == 0) c.textoSuave else color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(g.titulo, color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    @Composable
    fun lista(res: pe.saniape.app.data.staff.ResumenDelDia, g: pe.saniape.app.data.staff.GrupoDelDia) {
        val filas = res.de(g)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            filas.take(100).forEach { f ->
                val detalle = if (g == pe.saniape.app.data.staff.GrupoDelDia.REPROGRAMARON) {
                    listOfNotNull(
                        f.hora?.let { "era a las ${hora12(it)}" },
                        pe.saniape.app.data.staff.diaCortoDe(f.pasoA)?.let { d -> "pasó al $d" + (f.pasoAHora?.let { h -> ", ${hora12(h)}" } ?: "") },
                    ).joinToString(" · ")
                } else listOfNotNull(
                    f.fecha?.takeIf { enPeriodo }?.let { pe.saniape.app.data.staff.diaCortoDe(it) },
                    f.hora?.let { hora12(it) },
                ).joinToString(", ")
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(f.nombre, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(detalle, color = c.textoSuave, fontSize = 12.sp)
                }
            }
            if (filas.size > 100) Text("… y ${filas.size - 100} más", color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
    }
    @Composable
    fun bloque(res: pe.saniape.app.data.staff.ResumenDelDia, deNuevos: Boolean, titulo: String, detalle: String) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(titulo, color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(detalle, color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1)
            onReporte?.let { ir ->
                Text("Ver reporte ›", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.tocable { ir(deNuevos) }.padding(vertical = 4.dp, horizontal = 2.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            contador(res, deNuevos, pe.saniape.app.data.staff.GrupoDelDia.ATENDIDOS, c.ok, Modifier.weight(1f))
            contador(res, deNuevos, pe.saniape.app.data.staff.GrupoDelDia.POR_ATENDER, c.navy, Modifier.weight(1f))
            contador(res, deNuevos, pe.saniape.app.data.staff.GrupoDelDia.NO_VINIERON, c.error, Modifier.weight(1f))
        }
        abierto?.takeIf { it.first == deNuevos && it.second in listOf(pe.saniape.app.data.staff.GrupoDelDia.ATENDIDOS, pe.saniape.app.data.staff.GrupoDelDia.POR_ATENDER, pe.saniape.app.data.staff.GrupoDelDia.NO_VINIERON) }?.let { lista(res, it.second) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            contador(res, deNuevos, pe.saniape.app.data.staff.GrupoDelDia.REPROGRAMARON, c.pend, Modifier.weight(1f))
            contador(res, deNuevos, pe.saniape.app.data.staff.GrupoDelDia.CANCELARON, c.textoSuave, Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
        abierto?.takeIf { it.first == deNuevos && it.second in listOf(pe.saniape.app.data.staff.GrupoDelDia.REPROGRAMARON, pe.saniape.app.data.staff.GrupoDelDia.CANCELARON) }?.let { lista(res, it.second) }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("CÓMO VA EL DÍA", color = c.textoSuave, fontSize = Sania.txt.mini, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                when { cargando -> "Cargando…"; fallo -> "No se pudo cargar; se muestra hoy."; else -> "" },
                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.weight(1f), maxLines = 1,
            )
            BotonPeriodoComoVa(periodo) { periodo = periodo.siguiente(); abierto = null }
        }
        bloque(r, false, "TODOS", "${r.total} ${if (r.total == 1) "paciente" else "pacientes"}")
        if (!enPeriodo && controles.isNotEmpty()) {
            Text(
                "+${controles.size} control${if (controles.size == 1) "" else "es"} sin costo ${if (verControles) "▴" else "▾"}",
                color = c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tocable { verControles = !verControles; abierto = null }.padding(vertical = 2.dp),
            )
            if (verControles) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                        .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    controles.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f.nombre, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(f.hora?.let { hora12(it) }.orEmpty(), color = c.textoSuave, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        bloque(
            nuevos, true, "🌱 NUEVOS",
            if (nuevos.total == 0) "ninguno ${periodo.titulo.lowercase()}" else "${nuevos.total} de ${r.total} · primera visita",
        )
    }
}

/** «Hoy ›»: cada toque pasa a la semana, al mes y vuelve a hoy. */
@Composable
private fun BotonPeriodoComoVa(periodo: pe.saniape.app.data.staff.PeriodoComoVa, onClick: () -> Unit) {
    val c = Sania.colors
    Text(
        "${periodo.titulo} ›", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.pill.dp))
            .tocable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** 👥 Un paciente con varias atenciones hoy: nombre, cuántas y en qué van; se abre con un toque. */
@Composable
private fun FilaGrupoAgenda(
    g: pe.saniape.app.data.staff.FilaAgendaHoy.Grupo,
    abierto: Boolean,
    onAlternar: () -> Unit,
    fila: @Composable (CitaAgenda) -> Unit,
) {
    val c = Sania.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().tarjeta(Sania.shape.sm)
                .border(1.dp, if (abierto) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                .tocable { onAlternar() }.padding(Sania.dim.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(hora12(g.horaPrincipal()), color = c.navy, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold)
            Spacer(Modifier.padding(horizontal = 6.dp))
            Column(Modifier.weight(1f)) {
                Text(g.paciente, color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.SemiBold)
                Text(g.resumen(), color = c.textoSuave, fontSize = 12.sp)
            }
            Box(
                Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.chipBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("${g.citas.size} ${if (abierto) "▴" else "▾"}", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (abierto) {
            Column(Modifier.fillMaxWidth().padding(start = Sania.dim.lg), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                g.citas.forEach { fila(it) }
            }
        }
    }
}

@Composable
private fun FilaAgenda(cita: CitaAgenda, onClick: () -> Unit = {}, yaPago: Boolean = false) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().tarjeta(Sania.shape.sm)
            .tocable { onClick() }.padding(Sania.dim.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(hora12(cita.hora), color = c.navy, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold)
        Spacer(Modifier.padding(horizontal = 6.dp))
        Column(Modifier.weight(1f)) {
            Text(cita.paciente, color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.SemiBold)
            Text(cita.procedimiento, color = c.textoSuave, fontSize = 12.sp)
        }
        // Fila apretada: la versión corta "✓ Pagó" (nunca solo ícono).
        if (yaPago) {
            pe.saniape.app.ui.clinica.agenda.componentes.EtiquetaYaPago(compacta = true)
            Spacer(Modifier.width(6.dp))
        }
        BadgeEstadoCita(cita.estado)
    }
}

@Composable
fun BadgeEstadoCita(estado: String) {
    val c = Sania.colors
    val (fg, bg) = when (estado) {
        "Confirmada", "Completada" -> c.ok to c.okBg
        "Pendiente" -> c.pend to c.pendBg
        "Cancelada" -> c.error to c.errorBg
        else -> c.navy to c.chipBg
    }
    Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(bg)
        .padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(estado, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * La meta del profesional: cuánto lleva y cuánto le falta.
 *
 * Sin montos a propósito — él ve su avance, no el premio. La barra usa el color
 * de la clínica y se pone verde al cumplir, que es el momento que hay que
 * celebrar.
 */
@Composable
private fun TarjetaMeta(meta: pe.saniape.app.data.staff.AvanceMeta) {
    val c = Sania.colors
    val progreso = (meta.progreso.coerceIn(0, 100)) / 100f
    // La barra crece sola al entrar: hace mirar el número, que es de lo que va.
    val animado by androidx.compose.animation.core.animateFloatAsState(
        targetValue = progreso,
        animationSpec = tween(Movim.largo, easing = Movim.salida),
        label = "meta",
    )
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(Sania.shape.md.dp))
            .background(if (meta.cumplida) c.okBg else c.superficie)
            .border(
                1.dp,
                if (meta.cumplida) c.ok else c.borde,
                RoundedCornerShape(Sania.shape.md.dp),
            )
            .padding(Sania.dim.lg),
    ) {
        Text(
            (meta.etiqueta ?: "MI META DEL MES").uppercase(),
            color = c.textoSuave, fontSize = 9.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            meta.texto,
            color = if (meta.cumplida) c.ok else c.navy,
            fontSize = 26.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        // Barra de progreso
        Box(
            Modifier.fillMaxWidth().height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(c.borde),
        ) {
            Box(
                Modifier.fillMaxWidth(animado.coerceAtLeast(0.02f)).height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (meta.cumplida) c.ok else c.navy),
            )
        }
        if (!meta.cumplida && meta.faltan > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (meta.faltan == 1) "Te falta 1 para llegar" else "Te faltan ${meta.faltan} para llegar",
                color = c.textoSuave, fontSize = Sania.txt.pequeno,
            )
        }
    }
}

/** Preferencia local: el Inicio que eligió quien dirige y además atiende. */
private const val CLAVE_VISTA_INICIO = "inicio_vista"
