package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/** Qué sesión será la cita al elegir el tratamiento (gemelo de lib/__tests__/sesion-de-la-cita.test.ts). */
class SesionDeLaCitaTest {
    private fun ses(id: String, numero: Int, estado: String) = SesionParaCuenta(id, numero, estado)

    @Test
    fun paqueteConLugarEsLaSiguienteSinExceder() {
        val r = sesionDeLaCita(4, "Paquete", listOf(ses("a", 1, "Completada"), ses("b", 2, "Completada")), emptySet())
        assertEquals(SesionDeLaCita(numero = 3, total = 4, hechas = 2, pendientes = 0, excede = false), r)
        assertEquals("Será la sesión 3 de 4 · 2 hechas", textoSesionDeLaCita(r))
    }

    @Test
    fun lasAgendadasCuentanYLaQuintaDeUnPaqueteDeCuatroExcede() {
        val r = sesionDeLaCita(4, "Paquete", listOf(
            ses("a", 1, "Completada"), ses("b", 2, "Completada"), ses("c", 3, "Programada"), ses("d", 4, "Programada"),
        ), setOf("c", "d"))
        assertEquals(SesionDeLaCita(numero = 5, total = 4, hechas = 2, pendientes = 2, excede = true), r)
        assertEquals("Será la sesión 5 de 4 · 2 hechas · 2 agendadas", textoSesionDeLaCita(r))
    }

    @Test
    fun canceladasYNoAsistioNoOcupanLugar() {
        val r = sesionDeLaCita(4, "Paquete", listOf(
            ses("a", 1, "Completada"), ses("b", 2, "Cancelada"), ses("c", 2, "No asistió"),
        ), emptySet())
        assertEquals(2, r.numero)
        assertEquals(false, r.excede)
    }

    @Test
    fun unaPlanificadaSinCitaLaTomaEstaCita() {
        val r = sesionDeLaCita(4, "Paquete", listOf(
            ses("a", 1, "Completada"), ses("b", 2, "Completada"), ses("c", 3, "Completada"), ses("d", 4, "Planificada"),
        ), emptySet())
        assertEquals(SesionDeLaCita(numero = 4, total = 4, hechas = 3, pendientes = 0, excede = false), r)
    }

    @Test
    fun laPlanificadaQueYaTieneSuCitaEstaOcupada() {
        val r = sesionDeLaCita(4, "Paquete", listOf(
            ses("a", 1, "Completada"), ses("b", 2, "Completada"), ses("c", 3, "Completada"), ses("d", 4, "Planificada"),
        ), setOf("d"))
        assertEquals(5, r.numero)
        assertEquals(true, r.excede)
    }

    @Test
    fun sesionSueltaCobraCadaUnaYNoExcede() {
        val r = sesionDeLaCita(2, "Sesión suelta", listOf(ses("a", 1, "Completada"), ses("b", 2, "Completada")), emptySet())
        assertEquals(3, r.numero)
        assertEquals(false, r.excede)
    }

    @Test
    fun sinTotalNuncaExcede() {
        val r = sesionDeLaCita(null, "Paquete", listOf(ses("a", 1, "Completada")), emptySet())
        assertEquals(SesionDeLaCita(numero = 2, total = null, hechas = 1, pendientes = 0, excede = false), r)
        assertEquals("Será la sesión 2 · 1 hecha", textoSesionDeLaCita(r))
    }

    @Test
    fun elPaqueteCompletoSeAmpliaConElPrecioDeCatalogo() {
        val t = TratamientoRef(
            id = "t", procedimiento = "Paquete aliviador", modalidad = "Paquete", terapeutaId = null,
            totalSesiones = 4, precioPorSesion = 70.0, procedimientoId = "p", precioServicio = 70.0,
        )
        val a = ampliableDeTratamiento(t)
        assertEquals("p", a.procedimientoId)
        assertEquals(4, a.totalSesiones)
        assertEquals(70.0, precioListaAmpliacion(a, 1))
        assertEquals(140.0, precioListaAmpliacion(a, 2))
        assertEquals(
            "Paquete completo (2 hechas + 2 agendadas de 4): la sesión 5 va fuera. Amplíalo para agendarla.",
            textoPaqueteCompleto(SesionDeLaCita(numero = 5, total = 4, hechas = 2, pendientes = 2, excede = true)),
        )
    }
}
