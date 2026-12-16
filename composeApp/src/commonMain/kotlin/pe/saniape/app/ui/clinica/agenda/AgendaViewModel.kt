package pe.saniape.app.ui.clinica.agenda

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.data.staff.AgendaBanners
import pe.saniape.app.data.staff.AgendaRepo
import pe.saniape.app.data.staff.RealtimeAgenda
import pe.saniape.app.data.staff.BannersAgenda
import pe.saniape.app.data.staff.CitaStaff
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.EspecialidadRef
import pe.saniape.app.data.staff.TerapeutaRef
import pe.saniape.app.data.staff.FlujoClinica
import pe.saniape.app.data.staff.citaEsDental
import pe.saniape.app.data.staff.zonaDeSede
import io.github.jan.supabase.auth.auth

/**
 * ViewModel de la Agenda: ÚNICA fuente de estado y lógica. La pantalla solo
 * observa este estado y dispara intents. Así, tocar la UI no rompe la lógica y
 * viceversa (separación de responsabilidades, testeable, escalable).
 *
 * Las escrituras delegan en AgendaRepo, que a su vez usa los endpoints que reusan
 * los helpers de la web (las REGLAS DE NEGOCIO viven una sola vez, en la web).
 */
class AgendaViewModel(private val ctx: ContextoStaff) : ViewModel() {

    // ── Estado expuesto (inmutable hacia afuera) ──
    val hoy: String = hoyIso()
    var fechaSel by mutableStateOf(hoy); private set
    var cargando by mutableStateOf(true); private set   // spinner completo (solo 1ª carga)
    var recargando by mutableStateOf(false); private set  // aviso sutil (cambios de día/refresh)
    var citas by mutableStateOf<List<CitaStaff>>(emptyList()); private set   // crudas del día
    var especialidades by mutableStateOf<List<EspecialidadRef>>(emptyList()); private set
    var banners by mutableStateOf<BannersAgenda?>(null); private set
    /** «📋 Sin próxima cita» (lo calcula la web; solo quien agenda). */
    var sinProxima by mutableStateOf<pe.saniape.app.data.staff.SinProxima?>(null); private set
    var accionando by mutableStateOf(false); private set
    var mensaje by mutableStateOf<String?>(null); private set

    // ── Filtros ──
    var busqueda by mutableStateOf(""); private set
    var filtroEstado by mutableStateOf<String?>(null); private set
    var filtroTipo by mutableStateOf<String?>(null); private set
    var filtroTerapeuta by mutableStateOf<String?>(null); private set   // solo gestores
    /**
     * Especialidades elegidas en el filtro (varias; vacío = Todas). Cruda: lo
     * guardado en el teléfono, que se valida contra las especialidades al usarse
     * ([seleccionEspecialidades]) porque pueden no haber llegado todavía.
     */
    private var seleccionEspGuardada by mutableStateOf<List<String>>(emptyList())

    // ── Vista historial + paginación (igual que la web) ──
    var verHistorial by mutableStateOf(false); private set
    var pagina by mutableStateOf(0); private set
    var hayMasPaginas by mutableStateOf(false); private set
    /** true = vista lista paginada (historial/todas); false = un día concreto. */
    val modoLista: Boolean get() = verHistorial

    // Profesionales activos para el filtro (solo si es gestor sin scope).
    var terapeutas by mutableStateOf<List<TerapeutaRef>>(emptyList()); private set

    val miTerapeutaId: String? get() = ctx.miTerapeutaId
    val esGestor: Boolean get() = ctx.esGestor
    /** El gestor sin scope propio puede filtrar por profesional. */
    val puedeFiltrarPorPersonal: Boolean get() = ctx.profesionalFijo == null

    /**
     * Filtro por especialidad: solo si la clínica tiene 2+ especialidades y quien
     * mira ve la agenda de todos. Al profesional vinculado (su agenda ya viene
     * acotada a él) no se le muestra ni se le aplica: ve lo mismo que antes.
     */
    val muestraFiltroEspecialidad: Boolean get() = puedeFiltrarPorPersonal && especialidades.size > 1

    /** La selección válida hoy (vacía = Todas, o si el filtro no se muestra). */
    val seleccionEspecialidades: List<String>
        get() = if (!muestraFiltroEspecialidad) emptyList()
                else pe.saniape.app.data.staff.normalizarSeleccion(seleccionEspGuardada, especialidades.map { it.id })

    /** ¿La cita pasa el filtro de especialidad? Sin filtro puesto, siempre sí. */
    private fun pasaEsp(cita: CitaStaff, sel: List<String>, ofrecidos: Set<String>): Boolean =
        pe.saniape.app.data.staff.citaPasaFiltroEspecialidad(cita, sel, espsPorTerapeuta, ofrecidos)

    /** Clave de la preferencia: clínica + usuario (null sin sesión: no se guarda). */
    private val claveFiltroEsp: String? by lazy {
        runCatching { pe.saniape.app.data.Supabase.client.auth.currentUserOrNull()?.id }.getOrNull()
            ?.let { "${ctx.clinicaId}:$it" }
    }

    /** Clínica con odontología Y otras especialidades: lo dental se decide por cita. */
    private val clinicaMixtaDental: Boolean get() = ctx.mapaDental.ids.isNotEmpty() && !ctx.mapaDental.solo
    /** Especialidades de cada profesional: el último respaldo de `citaEsDental`. */
    private var espsPorTerapeuta by mutableStateOf<Map<String, List<String>>>(emptyMap())

    /**
     * El flujo de la ESPECIALIDAD de la cita (si evalúa, cómo se llama). En una
     * clínica mixta la cita dental es "Diagnóstico" aunque la clínica llame
     * "Evaluación" a la de fisio. Sin especialidad, el de la clínica.
     */
    fun flujoDe(cita: CitaStaff): FlujoClinica {
        val espId = cita.especialidadId ?: cita.especialidadServicioId
        val esp = especialidades.find { it.id == espId }
        return ctx.flujo.paraEspecialidad(esp?.flujoPreset, esp?.nombre)
    }

