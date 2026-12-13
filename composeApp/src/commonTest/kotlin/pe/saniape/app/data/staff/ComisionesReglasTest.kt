package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComisionesReglasTest {

    private val R = ReglasComisiones

    private fun avance(
        aCobrar: Double? = 300.0, pagado: PagoComisionRef? = null, liquidacion: String? = "aprobar",
        terapeutaId: String? = "t1", perfilId: String? = null,
    ) = AvanceComision(terapeutaId = terapeutaId, perfilId = perfilId, nombre = "Rodas", logrado = 10.0,
        nivelActual = "Oro", aCobrar = aCobrar, pagado = pagado, liquidacion = liquidacion)

    private fun esquema(tipo: String = "tramos", avances: List<AvanceComision> = emptyList(), desde: String = "2026-09-01", hasta: String = "2026-10-01") =
        EsquemaComision(id = "pl1", nombre = "Pirámide 10", tipo = tipo, etiquetaRango = "Paquetes de 10 sesiones",
            desde = desde, hasta = hasta, avances = avances,
            tramos = listOf(TramoComision("Plata", 5.0, 100.0), TramoComision("Oro", 10.0, 300.0)))

    @Test
    fun mesesElegiblesCruzaElAnio() {
        val o = R.mesesElegibles("2026-01-15")
        assertEquals(listOf(null, "2025-12", "2025-11"), o.map { it.valor })
        assertEquals("Enero 2026 (en curso)", o[0].etiqueta)
        assertEquals("Diciembre 2025", o[1].etiqueta)
    }

    @Test
    fun rangoHumanoUsaHastaExcluido() {
        assertEquals("1 – 30 de septiembre", R.rangoHumano("2026-09-01", "2026-10-01"))
        assertEquals("1 de julio – 30 de septiembre", R.rangoHumano("2026-07-01", "2026-10-01"))
        assertEquals("1 de diciembre de 2025 – 31 de enero de 2026", R.rangoHumano("2025-12-01", "2026-02-01"))
        assertEquals("2024-02-29", R.diaAnterior("2024-03-01"))
    }

    @Test
    fun aQuienSaleSolaNuncaSeLePagaDesdeAca() {
        assertTrue(R.puedePagar(esquema(), avance()))
        assertFalse(R.puedePagar(esquema(), avance(liquidacion = "egreso")))
        assertFalse(R.puedePagar(esquema(), avance(pagado = PagoComisionRef("p1", 300.0, "2026-10-01"))))
        assertFalse(R.puedePagar(esquema(), avance(aCobrar = 0.0)))
        // El profesional no recibe montos: nunca hay botón.
        assertFalse(R.puedePagar(esquema(), avance(aCobrar = null)))
    }

    @Test
    fun totalAPagarNoSumaLoYaPagado() {
        val lista = listOf(esquema(avances = listOf(
            avance(300.0), avance(100.0, pagado = PagoComisionRef("x", 100.0, "")), avance(50.0),
            // A quien le sale sola al cobrar no se le paga desde acá: no suma.
            avance(80.0, liquidacion = "egreso"),
        )))
        assertEquals(350.0, R.totalAPagar(lista))
    }

    @Test
    fun conRepartoAQuienSaleSolaSeLePagaSuParte() {
        val p = esquema(tipo = "porcentaje").copy(renovacionesAlEquipo = true)
        val sola = avance(42.0, liquidacion = "egreso").copy(reparto = RepartoComision(cantidad = 3, personas = 6, bolsa = 252.0, aCobrar = 42.0))
        assertTrue(R.puedePagar(p, sola))
        assertFalse(R.puedePagar(esquema(tipo = "porcentaje"), sola))
        assertEquals(42.0, R.totalAPagar(listOf(p.copy(avances = listOf(sola)))))
        assertTrue(R.textoPagar(sola).startsWith("Pagar su parte del reparto"))
        assertEquals("+ reparto: 3 renovaciones de la clínica (S/ 252.00 ÷ 6 = S/ 42.00)", R.lineaReparto(sola))
        assertEquals("Sin renovaciones para repartir aún", R.lineaReparto(avance().copy(reparto = RepartoComision())))
        assertNull(R.lineaReparto(avance()))
    }

    @Test
    fun repartoEnciendeSoloNuevosAlGuardar() {
        val f = FormEsquema(tipo = "porcentaje", nombre = "10 %", porcentaje = "10", alEquipo = true)
        val b = R.cuerpoGuardar(f, "n1")
        assertEquals("true", (b["soloPacientesNuevos"] as JsonPrimitive).content)
        assertEquals("true", (b["renovacionesAlEquipo"] as JsonPrimitive).content)
        // En pirámide no aplica.
        val t = R.cuerpoGuardar(FormEsquema(tipo = "tramos", nombre = "P", alEquipo = true), "n2")
        assertEquals("false", (t["renovacionesAlEquipo"] as JsonPrimitive).content)
        assertEquals("false", (t["soloPacientesNuevos"] as JsonPrimitive).content)
    }

    @Test
    fun textoAnularDistingueElCorteEnCero() {
        assertEquals("Deshacer el corte (al 2026-09-15)", R.textoAnular(UltimoPagoComision("p", 0.0, "2026-09-15", "2026-09-15")))
        assertTrue(R.textoAnular(UltimoPagoComision("p", 300.0, "2026-10-01", null)).startsWith("Anular el pago de S/ 300.00"))
    }

    @Test
    fun piramideLlenaPorTramo() {
        val s = R.segmentosPiramide(esquema().tramos, 7.0)
        assertEquals(2, s.size)
        assertEquals(1f, s[0].llenado); assertTrue(s[0].alcanzado)
        assertEquals(0.4f, s[1].llenado, 0.001f); assertFalse(s[1].alcanzado)
        assertEquals(0.5f, s[0].peso, 0.001f)
        assertTrue(R.segmentosPiramide(emptyList(), 3.0).isEmpty())
    }

    @Test
    fun validarConLosMismosMensajesQueLaWeb() {
        assertEquals("Ponle un nombre al esquema", R.validar(FormEsquema()) { null })
        assertEquals("Completa al menos un nivel", R.validar(FormEsquema(nombre = "X")) { null })
        assertNull(R.validar(FormEsquema(nombre = "X", tramos = listOf(TramoForm("Oro", "10", "300")))) { null })
        assertEquals("Pon el porcentaje del esquema (entre 0 y 100)", R.validar(FormEsquema(nombre = "X", tipo = "porcentaje", porcentaje = "120")) { null })
        val f = FormEsquema(nombre = "Masajistas", tipo = "porcentaje", porcentaje = "40", asignados = listOf("t1"),
            ajustes = mapOf("t1" to AjusteForm(porcentaje = "150")))
        assertEquals("El porcentaje de Yannet debe estar entre 0 y 100", R.validar(f) { "Yannet" })
    }

    @Test
    fun cuerpoGuardarIgualAlDeLaWeb() {
        val f = FormEsquema(
            nombre = " Pirámide 10 ", minSes = "10", maxSes = "", montoPaq = "400", soloNuevos = true, periodoMeses = "1",
            tramos = listOf(TramoForm("Plata", "5", "100"), TramoForm("Oro", "10", "300"), TramoForm("Diamante", "", "")),
            asignados = listOf("t1"), ajustes = mapOf("t1" to AjusteForm(porcentaje = "", liquidacion = "egreso", metodoPago = "Yape")),
        )
        val b = R.cuerpoGuardar(f, "0f8e3a4b-1c2d-4e5f-8a9b-0c1d2e3f4a5b")
        assertEquals("0f8e3a4b-1c2d-4e5f-8a9b-0c1d2e3f4a5b", (b["idNuevo"] as JsonPrimitive).content)
        assertNull(b["id"])
        assertEquals("Pirámide 10", (b["nombre"] as JsonPrimitive).content)
        assertEquals("paquetes", (b["unidad"] as JsonPrimitive).content)
        assertEquals(JsonNull, b["maxSesiones"])
        assertEquals(2, (b["tramos"] as JsonArray).size)   // el nivel vacío no viaja
        assertEquals(JsonNull, b["porcentaje"])
        val aj = (b["ajustes"] as JsonObject)["t1"] as JsonObject
        assertEquals("egreso", (aj["liquidacion"] as JsonPrimitive).content)
        assertEquals("Yape", (aj["metodoPago"] as JsonPrimitive).content)
        // Editar: manda el id, no idNuevo.
        val e = R.cuerpoGuardar(f.copy(id = "pl1"), "otro")
        assertEquals("pl1", (e["id"] as JsonPrimitive).content)
        assertNull(e["idNuevo"])
    }

    // Monto fijo por paquete (web 2026-10-16, PlantillasPanel / comision-plantillas).
    @Test
    fun montoFijoValidaYViajaComoLaWeb() {
        val base = FormEsquema(nombre = "Masajistas", tipo = "porcentaje", calculo = "monto_fijo")
        assertEquals("Pon el monto fijo por paquete (mayor que cero)", R.validar(base) { null })
        assertEquals("Pon el monto fijo por paquete (mayor que cero)", R.validar(base.copy(montoFijo = "0")) { null })
        // En monto fijo NO se exige el %.
        assertNull(R.validar(base.copy(montoFijo = "50")) { null })
        val malo = base.copy(montoFijo = "50", asignados = listOf("t1"), ajustes = mapOf("t1" to AjusteForm(montoFijo = "-3")))
        assertEquals("El monto fijo de María no es válido", R.validar(malo) { "María" })

        val f = base.copy(montoFijo = "50", porcentaje = "40", asignados = listOf("t1"),
            ajustes = mapOf("t1" to AjusteForm(montoFijo = "60", liquidacion = "egreso")))
        val b = R.cuerpoGuardar(f, null)
        assertEquals("monto_fijo", (b["calculo"] as JsonPrimitive).content)
        assertEquals(50.0, (b["montoFijo"] as JsonPrimitive).content.toDouble())
        assertEquals(JsonNull, b["porcentaje"])   // el % no va en un esquema de monto fijo
        val aj = (b["ajustes"] as JsonObject)["t1"] as JsonObject
        assertEquals("60", (aj["montoFijo"] as JsonPrimitive).content)

        // % de lo cobrado: calculo 'porcentaje' y sin monto fijo.
        val pct = R.cuerpoGuardar(FormEsquema(nombre = "X", tipo = "porcentaje", porcentaje = "40", montoFijo = "50"), null)
        assertEquals("porcentaje", (pct["calculo"] as JsonPrimitive).content)
        assertEquals(JsonNull, pct["montoFijo"])
        assertEquals(40.0, (pct["porcentaje"] as JsonPrimitive).content.toDouble())
    }

    @Test
    fun montoFijoDesdeElServidorYServidorViejo() {
        val p = esquema(tipo = "porcentaje", avances = listOf(
            AvanceComision(terapeutaId = "t1", montoFijo = 60.0, montoFijoPropio = 60.0, porcentajePropio = null, propioPresente = true),
            AvanceComision(terapeutaId = "t2", montoFijo = 50.0),
        )).copy(calculo = "monto_fijo", montoFijo = 50.0, porcentaje = 0.0, tramos = emptyList())
        val f = FormEsquema.desde(p)
        assertTrue(f.esFijo)
        assertEquals("50", f.montoFijo)
        assertEquals("", f.porcentaje)
        assertEquals("60", f.ajusteDe("t1").montoFijo)
        assertEquals("", f.ajusteDe("t1").porcentaje)
        assertEquals("", f.ajusteDe("t2").montoFijo)
        R.titularAvance(p, p.avances[0]).let { assertTrue("60" in it && it.endsWith(" por paquete"), it) }
        assertTrue("las sesiones sueltas no suman" in R.reglaSinNiveles(p))
        // Servidor sin las columnas: no manda calculo → porcentaje, como siempre.
        val viejo = esquema(tipo = "porcentaje", avances = listOf(AvanceComision(terapeutaId = "t1", porcentaje = 20.0)))
            .copy(porcentaje = 40.0, tramos = emptyList())
        assertEquals("porcentaje", viejo.calculo)
        assertEquals("20%", R.titularAvance(viejo, viejo.avances[0]))
        assertEquals("20", FormEsquema.desde(viejo).ajusteDe("t1").porcentaje)
    }

    @Test
    fun parseoMarcaElPorcentajePropio() {
        val nuevo = ComisionesRepo.parsearEsquemas(
            """{"plantillas":[{"id":"p","tipo":"porcentaje","calculo":"monto_fijo","montoFijo":50,"avances":[""" +
                """{"terapeutaId":"t1","montoFijo":60,"porcentajePropio":null,"montoFijoPropio":60},{"terapeutaId":"t2","porcentaje":20}]}]}""",
        )!!
        val p = nuevo.plantillas.single()
        assertEquals("monto_fijo", p.calculo)
        assertTrue(p.avances[0].propioPresente)
        assertFalse(p.avances[1].propioPresente)
        val f = FormEsquema.desde(p)
        assertEquals("", f.ajusteDe("t1").porcentaje)
        assertEquals("60", f.ajusteDe("t1").montoFijo)
        // Sin la columna: calculo ausente → porcentaje.
        val viejo = ComisionesRepo.parsearEsquemas("""{"plantillas":[{"id":"p","tipo":"porcentaje","porcentaje":40,"avances":[]}]}""")!!
        assertEquals("porcentaje", viejo.plantillas.single().calculo)
    }

    @Test
    fun porEvaluacionesNoMandaRangoNiMontoYSiElEquipo() {
        val f = FormEsquema(nombre = "Bono recepción", unidad = "evaluaciones", minSes = "10", montoPaq = "400",
            soloNuevos = true, asignadosEquipo = listOf("perfil1"), tramos = listOf(TramoForm("Bronce", "30", "50")))
        val b = R.cuerpoGuardar(f, null)
        assertEquals("evaluaciones", (b["unidad"] as JsonPrimitive).content)
        assertEquals(JsonNull, b["minSesiones"])
        assertEquals(JsonNull, b["montoPaquete"])
        assertEquals("false", (b["soloPacientesNuevos"] as JsonPrimitive).content)
        assertEquals(1, (b["perfilIds"] as JsonArray).size)
    }

    @Test
    fun formDesdeEsquemaConservaLoPactado() {
        val p = esquema(tipo = "porcentaje", avances = listOf(
            AvanceComision(terapeutaId = "t1", porcentaje = 20.0, liquidacion = "egreso", metodoPago = "Plin"),
            AvanceComision(perfilId = "pf1"),
        )).copy(porcentaje = 40.0, tramos = emptyList())
        val f = FormEsquema.desde(p)
        assertEquals("porcentaje", f.tipo)
        assertEquals("40", f.porcentaje)
        assertEquals(listOf("t1"), f.asignados)
        assertEquals(listOf("pf1"), f.asignadosEquipo)
        assertEquals(AjusteForm("20", "egreso", "Plin"), f.ajusteDe("t1"))
        assertEquals(R.NIVELES_SUGERIDOS, f.tramos.map { it.nombre })
    }

    @Test
    fun historicoRangosYOpciones() {
        assertNull(R.rangoHistorico("todo"))
        assertEquals("2026-12-01" to "2027-01-01", R.rangoHistorico("2026-12"))
        assertEquals("2026-01-01" to "2027-01-01", R.rangoHistorico("2026"))
        val o = R.opcionesHistorico("2026-10-08")
        assertEquals("todo", o.first().valor)
        assertEquals("2026-10", o[1].valor)
        assertEquals("Octubre 2026", o[1].etiqueta)
        assertEquals(listOf("2026", "2025"), o.takeLast(2).map { it.valor })
    }

    @Test
    fun csvHistoricoConComillasYOrigen() {
        val csv = R.csvHistorico(listOf(
            FilaHistoricoComision(fecha = "2026-09-15", profesional = "Rodas, Ana", esquema = "Pirámide", nivel = "Oro", monto = 300.0),
            FilaHistoricoComision(origen = "caja", fecha = "2026-09-16", profesional = "Luis", esquema = "Registrado en caja", monto = 12.5),
        ))
        val lineas = csv.trim().lines()
        assertEquals("Fecha,Profesional,Esquema,Nivel,Período,Origen,Monto", lineas[0])
        assertEquals("2026-09-15,\"Rodas, Ana\",Pirámide,Oro,,Liquidado en Sania,300.00", lineas[1])
        assertEquals("2026-09-16,Luis,Registrado en caja,,,Registrado en caja,12.50", lineas[2])
    }

    @Test
    fun parseaLaRespuestaDelAdminYDelProfesional() {
        val admin = """{"plantillas":[{"id":"pl1","nombre":"P","tipo":"tramos","unidad":"paquetes","minSesiones":10,"maxSesiones":null,
            "soloPacientesNuevos":false,"montoPaquete":null,"etiquetaRango":"Paquetes de 10","periodoMeses":1,"porcentaje":null,
            "desde":"2026-10-01","hasta":"2026-11-01","tramos":[{"nombre":"Oro","objetivo":10,"monto_bono":300}],
            "avances":[{"terapeutaId":"t1","perfilId":null,"clave":"t1","nombre":"Rodas","logrado":10,"paquetesQueCuentan":10,
            "nivelActual":"Oro","siguienteNivel":null,"faltanParaSiguiente":0,"progreso":100,"texto":"Oro","porcentaje":null,
            "liquidacion":"aprobar","metodoPago":"Efectivo","aCobrar":300,"pagado":null,"ultimoPago":null}]}],
            "esAdmin":true,"cuentaConPagoParcial":false,"periodoRef":"2026-10","esPeriodoActual":true}"""
        val d = assertNotNull(ComisionesRepo.parsearEsquemas(admin))
        assertTrue(d.esAdmin)
        assertEquals(300.0, d.plantillas[0].avances[0].aCobrar)
        assertEquals("2026-10", d.periodoRef)
        // Al profesional no le llegan montos ni el bono de los tramos.
        val prof = """{"plantillas":[{"id":"pl1","nombre":"P","tipo":"tramos","unidad":"paquetes","etiquetaRango":"x","periodoMeses":1,
            "desde":"2026-10-01","hasta":"2026-11-01","tramos":[{"nombre":"Oro","objetivo":10}],
            "avances":[{"terapeutaId":"t1","nombre":"Yo","logrado":3,"paquetesQueCuentan":3,"nivelActual":null,"siguienteNivel":"Oro",
            "faltanParaSiguiente":7,"progreso":30,"texto":"","liquidacion":"aprobar","metodoPago":"Efectivo"}]}],"esAdmin":false}"""
        val p = assertNotNull(ComisionesRepo.parsearEsquemas(prof))
        assertFalse(p.esAdmin)
        assertNull(p.plantillas[0].avances[0].aCobrar)
        assertNull(p.plantillas[0].tramos[0].monto_bono)
        assertFalse(R.puedePagar(p.plantillas[0], p.plantillas[0].avances[0]))
    }

    @Test
    fun cuerpoPagarMandaElPeriodoQueSeEstaViendo() {
        val b = ComisionesRepo.cuerpoPagar("pl1", avance(terapeutaId = null, perfilId = "pf1"), "Yape", "2026-09")
        assertEquals("pf1", (b["perfilId"] as JsonPrimitive).content)
        assertEquals(JsonNull, b["terapeutaId"])
        assertEquals("2026-09", (b["periodo"] as JsonPrimitive).content)
    }

    @Test
    fun porSesionesAtendidasNoSePierdeAlEditarYNuncaSaleSola() {
        // OMER 13/12: el médico cobra su % solo de las sesiones que atiende.
        val p = EsquemaComision(id = "pl1", nombre = "Médicos", tipo = "porcentaje", unidad = "sesiones", porcentaje = 50.0)
        val f = FormEsquema.desde(p).copy(asignados = listOf("med"), ajustes = mapOf("med" to AjusteForm(liquidacion = "egreso")),
            minSes = "10", montoPaq = "1000")
        assertTrue(f.porSesiones)
        assertFalse(f.cuentaPaquetes)
        val b = R.cuerpoGuardar(f, null)
        assertEquals("sesiones", (b["unidad"] as JsonPrimitive).content)
        assertEquals("true", (b["conoceSesiones"] as JsonPrimitive).content)
        assertEquals(JsonNull, b["minSesiones"])
        assertEquals(JsonNull, b["montoPaquete"])
        val aj = (b["ajustes"] as JsonObject)["med"] as JsonObject
        assertEquals("aprobar", (aj["liquidacion"] as JsonPrimitive).content)
        assertEquals("Sesiones que atiende · cada mes", R.subtituloEsquema(p))
    }
}
