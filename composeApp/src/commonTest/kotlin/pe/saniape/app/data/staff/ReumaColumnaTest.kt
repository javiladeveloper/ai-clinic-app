package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FISIOSALUD (02/12/2026): «solo me permite la parte delantera y necesito marcar la
 * columna». La app descartaba los ids que no conocía: editar desde el teléfono una
 * evaluación con columna la habría borrado. Gemelo de lib/__tests__/reuma-columna.test.ts.
 */
class ReumaColumnaTest {
    @Test
    fun laColumnaHechaEnLaWebSeConservaAlLeerla() {
        val fila = Json.parseToJsonElement(
            """{"id":"e1","fecha":"2026-12-02","articulaciones":{"columna_lumbar":{"d":true},"columna_dorsal":{"d":true},"sacroiliaca_der":{"d":true,"i":true},"hombro_der":{"d":true}}}""",
        ).jsonObject
        val ev = evaluacionReumaDeJson(fila)!!
        assertEquals(setOf("columna_lumbar", "columna_dorsal", "sacroiliaca_der", "hombro_der"), ev.articulaciones.keys)
    }

    @Test
    fun noEntraEnLas28() {
        val c = conteosReuma(mapOf("columna_lumbar" to EstadoArticulacion(d = true), "hombro_der" to EstadoArticulacion(d = true)))
        assertEquals(1, c.nad28)
        assertEquals(2, c.dolorosas)
        assertTrue(ARTICULACIONES_ESPALDA_REUMA.none { it.en28 })
    }

    @Test
    fun deEspaldaLaDerechaQuedaALaDerecha() {
        val d = articulacionReumaDe("sacroiliaca_der")!!; val i = articulacionReumaDe("sacroiliaca_izq")!!
        assertTrue(d.x > i.x)
        assertEquals("espalda", d.vista)
    }
}
