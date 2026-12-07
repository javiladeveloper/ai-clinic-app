package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/**
 * 📜 Aceptación de los términos de Sania (07/12/2026, gemelo de components/legal/AvisoTerminos.tsx).
 * GET /api/staff/legal/aceptacion → { pendiente, version, fecha } (pendiente solo para el Admin cuya
 * clínica no aceptó la versión actual). POST → el Admin acepta (fila nueva en aceptaciones_legales).
 * No bloquea nada: la clínica sigue trabajando aunque no acepte todavía.
 */
data class EstadoTerminos(val pendiente: Boolean, val version: String, val fecha: String)

/** Puro: el cuerpo del GET → estado (null si no se entiende). */
internal fun parsearEstadoTerminos(cuerpo: String): EstadoTerminos? = runCatching {
    val o = Json.parseToJsonElement(cuerpo) as? JsonObject ?: return null
    fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    EstadoTerminos((o["pendiente"] as? JsonPrimitive)?.booleanOrNull == true, s("version"), s("fecha"))
}.getOrNull()

object LegalRepo {
    private val http = crearHttpClient()
    private const val RUTA = "/api/staff/legal/aceptacion"

    private fun token(): String? = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull()

    /** El estado para quien mira. Cualquier fallo (sin red, servidor viejo) = nada pendiente. */
    suspend fun estado(): EstadoTerminos? {
        val tk = token() ?: return null
        return try {
            val r = http.get("${Supabase.SITE_URL}$RUTA") { header("Authorization", "Bearer $tk") }
            if (r.status.isSuccess()) parsearEstadoTerminos(r.bodyAsText()) else null
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Acepta la versión actual. null = listo; si no, el mensaje para mostrar. */
    suspend fun aceptar(): String? {
        val tk = token() ?: return "Tu sesión venció. Vuelve a entrar."
        return try {
            val r = http.post("${Supabase.SITE_URL}$RUTA") { header("Authorization", "Bearer $tk") }
            if (r.status.isSuccess()) null
            else runCatching { ((Json.parseToJsonElement(r.bodyAsText()) as? JsonObject)?.get("error") as? JsonPrimitive)?.contentOrNull }
                .getOrNull()?.takeIf { it.isNotBlank() } ?: "No se pudo registrar. Intenta de nuevo."
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { "Sin conexión. Intenta de nuevo." }
    }
}
