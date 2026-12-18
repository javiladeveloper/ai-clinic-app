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
    val nuevo: Boolean = false,
)

/** Una línea de la lista que se abre al tocar un contador. */
data class FilaDelDia(
    val id: String, val nombre: String, val hora: String?, val pasoA: String? = null, val pasoAHora: String? = null,
    /** 🌱 Primera visita (cliente nuevo). */
    val nuevo: Boolean = false,
    /** Solo por semana o mes: el día de la cita (la lista dice «vie 18/12, 10:00 a. m.»). */
    val fecha: String? = null,
)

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
        nuevo = s("nuevo") == "true",
    )
}

/** Reparte las citas de hoy. Misma regla que la web: el orden de los `when` importa. */
fun resumenDelDia(agenda: List<CitaAgenda>, reprogramadas: List<CitaReprogramada> = emptyList()): ResumenDelDia {
    val g = GrupoDelDia.entries.associateWith { mutableListOf<FilaDelDia>() }
    reprogramadas.forEach {
        g.getValue(GrupoDelDia.REPROGRAMARON).add(FilaDelDia(it.id, it.paciente, it.horaAnterior, it.fecha.takeIf { f -> f.isNotBlank() }, it.hora, nuevo = it.nuevo))
    }
    for (c in agenda) {
        val fila = FilaDelDia(c.id, c.paciente, c.hora, nuevo = c.nuevo, fecha = c.fecha)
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

/**
 * 🌱 El mismo resumen solo con los clientes nuevos (CLINICA GARCIA 18/12/2026: «para ver si
 * mi marketing está dando resultados»). Gemelo de soloNuevos (lib/panel-hoy).
 */
fun soloNuevos(r: ResumenDelDia): ResumenDelDia {
    val g = r.grupos.mapValues { (_, filas) -> filas.filter { it.nuevo } }
    return ResumenDelDia(g, g.values.sumOf { it.size })
}

/** Hoy → Semana → Mes → Hoy (la flechita del «Cómo va el día»). */
enum class PeriodoComoVa(val api: String?, val titulo: String) {
    HOY(null, "Hoy"), SEMANA("semana", "Esta semana"), MES("mes", "Este mes");
    fun siguiente(): PeriodoComoVa = entries[(ordinal + 1) % entries.size]
}

/** "2026-12-15" → "15/12" para decir a qué día pasó la cita. */
fun diaCortoDe(fecha: String?): String? {
    val p = fecha?.take(10)?.split("-") ?: return null
    if (p.size != 3) return null
    return "${p[2]}/${p[1]}"
}
