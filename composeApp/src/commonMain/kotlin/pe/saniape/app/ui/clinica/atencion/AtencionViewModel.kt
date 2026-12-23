package pe.saniape.app.ui.clinica.atencion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pe.saniape.app.data.offline.ResultadoEscritura
import pe.saniape.app.data.staff.AtencionRepo
import pe.saniape.app.data.staff.BorradorAtencion
import pe.saniape.app.data.staff.DatosConsultaApp
import pe.saniape.app.data.staff.DiagnosticoCie
import pe.saniape.app.data.staff.ExamenSolicitado
import pe.saniape.app.data.staff.PasoAtencion
import pe.saniape.app.data.staff.pasosConPsiquiatria
import pe.saniape.app.data.staff.EscalaAplicadaApp
import pe.saniape.app.data.staff.EvaluacionPsicoRepo
import pe.saniape.app.data.staff.ExamenOrden
import pe.saniape.app.data.staff.FuenteAtencion
import pe.saniape.app.data.staff.InformesMedicosRepo
import pe.saniape.app.data.staff.InstrumentoPsico
import pe.saniape.app.data.staff.MAX_ESCALAS
import pe.saniape.app.data.staff.PrefillInforme
import pe.saniape.app.data.staff.atencionEsPsiquiatria
import pe.saniape.app.data.staff.escalasDelServidorSiCoinciden
import pe.saniape.app.data.staff.leerEscalasAtencion
import pe.saniape.app.data.staff.prefillDesdeAtencion
import pe.saniape.app.data.staff.textoEscalas
import pe.saniape.app.ui.Toaster
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * ViewModel de la consulta guiada (gemelo de ConsultaGuiada.tsx en la web).
 *
 * Solo orquesta estado: las reglas (qué pasos hay, qué falta, avisos del cierre,
 * quién puede atender) las resuelve el servidor en `flags`. Aquí vive el
 * BORRADOR que el profesional va escribiendo y el guardado automático al
 * cambiar de paso.
 *
 * Ojo: `guardar` REEMPLAZA la atención completa, por eso el borrador lleva
 * SIEMPRE todas las claves (textos y vitales) y se manda entero.
 *
 * Carga sola al crearse; [cargar] sirve también de "Reintentar".
 *
 * [miTerapeutaId]: el profesional vinculado a quien usa la app; como la web, es
 * el último respaldo del "profesional que atiende" (atención → cita → yo).
 */
