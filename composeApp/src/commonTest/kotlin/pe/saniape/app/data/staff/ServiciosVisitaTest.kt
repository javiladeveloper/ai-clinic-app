package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Gemelo de «lo que pinta la agenda (conServiciosVisita)» de lib/__tests__/servicios-visita.test.ts. */
class ServiciosVisitaTest {
    private val dinero: (Double) -> String = { "S/ ${it.toInt()}" }
    private fun r(estado: String = "pagado", deuda: Double? = null, servicios: Double? = null) =
        EstadoPagoCita(estado = estado, deuda = deuda, etiqueta = "✓ Pagado", serviciosVisita = servicios)

    @Test fun consulta_pagada_con_servicios_queda_parcial() {
        val v = conServiciosVisita(r(servicios = 120.0), dinero)!!
        assertEquals("parcial", v.estado); assertEquals(120.0, v.deuda)
        assertEquals("⚠ Debe S/ 120", v.etiqueta)
    }

    @Test fun consulta_que_debe_suma_las_dos() {
        val v = conServiciosVisita(r("debe", 50.0, 120.0), dinero)!!
        assertEquals("debe", v.estado); assertEquals(170.0, v.deuda)
    }

    @Test fun gratis_con_servicios_debe_los_servicios() {
        val v = conServiciosVisita(r("gratis", null, 80.0), dinero)!!
        assertEquals("debe", v.estado); assertEquals(80.0, v.deuda)
    }

    @Test fun sin_servicios_el_mismo() {
        val base = r()
        assertSame(base, conServiciosVisita(base, dinero))
        assertNull(conServiciosVisita(null, dinero))
    }

    @Test fun el_cobro_entero_solo_en_la_dental_atendida() {
        assertTrue(cobraVisitaEntera(true, "Completada", "Evaluación", r(servicios = 60.0)))
        assertFalse(cobraVisitaEntera(false, "Completada", "Evaluación", r(servicios = 60.0)))   // fisio
        assertFalse(cobraVisitaEntera(true, "Confirmada", "Evaluación", r(servicios = 60.0)))
        assertFalse(cobraVisitaEntera(true, "Completada", "Sesión", r(servicios = 60.0)))
        assertFalse(cobraVisitaEntera(true, "Completada", "Evaluación", r()))
    }
}
