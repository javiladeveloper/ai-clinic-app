package pe.saniape.app.data

import pe.saniape.app.data.staff.StaffContextoRepo
import pe.saniape.app.data.staff.horaDeMin
import pe.saniape.app.data.staff.horaDeMovimiento
import pe.saniape.app.ui.hora12
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Caso real (03/12/2026, demo capilar): en la misma pantalla convivían «7:00 p. m.»
 * y «07:00 PM». La clínica elige 12 h o 24 h en la web (configuracion.formato_hora)
 * y la app lo recibe en /api/staff/contexto. Gemelo de lib/__tests__/formato-hora.test.ts.
 */
class FormatoHoraTest {
    @AfterTest fun volverA12() = FormatoHora.fijar(null)

    @Test fun doce_horas_por_defecto_como_la_web() {
        assertEquals("7:30 p. m.", horaEnFormato("19:30"))
        assertEquals("12:00 a. m.", horaEnFormato("00:00"))
        assertEquals("12:15 p. m.", horaEnFormato("12:15:00"))
        assertEquals("7:00 p. m.", hora12("19:00"))
        assertEquals("—", hora12(null))
    }

    @Test fun veinticuatro_horas_en_toda_la_app() {
        FormatoHora.fijar("24h")
        assertTrue(FormatoHora.es24)
        assertEquals("19:30", hora12("19:30"))
        assertEquals("07:05", hora12("7:05"))
        assertEquals("16:30", horaDeMin(990))
        assertEquals("16:30", horaDeMin(990, corta = true))
        assertEquals("13:49", horaDeMovimiento("2026-10-08T18:49:00Z"))
    }

    @Test fun lo_desconocido_es_doce_horas() {
        FormatoHora.fijar("24h")
        FormatoHora.fijar("raro")
        assertFalse(FormatoHora.es24)
        assertEquals("12h", FormatoHora.leer(null))
    }

    @Test fun el_contexto_trae_el_formato_y_un_servidor_viejo_queda_en_12h() {
        val conCampo = StaffContextoRepo.parsear(Json.parseToJsonElement("""{"clinicaId":"c1","formatoHora":"24h"}""").jsonObject)
        assertEquals("24h", conCampo.formatoHora)
        val viejo = StaffContextoRepo.parsear(Json.parseToJsonElement("""{"clinicaId":"c1"}""").jsonObject)
        assertEquals("12h", viejo.formatoHora)
    }
}
