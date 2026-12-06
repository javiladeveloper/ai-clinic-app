package pe.saniape.app.data.staff

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * 💸 Caja solo del mes en curso (INHALA, Patricia 06/12/2026): «un usuario
 * restringido para quien tenga la caja… que no pueda ver las ventas de los meses
 * anteriores, solamente lo del mes».
 *
 * QUIÉN se acota lo decide la web ([ContextoStaff.cajaLimitadaAlMes]). Acá solo
 * va la fecha, gemela de lib/caja-mes-en-curso.ts: desde el 1 del mes; el día 1
 * también ayer (la caja de anoche se cierra a veces a la mañana siguiente).
 * Es lo que se MUESTRA al equipo, no un candado de la base (igual que la web).
 */
object CajaMesEnCurso {

    /** El primer día visible: el 1 del mes (el día 1, también ayer). */
    fun primerDiaVisible(hoy: LocalDate): LocalDate {
        val inicio = LocalDate(hoy.year, hoy.monthNumber, 1)
        return if (hoy == inicio) hoy.minus(DatePeriod(days = 1)) else inicio
    }

    /** Un «desde» pedido (YYYY-MM-DD o null = sin límite) → nunca antes del primer día visible. */
    fun acotarDesde(desde: String?, primerDia: LocalDate): String {
        val p = primerDia.toString()
        return if (desde != null && desde > p) desde else p
    }

    /**
     * Lo que se pide al servidor, acotado (también «Semana» a fin de mes y un
     * rango manual). Como la web, solo se sube el «desde»: un rango que termina
     * antes del primer día visible sale vacío.
     */
    fun acotarRango(r: RangoFechas, primerDia: LocalDate): RangoFechas =
        RangoFechas(acotarDesde(r.desde, primerDia), r.hasta)

    /** Sin «Año» ni «Total»: el mes es lo más largo que ve. */
    fun periodos(limitada: Boolean): List<PeriodoFinanzas> =
        if (limitada) PeriodoFinanzas.entries.filter { it != PeriodoFinanzas.Anio && it != PeriodoFinanzas.Total }
        else PeriodoFinanzas.entries
}
