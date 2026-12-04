package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient
import pe.saniape.app.tutoriales.mensajeError

// ─────────────────────────────────────────────────────────────────────────────
// HORARIO POR FECHAS («rol del mes») en la app (04/12/2026). Gemelo de la web:
// lib/horario-fechas.ts (reglas) y /api/staff/profesional/rol (lee y edita).
//
// Un profesional con `terapeutas.horario_modo = 'fechas'` atiende SOLO las fechas de
// `horarios_fecha`; su semanal queda en pausa (activo=false). Por eso los lectores de la
// app (disponibilidad, «Horarios del día», próximo control) SUMAN los turnos de la fecha
// que miran: sin eso lo veían sin horario.
// ─────────────────────────────────────────────────────────────────────────────

@Serializable
data class TurnoRol(val id: String? = null, val fecha: String, val horaInicio: String, val horaFin: String, val sedeId: String? = null)

@Serializable
data class AvisoRol(val ultima: String = "", val titulo: String = "", val cuerpo: String = "")

/** Respuesta de GET/POST `/api/staff/profesional/rol`. */
@Serializable
data class RolMes(
    val hoy: String = "",
    val mes: String = "",
    val nombreMes: String = "",
    val mesSiguiente: String = "",
    val nombreMesSiguiente: String = "",
    val filas: List<TurnoRol> = emptyList(),
    val proximas: String = "",
    val porAcabar: AvisoRol? = null,
    val puedeEditar: Boolean = false,
    val multiSede: Boolean = false,
    val sedes: List<SedeHorario> = emptyList(),
    val sedeDefectoId: String? = null,
    val rangoTurno: RangoTurno? = null,
    // Lo que dicen las escrituras.
    val agregadas: Int? = null,
    val saltadas: Int? = null,
    val copiadas: Int? = null,
    val yaEstaban: Int? = null,
    val sinEquivalente: List<String> = emptyList(),
) {
    fun delDia(fecha: String): List<TurnoRol> = filas.filter { it.fecha == fecha }.sortedBy { it.horaInicio }
    fun nombreSede(id: String?): String? = sedes.firstOrNull { it.id == id }?.nombre
}

private val MESES_CORTOS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** «jue 3 dic» (gemelo de fechaCortaRol). */
fun fechaCortaRol(fecha: String): String = runCatching {
    val d = LocalDate.parse(fecha.take(10))
    "${(diaCorto(fecha.take(10)) ?: "").lowercase()} ${d.dayOfMonth} ${MESES_CORTOS[d.monthNumber - 1]}"
}.getOrDefault(fecha)

/** Las semanas del mes 'AAAA-MM' (lunes a domingo); null = casilla de otro mes (gemelo de semanasDelMes). */
fun semanasDelMes(mes: String): List<List<String?>> {
    val a = mes.take(4).toIntOrNull() ?: return emptyList()
    val m = mes.drop(5).take(2).toIntOrNull() ?: return emptyList()
    val primero = LocalDate(a, m, 1)
    val dias = (28..31).last { runCatching { LocalDate(a, m, it) }.isSuccess }
    val hueco = primero.dayOfWeek.ordinal // lunes = 0
    val celdas = MutableList<String?>(hueco) { null }
    for (d in 1..dias) celdas += "$mes-${d.toString().padStart(2, '0')}"
    while (celdas.size % 7 != 0) celdas += null
    return celdas.chunked(7)
}

/** Las fechas del mes que caen en ese día corto ("Jue"), desde [desde] (tocar «Jue» = todos los jueves). */
fun fechasDelDiaEnMes(mes: String, dia: String, desde: String): List<String> =
    semanasDelMes(mes).flatten().filterNotNull().filter { diaCorto(it) == dia && it >= desde }

object RolFechasRepo {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    private val http by lazy { crearHttpClient() }

    sealed class R {
        data class Ok(val rol: RolMes) : R()
        data class Error(val mensaje: String, val status: Int = 0) : R()
    }

    internal fun interpretar(status: Int, cuerpo: String): R {
        if (status in 200..299) {
            return runCatching { R.Ok(json.decodeFromString(RolMes.serializer(), cuerpo)) }
                .getOrElse { R.Error("Respuesta inesperada del servidor.", status) }
        }
        return R.Error(mensajeError(cuerpo) ?: when (status) {
            403 -> "No tienes acceso a este horario."
            401 -> "Tu sesión expiró. Vuelve a entrar."
            404 -> "Esta función todavía no está disponible. Edita el rol en la web."
            else -> "No se pudo guardar el rol."
        }, status)
    }

