package pe.saniape.app.data.staff

// 📋 RESUMEN DEL DÍA arriba de la agenda (07/12/2026, gemelo de lib/resumen-dia.ts de la web):
// mirando HOY, una línea con lo importante — «Hoy 14 citas · primera 9:00 a. m. · 3 sin
// confirmar · 2 llegan con saldo · Diego de vacaciones». «Sin confirmar» y «con saldo» se
// tocan y dejan solo esas citas; el de los ausentes abre 🕘 Horarios. Puro: la pantalla
// arma la lista con lo que ya tiene (citas, estado de pago, ausencias).

enum class ClaveResumen { Total, Proxima, SinConfirmar, ConSaldo, Ausentes }

data class ItemResumen(val clave: ClaveResumen, val texto: String)

/** Un profesional ausente TODO el día: nombre corto + motivo («Vacaciones»…). */
data class AusenteHoy(val nombre: String, val motivo: String?)

private val VIGENTES = setOf("Pendiente", "Confirmada", "Completada")
private val POR_ATENDER = setOf("Pendiente", "Confirmada")

/**
 * ¿Llega debiendo de ANTES? (no el precio de la cita de hoy, que se negocia):
 *  · dejó un adelanto y falta el resto (parcial);
 *  · paquete con saldo;
 *  · sesión que debe más que su propio costo (quedó debiendo otras).
 * Una consulta sin pagar todavía NO cuenta: es su precio, no una deuda.
 */
fun llegaConSaldo(tipo: String?, costo: Double?, e: EstadoPagoCita?): Boolean {
    if (e == null || (e.estado != "debe" && e.estado != "parcial")) return false
    val deuda = e.deuda ?: 0.0
    if (deuda <= 0.005) return false
    if (e.estado == "parcial" || e.esPaquete) return true
    return tipo == "Sesión" && deuda > (costo ?: 0.0) + 0.005
}

/** Chip «sin confirmar» y su filtro: por atender, sin confirmar y su hora aún no pasa. */
fun esSinConfirmarHoy(c: CitaStaff, ahora: String): Boolean =
    c.estado in POR_ATENDER && faltaConfirmar(c.estado, c.confirmadaPorPaciente) && c.hora.take(5) >= ahora

/** Chip «llegan con saldo» y su filtro: por atender y viene debiendo de antes. */
fun esConSaldoHoy(c: CitaStaff, e: EstadoPagoCita?): Boolean =
    c.estado in POR_ATENDER && llegaConSaldo(c.tipo, c.costo, e)

fun resumenDelDia(
    citas: List<CitaStaff>,
    /** «HH:MM» de ahora en la zona de la clínica. */
    ahora: String,
    estadoPago: (String) -> EstadoPagoCita?,
    ausentes: List<AusenteHoy>,
    /** «9:00 a. m.» desde «09:00». */
    horaTexto: (String) -> String,
): List<ItemResumen> {
    val vigentes = citas.filter { it.estado in VIGENTES }
    val items = mutableListOf<ItemResumen>()
    if (vigentes.isNotEmpty()) items += ItemResumen(ClaveResumen.Total, "Hoy ${vigentes.size} ${if (vigentes.size == 1) "cita" else "citas"}")

    val porAtender = vigentes.filter { it.estado in POR_ATENDER && it.hora.isNotBlank() }.sortedBy { it.hora.take(5) }
    val atendidas = vigentes.any { it.estado == "Completada" }
    val siguiente = porAtender.firstOrNull { it.hora.take(5) >= ahora }
    if (siguiente != null) {
        val primera = !atendidas && siguiente === porAtender.first()
        items += ItemResumen(ClaveResumen.Proxima, "${if (primera) "primera" else "sigue"} ${horaTexto(siguiente.hora.take(5))}")
    } else if (vigentes.isNotEmpty() && porAtender.isEmpty()) {
        items += ItemResumen(ClaveResumen.Proxima, "ya no quedan por atender")
    }

    val sinConfirmar = porAtender.count { esSinConfirmarHoy(it, ahora) }
    if (sinConfirmar > 0) items += ItemResumen(ClaveResumen.SinConfirmar, "$sinConfirmar sin confirmar")

    // Con saldo: por PACIENTE (dos citas del mismo paciente son una sola deuda).
    val conSaldo = porAtender.filter { esConSaldoHoy(it, estadoPago(it.id)) }.map { it.pacienteId ?: it.id }.toSet().size
    if (conSaldo > 0) items += ItemResumen(ClaveResumen.ConSaldo, "$conSaldo ${if (conSaldo == 1) "llega" else "llegan"} con saldo")

    when {
        ausentes.size == 1 -> items += ItemResumen(ClaveResumen.Ausentes, "${ausentes[0].nombre} ${fraseAusencia(ausentes[0].motivo)}")
        ausentes.size > 1 -> items += ItemResumen(ClaveResumen.Ausentes, "${ausentes.size} ausentes hoy")
    }
    return items
}

/** «de vacaciones», «de licencia»… para «Diego de vacaciones». */
fun fraseAusencia(motivo: String?): String = when (motivo) {
    "Vacaciones" -> "de vacaciones"
    "Licencia" -> "de licencia"
    "Descanso médico" -> "con descanso médico"
    "Capacitación" -> "en capacitación"
    "Permiso" -> "con permiso"
    else -> "no atiende hoy"
}

/** «Diego Ramírez Soto» → «Diego Ramírez»; «Dr. Juan Pérez» → «Dr. Juan». */
fun nombreCorto(nombre: String): String = nombre.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString(" ")
