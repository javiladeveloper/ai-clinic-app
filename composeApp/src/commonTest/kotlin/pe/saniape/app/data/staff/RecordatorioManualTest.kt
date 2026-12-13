package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

// 📲 Recordatorio con botones desde el WhatsApp de la clínica (12/12/2026).
class RecordatorioManualTest {
    @Test fun enviadoConBotones() {
        val r = resultadoRecordatorioDeJson(200, """{"ok":true,"botones":true,"comoTexto":false}""")
        assertIs<ResultadoRecordatorio.Ok>(r)
        assertEquals("Recordatorio enviado con sus botones: si toca «Sí, asistiré», la cita se confirma sola", textoRecordatorioEnviado(r))
    }

    @Test fun dobleToqueNoRepite() {
        val r = resultadoRecordatorioDeJson(200, """{"ok":true,"botones":false,"comoTexto":false,"yaEnviado":true}""")
        assertIs<ResultadoRecordatorio.Ok>(r)
        assertEquals("Ya se le envió hace un momento", textoRecordatorioEnviado(r))
    }

    @Test fun errorDelServidorSeMuestraTalCual() {
        val r = resultadoRecordatorioDeJson(409, """{"error":"La clínica no tiene su número de WhatsApp conectado","codigo":"SIN_WHATSAPP"}""")
        assertIs<ResultadoRecordatorio.Error>(r)
        assertEquals("La clínica no tiene su número de WhatsApp conectado", r.mensaje)
    }

    @Test fun errorSinCuerpo() {
        val r = resultadoRecordatorioDeJson(500, "")
        assertIs<ResultadoRecordatorio.Error>(r)
        assertEquals("No se pudo enviar el recordatorio.", r.mensaje)
    }
}
