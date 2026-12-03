package pe.saniape.app.data.staff

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import pe.saniape.app.data.Supabase

/**
 * Campos ESTÁNDAR del alta de paciente (03/12/2026, gemelo de
 * lib/configuracion-ajustes · CAMPOS_FICHA_OCULTABLES de la web). Documento,
 * nombre y teléfono van siempre arriba. Los de [ALTERNATIVOS] no salen hasta que
 * la clínica los activa (`ficha_mostrar`); los demás salen salvo que los apague
 * (`ficha_ocultar`).
 */
val ALTERNATIVOS_FICHA = setOf("email", "ocupacion", "fecha_ingreso", "comportamiento")

data class CamposFicha(val ocultar: Set<String> = emptySet(), val mostrar: Set<String> = emptySet()) {
    /** [tieneValor]: el paciente ya tiene el dato (nunca se esconde lo guardado). */
    fun visible(clave: String, tieneValor: Boolean = false): Boolean =
        if (clave in ALTERNATIVOS_FICHA) tieneValor || clave in mostrar else clave !in ocultar
}

object CamposFichaRepo {
    private val json = Json { ignoreUnknownKeys = true }
    private fun lista(v: String?): Set<String> = runCatching {
        (json.parseToJsonElement(v ?: "[]") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet()
    }.getOrNull() ?: emptySet()

    /** La configuración de la clínica. Sin red: lo de fábrica (alternativos apagados). */
    suspend fun cargar(): CamposFicha = runCatching {
        val filas = Supabase.client.postgrest["configuracion"]
            .select(Columns.raw("clave, valor")) { filter { isIn("clave", listOf("ficha_ocultar", "ficha_mostrar")) } }
            .decodeList<JsonObject>()
        fun de(k: String) = filas.firstOrNull { (it["clave"] as? JsonPrimitive)?.contentOrNull == k }
            ?.let { (it["valor"] as? JsonPrimitive)?.contentOrNull }
        CamposFicha(lista(de("ficha_ocultar")), lista(de("ficha_mostrar")))
    }.getOrDefault(CamposFicha())
}
