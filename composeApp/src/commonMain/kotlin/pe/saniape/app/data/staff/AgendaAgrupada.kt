package pe.saniape.app.data.staff

/**
 * 👥 Agenda de hoy agrupada por paciente (15/12/2026, CLINICA GARCIA). Un paciente
 * con varias atenciones en el día —evaluación 10:00, procedimiento 15:00, otro
 * 17:00— llenaba la lista de filas repetidas. Ahora va en UNA fila que se abre:
 * «Rosa · 3 atenciones hoy». Con una sola cita, la fila de siempre.
 *
 * El orden lo da la primera cita del paciente (la agenda ya viene por hora).
 * Sin id de paciente (servidor viejo) se agrupa por nombre.
 */
sealed interface FilaAgendaHoy {
    data class Sola(val cita: CitaAgenda) : FilaAgendaHoy
    data class Grupo(val clave: String, val paciente: String, val citas: List<CitaAgenda>) : FilaAgendaHoy
}

fun agruparAgendaPorPaciente(agenda: List<CitaAgenda>): List<FilaAgendaHoy> {
    val porPaciente = LinkedHashMap<String, MutableList<CitaAgenda>>()
    for (c in agenda) {
        val clave = c.pacienteId ?: "nombre:${c.paciente.trim().lowercase()}"
        porPaciente.getOrPut(clave) { mutableListOf() }.add(c)
    }
    return porPaciente.map { (clave, citas) ->
        if (citas.size == 1) FilaAgendaHoy.Sola(citas[0])
        else FilaAgendaHoy.Grupo(clave, citas[0].paciente, citas)
    }
}

private fun yaPaso(c: CitaAgenda) = c.estado == "Completada" || c.estado == "Cancelada" || c.estado == "No asistió" || c.noAsistio

/** La hora que importa del grupo: la de la próxima por atender; si ya pasaron todas, la primera. */
fun FilaAgendaHoy.Grupo.horaPrincipal(): String = (citas.firstOrNull { !yaPaso(it) } ?: citas.first()).hora

/** «3 atenciones hoy · 1 atendida · 2 por atender». */
fun FilaAgendaHoy.Grupo.resumen(): String {
    val atendidas = citas.count { it.estado == "Completada" }
    val porAtender = citas.count { !yaPaso(it) }
    return listOfNotNull(
        "${citas.size} atenciones hoy",
        atendidas.takeIf { it > 0 }?.let { "$it atendida${if (it == 1) "" else "s"}" },
        porAtender.takeIf { it > 0 }?.let { "$it por atender" },
    ).joinToString(" · ")
}
