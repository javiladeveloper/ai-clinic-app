package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanPorPartesTest {
    private fun item(clave: String, precio: Double, cantidad: Int = 1, producto: String? = null) =
        itemLibre(clave, precio, cantidad).copy(clave = clave, productoId = producto)

    private fun plan(items: List<ItemPresupuesto>, tipo: String? = null, valor: Double = 0.0, estado: String = "Borrador", id: String = "p1") = Presupuesto(
        id = id, pacienteId = "pac", sedeId = null, moneda = "PEN", citaId = "c1", terapeutaId = null, especialidadId = null,
        titulo = "Plan", items = items, descuentoTipo = tipo, descuentoValor = valor, notasPaciente = null, notasInternas = null,
        vigenciaHasta = "2026-12-31", estado = estado,
    )

    @Test fun llevaTodoONadaNoSeParte() {
        val p = plan(listOf(item("a", 100.0), item("b", 200.0)))
        assertNull(partirPresupuesto(p, listOf("a", "b")))
        assertNull(partirPresupuesto(p, listOf("zzz")))
    }

    @Test fun elPorcentajeSeConservaEnLasDosPartes() {
        val p = plan(listOf(item("a", 100.0), item("b", 200.0)), "porcentaje", 10.0)
        val (si, no) = partirPresupuesto(p, listOf("a"))!!
        assertEquals(listOf("a"), si.items.map { it.clave })
        assertEquals("porcentaje", si.descuentoTipo); assertEquals(10.0, si.descuentoValor)
        assertEquals("porcentaje", no.descuentoTipo); assertEquals(10.0, no.descuentoValor)
    }

    @Test fun elMontoSeReparteYLaSumaEsElDescuentoEntero() {
        // García: 5 cosas con S/ 100 de descuento; lleva 3.
        val p = plan(listOf(item("a", 300.0), item("b", 200.0), item("c", 100.0), item("d", 250.0), item("e", 150.0)), "monto", 100.0)
        val (si, no) = partirPresupuesto(p, listOf("a", "b", "c"))!!
        assertEquals(100.0, si.descuentoValor + no.descuentoValor, 0.001)
        assertEquals(60.0, si.descuentoValor, 0.001)   // 600 de 1000 → 60
        assertEquals(40.0, no.descuentoValor, 0.001)
    }

    @Test fun precioFinalBajaPeroNuncaSube() {
        val items = listOf(item("a", 300.0), item("b", 200.0))
        assertEquals(DescuentoFinal(true, "monto", 50.0), descuentoParaTotal(items, 450.0, "PEN"))
        assertEquals(DescuentoFinal(true), descuentoParaTotal(items, 500.0, "PEN"))   // sin descuento
        assertFalse(descuentoParaTotal(items, 501.0, "PEN").ok)
        assertFalse(descuentoParaTotal(items, null, "PEN").ok)
        assertFalse(descuentoParaTotal(items, 450.123, "PEN").ok)
    }

    @Test fun losProductosLlevanSuParteDelDescuento() {
        val p = plan(listOf(item("serv", 800.0), item("crema", 100.0, 2, producto = "11111111-1111-4111-8111-111111111111")), "monto", 100.0, "Aceptado")
        val v = productosAVender(p)
        assertEquals(1, v.lineas.size)
        assertEquals(180.0, v.total, 0.001)   // 200 − 20 (su quinta parte del descuento)
    }

    @Test fun elPlanAbiertoDeLaCitaSeEditaEnVezDeCrearOtro() {
        val a = plan(listOf(item("a", 100.0)), estado = "Aceptado", id = "viejo")
        val b = plan(listOf(item("b", 100.0)), estado = "Borrador", id = "abierto")
        val otraCita = b.copy(id = "ajeno", citaId = "c2")
        assertEquals("abierto", pe.saniape.app.ui.clinica.presupuestos.planAbiertoDeCita(listOf(a, otraCita, b), "c1")?.id)
        assertNull(pe.saniape.app.ui.clinica.presupuestos.planAbiertoDeCita(listOf(a, otraCita), "c1"))
    }

    @Test fun resumenDelPlanEnLaCita() {
        val serv = item("serv", 800.0)
        val crema = item("crema", 100.0, producto = "11111111-1111-4111-8111-111111111111")
        assertNull(resumenPlanDeCita(emptyList(), emptySet()))
        assertEquals("🧾 Plan por aceptar · S/ 800.00", resumenPlanDeCita(listOf(plan(listOf(serv))), emptySet())!!.texto)
        val aceptado = plan(listOf(serv, crema), estado = "Aceptado")
        assertEquals("🩺 Plan aceptado: falta crear tratamientos", resumenPlanDeCita(listOf(aceptado), emptySet())!!.texto)
        val convertido = aceptado.copy(convertidoAt = "2026-12-12T10:00:00Z")
        val porCobrar = resumenPlanDeCita(listOf(convertido), emptySet())!!
        assertEquals("🛍 Productos por cobrar · S/ 100.00", porCobrar.texto); assertTrue(porCobrar.pendiente)
        // Ya vendidos, o «Ya no los lleva»: no queda nada pendiente.
        assertFalse(resumenPlanDeCita(listOf(convertido), setOf("p1"))!!.pendiente)
        assertFalse(resumenPlanDeCita(listOf(convertido.copy(productosDescartadosAt = "2026-12-12T11:00:00Z")), emptySet())!!.pendiente)
        // Puros productos: no hay tratamientos que crear.
        assertEquals("🛍 Productos por cobrar · S/ 100.00", resumenPlanDeCita(listOf(plan(listOf(crema), estado = "Aceptado")), emptySet())!!.texto)
    }
}
