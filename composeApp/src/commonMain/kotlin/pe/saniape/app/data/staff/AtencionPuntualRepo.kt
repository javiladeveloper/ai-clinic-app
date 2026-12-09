package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.add
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/**
 * ATENCIÓN PUNTUAL dental — el paciente vino por algo concreto: piezas →
 * qué se hizo → cobro. La lógica vive en la web (lib/atencion-puntual.ts):
 *  · POST /api/staff/atencion-puntual          registra (odontograma + tratamientos + cita)
 *  · POST /api/staff/atencion-puntual/cobrar   cobra todo con un medio (permiso de caja)
 *  · GET  /api/staff/comprobante/atencion/{id} recibo de la visita (ReciboRepo)
 * Alimenta el MISMO odontograma que la revisión completa.
 */

/**
 * Lo que se le hizo a una pieza ("BOCA" = toda la boca). [pendiente] = «📅 Otra
 * cita»: queda Pendiente en el odontograma, sin tratamiento ni cobro (05/12/2026).
 * [caras] = O M D V L de una restauración (07/12/2026). [filaId] = pieza de un
 * PLAN: el servidor la registra como la siguiente sesión de ese plan, no como un
 * tratamiento nuevo. [sinCosto] = servicio sin precio de lista, en S/ 0.
 *
 * «↻ Continúa» (09/12/2026: «una endodoncia se hace en 2 o 3 citas», y vale para
 * cualquier servicio): hoy se trabajó la pieza pero NO se terminó. En una pieza
 * nueva [precio] es el TOTAL del servicio y [abonoHoy] lo de hoy; en la de un plan
 * [precio] ya es lo de hoy. [vuelveEnDias] = la próxima visita queda en la agenda
 * sola. [sustituyeFilaId] = la pendiente de antes que hoy se hizo con OTRO servicio
 * (la opción elegida de un genérico): el servidor la retira.
 */
data class ItemPuntual(
    val diente: String, val procedimientoId: String, val precio: Double, val pendiente: Boolean = false,
    val caras: List<String> = emptyList(), val filaId: String? = null, val sinCosto: Boolean = false,
    val continua: Boolean = false, val abonoHoy: Double = 0.0, val vuelveEnDias: Int? = null,
    val sustituyeFilaId: String? = null,
)

private val RE_POR_CARAS = Regex("resina|restauraci[oó]n|obturaci[oó]n|amalgama|empaste|curaci[oó]n|incrustaci[oó]n|sellant|ion[oó]mero|caries", RegexOption.IGNORE_CASE)
private val RE_PIEZA_ENTERA = Regex("carilla|corona|funda|herida|endodoncia|extracci|implante|perno|pr[oó]tesis", RegexOption.IGNORE_CASE)

/**
 * ¿El servicio se hace por caras (resina, obturación, amalgama, curación,
 * incrustación, sellante, o cualquiera con precio por caras)? Gemelo de
 * `servicioPorCaras` en lib/atencion-puntual.ts.
 */
fun servicioPorCaras(s: ProcedimientoRef): Boolean =
    precioSegunCaras(s.precioPorCaras, 1) != null ||
        (RE_POR_CARAS.containsMatchIn(s.nombre) && !RE_PIEZA_ENTERA.containsMatchIn(s.nombre))

/** Sin precio de lista (garantía, control): se registra en S/ 0. */
fun servicioSinPrecio(s: ProcedimientoRef): Boolean = s.precio <= 0 && precioSegunCaras(s.precioPorCaras, 1) == null

/** Lo que la pantalla necesita de un plan abierto del paciente (presupuesto de antes). */
data class PlanAbierto(
    val id: String, val estado: String, val modalidad: String?,
    val precioUnitario: Double?, val precioAcordado: Double?, val cantidadUnidades: Double?,
    val precioPorSesion: Double?, val procedimientoId: String?, val nombre: String,
    /** Visitas ya hechas del plan: con alguna, sus piezas pendientes están «en curso». */
    val sesionesCompletadas: Int = 0,
    /** Lo ya pagado del plan (lo de hoy nunca pasa de lo que todavía debe). */
    val pagado: Double = 0.0,
)

/** Una pieza pendiente de un plan: un toque = se hace hoy como su siguiente sesión. */
data class PiezaDePlan(
    val filaId: String, val diente: String, val procedimientoId: String, val nombre: String, val precio: Double,
    val tratamientoId: String = "",
    /** El plan ya tuvo una visita: es un servicio que se empezó y continúa. */
    val enCurso: Boolean = false,
)