class AtencionViewModel(
    private val citaId: String,
    private val miTerapeutaId: String? = null,
) : ViewModel() {

    var datos by mutableStateOf<DatosConsultaApp?>(null); private set
    /**
     * Triaje de OTRA cita de hoy que se puede usar (ver TriajeDeHoyApp). Se fija
     * al cargar; NO se aplica solo: [usarTriajeDeHoy] lo copia cuando el médico
     * toca el botón. Nada prestado se guarda si no lo tocó.
     */
    var triajePrestado by mutableStateOf<pe.saniape.app.data.staff.TriajeDeHoyApp?>(null); private set
    /** El médico ya usó el triaje prestado (el aviso cambia a "usado"). */
    var triajeUsado by mutableStateOf(false); private set
    /** Carga fallida (la pantalla ofrece reintentar). */
    var error by mutableStateOf<String?>(null); private set
    var cargando by mutableStateOf(true); private set
    var borrador by mutableStateOf(BorradorAtencion()); private set
    /** Hay cambios del usuario sin guardar (lo que pregunta "¿Salir sin guardar?"). */
    var sucio by mutableStateOf(false); private set
    /**
     * Lo precargado al abrir (motivo o diagnóstico sugeridos) todavía no está en
     * la historia: se manda en el próximo guardado, pero por sí solo NO cuenta
     * como "cambios sin guardar" (salir no pregunta por algo que no escribió).
     */
    var sucioPorPrefill by mutableStateOf(false); private set
    /** Índice en [pasos]. */
    var paso by mutableStateOf(0); private set
    var guardando by mutableStateOf(false); private set
    var terminando by mutableStateOf(false); private set
    /** true → la pantalla vuelve a la agenda. */
    var terminada by mutableStateOf(false); private set
    /**
     * Clave de la acción del plan / cierre que está corriendo ("indicar",
     * "control", "subir:2", "receta", "preparar-cierre", "cobrar"…) o null. Vive
     * en el VM: salir del paso y volver no rehabilita una acción a mitad de envío.
     */
    var accionando by mutableStateOf<String?>(null); private set

    /**
     * La atención es de PSIQUIATRÍA (esPsiq de la web: por el nombre de la
     * especialidad de la cita). Enciende "Examen mental" y "📋 Escalas", y solo
     * entonces se mandan esas columnas al guardar.
     */
    var psiq by mutableStateOf(false); private set
    /**
     * DERMATOLOGÍA (atencionEsDermatologia de la web): el buscador CIE-10 abre
     * con sus frecuentes (capítulo L). PEDIATRÍA: frases rápidas para niños.
     * Gineco y psiquiatría mandan antes (variantesAtencion).
     */
    var derma by mutableStateOf(false); private set
    var pediatria by mutableStateOf(false); private set
    /** GINECOLOGÍA: solo cambia el ejemplo del buscador CIE-10 (ejemploCie10). */
    var gineco by mutableStateOf(false); private set
    /**
     * OFTALMOLOGÍA (atencionEsOftalmologia de la web, 2026-10-30): CIE-10 y
     * frases del ojo; en una consulta (no procedimiento), además el examen
     * oftalmológico estructurado, sin paso de vitales y con la receta de lentes.
     */
    var oftalmo by mutableStateOf(false); private set
    /** El examen oftalmológico va en esta atención (oftalmología y no es un procedimiento). */
    val examenOftalmoActivo: Boolean get() = datos?.flags?.let { examenOftalmoEnAtencion(oftalmo, it) } == true
    /**
     * OTORRINOLARINGOLOGÍA (atencionEsOtorrino de la web, 2026-11-03): frases
     * (otoscopía, rinoscopía…), CIE-10 y exámenes del oído, nariz y garganta. La
     * consulta es la médica de siempre: con vitales, sin examen estructurado.
     */
    var otorrino by mutableStateOf(false); private set
    /**
     * REUMATOLOGÍA / TRAUMATOLOGÍA (07/12/2026): las decide el servidor (`flags.variante`,
     * lib/atencion-app-servidor.ts). Cambian frases, CIE-10 frecuentes y exámenes.
     */
    var reuma by mutableStateOf(false); private set
    var trauma by mutableStateOf(false); private set
    /** Definiciones de las escalas (PHQ-9, GAD-7…). null = cargando o no disponibles. */
    var instrumentos by mutableStateOf<List<InstrumentoPsico>?>(null); private set
    /** Pidiendo las definiciones (la pantalla muestra "Cargando…", no un error). */
    var cargandoInstrumentos by mutableStateOf(false); private set
    /** Informe / descanso / orden abierto desde el cierre: (tipo, prellenado). */
    var documentoAbierto by mutableStateOf<Pair<String, PrefillInforme>?>(null); private set
    /** 🧠 Certificado de salud mental abierto desde el cierre (solo psiquiatría). */
    var certificadoAbierto by mutableStateOf(false); private set
    /**
     * ¿El servidor ya tiene /api/staff/certificado? Se pregunta una vez, solo en
     * psiquiatría. null = no se sabe (sin red): el botón no aparece.
     */
    var certificadoDisponible by mutableStateOf<Boolean?>(null); private set

    val pasos: List<PasoAtencion> get() = pasosConPsiquiatria(datos?.flags?.pasos ?: emptyList(), psiq)
        .let { if (examenOftalmoActivo) pasosOftalmologia(it) else it }
    val pasoActual: PasoAtencion? get() = pasos.getOrNull(paso)
    /**
     * NUTRICIÓN (2026-11-28): la consulta trae sus pasos «medidas» y «alimentacion» (los manda el
     * servidor, pasosDePerfil). Con ellos cambian los chips, los diagnósticos frecuentes y los
     * textos del primer paso; la evaluación nutricional se escribe junto al motivo.
     */
    val nutri: Boolean get() = pasos.any { it.clave == "alimentacion" }

    /** Va al paso de esa clave, si la consulta lo tiene. */
    fun irAClave(clave: String) { pasos.indexOfFirst { it.clave == clave }.takeIf { it >= 0 }?.let(::irA) }
    /** Sin datos todavía = solo lectura (no se edita lo que no cargó). */
    val soloLectura: Boolean get() = datos?.flags?.soloLectura ?: true
    val esUltimoPaso: Boolean get() = pasos.isNotEmpty() && paso >= pasos.lastIndex

    /** Un guardado a la vez (el automático de [irA] puede cruzarse con uno a mano). */
    private val candado = Mutex()

    /**
     * "¿Ya pagó?" de esta cita (lo arma el servidor: estado y deuda, nunca lo
     * pagado). null = no llegó o no aplica: la cabecera no muestra nada. Nunca
     * bloquea atender.
     */
    var estadoPago by mutableStateOf<pe.saniape.app.data.staff.EstadoPagoCita?>(null); private set

    private fun cargarEstadoPago() {
        viewModelScope.launch {
            estadoPago = pe.saniape.app.data.staff.CobroRepo.estadoPago(citaId)
        }
    }

    init { cargar(); cargarEstadoPago() }

    // ── Carga ────────────────────────────────────────────────────────────────

    /** GET consulta y arma el borrador desde cero. También es el "Reintentar". */
    fun cargar() {
        viewModelScope.launch {
            cargando = true
            error = null
            // Las especialidades (¿psiquiatría?) en paralelo con la consulta.
            val (carga, esps) = coroutineScope {
                val c = async { AtencionRepo.cargar(citaId) }
                val e = async { InformesMedicosRepo.especialidades() }
                c.await() to e.await()
            }
            when (val r = carga) {
                is AtencionRepo.Carga.Ok -> {
                    val d = r.datos
                    datos = d
                    psiq = !d.flags.esProcedimiento && atencionEsPsiquiatria(esps, d.flags.especialidadId, d.flags.dental)
                    val variantes = pe.saniape.app.data.staff.variantesAtencion(esps, d.flags, psiq)
                    derma = variantes.derma
                    pediatria = variantes.pediatria
                    gineco = variantes.gineco
                    oftalmo = variantes.oftalmo
                    otorrino = variantes.otorrino
                    reuma = d.flags.variante == "reuma"
                    trauma = d.flags.variante == "trauma"
                    borrador = borradorDesde(d, miTerapeutaId, psiq, oftalmo = examenOftalmoEnAtencion(variantes.oftalmo, d.flags))
                    if (psiq && instrumentos == null) cargarInstrumentos()
                    if (psiq && certificadoDisponible != true) {
                        viewModelScope.launch { certificadoDisponible = pe.saniape.app.data.staff.CertificadoRepo.disponible() }
                    }
                    triajePrestado = if (d.flags.soloLectura) null else pe.saniape.app.data.staff.triajeDeHoyAplicable(d)
                    triajeUsado = false
                    sucio = false
                    // Motivo / diagnóstico sugeridos (de la cita o el tratamiento) quedan por guardar.
                    sucioPorPrefill = prefillPorGuardar(d) && !d.flags.soloLectura
                    paso = 0
                }
                is AtencionRepo.Carga.Error -> {
                    error = if (r.sinRed) "Sin conexión: la atención necesita internet." else r.mensaje
                }
            }
            cargando = false
        }
    }

    /** Refresca `datos` (flags, recetas, indicados…) SIN tocar el borrador: lo escrito se respeta. */
    private suspend fun recargarDatos() {
        val r = AtencionRepo.cargar(citaId)
        if (r is AtencionRepo.Carga.Ok) {
            datos = r.datos
            if (paso > pasos.lastIndex) paso = pasos.lastIndex.coerceAtLeast(0)
        }
    }

    // ── Edición del borrador ─────────────────────────────────────────────────

    private inline fun editar(cambio: (BorradorAtencion) -> BorradorAtencion) {
        if (soloLectura) return
        borrador = cambio(borrador)
        sucio = true
    }

    fun texto(k: String, v: String) = editar { it.copy(textos = it.textos + (k to v)) }
    fun vital(k: String, v: String) = editar { it.copy(vitales = it.vitales + (k to v)) }

    /** "Usar triaje de hoy": copia los vitales prestados (y el motivo si falta). Marca sucio. */
    fun usarTriajeDeHoy() {
        val t = triajePrestado ?: return
        if (soloLectura) return
        editar { pe.saniape.app.data.staff.aplicarTriajeDeHoy(it, t) }
        triajeUsado = true
    }
    fun diagnosticos(l: List<DiagnosticoCie>) = editar { it.copy(diagnosticos = l) }
    /**
     * «↻ Mismos diagnósticos» (🗒 La última vez): agrega los anteriores marcados
     * como «Repetido», sin duplicar (repetirDiagnosticos). Devuelve cuántos agregó.
     */
    fun repetirDiagnosticos(marcados: List<DiagnosticoCie>): Int {
        val (lista, agregados) = pe.saniape.app.data.staff.repetirDiagnosticos(borrador.diagnosticos, marcados)
        if (agregados > 0) diagnosticos(lista)
        return agregados
    }
    /** Psiquiatría: examen mental. Sin psiquiatría no hace nada (no se manda). */
    fun examenMental(v: String) { if (psiq) editar { it.copy(examenMental = v) } }
    fun escalas(l: List<EscalaAplicadaApp>) { if (psiq) editar { it.copy(escalas = l.take(MAX_ESCALAS)) } }
    /** Oftalmología: el examen oftalmológico. Sin oftalmología no hace nada (no se manda). */
    fun examenOftalmo(e: pe.saniape.app.data.staff.ExamenOftalmo) { if (borrador.examenOftalmo != null) editar { it.copy(examenOftalmo = e) } }

    /** Definiciones de las escalas (las mismas de la evaluación psicológica). */
    fun cargarInstrumentos() {
        // Se marca ANTES de lanzar: la pantalla nunca ve "no se pudieron cargar" mientras se piden.
        if (cargandoInstrumentos) return
        cargandoInstrumentos = true
        viewModelScope.launch {
            try {
                instrumentos = (EvaluacionPsicoRepo.instrumentos() as? EvaluacionPsicoRepo.Instrumentos.Ok)?.lista
            } finally {
                cargandoInstrumentos = false
            }
        }
    }
    fun examenes(l: List<ExamenSolicitado>) = editar { it.copy(examenes = l) }
    fun terapeuta(id: String?) = editar { it.copy(terapeutaId = id) }

    /**
     * Los exámenes tal como quedaron en el servidor tras adjuntar un resultado
     * (con su `documento_id`). NO marca sucio: el borrador ya estaba guardado y
     * solo se pone al día; así el próximo `guardar` no pisa el resultado.
     */
    fun examenesDelServidor(l: List<ExamenSolicitado>) {
        borrador = borrador.copy(examenes = l)
    }

    // ── Guardado ─────────────────────────────────────────────────────────────

    /**
     * Botón "Guardar": manda el borrador completo. Ok → `sucio=false`, toast de
     * éxito y recarga `datos` (faltantes y avisos cambian). Error → toast con el
     * texto del servidor. [silencioso] = sin ningún toast (guardado automático).
     */
    suspend fun guardar(silencioso: Boolean = false): Boolean =
        guardarInterno(avisarExito = !silencioso, avisarError = !silencioso)

    /**
     * Como la web: sin cambios y con la atención ya creada no hay nada que mandar.
     * Sin atención todavía se guarda igual (así las acciones del plan tienen dónde colgarse).
     */
    private suspend fun guardarInterno(avisarExito: Boolean, avisarError: Boolean): Boolean {
        if (soloLectura) return true
        return candado.withLock {
            if (!sucio && !sucioPorPrefill && datos?.atencion != null) return@withLock true
            guardando = true
            try {
                val enviado = borrador
                val r = AtencionRepo.guardar(citaId, enviado)
                ultimoRechazo = r.rechazo?.error
                if (r.registrada) {
                    // Lo precargado ya viajó; si el usuario siguió escribiendo mientras se guardaba, sigue sucio.
                    sucioPorPrefill = false
                    val sinCambiosNuevos = borrador == enviado
                    if (sinCambiosNuevos) sucio = false
                    if (avisarExito) Toaster.exito("Guardado en la historia clínica")
                    recargarDatos()
                    // Escalas: lo que vale es el cálculo del servidor (mismas respuestas).
                    val enviadas = enviado.escalas
                    if (sinCambiosNuevos && borrador == enviado && enviadas != null) {
                        escalasDelServidorSiCoinciden(enviadas, leerEscalasAtencion(datos?.atencion?.escalas))
                            ?.let { borrador = borrador.copy(escalas = it) }
                    }
                } else if (avisarError) {
                    Toaster.error(r.rechazo?.error ?: "No se pudo guardar la atención.")
                }
                r.registrada
            } finally {
                guardando = false
            }
        }
    }

    /** El texto del servidor del último guardado rechazado (lo usa el aviso del guardado automático). */
    private var ultimoRechazo: String? = null

    // ── Navegación entre pasos ───────────────────────────────────────────────

    /**
     * Cambia de paso; si hay algo por guardar lo guarda en segundo plano. El paso
     * cambia aunque el guardado falle (lo escrito sigue en el borrador y sigue
     * sucio); el aviso lleva el texto del servidor ("Presión incompleta"…).
     */
    fun irA(i: Int) {
        if (pasos.isEmpty()) return
        val destino = i.coerceIn(0, pasos.lastIndex)
        if ((sucio || sucioPorPrefill) && !soloLectura) {
            viewModelScope.launch {
                if (!guardar(silencioso = true)) Toaster.error(avisoGuardadoAutomatico(ultimoRechazo))
            }
        }
        paso = destino
    }

    fun siguiente() { if (paso < pasos.lastIndex) irA(paso + 1) }
    fun atras() { if (paso > 0) irA(paso - 1) }

    /**
     * Refresca `datos` sin tocar el borrador (tras cobrar la cita, por ejemplo).
     * Para "Reintentar" una carga fallida está [cargar].
     */
    fun recargar() {
        viewModelScope.launch { recargarDatos() }
        // Tras cobrar (o cualquier cambio), el badge de pago también se refresca.
        cargarEstadoPago()
    }

    /**
     * Corre [bloque] en el scope del VM: una escritura del plan o del cierre
     * (agendar el control, subir un resultado, cobrar…) no se corta si el
     * usuario cambia de paso a mitad del envío.
     *
     * Con [clave], es una acción con "ocupado": si ya corre otra, no hace nada;
     * si no, [accionando] = [clave] mientras corre (se suelta siempre, finally).
     */
    fun lanzar(clave: String? = null, bloque: suspend () -> Unit) {
        if (clave != null) {
            if (accionando != null) return
            accionando = clave
        }
        viewModelScope.launch {
            try {
                bloque()
            } finally {
                if (clave != null) accionando = null
            }
        }
    }

    // ── Acciones del plan (control, procedimiento, examen, firma, receta…) ───

    /**
     * El `guardarAntes` de la web: guarda si hace falta, sin toast de éxito
     * (el error sí se avisa). Para abrir la receta o imprimir las indicaciones.
     */
    suspend fun guardarAntes(): Boolean = guardarInterno(avisarExito = false, avisarError = true)

    /**
     * Guarda antes (el `guardarAntes` de la web), corre [bloque] y recarga los
     * datos (el borrador se respeta). Error → toast con el texto del servidor.
     */
    suspend fun accionPlan(bloque: suspend () -> ResultadoEscritura): Boolean {
        if (!guardarInterno(avisarExito = false, avisarError = true)) return false
        val r = bloque()
        if (r.registrada) {
            recargarDatos()
            return true
        }
        Toaster.error(r.rechazo?.error ?: "No se pudo completar.")
        return false
    }

    // ── Informe / descanso / orden de exámenes ───────────────────────────────

    /**
     * Abre el documento prellenado con la atención (abrirDocumento de la web):
     * guarda antes (así queda atado a la atención) y arma el borrador desde lo
     * escrito; las escalas, con el cálculo del servidor.
     */
    fun abrirDocumento(tipo: String) {
        lanzar("documento") {
            if (!guardarAntes()) return@lanzar
            val d = datos ?: return@lanzar
            val b = borrador
            val pac = d.cita.paciente
            val escalasTexto = if (psiq) {
                val servidor = leerEscalasAtencion(d.atencion?.escalas)
                textoEscalas(escalasDelServidorSiCoinciden(b.escalas.orEmpty(), servidor) ?: b.escalas.orEmpty())
            } else null
            val base = prefillDesdeAtencion(
                FuenteAtencion(
                    motivoConsulta = b.textos["motivo_consulta"], tiempoEnfermedad = b.textos["tiempo_enfermedad"],
                    relato = b.textos["relato"],
                    // Oftalmología: el examen estructurado en texto, después de "otros hallazgos" (como la web).
                    examenFisico = listOf(b.textos["examen_fisico"].orEmpty(), b.examenOftalmo?.let { pe.saniape.app.data.staff.textoExamenOftalmo(it) }.orEmpty())
                        .filter { it.isNotBlank() }.joinToString("\n").ifBlank { null },
                    examenMental = if (psiq) b.examenMental else null, escalasTexto = escalasTexto,
                    diagnosticos = b.diagnosticos, tratamiento = b.textos["tratamiento"], planTrabajo = b.textos["plan_trabajo"],
                    examenes = b.examenes.map { ExamenOrden(it.nombre, it.indicacion) },
                ),
                antecedentes = pac?.antecedentes, alergias = pac?.alergias, medicacionActual = pac?.medicacion_actual,
            )
            documentoAbierto = tipo to base.copy(
                psiq = psiq, citaId = d.cita.id, atencionId = d.atencion?.id, tratamientoId = d.cita.tratamiento_id,
                terapeutaId = b.terapeutaId ?: d.cita.terapeuta_id,
            )
        }
    }

    fun cerrarDocumento() { documentoAbierto = null }

    /**
     * 🧠 Certificado de salud mental (abrirCertificado de la web): guarda antes,
     * así el examen mental de hoy se lee de la atención guardada.
     */
    fun abrirCertificado() {
        lanzar("certificado") {
            if (!guardarAntes()) return@lanzar
            certificadoAbierto = true
        }
    }

    fun cerrarCertificado() { certificadoAbierto = false }

    // ── Cierre ───────────────────────────────────────────────────────────────

    /** "✓ Terminar atención": guarda → termina → [terminada]. */
    fun terminar(notaProcedimiento: String?) {
        if (terminando) return
        viewModelScope.launch {
            terminando = true
            try {
                if (!guardarInterno(avisarExito = false, avisarError = true)) return@launch
                val esProc = datos?.flags?.esProcedimiento == true
                // Psiquiatría: el examen mental aprende bajo su propia clave (un servidor viejo lo ignora).
                val mental = if (psiq && !esProc) borrador.examenMental?.takeIf { it.isNotBlank() } else null
                val textos = borrador.textos.filterKeys { it in camposFrases(esProc, datos?.flags?.historiaEnProcedimiento) } +
                    (if (mental != null) mapOf("examen_mental" to mental) else emptyMap())
                val nota = notaProcedimiento?.trim()?.takeIf { it.isNotEmpty() }
                val r = AtencionRepo.terminar(citaId, nota, textos)
                if (r.registrada) {
                    terminada = true
                    Toaster.exito("Atención terminada")
                } else {
                    Toaster.error(r.rechazo?.error ?: "No se pudo terminar la atención.")
                }
            } finally {
                terminando = false
            }
        }
    }
}

