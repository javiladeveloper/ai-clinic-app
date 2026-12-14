package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Gemelo de lib/__tests__/cobro-a-tratamiento.test.ts (web, 14/12/2026). */
class CobroATratamientoTest {

    private fun t(id: String, estado: String? = "Activo", origen: String? = null, creado: String = "2026-12-01") =
        TratamientoParaCobro(id, estado, origen, creado, "Plan $id")

    @Test
    fun primeroElQueNacioDeLaCita() {
        val lista = listOf(t("viejo", creado = "2026-11-01"), t("nuevo", creado = "2026-12-10"), t("deCita", origen = "c1", creado = "2026-12-05"))
        assertEquals(listOf("deCita", "nuevo", "viejo"), tratamientosParaCobro(lista, "c1").map { it.id })
    }

    @Test
    fun sinElDeLaCitaPrimeroElActivoMasReciente() {
        val lista = listOf(t("alta", estado = "Alta", creado = "2026-12-12"), t("activo", creado = "2026-12-01"))
        assertEquals(listOf("activo", "alta"), tratamientosParaCobro(lista, "c1").map { it.id })
    }

    @Test
    fun losCanceladosYEliminadosNoSeOfrecen() {
        val lista = listOf(t("a"), t("b", estado = "Cancelado"), t("c", estado = "Eliminado"))
        assertEquals(listOf("a"), tratamientosParaCobro(lista, "c1").map { it.id })
    }

    @Test
    fun cobroDeLaCita() {
        assertEquals(50.0, cobroDeLaCitaParaPlan("Evaluación", "Completada", 50.0, "2026-12-14T10:00:00Z"))
        assertNull(cobroDeLaCitaParaPlan("Sesión", "Completada", 50.0, "2026-12-14T10:00:00Z"))
        assertNull(cobroDeLaCitaParaPlan("Consulta", "Completada", 50.0, null))
        assertNull(cobroDeLaCitaParaPlan("Consulta", "Cancelada", 50.0, "2026-12-14T10:00:00Z"))
        assertNull(cobroDeLaCitaParaPlan("Consulta", "Completada", 0.0, "2026-12-14T10:00:00Z"))
    }

    @Test
    fun mensajes() {
        val m = mensajeCobroPasado(40.0, 0.0, "PEN", false, "Fisioterapia")
        assertTrue(m.contains("abonados a «Fisioterapia»") && !m.contains("Sobran"), m)
        assertTrue(mensajeCobroPasado(40.0, 20.0, "PEN", false, "X").contains("saldo a favor"))
        assertTrue(mensajeCobroPasado(0.0, 0.0, "PEN", true, "X").contains("ya estaba abonado"))
        assertTrue(mensajeErrorCobroATratamiento(0, null).startsWith("Sin conexión"))
        assertEquals("El paciente no debe nada", mensajeErrorCobroATratamiento(409, "El paciente no debe nada"))
    }

    @Test
    fun yaResueltoNoSeAvisaAlCrearElPlan() {
        assertTrue("SIN_COBRO_EN_CAJA" in CODIGOS_COBRO_YA_RESUELTO && "YA_APLICADO" in CODIGOS_COBRO_YA_RESUELTO)
    }
}
