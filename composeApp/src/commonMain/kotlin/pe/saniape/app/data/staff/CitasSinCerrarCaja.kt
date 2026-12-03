package pe.saniape.app.data.staff

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import pe.saniape.app.data.Supabase

/**
 * «⏰ N citas de hoy siguen sin cerrar» al CERRAR LA CAJA (03/12/2026). Gemelo de
 * lib/citas-sin-cerrar-caja.ts (web): 261 citas pasadas seguían abiertas en prod
 * (DALU 79) y el banner de la agenda se pasaba por alto. No bloquea el cierre.
 */
data class CitaParaCierre(val id: String, val fecha: String, val hora: String?, val estado: String, val pacienteNombre: String?)

private val ABIERTAS = setOf("Pendiente", "Confirmada")

/** Las abiertas del día de la caja cuya hora YA pasó; de un día anterior, todas. En orden de hora. */
fun citasSinCerrarDelDia(citas: List<CitaParaCierre>, fecha: String, hoy: String, horaAhora: String): List<CitaParaCierre> {
    val limite = if (fecha < hoy) "99:99" else horaAhora.take(5)
    return citas
        .filter { it.fecha.take(10) == fecha && it.estado in ABIERTAS }
        .filter { it.hora.isNullOrBlank() || it.hora.take(5) <= limite }
        .sortedBy { it.hora ?: "" }
}

/** «3 citas de hoy siguen sin cerrar» / «1 cita del 01/12 sigue sin cerrar» (igual que la web). */
fun tituloSinCerrar(n: Int, fecha: String, hoy: String): String {
    val cuando = if (fecha == hoy) "de hoy" else "del ${fecha.substring(8, 10)}/${fecha.substring(5, 7)}"
    return if (n == 1) "1 cita $cuando sigue sin cerrar" else "$n citas $cuando siguen sin cerrar"
}

const val AYUDA_SIN_CERRAR =
    "Ciérralas en la agenda (✓ Completar o ✗ No vino) para que su sesión, su cobro y la comisión queden registrados. Puedes cerrar la caja igual."

object CitasSinCerrarRepo {
    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

    /** Las citas abiertas del día (la sede de la caja). Sin red: lista vacía (el aviso no sale). */
    suspend fun abiertasDelDia(fecha: String, sede: FiltroSede?): List<CitaParaCierre> = runCatching {
        Supabase.client.postgrest["citas"]
            .select(Columns.raw("id, fecha, hora, estado, paciente:pacientes(nombre)")) {
                filter {
                    eq("fecha", fecha)
                    isIn("estado", ABIERTAS.toList())
                    filtroSede(sede)
                }
                order("hora", Order.ASCENDING)
                limit(100)
            }
            .decodeList<JsonObject>()
            .mapNotNull { o ->
                CitaParaCierre(
                    id = o.s("id") ?: return@mapNotNull null,
                    fecha = o.s("fecha") ?: fecha,
                    hora = o.s("hora"),
                    estado = o.s("estado") ?: return@mapNotNull null,
                    pacienteNombre = (o["paciente"] as? JsonObject)?.s("nombre"),
                )
            }
    }.getOrDefault(emptyList())
}
