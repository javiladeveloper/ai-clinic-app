package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MetaDelMesTest {
    private val soles: (Double) -> String = { "S/ ${it.toLong()}" }

    @Test
    fun leeLaRespuestaConMontos() {
        val m = parsearMetaDelMes(
            """{"activa":true,"mes":"2026-12","nombre":"diciembre","horasMes":213,"progreso":28,
               "premioActual":0,"premioSiguiente":100,"ultimo":false,"venta":7510,"falta":18490,
               "siguiente":26000,"bloques":[{"venta":26000,"premio":100}],"porPagar":null}""",
        )!!
        assertTrue(m.visible())
        assertEquals("S/ 7510 de S/ 26000 · faltan S/ 18490", m.lineaAvance(soles))
        assertEquals("siguiente: S/ 100 c/u", m.lineaPremio(soles))
    }

    @Test
    fun sinMetaConfiguradaNoSeVe() {
        assertFalse(parsearMetaDelMes("""{"activa":false,"puedeConfigurar":true}""")!!.visible())
        assertFalse(parsearMetaDelMes("""{"activa":true,"necesitaSede":true}""")!!.visible())
    }

    @Test
    fun sinMontosMuestraElPorcentaje() {
        val m = MetaDelMes(activa = true, progreso = 40, premioActual = 100.0, premioSiguiente = 200.0)
        assertEquals("40% del siguiente bloque", m.lineaAvance(soles))
        assertEquals("Ganado: S/ 100 c/u · siguiente: S/ 200 c/u", m.lineaPremio(soles))
    }

    @Test
    fun ultimoBloque() {
        val m = MetaDelMes(activa = true, progreso = 100, premioActual = 500.0, ultimo = true)
        assertEquals("¡Llegaron al último bloque!", m.lineaAvance(soles))
        assertEquals("Ganado: S/ 500 c/u", m.lineaPremio(soles))
        assertNull(MetaDelMes(activa = true).lineaPremio(soles))
    }
}
