package pe.saniape.app.data.staff

import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase

// ─────────────────────────────────────────────────────────────────────────────
// META DEL DÍA (INHALA, 2026-12-04) — gemelo de components/finanzas/MetaDelDia.tsx.
// «Si la venta del día llega a la meta, el equipo puede sacar S/ 15 de caja
// para la cajita». La cuenta la hace el servidor (GET/POST
// /api/staff/caja/meta-dia); la app solo la muestra. El Admin la pone o la
// cambia AHÍ MISMO (clave `meta_diaria` de `configuracion`, como la web).
// ─────────────────────────────────────────────────────────────────────────────

const val CLAVE_META_DIARIA = "meta_diaria"
const val PREMIO_META_POR_DEFECTO = 15.0

/** Lo que devuelve GET /api/staff/caja/meta-dia. Los montos solo a quien cobra o al Admin. */
data class EstadoMetaDia(
    val activa: Boolean,
    val necesitaSede: Boolean = false,
    val puedeConfigurar: Boolean = false,
    val progreso: Int = 0,
    val alcanzada: Boolean = false,
    val yaRetirado: Boolean = false,
    val puedeRetirar: Boolean = false,
    val premio: Double = PREMIO_META_POR_DEFECTO,
    val meta: Double? = null,
    val venta: Double? = null,
    val falta: Double? = null,
) {
    val conMontos: Boolean get() = meta != null
}

object MetaDelDia {
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.dbl(k: String) = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

    fun parsear(o: JsonObject): EstadoMetaDia = EstadoMetaDia(
        activa = o.bool("activa") == true,
        necesitaSede = o.bool("necesitaSede") == true,
        puedeConfigurar = o.bool("puedeConfigurar") == true,
        progreso = (o["progreso"] as? JsonPrimitive)?.intOrNull ?: o.dbl("progreso")?.toInt() ?: 0,
        alcanzada = o.bool("alcanzada") == true,
        yaRetirado = o.bool("yaRetirado") == true,
        puedeRetirar = o.bool("puedeRetirar") == true,
        premio = o.dbl("premio") ?: PREMIO_META_POR_DEFECTO,
        meta = o.dbl("meta"),
        venta = o.dbl("venta"),
        falta = o.dbl("falta"),
    )

    /** ¿Se muestra algo? Sin meta, solo al Admin (la invitación); con «todas las sedes», nada. */
    fun visible(e: EstadoMetaDia?): Boolean = when {
        e == null -> false
        !e.activa -> e.puedeConfigurar
        else -> !e.necesitaSede
    }

    /** Lo que se dice a la derecha del título. */
    fun estadoCorto(e: EstadoMetaDia): String = when {
        e.yaRetirado -> "✓ ${dineroActivo(e.premio)} para la cajita"
        e.alcanzada -> "¡Meta cumplida!"
        e.conMontos -> "faltan ${dineroActivo(e.falta ?: 0.0)}"
        else -> "van en ${e.progreso}%"
    }

    /** Validación del formulario del Admin. null = todo bien. */
    fun validar(meta: String, premio: String): String? {
        val m = meta.trim().replace(',', '.').toDoubleOrNull()
        val p = premio.trim().replace(',', '.').toDoubleOrNull()
        return when {
            m == null || !m.isFinite() || m <= 0 -> "Escribe la venta del día que quieren alcanzar"
            p == null || !p.isFinite() || p <= 0 -> "El premio debe ser mayor que cero"
            else -> null
        }
    }

    /** El valor que se guarda en `configuracion` ('' = apagada), igual que la web. */
    fun valorGuardar(meta: Double?, premio: Double): String =
        if (meta == null || meta <= 0) "" else buildJsonObject { put("meta", meta); put("premio", premio) }.toString()

    /**
     * Pone, cambia o apaga la meta. Mismo upsert que la web (RLS: solo el Admin
     * escribe la configuración). NO se setea clinica_id: el DEFAULT es
     * get_clinica_id() y forzarlo rompe la RLS.
     */
    suspend fun guardar(meta: Double?, premio: Double): Boolean = try {
        Supabase.client.postgrest["configuracion"].upsert(buildJsonObject {
            put("clave", CLAVE_META_DIARIA); put("valor", valorGuardar(meta, premio))
        }) { onConflict = "clinica_id,clave" }
        true
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