/** Lo que todavía se debe del plan; null si no tiene precio acordado. Gemelo de `saldoPlan` (web). */
fun saldoPlan(t: PlanAbierto): Double? {
    val acordado = t.precioAcordado ?: 0.0
    if (acordado <= 0) return null
    return maxOf(0.0, kotlin.math.round((acordado - t.pagado) * 100) / 100)
}

private val PLAN_CERRADO = setOf("Cancelado", "Eliminado", "Alta")

/** Lo que se sugiere cobrar hoy por UNA pieza del plan (editable). Gemelo de `precioPiezaPlan` (web). */
fun precioPiezaPlan(t: PlanAbierto): Double {
    val suelta = t.precioPorSesion ?: 0.0
    if (t.modalidad == "Sesión suelta" && suelta > 0) return suelta
    val unit = t.precioUnitario ?: 0.0
    if (unit > 0) return unit
    val acordado = t.precioAcordado ?: 0.0
    val n = t.cantidadUnidades ?: 0.0
    if (acordado > 0 && n > 0) return kotlin.math.round(acordado / n * 100) / 100
    return 0.0
}

/**
 * Las piezas Pendientes atadas a un plan ABIERTO (no Cancelado/Eliminado/Alta,
 * ni de Consulta). Gemelo de `piezasDePlan` en components/odontologia/AtencionPuntual.tsx.
 */
fun piezasDePlan(hallazgos: List<DienteHallazgo>, planes: List<PlanAbierto>): List<PiezaDePlan> {
    val porId = planes.associateBy { it.id }
    return hallazgos.mapNotNull { h ->
        if (h.estado != "Pendiente") return@mapNotNull null
        val t = h.tratamientoId?.let { porId[it] } ?: return@mapNotNull null
        if (t.estado in PLAN_CERRADO || t.modalidad == "Consulta") return@mapNotNull null
        val proc = t.procedimientoId ?: return@mapNotNull null
        // Lo de hoy nunca pasa de lo que todavía debe (ya abonó en visitas anteriores).
        val unit = precioPiezaPlan(t)
        val precio = saldoPlan(t)?.let { minOf(unit, it) } ?: unit
        PiezaDePlan(h.id, h.diente, proc, t.nombre, precio, tratamientoId = t.id, enCurso = t.sesionesCompletadas > 0)
    }.sortedBy { it.diente }
}

/** Lo que quedó «para otra cita» (pieza + servicio), para ofrecer agendar. */
data class PendientePuntual(val diente: String, val nombre: String)

/** Una cita que la atención dejó en la agenda (paso de la secuencia, o la próxima visita de lo que continúa). */
data class PasoQueSigue(
    val citaId: String, val nombre: String, val fecha: String, val hora: String?,
    val confirmada: Boolean, val continua: Boolean = false,
)

data class ResultadoPuntual(
    val resumen: String, val total: Double, val consulta: Double,
    val pendientes: List<PendientePuntual> = emptyList(),
    /** Lo que se trabajó hoy y CONTINÚA en otra cita. */
    val enCurso: List<PendientePuntual> = emptyList(),
    /** Lo que ya quedó agendado solo: falta confirmar la hora con el paciente. */
    val siguientes: List<PasoQueSigue> = emptyList(),
    /** Lo de esta atención que ya estaba cobrado (se volvió a atender una cita revertida). */
    val yaCobrado: Double = 0.0,
) {
    /** Todo lo de hoy fue «continúa»: la pieza no quedó realizada. */
    val soloContinua: Boolean get() = enCurso.isNotEmpty() && resumen.split(" · ").all { it.endsWith("continúa)") }

    val porCobrar: Double get() = kotlin.math.round((total + consulta) * 100) / 100
}

/** Una pieza pendiente de antes con el servicio que la resuelve: un toque = «hoy». */
data class PendienteDeAntes(
    val diente: String, val procedimientoId: String, val nombre: String,
    val filaId: String = "",
    /** Paso de una secuencia: su precio en cadena (0 = incluido); null = el de lista. */
    val precioSugerido: Double? = null,
    val secuenciaSesionId: String? = null,
)

/** El genérico de un servicio (él mismo si no es una opción). Gemelo de `genericoDe` (web). */
fun genericoDe(id: String, servicios: List<ProcedimientoRef>): String = servicios.find { it.id == id }?.varianteDe ?: id

/** Las opciones del servicio (o de su genérico): «¿Cuál?» al atender. Gemelo de `opcionesDe` (web). */
fun opcionesDe(id: String, servicios: List<ProcedimientoRef>): List<ProcedimientoRef> {
    if (id.isEmpty()) return emptyList()
    val g = genericoDe(id, servicios)
    return servicios.filter { it.varianteDe == g }
}

