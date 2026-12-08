package pe.saniape.app.data.staff

// Filtro «¿en qué sesión van?» de la lista de pacientes (07/12/2026, gemelo de
// lib/filtro-sesion-pacientes.ts; pedido de clínica: «debemos poder filtrar por la sesión en
// la que están»). El número es el MISMO de la barrita («3/10»): las sesiones completadas de
// un tratamiento ACTIVO con sesiones. Una consulta sin contador no cuenta como «sesión 0».

/** Tope de la lista: los paquetes más largos rondan las 20-30 sesiones. */
const val MAX_SESION_FILTRO = 30

/** Opciones: «Aún sin sesiones» (0) y de la 1 a la [hasta]. */
fun opcionesFiltroSesion(hasta: Int = 20): List<Pair<Int, String>> {
    val tope = hasta.coerceIn(1, MAX_SESION_FILTRO)
    return listOf(0 to "Aún sin sesiones") + (1..tope).map { it to "Van en la sesión $it" }
}

/**
 * Opciones SOLO con las sesiones en las que hay alguien, con cuántos pacientes
 * (INHALA 07/12/2026: «en sesión 10 no hay ninguno pero el filtro está… esto
 * quita tiempo»; gemelo de opcionesFiltroSesion de la web). [filas] = los
 * tratamientos ACTIVOS con sesiones: (paciente_id, sesiones_completadas). Se
 * cuentan PACIENTES distintos por número. El [seleccionado] se conserva aunque
 * ya no tenga a nadie (si no, el filtro puesto no aparecería en la lista).
 */
fun opcionesFiltroSesionEnCurso(filas: List<Pair<String?, Int?>>, seleccionado: Int? = null): List<Pair<Int, String>> {
    val porNumero = mutableMapOf<Int, MutableSet<String>>()
    for ((paciente, completadas) in filas) {
        val n = completadas ?: 0
        if (paciente == null || n < 0 || n > MAX_SESION_FILTRO) continue
        porNumero.getOrPut(n) { mutableSetOf() }.add(paciente)
    }
    if (seleccionado != null && seleccionado !in porNumero) porNumero[seleccionado] = mutableSetOf()
    return porNumero.entries.sortedBy { it.key }.map { (n, ps) -> n to "${etiquetaFiltroSesion(n)} (${ps.size})" }
}

/** El texto del chip con el filtro puesto. */
fun etiquetaFiltroSesion(n: Int?): String = when (n) {
    null -> "Sesión"
    0 -> "Aún sin sesiones"
    else -> "Van en la sesión $n"
}
