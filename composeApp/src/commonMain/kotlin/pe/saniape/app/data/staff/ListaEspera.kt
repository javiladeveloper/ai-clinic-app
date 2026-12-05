package pe.saniape.app.data.staff

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.horaEnFormato

// ─────────────────────────────────────────────────────────────────────────────
// LISTA DE ESPERA (04/12/2026) — gemelo de lib/lista-espera.ts y
// components/citas/ListaEspera.tsx. Recepción anota a quien quiere un horario
// que hoy no hay; cuando se cancela una cita que le sirve, la Agenda dice «Se
// liberó jue 10 dic · 10:00» con 💬 WhatsApp prearmado y 📅 Agendar prellenado.
// SIN auto-reserva: decide recepción. Tabla `lista_espera` (RLS por clínica).
// ─────────────────────────────────────────────────────────────────────────────

val DIAS_ESPERA = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

data class EntradaEspera(
    val id: String,
    val pacienteId: String,
    val terapeutaId: String? = null,
    val procedimientoId: String? = null,
    val sedeId: String? = null,
    /** 'Lun'…'Dom'; vacío = cualquier día. */
    val dias: List<String> = emptyList(),
    /** 'HH:MM[:SS]'; null = cualquier hora. */
    val desde: String? = null,
    val hasta: String? = null,
    val estado: String = "Esperando",
    val nota: String? = null,
    val createdAt: String? = null,
    val pacienteNombre: String? = null,
    val telefono: String? = null,
)

/** Una cita (cancelada = hueco; activa = lo que ya ocupa ese horario). */
data class CitaHueco(
    val id: String,
    val fecha: String,
    val hora: String? = null,
    val terapeutaId: String? = null,
    val procedimientoId: String? = null,
    val sedeId: String? = null,
    val pacienteId: String? = null,
    val estado: String? = null,
)

data class HuecoLiberado(val hueco: CitaHueco, val enEspera: List<EntradaEspera>)

/** Lo que muestra el panel de la agenda. */
data class DatosListaEspera(
    val lista: List<EntradaEspera>,
    val canceladas: List<CitaHueco>,
    val activas: List<CitaHueco>,
)

object ReglasListaEspera {
    private fun hhmm(h: String?): String = h?.take(5) ?: ""

    /** ¿Este hueco le sirve a quien espera? Lo que dejó vacío, le da igual. */
    fun coincide(e: EntradaEspera, h: CitaHueco): Boolean {
        if (e.estado != "Esperando") return false
        if (h.pacienteId != null && e.pacienteId == h.pacienteId) return false // su propia cita
        if (e.terapeutaId != null && e.terapeutaId != h.terapeutaId) return false
        if (e.procedimientoId != null && e.procedimientoId != h.procedimientoId) return false
        if (e.sedeId != null && h.sedeId != null && e.sedeId != h.sedeId) return false
        if (e.dias.isNotEmpty() && diaCorto(h.fecha) !in e.dias) return false
        val hora = hhmm(h.hora)
        if (hora.isNotEmpty()) {
            if (e.desde != null && hora < hhmm(e.desde)) return false
            if (e.hasta != null && hora >= hhmm(e.hasta)) return false
        }
        return true
    }

    private val ESTADOS_LIBRES = setOf("Cancelada", "Eliminada")

