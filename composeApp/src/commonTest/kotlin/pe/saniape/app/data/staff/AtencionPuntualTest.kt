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

    // ── 07/12/2026: caras, piezas de un plan y servicios sin costo (gemelo de la web) ──

    private fun proc(nombre: String, precio: Double = 90.0, tramos: Map<String, Double>? = null) =
        ProcedimientoRef(id = nombre, nombre = nombre, precio = precio, precioPaquete = null, especialidadId = null,
            usaSesiones = false, tarifarios = emptyList(), precioPorCaras = tramos)

    @Test
    fun lasCarasVanEnOrdenYNuncaEnLaBoca() {
        val o = AtencionPuntualRepo.cuerpoRegistrar("c1", listOf(
            ItemPuntual("15", "p1", 90.0, caras = listOf("D", "O", "M")),
            ItemPuntual(BOCA, "p2", 80.0, caras = listOf("O")),
            ItemPuntual("16", "p1", 90.0),
        ), null, "", true, "k")
        val items = o["items"] as JsonArray
        assertEquals(listOf("O", "M", "D"), (items[0].jsonObject["caras"] as JsonArray).map { it.jsonPrimitive.content })
        assertFalse(items[1].jsonObject.containsKey("caras"))
        assertFalse(items[2].jsonObject.containsKey("caras"))
    }

    @Test
    fun laPiezaDelPlanMandaSuFilaYElSinCostoSoloEnCero() {
        val o = AtencionPuntualRepo.cuerpoRegistrar("c1", listOf(
            ItemPuntual("24", "p1", 0.0, filaId = "f1"),
            ItemPuntual("36", "p3", 0.0, sinCosto = true),
            ItemPuntual("37", "p3", 50.0, sinCosto = true),
        ), null, "", true, "k")
        val items = o["items"] as JsonArray
        assertEquals("f1", items[0].jsonObject["filaId"]!!.jsonPrimitive.content)
        assertFalse(items[0].jsonObject.containsKey("sinCosto"))
        assertEquals("true", items[1].jsonObject["sinCosto"]!!.jsonPrimitive.content)
        assertFalse(items[2].jsonObject.containsKey("sinCosto"))
    }

    @Test
    fun queServiciosVanPorCaras() {
        listOf("Resina / restauración", "Resina simple", "Obturación con amalgama", "Curación", "Incrustación", "Sellante de fosas", "Ionómero de vidrio")
            .forEach { assertEquals(true, servicioPorCaras(proc(it)), it) }
        listOf("Corona de porcelana", "Carillas Resina", "Endodoncia molar", "Extracción simple", "Profilaxis", "Curación de herida")
            .forEach { assertEquals(false, servicioPorCaras(proc(it)), it) }
        assertEquals(true, servicioPorCaras(proc("Reconstrucción", tramos = mapOf("1" to 80.0, "2" to 110.0))))
        assertEquals(false, servicioPorCaras(proc("Reconstrucción")))
    }

    @Test
    fun sinPrecioDeLista() {
        assertEquals(true, servicioSinPrecio(proc("Control post", precio = 0.0)))
        assertEquals(false, servicioSinPrecio(proc("Resina")))
        assertEquals(false, servicioSinPrecio(proc("Resina", precio = 0.0, tramos = mapOf("1" to 80.0))))
    }

    @Test
    fun piezasDeUnPlanAbierto() {
        fun h(id: String, diente: String, trat: String?, estado: String = "Pendiente") =
            DienteHallazgo(id = id, pacienteId = "pa", diente = diente, hallazgoId = "hx", estado = estado, tratamientoId = trat)
        fun plan(id: String, estado: String = "Activo", modalidad: String = "Unidades") =
            PlanAbierto(id, estado, modalidad, precioUnitario = 100.0, precioAcordado = 200.0, cantidadUnidades = 2.0,
                precioPorSesion = null, procedimientoId = "resina", nombre = "Resina")
        val r = piezasDePlan(
            listOf(h("a", "24", "t1"), h("b", "14", "t1"), h("c", "36", "t1", "Realizado"), h("d", "46", null),
                h("e", "11", "t2"), h("f", "12", "t3"), h("g", "13", "sin-leer")),
            listOf(plan("t1"), plan("t2", estado = "Cancelado"), plan("t3", modalidad = "Consulta")),
        )
        assertEquals(listOf("14" to "b", "24" to "a"), r.map { it.diente to it.filaId })
        assertEquals(100.0, r[0].precio)
    }

    @Test
    fun precioSugeridoDeUnaPiezaDelPlan() {
        fun plan(mod: String?, unit: Double? = null, acordado: Double? = null, n: Double? = null, suelta: Double? = null) =
            PlanAbierto("t", "Activo", mod, unit, acordado, n, suelta, "p", "X")
        assertEquals(120.0, precioPiezaPlan(plan("Sesión suelta", suelta = 120.0)))
        assertEquals(100.0, precioPiezaPlan(plan("Unidades", unit = 100.0)))
        assertEquals(150.0, precioPiezaPlan(plan("Unidades", acordado = 300.0, n = 2.0)))
        assertEquals(0.0, precioPiezaPlan(plan("Paquete")))
    }
}
