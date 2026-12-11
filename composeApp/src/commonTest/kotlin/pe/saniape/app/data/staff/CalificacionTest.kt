package pe.saniape.app.data.staff

import pe.saniape.app.data.ResenaTienda
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * «Califícanos» (encuesta propia) y la reseña de la tienda: dos cosas aparte.
 * La encuesta la decide el servidor; la de la tienda, el teléfono, y nunca van
 * pegadas (Google pide no preguntar opiniones justo antes de su ventana).
 */
class CalificacionTest {

    @Test fun elSoftwareEsObligatorioYElSoportePuedeIrVacio() {
        assertFalse(calificacionLista(software = 0, soporte = 5))
        assertTrue(calificacionLista(software = 4, soporte = 0))
        assertTrue(calificacionLista(software = 5, soporte = 5))
        assertFalse(calificacionLista(software = 6, soporte = 0))
    }

    @Test fun elCuerpoNoMandaSoporteNiComentarioVacios() {
        val sinSoporte = cuerpoCalificacion(software = 4, soporte = 0, comentario = "   ", version = "2.110.0")
        assertEquals("4", sinSoporte["software"].toString())
        assertNull(sinSoporte["soporte"])
        assertNull(sinSoporte["comentario"])
        assertEquals("\"app\"", sinSoporte["origen"].toString())
        assertEquals("\"2.110.0\"", sinSoporte["version"].toString())
    }

    @Test fun elCuerpoRecortaElComentario() {
        val c = cuerpoCalificacion(5, 3, "  " + "x".repeat(COMENTARIO_CALIFICACION_MAX + 20) + "  ", "2.110.0")
        assertEquals("3", c["soporte"].toString())
        // comillas incluidas en el toString del JSON
        assertEquals(COMENTARIO_CALIFICACION_MAX + 2, c["comentario"].toString().length)
    }

    @Test fun soloPreguntaSiElServidorDiceQueToca() {
        assertTrue(parsearPedirCalificacion("""{"pedir":true}"""))
        assertFalse(parsearPedirCalificacion("""{"pedir":false}"""))
        assertFalse(parsearPedirCalificacion("""{"error":"No autenticado"}"""))
        assertFalse(parsearPedirCalificacion("<html>502</html>"))
        assertFalse(parsearPedirCalificacion(""))
    }

    // ── Reseña de la tienda ──
    private val dia = 86_400_000L
    private val ahora = 400 * dia
    private fun pedir(
        momentos: Int = ResenaTienda.MOMENTOS_NECESARIOS,
        primero: Long? = ahora - 30 * dia,
        ultima: Long? = null,
        encuesta: Long? = null,
        enSesion: Boolean = false,
    ) = ResenaTienda.debePedir(momentos, primero, ultima, encuesta, ahora, enSesion)

    @Test fun laResenaSePideTrasVariosAciertosYUnaSemanaDeUso() {
        assertTrue(pedir())
        assertFalse(pedir(momentos = ResenaTienda.MOMENTOS_NECESARIOS - 1))
        assertFalse(pedir(primero = ahora - (ResenaTienda.DIAS_DE_USO - 1) * dia))
        assertFalse(pedir(primero = null))
    }

    @Test fun laResenaNoSeRepiteAntesDeCuatroMeses() {
        assertFalse(pedir(ultima = ahora - (ResenaTienda.DIAS_ENTRE_RESENAS - 1) * dia))
        assertTrue(pedir(ultima = ahora - ResenaTienda.DIAS_ENTRE_RESENAS * dia))
    }

    @Test fun laResenaNuncaVaPegadaANuestraEncuesta() {
        assertFalse(pedir(enSesion = true))
        assertFalse(pedir(encuesta = ahora - (ResenaTienda.DIAS_LEJOS_DE_ENCUESTA - 1) * dia))
        assertTrue(pedir(encuesta = ahora - ResenaTienda.DIAS_LEJOS_DE_ENCUESTA * dia))
    }
}
