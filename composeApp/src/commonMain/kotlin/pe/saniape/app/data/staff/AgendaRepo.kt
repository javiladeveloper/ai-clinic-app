package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient
import pe.saniape.app.data.offline.CacheLectura
import pe.saniape.app.data.offline.enviarOEncolar
import pe.saniape.app.data.offline.enviarOEncolarDetalle

/** Una cita del staff (lista de agenda), con joins de paciente/terapeuta/tratamiento. */
data class CitaStaff(
    val id: String,
    val fecha: String,
    val hora: String,
    val estado: String,
    val tipo: String?,
    val costo: Double?,
    val duracion: Int?,
    val origen: String?,
    val confirmadaPorPaciente: Boolean,
    /** Quién la creó (perfiles.id): con él se sabe si la agendó un teleoperador (24/11/2026). */
    val agendadaPor: String? = null,
    val numeroSesion: Int?,
    val terapeutaId: String?,
    val terapeutaNombre: String?,
    val pacienteId: String?,
    val pacienteNombre: String?,
    val pacienteTelefono: String?,
    val tratamientoId: String?,
    val procedimiento: String?,
    val especialidadId: String?,  // para filtrar por especialidad
    /** La del servicio del tratamiento: respaldo cuando la cita no trae la suya (`citaEsDental`). */
    val especialidadServicioId: String? = null,
    val notaRecepcion: String?,   // recordatorio del tratamiento vinculado (📌)
    /**
     * Cuándo se cobró la cita (Consulta/Evaluación con costo). null = sin cobrar.
     * El método no vive en la cita (está en el movimiento de caja que generó el cobro).
     */
    val pagadaAt: String? = null,
    /** Adelanto ya cobrado de una Consulta/Evaluación (20/11/2026). Saldo = costo − abonado. */
    val abonado: Double = 0.0,
    /** "Menor" / "Con apoderado" / null (de fecha_nacimiento, edad y requiere_apoderado). */
    val pacienteBadgeApoderado: String? = null,
    /** El servicio del tratamiento (p. ej. para saber si es una evaluación psicológica). */
    val procedimientoId: String? = null,
    /** Multisede/multipaís: la sede de la cita (su moneda en "todas las sedes"). null = la principal. */
    val sedeId: String? = null,
    /** Enlace público /cita/<token> para que el paciente confirme (WhatsApp prearmado). */
    val confirmacionToken: String? = null,
    /** created_at (UTC): si se agendó hoy, el WhatsApp prearmado confirma en vez de recordar. */
    val creadaAt: String? = null,
    /** La sesión vinculada (citas.sesion_id): la receta de la sesión también es de la cita. */
    val sesionId: String? = null,
    /**
     * Cita virtual (2026-10-16): 'presencial' | 'virtual' | null (= presencial,
     * todas las de antes). Un backend sin las columnas → null: la cita se ve igual.
     */
    val modalidad: String? = null,
    /** El enlace de la videollamada (https validado por la base). */
    val enlaceVirtual: String? = null,
    /** 'meet_auto' | 'manual' | 'servicio' | null: quién puso el enlace. */
    val enlaceOrigen: String? = null,
    /**
     * El tratamiento de la sesión (estado, modalidad, avance): decide «＋ Ampliar» /
     * «✓ Dar de alta» y el 💰 del paquete en la sesión ya atendida
     * ([accionesSesionTerminada], [paqueteCobrableEnAgenda]). null = no vino.
     */
    val tratamientoEstado: String? = null,
    val tratamientoModalidad: String? = null,
    val tratamientoTotalSesiones: Int? = null,
    val tratamientoCompletadas: Int? = null,
    /** "Activo" / "Inactivo" (ficha dada de baja: no admite cambios). */
    val pacienteEstado: String? = null,
    /** Observaciones de la cita (`citas.notas`): de aquí sale el motivo ([motivoDeNotasCita]). */
    val notas: String? = null,
    /** Sala de espera de todas las clínicas (09/11/2026): «🔔 Llegó». null = no llegó (o base sin la migración). */
    val llegadaAt: String? = null,
    /** «▶ Pasar»: entró a consulta. */
    val consultaAt: String? = null,
) {
    val esVirtual: Boolean get() = esCitaVirtual(modalidad)

    /** El tratamiento de la cita para [accionesSesionTerminada] (null sin tratamiento). */
    val tratamientoParaTerminar: TratamientoParaTerminar?
        get() = tratamientoId?.let { TratamientoParaTerminar(tratamientoEstado, tratamientoTotalSesiones, tratamientoCompletadas) }
}

/**
 * Lee la agenda (citas) directo de Supabase con la RLS de staff. Las acciones de
 * escritura (completar/revertir/cancelar) van por endpoints (misma lógica que la web).
 * Confirmar es una escritura simple → directa a Supabase; reprogramar va por endpoint.
 */
object AgendaRepo {

