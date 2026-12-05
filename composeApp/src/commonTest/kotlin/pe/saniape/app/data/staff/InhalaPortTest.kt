package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import pe.saniape.app.data.FormatoHora
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lista de espera, meta del día y análisis de evolución (04/12/2026): gemelos de la web. */
class InhalaPortTest {
    private val R = ReglasListaEspera

    private fun entrada(id: String = "e1", pac: String = "p1", ter: String? = null, dias: List<String> = emptyList(),
                        desde: String? = null, hasta: String? = null, creada: String = "2026-12-01") =
        EntradaEspera(id = id, pacienteId = pac, terapeutaId = ter, dias = dias, desde = desde, hasta = hasta, createdAt = creada)

    // 2026-12-10 es jueves.
    private fun hueco(id: String = "c1", fecha: String = "2026-12-10", hora: String = "10:00:00", ter: String? = "t1", pac: String? = "px") =
        CitaHueco(id = id, fecha = fecha, hora = hora, terapeutaId = ter, pacienteId = pac, estado = "Cancelada")

    @Test
    fun coincideRespetaLoQueDejoVacio() {
        assertTrue(R.coincide(entrada(), hueco()))
        assertFalse(R.coincide(entrada(ter = "t2"), hueco()))
        assertTrue(R.coincide(entrada(dias = listOf("Jue")), hueco()))
        assertFalse(R.coincide(entrada(dias = listOf("Lun")), hueco()))
        assertFalse(R.coincide(entrada(desde = "11:00"), hueco()))
        assertFalse(R.coincide(entrada(hasta = "10:00"), hueco()))
        // Su propia cita cancelada no le sirve.
        assertFalse(R.coincide(entrada(pac = "px"), hueco()))
    }

    @Test
    fun huecosSoloLibresFuturosYSinRepetir() {
        val lista = listOf(entrada("a", creada = "2026-12-02"), entrada("b", pac = "p2", creada = "2026-12-01"))
        val cans = listOf(hueco("c1"), hueco("c2"), hueco("c3", hora = "11:00:00"), hueco("c4", fecha = "2026-12-04"))
        val activas = listOf(CitaHueco("x", "2026-12-10", "11:00:00", "t1", estado = "Confirmada"))
        val h = R.huecosLiberados(cans, activas, lista, hoy = "2026-12-04", horaAhora = "12:00")
        assertEquals(listOf("c1"), h.map { it.hueco.id })
        assertEquals(listOf("b", "a"), h[0].enEspera.map { it.id })
    }

    @Test
    fun textosYValidacion() {
        FormatoHora.fijar(FormatoHora.VEINTICUATRO)
        try {
        assertEquals("cualquier profesional · cualquier día · cualquier hora", R.textoPreferencia(entrada(), null, null))
        assertEquals("Ana · Masaje · Lun, Jue · 08:00–12:00",
            R.textoPreferencia(entrada(dias = listOf("Jue", "Lun"), desde = "08:00:00", hasta = "12:00"), "Ana", "Masaje"))
        assertEquals("Elige al paciente.", R.validar(null, emptyList(), null, null))
        assertNotNull(R.validar("p", emptyList(), "12:00", "10:00"))
        assertNull(R.validar("p", listOf("Mar"), "08:00", "10:00"))
        assertEquals("Se liberó 1 horario · 2 en espera", R.titulo(1, 2))
        assertEquals("Lista de espera · 3", R.titulo(0, 3))
        assertTrue(R.mensajeWhatsApp("María López", hueco(), "Ana", "INHALA").startsWith("Hola María, te escribimos de INHALA. Se liberó un horario el "))
        } finally { FormatoHora.fijar(null) }
    }

    @Test
    fun metaDelDiaLeeLaRespuestaDelServidor() {
        val prof = MetaDelDia.parsear(Json.parseToJsonElement("""{"activa":true,"progreso":45,"alcanzada":false,"yaRetirado":false,"premio":15,"puedeRetirar":false,"puedeConfigurar":false}""").jsonObject)
        assertFalse(prof.conMontos)
        assertEquals("van en 45%", MetaDelDia.estadoCorto(prof))
        assertTrue(MetaDelDia.visible(prof))
        // Sin meta: solo el Admin ve la invitación; «todas las sedes», nada.
        assertFalse(MetaDelDia.visible(EstadoMetaDia(activa = false)))
        assertTrue(MetaDelDia.visible(EstadoMetaDia(activa = false, puedeConfigurar = true)))
        assertFalse(MetaDelDia.visible(EstadoMetaDia(activa = true, necesitaSede = true)))
        assertEquals("", MetaDelDia.valorGuardar(null, 15.0))
        assertEquals("""{"meta":1000.0,"premio":15.0}""", MetaDelDia.valorGuardar(1000.0, 15.0))
        assertNotNull(MetaDelDia.validar("", "15"))
        assertNotNull(MetaDelDia.validar("1000", "0"))
        assertNull(MetaDelDia.validar("1000,5", "15"))
    }

    @Test
    fun analisisEvolucionParsea() {
        val (a, e) = AnalisisEvolucionRepo.parsear(200, """{"analisis":{"sugerencia":"ampliar","sesiones":4,"porque":"El dolor bajó"}}""")
        assertNull(e)
        assertEquals("Sugiere: ampliar 4 sesiones", AnalisisEvolucionRepo.textoSugerencia(a!!))
        val (b, _) = AnalisisEvolucionRepo.parsear(200, """{"analisis":{"sugerencia":"alta","sesiones":3,"porque":"x"}}""")
        assertNull(b!!.sesiones)
        val (n, err) = AnalisisEvolucionRepo.parsear(403, """{"error":"Analizar la evolución con IA es del plan Plus"}""")
        assertNull(n)
        assertEquals("Analizar la evolución con IA es del plan Plus", err)
    }
}
