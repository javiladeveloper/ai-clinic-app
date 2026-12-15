package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Inicio «Negocio» del admin (García, 15/12/2026): lectura del contrato y «Atendidos» sin controles. */
class InicioNegocioTest {

    @Test
    fun leeLaRespuestaCompleta() {
        val r = parsearInicioNegocio(
            """{"finanzas":true,"hoy":"2026-12-15","moneda":"PEN",
               "dinero":{"hoy":{"ingresos":150.5,"salidas":30,"queda":120.5},"mes":{"ingresos":900,"salidas":300,"neto":600}},
               "deudores":{"total":450,"pacientes":2,"lista":[{"pacienteId":"p2","nombre":"Luis","debe":300,"tratamientos":1}]},
               "atendidos":{"conCosto":3,"sinCostoIds":["c9"]},"extra":1}""",
        )
        assertNotNull(r)
        assertTrue(r.finanzas)
        assertEquals(120.5, r.dinero?.hoy?.queda)
        assertEquals(600.0, r.dinero?.mes?.neto)
        assertEquals(2, r.deudores.pacientes)
        assertEquals("Luis", r.deudores.lista.first().nombre)
        assertEquals(listOf("c9"), r.atendidos.sinCostoIds)
    }

    @Test
    fun planSinKardexNoTraeDinero() {
        val r = parsearInicioNegocio("""{"finanzas":false,"hoy":"2026-12-15","moneda":"PEN","dinero":null,"deudores":{"total":0,"pacientes":0,"lista":[]},"atendidos":{"conCosto":0,"sinCostoIds":[]}}""")
        assertNotNull(r)
        assertFalse(r.finanzas)
        assertNull(r.dinero)
    }

    @Test
    fun basuraDevuelveNull() {
        assertNull(parsearInicioNegocio("<html>error</html>"))
    }

    @Test
    fun soloAdminOReportesVenNegocio() {
        assertTrue(veInicioNegocio(esAdmin = true, puedeReportes = false))
        assertTrue(veInicioNegocio(esAdmin = false, puedeReportes = true))
        assertFalse(veInicioNegocio(esAdmin = false, puedeReportes = false))
    }

    @Test
    fun losControlesSalenDeAtendidos() {
        val agenda = listOf(
            CitaAgenda(id = "a", hora = "09:00", estado = "Completada", paciente = "Ana", procedimiento = "Consulta"),
            CitaAgenda(id = "b", hora = "10:00", estado = "Completada", paciente = "Beto", procedimiento = "Control"),
            CitaAgenda(id = "c", hora = "11:00", estado = "Confirmada", paciente = "Caro", procedimiento = "Sesión"),
        )
        val (r, aparte) = separarSinCosto(resumenDelDia(agenda), setOf("b"))
        assertEquals(listOf("a"), r.de(GrupoDelDia.ATENDIDOS).map { it.id })
        assertEquals(listOf("b"), aparte.map { it.id })
        assertEquals(1, r.de(GrupoDelDia.POR_ATENDER).size)
    }

    @Test
    fun sinControlesNoCambiaNada() {
        val agenda = listOf(CitaAgenda(id = "a", hora = "09:00", estado = "Completada", paciente = "Ana", procedimiento = "Consulta"))
        val base = resumenDelDia(agenda)
        val (r, aparte) = separarSinCosto(base, emptySet())
        assertEquals(base, r)
        assertTrue(aparte.isEmpty())
    }
}