// ── Puras (testeables) ───────────────────────────────────────────────────────

/**
 * Lo que `terminar` usa para aprender frases frecuentes. Como la web: en un
 * procedimiento no se aprenden motivo ni examen (no se escriben ahí).
 */
internal fun camposFrases(esProcedimiento: Boolean, historiaEnProcedimiento: String? = null): Set<String> =
    // Otorrino (23/12/2026): el procedimiento lleva la historia completa y aprende motivo y examen.
    if (esProcedimiento && historiaEnProcedimiento != "otorrino") setOf("tratamiento")
    else setOf("motivo_consulta", "examen_fisico", "tratamiento")

/**
 * ¿Va el examen oftalmológico estructurado? En la consulta de oftalmología y, desde el 23/12/2026,
 * en la cita de su examen o procedimiento (OCT, campimetría) cuando el servidor manda el paso
 * «examen» (pasosProcedimientoOftalmo), como la web.
 */
internal fun examenOftalmoEnAtencion(oftalmo: Boolean, f: pe.saniape.app.data.staff.FlagsConsulta): Boolean =
    oftalmo && (!f.esProcedimiento || f.pasos.any { it.clave == "examen" })

/** Número de la base → texto editable, sin ".0" al final (70.0 → "70", 36.5 → "36.5"). */
internal fun vitalATexto(v: Double?): String {
    if (v == null) return ""
    return if (v % 1.0 == 0.0 && abs(v) < 1e15) v.toLong().toString() else v.toString()
}

