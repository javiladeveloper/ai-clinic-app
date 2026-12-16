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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/** Un producto de consumo (gel, guantes…) y la unidad en que se cuenta. */
data class ProductoConsumoApp(val id: String, val nombre: String, val unidad: String)

private fun JsonObject.texto(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

/** Los productos de consumo activos de la respuesta de /api/staff/inventario. Puro. */
fun parsearProductosConsumo(o: JsonObject): List<ProductoConsumoApp> =
    (o["productos"] as? JsonArray).orEmpty().mapNotNull {
        val p = it as? JsonObject ?: return@mapNotNull null
        if ((p.texto("estado") ?: "Activo") != "Activo") return@mapNotNull null
        ProductoConsumoApp(p.texto("id") ?: return@mapNotNull null, p.texto("nombre") ?: return@mapNotNull null, p.texto("unidad_contenido") ?: "unidad")
    }

/** Lo que hace falta en el cierre: los productos y la receta de cada servicio (servicio → producto → cantidad). */
data class InventarioCierre(val productos: List<ProductoConsumoApp>, val recetas: Map<String, Map<String, Double>> = emptyMap())

/** Las recetas por servicio de la respuesta de /api/staff/inventario (solo cantidades mayores que cero). Puro. */
fun parsearRecetas(o: JsonObject): Map<String, Map<String, Double>> {
    val out = LinkedHashMap<String, LinkedHashMap<String, Double>>()
    (o["recetas"] as? JsonArray).orEmpty().forEach {
        val r = it as? JsonObject ?: return@forEach
        val servicio = r.texto("procedimiento_id") ?: return@forEach
        val producto = r.texto("producto_id") ?: return@forEach
        val n = r.texto("cantidad")?.toDoubleOrNull() ?: return@forEach
        if (n > 0 && !n.isNaN() && !n.isInfinite()) out.getOrPut(servicio) { LinkedHashMap() }[producto] = n
    }
    return out
}

/** 20.0 → «20»; 1.5 → «1.5» (lo que se ve escrito en el campo). Puro. */
fun cantidadEscrita(n: Double): String = if (n == kotlin.math.floor(n) && n < 1e9) n.toLong().toString() else n.toString()

/**
 * LO HABITUAL DEL SERVICIO VIENE PUESTO (27/11/2026, gemelo de `recetaDeServicio` de la web):
 * producto → cantidad escrita. Solo productos activos; sin servicio o sin receta, vacío. Puro.
 */
fun recetaDeServicioApp(datos: InventarioCierre?, procedimientoId: String?): Map<String, String> {
    if (datos == null || procedimientoId.isNullOrBlank()) return emptyMap()
    val activos = datos.productos.map { it.id }.toSet()
    return datos.recetas[procedimientoId].orEmpty().filterKeys { it in activos }.mapValues { cantidadEscrita(it.value) }
}

/**
 * Lo escrito en el cierre → lo que vale la pena mandar: producto con una
 * cantidad mayor que cero (acepta coma decimal). Puro.
 */
fun itemsDeConsumo(cantidades: Map<String, String>): List<Pair<String, Double>> =
    cantidades.mapNotNull { (id, txt) ->
        val n = txt.trim().replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
        if (id.isBlank() || n <= 0 || n.isNaN() || n.isInfinite()) null else id to n
    }

/** El cuerpo de «lo usado en una sesión»: el servidor deduce profesional, fecha y consultorio. Puro. */
fun cuerpoConsumoSesion(citaId: String?, sesionId: String?, items: List<Pair<String, Double>>): JsonObject = buildJsonObject {
    put("consumos", JsonArray(items.map { (id, n) -> buildJsonObject { put("productoId", id); put("cantidad", n) } }))
    // Gemela de pedidoConsumoCierre (web, 15/12): lo anotado REEMPLAZA lo que la base ya
    // descontó por la receta al completar; una lista vacía = «no se usó nada» y se devuelve.
    put("conciliar", true)
    if (!citaId.isNullOrBlank()) put("citaId", citaId)
    if (!sesionId.isNullOrBlank()) put("sesionId", sesionId)
}

/**
 * ¿Se manda el consumo al cerrar? Si hay algo anotado, sí. Si está vacío, solo cuando la
 * receta se llegó a proponer (la vaciaron a propósito → se devuelve lo descontado). Si el
 * bloque nunca mostró la receta (sin red, sin receta), no se manda nada y la base conserva
 * el descuento de la receta.
 */
fun debeEnviarConsumo(items: List<Pair<String, Double>>, recetaPropuesta: Boolean): Boolean =
    items.isNotEmpty() || recetaPropuesta

/**
 * 🧰 Inventario clínico en la app (26/11/2026): solo anotar lo usado al cerrar
 * una sesión. Lo descuenta el servidor (/api/staff/inventario) del consultorio
 * donde atiende ese profesional ese día; el resto del módulo vive en la web.
 */
object InventarioRepo {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = crearHttpClient()

    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    /** Productos y recetas para el cierre. null = no se pudo leer (sin red, sesión vencida o error). */
    suspend fun datosCierre(): InventarioCierre? {
        val tk = token() ?: return null
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/inventario") { header("Authorization", "Bearer $tk") }
            if (resp.status.value !in 200..299) return null
            val o = json.parseToJsonElement(resp.bodyAsText()).jsonObject
            InventarioCierre(parsearProductosConsumo(o), parsearRecetas(o))
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** null = registrado; si no, el motivo para decírselo a quien cerró la sesión. */
    suspend fun registrarConsumo(citaId: String?, sesionId: String?, items: List<Pair<String, Double>>): String? {
        val tk = token() ?: return "tu sesión expiró"
        return try {
            val resp = http.post("${Supabase.SITE_URL}/api/staff/inventario") {
                header("Authorization", "Bearer $tk"); contentType(ContentType.Application.Json)
                setBody(cuerpoConsumoSesion(citaId, sesionId, items).toString())
            }
            if (resp.status.value in 200..299) return null
            val obj = runCatching { json.parseToJsonElement(resp.bodyAsText()).jsonObject }.getOrNull()
            val primero = ((obj?.get("fallidos") as? JsonArray)?.firstOrNull() as? JsonObject)?.texto("error")
            primero ?: obj?.texto("error") ?: "no se pudo registrar"
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            "sin conexión"
        }
    }
}
