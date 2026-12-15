package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/**
 * 🏆 META DEL MES en el Inicio «Negocio» (15/12/2026). La web ya la tenía (INHALA:
 * premio por bloques de venta del mes, `GET /api/staff/caja/meta-mes`); la app no
 * la mostraba en ningún lado. El servidor decide todo (venta, bloque, cuánto
 * falta); aquí solo se lee y se arma el texto. Sin meta configurada → no se ve.
 */
@Serializable
data class MetaDelMes(
    val activa: Boolean = false,
    val necesitaSede: Boolean = false,
    val nombre: String = "",
    val progreso: Int = 0,
    val premioActual: Double = 0.0,
    val premioSiguiente: Double? = null,
    val ultimo: Boolean = false,
    // Solo llegan a quien ve la caja.
    val venta: Double? = null,
    val falta: Double? = null,
    val siguiente: Double? = null,
)

private val jsonMeta = Json { ignoreUnknownKeys = true; coerceInputValues = true }

fun parsearMetaDelMes(cuerpo: String): MetaDelMes? =
    runCatching { jsonMeta.decodeFromString(MetaDelMes.serializer(), cuerpo) }.getOrNull()

/** Se muestra solo si la clínica la configuró y hay una sede elegida. */
fun MetaDelMes.visible(): Boolean = activa && !necesitaSede

/** La línea principal: «S/ 7,510 de S/ 26,000 · faltan S/ 18,490», o el % si no se ven montos. */
fun MetaDelMes.lineaAvance(dinero: (Double) -> String): String {
    if (ultimo) return "¡Llegaron al último bloque!"
    val v = venta; val s = siguiente; val f = falta
    return if (v != null && s != null && f != null) "${dinero(v)} de ${dinero(s)} · faltan ${dinero(f)}"
    else "$progreso% del siguiente bloque"
}

/** El premio: lo ganado y lo que viene, por persona. */
fun MetaDelMes.lineaPremio(dinero: (Double) -> String): String? {
    val ganado = premioActual.takeIf { it > 0.005 }?.let { "Ganado: ${dinero(it)} c/u" }
    val viene = premioSiguiente?.takeIf { it > 0.005 && !ultimo }?.let { "siguiente: ${dinero(it)} c/u" }
    return listOfNotNull(ganado, viene).joinToString(" · ").ifBlank { null }
}

object MetaDelMesRepo {
    private val http = crearHttpClient()

    suspend fun cargar(sedeId: String?): MetaDelMes? {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull() ?: return null
        val sede = sedeId?.takeIf { it.isNotBlank() }?.let { "?sede=$it" }.orEmpty()
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/caja/meta-mes$sede") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.isSuccess()) parsearMetaDelMes(resp.bodyAsText())
            else { println("SaniaMetaMes: caja/meta-mes respondió ${resp.status.value}"); null }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("SaniaMetaMes: no se pudo leer la meta del mes — ${e.message}")
            null
        }
    }
}
