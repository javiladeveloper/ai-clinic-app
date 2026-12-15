package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * García 15/12/2026: deudas de productos (compras a cuenta) en Deudores y al elegir al
 * paciente para agendar. Mismos textos que lib/ventas-a-cuenta de la web.
 */
class DeudaPacienteTest {
    // Los montos de estos casos son enteros.
    private val soles: (Double) -> String = { "S/ ${it.toLong()}.00" }

    @Test
    fun tratamientosYProductosDiceElTotalConElDetalle() {
        val d = DeudaPaciente(tratamientos = 70.0, productos = 50.0, total = 120.0, compras = 1)
        assertEquals("Debe S/ 120.00 (S/ 50.00 en productos)", d.aviso(soles))
    }

    @Test
    fun soloProductosYPorRecoger() {
        val d = DeudaPaciente(productos = 50.0, total = 50.0, compras = 1, porRecoger = 1)
        assertEquals("Debe S/ 50.00 en productos · 1 compra por recoger", d.aviso(soles))
    }

    @Test
    fun pagadoPeroPorRecoger() {
        assertEquals("2 compras por recoger", DeudaPaciente(porRecoger = 2).aviso(soles))
    }

    @Test
    fun nadaQueAvisar() {
        assertNull(DeudaPaciente().aviso(soles))
    }

    @Test
    fun leeLaRespuestaDelServidor() {
        val d = parsearDeudaPaciente("""{"tratamientos":0,"productos":100,"total":100,"compras":1,"porRecoger":1,"extra":true}""")
        assertEquals(DeudaPaciente(productos = 100.0, total = 100.0, compras = 1, porRecoger = 1), d)
    }

    @Test
    fun deudorConComprasDiceTratamientosMasCompras() {
        assertEquals("2 tratamientos + 1 compra (S/ 40.00 en productos)",
            Deudor(debe = 140.0, tratamientos = 2, productos = 40.0, compras = 1).detalle(soles))
        assertEquals("1 compra a cuenta · S/ 25.00 en productos",
            Deudor(debe = 25.0, productos = 25.0, compras = 1).detalle(soles))
        assertEquals("1 tratamiento con saldo", Deudor(debe = 10.0, tratamientos = 1).detalle(soles))
    }
}
