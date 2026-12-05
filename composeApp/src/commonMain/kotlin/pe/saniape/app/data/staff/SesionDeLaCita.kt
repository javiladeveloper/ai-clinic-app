package pe.saniape.app.data.staff

// ¿Qué sesión será la cita que se está agendando? Gemelo de lib/sesion-de-la-cita.ts
// (web, 04/12/2026, Jonathan: «si el tratamiento ya terminó las sesiones… deberíamos
// saberlo al momento de seleccionar el tratamiento»).
//
// Misma cuenta que el guardado (lib/citas-acciones de la web):
//  - Si el tratamiento tiene una sesión PLANIFICADA sin cita, la cita la toma: es ese
//    número, no uno nuevo.
//  - Si no, una nueva: max(número más alto, vivas) + 1, donde «vivas» excluye
//    Cancelada y No asistió.
// Un PAQUETE no cobra por sesión (la cita va en 0): pasarse de su total es regalar una
// sesión. Por eso `excede` solo se marca en paquetes; las sueltas cobran cada una.

data class SesionParaCuenta(val id: String, val numero: Int?, val estado: String?)

data class SesionDeLaCita(
    /** El número que tendrá esta cita. */
    val numero: Int,
    /** Sesiones del paquete (null = sin tope). */
    val total: Int?,
    val hechas: Int,
    /** Agendadas o planificadas que todavía no se hicieron (sin contar esta). */
    val pendientes: Int,
    /** Paquete ya completo: esta sesión no está pagada (hay que ampliarlo). */
    val excede: Boolean,
)

private val MUERTAS = setOf("Cancelada", "No asistió")

fun sesionDeLaCita(
    totalSesiones: Int?, modalidad: String?, sesiones: List<SesionParaCuenta>, conCita: Set<String>,
): SesionDeLaCita {
    val vivas = sesiones.filter { it.estado !in MUERTAS }
    val hechas = vivas.count { it.estado == "Completada" }
    val libres = vivas.filter { it.estado == "Planificada" && it.id !in conCita }
    val total = totalSesiones?.takeIf { it > 0 }
    if (libres.isNotEmpty()) {
        val numero = libres.mapNotNull { it.numero?.takeIf { n -> n > 0 } }.minOrNull() ?: vivas.size
        return SesionDeLaCita(numero, total, hechas, pendientes = vivas.size - hechas - 1, excede = false)
    }
    val max = vivas.maxOfOrNull { it.numero ?: 0 } ?: 0
    val numero = maxOf(max, vivas.size) + 1
    return SesionDeLaCita(
        numero, total, hechas, pendientes = vivas.size - hechas,
        excede = modalidad == "Paquete" && total != null && numero > total,
    )
}

private fun plural(n: Int, uno: String, varios: String) = "$n ${if (n == 1) uno else varios}"

/** «Será la sesión 3 de 4 · 2 hechas · 1 agendada». */
fun textoSesionDeLaCita(s: SesionDeLaCita): String {
    val partes = mutableListOf("Será la sesión ${s.numero}" + (s.total?.let { " de $it" } ?: ""))
    partes += plural(s.hechas, "hecha", "hechas")
    if (s.pendientes > 0) partes += plural(s.pendientes, "agendada", "agendadas")
    return partes.joinToString(" · ")
}

/** «Paquete completo (2 hechas + 2 agendadas de 4): la sesión 5 va fuera.» */
fun textoPaqueteCompleto(s: SesionDeLaCita): String {
    val ocupadas = plural(s.hechas, "hecha", "hechas") +
        (if (s.pendientes > 0) " + " + plural(s.pendientes, "agendada", "agendadas") else "")
    return "Paquete completo ($ocupadas de ${s.total}): la sesión ${s.numero} va fuera. Amplíalo para agendarla."
}

/** El tratamiento de la lista como ampliable (el paquete completo se amplía desde la cita). */
fun ampliableDeTratamiento(t: TratamientoRef): TratAmpliable = TratAmpliable(
    id = t.id, estado = t.estado, modalidad = t.modalidad, procedimientoId = t.procedimientoId,
    servicio = t.procedimiento, precioServicio = t.precioServicio, precioPorSesion = t.precioPorSesion,
    totalSesiones = t.totalSesiones, terapeutaId = t.terapeutaId, especialidadId = t.especialidadId,
    diagnostico = t.diagnostico, fechaInicio = t.fechaInicio, creadoAt = null,
)
