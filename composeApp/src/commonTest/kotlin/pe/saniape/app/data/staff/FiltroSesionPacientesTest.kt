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

    /** INHALA 07/12: solo las sesiones donde hay alguien, contando PACIENTES distintos. */
    @Test fun en_curso_solo_donde_hay_alguien_con_cuantos() {
        val filas = listOf("ana" to 3, "ana" to 3, "beto" to 3, "caro" to 0, "dani" to 7, null to 2, "eli" to 99)
        val o = opcionesFiltroSesionEnCurso(filas)
        assertEquals(listOf(0, 3, 7), o.map { it.first })
        assertEquals("Van en la sesión 3 (2)", o[1].second)
        assertEquals("Aún sin sesiones (1)", o[0].second)
    }

    @Test fun en_curso_conserva_el_filtro_puesto_y_vacio_si_nadie() {
        assertEquals(emptyList(), opcionesFiltroSesionEnCurso(emptyList()))
        assertEquals(listOf(5 to "Van en la sesión 5 (0)"), opcionesFiltroSesionEnCurso(emptyList(), seleccionado = 5))
    }
}
