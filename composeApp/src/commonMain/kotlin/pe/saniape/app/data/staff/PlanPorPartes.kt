package pe.saniape.app.data.staff

import kotlin.math.abs

// EL PLAN DE LA DOCTORA, CERRADO EN RECEPCIÓN — gemelo de lo que `lib/presupuestos.ts`
// (web) sumó el 11–13/12/2026 para CLINICA GARCIA:
//  ✂️ el paciente lleva solo UNA PARTE ([partirPresupuesto]): lo demás queda en otro
//     presupuesto, pendiente, para cuando vuelva;
//  🤝 recepción cierra el PRECIO FINAL ([descuentoParaTotal]);
//  🛍 los PRODUCTOS del plan se cobran aparte ([productosAVender]) o se sueltan
//     («Ya no los lleva»);
//  🧾 qué decir del plan en la tarjeta de la cita ([resumenPlanDeCita]).
// El servidor vuelve a calcular todo: esto es para MOSTRAR lo mismo que se va a guardar.

/** Una mitad del presupuesto partido: sus líneas y su descuento. */
data class PartePresupuesto(val items: List<ItemPresupuesto>, val descuentoTipo: String?, val descuentoValor: Double)

/**
 * [claves] = lo que el paciente SÍ lleva. Devuelve (aceptado, pendiente), o null si
 * no hay nada que partir (lleva todo, o ninguna clave es del presupuesto).
 *  · Descuento en %: las dos partes conservan el mismo %.
 *  · Descuento en monto: cada parte se lleva la porción de SUS líneas (el prorrateo
 *    de siempre): la suma de las dos es el descuento entero.
 */
fun partirPresupuesto(p: Presupuesto, claves: Collection<String>): Pair<PartePresupuesto, PartePresupuesto>? {
    val lleva = claves.toSet()
    val si = p.items.filter { it.clave in lleva }
    val no = p.items.filter { it.clave !in lleva }
    if (si.isEmpty() || no.isEmpty()) return null
    if (p.descuentoTipo != "monto" || p.descuentoValor <= 0) {
        val v = if (p.descuentoTipo != null) p.descuentoValor else 0.0
        return PartePresupuesto(si, p.descuentoTipo, v) to PartePresupuesto(no, p.descuentoTipo, v)
    }
    val subtotales = p.items.map { subtotalItem(it, p.moneda) }
    val t = totalesDe(p)
    val montos = prorratearDescuento(subtotales, t.descuento, p.moneda)
    fun parte(grupo: List<ItemPresupuesto>): PartePresupuesto {
        val d = redondearPrecio(p.items.indices.sumOf { i -> if (p.items[i] in grupo) subtotales[i] - montos[i] else 0.0 }, p.moneda)
        return PartePresupuesto(grupo, if (d > 0) "monto" else null, if (d > 0) d else 0.0)
    }
    return parte(si) to parte(no)
}

data class DescuentoFinal(val ok: Boolean, val tipo: String? = null, val valor: Double = 0.0, val error: String? = null)

/**
 * [totalFinal] = lo que el paciente paga por ESAS líneas → el descuento (en monto)
 * que lo deja en eso. Nunca más que la suma de las líneas.
 */
fun descuentoParaTotal(items: List<ItemPresupuesto>, totalFinal: Double?, moneda: String?): DescuentoFinal {
    val f = totalFinal
    if (f == null || !f.isFinite() || f < 0) return DescuentoFinal(false, error = "Escribe el precio final")
    if (abs(redondearPrecio(f, moneda) - f) > 1e-9) return DescuentoFinal(false, error = "El precio final tiene demasiados decimales")
    val subtotal = totalesPresupuesto(items, null, 0.0, moneda).subtotal
    if (f > subtotal + 1e-9) {
        return DescuentoFinal(false, error = "El precio final no puede pasar de la suma de las líneas (${formatearDinero(subtotal, moneda)})")
    }
    val d = redondearPrecio(subtotal - f, moneda)
    return if (d > 0) DescuentoFinal(true, "monto", d) else DescuentoFinal(true)
}

/** Una línea de producto lista para cobrar. */
data class ProductoAVender(val clave: String, val nombre: String, val cantidad: Int, val monto: Double)

data class ProductosDelPlan(val lineas: List<ProductoAVender>, val total: Double)

/** Los productos del presupuesto con lo que vale cada uno tras su parte del descuento. */
fun productosAVender(p: Presupuesto): ProductosDelPlan {
    val subtotales = p.items.map { subtotalItem(it, p.moneda) }
    val montos = prorratearDescuento(subtotales, totalesDe(p).descuento, p.moneda)
    val lineas = p.items.mapIndexedNotNull { i, it ->
        if (esProductoPresu(it)) ProductoAVender(it.clave, it.nombre, it.cantidad, montos[i]) else null
    }
    return ProductosDelPlan(lineas, redondearPrecio(lineas.sumOf { it.monto }, p.moneda))
}

/** Uno de puros productos no tiene tratamientos que crear: solo se cobra y se entrega. */
fun faltaCrearTratamientos(p: Presupuesto): Boolean = faltaConvertir(p) && p.items.any { !esProductoPresu(it) }

/** ¿Quedan productos aceptados por cobrar? ([vendido] = ya hay una venta de ese presupuesto). */
fun productosPorCobrar(p: Presupuesto, vendido: Boolean): Boolean =
    p.estado == "Aceptado" && !vendido && p.productosDescartadosAt.isNullOrBlank() && p.items.any { esProductoPresu(it) }

data class ResumenPlanCita(val texto: String, val pendiente: Boolean, val presupuestoId: String)

/**
 * Qué decir del plan en la tarjeta de la cita (los planes ligados a ESA cita, sin
 * los rechazados). null = la cita no tiene plan; `pendiente` = hay algo que hacer.
 */
fun resumenPlanDeCita(planes: List<Presupuesto>, vendidos: Set<String>): ResumenPlanCita? {
    val aceptados = planes.filter { it.estado == "Aceptado" }
    if (aceptados.isNotEmpty()) {
        aceptados.firstOrNull { faltaCrearTratamientos(it) }
            ?.let { return ResumenPlanCita("🩺 Plan aceptado: falta crear tratamientos", true, it.id) }
        aceptados.firstOrNull { productosPorCobrar(it, it.id in vendidos) }?.let {
            return ResumenPlanCita("🛍 Productos por cobrar · ${formatearDinero(productosAVender(it).total, it.moneda)}", true, it.id)
        }
        val total = aceptados.sumOf { totalesDe(it).total }
        return ResumenPlanCita("✓ Plan aceptado · ${formatearDinero(total, aceptados[0].moneda)}", false, aceptados[0].id)
    }
    val abierto = planes.firstOrNull { it.estado == "Borrador" || it.estado == "Enviado" } ?: return null
    return ResumenPlanCita("🧾 Plan por aceptar · ${formatearDinero(totalesDe(abierto).total, abierto.moneda)}", true, abierto.id)
}
