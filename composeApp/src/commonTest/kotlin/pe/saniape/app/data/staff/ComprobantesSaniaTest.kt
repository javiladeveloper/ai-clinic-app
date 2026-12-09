package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComprobantesSaniaTest {
    @Test
    fun la_factura_de_OMER_se_ve_valida_y_con_pdf() {
        // La fila real de noviembre (F001-00000002, aceptada por SUNAT).
        val o = Json.parseToJsonElement(
            """{"id":"d82b1e7c","tipo":"01","numero":"F001-00000002","estado":"accepted","importe_total":299,
               "concepto":"Suscripción Sania Plan Premium — mensual","anulado_at":null,
               "created_at":"2026-11-10T20:13:34.221795+00:00","norac_id":105}""",
        ).jsonObject
        val f = ComprobantesSania.parsearFila(o)!!
        assertEquals("Factura", ComprobantesSania.nombreTipo(f.tipo))
        assertEquals("2026-11-10", f.fecha)
        assertEquals(299.0, f.importe)
        assertTrue(f.tienePdf)
        assertTrue(ComprobantesSania.valido(f))
        assertEquals("Válido", ComprobantesSania.etiquetaEstado(f))
        // Anulada: deja de ser válida aunque SUNAT la haya aceptado.
        assertFalse(ComprobantesSania.valido(f.copy(anulado = true)))
    }

    @Test
    fun la_tarjeta_sale_de_la_suscripcion_o_del_cobro_mensual() {
        val sus = ComprobantesSania.parsearTarjeta(
            """{"habilitado":false,"suscripcion":{"tarjeta":{"marca":"Visa","ultimos4":"1234"},"proximoCobro":"2026-12-09","puedeCambiar":true}}""",
        )!!
        assertTrue(sus.suscripcion)
        assertEquals("Visa •••• 1234", ComprobantesSania.textoTarjeta(sus))
        assertEquals("2026-12-09", sus.proximoCobro)

        val mensual = ComprobantesSania.parsearTarjeta(
            """{"habilitado":true,"tarjeta":{"marca":"Mastercard","ultimos4":"9876"},"proximo":{"fecha":"2027-01-10","total":299}}""",
        )!!
        assertFalse(mensual.suscripcion)
        assertEquals("2027-01-10", mensual.proximoCobro)

        // Sin tarjeta (todavía no la guardó) o sin cobro habilitado: no se muestra nada.
        assertNull(ComprobantesSania.parsearTarjeta("""{"habilitado":true,"tarjeta":null}"""))
        assertNull(ComprobantesSania.parsearTarjeta("""{"habilitado":false}"""))
        // Culqi no respondió los dígitos: solo la marca.
        assertEquals("Visa", ComprobantesSania.textoTarjeta(TarjetaPlan("Visa", null, null, true)))
    }
}
