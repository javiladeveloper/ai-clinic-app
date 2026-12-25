package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** «Lo que trajo Sani» en la app (25/12/2026): lee el detalle del servidor, filtra y exporta igual que la web. */
class ResultadosSaniTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }

    private val respuesta = """
        {"mes":"2026-12","agendadas":3,"atendidas":1,"porAtender":1,"perdidas":1,"pacientesNuevos":2,"cobrado":440.5,
         "filas":[
          {"citaId":"c2","agendada":"2026-12-18","fecha":"2026-12-28","hora":"16:00","paciente":"Sin nombre","servicio":"Consulta","profesional":"Sin asignar","estado":"Por atender","cobrado":0},
          {"citaId":"c3","agendada":"2026-12-18","fecha":"2026-12-12","hora":"10:00","paciente":"=HYPERLINK(1)","servicio":"Consulta <b>","profesional":"Dra. B","estado":"No vino","cobrado":0},
          {"citaId":"c1","agendada":"2026-12-02","fecha":"2026-12-10","hora":"09:30","paciente":"Paciente A","servicio":"Evaluación","profesional":"Dra. B","estado":"Atendida","cobrado":440.5}
         ]}
    """.trimIndent()

    private val d = json.decodeFromString(ResultadosSaniMes.serializer(), respuesta)

    @Test fun leeElDetalle() {
        assertEquals(3, d.filas.size)
        assertEquals(440.5, d.filas.last().cobrado)
    }

    @Test fun laRespuestaSinDetalleSigueLeyendose() {
        val sin = json.decodeFromString(ResultadosSaniMes.serializer(), """{"mes":"2026-12","agendadas":0,"cobrado":null}""")
        assertTrue(sin.filas.isEmpty())
        assertEquals(null, sin.cobrado)
    }

    @Test fun filtraComoLaWeb() {
        assertEquals(listOf("c1"), filtrarSani(d.filas, FiltroSani.ATENDIDAS).map { it.citaId })
        assertEquals(listOf("c2"), filtrarSani(d.filas, FiltroSani.POR_ATENDER).map { it.citaId })
        assertEquals(listOf("c3"), filtrarSani(d.filas, FiltroSani.PERDIDAS).map { it.citaId })
        assertEquals(3, filtrarSani(d.filas, FiltroSani.TODAS).size)
    }

    @Test fun elTotalEsElDeLaFranja() {
        assertEquals(d.cobrado, totalCobradoSani(d.filas))
    }

    @Test fun elExcelNeutralizaFormulasYLlevaElTotal() {
        val csv = csvResultadosSani(d.filas, conDinero = true).removePrefix("\uFEFF").split("\r\n")
        assertTrue(csv.first().endsWith("\"Cobrado (S/)\""))
        assertTrue(csv.any { it.contains("\"'=HYPERLINK(1)\"") })
        assertEquals("\"TOTAL\",\"\",\"\",\"\",\"\",\"\",\"\",\"440.50\"", csv.last())
    }

    @Test fun sinPermisoDeDineroNoHayColumnaNiTotal() {
        val csv = csvResultadosSani(d.filas, conDinero = false)
        assertFalse(csv.contains("Cobrado"))
        assertFalse(csv.contains("TOTAL"))
        assertFalse(htmlResultadosSani(d.filas, false, "t", "s").contains("Cobrado"))
    }

    @Test fun elPdfEscapaLoQueVieneDeLaBase() {
        val html = htmlResultadosSani(d.filas, true, "Lo que trajo Sani", "s")
        assertTrue(html.contains("Consulta &lt;b&gt;"))
        assertFalse(html.contains("Consulta <b>"))
        assertTrue(html.contains("S/ 440.50"))
    }

    @Test fun mesesYDias() {
        assertEquals("2027-01", mesSiguienteSani("2026-12"))
        assertEquals("2026-12", mesSiguienteSani("2026-11"))
        assertEquals("5 dic", diaCortoSani("2026-12-05"))
    }
}
