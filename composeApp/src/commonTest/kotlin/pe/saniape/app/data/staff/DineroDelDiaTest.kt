package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

// 14/12/2026, CLINICA GARCIA: el admin quiere ver en el Inicio, sin entrar a la
// ficha, si cada paciente de hoy vino y si pagó. Gemelo de lib/__tests__/dinero-del-dia.test.ts.
class DineroDelDiaTest {
    private val soles: (Double) -> String = { "S/ ${it.toInt()}" }

    @Test
    fun asistenciaComoComoVaElDia() {
        assertEquals("atendido", asistenciaDeCita("Completada", false))
        assertEquals("no_vino", asistenciaDeCita("No asistió", false))
        assertEquals("no_vino", asistenciaDeCita("Confirmada", true))
        assertEquals("cancelo", asistenciaDeCita("Cancelada", false))
        assertEquals("reprogramo", asistenciaDeCita("Reprogramada", false))
        assertEquals("por_atender", asistenciaDeCita("Pendiente", null))
    }

    @Test
    fun pagoElTotal() {
        val d = DineroCita(asistencia = "atendido", costo = 150.0, pagado = 150.0, estado = "pagado")
        assertEquals(ChipDinero("Pagó S/ 150", TonoDinero.OK), chipDinero(d, d.asistencia, soles))
    }

    @Test
    fun atendidoConSaldoEsDeuda_porAtenderEsPorCobrar() {
        val d = DineroCita(costo = 150.0, pagado = 50.0, debe = 100.0, estado = "parcial")
        assertEquals(ChipDinero("Debe S/ 100", TonoDinero.DEBE), chipDinero(d, "atendido", soles))
        val sinPagar = DineroCita(costo = 80.0, debe = 80.0, estado = "debe")
        assertEquals(ChipDinero("S/ 80 por cobrar", TonoDinero.PEND), chipDinero(sinPagar, "por_atender", soles))
    }

    @Test
    fun paqueteHablaDelPaquete() {
        val t = SaldoTrat("t1", "Rehabilitación", 600.0, 400.0, 200.0)
        val d = DineroCita(esPaquete = true, estado = "parcial", tratamiento = t, debeTotal = 200.0)
        assertEquals(ChipDinero("Paquete · debe S/ 200", TonoDinero.DEBE), chipDinero(d, "atendido", soles))
    }

    @Test
    fun canceladaSinChip() {
        assertNull(chipDinero(DineroCita(costo = 100.0, debe = 100.0), "cancelo", soles))
    }

    // Demo LUMINA 15/12: quien no vino salía «S/ 150 por cobrar» — no va a pagarla.
    @Test
    fun noVinoSinPagoSinChipYConAdelantoMuestraLoPagado() {
        assertNull(chipDinero(DineroCita(costo = 150.0, debe = 150.0), "no_vino", soles))
        assertEquals(ChipDinero("Pagó S/ 50", TonoDinero.OK), chipDinero(DineroCita(costo = 150.0, pagado = 50.0, debe = 100.0), "no_vino", soles))
    }

    @Test
    fun leeLaRespuestaDelServidor() {
        val cuerpo = """{"resumen":{"cobrado":250,"porCobrar":150,"deben":350},
          "citas":{"c1":{"asistencia":"atendido","pacienteId":"p1","costo":100,"pagado":60,"debe":40,
          "metodo":"Yape","estado":"parcial","esPaquete":false,"tratamiento":null,
          "otros":[{"id":"a","nombre":"Ortodoncia","acordado":500,"pagado":200,"debe":300}],"debeTotal":340,"extra":1}}}"""
        val r = assertNotNull(parsearDineroDelDia(cuerpo))
        assertEquals(ResumenDinero(250.0, 150.0, 350.0), r.resumen)
        val c1 = assertNotNull(r.citas["c1"])
        assertEquals("Yape", c1.metodo)
        assertEquals(listOf("Ortodoncia"), c1.otros.map { it.nombre })
        assertEquals(340.0, c1.debeTotal)
    }
}
