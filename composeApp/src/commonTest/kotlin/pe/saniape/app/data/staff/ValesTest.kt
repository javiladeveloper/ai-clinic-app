package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 🧾 Vales al personal (INHALA 08/12/2026): «las fisios sacan dinero de caja
 * para una merienda y se descuenta de su bono». La app los anota en el cierre
 * de caja y lista los del día; el descuento lo hace el servidor.
 */
class ValesTest {

    private val respuesta = Json.parseToJsonElement(
        """
        {"vales":[
          {"id":"v2","terapeuta_id":"joyce","fecha":"2026-12-08","created_at":"2026-12-08T17:30:00Z","monto":"7.5","motivo":"Pasaje","metodo_pago":"Yape","estado":"activo","sede_id":null,"pendiente":7.5},
          {"id":"v1","terapeuta_id":"joyce","fecha":"2026-12-08","created_at":"2026-12-08T15:10:00Z","monto":8,"motivo":"Merienda","metodo_pago":"Efectivo","estado":"activo","sede_id":"sede-a","pendiente":8},
          {"id":"v0","terapeuta_id":"mishel","fecha":"2026-12-07","monto":20,"motivo":"Almuerzo","metodo_pago":"Efectivo","estado":"activo","sede_id":"sede-a","pendiente":0},
          {"id":"roto","fecha":"2026-12-08","monto":5}
        ],"esAdmin":true}
        """.trimIndent()
    ).jsonObject

    @Test
    fun leeLaRespuestaYSaltaFilasRotas() {
        val vales = Vales.parsear(respuesta)
        assertEquals(listOf("v2", "v1", "v0"), vales.map { it.id })
        assertEquals(7.5, vales[0].monto)          // el monto llega como texto o número
        assertEquals(0.0, vales[2].pendiente)
    }

    @Test
    fun soloLosDelDiaDeLaCajaYEnOrden() {
        val vales = Vales.parsear(respuesta)
        assertEquals(listOf("v1", "v2"), Vales.delDia(vales, "2026-12-08", null).map { it.id })
        // Multisede: cada local cuadra su cajón.
        assertEquals(listOf("v1"), Vales.delDia(vales, "2026-12-08", "sede-a").map { it.id })
    }

    @Test
    fun sinRespuestaNoHayVales() {
        assertEquals(emptyList(), Vales.parsear(null))
    }

    @Test
    fun diceQueFaltaAntesDeAnotar() {
        assertEquals("Elige a quién se le da el vale", Vales.validar(null, 8.0, "Merienda", "Efectivo"))
        assertEquals("Escribe cuánto sacó", Vales.validar("joyce", 0.0, "Merienda", "Efectivo"))
        assertEquals("Escribe cuánto sacó", Vales.validar("joyce", null, "Merienda", "Efectivo"))
        assertEquals("Escribe para qué es (por ejemplo, «merienda»)", Vales.validar("joyce", 8.0, "  ", "Efectivo"))
        assertNull(Vales.validar("joyce", 8.0, "Merienda", "Efectivo"))
    }

    @Test
    fun sinElegirSaleDelEfectivo() {
        assertEquals("Efectivo", Vales.metodoPorDefecto(listOf("Yape", "Efectivo", "Plin")))
        assertEquals("Yape", Vales.metodoPorDefecto(listOf("Yape", "Plin")))
        assertNull(Vales.metodoPorDefecto(emptyList()))
    }
}
