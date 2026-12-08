package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Gemelo de lib/__tests__/etiquetar-lote.test.ts (INHALA 07/12/2026). */
class EtiquetarLoteTest {
    @Test fun usa_la_escritura_que_ya_tiene_la_clinica() {
        assertEquals("Paquete mix", etiquetaParaLote("  paquete MIX ", listOf("Paquete mix", "Relax")))
        assertEquals("Convenio", etiquetaParaLote("convenio", listOf("Relax")))
        assertNull(etiquetaParaLote("   "))
    }

    @Test fun mensajes_como_la_web() {
        assertEquals("«Relax» agregada a 3 pacientes (2 ya la tenían)", mensajeEtiquetarLote(false, "Relax", 3, 5))
        assertEquals("Todos ya tenían «Relax»", mensajeEtiquetarLote(false, "Relax", 0, 5))
        assertEquals("«Relax» quitada a 1 paciente", mensajeEtiquetarLote(true, "Relax", 1, 4))
        assertEquals("Ninguno tenía «Relax»", mensajeEtiquetarLote(true, "Relax", 0, 4))
    }
}
