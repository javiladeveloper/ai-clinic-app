package pe.saniape.app.data.staff

import kotlinx.datetime.LocalDate

/**
 * 💰 Caja por día en el celular (22/12/2026): «en su celular no puede pasar por
 * días, adelante o atrás, para ver cómo va». La caja ya no es solo HOY: ‹ y ›
 * mueven el día. Reglas puras (testeadas en CajaPorDiaTest):
 *  - nunca al futuro: un día que no llegó no tiene caja;
 *  - quien tiene la caja acotada al mes en curso ([ContextoStaff.cajaLimitadaAlMes])
 *    no retrocede antes del primer día visible ([CajaMesEnCurso.primerDiaVisible]).
 */
object CajaPorDia {

    fun puedeIrAtras(dia: String, hoy: String, limitadaAlMes: Boolean): Boolean {
        if (!limitadaAlMes) return true
        val primero = runCatching { CajaMesEnCurso.primerDiaVisible(LocalDate.parse(hoy.take(10))).toString() }
            .getOrNull() ?: return true
        return dia > primero
    }

    fun puedeIrAdelante(dia: String, hoy: String): Boolean = dia < hoy

    fun anterior(dia: String, hoy: String, limitadaAlMes: Boolean): String =
        if (puedeIrAtras(dia, hoy, limitadaAlMes)) sumarDiasIso(dia, -1) else dia

    fun siguiente(dia: String, hoy: String): String =
        if (puedeIrAdelante(dia, hoy)) sumarDiasIso(dia, 1) else dia

    /** «Hoy», «Ayer» o «lunes 21 de diciembre». */
    fun etiqueta(dia: String, hoy: String): String = when (dia) {
        hoy -> "Hoy"
        sumarDiasIso(hoy, -1) -> "Ayer"
        else -> pe.saniape.app.ui.fechaHumana(dia).replaceFirstChar { it.uppercase() }
    }
}