    /** ¿Esta cita pasa por el odontograma? Por cita, no por clínica (gemelo de la web). */
    fun esDental(cita: CitaStaff): Boolean = citaEsDental(
        ctx.mapaDental, cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /**
     * La especialidad de la cita para los chips (sugerir y aprender técnicas y
     * diagnósticos): la de la cita → la del servicio → la del profesional si tiene
     * UNA. La misma cadena que el filtro de la agenda ([especialidadIdDeCita]).
     */
    fun especialidadDeCita(cita: CitaStaff): String? = pe.saniape.app.data.staff.especialidadIdDeCita(
        cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /** ¿Esta cita es de nutrición? (⚖️ Medidas / 🥗 Plan alimentario). Gemelo de `citaEsNutricion`. */
    fun esNutricion(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.citaEsNutricion(
        ctx.mapaNutricion, cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /** ¿Esta cita es de gineco-obstetricia? (🤰 Embarazo). Gemelo de `citaEsGineco`: solo por el rubro guardado. */
    fun esGineco(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.citaEsGineco(
        ctx.mapaGineco, cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /** "🤰 Embarazo" en la tarjeta: cita de gineco + paciente + permiso de escribir en la ficha. */
    fun embarazoEnTarjeta(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.ofreceAccesoEmbarazo(
        cita.pacienteId, esGineco(cita), ctx.puede("pacientes") || ctx.puede("sesiones"),
    )

    /** "⚖️ Medidas" / "🥗 Plan alimentario" en la tarjeta: cita de nutrición + permiso de escribir en la ficha. */
    fun nutricionEnTarjeta(cita: CitaStaff): Boolean =
        cita.pacienteId != null && (ctx.puede("pacientes") || ctx.puede("sesiones")) && esNutricion(cita)

    /**
     * «🚫 No vino» en «⋯ Más» (T2 2026-10-24, AgendaDia.kt): cita abierta de hoy
     * ya empezada (o de días anteriores), con permiso 'citas' (el del endpoint).
     * El "hoy" y la hora son los de la sede de la cita.
     */
    /** Las especialidades del profesional de una cita (vacío = no se sabe). */
    fun especialidadesDeProfesional(terapeutaId: String?): List<String> =
        terapeutas.find { it.id == terapeutaId }?.especialidadIds ?: emptyList()

    /** «🏷️ Cambiar especialidad» de esta cita (regla y permisos: data/staff/CitaEspecialidad.kt). */
    fun ofreceCambiarEspecialidadEn(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.ofreceCambiarEspecialidad(
        cita.tipo, cita.estado, especialidades.size, ctx.puede("citas"), ctx.puede("sesiones"))

    /**
     * Guarda la especialidad corregida. [onFin] recibe true si quedó registrada
     * (el diálogo solo se cierra entonces).
     */
    fun cambiarEspecialidad(cita: CitaStaff, especialidadId: String, onFin: (Boolean) -> Unit) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val r = AgendaRepo.cambiarEspecialidad(cita.id, especialidadId)
            if (r.registrada) {
                recargarCitas()
                if (!r.encolada) pe.saniape.app.ui.Toaster.exito(
                    "Especialidad cambiada a ${especialidades.find { it.id == especialidadId }?.nombre ?: "la elegida"}")
            } else {
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo cambiar la especialidad")
            }
            accionando = false
            onFin(r.registrada)
        }
    }

    fun ofreceNoVinoEn(cita: CitaStaff): Boolean {
        if (!ctx.puede("citas")) return false
        val a = pe.saniape.app.data.staff.ahoraEn(ctx.zonaDeSede(cita.sedeId))
        return pe.saniape.app.data.staff.ofreceNoVino(cita.estado, cita.fecha, cita.hora, a.fecha, a.hora)
    }

    /**
     * Documentos de ESTA atención en «⋯ Más» (gemelo de documentosCita de /citas):
     * informe / descanso / constancia del rubro en la completada, con documentos
     * médicos en la clínica y quien los firma (DALU: nada); 💉 mapa en estética.
     * El consentimiento todavía no se emite en la app fuera de la atención guiada.
     */
    fun documentosDe(cita: CitaStaff, verHc: Boolean): List<pe.saniape.app.data.staff.DocumentoCita> {
        val profs = cita.terapeutaId?.let { espsPorTerapeuta[it] }
        val puedeDocs = verHc && pe.saniape.app.data.staff.documentosMedicosActivos(ctx.modulosClinicos) &&
            pe.saniape.app.data.staff.puedeEmitirDocumentos(ctx.rol, ctx.miTerapeutaId, ctx.puede("sesiones"))
        val conDocs = cita.estado == "Completada" && puedeDocs
        val apartado = if (conDocs) pe.saniape.app.data.staff.apartadoDeAtencionDocs(
            especialidades, cita.especialidadId ?: cita.especialidadServicioId, profs) else null
        return pe.saniape.app.data.staff.documentosDeCita(
            estado = cita.estado, pacienteId = cita.pacienteId,
            docsRubro = if (conDocs) pe.saniape.app.data.staff.documentosDelRubro(apartado) else null,
            puedeEmitirDocs = puedeDocs,
            consentimiento = false,
            mapaAplicacion = verHc && (ctx.puede("pacientes") || ctx.puede("sesiones")) &&
                pe.saniape.app.data.staff.citaEsEstetica(ctx.mapaEstetica, cita.especialidadId, cita.especialidadServicioId, profs),
            psico = apartado == "psicologia",
        )
    }

    /** La cita cuyo "✓ Completar" está decidiendo si abre la evaluación ("Abriendo…"). */
    var decidiendoCita by mutableStateOf<String?>(null); private set

    /**
     * Al tocar "✓ Completar": ¿se abre "✓ Completar evaluación"? La cita que
     * evalúa (esCitaQueEvalua), salvo el CONTROL de nutrición: la Consulta de un
     * paciente ya en seguimiento se cierra como consulta de seguimiento y ofrece
     * "⚖️ Registrar medidas" (gemelo de `abreEvaluacionAlCompletar` de la web).
     * Solo en una Consulta de nutrición se lee algo: mientras tanto la tarjeta
     * dice "Abriendo…" y un segundo toque no hace nada. Si la lectura falla,
     * evalúa como siempre.
     */
    fun decidirCompletar(cita: CitaStaff, alDecidir: (abreEvaluacion: Boolean) -> Unit) {
        if (decidiendoCita != null) return
        val evalua = flujoDe(cita).esCitaQueEvalua(cita.tipo)
        val dental = esDental(cita)
        val nutri = esNutricion(cita)
        pe.saniape.app.data.staff.abreEvaluacionSinLeer(cita.tipo, cita.pacienteId, evalua, dental, nutri)
            ?.let { alDecidir(it); return }
        val pac = cita.pacienteId ?: run { alDecidir(true); return }
        decidiendoCita = cita.id
        viewModelScope.launch {
            val abre = try {
                pe.saniape.app.data.staff.abreEvaluacionAlCompletar(
                    pe.saniape.app.data.staff.CitaNutricionControl(cita.id, cita.tipo, cita.fecha, cita.hora, cita.tratamientoId),
                    pac, evalua, dental, nutri,
                ) {
                    pe.saniape.app.data.staff.NutricionControlRepo.seguimiento(pac, cita.tratamientoId) { f ->
                        pe.saniape.app.data.staff.citaEsNutricion(
                            ctx.mapaNutricion, f.especialidadId, null, f.terapeutaId?.let { espsPorTerapeuta[it] },
                        )
                    }
                }
            } finally {
                decidiendoCita = null
            }
            alDecidir(abre)
        }
    }

    /** ¿Esta cita es de fisioterapia? (EVA, mejorías, dictado al completar). Gemelo de `citaEsFisio`. */
    fun esFisio(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.citaEsFisio(
        ctx.mapaFisio, cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /** La especialidad explícita prevalece sobre las del profesional. */
    fun esPsicologia(cita: CitaStaff): Boolean {
        val espId = cita.especialidadId ?: cita.especialidadServicioId
        val idsProfesional = cita.terapeutaId?.let { espsPorTerapeuta[it] }.orEmpty()
        val candidatas = if (espId == null && idsProfesional.isNotEmpty())
            especialidades.filter { it.id in idsProfesional } else especialidades
        return pe.saniape.app.data.staff.esCierrePsicologia(
            esFisio(cita), esDental(cita), espId, candidatas.map { Triple(it.id, it.rubro, it.nombre) },
        )
    }

    /**
     * ⚡ Atención directa (AtencionDirecta.kt): la cita de psicología SIN
     * tratamiento se atiende en una pantalla (evolución + completar + cobro).
     * Sin interruptor: otro rubro o una cita de un paquete → null, lo de siempre.
     * Lo barato primero: en DALU (todas con tratamiento o de fisio) ni se mira el rubro.
     */
    fun atencionDirectaDe(cita: CitaStaff): pe.saniape.app.data.staff.OfertaAtencionDirecta? {
        if (cita.tratamientoId != null || cita.pacienteId == null || (cita.tipo != "Consulta" && cita.tipo != "Sesión")) return null
        return pe.saniape.app.data.staff.ofertaAtencionDirecta(
            esPsicologia = esPsicologia(cita), tipo = cita.tipo, estado = cita.estado,
            tratamientoId = cita.tratamientoId, terapeutaId = cita.terapeutaId, pacienteId = cita.pacienteId,
            rol = ctx.rol, puedeSesiones = ctx.puede("sesiones"), historiaClinica = verHc,
            miTerapeutaId = ctx.miTerapeutaId,
        )
    }

    /**
     * ¿La cita YA atendida tiene su evolución? true/false; ausente = no se sabe
     * (botón discreto). Solo se pregunta por las que ofrecen «📝 Evolución»:
     * en otro rubro la lista va vacía y no se pide nada (`useEvolucionCitas`).
     */
    var evolucionPorCita by mutableStateOf<Map<String, Boolean>>(emptyMap()); private set
    private var evolucionJob: kotlinx.coroutines.Job? = null

    private fun cargarEvoluciones(lista: List<CitaStaff>) {
        val ids = lista.filter { atencionDirectaDe(it) == pe.saniape.app.data.staff.OfertaAtencionDirecta.EVOLUCION }.map { it.id }
        evolucionJob?.cancel()
        if (ids.isEmpty()) { evolucionPorCita = emptyMap(); return }
        evolucionPorCita = evolucionPorCita.filterKeys { it in ids }
        evolucionJob = viewModelScope.launch {
            val con = pe.saniape.app.data.staff.AtencionDirectaRepo.citasConEvolucion(ids) ?: return@launch
            evolucionPorCita = ids.associateWith { it in con }
        }
    }

    /** Tras guardar en «▶ Atender»: se pinta ya lo que se sabe y se recarga la agenda. */
    fun trasAtencionDirecta(citaId: String, conEvolucion: Boolean) {
        evolucionPorCita = evolucionPorCita + (citaId to conEvolucion)
        refrescar()
        // Psicología: «misma hora, la semana que viene» en un toque.
        citas.firstOrNull { it.id == citaId }?.let { ofrecerProximaDe(it.copy(estado = "Completada")) }
    }

    /** Ya se resolvió: completada o no asistió (baja al final del día). */
    fun citaYaAtendida(c: CitaStaff): Boolean = c.estado == "Completada" || c.estado == "No asistió"

    /** Primera cita ya atendida de la lista del día (encima va el separador "Ya atendidas"). */
    val primeraAtendidaId: String?
        get() = if (modoLista) null else citasVisibles.firstOrNull { citaYaAtendida(it) }
            ?.takeIf { citasVisibles.any { c -> !citaYaAtendida(c) && c.estado != "Cancelada" } }?.id

    /** Citas tras aplicar los filtros (lo que la pantalla pinta). */
    val citasFiltradas: List<CitaStaff>
        get() {
            val sel = seleccionEspecialidades
            val ofrecidos = especialidades.map { it.id }.toSet()
            return citas.filter { c ->
            (busqueda.isBlank() ||
                (c.pacienteNombre?.contains(busqueda, ignoreCase = true) == true) ||
                (c.procedimiento?.contains(busqueda, ignoreCase = true) == true)) &&
                (filtroEstado == null || c.estado == filtroEstado) &&
                (filtroTipo == null || c.tipo == filtroTipo) &&
                (filtroTerapeuta == null || c.terapeutaId == filtroTerapeuta) &&
                pasaEsp(c, sel, ofrecidos)
        }.sortedWith(
            // Orden de la agenda (mismo criterio que compararCitas en la web):
            //  1) Las CANCELADAS siempre al fondo del todo.
            //  2) La FECHA manda cuando la vista mezcla varios días (historial y
            //     "solo próximas"): en el historial lo más reciente arriba; en
            //     próximas, lo que toca antes. En la vista de UN día todas
            //     comparten fecha, así que esto no la altera.
            //  3) Luego la HORA, en el mismo sentido que la fecha.
            //  4) Desempate a misma hora Y MISMO paciente: la Evaluación arriba de la Consulta
            //     (el paciente pasa consulta → evaluación; se prioriza la evaluación).
            //
            // Sin el paso 2 el historial ordenaba SOLO por hora: una cita del 22
            // de julio a las 9:00 se colaba encima de una del 3 de septiembre a
            // las 18:00, y la lista parecía desordenada (reporte 2026-09-03).
            Comparator { a, b ->
                val aCanc = a.estado == "Cancelada"
                val bCanc = b.estado == "Cancelada"
                if (aCanc != bCanc) return@Comparator if (aCanc) 1 else -1
                // En la agenda de UN día, las ya atendidas bajan (antes de las
                // canceladas): arriba queda a quién falta atender (pedido
                // 29/09/2026, "dando prioridad a los que aún están por atenderse").
                if (!modoLista) {
                    val aHecha = citaYaAtendida(a)
                    val bHecha = citaYaAtendida(b)
                    if (aHecha != bHecha) return@Comparator if (aHecha) 1 else -1
                }
                if (modoLista && a.fecha != b.fecha) {
                    return@Comparator if (verHistorial) b.fecha.compareTo(a.fecha)
                                      else a.fecha.compareTo(b.fecha)
                }
                val ha = a.hora.take(5)
                val hb = b.hora.take(5)
                if (ha != hb) {
                    return@Comparator if (modoLista && verHistorial) hb.compareTo(ha)
                                      else ha.compareTo(hb)
                }
                if (a.pacienteId != null && a.pacienteId == b.pacienteId) {
                    val prioridad = { t: String? -> when (t) { "Evaluación" -> 0; "Consulta" -> 1; "Sesión" -> 2; else -> 3 } }
                    val pa = prioridad(a.tipo)
                    val pb = prioridad(b.tipo)
                    if (pa != pb) return@Comparator pa - pb
                }
                0
            }
        )
        }

    /**
     * Banners con el filtro de especialidad aplicado: mañana y vencidas por la
     * especialidad de la cita; derivaciones por la de DESTINO (la que atenderá).
     * Sin filtro puesto, los mismos de siempre.
     */
    val bannersVisibles: BannersAgenda?
        get() {
            val b = banners ?: return null
            val sel = seleccionEspecialidades
            if (sel.isEmpty()) return b
            val ofrecidos = especialidades.map { it.id }.toSet()
            return b.copy(
                manana = b.manana.filter { pasaEsp(it.cita, sel, ofrecidos) },
                vencidas = b.vencidas.filter { pasaEsp(it, sel, ofrecidos) },
                derivaciones = b.derivaciones.filter {
                    pe.saniape.app.data.staff.pasaFiltroEspecialidad(
                        pe.saniape.app.data.staff.opcionDeEspecialidad(it.especialidadDestinoId, ofrecidos), sel,
                    )
                },
            )
        }

    /** Citas del día sin profesional asignado (aviso "⚠ Asignar"). */
    val citasSinProfesional: List<CitaStaff>
        get() = citasFiltradas.filter { it.terapeutaId == null && it.estado != "Cancelada" }

    /**
     * Conteo de SOLAPAMIENTO por franja/profesional: para cada cita, cuántas citas
     * ACTIVAS comparten su misma hora de inicio (`hora.take(5)`) y su mismo
     * profesional (`terapeutaId`). Sirve para colorear la agenda (2 = ámbar, 3+ =
     * rojo). Se calcula sobre `citas` SIN aplicar el filtro de profesional, para no
     * perder solapamientos reales cuando el gestor filtra por uno. Se excluyen las
     * canceladas (ya no ocupan la franja) y las sin profesional (no forman "franja").
     * Clave = id de la cita → conteo (1 si no solapa con nadie).
     */
    val conteosFranja: Map<String, Int>
        get() {
            val m = HashMap<String, Int>()
            citas.asSequence()
                .filter { it.estado != "Cancelada" && it.terapeutaId != null }
                .groupBy { it.terapeutaId to it.hora.take(5) }
                .forEach { (_, grupo) -> grupo.forEach { m[it.id] = grupo.size } }
            return m
        }

    // ── Sala de espera (triaje o flujo médico; solo HOY) ─────────────────────
    // Gemelo de /citas web: cada cita de HOY lleva su etapa de llegada, deducida
    // de su atención (etapaLlegada). Con el triaje, todas las citas de la
    // clínica; solo con el flujo médico, las de atención médica. Sin interruptores
    // (DALU, RENOVA) todo esto queda en null/vacío y NO se consulta nada más.
    private val modulos get() = ctx.modulosClinicos
    /** Permiso 'historia_clinica': sin él no se ofrece nada clínico tras completar (receta, medidas, pie, indicaciones). */
    private val verHc: Boolean get() = pe.saniape.app.data.staff.verHistoriaClinica(ctx)
    val triajeOn: Boolean get() = modulos.triaje

    /**
     * ¿Esta cita pasa por el triaje? (gemelo de `triajeEnCita` de /citas web):
     * la clínica lo usa y la ESPECIALIDAD de la cita también (2026-11-05: por
     * defecto odontología, psicología y oftalmología no; o lo que la clínica
     * eligió). Si no, tras «Llegó» va directo a ▶ Atender y el triaje queda en
     * «⋯ Más». Regla en [pe.saniape.app.data.staff.triajeEnCitaDe].
     */
    fun triajeEnCita(cita: CitaStaff): Boolean {
        val espId = cita.especialidadId ?: cita.especialidadServicioId
        return pe.saniape.app.data.staff.triajeEnCitaDe(
            modulos,
            espId,
            terapeutas.find { it.id == cita.terapeutaId }?.especialidadIds,
            pe.saniape.app.data.staff.esOftalmologia(especialidades.find { it.id == espId }?.nombre),
        )
    }
    val salaEsperaOn: Boolean get() = modulos.salaEspera
    /** Campos que mide la clínica en su triaje. */
    val camposTriaje: List<String> get() = modulos.camposTriaje

    /** Lo que dijo el servidor de las atenciones de hoy (por cita). */
    private var llegadasServidor by mutableStateOf<Map<String, pe.saniape.app.data.staff.AtencionLlegada>>(emptyMap())
    /**
     * Lo registrado EN ESTE TELÉFONO que el servidor todavía no confirma (sin
     * señal va a la cola): se pinta encima hasta que la relectura lo traiga.
     */
    private var llegadasLocales by mutableStateOf<Map<String, pe.saniape.app.data.staff.AtencionLlegada>>(emptyMap())

    /** Atención de hoy de una cita (servidor + lo registrado aquí). */
    fun atencionDe(cita: CitaStaff): pe.saniape.app.data.staff.AtencionLlegada? =
        pe.saniape.app.data.staff.fusionarLlegada(llegadasServidor[cita.id], llegadasLocales[cita.id])

    /**
     * ¿La cita va por la consulta guiada? Por CITA (gemela de `esMedicaGuiada`):
     * especialidad médica y no dental. La consulta guiada se abre en la web.
     */
    fun esMedicaGuiada(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.citaEsMedicaGuiada(
        modulos.mapaMedico, esDental(cita), cita.especialidadId, cita.especialidadServicioId,
        cita.terapeutaId?.let { espsPorTerapeuta[it] },
    )

    /**
     * Etapa de llegada de la cita (null = sin sala MÉDICA: la tarjeta de siempre).
     * Se lee de la atención con la llegada / consulta de la CITA mezcladas
     * ([atencionSalaDe], como `etapaDe` de /citas web): la tarjeta y la franja
     * dicen lo mismo apenas llega el cambio de la cita por Realtime.
     */
    fun etapaDe(cita: CitaStaff): pe.saniape.app.data.staff.EtapaLlegada? {
        if (!salaEsperaOn || cita.fecha.take(10) != hoy) return null
        if (!triajeOn && !esMedicaGuiada(cita)) return null
        return pe.saniape.app.data.staff.etapaLlegada(cita.estado, false, atencionSalaDe(cita))
    }

    /** La atención de hoy de la cita con sus momentos de sala (citas.llegada_at / consulta_at, de su día). */
    fun atencionSalaDe(cita: CitaStaff): pe.saniape.app.data.staff.AtencionLlegada? =
        pe.saniape.app.data.staff.atencionSalaDeCita(entradaSala(cita), atencionDe(cita), zonaSala)

    /** Filtro rápido "🪑 En sala de espera (N)" (solo mirando hoy, sin búsqueda). */
    var soloEspera by mutableStateOf(false); private set
    val mirandoHoy: Boolean get() = salaEsperaOn && busqueda.isBlank() && !verHistorial && fechaSel == hoy
    val enEspera: List<CitaStaff>
        get() = if (!mirandoHoy) emptyList()
                else citasFiltradas.filter { pe.saniape.app.data.staff.enSalaDeEspera(etapaDe(it)) }
    /** Lo que la lista pinta: con el filtro, quien llegó primero arriba (es a quien le toca). */
    val citasVisibles: List<CitaStaff>
        get() = if (mirandoHoy && soloEspera) enEspera.sortedBy { c ->
                    atencionSalaDe(c)?.let { it.llegadaAt ?: it.triajeAt }?.let { pe.saniape.app.data.staff.parsearInstante(it) }
                        ?: kotlinx.datetime.Instant.DISTANT_FUTURE
                }
                else when (filtroResumen.takeIf { resumenHoyActivo }) {
                    // 📋 Chip del resumen tocado: el MISMO criterio que el número del chip.
                    pe.saniape.app.data.staff.ClaveResumen.SinConfirmar -> ahoraHHMM().let { a -> citasFiltradas.filter { pe.saniape.app.data.staff.esSinConfirmarHoy(it, a) } }
                    pe.saniape.app.data.staff.ClaveResumen.ConSaldo -> citasFiltradas.filter { pe.saniape.app.data.staff.esConSaldoHoy(it, estadosPago[it.id]) }
                    else -> citasFiltradas
                }
    fun alternarSoloEspera() { soloEspera = !soloEspera }

    /** Cita a la que se le está marcando la llegada (para el "…" del botón). */
    var marcandoLlegada by mutableStateOf<String?>(null); private set
    var guardandoTriaje by mutableStateOf(false); private set

    /** Relee las atenciones de HOY (solo con sala de espera). Conserva lo que había si falla. */
    private suspend fun recargarLlegadas() {
        if (!salaEsperaOn) return
        val m = runCatching { pe.saniape.app.data.staff.AtencionMedicaRepo.llegadasDelDia(hoy) }.getOrNull() ?: return
        llegadasServidor = m
        // Lo local que el servidor ya tiene, sobra.
        llegadasLocales = llegadasLocales.filterNot { (id, local) -> pe.saniape.app.data.staff.servidorAlDia(m[id], local) }
    }

    /**
     * "🔔 Llegó": el paciente pasa a la sala de espera. Se pinta AL INSTANTE (con
     * o sin señal); si el servidor la rechaza, se deshace y se avisa.
     */
    /**
     * SALDO PENDIENTE AL LLEGAR (04/12/2026, gemelo de la web): la cita recién
     * marcada «Llegó» cuyo paciente debe algo. La pantalla muestra cuánto y el 💰.
     * Solo a quien cobra; con la deuda que la agenda ya leyó (sin otra consulta).
     */
    var deudaAlLlegar by mutableStateOf<Pair<CitaStaff, pe.saniape.app.data.staff.AvisoDeuda>?>(null); private set
    fun cerrarDeudaAlLlegar() { deudaAlLlegar = null }
    private fun avisarDeudaAlLlegar(cita: CitaStaff) {
        if (!ctx.puede("pagos")) return
        val aviso = pe.saniape.app.data.staff.avisoDeudaAlLlegar(
            estadosPago[cita.id],
            pe.saniape.app.data.staff.nombrePacienteSala(cita.pacienteNombre),
        ) { n -> pe.saniape.app.ui.clinica.agenda.modales.textoSoles(n, pe.saniape.app.data.staff.monedaDeFila(cita.sedeId)) } ?: return
        deudaAlLlegar = cita to aviso
    }

    fun marcarLlegada(cita: CitaStaff) {
        // Sin sala médica (DALU, estética, odontología sin triaje…): la llegada va a la
        // CITA (POST /api/staff/cita/sala), con la sala de espera de todas las clínicas.
        if (etapaDe(cita) == null) { accionSala(cita, pe.saniape.app.data.staff.AccionSala.LLEGO); return }
        if (marcandoLlegada != null) return
        viewModelScope.launch {
            marcandoLlegada = cita.id
            val previa = atencionDe(cita)
            val ahora = kotlinx.datetime.Clock.System.now().toString()
            val base = previa ?: pe.saniape.app.data.staff.AtencionLlegada(id = null, citaId = cita.id)
            llegadasLocales = llegadasLocales + (cita.id to base.copy(llegadaAt = previa?.llegadaAt ?: ahora))
            val r = pe.saniape.app.data.staff.AtencionMedicaRepo.marcarLlegada(cita.id)
            marcandoLlegada = null
            if (!r.registrada) {
                llegadasLocales = llegadasLocales - cita.id
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo marcar la llegada")
                return@launch
            }
            if (!r.encolada) {
                // Ninguna indicación sin nombre: el del paciente y, si lo hay, el del profesional.
                val texto = pe.saniape.app.data.staff.textoAccionSala(
                    pe.saniape.app.data.staff.AccionSala.LLEGO,
                    pe.saniape.app.data.staff.nombrePacienteSala(cita.pacienteNombre),
                    pe.saniape.app.data.staff.profesionalSala(entradaCruda(cita), miTerapeutaId, mapaTerapeutas).nombre,
                )
                pe.saniape.app.ui.Toaster.exito(if (triajeEnCita(cita)) "$texto — falta el triaje" else texto)
                avisarDeudaAlLlegar(cita)
                recargarLlegadas()
            }
        }
    }

    // ── Sala de espera de TODAS las clínicas (09/11/2026) ────────────────────
    // citas.llegada_at / consulta_at, gemela de la franja de /citas web
    // (components/citas/SalaEspera.tsx + hooks/useAccionSala.ts). Reglas en
    // data/staff/SalaEspera.kt. Se mantiene al día con la MISMA suscripción
    // Realtime de `citas` de la agenda (cada cambio recarga el día → ponerCitas).

    /**
     * Lo tocado en ESTE teléfono que la lista todavía no trae: optimista
     * (confirmadaEn null) o ya confirmado por el servidor. Se poda en cada recarga
     * ([pe.saniape.app.data.staff.podarPendientes]).
     */
    private var salaLocal by mutableStateOf<Map<String, pe.saniape.app.data.staff.PendienteSala>>(emptyMap())

    /** Citas cuya sala se está guardando ("…" en su botón). Un pedido a la vez POR cita. */
    var moviendoSala by mutableStateOf<Set<String>>(emptySet()); private set

    /** Zona de la sede activa (Lima por defecto): el "hoy" y la hora de la sala. */
    val zonaSala: String? get() = pe.saniape.app.data.staff.zonaActivaId()

    /** Marcar / pasar / volver: permiso agendar o sesiones (el del endpoint). */
    private val puedeMoverSala: Boolean get() = ctx.puede("agendar") || ctx.puede("sesiones")

    // ── 📢 Llamado en pantalla (sala de espera, plan Plus) ──
    /** Pantallas activas de la clínica; vacío = no se ofrece el botón (sin plan, sin pantalla o sin señal). */
    private var pantallasLlamado by mutableStateOf<List<pe.saniape.app.data.staff.PantallaLlamadoRef>>(emptyList())
    /** La cita que se está llamando ahora (para no disparar dos veces). */
    var llamandoCita by mutableStateOf<String?>(null); private set

    /** ¿Se ofrece «📢 Llamar en pantalla» en esta cita? (hoy, en curso, con pantalla y permiso de sala). */
    fun ofreceLlamarEn(c: CitaStaff): Boolean =
        puedeMoverSala && pantallasLlamado.isNotEmpty() && pe.saniape.app.data.staff.ofreceLlamarPantalla(
            c.estado, c.fecha, pe.saniape.app.data.staff.ahoraEn(ctx.zonaDeSede(c.sedeId)).fecha, c.sedeId, pantallasLlamado,
        )

    /** Pide el llamado y avisa lo que salió en el televisor («📢 Elena H. → Consultorio 1»). */
    fun llamarEnPantalla(c: CitaStaff) {
        if (llamandoCita != null) return
        llamandoCita = c.id
        viewModelScope.launch {
            val r = pe.saniape.app.data.staff.LlamadoPantallaRepo.llamar(c.id)
            if (r.ok) pe.saniape.app.ui.Toaster.exito(r.texto) else pe.saniape.app.ui.Toaster.error(r.texto)
            llamandoCita = null
        }
    }

    /** id → nombre de los profesionales que se conocen (nombra al profesional si la cita no lo trae). */
    private val mapaTerapeutas: Map<String, String> get() = terapeutas.associate { it.id to it.nombre }

    /** La cita tal como llegó del servidor, para las reglas de la sala. */
    private fun entradaCruda(c: CitaStaff) = pe.saniape.app.data.staff.CitaSalaEntrada(
        id = c.id, fecha = c.fecha, hora = c.hora, estado = c.estado, tipo = c.tipo,
        terapeutaId = c.terapeutaId, terapeutaNombre = c.terapeutaNombre, pacienteNombre = c.pacienteNombre,
        llegadaAt = c.llegadaAt, consultaAt = c.consultaAt,
    )

    /** La cita con lo tocado en este teléfono encima (lo que se pinta). */
    private fun entradaSala(c: CitaStaff): pe.saniape.app.data.staff.CitaSalaEntrada {
        val e = entradaCruda(c)
        val p = salaLocal[c.id] ?: return e
        return e.copy(llegadaAt = p.momentos.llegadaAt, consultaAt = p.momentos.consultaAt)
    }

    /**
     * Las citas de HOY de la franja: las de la agenda a la vista, sin búsqueda ni
     * filtros de estado o tipo (la recortarían). derivedStateOf: la tarjeta de cada
     * cita lo consulta y no se recalcula en cada recomposición.
     */
    private val citasSalaDerivado = androidx.compose.runtime.derivedStateOf {
        if (fechaSel != hoy || verHistorial || busqueda.isNotBlank() || filtroEstado != null || filtroTipo != null) emptyList()
        else citasFiltradas
    }
    private val citasSala: List<CitaStaff> get() = citasSalaDerivado.value

    private val usaSalaDerivado = androidx.compose.runtime.derivedStateOf {
        pe.saniape.app.data.staff.usaSalaHoy(citasSala.map { entradaSala(it) }, salaEsperaOn, hoy, zonaSala)
    }

    /**
     * ¿Se muestra la franja? (resolución 2) Con sala médica, siempre (hoy); sin
     * ella, desde la primera llegada del día (DALU: igual que siempre si nadie
     * toca «Llegó»). Ahí recién puede decir «Sala vacía».
     */
    val usaSalaHoy: Boolean get() = usaSalaDerivado.value

    /**
     * ¿«🔔 Llegó» sin sala médica va a la vista en la tarjeta? Plan con aviso al
     * profesional (notificacionesFlujo) o sala en uso hoy. Si no, a «⋯ Más».
     */
    val llegoALaVista: Boolean
        get() = pe.saniape.app.data.staff.llegoALaVista(ctx.can("notificacionesFlujo"), usaSalaHoy, ctx.modulosClinicos.campanitaLlego)

    fun gruposSala(ahora: kotlinx.datetime.Instant): List<pe.saniape.app.data.staff.GrupoSala> {
        val delDia = citasSala
        return pe.saniape.app.data.staff.armarSala(
            citas = delDia.map { entradaSala(it) },
            atenciones = if (salaEsperaOn) delDia.mapNotNull { c -> atencionDe(c)?.let { c.id to it } }.toMap() else emptyMap(),
            hoy = hoy, zona = zonaSala, ahora = ahora, miTerapeutaId = miTerapeutaId,
            terapeutas = mapaTerapeutas,
        )
    }

    fun estadoSalaDe(c: CitaStaff): pe.saniape.app.data.staff.EstadoSala =
        pe.saniape.app.data.staff.estadoSala(entradaSala(c), if (salaEsperaOn) atencionDe(c) else null, hoy, zonaSala)

    /** «🔔 Llegó» de la cita SIN sala médica (todas las clínicas y planes): hoy, por llegar, con permiso. */
    fun ofreceLlegoSimple(c: CitaStaff): Boolean =
        puedeMoverSala && c.pacienteId != null && etapaDe(c) == null &&
            estadoSalaDe(c) == pe.saniape.app.data.staff.EstadoSala.POR_LLEGAR

    /**
     * El botón de la fila de la franja (null = ninguno). La cita con etapa de sala
     * MÉDICA ([etapaDe] != null, el mismo criterio de su tarjeta y de `etapaDe(c)`
     * de la web) lleva el paso de siempre de su tarjeta (🩺 Triaje / ▶ Atender /
     * ✓ Completar) y NUNCA «▶ Pasar»; las demás, ▶ Pasar / su cierre, con permiso.
     */
    fun botonFranja(c: CitaStaff, estado: pe.saniape.app.data.staff.EstadoSala): pe.saniape.app.data.staff.BotonFilaSala? {
        val etapa = etapaDe(c)
        val salaMedica = etapa != null
        if (!salaMedica && !puedeMoverSala) return null
        return pe.saniape.app.data.staff.botonFilaSala(
            estado = estado,
            salaMedica = salaMedica,
            medica = verHc && esMedicaGuiada(c),
            directa = verHc && atencionDirectaDe(c) == pe.saniape.app.data.staff.OfertaAtencionDirecta.ATENDER,
            faltaTriaje = verHc && etapa == pe.saniape.app.data.staff.EtapaLlegada.LLEGO && triajeEnCita(c),
        )
    }

    /** Llegó y falta el triaje (opcional): la fila de la franja pone un «🩺» chico junto al cierre. */
    fun triajeOpcionalFranja(c: CitaStaff): Boolean =
        verHc && etapaDe(c) == pe.saniape.app.data.staff.EtapaLlegada.LLEGO && triajeEnCita(c)

    /** «⋯ Volver a la sala / Llegó por error»: solo en la sala de todas las clínicas (no en la médica, resolución 10). */
    fun menuFranja(c: CitaStaff): Boolean = puedeMoverSala && etapaDe(c) == null

    /**
     * «Llegó / ▶ Pasar / Volver / Llegó por error»: se pinta al tocar; si el
     * servidor lo rechaza, vuelve como estaba y se muestra SU texto. Un pedido a
     * la vez por cita (el segundo toque no sale). Sin señal queda en la cola y lo
     * optimista se ve hasta que la lista lo traiga.
     */
    fun accionSala(cita: CitaStaff, accion: pe.saniape.app.data.staff.AccionSala) {
        if (cita.id in moviendoSala) return
        moviendoSala = moviendoSala + cita.id
        val previa = salaLocal[cita.id]
        // La base, como la ve el servidor: lo de otro día no cuenta.
        val base = pe.saniape.app.data.staff.baseDeAccionSala(entradaCruda(cita), salaLocal, zonaSala)
        val optimista = pe.saniape.app.data.staff.aplicarAccionSala(accion, base, kotlinx.datetime.Clock.System.now().toString())
        salaLocal = salaLocal + (cita.id to pe.saniape.app.data.staff.PendienteSala(optimista, confirmadaEn = null))
        viewModelScope.launch {
            val r = try {
                AgendaRepo.accionSala(cita.id, accion)
            } finally {
                moviendoSala = moviendoSala - cita.id
            }
            if (!r.registrada) {
                salaLocal = if (previa != null) salaLocal + (cita.id to previa) else salaLocal - cita.id
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo actualizar la sala de espera")
                return@launch
            }
            // En la cola: enviarOEncolar ya avisó «se registrará al volver la señal».
            if (r.encolada) return@launch
            val resp = pe.saniape.app.data.staff.respuestaSala(r.cuerpo)
            salaLocal = salaLocal + (cita.id to pe.saniape.app.data.staff.PendienteSala(
                resp?.momentos ?: optimista,
                confirmadaEn = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
            ))
            pe.saniape.app.ui.Toaster.exito(pe.saniape.app.data.staff.avisoAccionSala(
                accion,
                pe.saniape.app.data.staff.nombrePacienteSala(cita.pacienteNombre),
                pe.saniape.app.data.staff.profesionalSala(entradaCruda(cita), miTerapeutaId, mapaTerapeutas),
                resp?.avisoSolicitado == true,
            ))
            if (accion == pe.saniape.app.data.staff.AccionSala.LLEGO) avisarDeudaAlLlegar(cita)
            // Realtime suele traerlo antes; esto cubre el caso sin Realtime conectado.
            recargarCitas()
            // Pasado el tiempo de vida, lo confirmado deja de pisar a la lista.
            kotlinx.coroutines.delay(pe.saniape.app.data.staff.VIDA_PENDIENTE_MS + 500)
            podarSala()
        }
    }

    private fun podarSala() {
        salaLocal = pe.saniape.app.data.staff.podarPendientes(
            citas.map { entradaCruda(it) }, salaLocal, kotlinx.datetime.Clock.System.now().toEpochMilliseconds(), zonaSala,
        )
    }

    /**
     * Guarda el triaje de la cita. [onFin] recibe null si quedó registrado (en el
     * servidor o en la cola) o el motivo del rechazo, para mostrarlo en el
     * formulario sin cerrarlo.
     */
    fun guardarTriaje(cita: CitaStaff, valores: Map<String, String>, motivo: String, onFin: (String?) -> Unit) {
        if (guardandoTriaje) return
        viewModelScope.launch {
            guardandoTriaje = true
            val vitales = pe.saniape.app.data.staff.cuerpoVitalesTriaje(valores, camposTriaje)
            val r = pe.saniape.app.data.staff.AtencionMedicaRepo.guardarTriaje(cita.id, vitales, motivo)
            guardandoTriaje = false
            if (!r.registrada) {
                onFin(r.rechazo?.error ?: "No se pudo guardar el triaje")
                return@launch
            }
            val ahora = kotlinx.datetime.Clock.System.now().toString()
            val local = pe.saniape.app.data.staff.atencionLocalDeTriaje(cita.id, valores, camposTriaje, ahora, atencionDe(cita))
            llegadasLocales = llegadasLocales + (cita.id to local)
            if (!r.encolada) {
                pe.saniape.app.ui.Toaster.exito(
                    if (esMedicaGuiada(cita)) "Triaje registrado: el médico lo verá en la consulta" else "Triaje registrado"
                )
                recargarLlegadas()
            }
            onFin(null)
        }
    }

    fun cambiarBusqueda(v: String) { busqueda = v }
    fun cambiarFiltroEstado(v: String?) { filtroEstado = v }
    fun cambiarFiltroTipo(v: String?) { filtroTipo = v }
    fun cambiarFiltroTerapeuta(v: String?) { filtroTerapeuta = v }
    /** Nueva selección del filtro de especialidad (vacía = Todas). Se recuerda en el teléfono. */
    fun cambiarSeleccionEspecialidades(v: List<String>) {
        seleccionEspGuardada = v
        asegurarMes()
        claveFiltroEsp?.let { clave ->
            runCatching {
                pe.saniape.app.data.Preferencias.setFiltroEspecialidadAgenda(clave, pe.saniape.app.data.staff.codificarSeleccion(v))
            }
        }
    }

    // ── 🧾 Pedidos para recepción (productos + servicios extra que pidió el profesional) ──
    /** Quien puede pedir o cobrar (como la web: sesiones, citas, agendar o pagos). */
    val puedePedir: Boolean get() = ctx.puede("sesiones") || ctx.puede("citas") || ctx.puede("agendar") || ctx.puede("pagos")
    /** Pendientes de la clínica (null = aún no se sabe; `disponible=false` = base sin la migración). */
    var pedidos by mutableStateOf<pe.saniape.app.data.staff.PedidosPendientes?>(null); private set
    /** Por cita: el chip "🧾 Pedido pendiente" de cada tarjeta. */
    var pedidosPorCita by mutableStateOf<Map<String, List<pe.saniape.app.data.staff.PedidoRecepcion>>>(emptyMap()); private set
    /** ¿La base tiene los pedidos? Hasta saberlo, false: no se muestran botones. */
    val pedidosDisponibles: Boolean get() = pedidos?.disponible == true

    /** Relee los pendientes (tras guardar / cobrar / anular, y cada minuto). */
    fun recargarPedidos() {
        if (!puedePedir) return
        viewModelScope.launch { leerPedidos() }
    }

    private suspend fun leerPedidos() {
        val r = pe.saniape.app.data.staff.PedidosRepo.pendientes() ?: return   // sin red: se queda lo que había
        pedidos = r
        pedidosPorCita = r.porCita
    }

    // Suscripción Realtime a la tabla `citas`: mantiene la agenda al día sin recargar.
    private var realtimeJob: kotlinx.coroutines.Job? = null

    init {
        // 📢 Pantallas de la sala de espera: se leen una vez (cambian muy poco).
        if (puedeMoverSala) viewModelScope.launch { pantallasLlamado = pe.saniape.app.data.staff.LlamadoPantallaRepo.pantallasActivas() }
        // Lo que eligió la última vez en este teléfono (se valida al llegar las especialidades).
        seleccionEspGuardada = claveFiltroEsp?.let { clave ->
            runCatching {
                pe.saniape.app.data.staff.decodificarSeleccion(pe.saniape.app.data.Preferencias.filtroEspecialidadAgenda(clave))
            }.getOrNull()
        }.orEmpty()
        cargarDia(fechaSel)
        cargarAuxiliares()
        cargarAusentesHoy()
        // Auto-refresco en vivo: si desde la web se agenda/cambia/cancela una cita, la
        // agenda visible se recarga sola. Best-effort — si no conecta, no pasa nada.
        // Multisede: al cambiar de sede se recargan UNA vez las citas visibles y
        // los avisos (catálogos y profesionales no dependen de la sede). drop(1):
        // el valor actual ya se usó en la carga de arriba. Sin multisede el filtro
        // es siempre null y esto nunca dispara.
        viewModelScope.launch {
            pe.saniape.app.data.staff.SedeActiva.estado
                .map { it.filtro }
                .distinctUntilChanged()
                .drop(1)
                .collect { f ->
                    pagina = 0
                    if (verHistorial) cargarLista() else cargarDia(fechaSel)
                    // La clave de la caché lleva la sede: el mes de esta sede se pide aparte.
                    sedeClaveMes = f?.clave ?: ""
                    asegurarMes()
                    recargarBanners()
                }
        }
        // Sala de espera sin señal: al vaciarse la cola, lo encolado ya se envió (o se
        // rechazó después, sin aviso a esta pantalla). Lo optimista sin confirmar
        // vence solo y la lista del servidor vuelve a mandar.
        viewModelScope.launch {
            var habia = false
            pe.saniape.app.data.offline.EstadoSync.pendientes.collect { n ->
                if (n > 0) { habia = true; return@collect }
                if (!habia) return@collect
                habia = false
                val antes = salaLocal
                salaLocal = pe.saniape.app.data.staff.confirmarEncolados(
                    salaLocal, kotlinx.datetime.Clock.System.now().toEpochMilliseconds(), moviendoSala,
                )
                if (salaLocal !== antes) launch {
                    recargarCitas()
                    kotlinx.coroutines.delay(pe.saniape.app.data.staff.VIDA_PENDIENTE_MS + 500)
                    podarSala()
                }
            }
        }
        // Sala de espera: la web refresca las llegadas cada 45 s (recepción marca,
        // el médico lo ve). Lo mismo aquí, y SOLO con triaje/flujo médico.
        if (salaEsperaOn) {
            viewModelScope.launch {
                while (true) {
                    kotlinx.coroutines.delay(45_000)
                    // Mirando otro día no hay nada de hoy que pintar: no se consulta.
                    if (fechaSel == hoy || verHistorial) recargarLlegadas()
                }
            }
        }
        // 🧾 Pedidos: recepción ve el que el profesional acaba de mandar sin recargar
        // (cada minuto, como la web). Base sin la migración: se deja de preguntar.
        if (puedePedir) {
            viewModelScope.launch {
                while (true) {
                    leerPedidos()
                    if (pe.saniape.app.data.staff.PedidosRepo.noDisponible) break
                    kotlinx.coroutines.delay(60_000)
                }
            }
        }
        realtimeJob = RealtimeAgenda.suscribirConMeses(viewModelScope) { meses ->
            // Recarga lo que esté visible ahora mismo (día concreto o lista), sin spinner.
            if (verHistorial) cargarLista() else cargarDia(fechaSel)
            // El calendario: solo el mes de la cita que cambió, con debounce.
            vencerMeses(meses)
        }
    }

    override fun onCleared() {
        realtimeJob?.cancel()
        super.onCleared()
    }

    // ── Intents ──
    fun seleccionarDia(iso: String) {
        verHistorial = false
        fechaSel = iso
        diaCargado = null
        citaAgendadaEn = null
        // El mes del encabezado sigue al día elegido (calendario cerrado o no).
        pe.saniape.app.data.staff.MesAgenda.de(iso)?.let { if (it != mesVisible) irAMes(it) }
        cargarDia(iso)
    }

    // ── 📅 Calendario del mes (gemelo del calendario de /citas web) ──
    /** El mes que muestra el encabezado "◀ Octubre 2026 ▶" y la grilla. */
    var mesVisible by mutableStateOf(pe.saniape.app.data.staff.MesAgenda.de(hoy) ?: pe.saniape.app.data.staff.mesDeHoy(null)); private set
    var calendarioAbierto by mutableStateOf(false); private set
    /** Cargando el conteo del mes visible (aviso sutil; la grilla se ve igual). */
    var cargandoMes by mutableStateOf(false); private set
    /** El conteo del mes visible no se pudo leer (la grilla se ve sin números). */
    var errorMes by mutableStateOf(false); private set

    /**
     * Caché por mes de las filas LIVIANAS (clave: mes + alcance + sede + con/sin
     * servicio). Los filtros de pantalla se aplican sobre ellas sin volver a
     * consultar. Un mes vencido se sigue mostrando mientras se relee.
     */
    private val cacheMes = pe.saniape.app.data.staff.CacheMesAgenda<pe.saniape.app.data.staff.MesLeido>()
    /** Sube cada vez que la caché cambia: lo que lee [conteosMes] para recalcularse. */
    private var versionCacheMes by mutableStateOf(0)
    /** Sufijo de sede de la clave, como estado (SedeActiva es un StateFlow: así se rastrea). */
    private var sedeClaveMes by mutableStateOf(pe.saniape.app.data.staff.SedeActiva.filtro?.clave ?: "")
    private var mesJob: kotlinx.coroutines.Job? = null
    private var mesJobClave: String? = null

    private val necesitaServicioMes: Boolean get() = seleccionEspecialidades.isNotEmpty()

    private fun claveMes(mes: pe.saniape.app.data.staff.MesAgenda): String =
        mes.clave + (ctx.profesionalFijo?.let { ":$it" } ?: "") + sedeClaveMes +
            (if (necesitaServicioMes) ":srv" else "")

    /** Lo leído del mes visible (null = aún nada). */
    private val mesLeidoVisible: pe.saniape.app.data.staff.MesLeido?
        get() { versionCacheMes; return cacheMes.datos(claveMes(mesVisible)) }

    /** ¿El conteo del mes visible se cortó en el tope? (se muestra "conteo parcial"). */
    val mesParcial: Boolean get() = mesLeidoVisible?.llegoAlTope == true

    /**
     * Conteo por día del mes visible, con los MISMOS filtros que la agenda.
     * derivedStateOf: se recalcula solo si cambia algo que lee (mes, sede,
     * caché, filtros), no en cada recomposición de la agenda.
     */
    private val conteosMesDerivado = androidx.compose.runtime.derivedStateOf {
        val filas = mesLeidoVisible?.filas ?: return@derivedStateOf emptyMap()
        conteosConFiltros(filas)
    }
    val conteosMes: Map<String, pe.saniape.app.data.staff.ConteoDia> get() = conteosMesDerivado.value

    // ── Punto de «hay citas» en la tira de días (16/12/2026, como la web) ──
    /** Los meses que cubre la tira que se ve (1 o 2: puede cruzar de mes). */
    private var mesesTira by mutableStateOf<List<pe.saniape.app.data.staff.MesAgenda>>(emptyList())
    private val trabajosTira = HashMap<String, kotlinx.coroutines.Job>()

    /** Conteo por día de los meses de la tira, con los MISMOS filtros que la agenda. */
    private val conteosTiraDerivado = androidx.compose.runtime.derivedStateOf {
        versionCacheMes
        val filas = mesesTira.flatMap { cacheMes.datos(claveMes(it))?.filas.orEmpty() }
        if (filas.isEmpty()) emptyMap() else conteosConFiltros(filas)
    }
    val conteosTira: Map<String, pe.saniape.app.data.staff.ConteoDia> get() = conteosTiraDerivado.value

    /** La tira avisa qué días muestra; se leen sus meses si no están frescos. */
    fun asegurarMesesTira(desdeIso: String, hastaIso: String) {
        val meses = pe.saniape.app.data.staff.mesesEntre(desdeIso, hastaIso)
        if (meses != mesesTira) mesesTira = meses
        cargarMesesTira()
    }

    /**
     * Lee en segundo plano los meses de la tira. Nunca toca los avisos del
     * calendario (cargando/error): si falla, la tira se ve igual, sin puntos.
     * Si el calendario ya está leyendo ese mes, se espera a lo suyo.
     */
    private fun cargarMesesTira() {
        for (mes in mesesTira) {
            val clave = claveMes(mes)
            if (cacheMes.fresco(clave) || cacheMes.enCurso(clave)) continue
            if (trabajosTira[clave]?.isActive == true) continue
            val turno = cacheMes.empezar(clave)
            val conServicio = necesitaServicioMes
            trabajosTira[clave] = viewModelScope.launch {
                val r = runCatching { AgendaRepo.filasDelMes(mes, ctx.profesionalFijo, conServicio) }
                val activo = kotlinx.coroutines.currentCoroutineContext().isActive
                cacheMes.terminar(clave, turno, if (activo) r.getOrNull() else null)
                versionCacheMes++
                trabajosTira.remove(clave)
            }
        }
    }

    /** Los filtros de la agenda (tipo, profesional, especialidad, estado) sobre filas del mes. */
    private fun conteosConFiltros(
        filas: List<pe.saniape.app.data.staff.FilaCitaMes>,
    ): Map<String, pe.saniape.app.data.staff.ConteoDia> {
        val sel = seleccionEspecialidades
        val ofrecidos = especialidades.map { it.id }.toSet()
        val tipo = filtroTipo
        val ter = filtroTerapeuta
        val esps = espsPorTerapeuta
        return pe.saniape.app.data.staff.conteosPorDia(filas, filtroEstado) { f ->
            (tipo == null || f.tipo == tipo) &&
                (ter == null || f.terapeutaId == ter) &&
                (sel.isEmpty() || pe.saniape.app.data.staff.pasaFiltroEspecialidad(
                    pe.saniape.app.data.staff.opcionDeEspecialidad(
                        pe.saniape.app.data.staff.especialidadIdDeCita(
                            f.especialidadId, f.especialidadServicioId, f.terapeutaId?.let { esps[it] },
                        ),
                        ofrecidos,
                    ),
                    sel,
                ))
        }
    }

    fun alternarCalendario() {
        if (calendarioAbierto) cerrarCalendario()
        else { calendarioAbierto = true; cargarMes(mesVisible) }
    }

    /** Al cerrar, el encabezado vuelve al mes del día que se está mirando. */
    fun cerrarCalendario() {
        calendarioAbierto = false
        pe.saniape.app.data.staff.MesAgenda.de(fechaSel)?.let { irAMes(it) }
    }

    /** ◀ / ▶: cambia de mes y abre el calendario. */
    fun mesAnterior() { calendarioAbierto = true; irAMes(mesVisible.anterior()) }
    fun mesSiguiente() { calendarioAbierto = true; irAMes(mesVisible.siguiente()) }

    private fun irAMes(mes: pe.saniape.app.data.staff.MesAgenda) {
        if (mes != mesVisible) { mesVisible = mes; errorMes = false }
        if (calendarioAbierto) cargarMes(mes)
    }

    /** Tocar un día del calendario: la tira y la línea de tiempo saltan ahí. */
    fun elegirDiaDelCalendario(iso: String) {
        calendarioAbierto = false
        seleccionarDia(iso)
    }

    /** "Hoy": vuelve al día de hoy (en la zona de la sede) y a su mes. */
    fun irAHoy() {
        calendarioAbierto = false
        seleccionarDia(hoy)
    }

    /**
     * Lee (en segundo plano) las filas del mes si no están frescas en caché.
     *  - Fresco: no se pide nada, y un pedido de OTRO mes en curso se cancela
     *    (si no, al terminar pisaría los indicadores del mes que se mira).
     *  - El MISMO mes ya en curso: no se cancela ni se repite.
     *  - Cada pedido lleva su turno: uno viejo nunca escribe sobre el nuevo, y
     *    los indicadores solo se tocan si su clave es la del mes que se mira.
     * Si falla, la grilla se ve igual, sin números (nunca bloquea la agenda).
     */
    private fun cargarMes(mes: pe.saniape.app.data.staff.MesAgenda) {
        val clave = claveMes(mes)
        if (cacheMes.fresco(clave)) {
            if (mesJobClave != clave) { mesJob?.cancel(); mesJob = null; mesJobClave = null }
            cargandoMes = false; errorMes = false
            return
        }
        if (mesJobClave == clave && mesJob?.isActive == true) return
        mesJob?.cancel()
        val turno = cacheMes.empezar(clave)
        val conServicio = necesitaServicioMes
        mesJobClave = clave
        cargandoMes = true; errorMes = false
        mesJob = viewModelScope.launch {
            val r = runCatching { AgendaRepo.filasDelMes(mes, ctx.profesionalFijo, conServicio) }
            val activo = kotlinx.coroutines.currentCoroutineContext().isActive
            val fresco = cacheMes.terminar(clave, turno, if (activo) r.getOrNull() else null)
            versionCacheMes++
            // Cancelado (se cambió de mes): el pedido nuevo maneja los indicadores.
            if (!activo || mesJobClave != clave) return@launch
            mesJobClave = null
            cargandoMes = false
            if (claveMes(mesVisible) != clave) return@launch
            errorMes = r.isFailure
            // Cambió una cita del mes MIENTRAS se leía: lo leído puede ser viejo.
            if (r.isSuccess && !fresco && calendarioAbierto) cargarMes(mesVisible)
        }
    }

    /** Meses a vencer acumulados durante el debounce (null = todos). */
    private var mesesPorVencer: Set<String>? = emptySet()
    private var vencerJob: kotlinx.coroutines.Job? = null

    /**
     * Las citas de [meses] cambiaron ("AAAA-MM"; null = no se sabe cuáles).
     * Con debounce de 1,5 s: una ráfaga de Realtime (completar toca cita, sesión,
     * pago…) vence y relee el mes UNA vez, no una por evento.
     */
    private fun vencerMeses(meses: Set<String>?) {
        mesesPorVencer = pe.saniape.app.data.staff.unirMeses(mesesPorVencer, meses)
        vencerJob?.cancel()
        vencerJob = viewModelScope.launch {
            kotlinx.coroutines.delay(1_500)
            cacheMes.vencer(mesesPorVencer)
            mesesPorVencer = emptySet()
            if (calendarioAbierto) cargarMes(mesVisible)
            cargarMesesTira()
        }
    }

    /** "Reintentar" del calendario tras un fallo de lectura. */
    fun reintentarMes() = cargarMes(mesVisible)

    /** Cambió la sede o el filtro de especialidad (otra clave): pide ese mes si hace falta. */
    private fun asegurarMes() { if (calendarioAbierto) cargarMes(mesVisible); cargarMesesTira() }

    /**
     * Fecha de la cita recién agendada cuando NO es el día que se está mirando:
     * la agenda muestra "✓ Agendada para … · Ver día". null = nada que ofrecer.
     */
    var citaAgendadaEn by mutableStateOf<String?>(null); private set

    /** El formulario guardó una cita para [fecha]: si es otro día, ofrecer ir a verlo. */
    fun citaGuardadaEn(fecha: String) {
        citaAgendadaEn = if (verHistorial || fecha == fechaSel) null else fecha
    }
    fun cerrarAvisoCitaAgendada() { citaAgendadaEn = null }

    /** Alterna la vista lista (historial/todas) vs el día seleccionado. */
    fun alternarHistorial() {
        verHistorial = !verHistorial
        pagina = 0
        if (verHistorial) cargarLista() else cargarDia(fechaSel)
    }

    fun paginaSiguiente() { if (hayMasPaginas) { pagina++; cargarLista() } }
    fun paginaAnterior() { if (pagina > 0) { pagina--; cargarLista() } }

    fun limpiarMensaje() { mensaje = null }

    /**
     * El día cuya lista ya llegó (null = ninguno, o se cambió de día y aún no llega).
     * Con esto la agenda sabe cuándo una cita pedida (aviso, Inicio) de verdad NO
     * está en el día, y no solo que todavía no cargó.
     */
    var diaCargado by mutableStateOf<String?>(null); private set

    private fun cargarDia(fecha: String) {
        viewModelScope.launch {
            // Spinner completo solo si aún no hay nada; si ya hay citas (cambio de día),
            // mantenemos la lista visible y mostramos "Actualizando…" (no parpadea a spinner).
            if (citas.isEmpty()) cargando = true else recargando = true
            coroutineScope {
                // Las llegadas de hoy van EN PARALELO con la agenda (sin cascada).
                val lleg = async { recargarLlegadas() }
                val lista = runCatching { AgendaRepo.citasDelDia(fecha, ctx.profesionalFijo) }.getOrDefault(emptyList())
                // Una carga vieja que llega tarde no pisa el día elegido: al abrir por
                // un aviso, la carga de hoy (init) y la del día del aviso corren a la
                // vez, y si la de hoy terminaba última la agenda mostraba hoy.
                if (fecha == fechaSel && !verHistorial) {
                    ponerCitas(lista)
                    diaCargado = fecha
                }
                lleg.await()
            }
            cargando = false; recargando = false
        }
    }

    private fun cargarLista() {
        viewModelScope.launch {
            if (citas.isEmpty()) cargando = true else recargando = true
            val r = runCatching {
                AgendaRepo.citasPaginadas(verHistorial, pagina, ctx.profesionalFijo, hoy)
            }.getOrDefault(emptyList())
            ponerCitas(r)
            hayMasPaginas = r.size >= AgendaRepo.PAGE_SIZE
            cargando = false; recargando = false
        }
    }

    private fun cargarAuxiliares() {
        viewModelScope.launch {
            // Independientes → en paralelo (antes: especialidades → terapeutas → banners en serie).
            coroutineScope {
                val espD = async { runCatching { AgendaRepo.especialidades() }.getOrDefault(emptyList()) }
                val terD = async {
                    // En una clínica mixta hacen falta también para decidir qué
                    // cita es dental, aunque quien mira no filtre por profesional.
                    if (puedeFiltrarPorPersonal || clinicaMixtaDental ||
                        (ctx.modulosClinicos.mapaMedico.activo && !ctx.modulosClinicos.mapaMedico.solo))
                        runCatching { AgendaRepo.terapeutasActivos() }.getOrDefault(emptyList())
                    else null
                }
                val banD = async { recargarBanners() }
                especialidades = espD.await()
                terD.await()?.let { ts ->
                    espsPorTerapeuta = ts.associate { it.id to it.especialidadIds }
                    if (puedeFiltrarPorPersonal) terapeutas = ts
                }
                // El rubro de cada cita sale de las especialidades: si las citas
                // llegaron antes, la evolución de la atención directa se pide ahora.
                cargarEvoluciones(citas)
                banD.await()
            }
        }
    }

    private suspend fun recargarBanners() {
        banners = runCatching {
            AgendaBanners.cargar(hoy, mananaIso(hoy), ctx.miTerapeutaId, ctx.esGestor)
        }.getOrNull()
        if (ctx.puede("agendar")) {
            // Sin red se conserva lo que había (no parpadea a vacío).
            pe.saniape.app.data.staff.SinProximaRepo.cargar(hoy, pe.saniape.app.data.staff.SedeActiva.filtro)
                ?.let { sinProxima = it }
        }
    }

    /** «Quitar» del panel Sin próxima cita: sale al toque; si el servidor falla, se avisa y vuelve. */
    fun quitarSinProxima(item: pe.saniape.app.data.staff.ItemSinProxima) {
        val antes = sinProxima ?: return
        sinProxima = antes.copy(items = antes.items.filter { it.refId != item.refId }, total = (antes.total - 1).coerceAtLeast(0))
        viewModelScope.launch {
            if (pe.saniape.app.data.staff.SinProximaRepo.quitar(item)) {
                pe.saniape.app.ui.Toaster.exito(if (item.esCancelada) "Quitado de la lista" else "Quitado hasta su próxima atención")
            } else {
                sinProxima = antes
                pe.saniape.app.ui.Toaster.error("No se pudo quitar. Intenta de nuevo.")
            }
        }
    }

    /** Recarga las citas según el modo actual (lista paginada vs día). */
    private suspend fun recargarCitas() {
        // Tras una acción sobre una cita del día mirado: su mes cambió (si Realtime
        // no conecta, esto mantiene el calendario al día igual).
        vencerMeses(pe.saniape.app.data.staff.MesAgenda.de(fechaSel)?.let { setOf(it.clave) })
        recargarLlegadas()
        ponerCitas(runCatching {
            if (verHistorial) AgendaRepo.citasPaginadas(verHistorial, pagina, ctx.profesionalFijo, hoy)
            else AgendaRepo.citasDelDia(fechaSel, ctx.profesionalFijo)
        }.getOrDefault(citas))
    }

    // ── 📝 Receta / indicaciones de las citas atendidas ──
    /**
     * ¿La cita (atendida) puede llevar receta / indicaciones? Módulo de recetas +
     * permiso 'sesiones' + especialidad de la cita en el mapa de recetas (DALU:
     * todas). Una clínica sin el módulo (RENOVA) nunca ve nada.
     */
    fun recetaAplica(cita: CitaStaff, terapeutaId: String? = null): Boolean =
        verHc && cita.pacienteId != null && pe.saniape.app.data.staff.recetaAplicaAtencion(
            ctx.modulosClinicos, ctx.puede("sesiones"),
            especialidadCitaId = cita.especialidadId,
            especialidadServicioId = cita.especialidadServicioId,
            especialidadesProfesional = (terapeutaId ?: cita.terapeutaId)?.let { espsPorTerapeuta[it] },
            especialidadesDeQuienMira = ctx.miTerapeutaId?.let { espsPorTerapeuta[it] },
        )

    /** Prellenado de la receta de esta cita (quien atendió, su diagnóstico si se escribió). */
    fun prefillReceta(cita: CitaStaff, terapeutaId: String? = null, diagnostico: String? = null) =
        pe.saniape.app.data.staff.prefillRecetaDeCita(cita, terapeutaId, diagnostico, flujoDe(cita).nombreTipo(cita.tipo))

    /** Receta ya vinculada a cada cita completada del día (por cita o por su sesión). */
    var recetasPorCita by mutableStateOf<Map<String, pe.saniape.app.data.staff.RecetaVinculada>>(emptyMap()); private set
    private var recetasJob: kotlinx.coroutines.Job? = null
    /** Citas (ids) de la última lectura buena: la recarga en vivo de la agenda no repite la consulta. */
    private var recetasLeidasDe: Set<String>? = null

    /**
     * El indicador "💊 Receta N°…" / "📋 Indicaciones N°…" de las citas completadas: UNA lectura por
     * lista (por paciente, con índice), en segundo plano y solo con el módulo de
     * recetas encendido. Un fallo deja lo que había (sin indicador): nunca bloquea.
     */
    fun cargarRecetasVinculadas(lista: List<CitaStaff> = citas, forzar: Boolean = false) {
        val completadas = lista.filter { it.estado == "Completada" && recetaAplica(it) }
        val ids = completadas.map { it.id }.toSet()
        // Mismas citas completadas que la última lectura (recarga en vivo, cobro…): nada que leer.
        if (!forzar && ids == recetasLeidasDe) return
        recetasJob?.cancel()
        if (completadas.isEmpty()) { recetasPorCita = emptyMap(); recetasLeidasDe = ids; return }
        recetasJob = viewModelScope.launch {
            val r = pe.saniape.app.data.staff.RecetaAtencionRepo.vinculadasDe(
                completadas.mapNotNull { it.pacienteId },
                citaIds = completadas.map { it.id },
                sesionIds = completadas.mapNotNull { it.sesionId },
            ) ?: return@launch
            recetasPorCita = completadas.mapNotNull { c ->
                // La dada desde la agenda lleva su cita_id; la de la ficha, su sesion_id.
                pe.saniape.app.data.staff.recetaDeAtencion(r, c.id, c.sesionId)?.let { c.id to it }
            }.toMap()
            recetasLeidasDe = ids
        }
    }

    /**
     * "¿Ya pagó?" por cita (badge de la tarjeta), lo arma el servidor. UNA
     * petición por lista cargada (no por tarjeta). Vacío = no se muestra nada.
     */
    /**
     * La receta de ESTA cita antes de abrir la emisión: si el indicador ya la
     * leyó, de ahí; si no (recién completada, lectura en curso o fallida), se
     * pregunta solo por ella. Así "📝 Dar…" nunca emite una segunda sin el aviso.
     * null también si no se pudo leer (se abre igual: el servidor no lo impide).
     */
    suspend fun recetaVinculadaDe(cita: CitaStaff): pe.saniape.app.data.staff.RecetaVinculada? {
        if (recetasLeidasDe?.contains(cita.id) == true) return recetasPorCita[cita.id]
        val pac = cita.pacienteId ?: return null
        val sesion = cita.sesionId ?: AgendaRepo.sesionDeCita(cita.id)?.first
        val r = pe.saniape.app.data.staff.RecetaAtencionRepo.vinculadasDe(
            listOf(pac), citaIds = listOf(cita.id), sesionIds = listOfNotNull(sesion),
        ) ?: return null
        return pe.saniape.app.data.staff.recetaDeAtencion(r, cita.id, sesion)
    }

    var estadosPago by mutableStateOf<Map<String, pe.saniape.app.data.staff.EstadoPagoCita>>(emptyMap()); private set
    private var estadosPagoJob: kotlinx.coroutines.Job? = null

    /** 🦷 ¿El 💰 de esta cita cobra la visita entera (consulta + servicios de la atención puntual)? */
    fun cobraVisita(cita: CitaStaff): Boolean =
        pe.saniape.app.data.staff.cobraVisitaEntera(esDental(cita), cita.estado, cita.tipo, estadosPago[cita.id])

    /** Lo que se PINTA del pago: en la visita dental con servicios por cobrar, todo junto (como la web). */
    fun estadoPagoVisible(cita: CitaStaff): pe.saniape.app.data.staff.EstadoPagoCita? =
        if (cobraVisita(cita)) pe.saniape.app.data.staff.conServiciosVisita(estadosPago[cita.id]) { pe.saniape.app.data.staff.dineroActivo(it) }
        else estadosPago[cita.id]

    /**
     * ÚNICO lugar donde cambia la lista de citas: la pone y pide, en segundo
     * plano, el estado de pago de las visibles (sin canceladas). Se repite en cada
     * recarga (cambio de día, realtime, tras cobrar/completar). Mientras llega se
     * conserva lo ya sabido de esas mismas citas (sin parpadeo); un fallo deja el
     * mapa vacío (sin badge, la tarjeta de siempre): nunca bloquea la agenda.
     */
    private fun ponerCitas(nuevas: List<CitaStaff>) {
        citas = nuevas
        // Sala de espera: lo optimista que la lista ya trae (o lo confirmado viejo) sobra.
        podarSala()
        val ids = nuevas.filter { it.estado != "Cancelada" }.map { it.id }
        estadosPagoJob?.cancel()
        if (ids.isEmpty()) { estadosPago = emptyMap(); return }
        // Las de otro día no aplican: se descartan ya, sin esperar la respuesta.
        estadosPago = estadosPago.filterKeys { it in ids }
        estadosPagoJob = viewModelScope.launch {
            val r = pe.saniape.app.data.staff.CobroRepo.estadosPago(ids)
            estadosPago = r
        }
        cargarMediosPago(nuevas)
        cargarRecetasVinculadas(nuevas)
        cargarEvoluciones(nuevas)
        cargarPlanesYFirmas(nuevas)
    }

    /**
     * 🧾 El plan de la doctora ligado a cada cita y ✍ el consentimiento que le falta
     * firmar al paciente según su servicio (12/12/2026, como la agenda web). Dos
     * lecturas en segundo plano por lista cargada; un fallo deja los mapas vacíos
     * (la tarjeta de siempre): nunca bloquean la agenda.
     */
    var planesPorCita by mutableStateOf<Map<String, pe.saniape.app.data.staff.ResumenPlanCita>>(emptyMap()); private set
    var faltaFirmarPorCita by mutableStateOf<Map<String, List<pe.saniape.app.data.staff.ConsentimientoPendiente>>>(emptyMap()); private set
    private var planesJob: kotlinx.coroutines.Job? = null

    /**
     * 🗺 «Armar el plan» dentro de «Completar evaluación»: cita de ESTÉTICA, con el
     * plan de presupuestos y permiso para armarlos (como `careta` de /citas web).
     */
    fun ofrecePlanEnEvaluacion(cita: CitaStaff): Boolean =
        cita.pacienteId != null && ctx.can("presupuestos") &&
            pe.saniape.app.data.staff.puedeArmarPresupuesto { ctx.puede(it) } &&
            pe.saniape.app.data.staff.citaEsEstetica(ctx.mapaEstetica, cita.especialidadId, cita.especialidadServicioId,
                cita.terapeutaId?.let { espsPorTerapeuta[it] })

    private fun cargarPlanesYFirmas(nuevas: List<CitaStaff>) {
        planesJob?.cancel()
        val vivas = nuevas.filter { it.estado != "Cancelada" }.map { it.id }
        planesPorCita = planesPorCita.filterKeys { it in vivas }
        faltaFirmarPorCita = faltaFirmarPorCita.filterKeys { it in vivas }
        if (vivas.isEmpty()) return
        val vePlanes = ctx.can("presupuestos") && pe.saniape.app.data.staff.puedeVerPresupuestos { ctx.puede(it) }
        val porAtender = nuevas.filter { it.estado == "Pendiente" || it.estado == "Confirmada" }.map { it.id }
        planesJob = viewModelScope.launch {
            if (vePlanes) {
                val (porCita, vendidos) = pe.saniape.app.data.staff.PresupuestosRepo.deCitas(vivas)
                planesPorCita = porCita.mapNotNull { (citaId, planes) ->
                    pe.saniape.app.data.staff.resumenPlanDeCita(planes, vendidos)?.let { citaId to it }
                }.toMap()
            }
            faltaFirmarPorCita = if (porAtender.isEmpty()) emptyMap()
                else pe.saniape.app.data.staff.CitaExtrasRepo.consentimientosQueFaltan(porAtender)
        }
    }

    /**
     * Con qué medios se pagó cada cita COBRADA ("Efectivo + Yape"), como la
     * moneda de /citas web. Solo para quien ve la caja (permiso 'pagos'): al
     * resto no se le pide ni se le muestra. UNA lectura por lista cargada, en
     * paralelo con el estado de pago; un fallo deja el mapa vacío ("Pagado" a secas).
     */
    var mediosPago by mutableStateOf<Map<String, String>>(emptyMap()); private set
    private var mediosPagoJob: kotlinx.coroutines.Job? = null

    private fun cargarMediosPago(nuevas: List<CitaStaff>) {
        mediosPagoJob?.cancel()
        val pagadas = if (ctx.puede("pagos")) nuevas.filter { it.pagadaAt != null && it.estado != "Cancelada" }.map { it.id } else emptyList()
        if (pagadas.isEmpty()) { mediosPago = emptyMap(); return }
        mediosPago = mediosPago.filterKeys { it in pagadas }
        mediosPagoJob = viewModelScope.launch {
            mediosPago = pe.saniape.app.data.staff.CobroRepo.metodosPagoDeCitas(pagadas)
        }
    }

    /** ¿Ofrecer "Anular cobro" en esta cita? (Admin + pagos + cobro con varios medios). */
    fun puedeAnularCobro(cita: CitaStaff): Boolean = pe.saniape.app.data.staff.puedeAnularCobro(
        ctx.rol, ctx.puede("pagos"), cita.tipo, cita.costo, cita.estado, cita.pagadaAt, cita.abonado,
    )

    /**
     * Anula el cobro dividido de la cita (solo Admin; el servidor lo valida igual):
     * borra todas sus partes de caja y la cita vuelve a "por cobrar". La atención
     * no se toca. Tras el sí del servidor se recarga la agenda (pagada_at = null).
     */
    /**
     * "💲 Poner precio" a una cita sin costo (gemelo de `confirmarAjuste` de
     * /citas cuando la cita no tiene precio). Al guardar se recarga y aparece el 💰.
     */
    fun ponerPrecio(cita: CitaStaff, monto: Double, onFin: (Boolean) -> Unit = {}) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val error = pe.saniape.app.ui.conIndicador { pe.saniape.app.data.staff.CobroRepo.ponerPrecio(cita.id, monto) }
            if (error == null) {
                pe.saniape.app.ui.Toaster.exito(
                    "Precio guardado: ${pe.saniape.app.ui.clinica.agenda.modales.textoSoles(monto, pe.saniape.app.data.staff.monedaDeFila(cita.sedeId))}. Ya puedes cobrarla con 💰",
                )
                recargarCitas()
            } else {
                pe.saniape.app.ui.Toaster.error(error)
            }
            accionando = false
            onFin(error == null)
        }
    }

    /**
     * 💰 del saldo del PAQUETE en una sesión ya atendida (gemelo de /citas web): un
     * ABONO al tratamiento, el mismo «Registrar pago» de la ficha (POST
     * /api/staff/pago/registrar sin ligarlo a la sesión). El tope (lo que se debe)
     * lo valida el diálogo con [pe.saniape.app.data.staff.montoAbonoPaquete].
     */
    fun abonarPaquete(cita: CitaStaff, monto: Double, metodo: String, onFin: (Boolean) -> Unit = {}) {
        val tId = cita.tratamientoId ?: return
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val r = pe.saniape.app.ui.conIndicador {
                pe.saniape.app.data.staff.PacientesRepo.registrarPagoDetalle(tId, monto, metodo, "Pago del paquete desde la agenda")
            }
            if (r.registrada) {
                pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(cita.pacienteId, metodo)
                if (!r.encolada) pe.saniape.app.ui.Toaster.exito(
                    "${pe.saniape.app.ui.clinica.agenda.modales.textoSoles(monto, pe.saniape.app.data.staff.monedaDeFila(cita.sedeId))} abonados al paquete",
                )
                // El badge "¿ya pagó?" de esa cita cambia.
                recargarCitas()
            } else {
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo registrar el pago")
            }
            accionando = false
            onFin(r.registrada)
        }
    }

    /**
     * ➡ Pasa el cobro «normal» de la cita a un tratamiento (14/12, gemelo de /citas
     * web): lo pagado queda como abono; la caja no cambia. La regla vive en la base.
     */
    fun pasarCobroATratamiento(cita: CitaStaff, tratamientoId: String, nombre: String?, onFin: (Boolean) -> Unit = {}) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val r = pe.saniape.app.ui.conIndicador {
                pe.saniape.app.data.staff.CobroATratamientoRepo.pasar(
                    cita.id, tratamientoId, nombre, pe.saniape.app.data.staff.monedaDeFila(cita.sedeId))
            }
            if (r.ok) {
                pe.saniape.app.ui.Toaster.exito(r.mensaje)
                recargarCitas()
                recargarBanners()
            } else {
                pe.saniape.app.ui.Toaster.error(r.mensaje)
            }
            accionando = false
            onFin(r.ok)
        }
    }

    fun anularCobro(cita: CitaStaff, onFin: (Boolean) -> Unit = {}) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val error = pe.saniape.app.ui.conIndicador { pe.saniape.app.data.staff.CobroRepo.anularCobro(cita.id) }
            if (error == null) {
                pe.saniape.app.ui.Toaster.exito("Cobro revertido: la cita quedó por cobrar")
                mediosPago = mediosPago - cita.id
                recargarCitas()
                recargarBanners()
            } else {
                pe.saniape.app.ui.Toaster.error(error)
            }
            accionando = false
            onFin(error == null)
        }
    }

    /**
     * Completar pendiente de elegir QUIÉN ATENDIÓ: el servidor lo rechazó con
     * SIN_PROFESIONAL (la cita no tiene profesional y quien completa no es uno).
     * La pantalla muestra el selector y reintenta con [completarConProfesional].
     */
    data class PedidoProfesional(
        val cita: CitaStaff,
        val observaciones: String?, val diagnostico: String?, val derivarEspId: String?,
        val piezas: List<String>?, val congelarOdontograma: Boolean,
        /** Fisio (M5): la evaluación estructurada llenada, para no perderla en el reintento. */
        val evaluacionFisio: pe.saniape.app.data.staff.BorradorEvaluacionFisio? = null,
        /** Fotos de la sesión pendientes de subir: el reintento con profesional no las pierde. */
        val alCompletarSesion: ((ok: Boolean, encolada: Boolean) -> Unit)? = null,
        /** El plan tras completar: el reintento lo ofrece (o no) igual que el primer intento. */
        val ofrecerPlan: Boolean = true,
        val evaluada: Boolean = false,
    )
    var pedirProfesional by mutableStateOf<PedidoProfesional?>(null); private set

    fun cerrarPedidoProfesional() {
        // Cerrar sin elegir = la cita no se completó: las fotos no se guardan (se avisa).
        pedirProfesional?.alCompletarSesion?.invoke(false, false)
        pedirProfesional = null
    }

    /**
     * Tras completar una EVALUACIÓN: ofrecer crear el tratamiento sin salir de la
     * agenda (gemelo de /citas web: `abrirTratamientoDeCita` tras completar la
     * evaluación). Solo a quien gestiona tratamientos ('sesiones'), como la web.
     */
    data class OfertaTratamiento(val cita: CitaStaff, val diagnostico: String?)
    var ofrecerTratamiento by mutableStateOf<OfertaTratamiento?>(null); private set
    fun cerrarOfertaTratamiento() { ofrecerTratamiento = null }

    /**
     * Tras cerrar CUALQUIER atención (sesión de paquete o suelta, control,
     * atención directa): «📅 Agendar próxima» de UN toque con la propuesta de la
     * regla única de la web (GET /api/staff/cita/proxima · lib/proxima-cita):
     * intervalo del paciente → servicio → tipo; misma hora y profesional si
     * están libres. El servidor no la ofrece si ya tiene la siguiente, si el
     * plan terminó o sin permiso. Antes: solo sesiones de paquete y +7 / +intervalo.
     */
    data class OfertaSiguiente(val cita: CitaStaff, val propuesta: pe.saniape.app.data.staff.PropuestaProxima)
    var ofrecerSiguiente by mutableStateOf<OfertaSiguiente?>(null); private set
    fun cerrarOfertaSiguiente() { ofrecerSiguiente = null }
    var agendandoProxima by mutableStateOf(false); private set

    /** Pide la propuesta para la atención recién cerrada (sin bloquear nada: es solo un ofrecimiento). */
    fun ofrecerProximaDe(cita: CitaStaff): kotlinx.coroutines.Job = viewModelScope.launch {
        val r = pe.saniape.app.data.staff.ProximaCitaRepo.proponer(citaId = cita.id) ?: return@launch
        val propuesta = r.propuesta?.takeIf { r.puedeAgendar }
        if (propuesta != null) { ofrecerSiguiente = OfertaSiguiente(cita, propuesta); return@launch }
        // Estética: el tratamiento terminó (una toxina se hace de una vez) y el servidor no
        // propone nada → «📅 ¿Agendar su control?» (gemelo web). Solo con permiso de agendar.
        if (r.propuesta == null && pe.saniape.app.data.staff.ofreceControlTrasCierre(r.motivo) && ctx.puede("agendar") &&
            pe.saniape.app.data.staff.citaEsEstetica(ctx.mapaEstetica, cita.especialidadId, cita.especialidadServicioId,
                cita.terapeutaId?.let { espsPorTerapeuta[it] })
        ) ofrecerControl = cita
    }

    /**
     * La próxima para una cita cerrada FUERA del modal de cierre (guardada «ya ocurrió» /
     * «✓ Se atendió ahora»), por id: gemelo de `ofrecerSiguientePorId` de la web.
     */
    fun ofrecerProximaPorId(citaId: String) {
        viewModelScope.launch {
            val cita = runCatching { AgendaRepo.citaPorId(citaId) }.getOrNull() ?: return@launch
            ofrecerProximaDe(cita.copy(estado = "Completada"))
        }
    }

    /** La atención de estética recién cerrada cuyo tratamiento terminó: se ofrece agendar el control. */
    var ofrecerControl by mutableStateOf<CitaStaff?>(null); private set
    fun cerrarOfertaControl() { ofrecerControl = null }

    /** El toque del chip: agenda la propuesta tal cual (/api/staff/cita/crear). */
    fun agendarProxima(os: OfertaSiguiente, alFallar: (String) -> Unit) {
        if (agendandoProxima) return
        agendandoProxima = true
        viewModelScope.launch {
            val (ok, aviso) = pe.saniape.app.data.staff.ProximaCitaRepo.agendar(os.propuesta)
            agendandoProxima = false
            if (ok) {
                ofrecerSiguiente = null
                pe.saniape.app.ui.Toaster.exito("Próxima cita agendada: ${os.propuesta.etiqueta}")
                aviso?.let { pe.saniape.app.ui.Toaster.error(it) }
                recargarCitas()
                recargarBanners()
            } else alFallar(aviso ?: "No se pudo agendar")
        }
    }

    /**
     * «🔁 Repetir»: la fecha y la hora de la regla única (antes +7 días fijos).
     * null = sin respuesta: quien llama usa su respaldo de siempre.
     */
    suspend fun propuestaParaRepetir(cita: CitaStaff): pe.saniape.app.data.staff.PropuestaProxima? =
        pe.saniape.app.data.staff.ProximaCitaRepo.proponer(citaId = cita.id, modo = "repetir")?.propuesta

    /**
     * Nutrición: tras completar un control, "⚖️ Registrar medidas" (gemelo de
     * `ofrecerMedidasNutri` de /citas). Es un AVISO que no bloquea ni encadena:
     * "📅 Agendar siguiente" sale igual que siempre, a la vez. Aceptar abre la
     * ficha en ⚖️ Medidas con el formulario vinculado a esta cita.
     */
    var ofrecerMedidas by mutableStateOf<CitaStaff?>(null); private set
    fun cerrarOfertaMedidas() { ofrecerMedidas = null }

    /**
     * 🦶 Podología: tras completar con diagnóstico de pie diabético (o diabetes /
     * pie de riesgo), "🦶 Evaluar el pie" (gemelo de `ofrecerEvaluacionPie` de
     * /citas). AVISO que no bloquea; va después de "⚖️ Registrar medidas".
     */
    var ofrecerPie by mutableStateOf<CitaStaff?>(null); private set
    /** Qué dice la barra: tamizaje, evaluación o seguimiento (27/11/2026: toda atención de podología). */
    var ofertaPie by mutableStateOf(pe.saniape.app.data.staff.OfertaPie.Evaluacion); private set
    fun cerrarOfertaPie() { ofrecerPie = null }

    /**
     * 📝 "Dejar indicaciones" tras completar (gemelo de `ofrecerIndicaciones` de
     * /citas): solo si el SERVICIO de la cita sugiere una plantilla base (el
     * catálogo del servidor decide; la app no adivina por palabras). AVISO que no
     * bloquea; convive con "📅 Agendar siguiente" (sale después de ese diálogo).
     */
    data class OfertaIndicaciones(
        val cita: CitaStaff,
        val plantilla: pe.saniape.app.data.staff.PlantillaBaseIndicaciones,
        val especialidadId: String?,
        val servicio: String,
    )
    var ofrecerIndicaciones by mutableStateOf<OfertaIndicaciones?>(null); private set
    fun cerrarOfertaIndicaciones() { ofrecerIndicaciones = null }

    /**
     * Pregunta al catálogo si el servicio de la cita sugiere una plantilla. El
     * servicio: el del tratamiento o, sin tratamiento visible, el `procedimiento_id`
     * de la propia cita (como la web). Sin red / sin la ruta: no hay aviso.
     */
    private suspend fun ofertaIndicacionesDe(cita: CitaStaff): OfertaIndicaciones? {
        var servicio = cita.procedimiento?.trim()?.takeIf { it.isNotEmpty() }
        var espServicio = cita.especialidadServicioId
        if (servicio == null) {
            val (nombre, esp) = cita.procedimientoId?.let { pe.saniape.app.data.staff.IndicacionesRepo.servicioDeProcedimiento(it) }
                ?: return null
            servicio = nombre
            espServicio = espServicio ?: esp
        }
        val espId = cita.especialidadId ?: espServicio
        // Psiquiatría nunca (como la web): la especialidad puede conocerse recién aquí.
        if (pe.saniape.app.data.staff.esPsiquiatria(especialidades.find { it.id == espId }?.nombre)) return null
        val cat = pe.saniape.app.data.staff.IndicacionesRepo.catalogoParaAtencion(ctx.clinicaId, espId, servicio) ?: return null
        val sugerida = cat.plantillaSugerida ?: return null
        return OfertaIndicaciones(cita, sugerida, espId, servicio)
    }

    /**
     * 😁 "Registrar control" tras cerrar un control o la instalación de ortodoncia
     * (gemelo de `ofrecerControlOrtodoncia` de /citas). Va por el MISMO carril que
     * "📝 Dejar indicaciones" y, cuando sale, ocupa su lugar (un aviso de entrega a
     * la vez). No bloquea; convive con "📅 Agendar siguiente".
     */
    data class OfertaControlOrto(val cita: CitaStaff, val tipo: String)
    var ofrecerControlOrto by mutableStateOf<OfertaControlOrto?>(null); private set
    fun cerrarOfertaControlOrto() { ofrecerControlOrto = null }

    /**
     * La regla de la web: cita DENTAL cuyo servicio (o especialidad, por nombre) es
     * de ortodoncia y es un control o la instalación; y hace falta dónde guardarlo:
     * la cita tiene tratamiento o el paciente ya tiene plan (una lectura chica).
     */
    private suspend fun ofertaControlOrtoDe(cita: CitaStaff): OfertaControlOrto? {
        val pid = cita.pacienteId ?: return null
        val puede = ctx.puede("pacientes") || ctx.puede("sesiones")
        if (!puede || !esDental(cita)) return null
        var servicio = cita.procedimiento?.trim()?.takeIf { it.isNotEmpty() }
        var espServicio = cita.especialidadServicioId
        if (servicio == null) {
            cita.procedimientoId?.let { pe.saniape.app.data.staff.IndicacionesRepo.servicioDeProcedimiento(it) }?.let { (nombre, esp) ->
                servicio = nombre
                espServicio = espServicio ?: esp
            }
        }
        val espId = cita.especialidadId ?: espServicio
        val espOrto = espId != null && (espId in ctx.mapaOrtodoncia.ids ||
            pe.saniape.app.data.staff.esEspecialidadOrtodoncia(especialidades.find { it.id == espId }?.nombre))
        val tipo = pe.saniape.app.data.staff.tipoOrtoDeCita(servicio, cita.tipo, espOrto) ?: return null
        if (!pe.saniape.app.data.staff.ofreceRegistrarControl(tipo)) return null
        val tienePlan = if (cita.tratamientoId == null) pe.saniape.app.data.staff.OrtodonciaRepo.tienePlan(pid) else null
        return if (pe.saniape.app.data.staff.ofrecerControlOrtoTrasCompletar(pid, puede, true, tipo, cita.tratamientoId != null, tienePlan)) {
            OfertaControlOrto(cita, tipo)
        } else null
    }

    /** Cobro que no entró tras completar la sesión desde la agenda (para reintentar SOLO el cobro). */
    data class CobroFallidoAgenda(
        val cita: CitaStaff, val tratamientoId: String, val numero: Int,
        val monto: Double, val metodo: String, val motivo: String?,
    )
    var cobroFallido by mutableStateOf<CobroFallidoAgenda?>(null); private set
    var reintentandoCobro by mutableStateOf(false); private set
    fun cerrarCobroFallido() { cobroFallido = null }

    /**
     * Cobra la sesión recién completada desde la agenda (mismo endpoint que la
     * ficha: pago vinculado a la sesión + caja + recálculo). La sesión puede
     * haber nacido al completar: se lee del vínculo que deja la cita. Si la
     * completación quedó en la cola (sin señal), el pago entra también a la cola
     * como abono del tratamiento con la fecha en la nota (como "Nueva sesión").
     * Devuelve null si entró, o el motivo del fallo.
     */
    private suspend fun cobrarSesionDeCita(
        cita: CitaStaff, tratamientoId: String, monto: Double, metodo: String, encolada: Boolean,
    ): Pair<Int, String?> {
        if (encolada) {
            val ok = pe.saniape.app.data.staff.PacientesRepo.registrarPago(
                tratamientoId, monto, metodo, "Pago de la sesión del ${cita.fecha}")
            if (ok) pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(cita.pacienteId, metodo)
            return (cita.numeroSesion ?: 0) to (if (ok) null else "no se pudo guardar el pago")
        }
        val vinculo = AgendaRepo.sesionDeCita(cita.id)
            ?: return (cita.numeroSesion ?: 0) to "no se encontró la sesión de esta cita"
        // Sin fecha: el servidor la pone en el día de la SESIÓN si ya pasó y su caja sigue
        // abierta (caso real Centro OMER 29/11/2026: sesiones del sábado registradas el
        // domingo quedaban en la caja del domingo). Hoy, si es de hoy.
        val r = pe.saniape.app.data.staff.PacientesRepo.cobrarSesionDetalle(tratamientoId, vinculo.first, monto, metodo, null, fecha = null)
        val numero = vinculo.second ?: cita.numeroSesion ?: 0
        if (r.registrada) {
            pe.saniape.app.data.staff.MetodoPagoPreferido.recordar(cita.pacienteId, metodo)
            // Con la facturación SUNAT activa, el aviso trae «¿Boleta o factura?» del pago.
            if (!r.encolada) pe.saniape.app.ui.clinica.comprobante.ofrecerPagoSunat("Pago registrado ($metodo)", tratamientoId, monto, vinculo.first)
            return numero to null
        }
        return numero to (r.rechazo?.error ?: "no se pudo registrar")
    }

    /** Reintenta SOLO el cobro (la sesión ya quedó completada). */
    fun reintentarCobro() {
        val cf = cobroFallido ?: return
        if (reintentandoCobro) return
        viewModelScope.launch {
            reintentandoCobro = true
            val (_, motivo) = cobrarSesionDeCita(cf.cita, cf.tratamientoId, cf.monto, cf.metodo, encolada = false)
            reintentandoCobro = false
            cobroFallido = if (motivo == null) null else cf.copy(motivo = motivo)
            // Entró el pago: el badge "¿ya pagó?" de esa cita cambia.
            if (motivo == null) ponerCitas(citas)
        }
    }

    /**
     * "✗ No vino": registra la falta ("No asistió") en vez de cancelar. En una
     * Sesión la sesión queda "No asistió" (no se borra). [onFin] = ¿quedó registrado?
     */
    fun noAsistio(cita: CitaStaff, motivo: String?, onFin: (Boolean) -> Unit) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val r = AgendaRepo.noAsistio(cita.id, motivo)
            if (r.registrada) {
                if (!r.encolada) pe.saniape.app.ui.Toaster.exito("Falta registrada (No asistió)")
            } else pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo registrar la falta")
            recargarCitas()
            recargarBanners()
            accionando = false
            onFin(r.registrada)
        }
    }

