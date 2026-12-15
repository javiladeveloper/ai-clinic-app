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
 * 💵 Hoy en caja (14/12/2026, CLINICA GARCIA): gemelo de lib/dinero-del-dia de la
 * web. Quien dirige abre el Inicio y ve la caja del día y, de cada cita, si vino y
 * si pagó; un toque abre el detalle (cuánto pagó, cuánto debe esa atención, su
 * tratamiento y, aparte, lo que debe en otros) sin entrar a la ficha.
 *
 * El servidor (`GET /api/staff/dia/dinero`) decide las cifras; aquí solo se leen
 * y se arma el texto corto de la fila ([chipDinero], igual que la web).
 */

@Serializable
data class SaldoTrat(
    val id: String = "",
    val nombre: String = "Tratamiento",
    val acordado: Double = 0.0,
    val pagado: Double = 0.0,
    val debe: Double = 0.0,
)

@Serializable
data class DineroCita(
    /** atendido | por_atender | no_vino | cancelo | reprogramo */
    val asistencia: String = "por_atender",
    val pacienteId: String? = null,
    val costo: Double = 0.0,
    val pagado: Double = 0.0,
    val debe: Double = 0.0,
    val metodo: String? = null,
    val estado: String = "sin_dato",
    val esPaquete: Boolean = false,
    val tratamiento: SaldoTrat? = null,
    val otros: List<SaldoTrat> = emptyList(),
    val debeTotal: Double = 0.0,
)

@Serializable
data class ResumenDinero(val cobrado: Double = 0.0, val porCobrar: Double = 0.0, val deben: Double = 0.0)

@Serializable
data class DineroDelDia(val resumen: ResumenDinero = ResumenDinero(), val citas: Map<String, DineroCita> = emptyMap())

/** Lo mismo que «Cómo va el día» (resumenDelDia). */
fun asistenciaDeCita(estado: String?, noAsistio: Boolean?): String = when {
    estado == "Completada" -> "atendido"
    estado == "No asistió" || noAsistio == true -> "no_vino"
    estado == "Cancelada" -> "cancelo"
    estado == "Reprogramada" -> "reprogramo"
    else -> "por_atender"
}

fun textoAsistencia(a: String): String = when (a) {
    "atendido" -> "✓ Atendido"
    "no_vino" -> "✕ No vino"
    "cancelo" -> "✕ Canceló"
    "reprogramo" -> "↪ Reprogramó"
    else -> "⏳ Por atender"
}

enum class TonoDinero { OK, DEBE, PEND, NEUTRO }
data class ChipDinero(val texto: String, val tono: TonoDinero)

/** La línea corta de la fila: «Pagó S/ 150», «Debe S/ 50», «S/ 100 por cobrar», «Sin costo». */
fun chipDinero(d: DineroCita, asistencia: String, dinero: (Double) -> String): ChipDinero? {
    if (asistencia == "cancelo" || asistencia == "reprogramo") return null
    // Quien no vino no va a pagar esa atención: solo se ve si adelantó algo.
    if (asistencia == "no_vino") return if (d.pagado > 0.005) ChipDinero("Pagó ${dinero(d.pagado)}", TonoDinero.OK) else null
    if (d.debe > 0.005) {
        // Antes de atenderse, lo que falta es «por cobrar»; después, es deuda.
        return if (asistencia == "atendido" || d.pagado > 0.005) ChipDinero("Debe ${dinero(d.debe)}", TonoDinero.DEBE)
        else ChipDinero("${dinero(d.debe)} por cobrar", TonoDinero.PEND)
    }
    if (d.pagado > 0.005) return ChipDinero("Pagó ${dinero(d.pagado)}", TonoDinero.OK)
    val t = d.tratamiento
    if (d.esPaquete && t != null) {
        return if (t.debe > 0.005) ChipDinero("Paquete · debe ${dinero(t.debe)}", TonoDinero.DEBE)
        else ChipDinero("Paquete pagado", TonoDinero.OK)
    }
    if (d.estado == "pagado") return ChipDinero("Pagado", TonoDinero.OK)
    if (d.costo <= 0.005) return ChipDinero("Sin costo", TonoDinero.NEUTRO)
    return null
}

private val jsonDinero = Json { ignoreUnknownKeys = true; coerceInputValues = true }

fun parsearDineroDelDia(cuerpo: String): DineroDelDia? =
    runCatching { jsonDinero.decodeFromString(DineroDelDia.serializer(), cuerpo) }.getOrNull()

object DineroDelDiaRepo {
    private val http = crearHttpClient()

    /** Las citas que ya muestra el Inicio (acotadas a la sede y, si es profesional, a lo suyo). */
    suspend fun cargar(ids: List<String>, sedeId: String?): DineroDelDia? {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull() ?: return null
        val params = buildList {
            add("ids=${ids.take(200).joinToString(",")}")
            sedeId?.takeIf { it.isNotBlank() }?.let { add("sede=$it") }
        }
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/dia/dinero?${params.joinToString("&")}") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.isSuccess()) parsearDineroDelDia(resp.bodyAsText())
            else { println("SaniaDinero: dinero del día respondió ${resp.status.value}"); null }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("SaniaDinero: no se pudo leer el dinero del día — ${e.message}")
            null
        }
    }
}
