package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

// ──────────────────────────────────────────────────────────────
// SUGERENCIAS DE NUTRICIÓN (2026-11-28) — GEMELO de lib/nutricion-sugerencias.ts y
// lib/nutricion-balance.ts de la web (mismas reglas, mismos textos, mismos números).
// Jonathan: «deberíamos poder guardar planes alimentarios para luego reutilizarlos
// según el IMC, talla, etc… sugerir sabiendo las medidas o cómo va la evaluación» y
// «¿en qué momento le sugerimos un alimento para balancear?».
//
// Puro (sin red ni UI). Son ayudas para el nutricionista, nunca una indicación.
// Si la web cambia una regla, se cambia aquí.
// ──────────────────────────────────────────────────────────────

/** Más de esto por semana es un ritmo que conviene revisar (adultos). */
const val RITMO_ALTO_KG_SEMANA = 1.0
/** Menos de esto entre dos controles se lee como «se mantiene». */
const val CAMBIO_MINIMO_KG = 0.3

data class CambioPeso(val kg: Double, val dias: Int, val kgSemana: Double?, val desde: String)

data class LecturaNutricional(
    val peso: Double? = null,
    val talla: Double? = null,
    val imc: Double? = null,
    /** «Normal», «Sobrepeso»… null en menores o sin IMC. */
    val clasificacion: String? = null,
    val cambio: CambioPeso? = null,
    /** Lo que sugiere el IMC. null = no se sugiere (menor de edad o sin datos). */
    val objetivo: ObjetivoPeso? = null,
    val lineas: List<String> = emptyList(),
    val alertas: List<String> = emptyList(),
)

private fun r1(x: Double): Double = redondearJs(x * 10) / 10
/** Un decimal fijo, como `toFixed(1)` de la web. */
private fun fijo1(x: Double): String {
    val n = redondearJs(abs(x) * 10).toLong()
    return "${if (x < 0 && n != 0L) "-" else ""}${n / 10}.${n % 10}"
}

/** Días entre dos fechas AAAA-MM-DD (calendario puro, sin zona). */
private fun diasDeCalendario(a: String, b: String): Int {
    fun dia(f: String): Long? {
        val p = f.take(10).split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return null
        val (y, m, d) = p
        // Días desde una época fija (algoritmo civil de Howard Hinnant).
        val yy = if (m <= 2) y - 1 else y
        val era = (if (yy >= 0) yy else yy - 399) / 400
        val yoe = yy - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe
    }
    val x = dia(a) ?: return 0
    val y = dia(b) ?: return 0
    return (y - x).toInt()
}

/** El objetivo que sugiere el IMC de un adulto. */
fun objetivoPorImc(imc: Double?, edad: Int?): ObjetivoPeso? {
    if (imc == null || (edad != null && edad < 18)) return null
    return when {
        imc < 18.5 -> ObjetivoPeso.SUBIR
        imc < 25 -> ObjetivoPeso.MANTENER
        else -> ObjetivoPeso.BAJAR
    }
}

/** Cómo viene el paciente, con sus mediciones (en cualquier orden). */
fun lecturaNutricional(mediciones: List<MedicionCorporal>?, edad: Int?): LecturaNutricional {
    val orden = mediciones.orEmpty().sortedWith(compareBy<MedicionCorporal> { it.fecha }.thenBy { it.createdAt.orEmpty() })
    val conPeso = orden.filter { it.peso != null }
    val ultima = conPeso.lastOrNull()
    val previa = if (conPeso.size > 1) conPeso[conPeso.size - 2] else null
    val peso = ultima?.peso
    // La talla de un adulto no cambia: vale la última que se haya anotado.
    val tallaCruda = orden.asReversed().firstNotNullOfOrNull { it.talla }
    val talla = tallaCruda?.let { if (it < 3) it * 100 else it }
    val imc = if (peso != null && talla != null && talla > 0) r1(peso / ((talla / 100) * (talla / 100))) else null
    val clasificacion = clasificarImc(imc, edad)
    val objetivo = objetivoPorImc(imc, edad)
    val menor = edad != null && edad < 18

    val cambio = if (ultima != null && previa != null) {
        val kg = r1(peso!! - previa.peso!!)
        val d = diasDeCalendario(previa.fecha, ultima.fecha)
        CambioPeso(kg, d, if (d >= 3) r1(abs(kg) / (d / 7.0)) else null, previa.fecha.take(10))
    } else null

    val lineas = mutableListOf<String>()
    val alertas = mutableListOf<String>()
    if (imc != null) lineas += "IMC ${fijo1(imc)}${clasificacion?.let { " · $it" }.orEmpty()}"
    if (cambio != null) {
        val quieto = abs(cambio.kg) < CAMBIO_MINIMO_KG
        val cuanto = if (quieto) "Mantiene el peso" else "${if (cambio.kg < 0) "Bajó" else "Subió"} ${fijo1(abs(cambio.kg))} kg"
        val en = if (cambio.dias == 1) "en 1 día" else "en ${cambio.dias} días"
        lineas += "$cuanto $en${if (!quieto && cambio.kgSemana != null) " (${fijo1(cambio.kgSemana)} kg por semana)" else ""}"
        if (!menor) {
            if (!quieto && cambio.kgSemana != null && cambio.kgSemana > RITMO_ALTO_KG_SEMANA) {
                alertas += "${if (cambio.kg < 0) "Baja" else "Sube"} más de 1 kg por semana: conviene revisar el plan."
            }
            if (objetivo == ObjetivoPeso.BAJAR && cambio.kg >= CAMBIO_MINIMO_KG) alertas += "Subió desde el último control: conviene ajustar el plan."
            if (objetivo == ObjetivoPeso.SUBIR && cambio.kg <= -CAMBIO_MINIMO_KG) alertas += "Bajó desde el último control: conviene ajustar el plan."
            if (objetivo != null && objetivo != ObjetivoPeso.MANTENER && quieto && cambio.dias >= 14) {
                alertas += "Sin cambio de peso desde el último control: revisa si pudo seguir el plan."
            }
        }
    } else if (ultima != null) {
        lineas += "Primera medición: aún no hay con qué comparar"
    }
    return LecturaNutricional(peso, talla, imc, clasificacion, cambio, objetivo, lineas, alertas)
}

