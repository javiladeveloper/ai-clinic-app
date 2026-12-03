package pe.saniape.app.data.staff

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient

/**
 * 🎄 Temporada de Navidad (03/12/2026, gemelo de lib/temporada.ts de la web): del
 * 1 de diciembre al 6 de enero, con el interruptor de super-admin
 * (`temporada_navidad`: auto / on / off, por GET /api/temporada). En la app va
 * SUTIL (Jonathan: «la app sí sutil, para que no se sienta muy cargado»).
 */
fun esNavidad(fecha: String): Boolean {
    val mmdd = fecha.drop(5).take(5)
    return mmdd >= "12-01" || mmdd <= "01-06"
}

fun navidadActiva(modo: String?, fecha: String): Boolean = when (modo) {
    "on" -> true
    "off" -> false
    else -> esNavidad(fecha)
}

object TemporadaRepo {
    private val http = crearHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private var cache: Boolean? = null

    /** Una consulta por sesión de la app. Sin red: por fecha. */
    suspend fun navidad(): Boolean {
        cache?.let { return it }
        val modo = runCatching {
            val o = json.parseToJsonElement(http.get("${Supabase.SITE_URL}/api/temporada").bodyAsText()) as? JsonObject
            (o?.get("navidad") as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
        return navidadActiva(modo, hoyClinicaIso()).also { if (modo != null) cache = it }
    }
}
