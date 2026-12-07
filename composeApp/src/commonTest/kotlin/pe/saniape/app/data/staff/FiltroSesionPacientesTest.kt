package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/** Gemelo de lib/__tests__/filtro-sesion-pacientes.test.ts (07/12/2026). */
class FiltroSesionPacientesTest {
    @Test fun opciones_sin_empezar_y_de_1_a_n() {
        val o = opcionesFiltroSesion(3)
        assertEquals(listOf(0, 1, 2, 3), o.map { it.first })
        assertEquals("Aún sin sesiones", o.first().second)
        assertEquals("Van en la sesión 3", o.last().second)
    }

    @Test fun tope_y_minimo() {
        assertEquals(MAX_SESION_FILTRO + 1, opcionesFiltroSesion(99).size)
        assertEquals(2, opcionesFiltroSesion(0).size)
    }

    @Test fun etiqueta_del_chip() {
        assertEquals("Sesión", etiquetaFiltroSesion(null))
        assertEquals("Aún sin sesiones", etiquetaFiltroSesion(0))
        assertEquals("Van en la sesión 4", etiquetaFiltroSesion(4))
    }
}
