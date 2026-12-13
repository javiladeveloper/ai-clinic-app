package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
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
import kotlinx.serialization.json.putJsonObject
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient
import pe.saniape.app.tutoriales.mensajeError

// Tres gemelos de la agenda web del 12/12/2026 (CLINICA GARCIA):
//  ✍ el consentimiento que le FALTA firmar al paciente según el servicio de la cita
//    (GET /api/staff/cita/consentimientos),
//  ⏱ cuánto dura la cita (POST /api/staff/cita/duracion — en la web se estira el
//    bloque; en el teléfono se elige),
//  🩺 los datos de salud de la ficha, completados mientras se cierra la evaluación
//    (GET/POST /api/staff/paciente/datos-clinicos).
// Las reglas viven en el servidor; acá solo se lee, se muestra y se manda.

// ── ✍ Consentimiento por servicio ────────────────────────────────────────────

data class ConsentimientoPendiente(val plantillaId: String, val nombre: String)

/** `{ faltan: { [citaId]: [{ plantillaId, nombre }] } }` → mapa por cita. Lo que no se entiende se ignora. */
fun consentimientosFaltanDeJson(cuerpo: String): Map<String, List<ConsentimientoPendiente>> {
    val o = runCatching { Json.parseToJsonElement(cuerpo).jsonObject }.getOrNull() ?: return emptyMap()
    val faltan = o["faltan"] as? JsonObject ?: return emptyMap()
    return faltan.mapNotNull { (citaId, v) ->
        val lista = (v as? JsonArray).orEmpty().mapNotNull { e ->
            val d = e as? JsonObject ?: return@mapNotNull null
            val id = (d["plantillaId"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ConsentimientoPendiente(id, (d["nombre"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Consentimiento")
        }
        if (lista.isEmpty()) null else citaId to lista
    }.toMap()
}

/** «✍ Falta firmar: Consentimiento de bótox» (o «… y 1 más»). */
fun textoFaltaFirmar(lista: List<ConsentimientoPendiente>): String? = when (lista.size) {
    0 -> null
    1 -> "✍ Falta firmar: ${lista[0].nombre}"
    else -> "✍ Falta firmar: ${lista[0].nombre} y ${lista.size - 1} más"
}

// ── ⏱ Duración de la cita ────────────────────────────────────────────────────

/** Solo se cambia la duración de una cita por atender (lo mismo que exige el servidor). */
fun puedeCambiarDuracion(estado: String?): Boolean = estado == "Pendiente" || estado == "Confirmada"

/** 45 → «45 min» · 60 → «1 h» · 90 → «1 h 30». */
fun textoDuracionCita(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60}"
}

// ── 🩺 Datos de salud de la ficha ────────────────────────────────────────────

data class DatosSalud(
    val talla: String = "",
    val peso: String = "",
    val enfermedades: String = "",
    val sintomas: String = "",
    val alergias: String = "",
    val medicacion: String = "",
    /** "" (sin responder) | "Sí" | "No". */
    val accidentes: String = "",
    val accidentesCual: String = "",
    val accidentesCuandoDonde: String = "",
) {
    /** Un campo vacío no borra la ficha: sin nada escrito no hay nada que guardar. */
    val vacio: Boolean
        get() = listOf(talla, peso, enfermedades, sintomas, alergias, medicacion, accidentes).all { it.isBlank() }
}

/** Qué bloques esconde la clínica (`ficha_ocultar`): talla_peso, sintomas, accidentes. */
data class SaludDeFicha(val salud: DatosSalud, val ocultos: Set<String>)

private fun JsonObject.texto(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun datosSaludDeJson(o: JsonObject?): DatosSalud {
    if (o == null) return DatosSalud()
    val a = o["accidentes"] as? JsonObject
    val resp = a?.texto("respuesta").orEmpty()
    return DatosSalud(
        talla = o.texto("talla"), peso = o.texto("peso"),
        enfermedades = o.texto("enfermedades"), sintomas = o.texto("sintomas"),
        alergias = o.texto("alergias"), medicacion = o.texto("medicacion"),
        accidentes = if (resp == "Sí" || resp == "No") resp else "",
        accidentesCual = a?.texto("cual").orEmpty(),
        accidentesCuandoDonde = a?.texto("cuandoDonde").orEmpty(),
    )
}

fun saludDeFichaDeJson(cuerpo: String): SaludDeFicha? {
    val o = runCatching { Json.parseToJsonElement(cuerpo).jsonObject }.getOrNull() ?: return null
    val salud = o["salud"] as? JsonObject ?: return null
    val ocultos = (o["ocultos"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
    return SaludDeFicha(datosSaludDeJson(salud), ocultos)
}

/** El cuerpo `salud` del POST, con la forma que espera el servidor. */
fun datosSaludAJson(d: DatosSalud): JsonObject = buildJsonObject {
    put("talla", d.talla.trim()); put("peso", d.peso.trim())
    put("enfermedades", d.enfermedades.trim()); put("sintomas", d.sintomas.trim())
    put("alergias", d.alergias.trim()); put("medicacion", d.medicacion.trim())
    putJsonObject("accidentes") {
        put("respuesta", d.accidentes)
        put("cual", if (d.accidentes == "Sí") d.accidentesCual.trim() else "")
        put("cuandoDonde", if (d.accidentes == "Sí") d.accidentesCuandoDonde.trim() else "")
    }
}

/** «Enfermedades: … · Alergias: … · Medicación: …» — lo que la ficha ya tiene, en una línea (como la web). */
fun resumenSalud(d: DatosSalud): String? = listOfNotNull(
    d.enfermedades.trim().takeIf { it.isNotEmpty() }?.let { "Enfermedades: $it" },
    d.alergias.trim().takeIf { it.isNotEmpty() }?.let { "Alergias: $it" },
    d.medicacion.trim().takeIf { it.isNotEmpty() }?.let { "Medicación: $it" },
    if (d.accidentes == "Sí") "Cirugías/accidentes: ${d.accidentesCual.trim().ifEmpty { "sí" }}" else null,
).joinToString(" · ").takeIf { it.isNotEmpty() }

sealed class ResultadoSalud {
    data class Ok(val salud: DatosSalud) : ResultadoSalud()
    data class Error(val mensaje: String) : ResultadoSalud()
}

object CitaExtrasRepo {
    private val http by lazy { crearHttpClient() }
    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    /** Lo que falta firmar en cada cita. Vacío si no falta nada, no hay red o la clínica no usa documentos por servicio. */
    suspend fun consentimientosQueFaltan(citaIds: List<String>): Map<String, List<ConsentimientoPendiente>> {
        val ids = citaIds.distinct().take(200)
        if (ids.isEmpty()) return emptyMap()
        val tk = token() ?: return emptyMap()
        return try {
            val r = http.get("${Supabase.SITE_URL}/api/staff/cita/consentimientos") {
                header("Authorization", "Bearer $tk"); parameter("citaIds", ids.joinToString(","))
            }
            if (r.status.value in 200..299) consentimientosFaltanDeJson(r.bodyAsText()) else emptyMap()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { emptyMap() }
    }

    /** null = no se pudo leer (sin red / sin permiso): el bloque no se muestra. */
    suspend fun datosSalud(pacienteId: String): SaludDeFicha? {
        val tk = token() ?: return null
        return try {
            val r = http.get("${Supabase.SITE_URL}/api/staff/paciente/datos-clinicos") {
                header("Authorization", "Bearer $tk"); parameter("pacienteId", pacienteId)
            }
            if (r.status.value in 200..299) saludDeFichaDeJson(r.bodyAsText()) else null
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { null }
    }

    suspend fun guardarDatosSalud(pacienteId: String, salud: DatosSalud): ResultadoSalud {
        val tk = token() ?: return ResultadoSalud.Error("Tu sesión expiró. Vuelve a entrar.")
        return try {
            val r = http.post("${Supabase.SITE_URL}/api/staff/paciente/datos-clinicos") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("pacienteId", pacienteId); put("salud", datosSaludAJson(salud)) }.toString())
            }
            val cuerpo = r.bodyAsText()
            if (r.status.value in 200..299) {
                val o = runCatching { Json.parseToJsonElement(cuerpo).jsonObject }.getOrNull()
                ResultadoSalud.Ok(datosSaludDeJson(o?.get("salud") as? JsonObject).let { if (o?.get("salud") == null) salud else it })
            } else ResultadoSalud.Error(mensajeError(cuerpo) ?: when (r.status.value) {
                401 -> "Tu sesión expiró. Vuelve a entrar."
                403 -> "No tienes permiso para editar la ficha."
                else -> "No se pudieron guardar los datos de salud."
            })
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) {
            ResultadoSalud.Error("Sin conexión. Revisa tu internet.")
        }
    }
}

// ── 📲 Recordatorio con botones desde el WhatsApp de la clínica ──────────────
// Gemelo de components/citas/BotonRecordatorio.tsx (12/12/2026, Jonathan: «debe
// estar para todas las clínicas»). Con el número de la clínica conectado, recepción
// manda el recordatorio de UNA cita con «Sí, asistiré / No podré ir / Reprogramar»;
// si el paciente toca «Sí», la cita se confirma sola. Sin número propio no se
// ofrece: queda el 💬 de siempre. GET/POST /api/staff/cita/recordatorio.

sealed interface ResultadoRecordatorio {
    /** `botones`: salió con la plantilla de botones; `yaEnviado`: salió hace un momento. */
    data class Ok(val botones: Boolean, val yaEnviado: Boolean) : ResultadoRecordatorio
    data class Error(val mensaje: String) : ResultadoRecordatorio
}

/** El aviso al personal tras enviar (mismo texto que la web). */
fun textoRecordatorioEnviado(r: ResultadoRecordatorio.Ok): String = when {
    r.yaEnviado -> "Ya se le envió hace un momento"
    r.botones -> "Recordatorio enviado con sus botones: si toca «Sí, asistiré», la cita se confirma sola"
    else -> "Recordatorio enviado al WhatsApp del paciente"
}

fun resultadoRecordatorioDeJson(status: Int, cuerpo: String): ResultadoRecordatorio {
    val o = runCatching { Json.parseToJsonElement(cuerpo).jsonObject }.getOrNull()
    fun bool(k: String) = (o?.get(k) as? JsonPrimitive)?.contentOrNull == "true"
    if (status in 200..299) return ResultadoRecordatorio.Ok(botones = bool("botones"), yaEnviado = bool("yaEnviado"))
    return ResultadoRecordatorio.Error(mensajeError(cuerpo) ?: when (status) {
        401 -> "Tu sesión expiró. Vuelve a entrar."
        403 -> "No tienes permiso para las citas."
        else -> "No se pudo enviar el recordatorio."
    })
}

object RecordatorioRepo {
    private val http by lazy { crearHttpClient() }
    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken
    // Una lectura por sesión de la app: conectar el número no cambia minuto a minuto.
    private var disponibleCache: Boolean? = null

    /** ¿La clínica puede mandar el recordatorio por su WhatsApp? Sin red o sin número → false. */
    suspend fun disponible(): Boolean {
        disponibleCache?.let { return it }
        val tk = token() ?: return false
        return try {
            val r = http.get("${Supabase.SITE_URL}/api/staff/cita/recordatorio") { header("Authorization", "Bearer $tk") }
            val o = runCatching { Json.parseToJsonElement(r.bodyAsText()).jsonObject }.getOrNull()
            val si = r.status.value in 200..299 && (o?.get("disponible") as? JsonPrimitive)?.contentOrNull == "true"
            si.also { disponibleCache = it }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { false }
    }

    suspend fun enviar(citaId: String): ResultadoRecordatorio {
        val tk = token() ?: return ResultadoRecordatorio.Error("Tu sesión expiró. Vuelve a entrar.")
        return try {
            val r = http.post("${Supabase.SITE_URL}/api/staff/cita/recordatorio") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("citaId", citaId) }.toString())
            }
            resultadoRecordatorioDeJson(r.status.value, r.bodyAsText())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) {
            ResultadoRecordatorio.Error("Sin conexión: no se envió el recordatorio.")
        }
    }
}