    private fun url() = "${Supabase.SITE_URL}/api/staff/profesional/rol"

    private suspend fun llamar(bloque: suspend (String) -> R): R {
        val tk = Supabase.client.auth.currentSessionOrNull()?.accessToken ?: return R.Error("Tu sesión expiró. Vuelve a entrar.", 401)
        return try { bloque(tk) } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) { R.Error("Sin conexión. Revisa tu internet.") }
    }

    suspend fun cargar(terapeutaId: String, mes: String? = null): R = llamar { tk ->
        val r = http.get(url()) {
            header("Authorization", "Bearer $tk"); parameter("terapeutaId", terapeutaId)
            if (mes != null) parameter("mes", mes)
        }
        interpretar(r.status.value, r.bodyAsText())
    }

    private suspend fun post(terapeutaId: String, cuerpo: JsonObject): R = llamar { tk ->
        val r = http.post(url()) {
            header("Authorization", "Bearer $tk"); parameter("terapeutaId", terapeutaId)
            contentType(ContentType.Application.Json); setBody(cuerpo.toString())
        }
        interpretar(r.status.value, r.bodyAsText())
    }

    /** Un turno en varias fechas (las elegidas en el calendario). */
    suspend fun agregar(terapeutaId: String, fechas: List<String>, inicio: String, fin: String, sedeId: String?): R =
        post(terapeutaId, buildJsonObject {
            put("accion", "agregar"); put("horaInicio", inicio); put("horaFin", fin)
            put("fechas", buildJsonArray { fechas.forEach { add(JsonPrimitive(it)) } })
            if (sedeId != null) put("sedeId", sedeId)
        })

    suspend fun quitar(terapeutaId: String, turnoId: String): R =
        post(terapeutaId, buildJsonObject { put("accion", "quitar"); put("id", turnoId) })

    /** Copia [mes] al siguiente (1.er jueves → 1.er jueves); la respuesta ya trae el mes destino. */
    suspend fun copiar(terapeutaId: String, mes: String): R =
        post(terapeutaId, buildJsonObject { put("accion", "copiar"); put("mes", mes) })

    /**
     * Los turnos de ESA fecha de quienes atienden por fechas: terapeuta → [(inicio, fin, sede)].
     * Solo cuenta si su modo es 'fechas' (si volvió a semanal, sus fechas viejas no valen). Ante
     * cualquier fallo, vacío: el rol nunca tumba la agenda (gemelo de leerFranjasDeFecha).
     */
    suspend fun delDia(fecha: String, ids: List<String>? = null): Map<String, List<TurnoRol>> = runCatching {
        if (ids != null && ids.isEmpty()) return emptyMap()
        Supabase.client.postgrest["horarios_fecha"]
            .select(Columns.raw("terapeuta_id, fecha, hora_inicio, hora_fin, sede_id, terapeutas!inner(horario_modo)")) {
                filter {
                    eq("fecha", fecha.take(10)); eq("terapeutas.horario_modo", "fechas")
                    if (ids != null) isIn("terapeuta_id", ids)
                }
            }
            .decodeList<JsonObject>()
            .mapNotNull { o ->
                fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
                val t = s("terapeuta_id") ?: return@mapNotNull null
                t to TurnoRol(null, fecha.take(10), s("hora_inicio") ?: return@mapNotNull null, s("hora_fin") ?: return@mapNotNull null, s("sede_id"))
            }
            .groupBy({ it.first }, { it.second })
    }.getOrDefault(emptyMap())

    /** Los turnos por fecha de UN profesional entre dos fechas (para el próximo control). */
    suspend fun deProfesional(terapeutaId: String, desde: String, hasta: String): List<TurnoRol>? = runCatching {
        Supabase.client.postgrest["horarios_fecha"]
            .select(Columns.list("fecha", "hora_inicio", "hora_fin", "sede_id")) {
                filter { eq("terapeuta_id", terapeutaId); gte("fecha", desde); lte("fecha", hasta) }
            }
            .decodeList<JsonObject>()
            .mapNotNull { o ->
                fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
                TurnoRol(null, s("fecha")?.take(10) ?: return@mapNotNull null, s("hora_inicio") ?: return@mapNotNull null, s("hora_fin") ?: return@mapNotNull null, s("sede_id"))
            }
    }.getOrNull()
}