/**
 * El requerimiento con el PESO DE HOY, si el plan vigente se armó con la calculadora (su
 * `calculo` guarda sexo, edad, talla, actividad y objetivo). null = no se puede recalcular.
 */
fun calculoConPesoDeHoy(calculo: JsonObject?, pesoHoy: Double?, edadHoy: Int?): SnapshotCalculo? {
    if (calculo == null || pesoHoy == null) return null
    fun txt(k: String) = (calculo[k] as? JsonPrimitive)?.content
    return calcularRequerimiento(DatosCalculo(
        sexo = Sexo.de(txt("sexo")), edad = edadHoy?.toDouble() ?: txt("edad")?.toDoubleOrNull(), peso = pesoHoy,
        talla = txt("talla")?.toDoubleOrNull(), actividad = NivelActividad.de(txt("actividad")), objetivo = ObjetivoPeso.de(txt("objetivo")),
    ))
}

private val PALABRAS_OBJETIVO: List<Pair<ObjetivoPeso, Regex>> = listOf(
    ObjetivoPeso.BAJAR to Regex("""\b(?:baj|reduc|descen|perd|hipocal|adelgaz|defici|sobrepeso|obesidad)"""),
    ObjetivoPeso.MANTENER to Regex("""\b(?:manten|equilibr|normocal|saludable|balance)"""),
    ObjetivoPeso.SUBIR to Regex("""\b(?:sub|aument|gan|hipercal|masa muscular|volumen|bajo peso)"""),
)

/** ¿De qué objetivo habla una plantilla? Por su nombre y su objetivo escrito. null = no se sabe. */
fun objetivoDePlantilla(nombre: String, objetivo: String?): ObjetivoPeso? {
    val t = plegarTildes("$nombre ${objetivo.orEmpty()}").lowercase()
    return PALABRAS_OBJETIVO.firstOrNull { (_, re) -> re.containsMatchIn(t) }?.first
}

data class PlantillaSugerida(val plantilla: PlantillaPlan, val motivo: String)

/** Cuánto pueden diferir las calorías de una plantilla para considerarla «cercana». */
const val MARGEN_KCAL = 200

/**
 * Los planes guardados que le calzan a este paciente, del mejor al peor (máximo 3): mismo
 * objetivo que sugiere su IMC y/o calorías cercanas a su requerimiento. Una plantilla de OTRO
 * objetivo no se sugiere aunque coincida en calorías.
 */
fun sugerirPlantillas(plantillas: List<PlantillaPlan>?, objetivo: ObjetivoPeso?, kcal: Int?, max: Int = 3): List<PlantillaSugerida> =
    plantillas.orEmpty().mapNotNull { pl ->
        val obj = objetivoDePlantilla(pl.nombre, pl.objetivo)
        if (objetivo != null && obj != null && obj != objetivo) return@mapNotNull null
        val mismo = objetivo != null && obj == objetivo
        val dif = if (kcal != null && pl.kcal != null) abs(pl.kcal - kcal) else null
        val cerca = dif != null && dif <= MARGEN_KCAL
        if (!mismo && !cerca) return@mapNotNull null
        val motivo = listOfNotNull(
            if (mismo) "mismo objetivo" else null,
            if (cerca) (if (dif == 0) "mismas calorías" else "$dif kcal de diferencia") else null,
        ).joinToString(" · ")
        Triple(pl, motivo, (if (mismo) 2.0 else 0.0) + (if (cerca) 1 + (MARGEN_KCAL - dif!!) / MARGEN_KCAL.toDouble() else 0.0))
    }.sortedWith(compareByDescending<Triple<PlantillaPlan, String, Double>> { it.third }.thenBy { it.first.nombre })
        .take(max).map { PlantillaSugerida(it.first, it.second) }

