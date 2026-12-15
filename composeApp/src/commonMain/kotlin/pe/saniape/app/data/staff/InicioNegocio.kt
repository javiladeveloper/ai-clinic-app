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
 * 📊 INICIO «NEGOCIO» DEL ADMIN (15/12/2026, CLINICA GARCIA): el dueño abre el celular
 * para dirigir — dinero, caja, quién debe, quién vino —, no para atender ni recibir.
 * Las cifras las decide el servidor (`GET /api/staff/inicio/negocio`, gemelo de
 * lib/inicio-negocio de la web); aquí solo se leen.
 * Spec (web): docs/superpowers/specs/2026-12-15-inicio-negocio-admin-design.md
 */

@Serializable
data class DineroHoyNegocio(val ingresos: Double = 0.0, val salidas: Double = 0.0, val queda: Double = 0.0)

@Serializable
data class DineroMesNegocio(val ingresos: Double = 0.0, val salidas: Double = 0.0, val neto: Double = 0.0)

@Serializable
data class DineroNegocio(val hoy: DineroHoyNegocio = DineroHoyNegocio(), val mes: DineroMesNegocio = DineroMesNegocio())

@Serializable
data class Deudor(
    val pacienteId: String = "",
    val nombre: String = "Paciente",
    /** Todo lo que debe: tratamientos + productos. */
    val debe: Double = 0.0,
    /** Cuántos tratamientos deben. */
    val tratamientos: Int = 0,
    /** Cuánto de [debe] es por compras a cuenta, y de cuántas compras (García 15/12). */
    val productos: Double = 0.0,
    val compras: Int = 0,
)

/**
 * La línea de cada deudor: «2 tratamientos + 1 compra (S/ 100.00 en productos)».
 * Solo tratamientos: «2 tratamientos con saldo» (lo de siempre).
 */
fun Deudor.detalle(dinero: (Double) -> String): String {
    val trat = if (tratamientos > 0) "$tratamientos tratamiento${if (tratamientos == 1) "" else "s"}" else ""
    if (compras <= 0) return "$trat con saldo"
    val comp = "$compras compra${if (compras == 1) "" else "s"}"
    return if (trat.isEmpty()) "$comp a cuenta · ${dinero(productos)} en productos"
    else "$trat + $comp (${dinero(productos)} en productos)"
}

@Serializable
data class DeudoresNegocio(val total: Double = 0.0, val pacientes: Int = 0, val lista: List<Deudor> = emptyList())

@Serializable
data class AtendidosNegocio(val conCosto: Int = 0, val sinCostoIds: List<String> = emptyList())

@Serializable
data class InicioNegocio(
    /** El plan tiene kardex: sin él no hay [dinero] (ni métodos ni cierre). */
    val finanzas: Boolean = false,
    val hoy: String = "",
    val moneda: String = "PEN",
    val dinero: DineroNegocio? = null,
    val deudores: DeudoresNegocio = DeudoresNegocio(),
    val atendidos: AtendidosNegocio = AtendidosNegocio(),
)

private val jsonNegocio = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

fun parsearInicioNegocio(cuerpo: String): InicioNegocio? =
    runCatching { jsonNegocio.decodeFromString(InicioNegocio.serializer(), cuerpo) }.getOrNull()

/** ¿Este usuario ve el Inicio «Negocio»? El Admin, o quien tiene el permiso de reportes. */
fun veInicioNegocio(esAdmin: Boolean, puedeReportes: Boolean): Boolean = esAdmin || puedeReportes

/**
 * «Cómo va el día» del admin: «Atendidos» es lo que dejó dinero. Las atenciones de
 * S/ 0 (controles) salen de ese grupo y se devuelven aparte para la línea
 * «+N controles sin costo».
 */
fun separarSinCosto(r: ResumenDelDia, sinCosto: Set<String>): Pair<ResumenDelDia, List<FilaDelDia>> {
    if (sinCosto.isEmpty()) return r to emptyList()
    val (aparte, quedan) = r.de(GrupoDelDia.ATENDIDOS).partition { it.id in sinCosto }
    if (aparte.isEmpty()) return r to emptyList()
    return ResumenDelDia(r.grupos + (GrupoDelDia.ATENDIDOS to quedan), r.total) to aparte
}

/** El Inicio que eligió quien dirige y además atiende: se recuerda entre aperturas. */
enum class VistaInicio { NEGOCIO, MI_AGENDA }

object InicioNegocioRepo {
    private val http = crearHttpClient()

    /** Última respuesta en memoria: volver al Inicio muestra los números al instante. */
    var cache: InicioNegocio? = null
        private set

    suspend fun cargar(sedeId: String?): InicioNegocio? {
        val tk = runCatching { Supabase.client.auth.currentSessionOrNull()?.accessToken }.getOrNull() ?: return null
        val sede = sedeId?.takeIf { it.isNotBlank() }?.let { "?sede=$it" }.orEmpty()
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/inicio/negocio$sede") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.isSuccess()) parsearInicioNegocio(resp.bodyAsText())?.also { cache = it }
            else { println("SaniaNegocio: inicio/negocio respondió ${resp.status.value}"); null }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            println("SaniaNegocio: no se pudo leer el inicio de negocio — ${e.message}")
            null
        }
    }

    fun limpiarCache() { cache = null }
}