/** Genérico con opciones: sin precio hasta elegir cuál (no se propone uno que quizá no corresponde). */
fun precioPorDefinir(id: String, servicios: List<ProcedimientoRef>): Boolean =
    opcionesDe(id, servicios).isNotEmpty() && servicios.find { it.id == id }?.varianteDe == null

private val RE_MARCA_SECUENCIA = Regex("\\[secuencia:([0-9a-f-]{36}):([0-9a-f-]{36})\\]")
private val RE_MARCA_CONTINUA = Regex("\\[continua:([0-9a-f-]{36})\\]")

/** La cita es un paso de secuencia: qué sesión lo originó, qué servicio es y su rótulo. */
data class PasoEnNota(val sesionId: String, val procedimientoId: String, val rotulo: String)

/** Gemelo de `pasoDeSecuenciaEnNota` (lib/viene-a.ts). */
fun pasoDeSecuenciaEnNota(notas: String?): PasoEnNota? {
    val t = notas ?: return null
    val m = RE_MARCA_SECUENCIA.find(t) ?: return null
    val rotulo = t.substring(0, m.range.first).replace(Regex("^⛓️\\s*"), "")
        .replace(Regex("\\.?\\s*Sigue en la secuencia.*$"), "").replace(Regex("\\s*—\\s*$"), "").trim()
    return PasoEnNota(m.groupValues[1], m.groupValues[2], rotulo.ifEmpty { "Paso de la secuencia" })
}

/** La cita es la próxima visita de un servicio que continúa: qué plan sigue y su rótulo. */
data class ContinuaEnNota(val tratamientoId: String, val rotulo: String)

/** Gemelo de `continuaEnNota` (lib/viene-a.ts). */
fun continuaEnNota(notas: String?): ContinuaEnNota? {
    val t = notas ?: return null
    val m = RE_MARCA_CONTINUA.find(t) ?: return null
    val rotulo = t.substring(0, m.range.first).replace(Regex("^↻\\s*"), "")
        .replace(Regex("\\.?\\s*Continúa el servicio.*$"), "").replace(Regex("\\s*—\\s*$"), "").trim()
    return ContinuaEnNota(m.groupValues[1], rotulo.ifEmpty { "Servicio en curso" })
}

/**
 * Cómo se muestra la nota de la cita arriba de «🦷 Atender»: al odontólogo se le
 * dice el paso y la pieza, no la marca interna. Gemelo de `rotuloNotaCita` (web).
 */
