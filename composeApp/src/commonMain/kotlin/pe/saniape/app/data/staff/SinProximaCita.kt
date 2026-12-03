package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/**
 * «📋 SIN PRÓXIMA CITA» (02/12/2026) — el panel de la agenda con los pacientes
 * que cancelaron y nadie les buscó otra fecha, y los que dejaron el tratamiento
 * a medias. La app NO lo calcula: lo trae de la web (GET /api/staff/sin-proxima-cita,
 * lógica en lib/sin-proxima-cita.ts), igual que el panel de la web. El mensaje de
 * WhatsApp también viene escrito; aquí solo se arma el enlace con el número.
 */
data class ItemSinProxima(
    /** "cancelada" | "tratamiento" */
    val tipo: String,
    val refId: String,
    val pacienteId: String,
    val pacienteNombre: String,
    val telefono: String?,
    /** Cancelada: la fecha de la cita. A medias: la última atención. */
    val fecha: String,
    val hora: String?,
    val diasSin: Int?,
    val tratamientoId: String?,
    val servicio: String?,
    val quedan: Int?,
    val completadas: Int?,
    val totales: Int?,
    val terapeutaId: String?,
    val especialidadId: String?,
    val sedeId: String?,
    val tipoCita: String?,
    val mensaje: String,
) {
    val esCancelada: Boolean get() = tipo == "cancelada"
}

data class SinProxima(val items: List<ItemSinProxima>, val total: Int)

private fun JsonObject.s(k: String): String? = when (val v = this[k]) {
    is JsonPrimitive -> v.contentOrNull?.takeIf { it != "null" }
    else -> null
}
private fun JsonObject.i(k: String): Int? = s(k)?.toDoubleOrNull()?.toInt()

/** Lee la respuesta del endpoint. null = no se entendió. */
fun parsearSinProxima(o: JsonObject?): SinProxima? {
    if (o == null) return null
    val arr = o["items"] as? JsonArray ?: return null
    val items = arr.mapNotNull { e ->
        val it = e as? JsonObject ?: return@mapNotNull null
        ItemSinProxima(
            tipo = it.s("tipo") ?: return@mapNotNull null,
            refId = it.s("refId") ?: return@mapNotNull null,
            pacienteId = it.s("pacienteId") ?: return@mapNotNull null,
            pacienteNombre = it.s("pacienteNombre") ?: "—",
            telefono = it.s("telefono"),
            fecha = it.s("fecha") ?: "",
            hora = it.s("hora")?.take(5),
            diasSin = it.i("diasSin"),
            tratamientoId = it.s("tratamientoId"),
            servicio = it.s("servicio"),
            quedan = it.i("quedan"),
            completadas = it.i("completadas"),
            totales = it.i("totales"),
            terapeutaId = it.s("terapeutaId"),
            especialidadId = it.s("especialidadId"),
            sedeId = it.s("sedeId"),
            tipoCita = it.s("tipoCita"),
            mensaje = it.s("mensaje") ?: "",
        )
    }
    return SinProxima(items, o.i("total") ?: items.size)
}

/** La segunda línea de cada fila (la MISMA frase que la web, components/citas/SinProximaCita.tsx). */
fun detalleSinProxima(it: ItemSinProxima, fechaCorta: (String) -> String, hora12: (String) -> String): String =
    if (it.esCancelada) buildString {
        append("Canceló su cita del ${fechaCorta(it.fecha)}")
        it.hora?.let { h -> append(" · ${hora12(h)}") }
        it.servicio?.let { s -> append(" · $s") }
    } else buildString {
        it.servicio?.let { s -> append("$s · ") }
        append("${it.completadas ?: 0}/${it.totales ?: 0} sesiones · ")
        append(if (it.quedan == 1) "le queda 1" else "le quedan ${it.quedan ?: 0}")
        it.diasSin?.let { d -> append(" · $d días sin venir") }
    }

/** «📅 Agendar»: tipo de la cita nueva (una sesión del plan, o lo mismo que se canceló). */
fun tipoParaAgendar(it: ItemSinProxima): String = when {
    !it.esCancelada -> "Sesión"
    else -> it.tipoCita ?: "Sesión"
}

/**
 * Ficha (03/12/2026, gemela de quedanSinCita de la web): «📅 Le quedan N sesiones
 * y no tiene cita». Cuántas quedan, o null si no corresponde avisar.
 */
fun quedanSinCita(estado: String?, modalidad: String?, totalSesiones: Int?, completadas: Int?, hayCitaPorDelante: Boolean): Int? {
    val total = totalSesiones ?: 0
    val hechas = completadas ?: 0
    if (estado != "Activo" || modalidad == "Consulta" || total <= 0 || hechas >= total || hayCitaPorDelante) return null
    return total - hechas
}

object SinProximaRepo {
    private val http = crearHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    /** null = sin red o sin permiso (el panel simplemente no sale). */
    suspend fun cargar(hoy: String, sede: FiltroSede?): SinProxima? {
        val tk = token() ?: return null
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/sin-proxima-cita") {
                header("Authorization", "Bearer $tk")
                parameter("hoy", hoy)
                sede?.let { s ->
                    parameter("sede", s.sedeId)
                    s.principalId?.let { p -> parameter("principal", p) }
                }
            }
            if (resp.status.value !in 200..299) null
            else parsearSinProxima(runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** «Quitar» de la lista. true = quedó quitado. */
    suspend fun quitar(item: ItemSinProxima): Boolean {
        val tk = token() ?: return false
        return try {
            val resp = http.post("${Supabase.SITE_URL}/api/staff/sin-proxima-cita") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("tipo", item.tipo); put("refId", item.refId) }.toString())
            }
            resp.status.value in 200..299
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}