/**
 * Aviso del guardado automático fallido, en UNA línea: con el texto del servidor
 * si vino (primera línea + "…" si traía más), si no el genérico.
 */
internal fun avisoGuardadoAutomatico(errorServidor: String?): String {
    val lineas = errorServidor?.trim()?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    if (lineas.isEmpty()) return "No se pudo guardar. Tus cambios siguen aquí; toca Guardar para reintentar."
    return "No se pudo guardar: " + lineas.first() + (if (lineas.size > 1) "…" else "")
}

/**
 * Lo que se precarga al abrir y todavía no está en la historia: el motivo
 * sugerido o los diagnósticos sugeridos (sin diagnósticos guardados). Se manda
 * en el próximo guardado (`sucioPorPrefill`), sin contar como cambio del usuario.
 */
internal fun prefillPorGuardar(d: DatosConsultaApp): Boolean =
    motivoSugeridoAplica(d) ||
        (d.atencion?.diagnosticos.isNullOrEmpty() && d.diagnosticosSugeridos.isNotEmpty())

/** true si el motivo está vacío y la cita trae uno sugerido (se precarga y queda por guardar). */
internal fun motivoSugeridoAplica(d: DatosConsultaApp): Boolean =
    d.atencion?.motivo_consulta.isNullOrBlank() && d.motivoSugerido.isNotBlank()

