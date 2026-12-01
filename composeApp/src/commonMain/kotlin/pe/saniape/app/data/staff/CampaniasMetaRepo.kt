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
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

// ─────────────────────────────────────────────────────────────────────────────
// Campañas de Meta → promos de Sania (01/12/2026). Gemelo de lib/campanias-meta.ts y
// del panel web (components/campanias/CampaniasMetaPanel.tsx): la lista sale de
// /api/staff/campanias/meta (LeadAI lee Meta cada hora) y «Activar» abre el formulario
// de campaña prellenado. El dueño confirma el precio: nunca se activa sola. Solo se lee
// de Meta: nada se crea ni se publica allá.
// ─────────────────────────────────────────────────────────────────────────────

data class AnuncioMeta(val id: String, val titulo: String? = null, val texto: String? = null)

data class CampaniaMetaApp(
    val id: String,
    val nombre: String,
    /** effective_status de Meta: ACTIVE, PAUSED… */
    val estado: String,
    val inicio: String? = null,
    val fin: String? = null,
    val gastoCentavos: Long = 0,
    val conversaciones: Int = 0,
    val anuncios: List<AnuncioMeta> = emptyList(),
    /** La promo de Sania unida (id, nombre), o null. */
    val unidaId: String? = null,
    val unidaNombre: String? = null,
    val descartada: Boolean = false,
    val agendaron: Int = 0,
    val vinieron: Int = 0,
    val cobrado: Double = 0.0,
)

/** null = la clínica no tiene Sani o no conectó su cuenta de anuncios (no se muestra nada). */
data class LecturaMeta(val campanias: List<CampaniaMetaApp>)

/** Gemelo de `estadoMetaLegible`. */
fun estadoMetaLegible(estado: String?): String = when (estado?.uppercase()) {
    "ACTIVE" -> "Activa"
    "IN_PROCESS" -> "Revisándose"
    "PAUSED", "CAMPAIGN_PAUSED", "ADSET_PAUSED" -> "Pausada"
    "ARCHIVED" -> "Archivada"
    "DELETED" -> "Borrada"
    "WITH_ISSUES" -> "Con problemas"
    null, "" -> "—"
    else -> estado.lowercase()
}

private fun norm(s: String): String = s.lowercase()
    .replace('á', 'a').replace('é', 'e').replace('í', 'i').replace('ó', 'o').replace('ú', 'u').replace('ü', 'u').replace('ñ', 'n')

private fun num(s: String): Double? = s.replace(',', '.').toDoubleOrNull()

/** Gemelo de `promoDelTexto`: «20 %», «3 sesiones a S/ 500», «S/ 50 de descuento», «a S/ 99». */
fun promoDelTexto(texto: String, f: FormCampania): FormCampania {
    val t = norm(texto).replace(Regex("s/\\.?\\s*"), "s/")
    Regex("(\\d{1,2})\\s*sesiones?\\s*(?:a|x|por|en|=)\\s*(?:solo\\s*)?s/(\\d+(?:[.,]\\d{1,2})?)").find(t)?.let {
        return f.copy(tipo = "paquete_fijo", cantidad = it.groupValues[1], precio = it.groupValues[2].replace(',', '.'))
    }
    Regex("(\\d{1,2}(?:[.,]\\d)?)\\s*%").find(t)?.let {
        val v = num(it.groupValues[1]) ?: 0.0
        if (v > 0 && v <= 90) return f.copy(tipo = "porcentaje", valor = it.groupValues[1].replace(',', '.'))
    }
    Regex("s/(\\d+(?:[.,]\\d{1,2})?)\\s*(?:de\\s*)?(?:descuento|dscto|menos)").find(t)?.let {
        return f.copy(tipo = "monto_fijo", valor = it.groupValues[1].replace(',', '.'))
    }
    Regex("\\ba\\s*(?:solo\\s*)?s/(\\d+(?:[.,]\\d{1,2})?)").find(t)?.let {
        return f.copy(tipo = "precio_fijo", precio = it.groupValues[1].replace(',', '.'))
    }
    return f
}

private val SINONIMOS = listOf(
    Regex("\\bbotox\\b") to Regex("toxina"),
    Regex("\\bacido hialuronico\\b|\\brelleno\\b") to Regex("hialuronico|relleno|filler"),
    Regex("\\bfiller\\b") to Regex("hialuronico|relleno|filler"),
)

