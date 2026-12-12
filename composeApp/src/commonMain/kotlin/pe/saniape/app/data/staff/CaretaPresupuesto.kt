package pe.saniape.app.data.staff

/**
 * 🗺 CARETA del presupuesto (estética, 12/12/2026). Gemelo de
 * `lib/careta-presupuesto.ts` (web): en la evaluación la doctora marca SOBRE EL
 * ROSTRO qué se hará y dónde. No es el mapa de aplicación (ese registra lo ya
 * inyectado): es el PLAN, y vive en el presupuesto — cada servicio guarda las
 * zonas que le tocan ([ItemPresupuesto.zonas]) y su detalle las nombra.
 *
 * Reglas PURAS (con tests gemelos de la web). Las zonas son las del mapa de
 * aplicación ([ZONAS_FACIALES]).
 */

/** Tope de zonas por servicio (como la web). */
const val MAX_ZONAS_ITEM = 40

/** Lo que llega → ids de zona válidos, sin repetir, en el orden del rostro. */
fun leerZonasCareta(v: List<String>?): List<String> {
    if (v.isNullOrEmpty()) return emptyList()
    val pedidas = v.toSet()
    return ZONAS_FACIALES.filter { it.id in pedidas }.map { it.id }.take(MAX_ZONAS_ITEM)
}

/** Marca o desmarca una zona en un servicio. */
fun alternarZonaCareta(zonas: List<String>?, zonaId: String): List<String> {
    val actuales = leerZonasCareta(zonas)
    if (zonaFacial(zonaId) == null) return actuales
    return if (zonaId in actuales) actuales.filter { it != zonaId } else leerZonasCareta(actuales + zonaId)
}

private val SUFIJO_LADO = Regex("_(der|izq)$")
private val PALABRA_LADO = Regex(" (derecha|izquierda|derecho|izquierdo)$")

/**
 * El detalle que nombra las zonas («Frente, Patas de gallo (ambos lados)»). Un
 * par derecha + izquierda se dice una sola vez. Cabe en el detalle del ítem.
 */
fun detalleDeZonas(zonas: List<String>?, max: Int = 200): String? {
    val ids = leerZonasCareta(zonas)
    if (ids.isEmpty()) return null
    val partes = mutableListOf<String>()
    val vistos = mutableSetOf<String>()
    for (id in ids) {
        if (id in vistos) continue
        val z = zonaFacial(id) ?: continue
        val base = if (z.lado != null) id.replace(SUFIJO_LADO, "") else null
        val pareja = base?.let { "${it}_${if (z.lado == "der") "izq" else "der"}" }
        if (pareja != null && pareja in ids) {
            vistos += id; vistos += pareja
            partes += "${z.nombre.replace(PALABRA_LADO, "")} (ambos lados)"
        } else {
            vistos += id
            partes += z.nombre
        }
    }
    var texto = partes.joinToString(", ")
    if (texto.length > max) texto = texto.take(max - 1).trimEnd(',', ' ', '\n', '\t') + "…"
    return texto
}

/**
 * El detalle del ítem tras tocar una zona: si estaba vacío o era el que escribió
 * la careta, se reescribe; si la doctora escribió otra cosa, NO se le pisa.
 */
fun detalleTrasMarcar(detalle: String?, zonasAntes: List<String>?, zonasDespues: List<String>): String? {
    val actual = detalle.orEmpty().trim()
    val auto = detalleDeZonas(zonasAntes).orEmpty()
    if (actual.isNotEmpty() && actual != auto) return detalle
    return detalleDeZonas(zonasDespues)
}

/** El color de cada servicio en el rostro (los del mapa de aplicación, por turno). */
val TIPO_DE_LINEA: List<String> = listOf("toxina", "acido_hialuronico", "bioestimulador", "regenerativo", "otro")

/** Lo que pinta el rostro: por zona, el número de los servicios que la tocan («1», «1·3»). */
fun caretaDe(items: List<ItemPresupuesto>): Map<String, ResumenZonaAplicada> {
    val out = LinkedHashMap<String, MutableList<Int>>()
    items.forEachIndexed { i, it -> leerZonasCareta(it.zonas).forEach { z -> out.getOrPut(z) { mutableListOf() }.add(i + 1) } }
    return out.mapValues { (_, ns) ->
        ResumenZonaAplicada(ns.joinToString("·"), listOf(TIPO_DE_LINEA[(ns.first() - 1) % TIPO_DE_LINEA.size]), ns.size)
    }
}

/** ¿Algún servicio tiene zonas marcadas? (para mostrar el rostro al leer el presupuesto). */
fun tieneCareta(items: List<ItemPresupuesto>?): Boolean = items.orEmpty().any { leerZonasCareta(it.zonas).isNotEmpty() }

/** ¿Alguna zona marcada está en el perfil? (para abrir esa vista al leer). */
fun caretaUsaPerfil(items: List<ItemPresupuesto>?): Boolean =
    items.orEmpty().any { it -> leerZonasCareta(it.zonas).any { z -> zonaFacial(z)?.vista == "lateral" } }

/** La línea es un PRODUCTO de la tienda (no va en el rostro ni crea tratamiento). */
fun esProductoPresu(it: ItemPresupuesto): Boolean = !it.productoId.isNullOrBlank()
