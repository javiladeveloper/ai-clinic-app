package pe.saniape.app.data.staff

import kotlinx.serialization.Serializable

// 📈 «LO QUE TRAJO SANI» EN LA APP (gemela de app/(app)/mensajes/resultados en la
// web, 25/12/2026). Las citas que agendó Sani en el mes, cita por cita, con lo que
// se cobró por cada una: el cobro de la cita en caja más los pagos del tratamiento
// que nació de ella. Lo arma el servidor (GET /api/staff/mensajes/resultados?detalle=1,
// lib/sani-resultados.ts): la app solo filtra, muestra y exporta (Excel y PDF).

/** Una cita que agendó Sani. `cobrado` null = quien mira no tiene pagos/finanzas. */
@Serializable
data class FilaSaniCita(
    val citaId: String = "",
    /** Día en que Sani la agendó (YYYY-MM-DD, hora de la clínica). */
    val agendada: String = "",
    val fecha: String = "",
    val hora: String = "",
    val paciente: String = "",
    val servicio: String = "",
    val profesional: String = "",
    /** Atendida | Por atender | Cancelada | No vino | Sin cerrar */
    val estado: String = "",
    val cobrado: Double? = null,
)

/** Los filtros de la hoja, los mismos de la web. */
enum class FiltroSani(val texto: String) {
    TODAS("Todas"), ATENDIDAS("Atendidas"), POR_ATENDER("Por atender"), PERDIDAS("Canceladas o no vinieron"),
}

fun filtrarSani(filas: List<FilaSaniCita>, filtro: FiltroSani): List<FilaSaniCita> = when (filtro) {
    FiltroSani.TODAS -> filas
    FiltroSani.ATENDIDAS -> filas.filter { it.estado == "Atendida" }
    FiltroSani.POR_ATENDER -> filas.filter { it.estado == "Por atender" }
    FiltroSani.PERDIDAS -> filas.filter { it.estado == "Cancelada" || it.estado == "No vino" }
}

/** Suma de lo cobrado de las filas, redondeada a céntimos. */
fun totalCobradoSani(filas: List<FilaSaniCita>): Double =
    kotlin.math.round(filas.sumOf { it.cobrado ?: 0.0 } * 100) / 100

/** "2026-11" → "2026-12" (el siguiente de mesAnteriorSani). */
fun mesSiguienteSani(mes: String): String {
    val a = mes.take(4).toIntOrNull() ?: return mes
    val m = mes.drop(5).take(2).toIntOrNull() ?: return mes
    return if (m == 12) "${a + 1}-01" else "$a-${(m + 1).toString().padStart(2, '0')}"
}

private val MESES_CORTOS_SANI = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "set", "oct", "nov", "dic")

/** "2026-12-05" → "5 dic". */
fun diaCortoSani(iso: String): String {
    val m = iso.drop(5).take(2).toIntOrNull() ?: return iso
    val d = iso.drop(8).take(2).toIntOrNull() ?: return iso
    return "$d ${MESES_CORTOS_SANI.getOrElse(m - 1) { "" }}"
}

private fun montoPlano(n: Double): String = textoMonto(n)

/** El Excel (CSV) del detalle: las mismas columnas que el Excel de la web. Sin permiso de dinero, sin «Cobrado». */
fun csvResultadosSani(filas: List<FilaSaniCita>, conDinero: Boolean): String {
    val cab = listOf("Agendada el", "Fecha de la cita", "Hora", "Paciente", "Servicio", "Profesional", "Estado") +
        (if (conDinero) listOf("Cobrado (S/)") else emptyList())
    val cuerpo = filas.map { f ->
        listOf(f.agendada, f.fecha, f.hora, f.paciente, f.servicio, f.profesional, f.estado) +
            (if (conDinero) listOf(montoPlano(f.cobrado ?: 0.0)) else emptyList())
    }
    val total = if (conDinero && filas.isNotEmpty()) listOf(List(7) { if (it == 0) "TOTAL" else "" } + montoPlano(totalCobradoSani(filas))) else emptyList()
    return csvDe(listOf(cab) + cuerpo + total)
}

private fun escSani(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** La hoja para imprimir / guardar en PDF (la misma tabla que el Excel). Todo lo de la base se escapa. */
fun htmlResultadosSani(filas: List<FilaSaniCita>, conDinero: Boolean, titulo: String, subtitulo: String): String = buildString {
    append("<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
    append("<title>${escSani(titulo)}</title><style>body{font-family:sans-serif;margin:24px;color:#1e2d5e}h1{font-size:18px;margin:0}")
    append("p{color:#6b7280;font-size:12px;margin:4px 0 12px}table{border-collapse:collapse;width:100%;font-size:11px}")
    append("th,td{border:1px solid #dde1f0;padding:5px 6px;text-align:left}td.n,th.n{text-align:right}")
    append("thead th{background:#eef0f9}tr.t td{font-weight:bold;background:#f7f8fc}@page{size:A4 landscape;margin:10mm}</style></head><body>")
    append("<h1>${escSani(titulo)}</h1><p>${escSani(subtitulo)}</p><table><thead><tr>")
    listOf("Agendada el", "Cita", "Paciente", "Servicio", "Profesional", "Estado").forEach { append("<th>$it</th>") }
    if (conDinero) append("<th class='n'>Cobrado</th>")
    append("</tr></thead><tbody>")
    filas.forEach { f ->
        append("<tr><td>${escSani(diaCortoSani(f.agendada))}</td><td>${escSani(diaCortoSani(f.fecha))} ${escSani(f.hora)}</td>")
        append("<td>${escSani(f.paciente)}</td><td>${escSani(f.servicio)}</td><td>${escSani(f.profesional)}</td><td>${escSani(f.estado)}</td>")
        if (conDinero) append("<td class='n'>S/ ${montoPlano(f.cobrado ?: 0.0)}</td>")
        append("</tr>")
    }
    if (conDinero && filas.isNotEmpty()) append("<tr class='t'><td colspan='6'>Total</td><td class='n'>S/ ${montoPlano(totalCobradoSani(filas))}</td></tr>")
    append("</tbody></table></body></html>")
}