    /** Reintenta el completar con el profesional elegido en el selector. */
    fun completarConProfesional(terapeutaId: String) {
        val p = pedirProfesional ?: return
        pedirProfesional = null
        ejecutar(
            AccionCita.Completar, p.cita, p.observaciones, p.diagnostico, p.derivarEspId,
            piezas = p.piezas, congelarOdontograma = p.congelarOdontograma, terapeutaId = terapeutaId,
            evaluacionFisio = p.evaluacionFisio,
            ofrecerPlan = p.ofrecerPlan, evaluada = p.evaluada,
            alCompletarSesion = p.alCompletarSesion,
        )
    }

    /** Acción genérica sobre una cita. Refresca citas + banners al terminar. */
    fun ejecutar(
        accion: AccionCita, cita: CitaStaff,
        observaciones: String? = null, diagnostico: String? = null, derivarEspId: String? = null,
        // Odontología (solo citas dentales; ver ModalCompletar).
        piezas: List<String>? = null, congelarOdontograma: Boolean = false,
        /** Quién atendió (solo si la cita no tiene profesional). */
        terapeutaId: String? = null,
        /** Fisioterapia (sesión): evolución (null = no tocar) y EVA (null = no es fisio). */
        mejorias: String? = null,
        eva: Pair<Int?, Int?>? = null,
        /** Fisioterapia (evaluación): lo llenado en "Evaluación estructurada" (null = nada). */
        evaluacionFisio: pe.saniape.app.data.staff.BorradorEvaluacionFisio? = null,
        /** Sesión: (monto, método) si el paciente pagó en el mismo cierre (null = no se cobra). */
        pago: Pair<Double, String>? = null,
        /**
         * Evaluación dental en UN paso (29/09/2026): el toast de éxito propio
         * ("Evaluación completada · …") en vez del genérico "Cita completada".
         */
        textoExito: String? = null,
        /**
         * false = no ofrecer el form de crear tratamiento al terminar. La
         * evaluación dental ya resolvió su tratamiento desde el presupuesto:
         * ofrecerlo aquí sería un segundo plan por lo mismo (como la web).
         */
        ofrecerPlan: Boolean = true,
        /**
         * true = la cita se cerró por la ventana "✓ Completar evaluación" (la que
         * evalúa según el flujo, [FlujoClinica.esCitaQueEvalua]). Solo entonces se
         * ofrece el plan ([FlujoClinica.ofrecePlanAlCompletar]); el cierre directo
         * (el control de nutrición) no lo ofrece, como la web.
         */
        evaluada: Boolean = false,
        /**
         * false = no ofrecer "📅 Agendar siguiente" al terminar la sesión. Con
         * "dejarle ejercicios de apoyo" se va a la ficha (pestaña 🏠) y ese
         * diálogo se abriría encima; como la web, ahí se omite.
         */
        ofrecerSiguienteSesion: Boolean = true,
        /**
         * true = en este cierre sale OTRA entrega al paciente (los ejercicios de
         * apoyo de fisio): el aviso "📝 Dejar indicaciones" se calla, como la web.
         */
        otraEntrega: Boolean = false,
        /**
         * Resultado para quien necesita saberlo (la revisión dental: solo se
         * cierra si quedó completada, y si no, avisa que el tratamiento ya se
         * creó; la sesión de fisio con "dejarle ejercicios": solo entonces se
         * abre la ficha). Se llama tras recargar la agenda.
         */
        alTerminar: ((Boolean) -> Unit)? = null,
        /**
         * Completar: resultado detallado (completó, quedó en la cola sin señal) para
         * las fotos de la sesión. Se llama SIEMPRE que se pasó (también si no se
         * completó), para que las fotos nunca se pierdan en silencio.
         */
        alCompletarSesion: ((ok: Boolean, encolada: Boolean) -> Unit)? = null,
    ) {
        if (accionando) {
            // Callado dejaba la revisión dental en "Guardando…" para siempre.
            if (alTerminar != null || alCompletarSesion != null) {
                pe.saniape.app.ui.Toaster.info("Espera a que termine la acción en curso")
                alTerminar?.invoke(false)
                alCompletarSesion?.invoke(false, false)
            }
            return
        }
        viewModelScope.launch {
            accionando = true; mensaje = null
            var completadaEncolada = false
            val ok = when (accion) {
                AccionCita.Confirmar -> AgendaRepo.confirmar(cita.id)
                AccionCita.Completar -> {
                    val r = AgendaRepo.completarDetalle(
                        cita.id, observaciones, diagnostico, derivarEspId,
                        piezas = piezas, congelarOdontograma = congelarOdontograma,
                        terapeutaId = terapeutaId,
                        mejorias = mejorias, eva = eva,
                    )
                    completadaEncolada = r.encolada
                    when {
                        r.registrada -> true
                        // Error de NEGOCIO, no de red: no se encola ni se reintenta solo.
                        // Falta quién atendió → se ofrece el selector en vez de un toast mudo.
                        r.codigo == "SIN_PROFESIONAL" -> {
                            pedirProfesional = PedidoProfesional(
                                cita, observaciones, diagnostico, derivarEspId, piezas, congelarOdontograma,
                                evaluacionFisio, alCompletarSesion,
                                ofrecerPlan = ofrecerPlan, evaluada = evaluada,
                            )
                            accionando = false
                            alTerminar?.invoke(false)
                            return@launch
                        }
                        else -> {
                            r.rechazo?.let { pe.saniape.app.ui.Toaster.error(it.error) }
                            // Sin rechazo = ni se pudo encolar: el toast genérico de abajo.
                            if (r.rechazo != null) {
                                recargarCitas(); accionando = false
                                alTerminar?.invoke(false)
                                alCompletarSesion?.invoke(false, false)
                                return@launch
                            }
                            false
                        }
                    }
                }
                AccionCita.Revertir -> AgendaRepo.revertir(cita.id)
                AccionCita.Cancelar -> AgendaRepo.cancelar(cita.id)
            }
            if (ok) {
                // Aprende lo escrito para sugerirlo luego (RPC registrar_chips con la
                // especialidad de la cita). En segundo plano: nunca demora ni hace fallar
                // el cierre. Sin señal (quedó en la cola) se descarta: no se encola.
                if (accion == AccionCita.Completar && !completadaEncolada) {
                    val espChips = especialidadDeCita(cita)
                    if (!diagnostico.isNullOrBlank()) {
                        pe.saniape.app.data.staff.DiagnosticosRepo.registrar(diagnostico, espChips, cita.pacienteNombre)
                    } else if (!observaciones.isNullOrBlank()) {
                        // Fuera de la evaluación, lo escrito sale del campo de técnicas
                        // ("Procedimientos realizados"): antes el cierre desde la agenda no
                        // las aprendía (solo la ficha y Sesiones).
                        pe.saniape.app.data.staff.TecnicasRepo.registrar(observaciones, espChips, cita.pacienteNombre)
                    }
                }
                // 📝 "¿Le dejas indicaciones?": la barra sale DESPUÉS del éxito (completar
                // sigue siendo un viaje). Sin señal (quedó en la cola) no: la receta
                // necesita red y la cita aún no está completada en el servidor.
                if (accion == AccionCita.Completar && !completadaEncolada && recetaAplica(cita, terapeutaId)) {
                    prefillReceta(cita.copy(estado = "Completada"), terapeutaId, diagnostico)
                        ?.let { pe.saniape.app.ui.clinica.recetas.RecetaTrasAtencion.ofrecer(it) }
                }
                val txt = when (accion) {
                    AccionCita.Confirmar -> "Cita confirmada"
                    AccionCita.Completar -> "Cita completada"
                    AccionCita.Revertir -> "Cita revertida"
                    AccionCita.Cancelar -> "Cita cancelada"
                }
                pe.saniape.app.ui.Toaster.exito(textoExito ?: txt)
                // Nutrición: "⚖️ Registrar medidas" (aviso aparte; no toca lo que sigue).
                if (accion == AccionCita.Completar && verHc && pe.saniape.app.ui.clinica.nutricion.ofrecerMedidasTrasCompletar(
                        esNutricion = esNutricion(cita), pacienteId = cita.pacienteId,
                        puedePacientes = ctx.puede("pacientes"), puedeSesiones = ctx.puede("sesiones"),
                        encolada = completadaEncolada,
                    )) {
                    ofrecerMedidas = cita.copy(estado = "Completada")
                }
                // Podología: "🦶" tras completar TODA atención (evaluación o sesión de seguimiento);
                // con diagnóstico de pie diabético, el texto habla del tamizaje.
                if (accion == AccionCita.Completar && !completadaEncolada && cita.pacienteId != null && verHc &&
                    (ctx.puede("pacientes") || ctx.puede("sesiones")) &&
                    pe.saniape.app.data.staff.citaEsPodologia(
                        ctx.mapaPodologia, cita.especialidadId, cita.especialidadServicioId,
                        cita.terapeutaId?.let { espsPorTerapeuta[it] },
                    )
                ) {
                    ofertaPie = pe.saniape.app.data.staff.ofertaPieTrasCompletar(cita.tipo, diagnostico)
                    ofrecerPie = cita.copy(estado = "Completada")
                }
                // Fisioterapia: la evaluación estructurada (opcional). Aparte, para no
                // demorar la recarga de la agenda; nunca bloquea: la cita ya quedó
                // completada y, si falla, solo se avisa (gemelo de guardarEvaluacionDeCita).
                if (accion == AccionCita.Completar && evaluacionFisio != null) {
                    viewModelScope.launch {
                        val okFisio = pe.saniape.app.data.staff.EvaluacionFisioRepo.guardarDeCita(
                            evaluacionFisio, cita.id, cita.pacienteId, cita.tratamientoId, cita.fecha,
                            terapeutaId ?: cita.terapeutaId ?: ctx.miTerapeutaId,
                        )
                        if (okFisio == false) pe.saniape.app.ui.Toaster.error(
                            "La evaluación se completó, pero no se guardó la evaluación estructurada. Cárgala desde la ficha (pestaña 📏 Evaluación).",
                        )
                    }
                }
                // Evaluación completada → el siguiente paso natural es el plan (como la web).
                val evaluaParaPlan = flujoDe(cita).ofrecePlanAlCompletar(cita.tipo, evaluada)
                if (accion == AccionCita.Completar && evaluaParaPlan && ofrecerPlan &&
                    ctx.puede("sesiones") && cita.pacienteId != null) {
                    ofrecerTratamiento = OfertaTratamiento(
                        cita.copy(terapeutaId = terapeutaId ?: cita.terapeutaId, estado = "Completada"),
                        diagnostico?.trim()?.ifBlank { null },
                    )
                }
                val tratSesion = cita.tratamientoId
                // "📅 Agendar siguiente" se evalúa aparte; el aviso 📝 espera a que termine
                // para no salir y esconderse en cuanto se abre ese diálogo.
                var jobSiguiente: kotlinx.coroutines.Job? = null
                if (accion == AccionCita.Completar && cita.tipo == "Sesión" && tratSesion != null) {
                    // Cobro en el mismo cierre (solo con permiso de pagos; el endpoint
                    // también lo valida). Si falla, se ofrece reintentar SOLO el cobro.
                    if (pago != null && ctx.puede("pagos")) {
                        val (numero, motivo) = cobrarSesionDeCita(cita, tratSesion, pago.first, pago.second, completadaEncolada)
                        if (motivo != null) {
                            cobroFallido = CobroFallidoAgenda(cita, tratSesion, numero, pago.first, pago.second, motivo)
                        }
                    }
                }
                // «📅 Agendar próxima» (cualquier atención): lo decide el servidor con la
                // cita YA cerrada. Sin señal (encolada) no se ofrece: no se sabe si ya
                // tiene la siguiente.
                if (accion == AccionCita.Completar && ofrecerSiguienteSesion && !completadaEncolada && cita.pacienteId != null) {
                    jobSiguiente = ofrecerProximaDe(cita.copy(terapeutaId = terapeutaId ?: cita.terapeutaId, estado = "Completada"))
                }
                // 📝 "Dejar indicaciones": la regla menos ruidosa (Indicaciones.kt). Otra
                // entrega en este cierre la calla: la receta, los ejercicios de apoyo, las
                // medidas (nutrición) o el plan de tratamiento tras una evaluación.
                // Sin 'historia_clinica' no: las indicaciones (y la ortodoncia) son clínicas.
                if (accion == AccionCita.Completar && verHc) {
                    val planOfrecido = evaluaParaPlan &&
                        (!ofrecerPlan || (ctx.puede("sesiones") && cita.pacienteId != null))
                    val candidata = pe.saniape.app.data.staff.candidataIndicacionesTrasCompletar(
                        pacienteId = cita.pacienteId,
                        puedePacientes = ctx.puede("pacientes"), puedeSesiones = ctx.puede("sesiones"),
                        encolada = completadaEncolada,
                        esNutricion = esNutricion(cita),
                        ofreceReceta = recetaAplica(cita, terapeutaId),
                        esMedicaGuiada = esMedicaGuiada(cita),
                        otraEntrega = otraEntrega || planOfrecido,
                        especialidadNombre = especialidades.find { it.id == (cita.especialidadId ?: cita.especialidadServicioId) }?.nombre,
                    )
                    if (candidata) {
                        val atendida = cita.copy(terapeutaId = terapeutaId ?: cita.terapeutaId, estado = "Completada")
                        val esperar = jobSiguiente
                        viewModelScope.launch {
                            // 😁 Un control / la instalación de ortodoncia: "Registrar control"
                            // EN LUGAR de las indicaciones (como la web: un aviso de entrega a la vez).
                            val orto = ofertaControlOrtoDe(atendida)
                            val oferta = if (orto == null) ofertaIndicacionesDe(atendida) else null
                            esperar?.join()
                            if (orto != null) {
                                ofrecerIndicaciones = null
                                ofrecerControlOrto = orto
                            } else if (pe.saniape.app.data.staff.ofrecerIndicacionesTrasCompletar(candidata, oferta?.plantilla)) {
                                ofrecerControlOrto = null
                                ofrecerIndicaciones = oferta
                            }
                        }
                    }
                }
            } else pe.saniape.app.ui.Toaster.error("No se pudo, intenta de nuevo")
            recargarCitas()
            recargarBanners()
            accionando = false
            alTerminar?.invoke(ok)
            if (accion == AccionCita.Completar) alCompletarSesion?.invoke(ok, completadaEncolada)
        }
    }

