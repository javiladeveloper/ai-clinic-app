package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** GEMELO de lib/__tests__/nutricion-sugerencias.test.ts y nutricion-balance.test.ts (mismos casos). */
class NutricionSugerenciasTest {
    private fun m(fecha: String, peso: Double?, talla: Double? = null) =
        MedicionCorporal(id = fecha, pacienteId = "p", fecha = fecha, peso = peso, talla = talla)

    @Test fun sinMedicionesNoDiceNada() {
        val l = lecturaNutricional(emptyList(), 30)
        assertNull(l.peso); assertNull(l.imc); assertNull(l.objetivo); assertNull(l.cambio)
        assertEquals(emptyList(), l.lineas); assertEquals(emptyList(), l.alertas)
    }

    @Test fun primeraMedicion() {
        val l = lecturaNutricional(listOf(m("2026-11-01", 82.0, 165.0)), 34)
        assertEquals(30.1, l.imc)
        assertEquals("Obesidad I", l.clasificacion)
        assertEquals(ObjetivoPeso.BAJAR, l.objetivo)
        assertEquals(listOf("IMC 30.1 · Obesidad I", "Primera medición: aún no hay con qué comparar"), l.lineas)
    }

    @Test fun comparaContraElControlAnterior() {
        val l = lecturaNutricional(listOf(m("2026-11-15", 80.6), m("2026-11-01", 82.0, 165.0)), 34)
        assertEquals(CambioPeso(-1.4, 14, 0.7, "2026-11-01"), l.cambio)
        assertEquals("Bajó 1.4 kg en 14 días (0.7 kg por semana)", l.lineas[1])
        assertEquals(emptyList(), l.alertas)
    }

    @Test fun ultimaTallaYMetros() {
        assertEquals(23.8, lecturaNutricional(listOf(m("2026-11-01", 60.0, 1.6), m("2026-11-15", 61.0)), 30).imc)
    }

    @Test fun alertas() {
        assertEquals(listOf("Baja más de 1 kg por semana: conviene revisar el plan."),
            lecturaNutricional(listOf(m("2026-11-01", 90.0, 165.0), m("2026-11-08", 87.5)), 40).alertas)
        assertEquals(listOf("Subió desde el último control: conviene ajustar el plan."),
            lecturaNutricional(listOf(m("2026-11-01", 90.0, 165.0), m("2026-11-15", 91.0)), 40).alertas)
        assertEquals(listOf("Sin cambio de peso desde el último control: revisa si pudo seguir el plan."),
            lecturaNutricional(listOf(m("2026-11-01", 90.0, 165.0), m("2026-11-22", 90.1)), 40).alertas)
        assertEquals(listOf("Bajó desde el último control: conviene ajustar el plan."),
            lecturaNutricional(listOf(m("2026-11-01", 48.0, 165.0), m("2026-11-15", 47.0)), 40).alertas)
    }

    @Test fun menoresSinObjetivoNiAlertas() {
        val l = lecturaNutricional(listOf(m("2026-11-01", 60.0, 150.0), m("2026-11-08", 57.0)), 12)
        assertNull(l.clasificacion); assertNull(l.objetivo)
        assertEquals(emptyList(), l.alertas)
        assertEquals("IMC 25.3", l.lineas[0])
        assertEquals(listOf(ObjetivoPeso.SUBIR, ObjetivoPeso.MANTENER, ObjetivoPeso.BAJAR, ObjetivoPeso.BAJAR), listOf(17.0, 22.0, 27.0, 33.0).map { objetivoPorImc(it, 30) })
        assertNull(objetivoPorImc(27.0, 15))
    }

    @Test fun requerimientoConElPesoDeHoy() {
        val calculo = buildJsonObject {
            put("sexo", JsonPrimitive("mujer")); put("edad", JsonPrimitive(34)); put("peso", JsonPrimitive(82)); put("talla", JsonPrimitive(165))
            put("actividad", JsonPrimitive("ligera")); put("objetivo", JsonPrimitive("bajar"))
        }
        val antes = calculoConPesoDeHoy(calculo, 82.0, null)?.kcal
        val hoy = calculoConPesoDeHoy(calculo, 76.0, null)?.kcal
        assertNotNull(antes); assertNotNull(hoy)
        assertTrue(antes > hoy)
        assertTrue(hoy >= 1200)
        assertNull(calculoConPesoDeHoy(null, 80.0, null))
        assertNull(calculoConPesoDeHoy(buildJsonObject { put("sexo", JsonPrimitive("mujer")) }, 80.0, null))
        assertNull(calculoConPesoDeHoy(calculo, null, null))
    }

