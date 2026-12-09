package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// Mi plan → «🧾 Tus comprobantes de Sania» y la tarjeta registrada (pedido de
// OMER 08/12/2026: «la factura no la puede ver desde la versión móvil»). Gemelo
// de components/suscripcion/ComprobantesSania.tsx y MetodoPago.tsx de la web.
// Solo lectura: cambiar la tarjeta se hace en la web (Play/App Store no dejan
// cobrar dentro de la app).
// ─────────────────────────────────────────────────────────────────────────────

/** Una boleta/factura (o nota de crédito) que Sania le emitió a la clínica por lo que paga. */
data class ComprobanteSania(
    val id: String,
    /** '01' factura · '03' boleta · '07' nota de crédito. */
    val tipo: String,
    val numero: String?,
    val estado: String,
    val importe: Double,
    val concepto: String,
    val anulado: Boolean,
    /** YYYY-MM-DD. */
    val fecha: String,
    val tienePdf: Boolean,
)

/** La tarjeta con la que se cobra el plan (marca y últimos 4; nunca el número). */
data class TarjetaPlan(
    val marca: String?,
    val ultimos4: String?,
    /** YYYY-MM-DD del próximo cobro, si se sabe. */
    val proximoCobro: String?,
    /** true = suscripción de Culqi (se cobra sola); false = cobro mensual de Sania. */
    val suscripcion: Boolean,
)

object ComprobantesSania {
    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

    fun nombreTipo(tipo: String): String = when (tipo) {
        "01" -> "Factura"
        "07" -> "Nota de crédito"
        else -> "Boleta"
    }

    /** Aceptado (u observado) por SUNAT = válido; igual que la web. */
    fun valido(c: ComprobanteSania): Boolean = !c.anulado && (c.estado == "accepted" || c.estado == "observed")

    fun etiquetaEstado(c: ComprobanteSania): String = when {
        c.anulado -> "Anulado"
        valido(c) -> "Válido"
        c.estado == "rejected" -> "Rechazado"
        c.estado == "error" -> "Con error"
        else -> "En proceso"
    }

    /** «Visa •••• 1234», «Visa» o «Tarjeta registrada». */
    fun textoTarjeta(t: TarjetaPlan): String {
        val marca = t.marca?.ifBlank { null } ?: "Tarjeta"
        return if (t.ultimos4 != null) "$marca •••• ${t.ultimos4}" else if (t.marca != null) marca else "Tarjeta registrada"
    }

    internal fun parsearFila(o: JsonObject): ComprobanteSania? {
        val id = o.s("id") ?: return null
        return ComprobanteSania(
            id = id,
            tipo = o.s("tipo") ?: "03",
            numero = o.s("numero"),
            estado = o.s("estado") ?: "pendiente",
            importe = o.s("importe_total")?.toDoubleOrNull() ?: 0.0,
            concepto = o.s("concepto").orEmpty(),
            anulado = o.s("anulado_at") != null,
            fecha = (o.s("created_at") ?: "").take(10),
            tienePdf = o.s("norac_id") != null,
        )
    }

    /**
     * La respuesta de GET /api/staff/cobro/resumen → la tarjeta: la del cobro mensual
     * de Sania (`tarjeta` + `proximo.fecha`) o la de la suscripción de Culqi
     * (`suscripcion.tarjeta` + `suscripcion.proximoCobro`). null si no tiene.
     */
    internal fun parsearTarjeta(cuerpo: String): TarjetaPlan? = runCatching {
        val o = json.parseToJsonElement(cuerpo).jsonObject
        val sus = o["suscripcion"] as? JsonObject
        if (sus != null) {
            val t = sus["tarjeta"] as? JsonObject
            TarjetaPlan(t?.s("marca"), t?.s("ultimos4"), sus.s("proximoCobro"), suscripcion = true)
        } else {
            val t = o["tarjeta"] as? JsonObject ?: return@runCatching null
            TarjetaPlan(t.s("marca"), t.s("ultimos4"), (o["proximo"] as? JsonObject)?.s("fecha"), suscripcion = false)
        }
    }.getOrNull()
}

object ComprobantesSaniaRepo {
    private val http by lazy { crearHttpClient() }

    /** Lo emitido a la clínica (la RLS solo se lo deja ver al Admin). null = no se pudo leer. */
    suspend fun listar(): List<ComprobanteSania>? = try {
        Supabase.client.postgrest["comprobantes_sania"]
            .select(Columns.list("id", "tipo", "numero", "estado", "importe_total", "concepto", "anulado_at", "created_at", "norac_id")) {
                order("created_at", Order.DESCENDING)
                limit(50)
            }.decodeList<JsonObject>().mapNotNull { ComprobantesSania.parsearFila(it) }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) { null }

    /** La tarjeta registrada (null si no tiene, si no tiene permiso o sin red). */
    suspend fun tarjeta(): TarjetaPlan? {
        val tk = Supabase.client.auth.currentSessionOrNull()?.accessToken ?: return null
        return try {
            val r = http.get("${Supabase.SITE_URL}/api/staff/cobro/resumen") { header("Authorization", "Bearer $tk") }
            if (r.status.value in 200..299) ComprobantesSania.parsearTarjeta(r.bodyAsText()) else null
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    /** El PDF (GET /api/staff/comprobantes-sania/{id}/pdf, con la sesión de la app). */
    suspend fun pdf(id: String): Result<ByteArray> {
        val tk = Supabase.client.auth.currentSessionOrNull()?.accessToken
            ?: return Result.failure(Exception("Tu sesión venció: vuelve a entrar."))
        return try {
            val r = http.get("${Supabase.SITE_URL}/api/staff/comprobantes-sania/${id.encodeURLPathPart()}/pdf") {
                header("Authorization", "Bearer $tk")
            }
            if (r.status.value in 200..299) Result.success(r.readRawBytes())
            else {
                val msg = runCatching {
                    (Json.parseToJsonElement(r.bodyAsText()).jsonObject["error"] as? JsonPrimitive)?.contentOrNull
                }.getOrNull()
                Result.failure(Exception(msg ?: "No se pudo obtener el PDF."))
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.failure(Exception("Sin conexión: no se pudo descargar el PDF."))
        }
    }
}
