package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** García 18/12/2026: «Prometieron pagar» en el Inicio (gemelo de la web). */
class CobrosComprometidosTest {
    private val soles: (Double) -> String = { "S/ ${it.toLong()}.00" }

    private val json = """
        {"hoy":[{"ventaId":"v1","pacienteId":"p1","nombre":"Ana Pérez","celular":"987654321","fecha":"2026-12-18","saldo":50,"atraso":0}],
         "vencidos":[{"ventaId":"v2","pacienteId":"p2","nombre":"Luis Díaz","celular":null,"fecha":"2026-12-15","saldo":50,"atraso":3},
                     {"ventaId":"v3","pacienteId":"p3","nombre":"Eva","fecha":"2026-12-17","saldo":20,"atraso":1}],
         "total":120,"clinica":"Clínica García","extra":"se ignora"}
    """.trimIndent()

    @Test fun lee_la_respuesta_del_servidor() {
        val c = parsearCobrosComprometidos(json)!!
        assertEquals(1, c.hoy.size)
        assertEquals(2, c.vencidos.size)
        assertEquals(120.0, c.total)
        assertEquals("Clínica García", c.clinica)
        assertEquals(null, c.vencidos[0].celular)
        assertFalse(c.vacio)
        assertEquals(listOf("v1", "v2", "v3"), c.todos.map { it.ventaId })
    }

    @Test fun sin_nada_esta_vacio() {
        assertTrue(parsearCobrosComprometidos("""{"hoy":[],"vencidos":[],"total":0,"clinica":""}""")!!.vacio)
        assertEquals(null, parsearCobrosComprometidos("no es json"))
    }

    @Test fun resumen_y_cuando() {
        val c = parsearCobrosComprometidos(json)!!
        assertEquals("1 hoy · 2 vencidos", resumenCobrosComprometidos(c))
        assertEquals("Hoy", cuandoCobroComprometido(c.hoy[0]))
        assertEquals("Venció hace 3 días", cuandoCobroComprometido(c.vencidos[0]))
        assertEquals("Venció ayer", cuandoCobroComprometido(c.vencidos[1]))
        assertEquals("1 vencido", resumenCobrosComprometidos(c.copy(hoy = emptyList(), vencidos = c.vencidos.take(1))))
    }

    @Test fun el_mensaje_es_el_mismo_que_la_web() {
        val c = parsearCobrosComprometidos(json)!!
        assertEquals(
            "Hola Ana, te saludamos de Clínica García. Te recordamos que hoy quedamos en el pago de S/ 50.00 de tu compra. ¿Te esperamos o prefieres pagar por Yape/transferencia? ¡Gracias!",
            mensajeCobroComprometido(c.hoy[0], "Clínica García", soles),
        )
        assertTrue(mensajeCobroComprometido(c.vencidos[0], "X", soles).contains("hace unos días"))
    }

    @Test fun el_profesional_no_ve_el_aviso_de_cobros() {
        assertFalse(notificacionVisible(TIPO_COBRO_COMPROMETIDO, puedeCobrar = false))
        assertTrue(notificacionVisible(TIPO_COBRO_COMPROMETIDO, puedeCobrar = true))
        assertTrue(notificacionVisible("cita_confirmada", puedeCobrar = false))
        assertTrue(notificacionVisible(null, puedeCobrar = false))
    }
}
