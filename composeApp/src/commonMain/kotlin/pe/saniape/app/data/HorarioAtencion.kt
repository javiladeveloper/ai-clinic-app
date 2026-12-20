package pe.saniape.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.LocalDate

/**
 * HORARIO DE ATENCIÓN de la clínica para agendar (19/12/2026). Gemelo de
 * lib/horas-de-atencion.ts de la web.
 *
 * Jonathan: «los horarios de atención cuando vamos a crear una cita, reprogramar,
 * agendar sesión… deben salir desde la hora de apertura hasta la hora de cierre,
 * ¿para qué me aparece 3 am?». El reloj de Android ofrecía las 24 horas. Llega en
 * /api/staff/contexto como `horarioAtencion`; StaffContextoRepo lo fija al cargar el
 * contexto. Sin el campo (servidor viejo): lista vacía → el reloj de siempre.
 */
data class DiaAtencion(
    val dia: String,
    val activo: Boolean,
    val apertura: String,
    val cierre: String,
    val pausaInicio: String? = null,
    val pausaFin: String? = null,
)

object HorarioAtencion {
    var dias: List<DiaAtencion> by mutableStateOf(emptyList())
        private set

    fun fijar(nuevos: List<DiaAtencion>?) {
        val d = nuevos ?: emptyList()
        if (d != dias) dias = d
    }
}

private val DIAS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

private fun minutos(hhmm: String?): Int {
    val p = hhmm?.trim()?.split(":") ?: return -1
    val h = p.getOrNull(0)?.toIntOrNull() ?: return -1
    val m = p.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0
    return if (h in 0..23 && m in 0..59) h * 60 + m else -1
}

private fun hora(min: Int) = "${(min / 60).toString().padStart(2, '0')}:${(min % 60).toString().padStart(2, '0')}"

/** Los tramos del día [inicio, fin) en minutos, sin la pausa. Cerrado o ilegible: ninguno. */
private fun tramos(d: DiaAtencion?): List<Pair<Int, Int>> {
    if (d == null || !d.activo) return emptyList()
    val a = minutos(d.apertura)
    val c = minutos(d.cierre)
    if (a < 0 || c < 0 || a >= c) return emptyList()
    val pi = minutos(d.pausaInicio)
    val pf = minutos(d.pausaFin)
    if (pi < 0 || pf < 0 || pi >= pf) return listOf(a to c)
    return listOf(a to minOf(pi, c), maxOf(pf, a) to c).filter { it.first < it.second }
}

private fun horasEn(tramos: List<Pair<Int, Int>>, paso: Int): List<String> =
    tramos.flatMap { (i, f) -> generateSequence(i) { it + paso }.takeWhile { it < f }.map(::hora).toList() }

/**
 * Las horas para agendar: con fecha ("YYYY-MM-DD"), las de ESE día de la apertura a la
 * última que empieza antes del cierre, sin la pausa; sin fecha o si ese día no se
 * atiende, el rango más amplio de la semana. null = no hay horario (el reloj de siempre).
 */
fun horasDeAtencion(dias: List<DiaAtencion>, fecha: String?, paso: Int = 30): List<String>? {
    if (dias.isEmpty()) return null
    val p = if (paso > 0) paso else 30
    val nombre = fecha?.let { runCatching { DIAS[LocalDate.parse(it.take(10)).dayOfWeek.ordinal] }.getOrNull() }
    if (nombre != null) {
        val delDia = horasEn(tramos(dias.firstOrNull { it.dia == nombre }), p)
        if (delDia.isNotEmpty()) return delDia
    }
    val todos = dias.flatMap(::tramos)
    if (todos.isEmpty()) return null
    val semana = horasEn(listOf(todos.minOf { it.first } to todos.maxOf { it.second }), p)
    return semana.ifEmpty { null }
}

/** La lista con la hora que ya tenía (aunque esté fuera): no se pierde al editar. */
fun conHoraActual(horas: List<String>, actual: String?): List<String> {
    val a = actual?.take(5) ?: return horas
    if (minutos(a) < 0 || a in horas) return horas
    return (horas + a).sorted()
}
