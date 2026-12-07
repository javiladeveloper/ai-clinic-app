package pe.saniape.app.data.staff

// 🦷 SERVICIOS DE LA VISITA (07/12/2026, gemelo de conServiciosVisita de lib/estado-pago-atencion.ts).
// En la atención puntual el odontólogo registra lo que hizo (curación, extracción…) y, si sale
// «sin cobrar», recepción cobraba desde la agenda SOLO la consulta: los servicios quedaban
// colgados en la ficha. El servidor (estado-pago) manda aparte `serviciosVisita`; acá se suma
// para PINTAR la cita y para que su 💰 cobre todo junto (POST /api/staff/atencion-puntual/cobrar).
// Solo en la cita DENTAL: una evaluación de fisio con su 1.ª sesión el mismo día no es esto.

private fun redondear(n: Double) = kotlin.math.round(n * 100) / 100

/** Lo que falta de los servicios de la visita (0 si no hay o el servidor es viejo). */
fun saldoServiciosVisita(e: EstadoPagoCita?): Double = (e?.serviciosVisita ?: 0.0).takeIf { it > 0.005 } ?: 0.0

/**
 * El estado de la cita CON los servicios de la visita: la consulta pagada no es «✓ Pagado» si
 * la curación de esa visita sigue debiendo. Sin servicios por cobrar, el mismo [e].
 */
fun conServiciosVisita(e: EstadoPagoCita?, dinero: (Double) -> String): EstadoPagoCita? {
    if (e == null) return null
    val extra = saldoServiciosVisita(e)
    if (extra <= 0.0) return e
    val debeConsulta = if (e.estado == "debe" || e.estado == "parcial") e.deuda ?: 0.0 else 0.0
    val deuda = redondear(debeConsulta + extra)
    // Algo ya entró (la consulta pagada o un adelanto) → parcial; si no, debe.
    val estado = if (e.estado == "pagado" || e.estado == "parcial") "parcial" else "debe"
    val etiqueta = if (estado == "parcial") "⚠ Debe ${dinero(deuda)}" else "⚠ Sin pagar · debe ${dinero(deuda)}"
    return e.copy(estado = estado, deuda = deuda, etiqueta = etiqueta, esPaquete = false)
}

/** ¿El 💰 de esta cita cobra la visita entera? Dental, ya atendida, no sesión, con servicios por cobrar. */
fun cobraVisitaEntera(esDental: Boolean, estadoCita: String?, tipo: String?, e: EstadoPagoCita?): Boolean =
    esDental && estadoCita == "Completada" && tipo != "Sesión" && saldoServiciosVisita(e) > 0.0