    private val plantillas = listOf(
        PlantillaPlan(id = "a", nombre = "Hipocalórica 1500", objetivo = "Bajar de peso de forma gradual", kcal = 1500),
        PlantillaPlan(id = "b", nombre = "Mantenimiento 2000", objetivo = "Mantener el peso", kcal = 2000),
        PlantillaPlan(id = "c", nombre = "Aumento de masa muscular", objetivo = null, kcal = 2800),
        PlantillaPlan(id = "d", nombre = "Diabético", objetivo = "Control de glucosa", kcal = 1600),
        PlantillaPlan(id = "e", nombre = "Reducción 1300", objetivo = null, kcal = 1300),
    )

    @Test fun planesGuardadosQueLeCalzan() {
        assertEquals(listOf(ObjetivoPeso.BAJAR, ObjetivoPeso.MANTENER, ObjetivoPeso.SUBIR, null, ObjetivoPeso.BAJAR),
            plantillas.map { objetivoDePlantilla(it.nombre, it.objetivo) })
        val s = sugerirPlantillas(plantillas, ObjetivoPeso.BAJAR, 1550)
        assertEquals(listOf("a", "e", "d"), s.map { it.plantilla.id })
        assertEquals("mismo objetivo · 50 kcal de diferencia", s[0].motivo)
        assertEquals("mismo objetivo", s[1].motivo)
        assertEquals("50 kcal de diferencia", s[2].motivo)
        assertEquals(listOf("b"), sugerirPlantillas(plantillas, null, 2050).map { it.plantilla.id })
        assertEquals(emptyList(), sugerirPlantillas(plantillas, null, null))
        assertEquals(emptyList(), sugerirPlantillas(emptyList(), ObjetivoPeso.BAJAR, 1500))
    }

    private fun al(id: String, nombre: String, grupo: String, kcal: Double, p: Double, g: Double, c: Double, medida: Pair<String, Double>? = null, principal: Boolean = true) =
        Alimento(OrigenAlimento.CATALOGO, id, nombre, grupo, Nutrientes100(kcal, p, g, c, fibra = 0.0),
            listOfNotNull(medida?.let { MedidaCasera(it.first, it.second) }), frecuente = false, principal = principal,
            busqueda = nombre.lowercase(), fuente = null, nota = null)
    private val huevo = al("huevo", "Huevo de gallina sancochado", "Huevos", 155.0, 12.6, 10.6, 1.1, "Unidad mediana" to 50.0)
    private val pollo = al("pollo", "Pollo, pechuga sin piel", "Carnes", 110.0, 23.0, 1.2, 0.0, "Filete mediano" to 120.0)
    private val lenteja = al("lenteja", "Lentejas cocidas", "Menestras", 116.0, 9.0, 0.4, 20.0, "Taza" to 200.0)
    private val arroz = al("arroz", "Arroz blanco cocido", "Cereales", 130.0, 2.7, 0.3, 28.0, "Taza" to 160.0)
    private val palta = al("palta", "Palta", "Frutas", 160.0, 2.0, 14.7, 8.5, "Unidad pequeña" to 100.0)
    private val chorizo = al("chorizo", "Chorizo (embutido)", "Carnes", 300.0, 14.0, 26.0, 2.0, "Unidad" to 60.0)
    private val rara = al("rara", "Harina de sangre de res", "Carnes", 350.0, 80.0, 1.0, 0.0, principal = false)
    private val lista = listOf(huevo, pollo, lenteja, arroz, palta, chorizo, rara)

