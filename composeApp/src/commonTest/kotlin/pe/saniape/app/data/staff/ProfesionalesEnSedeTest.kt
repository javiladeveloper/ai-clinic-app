package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/** Gemelo de lib/__tests__/sedes-agenda.test.ts (profesionalesEnSede). */
class ProfesionalesEnSedeTest {
    private val a = "sede-a" // principal
    private val b = "sede-b"

    private fun en(base: Map<String, SedeBaseTerapeuta>, franjas: List<FranjaSede>, dia: String, sede: String) =
        profesionalesEnSede(base.keys.toList(), { it }, base, franjas, dia, FiltroSede(sede, a))

    /** CLÍNICA GARCÍA (23/12/2026): la doctora atiende a demanda en las dos sedes. */
    @Test
    fun aDemandaSinSedeBaseEnTodas() {
        val base = mapOf("dra" to SedeBaseTerapeuta(null, horarioFlexible = true))
        val franjas = listOf(FranjaSede("dra", "Lun", a))
        assertEquals(listOf("dra"), en(base, franjas, "Mié", a))
        assertEquals(listOf("dra"), en(base, franjas, "Mié", b))
    }

    @Test
    fun aDemandaConSedeBaseSoloEnLaSuya() {
        val base = mapOf("fija" to SedeBaseTerapeuta(a, horarioFlexible = true))
        assertEquals(listOf("fija"), en(base, emptyList(), "Lun", a))
        assertEquals(emptyList(), en(base, emptyList(), "Lun", b))
    }

    @Test
    fun conHorarioPorLaSedeDeSuFranja() {
        val base = mapOf("ana" to SedeBaseTerapeuta(a, horarioFlexible = false))
        val franjas = listOf(FranjaSede("ana", "Mar", b))
        assertEquals(listOf("ana"), en(base, franjas, "Mar", b))
        assertEquals(emptyList(), en(base, franjas, "Mar", a))
    }
}