    private val json = Json { ignoreUnknownKeys = true }
    private val http = crearHttpClient()
    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    private fun JsonObject.str(k: String): String? =
        (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
    private fun JsonObject.dbl(k: String): Double? =
        (this[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
    private fun JsonObject.nested(k: String): JsonObject? = this[k] as? JsonObject

    /** Citas de un día (yyyy-MM-dd). Si miTerapeutaId != null, solo las suyas (scope). */
    suspend fun citasDelDia(fecha: String, miTerapeutaId: String?): List<CitaStaff> {
        // Con respaldo local: el día que ya se vio se vuelve a ver sin señal
        // (la clave lleva el scope para no mezclar "mis citas" con "todas").
        // Multisede: solo las citas de la sede activa (la principal incluye las sin
        // sede). Sin multisede o en "todas las sedes", filtro null = como siempre.
        val sede = SedeActiva.filtro
        val clave = CacheLectura.claveAgenda(fecha) + (miTerapeutaId?.let { ":$it" } ?: "") + (sede?.clave ?: "")
        val filas = filasConRespaldo(clave) {
            conColumnasVirtuales { cols ->
            Supabase.client.postgrest["citas"]
                .select(Columns.raw(cols)) {
                    filter {
                        eq("fecha", fecha)
                        if (miTerapeutaId != null) eq("terapeuta_id", miTerapeutaId)
                        filtroSede(sede)
                    }
                    order("hora", Order.ASCENDING)
                }
                .decodeList<JsonObject>()
            }
        }
        return filas.map { mapearCita(it) }
    }

    /**
     * Citas paginadas (vista lista, sin filtrar por un día concreto). Igual que la web:
     * si [verHistorial] es false solo trae las de hoy en adelante; si es true, todas.
     * Ordena por fecha+hora. [pagina] de tamaño 10. [miTerapeutaId] acota el scope.
     */
    suspend fun citasPaginadas(
        verHistorial: Boolean, pagina: Int, miTerapeutaId: String?, hoy: String,
    ): List<CitaStaff> {
        val desde = pagina * PAGE_SIZE
        val filas = conColumnasVirtuales { cols -> Supabase.client.postgrest["citas"]
            .select(Columns.raw(cols)) {
                filter {
                    if (!verHistorial) gte("fecha", hoy)
                    if (miTerapeutaId != null) eq("terapeuta_id", miTerapeutaId)
                    filtroSede(SedeActiva.filtro)
                }
                // La hora sigue a la fecha: en el HISTORIAL lo más reciente va
                // arriba (fecha y hora descendentes), y en "próximas" lo que
                // toca antes (ambas ascendentes). Mezclarlas — como estaba —
                // dejaba los días del más nuevo al más viejo pero las horas de
                // cada día al revés: dentro del 3 de septiembre salía 8:00,
                // 10:00, 11:00 cuando lo último atendido fue lo de las 11:00.
                val orden = if (verHistorial) Order.DESCENDING else Order.ASCENDING
                order("fecha", orden)
                order("hora", orden)
                range(desde.toLong(), (desde + PAGE_SIZE - 1).toLong())
            }
            .decodeList<JsonObject>() }
        return filas.map { mapearCita(it) }
    }

    const val PAGE_SIZE = 10

    /**
     * Una cita por id (la que se tocó en un aviso o en el Inicio y no vino en la
     * lista del día). null = no existe o la RLS no la deja ver. Sin red, lanza:
     * quien llama distingue «no está» de «no se pudo leer».
     */
    suspend fun citaPorId(citaId: String): CitaStaff? {
        val filas = conColumnasVirtuales { cols ->
            Supabase.client.postgrest["citas"]
                .select(Columns.raw(cols)) { filter { eq("id", citaId) } }
                .decodeList<JsonObject>()
        }
        return filas.firstOrNull()?.let { mapearCita(it) }
    }

    /** Profesionales del equipo de una cita (`cita_equipo`). Vacío si falla o no hay. */
    suspend fun equipoDeCita(citaId: String): List<String> = try {
        Supabase.client.postgrest["cita_equipo"].select(Columns.list("terapeuta_id")) {
            filter { eq("cita_id", citaId) }
        }.decodeList<JsonObject>().mapNotNull { it.str("terapeuta_id") }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (_: Exception) { emptyList() }

    /** Tamaño pedido por tanda (PostgREST puede devolver menos si su max_rows es menor). */
    private const val TANDA_MES = 1000
    /** Tope de filas de un mes: pasarlo se AVISA (conteo parcial), no se corta en silencio. */
    const val TOPE_FILAS_MES = 20_000

    /**
     * Citas del MES para el calendario, en filas LIVIANAS (fecha, estado, tipo,
     * profesional, especialidad): nada de paciente/terapeuta/tratamiento. Con el
     * mismo alcance de servidor que la agenda: "mi agenda" y sede activa. Los
     * filtros de pantalla (estado/tipo/profesional/especialidad) se aplican en el
     * teléfono sobre estas filas, así cambiar un filtro no vuelve a consultar.
     * [conServicio] trae la especialidad del servicio (un join 1-a-1 por FK, solo
     * cuando el filtro de especialidad está puesto). Pagina hasta una tanda vacía.
     */
    suspend fun filasDelMes(mes: MesAgenda, miTerapeutaId: String?, conServicio: Boolean): MesLeido {
        val sede = SedeActiva.filtro
        val cols = "fecha, estado, tipo, terapeuta_id, especialidad_id" +
            if (conServicio) ", tratamiento:tratamientos!citas_tratamiento_id_fkey(procedimiento:procedimientos(especialidad_id))" else ""
        val r = paginarHastaVacia(TANDA_MES, TOPE_FILAS_MES) { desde, hasta ->
            Supabase.client.postgrest["citas"]
                .select(Columns.raw(cols)) {
                    filter {
                        gte("fecha", mes.desdeIso)
                        lte("fecha", mes.hastaIso)
                        if (miTerapeutaId != null) eq("terapeuta_id", miTerapeutaId)
                        filtroSede(sede)
                    }
                    order("fecha", Order.ASCENDING)
                    order("id", Order.ASCENDING)
                    range(desde, hasta)
                }
                .decodeList<JsonObject>()
                .map { filaCitaMesDeJson(it) }
        }
        if (r.llegoAlTope) TopeConsulta.avisar("app:agenda/calendario-mes", "citas del mes ${mes.clave}", TOPE_FILAS_MES)
        return MesLeido(r.filas, r.llegoAlTope)
    }

    /** Columnas comunes de una cita (con joins). Una sola fuente. */
    const val SELECT_CITA =
        "id, fecha, hora, estado, tipo, costo, pagada_at, abonado, duracion, origen, agendada_por, confirmada_por_paciente, notas, " +
            "terapeuta_id, paciente_id, tratamiento_id, especialidad_id, procedimiento_id, sede_id, sesion_id, confirmacion_token, created_at, " +
            "paciente:pacientes(nombre, telefono, edad, fecha_nacimiento, requiere_apoderado, estado), terapeuta:terapeutas(nombre), " +
            "tratamiento:tratamientos!citas_tratamiento_id_fkey(nota_recepcion, estado, modalidad, total_sesiones, sesiones_completadas, " +
            "procedimiento:procedimientos(id, nombre, especialidad_id), ${TratamientoServicios.SELECT_LINEAS}), " +
            "sesion:sesiones!citas_sesion_id_fkey(numero)"

    /** Columnas de la cita virtual (2026-10-16). Nullable: una cita de antes las trae en null. */
    const val COLUMNAS_VIRTUALES = ", modalidad, enlace_virtual, enlace_origen"

    /** Sala de espera de todas las clínicas (migración 20261209120000). Nullable. */
    const val COLUMNAS_SALA = ", llegada_at, consulta_at"

    /**
     * ¿La base tiene las columnas de citas virtuales / de la sala? Se asume que sí;
     * si un select falla por ellas (base sin la migración: Dev atrasada), se repite
     * sin ellas y no se vuelven a pedir en esta sesión. La agenda nunca se cae por esto.
     */
    private var virtualesEnBase = true
    private var salaEnBase = true

    private fun faltaColumnaVirtual(e: Exception): Boolean {
        val m = e.message.orEmpty()
        return ("modalidad" in m || "enlace_" in m) && ("42703" in m || "does not exist" in m || "column" in m)
    }

    private fun faltaColumnaSala(e: Exception): Boolean {
        val m = e.message.orEmpty()
        return ("llegada_at" in m || "consulta_at" in m) && ("42703" in m || "does not exist" in m || "column" in m)
    }

    /** [traer] con las columnas virtuales y de la sala; sin las que la base no tenga. */
    internal suspend fun <T> conColumnasVirtuales(traer: suspend (String) -> T): T {
        val cols = SELECT_CITA + (if (virtualesEnBase) COLUMNAS_VIRTUALES else "") + (if (salaEnBase) COLUMNAS_SALA else "")
        return try {
            traer(cols)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            when {
                salaEnBase && faltaColumnaSala(e) -> { salaEnBase = false; conColumnasVirtuales(traer) }
                virtualesEnBase && faltaColumnaVirtual(e) -> { virtualesEnBase = false; conColumnasVirtuales(traer) }
                else -> throw e
            }
        }
    }

    fun mapearCita(o: JsonObject): CitaStaff {
            fun s(k: String) = (o[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
            fun obj(k: String) = o[k] as? JsonObject
            return CitaStaff(
                id = s("id") ?: "",
                fecha = s("fecha") ?: "",
                hora = s("hora") ?: "",
                estado = s("estado") ?: "",
                tipo = s("tipo"),
                costo = s("costo")?.toDoubleOrNull(),
                duracion = s("duracion")?.toIntOrNull(),
                origen = s("origen"),
                confirmadaPorPaciente = s("confirmada_por_paciente") == "true",
                agendadaPor = s("agendada_por"),
                numeroSesion = (obj("sesion")?.get("numero") as? JsonPrimitive)?.content?.toIntOrNull(),
                terapeutaId = s("terapeuta_id"),
                terapeutaNombre = (obj("terapeuta")?.get("nombre") as? JsonPrimitive)?.content?.takeIf { it != "null" },
                pacienteId = s("paciente_id"),
                pacienteNombre = (obj("paciente")?.get("nombre") as? JsonPrimitive)?.content?.takeIf { it != "null" },
                pacienteTelefono = (obj("paciente")?.get("telefono") as? JsonPrimitive)?.content?.takeIf { it != "null" },
                tratamientoId = s("tratamiento_id"),
                // Varios servicios en el tratamiento: «OCT + Campimetría» (TratamientoServicios).
                procedimiento = TratamientoServicios.nombre(obj("tratamiento"), (obj("tratamiento")?.get("procedimiento") as? JsonObject)
                    ?.get("nombre")?.let { (it as? JsonPrimitive)?.content?.takeIf { v -> v != "null" } }),
                especialidadId = s("especialidad_id"),
                especialidadServicioId = (obj("tratamiento")?.get("procedimiento") as? JsonObject)
                    ?.get("especialidad_id")?.let { (it as? JsonPrimitive)?.content?.takeIf { v -> v != "null" } },
                notaRecepcion = (obj("tratamiento")?.get("nota_recepcion") as? JsonPrimitive)
                    ?.content?.takeIf { it != "null" && it.isNotBlank() },
                pagadaAt = s("pagada_at"),
                abonado = s("abonado")?.toDoubleOrNull() ?: 0.0,
                confirmacionToken = s("confirmacion_token")?.takeIf { it.isNotBlank() },
                creadaAt = s("created_at"),
                // El del tratamiento embebido o, si la RLS no lo dejó ver (quien atiende
                // sin el permiso `pacientes`), el servicio de la propia cita (como /citas web).
                procedimientoId = (obj("tratamiento")?.get("procedimiento") as? JsonObject)
                    ?.get("id")?.let { (it as? JsonPrimitive)?.content?.takeIf { v -> v != "null" && v.isNotBlank() } }
                    ?: s("procedimiento_id")?.takeIf { it.isNotBlank() },
                pacienteBadgeApoderado = obj("paciente")?.let { p ->
                    fun ps(k: String) = (p[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
                    Apoderado.badgeDe(ps("fecha_nacimiento"), ps("edad")?.toIntOrNull(), ps("requiere_apoderado") == "true")
                },
                sedeId = s("sede_id"),
                sesionId = s("sesion_id")?.takeIf { it.isNotBlank() },
                modalidad = s("modalidad")?.takeIf { it.isNotBlank() },
                enlaceVirtual = s("enlace_virtual")?.takeIf { it.isNotBlank() },
                enlaceOrigen = s("enlace_origen")?.takeIf { it.isNotBlank() },
                tratamientoEstado = obj("tratamiento")?.let { t -> (t["estado"] as? JsonPrimitive)?.content?.takeIf { it != "null" } },
                tratamientoModalidad = obj("tratamiento")?.let { t -> (t["modalidad"] as? JsonPrimitive)?.content?.takeIf { it != "null" } },
                tratamientoTotalSesiones = obj("tratamiento")?.let { t -> (t["total_sesiones"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() },
                tratamientoCompletadas = obj("tratamiento")?.let { t -> (t["sesiones_completadas"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() },
                pacienteEstado = (obj("paciente")?.get("estado") as? JsonPrimitive)?.content?.takeIf { it != "null" },
                notas = s("notas")?.takeIf { it.isNotBlank() },
                llegadaAt = s("llegada_at")?.takeIf { it.isNotBlank() },
                consultaAt = s("consulta_at")?.takeIf { it.isNotBlank() },
            )
    }

    /**
     * Sala de espera de TODAS las clínicas (09/11/2026): «🔔 Llegó», «▶ Pasar»,
     * «↩ Volver a la sala», «Llegó por error» (POST /api/staff/cita/sala).
     * Idempotente en el servidor: sin señal va a la cola y se reintenta sin
     * duplicar ni repetir el aviso. El rechazo (409 CITA_NO_VIGENTE / CITA_OTRO_DIA /
     * SALA_EN_CONFLICTO / PASAR_SALA_MEDICA, 401/403, 500) vuelve con su texto.
     */
    suspend fun accionSala(citaId: String, accion: AccionSala): pe.saniape.app.data.offline.ResultadoEscritura =
        enviarOEncolarDetalle("cita:sala", "/api/staff/cita/sala", buildJsonObject {
            put("citaId", citaId)
            put("accion", accion.clave)
        })

    /** Confirmar (escritura simple, sin efectos colaterales) → directo a Supabase. */
    suspend fun confirmar(citaId: String): Boolean = try {
        Supabase.client.postgrest["citas"].update({ set("estado", "Confirmada") }) {
            filter { eq("id", citaId) }
        }
        true
    } catch (_: Exception) { false }

    /**
     * Reprogramar (fecha/hora) y/o cambiar el profesional de una cita, VÍA SERVIDOR
     * (`/api/staff/cita/reprogramar`). Antes era un UPDATE directo que movía TODAS
     * las sesiones del tratamiento de esa fecha, no marcaba la sesión como
     * Reprogramada, perdía el motivo, no validaba el cupo y se perdía sin señal.
     * Ahora: la sesión vinculada pasa por la lógica canónica de la web
     * (Reprogramada + motivo + serie + renumerar), el cupo lo valida la base y,
     * sin señal, queda en la cola offline como cualquier otra escritura.
     * [terapeutaId] null = no cambia el profesional.
     */
    suspend fun reprogramar(
        citaId: String, fecha: String, hora: String,
        terapeutaId: String? = null, motivo: String? = null,
    ): pe.saniape.app.data.offline.ResultadoEscritura {
        val cuerpo = buildJsonObject {
            put("citaId", citaId)
            put("fecha", fecha)
            put("hora", hora.take(5))
            if (!terapeutaId.isNullOrBlank()) put("terapeutaId", terapeutaId)
            if (!motivo.isNullOrBlank()) put("motivo", motivo)
        }
        return enviarOEncolarDetalle("cita:reprogramar", "/api/staff/cita/reprogramar", cuerpo)
    }

    /**
     * ⏱ Cambia SOLO cuánto dura la cita (`/api/staff/cita/duracion`, el mismo que
     * la web usa al estirar el bloque en la vista Día). No mueve la hora ni avisa
     * al paciente; el cupo lo valida la base (409 si pisa otra cita).
     */
    suspend fun cambiarDuracion(citaId: String, minutos: Int): pe.saniape.app.data.offline.ResultadoEscritura =
        enviarOEncolarDetalle("cita:duracion", "/api/staff/cita/duracion", buildJsonObject {
            put("citaId", citaId); put("duracion", minutos)
        })

    /**
     * 🏷️ Corregir la especialidad de una consulta/evaluación por atender, VÍA
     * SERVIDOR (`/api/staff/cita/especialidad`, el mismo de la web): valida que la
     * cita siga por atender y que la especialidad esté activa.
     */
    suspend fun cambiarEspecialidad(citaId: String, especialidadId: String): pe.saniape.app.data.offline.ResultadoEscritura {
        val cuerpo = buildJsonObject { put("citaId", citaId); put("especialidadId", especialidadId) }
        return enviarOEncolarDetalle("cita:especialidad", "/api/staff/cita/especialidad", cuerpo)
    }

    // ── Acciones complejas vía endpoints (kardex/comisión/contador) ──
    suspend fun completar(
        citaId: String,
        observaciones: String? = null,
        diagnostico: String? = null,
        derivarEspecialidadId: String? = null,
        /** Odontología (solo citas dentales): ids de hallazgos hechos en esta sesión. null = no tocar. */
        piezas: List<String>? = null,
        /** Odontología: evaluación dental → foto fija del odontograma del día (la web la guarda). */
        congelarOdontograma: Boolean = false,
    ): Boolean = enviarOEncolar("cita:completar", "/api/staff/cita/completar",
        cuerpoCompletar(citaId, observaciones, diagnostico, derivarEspecialidadId, piezas, congelarOdontograma, null, null, null))

    /**
     * Como [completar], pero devuelve el detalle del rechazo (p. ej. SIN_PROFESIONAL,
     * para ofrecer el selector) sin mostrarlo. [terapeutaId] = quién atendió, cuando
     * la cita no tiene profesional (el servidor lo asigna antes de completar).
     */
    suspend fun completarDetalle(
        citaId: String,
        observaciones: String? = null,
        diagnostico: String? = null,
        derivarEspecialidadId: String? = null,
        piezas: List<String>? = null,
        congelarOdontograma: Boolean = false,
        terapeutaId: String? = null,
        /** Fisioterapia (sesión): evolución. null = no se manda. */
        mejorias: String? = null,
        /** Fisioterapia: EVA (al entrar, al salir). null = no es fisio → no se manda nada. */
        eva: Pair<Int?, Int?>? = null,
    ): pe.saniape.app.data.offline.ResultadoEscritura = enviarOEncolarDetalle(
        "cita:completar", "/api/staff/cita/completar",
        cuerpoCompletar(citaId, observaciones, diagnostico, derivarEspecialidadId, piezas, congelarOdontograma, terapeutaId, mejorias, eva),
    )

    /**
     * Cobrar una Consulta/Evaluación (gemelo del "💰" de /citas web), vía
     * `/api/staff/cita/cobrar`. [modo]: "cobrar" (ingreso en caja como cita),
     * "abonar" (entra como pago del tratamiento del paciente) o "gratis" (la cita
     * queda en S/ 0 y saldada). [fecha] (yyyy-MM-dd) = día en que el paciente pagó
     * de verdad (p. ej. hoy, por la evaluación de mañana); null = hoy (Lima), lo pone el servidor.
     * El endpoint es idempotente por cita (ya cobrada → ok sin duplicar), así que
     * encolarlo sin señal es seguro.
     *
     * [pagos] = cobro DIVIDIDO (Efectivo + Yape…): va `pagos` en lugar de
     * `metodo` (ver [cuerpoCobrarCita]). El servidor responde `yaEstaba` si la
     * cita ya estaba cobrada (llega en [ResultadoCobro.yaEstaba]).
     *
     * Ante una respuesta INCIERTA (5xx / timeout de Vercel: el cobro pudo haber
     * entrado) se CONSERVA la clave de idempotencia y el reintento de la MISMA
     * operación (mismo cuerpo) la reusa; se suelta en cuanto hay una respuesta
     * cierta (ok, rechazo de negocio o encolada, que ya la lleva consigo).
     */
    suspend fun cobrarCita(
        citaId: String, metodo: String, modo: String, fecha: String?,
        pagos: List<PartePago>? = null,
        costoAcordado: Double? = null,
        /** Solo un adelanto (ver [cuerpoCobrarCita]). */
        adelanto: Double? = null,
        primerAdelanto: Boolean = false,
        vuelto: VueltoCobro? = null,
    ): ResultadoCobro {
        val cuerpo = cuerpoCobrarCita(citaId, metodo, modo, fecha, pagos, costoAcordado, adelanto, primerAdelanto, vuelto)
        val firma = cuerpo.toString()
        val clave = mutexClavesCobro.withLock { clavesCobroInciertas[firma] }
            ?: pe.saniape.app.data.offline.nuevaIdemKey()
        val r = enviarOEncolarDetalle("cita:cobrar", "/api/staff/cita/cobrar", cuerpo, idemKey = clave)
        mutexClavesCobro.withLock {
            if (rechazoIncierto(r.rechazo)) clavesCobroInciertas[firma] = clave
            else clavesCobroInciertas.remove(firma)
        }
        return ResultadoCobro(r, yaEstaba = yaEstabaDe(r.cuerpo), avisoVuelto = avisoVueltoDe(r.cuerpo))
    }

    /** Claves de cobros con respuesta incierta, por cuerpo exacto (ver [cobrarCita]). */
    private val clavesCobroInciertas = mutableMapOf<String, String>()
    private val mutexClavesCobro = kotlinx.coroutines.sync.Mutex()

    private fun cuerpoCompletar(
        citaId: String, observaciones: String?, diagnostico: String?, derivarEspecialidadId: String?,
        piezas: List<String>?, congelarOdontograma: Boolean, terapeutaId: String?,
        mejorias: String?, eva: Pair<Int?, Int?>?,
    ): JsonObject {
        return buildJsonObject {
            put("citaId", citaId)
            if (observaciones != null) put("observaciones", observaciones)
            if (!diagnostico.isNullOrBlank()) put("diagnostico", diagnostico)
            if (!derivarEspecialidadId.isNullOrBlank()) put("derivarEspecialidadId", derivarEspecialidadId)
            if (piezas != null) put("piezas", kotlinx.serialization.json.JsonArray(piezas.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            if (congelarOdontograma) put("odontograma", true)
            if (!terapeutaId.isNullOrBlank()) put("terapeutaId", terapeutaId)
            if (mejorias != null) put("mejorias", mejorias)
            // Un lado vacío va como "": el servidor toma null como "no tocar".
            if (eva != null) {
                put("dolorInicio", eva.first?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
                put("dolorFin", eva.second?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
            }
        }
    }

    /**
     * ENCOLA un POST de cita (no lo envía directo): queda guardado en el
     * dispositivo aunque no haya señal y el Sincronizador lo manda al volver la
     * conexión, sin duplicar (idempotency_key). Antes, un fallo de red perdía
     * la operación en silencio.
     */
    private suspend fun encolarCita(ruta: String, cuerpo: JsonObject): Boolean =
        enviarOEncolar("cita:$ruta", "/api/staff/cita/$ruta", cuerpo)

    private suspend fun postSimple(ruta: String, citaId: String): Boolean =
        encolarCita(ruta, buildJsonObject { put("citaId", citaId) })

    suspend fun revertir(citaId: String) = postSimple("revertir", citaId)
    suspend fun cancelar(citaId: String) = postSimple("cancelar", citaId)

    /**
     * Especialidades activas de la clínica (selector de derivación y de cita).
     *
     * Trae `flujo_preset` porque cada especialidad puede tener su propio camino
     * (fisioterapia entra por Consulta, odontología por Diagnóstico). NULL —lo
     * normal— significa "usa el de la clínica".
     */
    suspend fun especialidades(): List<EspecialidadRef> {
        val filas = Supabase.client.postgrest["especialidades"]
            .select(Columns.list("id, nombre, rubro, flujo_preset, color, icono, chips_tipos, chips_sintomas")) {
                filter { eq("estado", "Activa") }
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull {
            val id = it.str("id") ?: return@mapNotNull null
            EspecialidadRef(
                id, it.str("nombre") ?: "", it["flujo_preset"] as? JsonObject,
                color = it.str("color"), icono = it.str("icono"),
                chipsTipos = listaTextos(it["chips_tipos"]),
                chipsSintomas = listaTextos(it["chips_sintomas"]),
                rubro = it.str("rubro"),
            )
        }
    }

    private val especialidadesFicha = CacheCorta<List<EspecialidadRef>>()

    /**
     * [especialidades] recordadas unos minutos por clínica: la ficha las pedía en CADA
     * apertura (el flujo de cada tarjeta de tratamiento), y en una tanda de cierres
     * desde la ficha eso es una consulta por paciente. Lo vacío no se recuerda.
     */
    suspend fun especialidadesRecientes(): List<EspecialidadRef> {
        val clinica = StaffContextoRepo.actual?.clinicaId.orEmpty()
        especialidadesFicha.leer(clinica, relojMonotonoMs())?.let { return it }
        return especialidades().also { if (it.isNotEmpty()) especialidadesFicha.guardar(clinica, relojMonotonoMs(), it) }
    }

    /** Un text[] de la base ("chips_tipos") → lista, o null si no hay. */
    private fun listaTextos(e: kotlinx.serialization.json.JsonElement?): List<String>? =
        (e as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is kotlinx.serialization.json.JsonNull }?.content?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.takeIf { it.isNotEmpty() }

    // ── Datos para el formulario de crear cita (lectura directa, RLS de staff) ──

    /**
     * Pacientes activos (no Inactivo) para el selector: los primeros 500 por
     * nombre, con respaldo local (se ve al instante y sin señal). Los que no
     * entran en esos 500 los encuentra [buscarPacientes] en el servidor.
     */
    suspend fun pacientesParaSelector(): List<RefNombre> {
        val conSede = SedeActiva.estado.value.pacientesPorSede
        val filas = filasConRespaldo(CacheLectura.claveCatalogo("pacientes-selector")) {
            Supabase.client.postgrest["pacientes"]
                .select(Columns.list(columnasSelector(conSede))) {
                    filter { neq("estado", "Inactivo") }
                    order("nombre", Order.ASCENDING)
                    limit(500)
                }
                .decodeList<JsonObject>()
        }
        return filas.mapNotNull { refPaciente(it) }
    }

    /**
     * Columnas del selector de pacientes. `sede_id` solo con "pacientes por sede"
     * (la cita se agenda en la sede del paciente); sin la opción, la consulta de siempre.
     */
    private fun columnasSelector(conSede: Boolean): String =
        "id, nombre, dni, estado" + if (conSede) ", sede_id" else ""

    private fun refPaciente(o: JsonObject): RefNombre? {
        val id = o.str("id") ?: return null
        return RefNombre(id, o.str("nombre") ?: "Paciente", o.str("dni"), sedeId = o.str("sede_id"))
    }

    /**
     * Sede de UN paciente (para una cita pre-llenada cuyo paciente no está en la
     * lista del selector). null si no tiene, si la opción está apagada o sin red.
     */
    suspend fun sedeDePaciente(pacienteId: String): String? {
        if (!SedeActiva.estado.value.pacientesPorSede) return null
        return runCatching {
            Supabase.client.postgrest["pacientes"]
                .select(Columns.list("sede_id")) { filter { eq("id", pacienteId) } }
                .decodeList<JsonObject>().firstOrNull()?.str("sede_id")
        }.getOrNull()
    }

    /**
     * Búsqueda de pacientes EN EL SERVIDOR para el selector de la cita: cada
     * palabra en cualquier parte del nombre (AND, como la web) tolerando tildes
     * ([patronRegexSinTildes], operador imatch); una sola palabra también busca
     * en el DNI. Hasta 60 filas livianas (id, nombre, dni): nunca la tabla
     * entera. Quien llama vuelve a filtrar con `coincideBusqueda` (misma regla
     * que la lista). Lanza si no hay red: el selector se queda con lo local.
     */
    suspend fun buscarPacientes(q: String): List<RefNombre> {
        val palabras = palabrasBusqueda(q)
        if (palabras.isEmpty()) return emptyList()
        val filas = Supabase.client.postgrest["pacientes"]
            .select(Columns.list(columnasSelector(SedeActiva.estado.value.pacientesPorSede))) {
                filter {
                    neq("estado", "Inactivo")
                    if (palabras.size == 1) {
                        val w = palabras.first()
                        or {
                            filter("nombre", io.github.jan.supabase.postgrest.query.filter.FilterOperator.IMATCH, patronRegexSinTildes(w))
                            ilike("dni", "%$w%")
                        }
                    } else {
                        palabras.forEach {
                            filter("nombre", io.github.jan.supabase.postgrest.query.filter.FilterOperator.IMATCH, patronRegexSinTildes(it))
                        }
                    }
                }
                order("nombre", Order.ASCENDING)
                limit(60)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { refPaciente(it) }
    }

    /**
     * "✗ No vino": registra la falta sin aviso (cita Cancelada + no_asistio; en una
     * Sesión, su sesión pasa a "No asistió" por la canónica de la web) en vez de
     * cancelar — que en una Sesión BORRABA la sesión. Endpoint aditivo
     * `/api/staff/cita/no-asistio`; con la cola offline como las demás escrituras.
     */
    suspend fun noAsistio(citaId: String, motivo: String?): pe.saniape.app.data.offline.ResultadoEscritura {
        val cuerpo = buildJsonObject {
            put("citaId", citaId)
            if (!motivo.isNullOrBlank()) put("motivo", motivo.trim())
        }
        return enviarOEncolarDetalle("cita:no-asistio", "/api/staff/cita/no-asistio", cuerpo)
    }

    /**
     * La sesión vinculada a una cita (citas.sesion_id) y su número, para cobrarla
     * tras completar (la sesión puede nacer al completar). null si no hay vínculo.
     */
    suspend fun sesionDeCita(citaId: String): Pair<String, Int?>? = runCatching {
        val o = Supabase.client.postgrest["citas"]
            .select(Columns.raw("sesion_id, sesion:sesiones!citas_sesion_id_fkey(numero)")) {
                filter { eq("id", citaId) }; limit(1)
            }
            .decodeList<JsonObject>().firstOrNull() ?: return@runCatching null
        val id = o.str("sesion_id") ?: return@runCatching null
        id to o.nested("sesion")?.str("numero")?.toIntOrNull()
    }.getOrNull()

    /**
     * Lo que el detalle de la cita muestra y la lista no trae (observaciones y, si
     * [clinico], diagnóstico y notas de la sesión). Una consulta liviana por id, al
     * abrir el detalle. null sin red o si falla (el detalle se ve igual, sin esto).
     */
    suspend fun detalleCita(citaId: String, clinico: Boolean): DatosDetalleCita? = runCatching {
        Supabase.client.postgrest["citas"]
            .select(Columns.raw(columnasDetalleCita(clinico))) {
                filter { eq("id", citaId) }; limit(1)
            }
            .decodeList<JsonObject>().firstOrNull()?.let { parsearDetalleCita(it) } ?: DatosDetalleCita()
    }.getOrNull()

    /**
     * Guarda SOLO las observaciones de la cita (`citas.notas`) desde su detalle:
     * `PATCH /api/staff/cita/notas` (el mismo endpoint que el popup de la web).
     * [notas] vacío/null las borra. Directo, sin cola offline: es una edición
     * que se ve al instante y, sin red, el error se muestra y el texto se conserva.
     */
    suspend fun guardarNotasCita(citaId: String, notas: String?): ResultadoNotasCita {
        val tk = token() ?: return ResultadoNotasCita.Error("Tu sesión expiró. Vuelve a entrar.")
        return try {
            val resp = http.patch("${Supabase.SITE_URL}/api/staff/cita/notas") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(cuerpoNotasCita(citaId, notas).toString())
            }
            parsearRespuestaNotasCita(resp.status.value, runCatching { resp.bodyAsText() }.getOrNull())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            ResultadoNotasCita.Error("Sin conexión: no se guardaron las observaciones. Inténtalo de nuevo.")
        }
    }

    // ── Citas virtuales (2026-10-16) ─────────────────────────────────────────
    // Contrato: docs/app-contrato-citas-virtuales.md (web). Todo en línea (sin cola
    // offline): Google se toca en el servidor y la respuesta dice cómo quedó.

    /**
     * ¿Se puede ofrecer el Meet automático? `GET /api/staff/cita/virtual?terapeutaId=`.
     * null = sin red o servidor viejo (se ofrece solo pegar el enlace).
     */
    suspend fun capacidadMeet(terapeutaId: String?): CapacidadMeet? {
        val tk = token() ?: return null
        return try {
            val q = terapeutaId?.takeIf { it.isNotBlank() }?.let { "?terapeutaId=${pe.saniape.app.ui.urlEncode(it)}" }.orEmpty()
            val resp = http.get("${Supabase.SITE_URL}/api/staff/cita/virtual$q") { header("Authorization", "Bearer $tk") }
            if (resp.status.value !in 200..299) null
            else parsearCapacidadMeet(runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    /** Estado del Meet de UNA cita (`GET …?citaId=`): creando / error. null = no se pudo saber. */
    suspend fun estadoVirtualCita(citaId: String): FilaVirtual? {
        val tk = token() ?: return null
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/cita/virtual?citaId=${pe.saniape.app.ui.urlEncode(citaId)}") {
                header("Authorization", "Bearer $tk")
            }
            if (resp.status.value !in 200..299) null
            else parsearFilaVirtual(runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull())
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    /** Respuesta de `POST /api/staff/cita/virtual`: la fila nueva y cómo quedó el Meet, o el error. */
    data class RespuestaVirtual(val fila: FilaVirtual?, val meet: ResultadoMeet?, val error: String? = null)

    /**
     * Pasar la cita a virtual (con [enlace] pegado o [meet] = crear el Google Meet)
     * o a presencial (borra el Meet). Nunca deshace lo guardado si Google falla.
     */
    suspend fun configurarVirtual(citaId: String, modalidad: String, enlace: String? = null, meet: Boolean? = null): RespuestaVirtual =
        postVirtual(buildJsonObject {
            put("citaId", citaId)
            put("accion", "configurar")
            put("modalidad", modalidad)
            if (!enlace.isNullOrBlank()) put("enlace", enlace)
            if (meet != null) put("meet", meet)
        })

    /** "Reintentar Meet" (idempotente; también sirve para refrescar). */
    suspend fun sincronizarMeet(citaId: String): RespuestaVirtual =
        postVirtual(buildJsonObject { put("citaId", citaId); put("accion", "sincronizar") })

    private suspend fun postVirtual(cuerpo: JsonObject): RespuestaVirtual {
        val tk = token() ?: return RespuestaVirtual(null, null, "Tu sesión expiró. Vuelve a entrar.")
        return try {
            val resp = http.post("${Supabase.SITE_URL}/api/staff/cita/virtual") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }
            val raiz = runCatching { json.parseToJsonElement(resp.bodyAsText()) as? JsonObject }.getOrNull()
            if (resp.status.value !in 200..299) {
                val msg = (raiz?.get("error") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
                RespuestaVirtual(null, null, msg ?: "No se pudo guardar. Intenta de nuevo.")
            } else RespuestaVirtual(parsearFilaVirtual(raiz), parsearResultadoMeet(raiz))
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            RespuestaVirtual(null, null, "Sin conexión: no se guardó. Inténtalo de nuevo.")
        }
    }

    /** Terapeutas activos con sus especialidades (para filtrar por especialidad). */
    suspend fun terapeutasActivos(): List<TerapeutaRef> {
        val filas = filasConRespaldo(CacheLectura.claveCatalogo("terapeutas-activos")) {
            Supabase.client.postgrest["terapeutas"]
                .select(Columns.raw(
                    "id, nombre, estado, " +
                        "especialidades:terapeuta_especialidades(especialidad:especialidades(id, nombre))"
                )) {
                    filter { eq("estado", "Activo") }
                    order("nombre", Order.ASCENDING)
                }
                .decodeList<JsonObject>()
        }
        return filas.mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            val espIds = (o["especialidades"] as? kotlinx.serialization.json.JsonArray ?: emptyList())
                .mapNotNull { rel ->
                    ((rel as? JsonObject)?.get("especialidad") as? JsonObject)?.str("id")
                }
            TerapeutaRef(id, o.str("nombre") ?: "Profesional", espIds)
        }
    }

    /**
     * Tratamientos a los que se les puede agendar una Sesión: los activos y el
     * pago único ya realizado sin alta ([tratamientoAgendableEnSesion], gemelo de
     * `tratamientosParaSesion` del CitaForm web). También el control vinculado.
     */
    /**
     * La modalidad (cita virtual) de UN servicio: la cita que se agenda junto con el
     * tratamiento que se está creando nace como él, igual que al elegirlo después
     * (CitaUnPaso.kt). null = presencial o base sin las columnas. Sin red LANZA:
     * quien llama distingue "no se pudo saber" de "es presencial".
     */
    suspend fun modalidadDeServicio(procedimientoId: String): ServicioModalidad? {
        if (!virtualesEnBase) return null
        val fila = try {
            Supabase.client.postgrest["procedimientos"]
                .select(Columns.raw("modalidad, enlace_modo, enlace_fijo")) {
                    filter { eq("id", procedimientoId) }; limit(1)
                }
                .decodeList<JsonObject>().firstOrNull()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!faltaColumnaVirtual(e)) throw e
            virtualesEnBase = false
            return null
        }
        return fila?.let { ServicioModalidad(it.str("modalidad"), it.str("enlace_modo"), it.str("enlace_fijo")) }
    }

    suspend fun tratamientosAgendables(pacienteId: String): List<TratamientoRef> {
        // El servicio trae su modalidad (cita virtual): la cita la hereda en el formulario.
        val base = "id, estado, modalidad, terapeuta_id, diagnostico, fecha_inicio, total_sesiones, sesiones_completadas, precio_por_sesion, precio_acordado, procedimiento_id, procedimiento:procedimientos(nombre, especialidad_id, precio"
        suspend fun traer(cols: String) = Supabase.client.postgrest["tratamientos"]
            .select(Columns.raw(cols)) {
                filter { eq("paciente_id", pacienteId); isIn("estado", listOf("Activo", "Completado")) }
            }
            .decodeList<JsonObject>()
                // Un paquete Completado no: ese se amplía.
                .filter { tratamientoAgendableEnSesion(it.str("estado"), it.str("modalidad")) }
        val filas = if (!virtualesEnBase) traer("$base)") else try {
            traer("$base, modalidad, enlace_modo, enlace_fijo)")
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!faltaColumnaVirtual(e)) throw e
            virtualesEnBase = false
            traer("$base)")
        }
        return filas.mapNotNull {
            val id = it.str("id") ?: return@mapNotNull null
            TratamientoRef(
                id = id,
                procedimiento = it.nested("procedimiento")?.str("nombre") ?: "Tratamiento",
                modalidad = it.str("modalidad") ?: "",
                terapeutaId = it.str("terapeuta_id"),
                especialidadId = it.nested("procedimiento")?.str("especialidad_id"),
                diagnostico = it.str("diagnostico"),
                fechaInicio = it.str("fecha_inicio"),
                totalSesiones = it.dbl("total_sesiones")?.toInt(),
                sesionesCompletadas = it.dbl("sesiones_completadas")?.toInt(),
                servicio = it.nested("procedimiento")?.let { p ->
                    ServicioModalidad(p.str("modalidad"), p.str("enlace_modo"), p.str("enlace_fijo"))
                },
                estado = it.str("estado") ?: "Activo",
                precioPorSesion = it.dbl("precio_por_sesion"),
                precioAcordado = it.dbl("precio_acordado"),
                procedimientoId = it.str("procedimiento_id"),
                precioServicio = it.nested("procedimiento")?.dbl("precio"),
            )
        }
    }

    /**
     * Las sesiones de esos tratamientos y cuáles ya tienen cita: con eso se sabe qué
     * sesión será la cita al elegir el tratamiento ([sesionDeLaCita]). La MISMA consulta
     * que CitaForm (web). null = no se pudo leer: no se adivina (el guardado decide).
     */
    suspend fun sesionesParaCuenta(tratamientoIds: List<String>): Pair<Map<String, List<SesionParaCuenta>>, Set<String>>? {
        if (tratamientoIds.isEmpty()) return emptyMap<String, List<SesionParaCuenta>>() to emptySet()
        return try {
            val ses = Supabase.client.postgrest["sesiones"]
                .select(Columns.list("id, tratamiento_id, numero, estado")) {
                    filter { isIn("tratamiento_id", tratamientoIds) }
                }.decodeList<JsonObject>()
            val citas = Supabase.client.postgrest["citas"]
                .select(Columns.list("sesion_id")) {
                    filter { isIn("tratamiento_id", tratamientoIds); eq("tipo", "Sesión"); neq("estado", "Cancelada") }
                }.decodeList<JsonObject>()
            val porTrat = ses.mapNotNull { o ->
                val id = o.str("id") ?: return@mapNotNull null
                val t = o.str("tratamiento_id") ?: return@mapNotNull null
                t to SesionParaCuenta(id, o.dbl("numero")?.toInt(), o.str("estado"))
            }.groupBy({ it.first }, { it.second })
            porTrat to citas.mapNotNull { it.str("sesion_id") }.toSet()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Las últimas citas que EVALUARON al paciente (completadas, con profesional),
     * para sugerir al mismo profesional al agendar su tratamiento
     * ([profesionalSugerido]). Acotada: un paciente, 5 filas, solo al agendar una
     * Sesión. [consultaEvalua]: en los flujos donde la Consulta es la cita que
     * evalúa (sin etapa de Evaluación) también cuenta la Consulta. Gemelo de
     * `hooks/useEvaluacionesPaciente.ts` (web).
     */
    suspend fun evaluacionesPaciente(pacienteId: String, consultaEvalua: Boolean): List<EvaluacionPrevia> {
        val tipos = if (consultaEvalua) listOf("Evaluación", "Consulta") else listOf("Evaluación")
        val filas = Supabase.client.postgrest["citas"]
            .select(Columns.raw("terapeuta_id, especialidad_id, fecha, hora")) {
                filter {
                    eq("paciente_id", pacienteId); eq("estado", "Completada")
                    isIn("tipo", tipos)
                }
                order("fecha", Order.DESCENDING)
                order("hora", Order.DESCENDING)
                // Las sin profesional se descartan abajo; 8 deja margen para ellas.
                limit(8)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull {
            EvaluacionPrevia(
                terapeutaId = it.str("terapeuta_id") ?: return@mapNotNull null,
                especialidadId = it.str("especialidad_id"),
                fecha = it.str("fecha") ?: return@mapNotNull null,
                hora = it.str("hora"),
            )
        }
    }

    /**
     * Consulta con RESPALDO local: guarda las filas crudas y, si la red falla y
     * hay algo guardado, devuelve eso. Los catálogos del formulario de cita
     * (pacientes, profesionales, precios) cambian poco, y sin ellos no se podía
     * agendar sin señal: el buscador decía "Sin coincidencias" con la cola
     * offline lista para recibir la cita (prueba en modo avión, 2026-09-04).
     * Si no hay red NI respaldo, propaga el error como antes.
     */
    private suspend fun filasConRespaldo(clave: String, traer: suspend () -> List<JsonObject>): List<JsonObject> =
        try {
            traer().also { filas ->
                CacheLectura.guardar(clave, Json.encodeToString(JsonArray.serializer(), JsonArray(filas)))
            }
        } catch (e: Exception) {
            val crudo = CacheLectura.leer(clave) ?: throw e
            Json.parseToJsonElement(crudo).jsonArray.map { it.jsonObject }
        }

    /**
     * Cuánto dura cada tipo de cita en esta clínica (y por especialidad), de
     * `configuracion`: la MISMA fuente que la web (DuracionCita.kt). Sin red, lo
     * último leído; sin nada, el respaldo por tipo.
     */
    suspend fun duracionesCita(): DuracionesCita = try {
        val filas = filasConRespaldo(CacheLectura.claveCatalogo("duraciones-cita")) {
            Supabase.client.postgrest["configuracion"]
                .select(Columns.list("clave, valor")) {
                    filter { isIn("clave", CLAVES_DURACION.values.toList() + CLAVE_DURACIONES_ESPECIALIDAD) }
                }
                .decodeList<JsonObject>()
        }
        // `valor` puede venir como texto o como JSON (el de las especialidades).
        val porClave = filas.mapNotNull { o ->
            val k = o.str("clave") ?: return@mapNotNull null
            k to (o.str("valor") ?: (o["valor"] as? JsonObject)?.toString())
        }.toMap()
        DuracionesCita(leerDuraciones(porClave), leerDuracionesEspecialidad(porClave[CLAVE_DURACIONES_ESPECIALIDAD]))
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (_: Exception) {
        DuracionesCita()
    }

    /** Precios por defecto (consulta/evaluación) de la configuración. */
    suspend fun precios(): Pair<Double, Double> {
        val filas = filasConRespaldo(CacheLectura.claveCatalogo("precios-cita")) {
            Supabase.client.postgrest["configuracion"]
                .select(Columns.list("clave, valor")) {
                    filter { isIn("clave", listOf("precio_consulta", "precio_evaluacion")) }
                }
                .decodeList<JsonObject>()
        }
        var consulta = 0.0; var evaluacion = 40.0
        for (o in filas) {
            when (o.str("clave")) {
                "precio_consulta" -> consulta = o.str("valor")?.toDoubleOrNull() ?: 0.0
                "precio_evaluacion" -> evaluacion = o.str("valor")?.toDoubleOrNull() ?: 40.0
            }
        }
        return consulta to evaluacion
    }

    /**
     * Disponibilidad de TODOS los profesionales (activos) para una fecha/hora, para el
     * modal "ver horarios". Reusa DisponibilidadRepo (misma regla que la web). Si se pasa
     * [especialidadIds] (filtro), solo evalúa los profesionales de esa especialidad.
     */
    suspend fun disponibilidadProfesionales(
        fecha: String, hora: String, duracion: Int,
        soloTerapeutaIds: List<String>? = null,
        tipo: String? = null,
    ): List<EstadoProfesional> {
        val activos = terapeutasActivos()
        val filtrados = if (soloTerapeutaIds != null) activos.filter { it.id in soloTerapeutaIds } else activos
        // Tres lecturas para todos (antes, tres por profesional).
        val todos = runCatching { DisponibilidadRepo.deVarios(filtrados.map { it.id }, fecha, hora, duracion, tipo) }.getOrNull()
        return filtrados.map { ter ->
            val d = todos?.get(ter.id)
            val libre = d?.disponible == true && d.esAdvertencia == false
            EstadoProfesional(
                terapeutaId = ter.id,
                nombre = ter.nombre,
                libre = libre,
                etiqueta = when {
                    d == null -> "—"
                    !d.disponible -> d.motivo ?: "No disponible"
                    d.motivo != null -> d.motivo
                    else -> "Libre a las ${hora.take(5)}"
                },
                rangos = "",
                citasDia = "",
            )
        }
    }

    /**
     * Pasa una Consulta a Evaluación (igual que la web): completa la consulta origen
     * (si está Pendiente/Confirmada) y crea la cita de Evaluación con sus datos.
     */
    suspend fun pasarAEvaluacion(
        citaOrigen: CitaStaff, fecha: String, hora: String, costo: Double, notas: String?,
    ): Boolean {
        // 1) Completar la consulta origen si aún no lo está.
        if (citaOrigen.estado == "Pendiente" || citaOrigen.estado == "Confirmada") {
            completar(citaOrigen.id)
        }
        // 2) Crear la evaluación con el mismo paciente/profesional.
        return crearCita(
            pacienteId = citaOrigen.pacienteId ?: return false,
            tipo = "Evaluación", fecha = fecha, hora = hora,
            terapeutaId = citaOrigen.terapeutaId, tratamientoId = null,
            costo = costo, duracion = 60, notas = notas,
            citaOrigenId = citaOrigen.id,
        )
    }

    /**
     * Como [crearCita], pero con el detalle del rechazo del servidor (cupo lleno,
     * paciente de baja, sin permiso…) para mostrarlo en el formulario en vez de
     * "No se pudo agendar". No muestra toast de error: lo decide la pantalla.
     */
    suspend fun crearCitaDetalle(
        pacienteId: String, tipo: String, fecha: String, hora: String,
        terapeutaId: String?, tratamientoId: String?, costo: Double, duracion: Int, notas: String?,
        especialidadId: String? = null, diagnostico: String? = null,
        campaniaId: String? = null,
        // Multisede: la sede de la cita. Va EN el cuerpo, así la cola offline la
        // lleva aunque al sincronizar el usuario ya esté en otra sede. null = la
        // base decide (clínica de un solo local: el cuerpo queda igual que antes).
        sedeId: String? = null,
        // "→ Evaluación": la consulta de la que viene. Con ella el servidor deja
        // al profesional que la atiende crear la evaluación aunque no tenga
        // permiso de agendar (es parte de atender).
        citaOrigenId: String? = null,
        // Cita virtual: null = no se manda nada (presencial de siempre, o la base
        // hereda la del servicio del tratamiento). Ver [virtualParaCrear].
        virtual: VirtualParaCrear? = null,
        // Salón (atención directa): el servicio elegido («Manicura semipermanente»).
        procedimientoId: String? = null,
        // «Agendar igual»: el profesional ya tiene otra consulta a esa hora y quien agenda
        // lo decidió (26/11/2026, Centro OMER). Solo viaja si es true.
        permitirSolape: Boolean = false,
    ): pe.saniape.app.data.offline.ResultadoEscritura {
        if (token() == null) return pe.saniape.app.data.offline.ResultadoEscritura(
            registrada = false, rechazo = pe.saniape.app.data.offline.RechazoServidor("Tu sesión expiró. Vuelve a entrar."),
        )
        return enviarOEncolarDetalle("cita:crear", "/api/staff/cita/crear", cuerpoCrearCita(
            pacienteId, tipo, fecha, hora, terapeutaId, tratamientoId, costo, duracion, notas,
            especialidadId, diagnostico, campaniaId, sedeId, citaOrigenId, virtual, procedimientoId,
        ).let { c -> if (permitirSolape) JsonObject(c + ("permitirSolape" to JsonPrimitive(true))) else c })
    }

    private fun cuerpoCrearCita(
        pacienteId: String, tipo: String, fecha: String, hora: String,
        terapeutaId: String?, tratamientoId: String?, costo: Double, duracion: Int, notas: String?,
        especialidadId: String?, diagnostico: String?, campaniaId: String?,
        sedeId: String? = null, citaOrigenId: String? = null,
        virtual: VirtualParaCrear? = null, procedimientoId: String? = null,
    ): JsonObject = buildJsonObject {
        put("pacienteId", pacienteId)
        put("tipo", tipo)
        put("fecha", fecha)
        put("hora", hora)
        if (terapeutaId != null) put("terapeutaId", terapeutaId)
        if (tratamientoId != null) put("tratamientoId", tratamientoId)
        if (especialidadId != null) put("especialidadId", especialidadId)
        if (!diagnostico.isNullOrBlank()) put("diagnostico", diagnostico)
        put("costo", costo)
        put("duracion", duracion)
        if (!notas.isNullOrBlank()) put("notas", notas)
        if (!campaniaId.isNullOrBlank()) put("campaniaId", campaniaId)
        if (!sedeId.isNullOrBlank()) put("sedeId", sedeId)
        if (!citaOrigenId.isNullOrBlank()) put("citaOrigenId", citaOrigenId)
        if (!procedimientoId.isNullOrBlank()) put("procedimientoId", procedimientoId)
        if (virtual != null) {
            put("modalidad", virtual.modalidad)
            if (!virtual.enlaceVirtual.isNullOrBlank()) put("enlaceVirtual", virtual.enlaceVirtual)
            if (virtual.meet != null) put("meet", virtual.meet)
        }
    }

    /** Crea una cita vía endpoint (maneja sesión vinculada + notificación). */
    suspend fun crearCita(
        pacienteId: String, tipo: String, fecha: String, hora: String,
        terapeutaId: String?, tratamientoId: String?, costo: Double, duracion: Int, notas: String?,
        especialidadId: String? = null, diagnostico: String? = null,
        // Campaña que descontó el costo (traza la promo en la cita, como la web).
        campaniaId: String? = null,
        citaOrigenId: String? = null,
    ): Boolean {
        val tk = token() ?: return false
        val cuerpo = buildJsonObject {
            put("pacienteId", pacienteId)
            put("tipo", tipo)
            put("fecha", fecha)
            put("hora", hora)
            if (terapeutaId != null) put("terapeutaId", terapeutaId)
            if (tratamientoId != null) put("tratamientoId", tratamientoId)
            if (especialidadId != null) put("especialidadId", especialidadId)
            if (!diagnostico.isNullOrBlank()) put("diagnostico", diagnostico)
            put("costo", costo)
            put("duracion", duracion)
            if (!notas.isNullOrBlank()) put("notas", notas)
            if (!campaniaId.isNullOrBlank()) put("campaniaId", campaniaId)
            if (!citaOrigenId.isNullOrBlank()) put("citaOrigenId", citaOrigenId)
        }
        return encolarCita("crear", cuerpo)
    }
}

/** [flujoPreset] = flujo propio de la especialidad; null = hereda el de la clínica. */
data class EspecialidadRef(
    val id: String, val nombre: String, val flujoPreset: JsonObject? = null,
    /** Color e ícono que eligió la clínica (chips del filtro de la agenda). */
    val color: String? = null, val icono: String? = null,
    /** Chips personalizados en /especialidades (null = los del código). */
    val chipsTipos: List<String>? = null, val chipsSintomas: List<String>? = null,
    /** Rubro de la especialidad (sugerencias de evolución del cierre: psicoterapia ≠ fisio). */
    val rubro: String? = null,
)

/** Para [pe.saniape.app.ui.clinica.chipsDeEspecialidad]: los personalizados mandan sobre los del código. */
fun EspecialidadRef.aChips() = pe.saniape.app.ui.clinica.EspecialidadChips(nombre, chipsTipos, chipsSintomas)
/**
 * [dni] solo lo trae el selector de pacientes (buscar por documento). [sedeId]:
 * la sede del paciente, solo con "pacientes por sede" (fuerza la sede de la cita).
 */
data class RefNombre(
    val id: String, val nombre: String, val dni: String? = null, val sedeId: String? = null,
    /** Solo el recién registrado desde la cita: el teléfono que se dio en la tarjeta del alta. */
    val telefono: String? = null,
)
/** Terapeuta con sus especialidades (para filtrar por especialidad en el form). */
data class TerapeutaRef(val id: String, val nombre: String, val especialidadIds: List<String>)
data class TratamientoRef(
    val id: String, val procedimiento: String, val modalidad: String, val terapeutaId: String?,
    /** La especialidad del servicio del tratamiento (para validar la sugerencia de profesional). */
    val especialidadId: String? = null,
    val diagnostico: String? = null,
    val fechaInicio: String? = null,
    val totalSesiones: Int? = null,
    val sesionesCompletadas: Int? = null,
    /** Modalidad del servicio (cita virtual): la cita de este tratamiento nace como él. */
    val servicio: ServicioModalidad? = null,
    /** "Activo", o "Completado" en un pago único realizado sin alta ([tratamientoAgendableEnSesion]). */
    val estado: String = "Activo",
    /** Precios del tratamiento: el costo de la cita de sesión que se agenda ([costoCitaDeSesion]). */
    val precioPorSesion: Double? = null,
    val precioAcordado: Double? = null,
    /** El servicio y su precio de catálogo: la lista de una ampliación de paquete ([precioListaAmpliacion]). */
    val procedimientoId: String? = null,
    val precioServicio: Double? = null,
) {
    /**
     * Cómo se nombra en una lista para elegir. Con dos tratamientos del mismo
     * servicio no se sabía cuál era cuál y la sesión terminaba en el equivocado
     * (demo dental, 28/09/2026). Gemelo de `etiquetaTratamiento` (web).
     */
    fun etiqueta(): String {
        val partes = mutableListOf(procedimiento.ifBlank { "Tratamiento" })
        diagnostico?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }?.let {
            partes += if (it.length > 32) it.take(31).trimEnd() + "…" else it
        }
        totalSesiones?.takeIf { it > 0 }?.let { partes += "${sesionesCompletadas ?: 0}/$it" }
        fechaInicio?.let { Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(it) }?.let { m ->
            val meses = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "set", "oct", "nov", "dic")
            partes += "desde ${m.groupValues[3].toInt()} ${meses[m.groupValues[2].toInt() - 1]}"
        }
        // Pago único ya realizado (sin alta): se le agenda otra atención (como la web).
        if (estado != "Activo") partes += "realizado (otra atención)"
        return partes.joinToString(" · ")
    }
}

/**
 * Una solicitud pendiente de agendar (un profesional derivó o pidió un examen interno;
 * recepción decide cuándo y con quién). [tipo]: "Derivacion" | "Examen" (interno).
 */
data class Derivacion(
    val id: String, val pacienteId: String?, val pacienteNombre: String?,
    val especialidadDestino: String?, val especialidadDestinoId: String?,
    val tipo: String = "Derivacion", val descripcion: String? = null,
) {
    val esExamen: Boolean get() = tipo == "Examen"
}

/** Una cita de mañana con su riesgo de no-show calculado. */
data class CitaManana(val cita: CitaStaff, val riesgo: ResultadoRiesgo)

/** Banners de la agenda. */
data class BannersAgenda(
    val manana: List<CitaManana>,
    val vencidas: List<CitaStaff>,
    val derivaciones: List<Derivacion>,
)

/** Extiende AgendaRepo con las cargas de banners (mañana/vencidas/derivaciones). */
object AgendaBanners {
    private fun JsonObject.str(k: String): String? =
        (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
    private fun JsonObject.dbl(k: String): Double? =
        (this[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
    private fun JsonObject.nested(k: String): JsonObject? = this[k] as? JsonObject

    private fun mapCita(o: JsonObject) = AgendaRepo.mapearCita(o)


    suspend fun cargar(hoy: String, manana: String, miTerapeutaId: String?, esGestor: Boolean): BannersAgenda {
        // Multisede: los avisos (mañana / vencidas) son de la sede activa, como la agenda.
        val sede = SedeActiva.filtro
        // Mañana: citas de mañana no completadas.
        // Con las columnas virtuales (🎥 y el enlace en el WhatsApp del banner), con el mismo respaldo.
        val mananaCitas = AgendaRepo.conColumnasVirtuales { sel -> Supabase.client.postgrest["citas"]
            .select(Columns.raw(sel)) {
                filter {
                    eq("fecha", manana)
                    neq("estado", "Completada")
                    neq("estado", "Cancelada")
                    if (miTerapeutaId != null) eq("terapeuta_id", miTerapeutaId)
                    filtroSede(sede)
                }
                order("hora", Order.ASCENDING)
            }
            .decodeList<JsonObject>() }.map { mapCita(it) }

        // Vencidas: fecha < hoy y >= hace 7 días + estado Pendiente/Confirmada. Las más
        // viejas (>7 días) las cierra solo el cron de la web (/api/cron/cerrar-citas-viejas),
        // igual que en la web → el banner no acumula ruido histórico.
        val hace7 = runCatching {
            kotlinx.datetime.LocalDate.parse(hoy)
                .plus(-7, kotlinx.datetime.DateTimeUnit.DAY).toString()
        }.getOrDefault(hoy)
        val vencidas = AgendaRepo.conColumnasVirtuales { sel -> Supabase.client.postgrest["citas"]
            .select(Columns.raw(sel)) {
                filter {
                    lt("fecha", hoy)
                    gte("fecha", hace7)
                    isIn("estado", listOf("Pendiente", "Confirmada"))
                    if (miTerapeutaId != null) eq("terapeuta_id", miTerapeutaId)
                    filtroSede(sede)
                }
                order("fecha", Order.DESCENDING)
                limit(50)
            }
            .decodeList<JsonObject>() }.map { mapCita(it) }

        // Pendientes de agendar (solo gestor/recepción): derivaciones + exámenes INTERNOS
        // (lugar=Interno), ambos con un área de destino. Recepción los agenda en esa área.
        val derivaciones = if (esGestor) {
            Supabase.client.postgrest["solicitudes"]
                .select(Columns.raw(
                    "id, tipo, lugar, paciente_id, descripcion, especialidad_destino_id, paciente:pacientes(nombre), " +
                        "especialidad_destino:especialidades!solicitudes_especialidad_destino_id_fkey(nombre)"
                )) {
                    filter {
                        eq("estado", "Pendiente")
                        or {
                            eq("tipo", "Derivacion")
                            and { eq("tipo", "Examen"); eq("lugar", "Interno") }
                        }
                    }
                    order("created_at", Order.DESCENDING)
                }
                .decodeList<JsonObject>().mapNotNull {
                    Derivacion(
                        id = it.str("id") ?: return@mapNotNull null,
                        pacienteId = it.str("paciente_id"),
                        pacienteNombre = it.nested("paciente")?.str("nombre"),
                        especialidadDestino = it.nested("especialidad_destino")?.str("nombre"),
                        especialidadDestinoId = it.str("especialidad_destino_id"),
                        tipo = it.str("tipo") ?: "Derivacion",
                        descripcion = it.str("descripcion"),
                    )
                }
        } else emptyList()

        // Riesgo de no-show por cada cita de mañana: necesita el historial de citas
        // pasadas del paciente (faltas vs total). Igual que la web.
        val mananaConRiesgo = calcularRiesgos(mananaCitas, hoy).sortedByDescending { it.riesgo.score }

        return BannersAgenda(mananaConRiesgo, vencidas, derivaciones)
    }

    /** Calcula el riesgo de no-show de cada cita de mañana usando su historial. */
    private suspend fun calcularRiesgos(citas: List<CitaStaff>, hoy: String): List<CitaManana> {
        if (citas.isEmpty()) return emptyList()
        val pacIds = citas.mapNotNull { it.pacienteId }.distinct()
        // Historial: citas pasadas de esos pacientes (estado + para contar faltas).
        val historial = if (pacIds.isEmpty()) emptyList() else
            Supabase.client.postgrest["citas"]
                .select(Columns.list("paciente_id, estado, fecha")) {
                    filter { isIn("paciente_id", pacIds); lt("fecha", hoy) }
                }
                .decodeList<JsonObject>()
        // Acumular faltas/total por paciente (falta = Cancelada/Pendiente/Confirmada con fecha pasada).
        data class Acc(var faltas: Int = 0, var total: Int = 0)
        val acc = mutableMapOf<String, Acc>()
        for (h in historial) {
            val pid = h.str("paciente_id") ?: continue
            val a = acc.getOrPut(pid) { Acc() }
            a.total++
            val est = h.str("estado")
            if (est == "Cancelada" || est == "Pendiente" || est == "Confirmada") a.faltas++
        }
        return citas.map { cita ->
            val a = cita.pacienteId?.let { acc[it] } ?: Acc()
            val riesgo = calcularRiesgoNoShow(
                SenalesNoShow(
                    faltasPrevias = a.faltas,
                    citasPrevias = a.total,
                    confirmadaPorPaciente = cita.confirmadaPorPaciente,
                    pendiente = cita.estado == "Pendiente",
                    esOnline = cita.origen == "online",
                    sinTelefono = cita.pacienteTelefono.isNullOrBlank(),
                )
            )
            CitaManana(cita, riesgo)
        }
    }

    /** Marca una derivación como procesada. */
    suspend fun marcarDerivacion(id: String): Boolean = try {
        Supabase.client.postgrest["solicitudes"].update({ set("estado", "Completada") }) {
            filter { eq("id", id) }
        }
        true
    } catch (_: Exception) { false }
}
