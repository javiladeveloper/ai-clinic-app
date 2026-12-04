package pe.saniape.app.data.staff

/**
 * SALDO PENDIENTE AL LLEGAR (04/12/2026) — gemelo de `avisoDeudaAlLlegar` de la
 * web (lib/deuda-avisos.ts). Al marcar «Llegó», quien cobra ve cuánto debe el
 * paciente (la MISMA deuda de la píldora de la agenda, /api/staff/cita/estado-pago)
 * y el 💰 a la mano, si la agenda deja cobrar esa cita.
 */
data class AvisoDeuda(val titulo: String, val descripcion: String)

fun avisoDeudaAlLlegar(estado: EstadoPagoCita?, paciente: String, dinero: (Double) -> String): AvisoDeuda? {
    if (estado == null || (estado.estado != "debe" && estado.estado != "parcial")) return null
    val deuda = estado.deuda ?: return null
    if (deuda <= 0.005) return null
    return AvisoDeuda(
        titulo = "$paciente debe ${dinero(deuda)}" + if (estado.esPaquete) " del paquete" else "",
        descripcion = "Ya está aquí: buen momento para cobrar.",
    )
}

/** Con qué se cobra al llegar: la cita sola (💰 Cobrar), el paquete (💰 Abonar) o nada (solo el aviso). */
enum class CobroAlLlegar { CITA, PAQUETE, NINGUNO }

fun cobroAlLlegar(
    tipo: String?, costo: Double?, pagadaAt: String?, estado: String?,
    paqueteCobrable: Boolean,
): CobroAlLlegar = when {
    estado == "Cancelada" -> CobroAlLlegar.NINGUNO
    tipo != "Sesión" && (costo ?: 0.0) > 0 && pagadaAt == null -> CobroAlLlegar.CITA
    tipo == "Sesión" && paqueteCobrable -> CobroAlLlegar.PAQUETE
    else -> CobroAlLlegar.NINGUNO
}
