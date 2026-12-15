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
 * 💰 LO QUE DEBE UN PACIENTE (García 15/12/2026: «cuando lo busco para agendar, que me
 * diga que debe»): tratamientos + compras de productos a cuenta, y cuántas compras no
 * se llevó. Lo calcula el servidor (`GET /api/staff/paciente/deuda`, gemelo de
 * lib/ventas-a-cuenta de la web); aquí solo se lee y se arma el aviso.
 */
@Serializable
data class DeudaPaciente(
    val tratamientos: Double = 0.0,
    val productos: Double = 0.0,
    val total: Double = 0.0,
    val compras: Int = 0,
    val porRecoger: Int = 0,
)

private val jsonDeuda = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

fun parsearDeudaPaciente(cuerpo: String): DeudaPaciente? =
    runCatching { jsonDeuda.decodeFromString(DeudaPaciente.serializer(), cuerpo) }.getOrNull()

/**
 * «Debe S/ 120.00 (S/ 50.00 en productos) · 1 compra por recoger». null si no hay
 * nada que avisar. Mismo texto que `avisoDeuda` de la web.
 */
fun DeudaPaciente.aviso(dinero: (Double) -> String): String? {
    val partes = mutableListOf<String>()
    if (total > 0.005) {
        val detalle = when {
            productos > 0.005 && tratamientos > 0.005 -> " (${dinero(productos)} en productos)"
            productos > 0.005 -> " en productos"
            else -> ""
        }
        partes += "Debe ${dinero(total)}$detalle"
    }
    if (porRecoger > 0) partes += "$porRecoger ${if (porRecoger == 1) "compra" else "compras"} por recoger"
    return partes.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

object DeudaPacienteRepo {
    private val http = crearHttpClient()

    suspend fun cargar(pacienteId: String): DeudaPaciente? {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull() ?: return null
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/paciente/deuda?id=$pacienteId") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.isSuccess()) parsearDeudaPaciente(resp.bodyAsText()) else null
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("SaniaDeuda: no se pudo leer la deuda — ${e.message}")
            null
        }
    }
}
