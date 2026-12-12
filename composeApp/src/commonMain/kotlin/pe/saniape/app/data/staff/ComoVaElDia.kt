package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 📋 CÓMO VA EL DÍA (12/12/2026, gemelo de lib/panel-hoy · resumenDelDia de la web).
 * Quien supervisa abre el Inicio y quiere saber, de los pacientes de hoy, quién se
 * atendió, quién no vino, quién reprogramó y quién canceló (y cuántos faltan).
 * Las reprogramadas ya no están en la agenda de hoy (cambiaron de fecha): llegan
 * aparte en `reprogramadasHoy` de /api/dashboard/stats, con el día al que se fueron.
 */
data class CitaReprogramada(
    val id: String,
    val paciente: String,
    val horaAnterior: String?,
    val fecha: String,
    val hora: String?,
)

/** Una línea de la lista que se abre al tocar un contador. */
data class FilaDelDia(val id: String, val nombre: String, val hora: String?, val pasoA: String? = null, val pasoAHora: String? = null)

enum class GrupoDelDia(val titulo: String) {
    ATENDIDOS("Atendidos"),
    POR_ATENDER("Por atender"),
    NO_VINIERON("No vinieron"),
    REPROGRAMARON("Reprogramaron"),
    CANCELARON("Cancelaron"),
}

data class ResumenDelDia(val grupos: Map<GrupoDelDia, List<FilaDelDia>>, val total: Int) {
    fun de(g: GrupoDelDia): List<FilaDelDia> = grupos[g].orEmpty()
}

/** Una fila de `reprogramadasHoy` (null si no trae id). */
fun citaReprogramadaDeJson(a: JsonObject): CitaReprogramada? {
    fun s(k: String) = (a[k] as? JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }
    return CitaReprogramada(
        id = s("id") ?: return null,
        paciente = s("paciente") ?: "Paciente",
        horaAnterior = s("horaAnterior"),
        fecha = s("fecha").orEmpty(),
        hora = s("hora"),
    )
}

/** Reparte las citas de hoy. Misma regla que la web: el orden de los `when` importa. */
fun resumenDelDia(agenda: List<CitaAgenda>, reprogramadas: List<CitaReprogramada> = emptyList()): ResumenDelDia {
    val g = GrupoDelDia.entries.associateWith { mutableListOf<FilaDelDia>() }
    reprogramadas.forEach {
        g.getValue(GrupoDelDia.REPROGRAMARON).add(FilaDelDia(it.id, it.paciente, it.horaAnterior, it.fecha.takeIf { f -> f.isNotBlank() }, it.hora))
    }
    for (c in agenda) {
        val fila = FilaDelDia(c.id, c.paciente, c.hora)
        val grupo = when {
            c.estado == "Completada" -> GrupoDelDia.ATENDIDOS
            c.estado == "No asistió" || c.noAsistio -> GrupoDelDia.NO_VINIERON
            c.estado == "Cancelada" -> GrupoDelDia.CANCELARON
            c.estado == "Reprogramada" -> GrupoDelDia.REPROGRAMARON
            else -> GrupoDelDia.POR_ATENDER
        }
        g.getValue(grupo).add(fila)
    }
    return ResumenDelDia(g, agenda.size + reprogramadas.size)
}

/** "2026-12-15" → "15/12" para decir a qué día pasó la cita. */
fun diaCortoDe(fecha: String?): String? {
    val p = fecha?.take(10)?.split("-") ?: return null
    if (p.size != 3) return null
    return "${p[2]}/${p[1]}"
}
