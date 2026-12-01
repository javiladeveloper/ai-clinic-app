package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlinx.serialization.json.JsonPrimitive
import pe.saniape.app.ui.CampaniaMetaPendiente

/**
 * Campañas de Meta → promos de Sania en la app (01/12/2026). Gemelo de
 * lib/__tests__/campanias-meta.test.ts: el prellenado sale igual que en la web.
 */
class CampaniasMetaTest {
    private val catalogo = listOf(
        ServicioApp(id = "tox", nombre = "TOXINA BOTULINICA FULL FACE", estado = "Activo"),
        ServicioApp(id = "limp", nombre = "Limpieza facial profunda", estado = "Activo"),
        ServicioApp(id = "hilos", nombre = "Hilos tensores", estado = "Inactivo"),
    )

    @Test fun descuentoDelAnuncio() {
        assertEquals("porcentaje" to "20", promoDelTexto("20 % en toxina", FormCampania()).let { it.tipo to it.valor })
        assertEquals(Triple("paquete_fijo", "3", "500"), promoDelTexto("3 sesiones a S/ 500", FormCampania()).let { Triple(it.tipo, it.cantidad, it.precio) })
        assertEquals("precio_fijo" to "99", promoDelTexto("Limpieza facial a solo S/ 99", FormCampania()).let { it.tipo to it.precio })
        assertEquals("monto_fijo" to "50", promoDelTexto("S/ 50 de descuento", FormCampania()).let { it.tipo to it.valor })
    }

    @Test fun serviciosQueNombra() {
        assertEquals(listOf("tox"), serviciosDelTexto("Botox para tu frente", catalogo))
        assertEquals(listOf("limp"), serviciosDelTexto("Limpieza facial a solo S/ 99", catalogo))
        assertEquals(emptyList(), serviciosDelTexto("Hilos tensores en promo", catalogo))
    }

    @Test fun formularioPrellenadoYUnido() {
        val f = sugerirDesdeMeta(
            CampaniaMetaApp(id = "120257343052720311", nombre = "Limpieza facial a solo S/ 99 (prueba Sania)", estado = "ACTIVE"),
            catalogo, hoy = "2026-12-01",
        )
        assertEquals("precio_fijo", f.tipo)
        assertEquals("99", f.precio)
        assertEquals(listOf("limp"), f.serviciosIds)
        assertEquals("servicios", f.alcance)
        assertEquals("2026-12-01", f.desde)
        val cuerpo = cuerpoGuardarCampania(f, id = null)
        assertEquals(JsonPrimitive("120257343052720311"), cuerpo["meta_campania_id"])
        assertEquals(JsonPrimitive("ACTIVE"), cuerpo["meta_estado"])
        // Editar nunca toca la unión.
        assertFalse(cuerpoGuardarCampania(f, id = "c1").containsKey("meta_campania_id"))
    }

    @Test fun elAvisoAbreEsaCampania() {
        assertEquals("120257343052720311", CampaniaMetaPendiente.idDeUrl("/campanias?meta=120257343052720311"))
        assertNull(CampaniaMetaPendiente.idDeUrl("/mensajes?lead=abc"))
        assertNull(CampaniaMetaPendiente.idDeUrl("/campanias?meta=abc"))
    }

    @Test fun estadosEnPalabras() {
        assertEquals("Activa", estadoMetaLegible("ACTIVE"))
        assertEquals("Pausada", estadoMetaLegible("CAMPAIGN_PAUSED"))
        assertTrue(estadoMetaLegible(null) == "—")
    }
}
