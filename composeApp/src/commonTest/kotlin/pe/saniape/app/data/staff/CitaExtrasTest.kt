package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CitaExtrasTest {
    @Test fun leeLoQueFaltaFirmarPorCita() {
        val m = consentimientosFaltanDeJson("""{"faltan":{"c1":[{"plantillaId":"p1","nombre":"Bótox"},{"plantillaId":"p2","nombre":"Rellenos"}],"c2":[]}}""")
        assertEquals(setOf("c1"), m.keys)
        assertEquals("✍ Falta firmar: Bótox y 1 más", textoFaltaFirmar(m.getValue("c1")))
        assertNull(textoFaltaFirmar(emptyList()))
        assertTrue(consentimientosFaltanDeJson("no es json").isEmpty())
        assertTrue(consentimientosFaltanDeJson("""{"faltan":{}}""").isEmpty())
    }

    @Test fun laDuracionSoloSeCambiaEnCitasPorAtender() {
        assertTrue(puedeCambiarDuracion("Pendiente")); assertTrue(puedeCambiarDuracion("Confirmada"))
        assertFalse(puedeCambiarDuracion("Completada")); assertFalse(puedeCambiarDuracion("Cancelada"))
        assertEquals("45 min", textoDuracionCita(45)); assertEquals("1 h", textoDuracionCita(60)); assertEquals("1 h 30", textoDuracionCita(90))
        // La duración que ya tiene la cita aparece aunque no sea redonda.
        assertEquals(listOf(15, 30, 45, 50, 60, 90, 120), opcionesDuracion(50))
    }

    @Test fun losDatosDeSaludVanYVuelvenConLaFormaDelServidor() {
        val leido = saludDeFichaDeJson("""{"salud":{"talla":"165","peso":"","enfermedades":"Diabetes","sintomas":"","alergias":"Penicilina","medicacion":"","accidentes":{"respuesta":"Sí","cual":"Cesárea","cuandoDonde":"2020"}},"ocultos":["sintomas"]}""")!!
        assertEquals(setOf("sintomas"), leido.ocultos)
        assertEquals("Enfermedades: Diabetes · Alergias: Penicilina · Cirugías/accidentes: Cesárea", resumenSalud(leido.salud))
        val j = datosSaludAJson(leido.salud.copy(accidentes = "No")).toString()
        // «No» limpia el detalle: no viaja un «cuál» que ya no aplica.
        assertTrue(j.contains(""""respuesta":"No""")); assertFalse(j.contains("Cesárea"))
        assertTrue(DatosSalud().vacio); assertFalse(leido.salud.vacio)
        assertNull(resumenSalud(DatosSalud()))
        assertNull(saludDeFichaDeJson("""{"error":"x"}"""))
    }
}