    /**
     * Reprogramar (fecha/hora) y/o asignar profesional, vía servidor (valida cupo,
     * marca la sesión vinculada como Reprogramada con su motivo, cola offline).
     * [onFin] recibe true si quedó registrado: el modal solo se cierra entonces, así
     * un "sin cupo" deja elegir otra hora sin volver a abrirlo.
     */
    fun reprogramar(
        cita: CitaStaff, fecha: String, hora: String,
        terapeutaId: String? = null, motivo: String? = null,
        /** ⏱ Nueva duración en minutos; null = no cambia. Va por su propio endpoint. */
        duracion: Int? = null,
        onFin: (Boolean) -> Unit,
    ) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val mueve = fecha != cita.fecha || hora.take(5) != cita.hora.take(5) || terapeutaId != null
            // Solo la duración: no se toca la hora (ni la sesión, ni se avisa al paciente).
            if (!mueve && duracion != null) {
                val d = AgendaRepo.cambiarDuracion(cita.id, duracion)
                if (d.registrada) {
                    recargarCitas()
                    if (!d.encolada) pe.saniape.app.ui.Toaster.exito("Duración actualizada")
                } else pe.saniape.app.ui.Toaster.error(d.rechazo?.error ?: "No se pudo cambiar la duración")
                accionando = false
                onFin(d.registrada)
                return@launch
            }
            val r = AgendaRepo.reprogramar(cita.id, fecha, hora, terapeutaId = terapeutaId, motivo = motivo)
            // Movida y además con otra duración: la duración va después (en su nueva hora).
            if (r.registrada && duracion != null) {
                val d = AgendaRepo.cambiarDuracion(cita.id, duracion)
                if (!d.registrada) pe.saniape.app.ui.Toaster.error(
                    "La cita se movió, pero la duración no cambió: " + (d.rechazo?.error ?: "inténtalo de nuevo"))
            }
            if (r.registrada) {
                // Recarga PARCIAL: solo lo que cambia (citas + banners), no toda la agenda.
                recargarCitas()
                recargarBanners()
                if (!r.encolada) pe.saniape.app.ui.Toaster.exito(
                    if (fecha == cita.fecha && hora.take(5) == cita.hora.take(5)) "Cita actualizada" else "Cita reprogramada"
                )
            } else {
                pe.saniape.app.ui.Toaster.error(r.rechazo?.error ?: "No se pudo reprogramar")
            }
            accionando = false
            onFin(r.registrada)
        }
    }

    /**
     * Cobrar una Consulta/Evaluación (gemelo del "💵 Registrar cobro" de /citas web):
     * [modo] "cobrar" | "abonar" | "gratis"; [fecha] (yyyy-MM-dd) = día en que el
     * paciente pagó (por defecto HOY, Lima: la caja del día en que se cobra); [pagos] = cobro dividido en varios
     * medios (null = un solo [metodo]). [onFin] recibe true si quedó registrado (en
     * el servidor o en la cola): solo entonces se cierra el modal, así un rechazo
     * (p. ej. sin tratamiento al cual abonar, o un cobro incierto que se repite con
     * el mismo reparto) deja el formulario tal cual.
     */
    fun cobrar(
        cita: CitaStaff, metodo: String, modo: String, fecha: String,
        pagos: List<pe.saniape.app.data.staff.PartePago>? = null,
        /** Precio acordado en caja distinto del de la cita (null = el de la cita). */
        costoAcordado: Double? = null,
        /** Solo un adelanto (20/11/2026): la cita queda debiendo el resto. */
        adelanto: Double? = null,
        /** Vuelto con otro medio (26/11/2026): el servidor lo ata al cobro. */
        vuelto: pe.saniape.app.data.staff.VueltoCobro? = null,
        onFin: (Boolean) -> Unit = {},
    ) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true
            val r = AgendaRepo.cobrarCita(cita.id, metodo, modo, fecha, pagos, costoAcordado = costoAcordado,
                adelanto = adelanto, primerAdelanto = adelanto != null && cita.abonado <= 0, vuelto = vuelto)
            // El cobro entró pero el vuelto no: nunca en silencio (se anota desde la caja en la web).
            r.avisoVuelto?.let { pe.saniape.app.ui.Toaster.error(it) }
            val monedaCita = pe.saniape.app.data.staff.monedaDeFila(cita.sedeId)
            // Con adelanto previo se cobra LO QUE FALTA (el servidor lo calcula igual).
            val cobrado = pe.saniape.app.data.staff.faltaDeCita(costoAcordado ?: cita.costo ?: 0.0, cita.abonado)
            if (r.registrada && adelanto != null && !r.encolada) {
                val falta = pe.saniape.app.data.staff.faltaDeCita(cobrado, adelanto)
                pe.saniape.app.ui.Toaster.exito(
                    if (r.yaEstaba) "Ese adelanto ya estaba registrado."
                    else "Adelanto de ${pe.saniape.app.ui.clinica.agenda.modales.textoSoles(adelanto, monedaCita)} registrado · " +
                        "falta ${pe.saniape.app.ui.clinica.agenda.modales.textoSoles(falta, monedaCita)}",
                )
                recargarCitas()
                recargarBanners()
            } else if (r.registrada) {
                // Encolada: enviarOEncolar ya avisó "se registrará al volver la señal".
                if (!r.encolada) {
                    val aviso = pe.saniape.app.ui.clinica.atencion.textoCobrado(
                        flujoDe(cita).nombreTipo(cita.tipo),
                        pe.saniape.app.ui.clinica.agenda.modales.textoSoles(cobrado, monedaCita),
                        // Bugs caja 2026-10-08: "fechado el…" solo si no es HOY (de la sede activa).
                        modo, fecha, hoyIso(), pagos, r.yaEstaba,
                    )
                    // Facturación SUNAT activa: el aviso ofrece la boleta/factura de la
                    // cita (como `ofrecerRecibo('cita', …)` de /citas web). Gratis o ya
                    // cobrada: no hay nada que facturar, el toast de siempre.
                    if (modo == "gratis" || r.yaEstaba || !pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.ofrecer("cita", cita.id, aviso)) {
                        pe.saniape.app.ui.Toaster.exito(aviso)
                    }
                }
                recargarCitas()
                recargarBanners()
            } else {
                // Sin rechazo = ni se pudo encolar (o doble toque, que ya avisó).
                r.rechazo?.let {
                    pe.saniape.app.ui.Toaster.error(pe.saniape.app.data.staff.mensajeRechazoCobro(it, pagos != null))
                }
            }
            accionando = false
            onFin(r.registrada)
        }
    }

    /** Pasar Consulta → Evaluación. */
    fun pasarAEvaluacion(cita: CitaStaff, fecha: String, hora: String, costo: Double, notas: String?, onFin: (Boolean) -> Unit) {
        if (accionando) return
        viewModelScope.launch {
            accionando = true; mensaje = null
            val ok = AgendaRepo.pasarAEvaluacion(cita, fecha, hora, costo, notas)
            mensaje = if (ok) "✓ Evaluación agendada" else "⚠ No se pudo"
            recargarCitas()
            recargarBanners()
            accionando = false
            onFin(ok)
        }
    }

    /** Marca una derivación como procesada (la quita del banner). */
    fun marcarDerivacion(id: String) {
        viewModelScope.launch {
            if (AgendaBanners.marcarDerivacion(id)) {
                banners = banners?.copy(derivaciones = banners!!.derivaciones.filter { it.id != id })
            }
        }
    }

    /** Recarga las citas (modo actual) y los banners (tras crear cita). */
    fun refrescar() {
        viewModelScope.launch { recargarCitas(); recargarBanners() }
        recargarPedidos()
        cargarAusentesHoy()
    }

    // ── 📋 Resumen del día (07/12/2026, gemelo de la línea de chips de /citas web) ──
    /** Los profesionales ausentes todo el día HOY (para el chip «Diego de vacaciones»). */
    var ausentesHoy by mutableStateOf<List<pe.saniape.app.data.staff.AusenteHoy>>(emptyList()); private set
    private fun cargarAusentesHoy() {
        viewModelScope.launch { ausentesHoy = pe.saniape.app.data.staff.HorariosDiaRepo.ausentesDelDia(hoy) }
    }

    /** El resumen solo se muestra mirando HOY, en la vista del día y sin búsqueda (como la web). */
    val resumenHoyActivo: Boolean get() = fechaSel == hoy && !modoLista && busqueda.isBlank()

    /** Chip tocado: deja solo las «sin confirmar» o las que «llegan con saldo». */
    var filtroResumen by mutableStateOf<pe.saniape.app.data.staff.ClaveResumen?>(null); private set
    fun alternarFiltroResumen(c: pe.saniape.app.data.staff.ClaveResumen?) { filtroResumen = if (filtroResumen == c) null else c }

    /** «HH:MM» de ahora en la zona de la clínica. */
    fun ahoraHHMM(): String {
        val a = kotlinx.datetime.Clock.System.now().toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA)
        return "${a.hour.toString().padStart(2, '0')}:${a.minute.toString().padStart(2, '0')}"
    }

    fun resumenDelDia(horaTexto: (String) -> String): List<pe.saniape.app.data.staff.ItemResumen> =
        if (!resumenHoyActivo) emptyList()
        else pe.saniape.app.data.staff.resumenDelDia(citasFiltradas, ahoraHHMM(), { estadosPago[it] }, ausentesHoy, horaTexto)
}

/** Acciones de una cita (type-safe, en vez de strings mágicos). */
enum class AccionCita { Confirmar, Completar, Revertir, Cancelar }

// ── Helpers de fecha (puros) ──
/**
 * "Hoy" en la zona de la CLÍNICA (America/Lima), no la del teléfono: gemelo de
 * getLocalToday() de la web. Un celular con la zona mal puesta proponía mañana.
 */
fun hoyIso(): String = pe.saniape.app.data.staff.hoyClinicaIso()

fun mananaIso(hoy: String): String {
    val p = hoy.split("-")
    return LocalDate(p[0].toInt(), p[1].toInt(), p[2].toInt()).plus(DatePeriod(days = 1)).iso()
}

internal fun LocalDate.iso(): String =
    "$year-${monthNumber.toString().padStart(2, '0')}-${dayOfMonth.toString().padStart(2, '0')}"