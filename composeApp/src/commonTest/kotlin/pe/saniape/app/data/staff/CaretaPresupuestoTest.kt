package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Gemelo de lib/__tests__/careta-presupuesto.test.ts (web). Pedido de CLINICA
 * GARCIA (11/12/2026): la doctora marca en la careta qué se hará y dónde, y
 * recepción lo ve al cobrar. 12/12/2026, Jonathan: «en el app el tema de la
 * careta también debe estar».
 */
class CaretaPresupuestoTest {
    private fun item(clave: String, zonas: List<String> = emptyList(), producto: String? = null) =
        ItemPresupuesto(clave, null, "Servicio $clave", null, "simple", null, 1, 100.0, null, zonas = zonas, productoId = producto)

    @Test fun soloZonasDelRostroSinRepetirYEnOrden() {
        assertEquals(listOf("frente", "menton"), leerZonasCareta(listOf("menton", "frente", "frente", "no_existe")))
        assertEquals(emptyList(), leerZonasCareta(null))
    }

    @Test fun tocarMarcaYTocarOtraVezQuita() {
        val una = alternarZonaCareta(emptyList(), "glabela")
        assertEquals(listOf("glabela"), una)
        assertEquals(emptyList(), alternarZonaCareta(una, "glabela"))
        assertEquals(listOf("glabela"), alternarZonaCareta(una, "inventada"))
    }

    @Test fun elDetalleNombraLasZonasYJuntaDerechaEIzquierda() {
        assertEquals("Frente, Patas de gallo (ambos lados)", detalleDeZonas(listOf("frente", "patas_gallo_der", "patas_gallo_izq")))
        assertEquals("Pómulo (malar) derecha", detalleDeZonas(listOf("malar_der")))
        assertNull(detalleDeZonas(emptyList()))
    }

    @Test fun noPisaUnDetalleEscritoAMano() {
        assertEquals("50 U Botox", detalleTrasMarcar("50 U Botox", emptyList(), listOf("frente")))
        assertEquals("Frente", detalleTrasMarcar(null, emptyList(), listOf("frente")))
        assertEquals("Frente, Entrecejo (glabela)", detalleTrasMarcar("Frente", listOf("frente"), listOf("frente", "glabela")))
        assertNull(detalleTrasMarcar("Frente", listOf("frente"), emptyList()))
    }

    @Test fun elRostroDiceQueServicioVaEnCadaZona() {
        val c = caretaDe(listOf(item("a", listOf("frente", "glabela")), item("b"), item("c", listOf("glabela"))))
        assertEquals("1", c["frente"]?.texto)
        assertEquals("1·3", c["glabela"]?.texto)
        assertFalse(tieneCareta(listOf(item("a"))))
        assertTrue(tieneCareta(listOf(item("a", listOf("frente")))))
        assertFalse(caretaUsaPerfil(listOf(item("a", listOf("frente")))))
        assertTrue(caretaUsaPerfil(listOf(item("a", listOf("punta_nasal")))))
    }

    // El fallo que esto cierra: editar desde la app un plan armado en la web le
    // borraba la careta y convertía sus productos en servicios (los campos no viajaban).
    @Test fun editarDesdeLaAppNoPierdeLaCaretaNiElProducto() {
        val guardado = Json.parseToJsonElement(
            """[
              {"clave":"a","procedimiento_id":null,"nombre":"Toxina","detalle":"Frente","modo":"simple","unidad_label":null,"cantidad":1,"precio_unitario":600,"precio_lista":null,"zonas":["frente","x","patas_gallo_der"]},
              {"clave":"b","procedimiento_id":null,"nombre":"Protector solar","detalle":null,"modo":"simple","unidad_label":null,"cantidad":2,"precio_unitario":80,"precio_lista":80,"producto_id":"11111111-1111-4111-8111-111111111111"}
            ]""",
        )
        val items = leerItemsPresupuesto(guardado)
        assertEquals(listOf("frente", "patas_gallo_der"), items[0].zonas)
        assertEquals("11111111-1111-4111-8111-111111111111", items[1].productoId)
        assertTrue(esProductoPresu(items[1]))

        val deVuelta = itemsAJson(items)
        val a = deVuelta[0] as JsonObject
        val b = deVuelta[1] as JsonObject
        assertEquals(listOf("frente", "patas_gallo_der"), (a["zonas"] as JsonArray).map { (it as JsonPrimitive).content })
        assertFalse("productoId" in a)
        assertEquals("11111111-1111-4111-8111-111111111111", (b["productoId"] as JsonPrimitive).content)
        assertFalse("zonas" in b)
    }
}