    /**
     * Los huecos que dejó una cancelación y siguen libres, con quiénes esperan uno así:
     * solo de ahora en adelante, libre = sin cita activa del mismo profesional a esa
     * fecha y hora, un horario cancelado dos veces cuenta una vez, y sin nadie que
     * espere uno así no se muestra. Gemelo de `huecosLiberados`.
     */
    fun huecosLiberados(
        canceladas: List<CitaHueco>, activas: List<CitaHueco>, esperando: List<EntradaEspera>,
        hoy: String, horaAhora: String,
    ): List<HuecoLiberado> {
        fun clave(c: CitaHueco) = "${c.terapeutaId ?: ""}|${c.fecha}|${hhmm(c.hora)}"
        val ocupados = activas.filter { (it.estado ?: "") !in ESTADOS_LIBRES }.map(::clave).toSet()
        val vistos = mutableSetOf<String>()
        val out = mutableListOf<HuecoLiberado>()
        for (h in canceladas.sortedBy { "${it.fecha} ${hhmm(it.hora)}" }) {
            if (h.fecha < hoy || (h.fecha == hoy && hhmm(h.hora) <= horaAhora)) continue
            val k = clave(h)
            if (k in ocupados || k in vistos) continue
            vistos += k
            val enEspera = esperando.filter { coincide(it, h) }.sortedBy { it.createdAt ?: "" }
            if (enEspera.isNotEmpty()) out += HuecoLiberado(h, enEspera)
        }
        return out
    }

    /** «jue 10 dic · 10:00 a. m.» */
    fun cuandoHueco(h: CitaHueco): String {
        val hora = hhmm(h.hora)
        return fechaCortaRol(h.fecha) + if (hora.isNotEmpty()) " · ${horaEnFormato(hora)}" else ""
    }

    /** El WhatsApp prearmado para quien espera (lo manda recepción). */
    fun mensajeWhatsApp(paciente: String, h: CitaHueco, profesional: String?, clinica: String): String {
        val nombre = paciente.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        return "Hola${if (nombre.isNotEmpty()) " $nombre" else ""}, te escribimos de $clinica. Se liberó un horario el ${cuandoHueco(h)}" +
            "${if (profesional != null) " con $profesional" else ""}. ¿Te lo reservamos?"
    }

    /** Qué le sirve, en una línea: «Dra. Ruiz · Masaje · Lun, Mié · 8:00 a. m.–12:00 p. m.». */
    fun textoPreferencia(e: EntradaEspera, profesional: String?, servicio: String?): String {
        val dias = if (e.dias.isNotEmpty()) DIAS_ESPERA.filter { it in e.dias }.joinToString(", ") else "cualquier día"
        val franja = when {
            e.desde != null && e.hasta != null -> "${horaEnFormato(hhmm(e.desde))}–${horaEnFormato(hhmm(e.hasta))}"
            e.desde != null -> "desde ${horaEnFormato(hhmm(e.desde))}"
            e.hasta != null -> "hasta ${horaEnFormato(hhmm(e.hasta))}"
            else -> "cualquier hora"
        }
        return listOfNotNull(profesional ?: "cualquier profesional", servicio, dias, franja).joinToString(" · ")
    }

    /** null = todo bien. */
    fun validar(pacienteId: String?, dias: List<String>, desde: String?, hasta: String?): String? = when {
        pacienteId.isNullOrBlank() -> "Elige al paciente."
        dias.any { it !in DIAS_ESPERA } -> "Día no válido."
        desde != null && hasta != null && hhmm(hasta) <= hhmm(desde) -> "La hora «hasta» tiene que ser después de «desde»."
        else -> null
    }

    /** El título del aviso de la agenda. */
    fun titulo(huecos: Int, enEspera: Int): String = when {
        huecos > 0 -> "Se ${if (huecos == 1) "liberó 1 horario" else "liberaron $huecos horarios"} · $enEspera en espera"
        enEspera > 0 -> "Lista de espera · $enEspera"
        else -> "Lista de espera"
    }
}

object ListaEsperaRepo {
    private const val COLS = "id, paciente_id, terapeuta_id, procedimiento_id, sede_id, dias, desde, hasta, estado, nota, created_at, paciente:pacientes(nombre, telefono)"
    private const val DIAS_VENTANA = 30

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