/** Gemelo de `serviciosDelTexto`: los servicios activos que nombra el anuncio. */
fun serviciosDelTexto(texto: String, servicios: List<ServicioApp>): List<String> {
    val t = norm(texto)
    return servicios.filter { it.activo }.filter { s ->
        val n = norm(s.nombre).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (n.isEmpty()) return@filter false
        val clave = n.split(' ').firstOrNull { it.length >= 5 }
        val porNombre = t.contains(n) || (clave != null && Regex("\\b${Regex.escape(clave)}\\b").containsMatchIn(t))
        porNombre || SINONIMOS.any { (enTexto, enServicio) -> enTexto.containsMatchIn(t) && enServicio.containsMatchIn(n) }
    }.map { it.id }
}

/** Gemelo de `sugerirDesdeMeta`: el formulario prellenado con lo que dice la campaña. */
fun sugerirDesdeMeta(c: CampaniaMetaApp, servicios: List<ServicioApp>, hoy: String): FormCampania {
    val textos = (listOf(c.nombre) + c.anuncios.flatMap { listOfNotNull(it.titulo, it.texto) }).joinToString(" \n ")
    val ids = serviciosDelTexto(textos, servicios)
    val inicio = c.inicio?.take(10).orEmpty()
    val fin = c.fin?.take(10).orEmpty()
    val fecha = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    val base = FormCampania(
        nombre = c.nombre.take(80),
        desde = if (fecha.matches(inicio) && inicio > hoy) inicio else hoy,
        hasta = if (fecha.matches(fin)) fin else "",
        alcance = if (ids.isNotEmpty()) "servicios" else "todos",
        serviciosIds = ids,
        metaCampaniaId = c.id,
        metaEstado = c.estado,
        tipo = "",
    )
    return promoDelTexto(textos, base).let { if (it.tipo.isBlank()) it.copy(tipo = "porcentaje") else it }
}

object CampaniasMetaRepo {
    private val http = crearHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

    /** La lista (null = nada que mostrar: sin Sani, sin cuenta conectada o sin red). */
    suspend fun leer(): LecturaMeta? {
        val tk = token() ?: return null
        val cuerpo = runCatching {
            http.get("${Supabase.SITE_URL}/api/staff/campanias/meta") { header("Authorization", "Bearer $tk") }.bodyAsText()
        }.getOrNull() ?: return null
        val o = runCatching { json.parseToJsonElement(cuerpo) as? JsonObject }.getOrNull() ?: return null
        if (o.str("conectada") != "true") return null
        val lista = (o["campanias"] as? JsonArray).orEmpty().mapNotNull { e ->
            val c = e as? JsonObject ?: return@mapNotNull null
            val id = c.str("id") ?: return@mapNotNull null
            val unida = c["unida"] as? JsonObject
            val rend = c["rendimiento"] as? JsonObject
            CampaniaMetaApp(
                id = id, nombre = c.str("nombre") ?: "Campaña", estado = c.str("estado") ?: "",
                inicio = c.str("inicio"), fin = c.str("fin"),
                gastoCentavos = c.str("gastoCentavos")?.toDoubleOrNull()?.toLong() ?: 0,
                conversaciones = c.str("conversaciones")?.toDoubleOrNull()?.toInt() ?: 0,
                anuncios = (c["anuncios"] as? JsonArray).orEmpty().mapNotNull { a ->
                    (a as? JsonObject)?.let { x -> x.str("id")?.let { AnuncioMeta(it, x.str("titulo"), x.str("texto")) } }
                },
                unidaId = unida?.str("id"), unidaNombre = unida?.str("nombre"),
                descartada = c.str("descartada") == "true",
                agendaron = rend?.str("agendaron")?.toDoubleOrNull()?.toInt() ?: 0,
                vinieron = rend?.str("vinieron")?.toDoubleOrNull()?.toInt() ?: 0,
                cobrado = rend?.str("cobrado")?.toDoubleOrNull() ?: 0.0,
            )
        }
        return LecturaMeta(lista)
    }

    /** «No es una promoción» (o deshacerlo). true = guardado. */
    suspend fun descartar(metaCampaniaId: String, descartar: Boolean): Boolean {
        val tk = token() ?: return false
        return runCatching {
            http.post("${Supabase.SITE_URL}/api/staff/campanias/meta") {
                header("Authorization", "Bearer $tk"); contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("metaCampaniaId", metaCampaniaId); put("descartar", descartar) }.toString())
            }.status.value in 200..299
        }.getOrDefault(false)
    }
}