// ── Balancear el plan con alimentos ──────────────────────────────────────────

enum class Macro(val etiqueta: String, val kcalPorGramo: Double) {
    PROTEINAS("proteínas", KcalPorGramo.PROTEINAS),
    CARBOHIDRATOS("carbohidratos", KcalPorGramo.CARBOHIDRATOS),
    GRASAS("grasas", KcalPorGramo.GRASAS),
}

/** Gramos del macro en 100 g del alimento (los carbohidratos, disponibles). */
fun macroPor100(p: Nutrientes100?, m: Macro): Double {
    if (p == null) return 0.0
    val v = when (m) { Macro.PROTEINAS -> p.proteinas; Macro.GRASAS -> p.grasas; Macro.CARBOHIDRATOS -> carbohidratosDisponibles(p) }
    return if (v != null && v.isFinite() && v > 0) v else 0.0
}

data class Desvio(val macro: Macro, val gramos: Double, val pct: Int)
data class Desbalance(val falta: List<Desvio>, val sobra: List<Desvio>)

/** Qué macros quedaron bajos (falta) o altos (sobra) contra el plan, del más desviado al menos. */
fun desbalance(cmp: Comparacion): Desbalance {
    val falta = mutableListOf<Desvio>()
    val sobra = mutableListOf<Desvio>()
    for ((m, a) in listOf(Macro.PROTEINAS to cmp.proteinas, Macro.CARBOHIDRATOS to cmp.carbohidratos, Macro.GRASAS to cmp.grasas)) {
        if (a == null) continue
        if (a.estado == EstadoAdecuacion.BAJO) falta += Desvio(m, r1(a.meta - a.valor), a.pct)
        if (a.estado == EstadoAdecuacion.ALTO) sobra += Desvio(m, r1(a.valor - a.meta), a.pct)
    }
    return Desbalance(falta.sortedBy { it.pct }, sobra.sortedByDescending { it.pct })
}

/** Parte mínima de la energía del alimento que debe venir del macro para llamarlo «rico en». */
fun ricoEn(m: Macro): Double = when (m) { Macro.PROTEINAS -> 0.3; Macro.CARBOHIDRATOS -> 0.55; Macro.GRASAS -> 0.6 }

/** Lo que se le pide a UNA porción, como mucho (g del macro): una porción normal, no tapar el día con un alimento. */
fun topePorcion(m: Macro): Double = when (m) { Macro.PROTEINAS -> 25.0; Macro.CARBOHIDRATOS -> 45.0; Macro.GRASAS -> 15.0 }

data class AlimentoSugerido(val alimento: Alimento, val item: ItemComida, val aporta: Double, val kcal: Int)

private val NO_SON_ALIMENTO = setOf("para", "como", "todo", "toda", "much", "exceso", "alimento", "comida", "consumo", "evitar", "reducir")
private fun raizPalabra(t: String): String = t.replace(Regex("(?:es|s)$"), "")

/** Palabras de «alimentos a evitar» (≥ 4 letras, sin plural) para no sugerir lo que el plan prohíbe. */
private fun palabrasAEvitar(evitar: String?): List<String> =
    normalizarBusqueda(evitar).split(' ').filter { it.length >= 4 }.map(::raizPalabra).distinct().filter { it !in NO_SON_ALIMENTO }

/**
 * Hasta [max] alimentos para cubrir lo que falta de un macro. Candidatos: los que la clínica usa
 * o creó, y los genéricos de la tabla (huevo, pollo, arroz…), no todas las filas.
 */