    @Test fun alimentosParaCubrirLoQueFalta() {
        val s = sugerirAlimentos(lista, Macro.PROTEINAS, 25.0)
        assertTrue(s.map { it.alimento.id }.containsAll(listOf("pollo", "huevo")))
        val p = s.first { it.alimento.id == "pollo" }
        assertEquals(MedidaItem("Filete mediano", 120.0, 1.0), p.item.medida)
        assertEquals(27.6, p.aporta)
        assertTrue(s.size <= 3)
        assertFalse("arroz" in s.map { it.alimento.id })
        assertFalse("palta" in s.map { it.alimento.id })
        assertFalse("rara" in s.map { it.alimento.id })
        assertTrue("rara" in sugerirAlimentos(lista, Macro.PROTEINAS, 25.0, usos = mapOf("catalogo:rara" to 4)).map { it.alimento.id })
    }

    @Test fun niLoQueYaTieneNiLoQueHayQueEvitar() {
        val s = sugerirAlimentos(lista, Macro.PROTEINAS, 25.0, yaPuestos = setOf("catalogo:pollo"), evitar = "Embutidos, frituras y huevos").map { it.alimento.id }
        assertFalse("pollo" in s); assertFalse("chorizo" in s); assertFalse("huevo" in s)
        assertEquals("huevo", sugerirAlimentos(lista, Macro.PROTEINAS, 12.0, usos = mapOf("catalogo:huevo" to 20)).first().alimento.id)
    }

    @Test fun unaPorcionNormal() {
        val mantequilla = al("mantequilla", "Mantequilla con sal", "Grasas", 717.0, 0.9, 81.0, 0.1)
        val s = sugerirAlimentos(lista + mantequilla, Macro.GRASAS, 42.0)
        val mq = s.first { it.alimento.id == "mantequilla" }
        assertEquals(20.0, mq.item.gramos)
        assertEquals(16.2, mq.aporta)
        assertTrue(s.all { it.aporta <= 30 })
        assertEquals(1.0, sugerirAlimentos(lista, Macro.PROTEINAS, 80.0).first { it.alimento.id == "pollo" }.item.medida?.cantidad)
        assertTrue(sugerirAlimentos(lista, Macro.CARBOHIDRATOS, 40.0).map { it.alimento.id }.containsAll(listOf("arroz", "lenteja")))
        assertTrue("palta" in sugerirAlimentos(lista, Macro.GRASAS, 15.0).map { it.alimento.id })
        assertEquals(emptyList(), sugerirAlimentos(lista, Macro.GRASAS, 0.0))
    }

    @Test fun cuandoSobra() {
        val comidas = listOf(
            "Desayuno" to listOf(itemDesdeAlimento(arroz, medida = "Taza", cantidad = 2.0)),
            "Almuerzo" to listOf(itemDesdeAlimento(arroz, medida = "Taza", cantidad = 2.0), itemDesdeAlimento(palta, medida = "Unidad pequeña", cantidad = 2.0)),
        )
        assertEquals(MayorAporte("Almuerzo", "Palta", 29.4), mayoresAportes(comidas, Macro.GRASAS).first())
        assertEquals(emptyList(), mayoresAportes(emptyList(), Macro.GRASAS))
        val d = desbalance(compararConPlan(aporteDeComidas(comidas.map { it.second }).total, 1600.0, 25.0, 50.0, 25.0))
        assertEquals(Macro.PROTEINAS, d.falta.first().macro)
        assertTrue(d.falta.first().gramos > 60)
    }

    @Test fun proponerGuardarParaReutilizar() {
        val obj = "Bajar de peso de forma gradual, 0.5 kg por semana"
        assertTrue(convieneGuardarParaReutilizar(obj, 1500, 3, emptyList(), "blanco"))
        assertTrue(convieneGuardarParaReutilizar(obj, 1500, 3, listOf(PlantillaPlan("x", "M", "Mantener", 2000)), "ultimo"))
        assertFalse(convieneGuardarParaReutilizar(obj, 1500, 3, emptyList(), "id-de-plantilla"))
        assertFalse(convieneGuardarParaReutilizar(obj, 1500, 1, emptyList(), "blanco"))
        assertFalse(convieneGuardarParaReutilizar(obj, 1500, 3, listOf(PlantillaPlan("x", "H", "BAJAR DE PESO de forma gradual, 0.5 kg por semana", 1500)), "blanco"))
        assertEquals("Bajar de peso de forma gradual · 1500 kcal", nombrePlantillaSugerido(obj, 1500))
        assertEquals("1800 kcal", nombrePlantillaSugerido(null, 1800))
        assertEquals("", nombrePlantillaSugerido(null, null))
    }
}
