package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Mismos casos que lib/__tests__/campos-ficha.test.ts (web). */
class CamposFichaTest {
    @Test fun losDeSiempreSalenSalvoQueSeApaguen() {
        assertTrue(CamposFicha().visible("talla_peso"))
        assertFalse(CamposFicha(ocultar = setOf("talla_peso")).visible("talla_peso"))
    }
    @Test fun alternativosSoloSiSeActivan() {
        assertFalse(CamposFicha().visible("email"))
        assertTrue(CamposFicha(mostrar = setOf("email")).visible("email"))
    }
    @Test fun conDatoGuardadoSaleIgual() = assertTrue(CamposFicha().visible("ocupacion", tieneValor = true))
}
