package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * La plantilla del recordatorio y sus horarios en la app (02/12/2026), gemela de
 * la web: lo que lee el paciente sin «p. m..» y cuántos mensajes por cita.
 */
class RecordatorioPlantillaTest {
    private val valores = mapOf("nombre" to "Ana", "clinica" to "LUMINA", "fecha" to "jueves 3 de diciembre", "hora" to "4:00 p. m.")

    @Test
    fun laDeSaniaComoLaLeeElPaciente() {
        assertEquals(
            "Hola Ana 👋 Te recordamos tu cita en LUMINA el jueves 3 de diciembre a las 4:00 p. m. ¿Nos confirmas tu asistencia?",
            RecordatorioPlantilla.vista("Hola {nombre} 👋 Te recordamos tu cita en {clinica} el {fecha} a las {hora}. ¿Nos confirmas tu asistencia?", valores),
        )
    }

    @Test
    fun laPropiaConVariablesEnOtroOrdenYConAcento() {
        assertEquals(
            "Buenos días Ana, a las 4:00 p. m. del jueves 3 de diciembre le esperamos en LUMINA, traiga su DNI.",
            RecordatorioPlantilla.vista("Buenos días {nombre}, a las {hora} del {fecha} le esperamos en {Clínica}, traiga su DNI.", valores),
        )
    }

    @Test
    fun unaVariableQueNoExisteQuedaComoEsta() {
        assertEquals("Hola Ana, con {doctor}.", RecordatorioPlantilla.vista("Hola {nombre}, con {doctor}.", valores))
    }

    @Test
    fun mensajesPorCitaYEtiquetas() {
        assertEquals(2, RecordatorioPlantilla.mensajesPorCita(vispera = false, manana = true, previo = true))
        assertEquals(3, RecordatorioPlantilla.mensajesPorCita(vispera = true, manana = true, previo = true))
        // Aviso al agendar (07/12/2026): cuenta como uno más.
        assertEquals(4, RecordatorioPlantilla.mensajesPorCita(vispera = true, manana = true, previo = true, alAgendar = true))
        assertEquals("6:00 p. m.", RecordatorioPlantilla.etiquetaVispera(18))
        assertEquals("1 hora antes", RecordatorioPlantilla.etiquetaAntes(1))
        assertEquals("⏳ En revisión de Meta", RecordatorioPlantilla.estadoLegible("revision"))
    }
}
