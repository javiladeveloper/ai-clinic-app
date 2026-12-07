package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Gemelo de lib/__tests__/horarios-quien-puede.test.ts y horarios-dia-hueco.test.ts de la web (07/12/2026). */
class HorariosQuienPuedeTest {
    private fun h(t: String): Int { val p = t.split(":"); return p[0].toInt() * 60 + p[1].toInt() }
    private fun prof(id: String, libres: List<Pair<String, String>>, atiende: Boolean = true) =
        ProfLibres(id, id.replaceFirstChar { it.uppercase() }, atiende, libres.map { (i, f) -> Tramo(h(i), h(f)) })

    private val profs = listOf(
        prof("diego", listOf("09:00" to "12:00", "16:30" to "19:00")),
        prof("ana", listOf("14:00" to "17:20")),
        prof("luis", emptyList(), atiende = false),
    )

    @Test fun a_las_17_solo_diego_ana_no_alcanza_30_min() =
        assertEquals(listOf("diego"), quienPuede(profs, h("17:00")).pueden.map { it.first })

    @Test fun a_las_15_solo_ana() =
        assertEquals(listOf("ana"), quienPuede(profs, h("15:00")).pueden.map { it.first })

    @Test fun con_duracion_corta_a_las_17_tambien_ana() =
        assertEquals(listOf("ana", "diego"), quienPuede(profs, h("17:00"), duracion = 20).pueden.map { it.first }.sorted())

    @Test fun a_las_13_nadie_y_lo_mas_cercano_de_cada_uno() {
        val r = quienPuede(profs, h("13:00"))
        assertEquals(emptyList(), r.pueden)
        assertEquals(listOf(Cercano("ana", "Ana", h("14:00")), Cercano("diego", "Diego", h("11:30"))), r.cercanos)
    }

    @Test fun hoy_una_hora_pasada_no_la_puede_nadie() {
        val r = quienPuede(profs, h("10:00"), ahora = h("15:10"))
        assertEquals(emptyList(), r.pueden)
        assertEquals(listOf("ana" to h("15:15"), "diego" to h("16:30")), r.cercanos.map { it.id to it.hora })
    }

    @Test fun sin_huecos_listas_vacias() =
        assertEquals(QuienPuede(emptyList(), emptyList()), quienPuede(listOf(prof("luis", emptyList(), false)), h("10:00")))

    @Test fun hueco_redondea_a_15_dentro_del_tramo() {
        assertEquals(h("16:30"), horaParaHueco(Tramo(h("16:30"), h("18:00")), h("16:37")))
        assertEquals(h("16:30"), horaParaHueco(Tramo(h("16:30"), h("18:00")), h("16:10")))
    }

    @Test fun hueco_hoy_nunca_antes_de_ahora() =
        assertEquals(h("15:15"), horaParaHueco(Tramo(h("14:00"), h("17:00")), h("14:00"), ahora = h("15:02")))

    @Test fun hueco_sin_espacio_es_null() =
        assertNull(horaParaHueco(Tramo(h("14:00"), h("14:20")), h("14:00"), ahora = h("14:10")))

    @Test fun hhmm() = assertEquals("09:05", aHHMM(545))
}
