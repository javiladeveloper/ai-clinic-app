package pe.saniape.app

import kotlin.test.Test
import kotlin.test.assertEquals

/** La app es solo para clínicas (14/12/2026): nadie cae en el portal del paciente. */
class ModoAlEntrarTest {
    @Test fun entroPorClinica_vaAlPanel() =
        assertEquals("clinica", modoAlEntrar("clinica", tieneClinica = false))

    @Test fun cuentaDeStaffSinPuertaGuardada_vaAlPanel() =
        assertEquals("clinica", modoAlEntrar(null, tieneClinica = true))

    @Test fun staffQueAntesEligioPortal_ahoraVaAlPanel() =
        assertEquals("clinica", modoAlEntrar("paciente", tieneClinica = true))

    @Test fun pacienteDeAntesConGoogle_veElAvisoDeLaWeb() =
        assertEquals("paciente", modoAlEntrar("paciente", tieneClinica = false))

    @Test fun sesionSinDatos_veElAviso() =
        assertEquals("paciente", modoAlEntrar(null, tieneClinica = false))
}
