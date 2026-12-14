package pe.saniape.app.data.staff

import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase

/*
 * PASAR EL COBRO DE UNA CITA A UN TRATAMIENTO (14/12/2026) — gemelo de
 * lib/cobro-a-tratamiento.ts de la web.
 *
 * Recepción cobra la consulta/evaluación como «pago normal» porque no sabe si
 * el paciente se va a tratar. Si sale y SÍ se trata, lo pagado pasa a ser abono
 * del tratamiento que elija recepción. La regla vive en la base
 * (pasar_cobro_cita_a_tratamiento) detrás de POST /api/staff/cita/cobro-a-tratamiento:
 * la caja no se toca, sin ingreso ni comisión nuevos, hasta lo que se debe.
 */

/** Un tratamiento que puede recibir el cobro. */
data class TratamientoParaCobro(
    val id: String,
    val estado: String?,
    val citaOrigenId: String?,
    val createdAt: String?,
    val nombre: String?,
)

private fun vivo(estado: String?) = estado != "Cancelado" && estado != "Eliminado"

/**
 * Los tratamientos que se ofrecen, en orden: primero el que nació de la cita
 * (o, si no, el activo más reciente: la regla de «Cobrar y abonar»), después los
 * demás vivos del paciente, del más reciente al más antiguo.
 */
fun tratamientosParaCobro(lista: List<TratamientoParaCobro>, citaId: String): List<TratamientoParaCobro> {
    val vivos = lista.filter { vivo(it.estado) }
    val recientes = vivos.sortedByDescending { it.createdAt.orEmpty() }
    val porDefecto = recientes.firstOrNull { it.citaOrigenId == citaId } ?: recientes.firstOrNull { it.estado == "Activo" }
    return listOfNotNull(porDefecto) + recientes.filter { it.id != porDefecto?.id }
}

/**
 * Lo cobrado como «pago normal» en la cita, o null si no hay nada que ofrecer:
 * sesión (se paga en su tratamiento), sin cobrar o a medias, sin costo o cancelada.
 */
fun cobroDeLaCitaParaPlan(tipo: String?, estado: String?, costo: Double?, pagadaAt: String?): Double? {
    if (tipo == "Sesión" || estado == "Cancelada" || pagadaAt == null) return null
    val c = costo ?: 0.0
    return if (c > 0.005) c else null
}

/** Respuestas que significan «no había nada que pasar»: al crear el plan no se avisan. */
val CODIGOS_COBRO_YA_RESUELTO = setOf("SIN_COBRO_EN_CAJA", "YA_APLICADO")

/** Lo que ve recepción al terminar. */
fun mensajeCobroPasado(aplicado: Double, restante: Double, moneda: String, repetido: Boolean, nombre: String?): String {
    val destino = nombre?.let { "«$it»" } ?: "el tratamiento"
    if (repetido) return "Este cobro ya estaba abonado a $destino."
    val base = "${textoMonto(aplicado, moneda)} abonados a $destino"
    return if (restante > 0.005) "$base. Sobran ${textoMonto(restante, moneda)}: quedan como saldo a favor del paciente." else "$base."
}

/** El rechazo del servidor, legible (status 0 = sin red). */
fun mensajeErrorCobroATratamiento(status: Int, error: String?): String = when {
    status == 0 -> "Sin conexión: no se pudo pasar el cobro. Con señal, vuelve a intentarlo."
    status == 401 -> "Tu sesión expiró. Vuelve a entrar."
    !error.isNullOrBlank() -> error
    else -> "No se pudo pasar el cobro al tratamiento."
}

private fun textoMonto(n: Double, moneda: String): String = formatearDinero(n, moneda, 2)

/** Resultado de pasar el cobro: el texto para el aviso, y si salió bien. */
data class ResultadoCobroATratamiento(val ok: Boolean, val mensaje: String, val codigo: String? = null, val repetido: Boolean = false)

object CobroATratamientoRepo {
    private fun JsonObject.txt(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it != "null" }

    /** Los tratamientos vivos del paciente, ya en el orden en que se ofrecen. */
    suspend fun tratamientos(pacienteId: String, citaId: String): List<TratamientoParaCobro>? = runCatching {
        val filas = Supabase.client.postgrest["tratamientos"]
            .select(Columns.raw("id, estado, cita_origen_id, created_at, procedimiento:procedimientos(nombre)")) {
                filter {
                    eq("paciente_id", pacienteId)
                    neq("estado", "Eliminado")
                    neq("estado", "Cancelado")
                }
            }
            .decodeList<JsonObject>()
        val lista = filas.mapNotNull { o ->
            val proc = (o["procedimiento"] as? JsonObject) ?: ((o["procedimiento"] as? JsonArray)?.firstOrNull() as? JsonObject)
            TratamientoParaCobro(
                id = o.txt("id") ?: return@mapNotNull null,
                estado = o.txt("estado"),
                citaOrigenId = o.txt("cita_origen_id"),
                createdAt = o.txt("created_at"),
                nombre = proc?.txt("nombre"),
            )
        }
        tratamientosParaCobro(lista, citaId)
    }.getOrElse {
        if (it is kotlin.coroutines.cancellation.CancellationException) throw it
        null
    }

    /**
     * POST /api/staff/cita/cobro-a-tratamiento. DIRECTO, sin cola offline: es
     * dinero y quien lo hace tiene que ver el resultado (el servidor es
     * idempotente: un reintento devuelve lo hecho).
     */
    suspend fun pasar(citaId: String, tratamientoId: String, nombre: String?, moneda: String): ResultadoCobroATratamiento {
        val cuerpo = buildJsonObject { put("citaId", citaId); put("tratamientoId", tratamientoId) }
        val (res, rechazo, json) = runCatching {
            pe.saniape.app.data.offline.Sincronizador.enviarAhoraCompleto(
                "/api/staff/cita/cobro-a-tratamiento", cuerpo, pe.saniape.app.data.offline.nuevaIdemKey(),
            )
        }.getOrElse {
            if (it is kotlin.coroutines.cancellation.CancellationException) throw it
            Triple(pe.saniape.app.data.offline.ResultadoEnvio.SIN_RED, null, null)
        }
        return when (res) {
            pe.saniape.app.data.offline.ResultadoEnvio.OK -> {
                val num = { k: String -> (json?.get(k) as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
                val repetido = (json?.get("repetido") as? JsonPrimitive)?.contentOrNull == "true"
                val monedaResp = json?.txt("moneda") ?: moneda
                ResultadoCobroATratamiento(true, mensajeCobroPasado(num("aplicado"), num("restante"), monedaResp, repetido, nombre), repetido = repetido)
            }
            pe.saniape.app.data.offline.ResultadoEnvio.SIN_RED -> ResultadoCobroATratamiento(false, mensajeErrorCobroATratamiento(0, null))
            pe.saniape.app.data.offline.ResultadoEnvio.RECHAZADO ->
                ResultadoCobroATratamiento(false, mensajeErrorCobroATratamiento(rechazo?.status ?: 0, rechazo?.error), rechazo?.codigo)
        }
    }
}
