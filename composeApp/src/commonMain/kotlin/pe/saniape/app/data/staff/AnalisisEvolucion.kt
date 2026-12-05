package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// «💡 Analizar evolución» (04/12/2026, plan Plus) — gemelo de
// components/ai/AnalizarEvolucion.tsx. Junto al aviso «Le quedan N sesiones»,
// la IA lee el avance y la evolución del plan y SUGIERE alta / ampliar N /
// reevaluar con el porqué. El profesional decide. POST /api/ai/analizar-evolucion.
// ─────────────────────────────────────────────────────────────────────────────

/** 'alta' | 'ampliar' | 'reevaluar'. [sesiones] solo con «ampliar» (1–20). */
data class AnalisisEvolucion(val sugerencia: String, val sesiones: Int?, val porque: String)

object AnalisisEvolucionRepo {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = crearHttpClient()

    /** Gemelo de `textoSugerenciaEvolucion` (lib/renovacion-aviso.ts). */
    fun textoSugerencia(a: AnalisisEvolucion): String = when (a.sugerencia) {
        "alta" -> "Sugiere: dar de alta"
        "ampliar" -> a.sesiones?.let { "Sugiere: ampliar $it ${if (it == 1) "sesión" else "sesiones"}" } ?: "Sugiere: ampliar"
        else -> "Sugiere: reevaluar"
    }

    /** null en el error = lo que dijo el servidor (o el aviso genérico). */
    internal fun parsear(status: Int, texto: String?): Pair<AnalisisEvolucion?, String?> {
        val o = texto?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
        val a = o?.get("analisis") as? JsonObject
        if (status in 200..299 && a != null) {
            val sug = a.str("sugerencia") ?: "reevaluar"
            return AnalisisEvolucion(
                sugerencia = sug,
                sesiones = (a["sesiones"] as? JsonPrimitive)?.intOrNull?.takeIf { sug == "ampliar" && it > 0 },
                porque = a.str("porque") ?: "",
            ) to null
        }
        return null to (o?.str("error") ?: "No se pudo analizar la evolución.")
    }

    suspend fun analizar(tratamientoId: String): Pair<AnalisisEvolucion?, String?> = try {
        val tk = Supabase.client.auth.currentSessionOrNull()?.accessToken
            ?: return null to "Tu sesión expiró. Vuelve a entrar."
        val resp = http.post("${Supabase.SITE_URL}/api/ai/analizar-evolucion") {
            header("Authorization", "Bearer $tk")
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("tratamientoId", tratamientoId) }.toString())
        }
        parsear(resp.status.value, runCatching { resp.bodyAsText() }.getOrNull())
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        null to "El asistente de IA no está disponible en este momento. Inténtalo en unos minutos."
    }
}
