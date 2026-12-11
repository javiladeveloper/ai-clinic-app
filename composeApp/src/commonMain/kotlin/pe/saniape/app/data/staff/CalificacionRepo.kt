package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.VersionApp
import pe.saniape.app.data.crearHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// «Califícanos»: la encuesta PROPIA de Sania (estrellas al software y al soporte
// + comentario). El servidor decide cuándo toca (GET /api/staff/calificacion:
// a los 14 días de uso, 90 días después de responder, 7 si la cerró) y guarda
// la respuesta. Solo la ve el dueño de la plataforma.
//
// Es aparte de la reseña de Play Store / App Store (ver ResenaTienda): esa la
// dibuja la tienda y no deja ver el resultado.
// ─────────────────────────────────────────────────────────────────────────────

const val COMENTARIO_CALIFICACION_MAX = 1000

/** ¿Se puede enviar? El software es obligatorio; el soporte puede ir vacío (0). */
fun calificacionLista(software: Int, soporte: Int): Boolean = software in 1..5 && soporte in 0..5

/** Cuerpo del POST. `soporte` 0 = no lo calificó (nunca le escribió a soporte). */
fun cuerpoCalificacion(software: Int, soporte: Int, comentario: String, version: String): JsonObject = buildJsonObject {
    put("software", software)
    if (soporte in 1..5) put("soporte", soporte)
    val texto = comentario.trim().take(COMENTARIO_CALIFICACION_MAX)
    if (texto.isNotEmpty()) put("comentario", texto)
    put("origen", "app")
    put("version", version)
}

/** Lee `{ pedir: true }`. Cualquier otra cosa (error, otra forma) = no preguntar. */
fun parsearPedirCalificacion(cuerpo: String): Boolean = runCatching {
    (Json.parseToJsonElement(cuerpo).jsonObject["pedir"] as? JsonPrimitive)?.content == "true"
}.getOrDefault(false)

object CalificacionRepo {
    private val http by lazy { crearHttpClient() }
    private const val RUTA = "/api/staff/calificacion"

    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    /** ¿Toca mostrar la encuesta ahora? Ante cualquier fallo: no. */
    suspend fun tocaPedir(): Boolean {
        val tk = token() ?: return false
        return try {
            val resp = http.get("${Supabase.SITE_URL}$RUTA") { header("Authorization", "Bearer $tk") }
            resp.status.value in 200..299 && parsearPedirCalificacion(resp.bodyAsText())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /** Guarda la respuesta. Devuelve null si salió bien, o el mensaje para mostrar. */
    suspend fun enviar(software: Int, soporte: Int, comentario: String): String? =
        postear(cuerpoCalificacion(software, soporte, comentario, VersionApp.nombre))

    /** La cerró sin responder: el servidor la vuelve a ofrecer en una semana. */
    suspend fun omitir() {
        postear(buildJsonObject { put("omitir", true); put("origen", "app"); put("version", VersionApp.nombre) })
    }

    private suspend fun postear(cuerpo: JsonObject): String? {
        val tk = token() ?: return "Tu sesión expiró. Vuelve a entrar."
        return try {
            val resp = http.post("${Supabase.SITE_URL}$RUTA") {
                header("Authorization", "Bearer $tk"); contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }
            if (resp.status.value in 200..299) null
            else runCatching {
                (Json.parseToJsonElement(resp.bodyAsText()).jsonObject["error"] as? JsonPrimitive)?.content
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "No se pudo guardar tu calificación."
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            "Sin conexión. Revisa tu internet."
        }
    }
}
