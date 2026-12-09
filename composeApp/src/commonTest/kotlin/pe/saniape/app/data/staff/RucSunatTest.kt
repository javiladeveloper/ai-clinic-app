package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RucSunatTest {
    @Test
    fun validaElDigitoVerificadorComoLaWeb() {
        assertTrue(RucSunat.valido("20100070970"))
        assertFalse(RucSunat.valido("20100070971"))
        assertFalse(RucSunat.valido("30100070970"))
        assertFalse(RucSunat.valido("2010007097"))
    }

    @Test
    fun soloConsultaRucPeruanoCompleto() {
        assertEquals("20100070970", RucSunat.paraConsultar(" 20100070970 ", "PE"))
        assertNull(RucSunat.paraConsultar("2010007097", "PE"))
        assertNull(RucSunat.paraConsultar("20100070970", "BO"))
        assertNull(RucSunat.paraConsultar("2010007097A", "PE"))
    }

    @Test
    fun avisaSiNoEstaActivoYHabido() {
        val f = FichaRuc(ruc = "20100070970", razonSocial = "X S.A.", estado = "ACTIVO", condicion = "HABIDO")
        assertFalse(RucSunat.conAlerta(f))
        assertFalse(RucSunat.conAlerta(f.copy(estado = null, condicion = null)))
        assertTrue(RucSunat.conAlerta(f.copy(condicion = "NO HALLADO")))
        assertTrue(RucSunat.conAlerta(f.copy(estado = "BAJA DE OFICIO")))
    }
}
