package pe.saniape.app.data.staff

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Atención puntual dental: el contrato con POST /api/staff/atencion-puntual (web). */
class AtencionPuntualTest {

    @Test
    fun cuerpoComoLoEsperaLaWeb() {
        val o = AtencionPuntualRepo.cuerpoRegistrar(
            citaId = "c1",
            items = listOf(ItemPuntual("46", "p1", 350.0), ItemPuntual(BOCA, "p2", 80.0)),
            terapeutaId = "t1", nota = "  pulpitis  ", cobrarConsulta = false, idempotencia = "k1",
        )
        assertEquals("c1", o["citaId"]!!.jsonPrimitive.content)
        assertEquals("t1", o["terapeutaId"]!!.jsonPrimitive.content)
        assertEquals("pulpitis", o["nota"]!!.jsonPrimitive.content)
        assertEquals("false", o["cobrarConsulta"]!!.jsonPrimitive.content)
        assertEquals("k1", o["idempotency_key"]!!.jsonPrimitive.content)
        val items = o["items"] as JsonArray
        assertEquals(2, items.size)
        assertEquals("46", items[0].jsonObject["diente"]!!.jsonPrimitive.content)
        assertEquals("350.0", items[0].jsonObject["precio"]!!.jsonPrimitive.content)
        assertEquals("BOCA", items[1].jsonObject["diente"]!!.jsonPrimitive.content)
    }

    @Test
    fun sinProfesionalNoLoManda() {
        val o = AtencionPuntualRepo.cuerpoRegistrar("c1", emptyList(), null, "", true, "k")
        assertFalse(o.containsKey("terapeutaId"))
    }

    @Test
    fun leeElResultado() {
        val o = Json.parseToJsonElement("""{"ok":true,"resumen":"Endodoncia (46)","total":350,"consulta":50,"tratamientos":[]}""").jsonObject
        val r = AtencionPuntualRepo.parsearResultado(o)
        assertEquals("Endodoncia (46)", r.resumen)
        assertEquals(400.0, r.porCobrar)
    }

    // ── Atención simple (05/12/2026): solo consulta y «para otra cita» ──

    @Test
    fun sinPiezasEsSoloConsulta() {
        val o = AtencionPuntualRepo.cuerpoRegistrar("c1", emptyList(), null, "", true, "k")
        assertEquals("true", o["soloConsulta"]!!.jsonPrimitive.content)
        assertEquals(0, (o["items"] as JsonArray).size)
        val conPiezas = AtencionPuntualRepo.cuerpoRegistrar("c1", listOf(ItemPuntual("16", "p1", 90.0)), null, "", true, "k")
        assertFalse(conPiezas.containsKey("soloConsulta"))
    }

    @Test
    fun loDeOtraCitaVaMarcadoPendiente() {
        val o = AtencionPuntualRepo.cuerpoRegistrar(
            "c1", listOf(ItemPuntual("16", "p1", 90.0), ItemPuntual("36", "p2", 0.0, pendiente = true)),
            null, "", true, "k",
        )
        val items = o["items"] as JsonArray
        assertFalse(items[0].jsonObject.containsKey("pendiente"))
        assertEquals("true", items[1].jsonObject["pendiente"]!!.jsonPrimitive.content)
    }

    @Test
    fun leeLoQueQuedaParaOtraCita() {
        val o = Json.parseToJsonElement(
            """{"ok":true,"resumen":"Resina (16)","total":90,"consulta":50,"pendientes":[{"diente":"36","nombre":"Resina"},{"diente":"BOCA","nombre":"Profilaxis"}]}""",
        ).jsonObject
        val r = AtencionPuntualRepo.parsearResultado(o)
        assertEquals(listOf(PendientePuntual("36", "Resina"), PendientePuntual(BOCA, "Profilaxis")), r.pendientes)
        assertEquals("36 · Resina, Boca · Profilaxis", textoPendientes(r.pendientes))
        // El servidor viejo no manda `pendientes`: lista vacía, no se rompe.
        assertEquals(emptyList(), AtencionPuntualRepo.parsearResultado(Json.parseToJsonElement("""{"resumen":""}""").jsonObject).pendientes)
    }

    private fun serv(id: String, nombre: String) = ProcedimientoRef(id, nombre, 90.0, null, null, false, emptyList())
    private fun hall(diente: String, hallazgoId: String, estado: String = "Pendiente", tratamientoId: String? = null, sesionId: String? = null) =
        DienteHallazgo(id = "h$diente$hallazgoId", pacienteId = "pa", diente = diente, hallazgoId = hallazgoId,
            estado = estado, tratamientoId = tratamientoId, sesionId = sesionId)

    @Test
    fun pendientesDeAntesSoloLasSueltasConServicio() {
        val catalogo = listOf(
            HallazgoDental("caries", "Caries", "#dc2626", procedimientoId = "resina"),
            HallazgoDental("ausente", "Ausente", "#000000", marcaAusente = true),
            HallazgoDental("corona-ex", "Corona existente", "#1d6fa8"),
        )
        val servicios = listOf(serv("resina", "Resina"))
        val r = pendientesDeAntes(
            listOf(
                hall("36", "caries"),                                  // suelta → sí
                hall("36", "caries"),                                  // repetida → una sola vez
                hall("16", "caries", tratamientoId = "t1"),            // ya tiene plan → no
                hall("26", "caries", estado = "Realizado"),            // ya hecha → no
                hall("46", "caries", sesionId = "s1"),                 // de una sesión → no
                hall("18", "ausente"),                                 // ausente → no se trata
                hall("11", "corona-ex"),                               // existente → no
            ),
            catalogo, servicios,
        )
        assertEquals(listOf(PendienteDeAntes("36", "resina", "Resina")), r)
    }

    @Test
    fun elErrorConcretoGanaAlGeneral() {
        val (m, cod) = AtencionPuntualRepo.mensajeError("""{"error":"Operación parcial","causa":"Pon el precio de: Resina","codigo":"X"}""", 409)
        assertEquals("Pon el precio de: Resina", m)
        assertEquals("X", cod)
        val (m2, cod2) = AtencionPuntualRepo.mensajeError(null, 500)
        assertEquals("No se pudo completar (HTTP 500).", m2)
        assertNull(cod2)
    }
}
