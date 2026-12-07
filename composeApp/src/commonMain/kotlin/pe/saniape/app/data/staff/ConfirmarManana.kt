package pe.saniape.app.data.staff

// 📋 CONFIRMAR LAS DE MAÑANA (07/12/2026, gemelo de lib/confirmar-manana.ts de la web).
// Desde el aviso «Mañana · N citas», recepción abre una lista SOLO con las que faltan
// confirmar: cada una con su WhatsApp ya escrito y «✓ Confirmó». La lista se arma al
// abrir y no se reordena mientras se trabaja (una fila que salta de lugar al tocarla
// hace perder el hilo): las confirmadas se quedan donde estaban, en verde.

/** ¿Falta que confirme? Pendiente y sin haber confirmado él por el enlace. */
fun faltaConfirmar(estado: String?, confirmadaPorPaciente: Boolean): Boolean = estado == "Pendiente" && !confirmadaPorPaciente

data class AvanceConfirmacion(val total: Int, val confirmadas: Int, val faltan: Int)

/** Las que cuentan: por venir (ni canceladas, ni completadas, ni faltas). */
fun avanceConfirmacion(citas: List<Pair<String?, Boolean>>): AvanceConfirmacion {
    val vigentes = citas.filter { (e, _) -> e == "Pendiente" || e == "Confirmada" }
    val faltan = vigentes.count { (e, p) -> faltaConfirmar(e, p) }
    return AvanceConfirmacion(vigentes.size, vigentes.size - faltan, faltan)
}

/** Los ids al abrir la lista: las que faltan, primero las de mayor riesgo de falta y, a igual riesgo, por hora. */
fun listaParaConfirmar(citas: List<CitaManana>): List<String> =
    citas.filter { faltaConfirmar(it.cita.estado, it.cita.confirmadaPorPaciente) }
        .sortedWith(compareByDescending<CitaManana> { it.riesgo.score }.thenBy { it.cita.hora })
        .map { it.cita.id }
