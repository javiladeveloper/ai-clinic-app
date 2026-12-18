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
 * 💸 Cobros comprometidos (García 18/12/2026; gemelo de components/dashboard/
 * CobrosComprometidos.tsx). Compras a cuenta cuyo «paga el día…» es hoy o ya
 * pasó y siguen debiendo. La fecha se pone en la web al vender; aquí recepción
 * y el admin ven a quién escribirle, con el WhatsApp ya armado.
 *
 * El servidor (`GET /api/staff/cobros/comprometidos`) decide quién entra.
 */

/** `notificaciones.tipo` del aviso del día: es de quien cobra, no del profesional. */
const val TIPO_COBRO_COMPROMETIDO = "cobro_comprometido"

@Serializable
data class CobroComprometido(
    val ventaId: String = "",
    val pacienteId: String = "",
    val nombre: String = "Paciente",
    val celular: String? = null,
    val fecha: String = "",
    val saldo: Double = 0.0,
    /** Días de atraso (0 = hoy). */
    val atraso: Int = 0,
)

@Serializable
data class CobrosComprometidos(
    val hoy: List<CobroComprometido> = emptyList(),
    val vencidos: List<CobroComprometido> = emptyList(),
    val total: Double = 0.0,
    val clinica: String = "",
) {
    val todos: List<CobroComprometido> get() = hoy + vencidos
    val vacio: Boolean get() = hoy.isEmpty() && vencidos.isEmpty()
}

/** «1 hoy · 2 vencidos» (como la web). */
fun resumenCobrosComprometidos(c: CobrosComprometidos): String = listOfNotNull(
    c.hoy.size.takeIf { it > 0 }?.let { "$it hoy" },
    c.vencidos.size.takeIf { it > 0 }?.let { "$it ${if (it == 1) "vencido" else "vencidos"}" },
).joinToString(" · ")

/** «Hoy», «Venció ayer», «Venció hace 3 días». */
fun cuandoCobroComprometido(c: CobroComprometido): String = when (c.atraso) {
    0 -> "Hoy"
    1 -> "Venció ayer"
    else -> "Venció hace ${c.atraso} días"
}

/** El WhatsApp ya armado (mismo texto que lib/ventas-a-cuenta.ts → mensajeCobroComprometido). */
fun mensajeCobroComprometido(c: CobroComprometido, clinica: String, dinero: (Double) -> String): String {
    val nombre = c.nombre.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
    val cuando = if (c.atraso == 0) "hoy" else "hace unos días"
    return "Hola $nombre, te saludamos de $clinica. Te recordamos que $cuando quedamos en el pago de ${dinero(c.saldo)} de tu compra. ¿Te esperamos o prefieres pagar por Yape/transferencia? ¡Gracias!"
}

/** El profesional no ve el aviso de cobros en la campanita (la web lo filtra igual). */
fun notificacionVisible(tipo: String?, puedeCobrar: Boolean): Boolean =
    puedeCobrar || tipo != TIPO_COBRO_COMPROMETIDO

private val jsonCobros = Json { ignoreUnknownKeys = true; coerceInputValues = true }

fun parsearCobrosComprometidos(cuerpo: String): CobrosComprometidos? =
    runCatching { jsonCobros.decodeFromString(CobrosComprometidos.serializer(), cuerpo) }.getOrNull()

object CobrosComprometidosRepo {
    private val http = crearHttpClient()

    suspend fun cargar(): CobrosComprometidos? {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull() ?: return null
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/cobros/comprometidos") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.isSuccess()) parsearCobrosComprometidos(resp.bodyAsText())
            else { println("SaniaCobros: cobros comprometidos respondió ${resp.status.value}"); null }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("SaniaCobros: no se pudo leer los cobros comprometidos — ${e.message}")
            null
        }
    }
}