fun sugerirAlimentos(
    lista: List<Alimento>, macro: Macro, gramosFaltan: Double,
    yaPuestos: Set<String> = emptySet(), evitar: String? = null, usos: Map<String, Int> = emptyMap(), max: Int = 3,
): List<AlimentoSugerido> {
    if (gramosFaltan <= 0) return emptyList()
    val prohibidas = palabrasAEvitar(evitar)
    val objetivo = min(gramosFaltan, topePorcion(macro))
    val candidatos = lista.mapNotNull { a ->
        val ref = refAlimento(a)
        val u = usos[ref] ?: 0
        if (!(a.principal || a.frecuente || a.origen == OrigenAlimento.CLINICA || u > 0)) return@mapNotNull null
        if (ref in yaPuestos) return@mapNotNull null
        val nombre = normalizarBusqueda("${a.nombre} ${a.grupo.orEmpty()}")
        if (prohibidas.any { t -> nombre.split(' ').any { raizPalabra(it) == t } }) return@mapNotNull null
        val por100 = macroPor100(a.por100, macro)
        if (a.por100.kcal <= 0 || por100 <= 0) return@mapNotNull null
        val parte = por100 * macro.kcalPorGramo / a.por100.kcal
        if (parte < ricoEn(macro)) return@mapNotNull null
        // La porción: con medida casera, en medias medidas entre ½ y 2; sin ella, en gramos de 10 en 10.
        val medida = a.medidas.firstOrNull()
        val item = if (medida != null) {
            val porMedida = por100 * medida.gramos / 100
            if (porMedida <= 0) return@mapNotNull null
            itemDesdeAlimento(a, medida = medida.nombre, cantidad = min(2.0, max(0.5, redondearJs(objetivo / porMedida * 2) / 2)))
        } else {
            itemDesdeAlimento(a, gramos = min(200.0, max(10.0, redondearJs(objetivo / por100 * 10) * 10)))
        }
        val aporta = r1(por100 * item.gramos / 100)
        // Una porción que aporta casi nada, o el doble de lo que se buscaba, no es una buena sugerencia.
        if (aporta < objetivo * 0.3 || aporta > objetivo * 2) return@mapNotNull null
        val cerca = 1 - min(1.0, abs(aporta - objetivo) / objetivo)
        val puntos = min(3.0, ln(1.0 + u) / ln(2.0)) + (if (a.origen == OrigenAlimento.CLINICA) 0.5 else 0.0) +
            (if (a.principal) 1.0 else 0.0) + cerca * 2 + parte
        Pair(AlimentoSugerido(a, item, aporta, redondearJs(a.por100.kcal * item.gramos / 100).toInt()), puntos)
    }.sortedWith(compareByDescending<Pair<AlimentoSugerido, Double>> { it.second }.thenBy { it.first.alimento.nombre })
    // Variedad: primero uno por grupo de alimentos; si no alcanza, se completa.
    val elegidos = mutableListOf<AlimentoSugerido>()
    val grupos = mutableSetOf<String>()
    for ((s, _) in candidatos) {
        if (elegidos.size == max) break
        if (grupos.add(s.alimento.grupo ?: s.alimento.nombre)) elegidos += s
    }
    for ((s, _) in candidatos) { if (elegidos.size >= max) break; if (s !in elegidos) elegidos += s }
    return elegidos
}

data class MayorAporte(val comida: String, val nombre: String, val gramos: Double)

/** Los alimentos del plan que más aportan de un macro (para bajarles la porción cuando sobra). */
fun mayoresAportes(comidas: List<Pair<String, List<ItemComida>>>, macro: Macro, max: Int = 2): List<MayorAporte> =
    comidas.flatMap { (tiempo, items) ->
        items.mapNotNull { it ->
            val g = r1(macroPor100(it.por100, macro) * it.gramos / 100)
            if (g > 0) MayorAporte(tiempo.trim().ifBlank { "una comida" }, it.nombre, g) else null
        }
    }.sortedByDescending { it.gramos }.take(max)

// ── Guardar el plan para reutilizarlo ────────────────────────────────────────

/**
 * ¿Conviene PROPONER guardar este plan recién hecho como plantilla? Sí cuando es un plan con
 * contenido (al menos tres comidas llenas) que no salió tal cual de una plantilla y la clínica
 * no tiene ya una del mismo objetivo y calorías.
 */
fun convieneGuardarParaReutilizar(
    objetivo: String?, kcal: Int?, comidasLlenas: Int, plantillas: List<PlantillaPlan>?, origen: String,
): Boolean {
    if (origen != "blanco" && origen != "ultimo") return false
    if (comidasLlenas < 3) return false
    return plantillas.orEmpty().none { normalizarBusqueda(it.objetivo) == normalizarBusqueda(objetivo) && it.kcal == kcal }
}

/** El nombre que se propone para la plantilla: «Bajar de peso · 1500 kcal». */
fun nombrePlantillaSugerido(objetivo: String?, kcal: Int?): String {
    val obj = objetivo.orEmpty().split('.', ',', ';', '\n').firstOrNull().orEmpty().trim().take(50)
    return listOfNotNull(obj.ifBlank { null }, kcal?.let { "$it kcal" }).joinToString(" · ").take(80)
}