    internal fun entrada(o: JsonObject): EntradaEspera? {
        val id = o.s("id") ?: return null
        val pac = o["paciente"] as? JsonObject
        return EntradaEspera(
            id = id, pacienteId = o.s("paciente_id") ?: return null,
            terapeutaId = o.s("terapeuta_id"), procedimientoId = o.s("procedimiento_id"), sedeId = o.s("sede_id"),
            dias = (o["dias"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
            desde = o.s("desde"), hasta = o.s("hasta"), estado = o.s("estado") ?: "Esperando",
            nota = o.s("nota"), createdAt = o.s("created_at"),
            pacienteNombre = pac?.s("nombre"), telefono = pac?.s("telefono"),
        )
    }

    private fun hueco(o: JsonObject): CitaHueco? = CitaHueco(
        id = o.s("id") ?: return null, fecha = o.s("fecha") ?: return null, hora = o.s("hora"),
        terapeutaId = o.s("terapeuta_id"), procedimientoId = o.s("procedimiento_id"), sedeId = o.s("sede_id"),
        pacienteId = o.s("paciente_id"), estado = o.s("estado"),
    )

    /** null = la base aún no tiene la tabla (o sin red): el panel no se muestra. */
    suspend fun cargar(hoy: String): DatosListaEspera? = try {
        val db = Supabase.client.postgrest
        val lista = db["lista_espera"].select(Columns.raw(COLS)) {
            filter { eq("estado", "Esperando") }
            order("created_at", Order.ASCENDING)
            limit(300)
        }.decodeList<JsonObject>().mapNotNull(::entrada)
        if (lista.isEmpty()) DatosListaEspera(lista, emptyList(), emptyList())
        else {
            // Huecos: cancelaciones de aquí a 30 días; y lo que ya ocupa esos horarios.
            val cans = db["citas"].select(Columns.raw("id, fecha, hora, terapeuta_id, procedimiento_id, sede_id, paciente_id, estado")) {
                filter { eq("estado", "Cancelada"); gte("fecha", hoy); lte("fecha", sumarDiasIso(hoy, DIAS_VENTANA)) }
                limit(300)
            }.decodeList<JsonObject>().mapNotNull(::hueco)
            val fechas = cans.map { it.fecha }.distinct()
            val act = if (fechas.isEmpty()) emptyList() else db["citas"].select(Columns.raw("id, fecha, hora, terapeuta_id, estado")) {
                filter { isIn("fecha", fechas); filterNot("estado", io.github.jan.supabase.postgrest.query.filter.FilterOperator.IN, "(Cancelada,Eliminada)") }
                limit(2000)
            }.decodeList<JsonObject>().mapNotNull(::hueco)
            DatosListaEspera(lista, cans, act)
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun cambiarEstado(id: String, estado: String): Boolean = try {
        Supabase.client.postgrest["lista_espera"].update({ set("estado", estado) }) { filter { eq("id", id) } }
        true
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun quitar(id: String): Boolean = cambiarEstado(id, "Retirado")

    /** Al guardar la cita agendada desde la lista. */
    suspend fun marcarAgendado(id: String): Boolean = cambiarEstado(id, "Agendado")

    /** Sin clinica_id: el DEFAULT es get_clinica_id() (forzarlo rompe la RLS). */
    suspend fun anotar(
        pacienteId: String, terapeutaId: String?, procedimientoId: String?,
        dias: List<String>, desde: String?, hasta: String?, nota: String?,
    ): Boolean = try {
        Supabase.client.postgrest["lista_espera"].insert(buildJsonObject {
            put("paciente_id", pacienteId)
            put("terapeuta_id", terapeutaId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("procedimiento_id", procedimientoId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("dias", JsonArray(dias.map { JsonPrimitive(it) }))
            put("desde", desde?.let { JsonPrimitive(it) } ?: JsonNull)
            put("hasta", hasta?.let { JsonPrimitive(it) } ?: JsonNull)
            put("nota", nota?.trim()?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it.take(200)) } ?: JsonNull)
        })
        true
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
