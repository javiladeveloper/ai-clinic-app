package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * 🧾 VALES AL PERSONAL (INHALA, 08/12/2026), gemelo de lib/vales.ts de la web:
 * «a veces las fisios sacan dinero de caja para una merienda y se descuenta de
 * su bono». Se anota en el cierre de caja (sale como gasto de hoy y la caja
 * cuadra) y se descuenta solo del próximo pago de la persona — eso lo hace el
 * servidor (/api/staff/vales y public.vales_aplicar), la app solo anota y muestra.
 */
data class Vale(
    val id: String,
    val terapeutaId: String,
    val fecha: String,
    val monto: Double,
    val motivo: String,
    val metodo: String,
    /** Lo que falta descontar (0 = ya se descontó entero). */
    val pendiente: Double,
    val sedeId: String? = null,
    val createdAt: String? = null,
)

object Vales {
    /** Categoría del egreso del vale en el kardex (igual que la web). */
    const val CATEGORIA = "Vales al personal"

    /** Los chips de «¿Para qué?»; también se escribe otro motivo. */
    val MOTIVOS = listOf("Merienda", "Almuerzo", "Pasaje")

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }
    private fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }

    /** La respuesta de GET /api/staff/vales: `{ vales: [...] }`. Filas rotas se saltan. */
    fun parsear(cuerpo: JsonObject?): List<Vale> =
        (cuerpo?.get("vales") as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val monto = o.dbl("monto") ?: return@mapNotNull null
            Vale(
                id = o.str("id") ?: return@mapNotNull null,
                terapeutaId = o.str("terapeuta_id") ?: return@mapNotNull null,
                fecha = o.str("fecha") ?: return@mapNotNull null,
                monto = monto,
                motivo = o.str("motivo") ?: "",
                metodo = o.str("metodo_pago") ?: "",
                pendiente = o.dbl("pendiente") ?: monto,
                sedeId = o.str("sede_id"),
                createdAt = o.str("created_at"),
            )
        }

    /**
     * Los vales de la caja de ESE día: con sede elegida, solo los de esa sede
     * (cada local cuadra su cajón). Del más viejo al más nuevo.
     */
    fun delDia(vales: List<Vale>, fecha: String, sedeId: String?): List<Vale> =
        vales.filter { it.fecha == fecha && (sedeId == null || it.sedeId == sedeId) }
            .sortedBy { it.createdAt ?: "" }

    /** Lo que falta para anotar el vale, o null si está completo. */
    fun validar(terapeutaId: String?, monto: Double?, motivo: String, metodo: String?): String? = when {
        terapeutaId.isNullOrBlank() -> "Elige a quién se le da el vale"
        monto == null || monto <= 0.0 -> "Escribe cuánto sacó"
        monto > 100_000.0 -> "El monto es demasiado alto para un vale"
        motivo.isBlank() -> "Escribe para qué es (por ejemplo, «merienda»)"
        metodo.isNullOrBlank() -> "Elige de dónde sale la plata"
        else -> null
    }

    /** Sin elegir, el vale sale del efectivo (lo normal para una merienda). */
    fun metodoPorDefecto(metodos: List<String>): String? =
        metodos.firstOrNull { it.equals("Efectivo", ignoreCase = true) } ?: metodos.firstOrNull()
}