/**
 * Borrador inicial desde `GET consulta`. Lleva TODAS las claves (9 textos y 9
 * vitales) porque `guardar` reemplaza la atención completa. El profesional que
 * atiende, como la web: el de la atención → el de la cita → [miTerapeutaId].
 */
internal fun borradorDesde(d: DatosConsultaApp, miTerapeutaId: String? = null, psiq: Boolean = false, oftalmo: Boolean = false): BorradorAtencion {
    val a = d.atencion
    val textos = mapOf(
        "motivo_consulta" to (a?.motivo_consulta ?: ""),
        "tiempo_enfermedad" to (a?.tiempo_enfermedad ?: ""),
        "relato" to (a?.relato ?: ""),
        "funciones_biologicas" to (a?.funciones_biologicas ?: ""),
        "examen_fisico" to (a?.examen_fisico ?: ""),
        "plan_trabajo" to (a?.plan_trabajo ?: ""),
        "tratamiento" to (a?.tratamiento ?: ""),
        "observaciones" to (a?.observaciones ?: ""),
        "nota_procedimiento" to (a?.nota_procedimiento ?: ""),
    ).let { if (motivoSugeridoAplica(d)) it + ("motivo_consulta" to d.motivoSugerido) else it }
    val vitales = mapOf(
        "presion_sistolica" to vitalATexto(a?.presion_sistolica),
        "presion_diastolica" to vitalATexto(a?.presion_diastolica),
        "frecuencia_cardiaca" to vitalATexto(a?.frecuencia_cardiaca),
        "frecuencia_respiratoria" to vitalATexto(a?.frecuencia_respiratoria),
        "temperatura" to vitalATexto(a?.temperatura),
        "saturacion_o2" to vitalATexto(a?.saturacion_o2),
        "peso" to vitalATexto(a?.peso),
        "talla" to vitalATexto(a?.talla),
        "perimetro_abdominal" to vitalATexto(a?.perimetro_abdominal),
    )
    return BorradorAtencion(
        terapeutaId = a?.terapeuta_id ?: d.cita.terapeuta_id ?: miTerapeutaId,
        tratamientoId = d.cita.tratamiento_id,
        textos = textos,
        vitales = vitales,
        diagnosticos = a?.diagnosticos?.takeIf { it.isNotEmpty() } ?: d.diagnosticosSugeridos,
        examenes = a?.examenes ?: emptyList(),
        // Psiquiatría: siempre presentes (aunque vacíos) para que viajen al guardar.
        examenMental = if (psiq) a?.examen_mental.orEmpty() else null,
        escalas = if (psiq) leerEscalasAtencion(a?.escalas) else null,
        // Oftalmología: siempre presente (aunque vacío) para que viaje al guardar.
        examenOftalmo = if (oftalmo) pe.saniape.app.data.staff.examenOftalmoDesdeJson(a?.examen_oftalmologico)
            ?: pe.saniape.app.data.staff.examenVacio() else null,
    )
}

/**
 * Oftalmología (ConsultaGuiada.tsx): sin el paso de funciones vitales y el
 * examen se llama "Examen oftalmológico".
 */
internal fun pasosOftalmologia(pasos: List<PasoAtencion>): List<PasoAtencion> =
    pasos.filter { it.clave != "vitales" }.map { if (it.clave == "examen") it.copy(titulo = "Examen oftalmológico") else it }