fun rotuloNotaCita(notas: String): String {
    pasoDeSecuenciaEnNota(notas)?.let { return "⛓️ ${it.rotulo}" }
    continuaEnNota(notas)?.let { return "↻ ${it.rotulo} (continúa)" }
    val t = notas.trim()
    return if (Regex("^(viene a|motivo)\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(t)) t else "Motivo: $t"
}

/** Días válidos para «Vuelve en»: entero de 1 a 365. Gemelo de `diasDeVuelta` (web). */
fun diasDeVuelta(v: String): Int? = v.trim().toIntOrNull()?.takeIf { it in 1..365 }

private val NO_SE_TRATA = Regex("existente|realizad", RegexOption.IGNORE_CASE)

/**
 * Lo que quedó pendiente de antes (otra cita, o una revisión sin plan): las
 * piezas Pendientes SUELTAS (sin tratamiento ni sesión) con un servicio que las
 * resuelve. Gemelo de `pendientesDeAntes` en components/odontologia/AtencionPuntual.tsx.
 */
fun pendientesDeAntes(
    hallazgos: List<DienteHallazgo>, catalogo: List<HallazgoDental>, servicios: List<ProcedimientoRef>,
): List<PendienteDeAntes> {
    val porId = catalogo.associateBy { it.id }
    val out = mutableListOf<PendienteDeAntes>()
    for (h in hallazgos) {
        if (h.estado != "Pendiente" || h.tratamientoId != null || h.sesionId != null) continue
        val cat = porId[h.hallazgoId] ?: continue
        if (cat.marcaAusente || NO_SE_TRATA.containsMatchIn(cat.nombre)) continue
        val s = cat.procedimientoId?.let { id -> servicios.find { it.id == id } }
            ?: buscarProcedimientoSugerido(cat.nombre, servicios) ?: continue
        if (out.any { it.diente == h.diente && it.procedimientoId == s.id }) continue
        out.add(PendienteDeAntes(h.diente, s.id, s.nombre, filaId = h.id, precioSugerido = h.precioSugerido, secuenciaSesionId = h.secuenciaSesionId))
    }
    return out
}

/** "36 · Resina, Boca · Profilaxis" — lo que queda para otra cita. */
fun textoPendientes(p: List<PendientePuntual>): String =
    p.joinToString(", ") { "${if (it.diente == BOCA) "Boca" else it.diente} · ${it.nombre}" }

/** Éxito con datos, o el mensaje del servidor. */
sealed interface RespuestaPuntual<out T> {
    data class Ok<T>(val valor: T) : RespuestaPuntual<T>
    data class Error(val mensaje: String, val codigo: String? = null) : RespuestaPuntual<Nothing>
}

const val BOCA = "BOCA"

object AtencionPuntualRepo {
    private val http = crearHttpClient()

    // ── Puras (testeables sin red) ───────────────────────────────────────────

    internal fun cuerpoRegistrar(
        citaId: String, items: List<ItemPuntual>, terapeutaId: String?, nota: String,
        cobrarConsulta: Boolean, idempotencia: String,
    ): JsonObject = buildJsonObject {
        put("citaId", citaId)
        if (!terapeutaId.isNullOrBlank()) put("terapeutaId", terapeutaId)
        put("nota", nota.trim())
        put("cobrarConsulta", cobrarConsulta)
        // Sin piezas: vino, se lo revisó y no se le hizo nada → se cierra como consulta.
        if (items.isEmpty()) put("soloConsulta", true)
        put("idempotency_key", idempotencia)
        putJsonArray("items") {
            items.forEach { it2 ->
                addJsonObject {
                    put("diente", it2.diente)
                    put("procedimientoId", it2.procedimientoId)
                    put("precio", it2.precio)
                    if (it2.pendiente) put("pendiente", true)
                    if (it2.caras.isNotEmpty() && it2.diente != BOCA) putJsonArray("caras") { ordenarCaras(it2.caras).forEach { c -> add(JsonPrimitive(c)) } }
                    if (it2.filaId != null) put("filaId", it2.filaId)
                    if (it2.sinCosto && it2.filaId == null && !it2.pendiente && it2.precio == 0.0) put("sinCosto", true)
                    if (it2.sustituyeFilaId != null && it2.filaId == null && !it2.pendiente) put("sustituyeFilaId", it2.sustituyeFilaId)
                    val sigue = it2.continua && !it2.pendiente
                    if (sigue) put("continua", true)
                    if (sigue && it2.filaId == null) put("abonoHoy", it2.abonoHoy)
                    if (sigue && it2.vuelveEnDias != null) put("vuelveEnDias", it2.vuelveEnDias)
                }
            }
        }
    }

    internal fun parsearResultado(o: JsonObject): ResultadoPuntual {
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
        val pendientes = (o["pendientes"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            val d = (p["diente"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            PendientePuntual(d, (p["nombre"] as? JsonPrimitive)?.contentOrNull ?: "")
        }
        fun piezas(k: String) = (o[k] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            val d = (p["diente"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            PendientePuntual(d, (p["nombre"] as? JsonPrimitive)?.contentOrNull ?: "")
        }
        val siguientes = (o["siguientes"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
            val p = e as? JsonObject ?: return@mapNotNull null
            fun t(k: String) = (p[k] as? JsonPrimitive)?.contentOrNull
            PasoQueSigue(
                citaId = t("citaId")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                nombre = t("nombre") ?: "Siguiente paso", fecha = t("fecha") ?: return@mapNotNull null,
                hora = t("hora")?.take(5), confirmada = t("confirmada") == "true", continua = t("continua") == "true",
            )
        }
        return ResultadoPuntual(
            resumen = s("resumen") ?: "",
            total = s("total")?.toDoubleOrNull() ?: 0.0,
            consulta = s("consulta")?.toDoubleOrNull() ?: 0.0,
            pendientes = pendientes,
            enCurso = piezas("enCurso"),
            siguientes = siguientes,
            yaCobrado = s("yaCobrado")?.toDoubleOrNull() ?: 0.0,
        )
    }

    internal fun mensajeError(cuerpo: String?, status: Int): Pair<String, String?> {
        val o = cuerpo?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        fun s(k: String) = (o?.get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        return (s("causa") ?: s("error") ?: "No se pudo completar (HTTP $status).") to s("codigo")
    }

    // ── Red ──────────────────────────────────────────────────────────────────

    private suspend fun post(ruta: String, cuerpo: JsonObject): RespuestaPuntual<JsonObject> {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull()
            ?: return RespuestaPuntual.Error("Tu sesión expiró. Vuelve a entrar.")
        return try {
            val resp = http.post("${Supabase.SITE_URL}$ruta") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }
            val texto = runCatching { resp.bodyAsText() }.getOrNull()
            if (resp.status.value in 200..299) {
                RespuestaPuntual.Ok(texto?.let { runCatching { kotlinx.serialization.json.Json.parseToJsonElement(it).jsonObject }.getOrNull() } ?: JsonObject(emptyMap()))
            } else {
                val (msg, cod) = mensajeError(texto, resp.status.value)
                RespuestaPuntual.Error(msg, cod)
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            RespuestaPuntual.Error("Sin conexión: no se registró. Vuelve a intentarlo.")
        }
    }

    /** Registra la atención. Con la misma [idempotencia] un reintento no duplica. */
    suspend fun registrar(
        citaId: String, items: List<ItemPuntual>, terapeutaId: String?, nota: String,
        cobrarConsulta: Boolean, idempotencia: String,
    ): RespuestaPuntual<ResultadoPuntual> =
        when (val r = post("/api/staff/atencion-puntual", cuerpoRegistrar(citaId, items, terapeutaId, nota, cobrarConsulta, idempotencia))) {
            is RespuestaPuntual.Ok -> RespuestaPuntual.Ok(parsearResultado(r.valor))
            is RespuestaPuntual.Error -> r
        }

    /** Los planes del paciente (por id), para ofrecer sus piezas pendientes. Vacío si falla. */
    suspend fun planes(ids: List<String>): List<PlanAbierto> {
        if (ids.isEmpty()) return emptyList()
        return try {
            Supabase.client.postgrest["tratamientos"]
                .select(Columns.list("id, estado, modalidad, precio_unitario, precio_acordado, cantidad_unidades, precio_por_sesion, procedimiento_id, sesiones_completadas, pagos:pagos_tratamiento(monto), procedimiento:procedimientos(nombre)")) {
                    filter { isIn("id", ids) }
                }
                .decodeList<JsonObject>()
                .mapNotNull { o ->
                    fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
                    PlanAbierto(
                        id = s("id") ?: return@mapNotNull null,
                        estado = s("estado") ?: "",
                        modalidad = s("modalidad"),
                        precioUnitario = s("precio_unitario")?.toDoubleOrNull(),
                        precioAcordado = s("precio_acordado")?.toDoubleOrNull(),
                        cantidadUnidades = s("cantidad_unidades")?.toDoubleOrNull(),
                        precioPorSesion = s("precio_por_sesion")?.toDoubleOrNull(),
                        procedimientoId = s("procedimiento_id"),
                        nombre = ((o["procedimiento"] as? JsonObject)?.get("nombre") as? JsonPrimitive)?.contentOrNull ?: "Plan",
                        sesionesCompletadas = s("sesiones_completadas")?.toIntOrNull() ?: 0,
                        pagado = (o["pagos"] as? kotlinx.serialization.json.JsonArray).orEmpty().sumOf { e ->
                            ((e as? JsonObject)?.get("monto") as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0
                        },
                    )
                }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) { emptyList() }
    }

    /**
     * Confirma la hora de una cita que la atención dejó agendada sola (el día ya
     * lo fijó la secuencia o el «vuelve en N días»). Como la web: reprogramar + confirmar.
     */
    suspend fun confirmarHora(citaId: String, fecha: String, hora: String): RespuestaPuntual<Unit> =
        when (val r = post("/api/staff/cita/reprogramar", buildJsonObject {
            put("citaId", citaId); put("fecha", fecha); put("hora", hora.take(5)); put("confirmar", true)
        })) {
            is RespuestaPuntual.Ok -> RespuestaPuntual.Ok(Unit)
            is RespuestaPuntual.Error -> r
        }

    /** Cobra todo lo pendiente de la atención. Devuelve lo cobrado. */
    suspend fun cobrar(citaId: String, metodo: String, idempotencia: String): RespuestaPuntual<Double> =
        when (val r = post("/api/staff/atencion-puntual/cobrar", buildJsonObject {
            put("citaId", citaId); put("metodo", metodo); put("idempotency_key", idempotencia)
        })) {
            is RespuestaPuntual.Ok -> RespuestaPuntual.Ok((r.valor["cobrado"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0)
            is RespuestaPuntual.Error -> r
        }
}

/**
 * La cita dental de tratamiento SIN tratamiento ni sesión («cita directa»): se
 * atiende con «🦷 Atender» igual que el diagnóstico (gemelo de la web).
 */
fun esCitaDentalDirecta(tipo: String?, tratamientoId: String?, sesionId: String?, dental: Boolean): Boolean =
    dental && tipo == "Sesión" && tratamientoId == null && sesionId == null
