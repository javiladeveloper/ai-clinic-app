package pe.saniape.app.data.staff

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Caso real: INHALA (Patricia, 06/12/2026) — quien maneja la caja ve solo lo del
 * mes. Mismos casos que lib/__tests__/caja-mes-en-curso.test.ts (web).
 */
class CajaMesEnCursoTest {

    @Test
    fun primer_dia_es_el_1_del_mes_y_el_dia_1_tambien_ayer() {
        assertEquals(LocalDate(2026, 12, 1), CajaMesEnCurso.primerDiaVisible(LocalDate(2026, 12, 6)))
        assertEquals(LocalDate(2026, 11, 30), CajaMesEnCurso.primerDiaVisible(LocalDate(2026, 12, 1)))
        assertEquals(LocalDate(2025, 12, 31), CajaMesEnCurso.primerDiaVisible(LocalDate(2026, 1, 1)))
        assertEquals(LocalDate(2026, 2, 28), CajaMesEnCurso.primerDiaVisible(LocalDate(2026, 3, 1)))
    }

    @Test
    fun un_desde_viejo_se_acota_al_primer_dia() {
        val p = LocalDate(2026, 12, 1)
        assertEquals("2026-12-01", CajaMesEnCurso.acotarDesde("2026-11-30", p)) // «Semana» a fin de mes
        assertEquals("2026-12-04", CajaMesEnCurso.acotarDesde("2026-12-04", p))
        assertEquals("2026-12-01", CajaMesEnCurso.acotarDesde(null, p))         // «Total»
    }

    @Test
    fun el_rango_solo_sube_el_desde_como_la_web() {
        val p = LocalDate(2026, 12, 1)
        assertEquals(RangoFechas("2026-12-01", "2026-12-05"), CajaMesEnCurso.acotarRango(RangoFechas("2026-10-01", "2026-12-05"), p))
        // Un rango entero de un mes anterior sale vacío (desde > hasta), no muestra el 1 del mes.
        assertEquals(RangoFechas("2026-12-01", "2026-11-15"), CajaMesEnCurso.acotarRango(RangoFechas("2026-11-01", "2026-11-15"), p))
    }

    @Test
    fun sin_anio_ni_total_solo_si_esta_limitada() {
        assertEquals(listOf(PeriodoFinanzas.Dia, PeriodoFinanzas.Semana, PeriodoFinanzas.Mes), CajaMesEnCurso.periodos(true))
        assertEquals(PeriodoFinanzas.entries.toList(), CajaMesEnCurso.periodos(false))
    }
}
