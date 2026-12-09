package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import pe.saniape.app.data.offline.CacheLectura
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import pe.saniape.app.data.offline.enviarOEncolar
import pe.saniape.app.data.offline.nuevaIdemKey
import pe.saniape.app.ui.Toaster
import kotlinx.serialization.json.jsonObject
import pe.saniape.app.data.offline.ColaRepo
import pe.saniape.app.data.offline.Sincronizador
import pe.saniape.app.data.offline.nuevoIdTemporal

/**
 * TIPO de tratamiento (Strategy, espejo de lib/tipos-tratamiento.ts de la web).
 * Se resuelve por modalidad + modo_cobro/precio del procedimiento, sin datos nuevos:
 *  - SESIONES:        Paquete / Sesión suelta (fisio, ortodoncia)
 *  - UNIDADES:        Unidades (injerto capilar, botox por unidad)
 *  - SERVICIO_UNICO:  Consulta + procedimiento simple con precio>0 (blanqueamiento, profilaxis)
 *  - CONSULTA_MEDICA: Consulta + gratis/precio 0 (medicina general, nutrición)
 */
enum class TipoTratamiento { SESIONES, UNIDADES, SERVICIO_UNICO, CONSULTA_MEDICA }

/** Un tratamiento del paciente (resumen para la lista/ficha). */
data class TratamientoPaciente(
    val id: String,
    val procedimiento: String?,
    val terapeutaId: String?,
    val terapeutaNombre: String?,
    val modalidad: String?,
    val estado: String?,
    val estadoPago: String?,
    val totalSesiones: Int,
    val sesionesCompletadas: Int,
    val precioPaquete: Double?,
    val precioPorSesion: Double?,
    val precioAcordado: Double?,
    /** La especialidad del procedimiento usa sesiones (fisio…) o es Consulta (medicina…). */
    val usaSesiones: Boolean,
    // Datos clínicos de una Consulta (especialidad sin sesiones).
    val diagnostico: String?,
    val medicacion: String?,
    val proximoControl: String?,
    /** Técnicas del plan que se precargan al completar cada sesión ("TENS + ultrasonido"). */
    val tecnicasSugeridas: String? = null,
    val especialidadNombre: String?,
    val especialidadId: String? = null,
    val notaRecepcion: String? = null,   // recordatorio de recepción (se limpia al pagar)
    // Del procedimiento — para detectar el TIPO (servicio único vs consulta médica).
    val modoCobro: String? = null,       // 'simple' | 'sesiones' | 'unidades'
    val precioBase: Double? = null,      // precio fijo del servicio (procedimientos.precio)
    // Modalidad Unidades (injerto, botox…): cantidad × precio unitario.
    val cantidadUnidades: Int? = null,
    val precioUnitario: Double? = null,
    val unidadLabel: String? = null,     // "folículos", "piezas"… (del procedimiento)
    // ── Fisioterapia (M3/M4): renovar el paquete y "No volvió" ──
    val procedimientoId: String? = null,
    /** El servicio programa sus sesiones (sesiones_auto): cada cuántos días. null = no. */
    val serieIntervaloDias: Int? = null,
    /** Tamaño del paquete ORIGINAL (no null = se amplió): el "Nuevo paquete" lo repite. */
    val sesionesBase: Int? = null,
    /** Notas del tratamiento: de acá salen las ampliaciones (ampliacionesDeNotas). */
    val notas: String? = null,
    /** Por qué se cobró distinto al precio de lista («Precio negociado»). */
    val motivoPrecio: String? = null,
    val citaOrigenId: String? = null,
    /**
     * Escalera de controles post-tratamiento: arranca al completarse la atención
     * (servicio único / unidades). Señal de "ya se realizó" cuando el tratamiento
     * sigue abierto "en control" (ver ControlesPendientes.kt).
     */
    val controlAnclaje: String? = null,
    val controlIndice: Int = 0,
    /** Cerrado por abandono (estado Suspendido + no_volvio). */
    val noVolvio: Boolean = false,
    val motivoCierre: String? = null,
    val cerradoAt: String? = null,
    /** Especialidades del profesional: el último respaldo de `citaEsFisio`. */
    val especialidadesProfesional: List<String> = emptyList(),
    /** Para elegir el tratamiento por defecto de un documento (el activo más reciente). */
    val fechaInicio: String? = null,
    val createdAt: String? = null,
    /**
     * Para el saldo a favor de Sesión suelta / Consulta (data/SaldoAFavor.kt):
     * sesiones no anuladas y citas no canceladas DEL tratamiento. Vienen embebidas
     * en el SELECT de la ficha (sin viajes extra); null = no se cargaron (lista).
     */
    val sesionesRealizadas: Int? = null,
    val citasNoCanceladas: Int? = null,
    /**
     * Cancelado cuyo "pagado y no atendido" un Admin pasó a saldo a favor
     * (`saldo_liberado_at`, `saldo_liberado_por` = auth uid). La app NO los
     * escribe: van por /api/staff/tratamiento/{liberar,revocar}-saldo.
     */
    val saldoLiberadoAt: String? = null,
    val saldoLiberadoPor: String? = null,
    /**
     * Multipaís: la sede donde se vendió (`tratamientos.sede_id`). Su moneda es
     * la del tratamiento (cuotas, pagos); null = sin sede o backend viejo → la
     * del paciente → la principal ([regionalDeTratamiento]).
     */
    val sedeId: String? = null,
    /**
     * SESIÓN SUELTA (lo devengado suma al acordado, data/SesionesSueltas.kt): las
     * sesiones (id, estado, costo, número, fecha) y los pagos (sesion_id, monto)
     * del tratamiento. Vienen embebidos en el MISMO select de la ficha (una sola
     * consulta, sin N+1); null = no se cargaron (lista) → el pactado de siempre.
     */
    val sesionesDevengo: List<pe.saniape.app.data.SesionDevengo>? = null,
    val pagosDevengo: List<pe.saniape.app.data.PagoDevengo>? = null,
    /** Varios servicios (2+ líneas de `tratamiento_servicios`); vacío = el de siempre. */
    val servicios: List<LineaServicio> = emptyList(),
) {
    /**
     * La cuenta de este tratamiento para el saldo a favor, con lo [pagado].
     * Sin los conteos cargados, un cobro por atención NO arriesga un "a favor"
     * (realizadas = ∞ ⇒ acordado efectivo ≥ lo pagado): ante la duda, no.
     * [acordado]: el de la regla nueva (en una suelta, lo devengado).
     */
    fun cuentaCon(pagado: Double, acordado: Double = montoAcordado): pe.saniape.app.data.CuentaTratamiento {
        val sinConteos = sesionesRealizadas == null && citasNoCanceladas == null
        return pe.saniape.app.data.CuentaTratamiento(
            acordado = acordado, pagado = pagado, estado = estado, modalidad = modalidad,
            precioPorSesion = precioPorSesion, precioAcordado = precioAcordado, totalSesiones = totalSesiones,
            sesionesRealizadas = if (sinConteos) Int.MAX_VALUE / 2 else sesionesRealizadas ?: 0,
            citasNoCanceladas = citasNoCanceladas ?: 0,
            saldoLiberado = saldoLiberadoAt != null,
            // Lo atendido de un suspendido: sus sesiones COMPLETADAS (ya vienen en el select).
            sesionesCompletadas = sesionesDevengo?.count { it.estado == "Completada" },
        )
    }

    /**
     * Pagado COMPLETO (pagado ≥ acordado): no se ofrece "💳 Cobrar" por sesión
     * (DALU 2026-10-08: un paquete pagado por adelantado seguía ofreciendo cobrar
     * cada sesión). Sin los pagos a mano, el `estado_pago` que mantiene el
     * servidor con la regla de la web (lib/pagos → estadoPago): sin precio
     * acordado nunca queda "Pagado", así que ahí se sigue cobrando por sesión.
     */
    val sinSaldo: Boolean get() = sinSaldoCon(null)

    /**
     * Lo mismo, con lo [pagado] NETO ya cargado (la sección de pagos de la
     * tarjeta): manda sobre `estado_pago`, que puede estar desactualizado si se
     * editó el precio. null = no se cargaron → `estado_pago` de respaldo.
     */
    fun sinSaldoCon(pagado: Double?): Boolean = sinSaldoCon(pagado, null)

    /**
     * Lo mismo, contando [incluirSesionId]: la sesión que se está CERRANDO. En
     * una SUELTA suma al acordado, así el pago de la 1ª sesión ya no "salda" la
     * 2ª y el cierre pregunta "¿pagó esta sesión?" (como la web, tratSaldado).
     * Sin [pagado], lo pagado de los pagos embebidos (el `estado_pago` guardado
     * no sabe de la sesión que se cierra). Suelta sin sus sesiones cargadas:
     * nunca "saldado" (no se esconde un cobro por falta de datos).
     * [costoSesion]: el costo de la que se cierra, por si todavía no está entre
     * las sesiones cargadas (entonces cuenta como sesión NUEVA: siempre suma).
     */
    fun sinSaldoCon(pagado: Double?, incluirSesionId: String?, costoSesion: Double? = null): Boolean {
        if (!esSuelta) return tratamientoSinSaldo(montoAcordado, pagado, estadoPago)
        val ctx = contextoSueltas(incluirSesionId, costoIncluida = costoSesion) ?: return false
        val pag = pagado ?: pagadoEmbebido ?: return false
        return tratamientoSinSaldo(pe.saniape.app.data.montoAcordado(tratPago, ctx), pag, estadoPago)
    }

    /** Es 'Sesión suelta' (su acordado suma lo atendido). */
    val esSuelta: Boolean get() = pe.saniape.app.data.esSesionSuelta(modalidad)

    /** Lo del tratamiento que lee la regla del acordado (gemelo de COLUMNAS_ACORDADO). */
    val tratPago: pe.saniape.app.data.TratPago
        get() = pe.saniape.app.data.TratPago(
            modalidad = modalidad, precioAcordado = precioAcordado, precioPaquete = precioPaquete,
            precioPorSesion = precioPorSesion, totalSesiones = totalSesiones,
            cantidadUnidades = cantidadUnidades, precioUnitario = precioUnitario,
        )

    /**
     * Sesiones y pagos de una SUELTA para su acordado; null si no es suelta o no
     * se cargaron. [pagos] reemplaza a los embebidos (la sección de pagos trae los
     * suyos, más frescos).
     */
    fun contextoSueltas(
        incluirSesionId: String? = null,
        pagos: List<pe.saniape.app.data.PagoDevengo>? = null,
        /** Costo de [incluirSesionId] si no está entre las sesiones cargadas (sesión nueva). */
        costoIncluida: Double? = null,
    ): pe.saniape.app.data.ContextoSesiones? {
        if (!esSuelta) return null
        val ses = sesionesDevengo ?: return null
        // La que se cierra y no vino en el embebido (creada después de cargar la
        // ficha): cuenta igual, como la sesión que nace al cerrar (web: sesionNueva).
        val falta = !incluirSesionId.isNullOrEmpty() && ses.none { it.id == incluirSesionId }
        return pe.saniape.app.data.ContextoSesiones(
            sesiones = ses, pagos = pagos ?: pagosDevengo.orEmpty(),
            incluirSesionId = if (falta) null else incluirSesionId,
            sesionNueva = if (falta) pe.saniape.app.data.SesionNueva(costoIncluida) else null,
        )
    }

    /** Lo pagado NETO según los pagos embebidos (null = no se cargaron). */
    val pagadoEmbebido: Double?
        get() = pagosDevengo?.let { l -> l.sumOf { aCentimos(it.monto ?: 0.0) } / 100.0 }

    /**
     * Monto total acordado del tratamiento (igual que la web, lib/pagos →
     * montoAcordado con las sesiones del tratamiento). En una SESIÓN SUELTA suma
     * lo atendido y lo cobrado por adelantado (data/SesionesSueltas.kt); sin sus
     * sesiones cargadas, o en otra modalidad, el pactado de siempre.
     */
    val montoAcordado: Double
        get() = acordadoCon()

    /** El acordado contando la sesión que se cierra y/o con los [pagos] recién leídos. */
    fun acordadoCon(
        incluirSesionId: String? = null,
        pagos: List<pe.saniape.app.data.PagoDevengo>? = null,
        costoIncluida: Double? = null,
    ): Double = pe.saniape.app.data.montoAcordado(tratPago, contextoSueltas(incluirSesionId, pagos, costoIncluida))

    /** Lo PACTADO (sin lo atendido): "Ampliar" suma sobre esto en el servidor. */
    val montoPactado: Double get() = pe.saniape.app.data.montoPactado(tratPago)

    /**
     * Estado de pago a MOSTRAR. Suelta con sus sesiones: la cuenta en vivo (el
     * `estado_pago` guardado puede ir un paso atrás de lo atendido); si no, el guardado.
     */
    fun estadoPagoVivo(pagado: Double? = null): String? {
        if (!esSuelta) return estadoPago
        val ctx = contextoSueltas() ?: return estadoPago
        val pag = pagado ?: pagadoEmbebido ?: return estadoPago
        return pe.saniape.app.data.estadoPagoDe(pag, pe.saniape.app.data.montoAcordado(tratPago, ctx))
    }

    /** Es una Consulta (especialidad sin sesiones): no muestra contador/acciones de sesión. */
    val esConsulta: Boolean get() = !usaSesiones

    /** TIPO del tratamiento (misma detección que tipoDe() en la web). */
    val tipo: TipoTratamiento
        get() = when {
            modalidad == "Unidades" -> TipoTratamiento.UNIDADES
            modalidad == "Consulta" ->
                if (modoCobro == "simple" && (precioBase ?: 0.0) > 0.0) TipoTratamiento.SERVICIO_UNICO
                else TipoTratamiento.CONSULTA_MEDICA
            else -> TipoTratamiento.SESIONES
        }

    /** Servicio único (blanqueamiento/profilaxis): recorrido Por hacer → Realizado → Pagado. */
    val esServicioUnico: Boolean get() = tipo == TipoTratamiento.SERVICIO_UNICO
    /** El servicio se realizó (Completado/Alta). NO basta consulta/evaluación hechas. */
    val servicioRealizado: Boolean get() = estado == "Completado" || estado == "Alta"
}

/** Una sesión de un tratamiento (para la ficha). */
data class SesionFicha(
    val id: String,
    val numero: Int,
    val fecha: String,
    val hora: String?,
    val estado: String,
    val costo: Double?,
    val notas: String?,        // procedimientos realizados en la sesión
    val mejorias: String?,     // evolución/observaciones (desde la sesión #2)
    /** El paciente quedó con una RX/orden pendiente; se le recuerda en la siguiente sesión. */
    val rxPendiente: Boolean = false,
    val duracion: Int?,
    val terapeutaNombre: String?,
    val motivoEstado: String?,
    val pagada: Boolean = false,   // tiene algún pago vinculado (sesion_id)
    /**
     * Fecha del PAGO vinculado (no la de la sesión: el pago tiene la suya y un
     * Admin puede reasignarla). Se usa para avisar, al borrar, si ese cobro pudo
     * entrar ya en un cierre de caja de un día anterior.
     */
    val fechaPago: String? = null,
    /** Fisioterapia (M1): dolor EVA 0–10 al entrar / al salir. */
    val dolorInicio: Int? = null,
    val dolorFin: Int? = null,
    /** Profesional de la sesión (la corrección del Admin lo preselecciona). */
    val terapeutaId: String? = null,
) {
    val pendiente: Boolean
        get() = estado == "Planificada" || estado == "En progreso" || estado == "Reprogramada"
}

/** Un pago de un tratamiento (para la PagoCard de la ficha). */
data class PagoFicha(
    val id: String,
    val monto: Double,
    val metodo: String,
    val notas: String?,
    val fecha: String,
    val numeroSesion: Int?,   // si el pago nació de una sesión (cobro), su número
    /** La sesión a la que está ligado (sesion_id): en una suelta, la hace "pagada por adelantado". */
    val sesionId: String? = null,
    // ── Pagar con saldo a favor (docs/app-contrato-pagar-con-saldo.md §6) ──
    /** null = pago normal · "uso" = parte pagada con saldo · "consumo" = saldo que SALIÓ hacia otro tratamiento (monto < 0). */
    val saldoTipo: String? = null,
    /** En un consumo: el id del uso (para saber a qué tratamiento fue). */
    val saldoUsoId: String? = null,
    /** Une las partes de UN pago mixto ("Saldo a favor S/ X + Yape S/ Y"). */
    val grupoPagoId: String? = null,
    /** En un consumo: el nombre del tratamiento donde se aplicó ese saldo. */
    val destinoNombre: String? = null,
)

/** Un paquete del tarifario de un procedimiento (N sesiones por un precio fijo). */
data class TarifarioRef(val id: String, val cantidadSesiones: Int, val precioTotal: Double)

/** Un procedimiento/servicio para crear un tratamiento. */
data class ProcedimientoRef(
    val id: String,
    val nombre: String,
    val precio: Double,
    val precioPaquete: Double?,
    val especialidadId: String?,
    val usaSesiones: Boolean,
    val tarifarios: List<TarifarioRef>,
    // Modo de cobro del servicio (decide el TIPO de tratamiento al crear):
    //  'sesiones' (default) · 'simple' (servicio único / consulta) · 'unidades' (× cantidad)
    val modoCobro: String? = null,
    val unidadLabel: String? = null,             // "folículos", "piezas"… (modo unidades)
    val precioUnitarioSugerido: Double? = null,  // precio por unidad sugerido (modo unidades)
    /** Odontología: tramos de precio por caras {"1","2","3"} → precio. null = precio único. */
    val precioPorCaras: Map<String, Double>? = null,
    /** Protocolo de controles (días tras la intervención). Con protocolo, él programa el próximo control. */
    val controlesDias: List<Int> = emptyList(),
    /** 'Consulta' | 'Evaluación': el servicio de la cita de entrada (nunca se sugiere como plan). */
    val tipoCita: String? = null,
    /** «Sesiones programadas»: el servicio agenda solo de la 2.ª en adelante cada N días. */
    val sesionesAuto: Boolean = false,
    val sesionesIntervaloDias: Int? = null,
    /** Es una OPCIÓN de otro servicio («Perno metálico» de «Perno»): se elige al atender (09/12/2026). */
    val varianteDe: String? = null,
)

/** Un profesional con sus especialidades (para filtrar servicios). */
data class TerapeutaConEsp(val id: String, val nombre: String, val especialidadIds: List<String>)

/** Campo personalizado de la ficha del paciente (definido por la clínica, por rubro). */
data class CampoPaciente(
    val id: String,
    val nombre: String,
    val tipo: String,            // texto | numero | fecha | opciones | booleano
    val opciones: List<String>,  // solo tipo 'opciones'
    val ayuda: String?,
)

/** Plantilla de tratamiento ("combo" pre-armado por la clínica): autocompleta el form. */
data class PlantillaRef(
    val id: String,
    val nombre: String,
    val procedimientoId: String?,
    val terapeutaId: String?,
    val modalidad: String?,
    val totalSesiones: Int?,
    val precioPaquete: Double?,
    val precioPorSesion: Double?,
    val cantidadUnidades: Int?,
    val precioUnitario: Double?,
    val diagnostico: String?,
    val tecnicasSesion: String?,   // "A + B" — precarga las técnicas de cada sesión
    /** Medicación / cuidados base → `medicacion` del tratamiento al crear. */
    val indicaciones: String? = null,
    /** "Control en X días" → `proximo_control` = hoy (de la sede) + X al crear. */
    val controlDias: Int? = null,
)

/** Una especialidad de la clínica. */
data class EspecialidadClinica(
    val id: String, val nombre: String, val usaSesiones: Boolean,
    /** Chips de patología personalizados en /especialidades (null = los del código). */
    val chipsTipos: List<String>? = null,
)

/** Detalle de una cita-hito (Consulta/Evaluación) para el tooltip de la bolita. */
data class CitaHito(
    val id: String,
    val tipo: String,
    val fecha: String,
    val hora: String?,
    val terapeutaNombre: String?,
    val costo: Double?,
    val notas: String?,
    val especialidadId: String? = null,   // para enlazar la cita al tratamiento de su especialidad
    val tratamientoId: String? = null,    // vínculo directo si la cita lo tiene
)

/** Resumen de pagos del paciente: totales + desglose por tratamiento. */
data class ResumenPagos(
    val acordado: Double, val pagado: Double, val saldo: Double,
    val porTratamiento: Map<String, Double> = emptyMap(),   // tratamientoId -> pagado
    /** Lo pagado DE MÁS (reglas en data/SaldoAFavor.kt). Solo se muestra. */
    val aFavor: Double = 0.0,
    /** tratamientoId → lo pagado de más en ESE tratamiento (solo los > 0). */
    val aFavorPorTratamiento: Map<String, Double> = emptyMap(),
)

/** Hitos del recorrido del paciente (Consulta/Evaluación hechas, próxima cita, última atención). */
data class HitosPaciente(
    val consultaDone: Boolean,
    val evaluacionDone: Boolean,
    val proximaCitaFecha: String?,
    val proximaCitaHora: String?,
    val ultimaAtencionFecha: String?,
    // TODAS las consultas/evaluaciones completadas (cada tarjeta filtra las de SU especialidad).
    val consultas: List<CitaHito> = emptyList(),
    val evaluaciones: List<CitaHito> = emptyList(),
    /** Fisio (M10): citas marcadas "No asistió" (sin aviso). Solo visibilidad. */
    val faltasSinAviso: Int = 0,
    /** Citas futuras Pendiente/Confirmada: (tratamientoId, sesionId) — para "No volvió". */
    val citasFuturasPendientes: List<Pair<String, String?>> = emptyList(),
    /** sesionId → citaId (no canceladas): el "¿ya pagó?" al completar una sesión desde la ficha. */
    val citaPorSesion: Map<String, String> = emptyMap(),
    /**
     * Citas de cada tratamiento (tratamientoId → citas): sus CONTROLES post-
     * tratamiento y la etapa "En control" del servicio único / unidades.
     */
    val citasPorTrat: Map<String, List<CitaCtl>> = emptyMap(),
)

/** Una evaluación completada del paciente (origen de un tratamiento). */
data class EvaluacionRef(
    val id: String, val fecha: String, val terapeutaNombre: String?,
    val terapeutaId: String?, val especialidadId: String?,   // para autocompletar al venir de evaluación
)

/** Tipo del documento de un paciente, el de su HC y su sede (ver PacientesRepo.documentoDe). */
data class DocumentoPaciente(val tipo: String? = null, val tipoHc: String? = null, val sedeId: String? = null)

/** Un paciente para la lista del staff (con sus tratamientos anidados). */
data class PacienteStaff(
    val id: String,
    val nombre: String,
    val dni: String?,
    val edad: Int?,
    val telefono: String?,
    val ocupacion: String?,
    val diagnostico: String?,
    val estado: String?,
    val flag: String?,          // verde / amarillo / rojo (semáforo)
    val tratamientos: List<TratamientoPaciente>,
    // Datos clínicos (para la pestaña Resumen).
    val email: String? = null,
    val talla: Int? = null,
    val peso: Double? = null,
    val fechaIngreso: String? = null,
    val alergias: String? = null,
    val medicacionActual: String? = null,
    val antecedentes: String? = null,
    val observaciones: String? = null,            // notas libres de recepción ("la hija paga por ella")
    val patologias: List<String> = emptyList(),   // síntomas/patologías (chips)
    val tipoPatologia: String? = null,            // rubro/tipo de los síntomas
    // Resumen clínico IA persistido (se genera async; se relee al abrir la ficha).
    val resumenIa: String? = null,
    val resumenIaFecha: String? = null,
    val resumenIaEstado: String? = null,          // generando | listo | error | null
    // Campos personalizados de la clínica: { campo_id -> valor en texto } (pacientes.campos_custom).
    val camposCustom: Map<String, String> = emptyMap(),
    // Apoderado (menores o adultos con representante). Reglas en [Apoderado].
    val fechaNacimiento: String? = null,
    val requiereApoderado: Boolean = false,
    val apoderadoNombre: String? = null,
    val apoderadoDni: String? = null,
    val apoderadoParentesco: String? = null,
    val apoderadoTelefono: String? = null,
    val apoderadoRecibeAvisos: Boolean = false,
    /** "Paciente de ejemplo" del asistente de inicio (pacientes.es_ejemplo): se marca "Ejemplo". */
    val esEjemplo: Boolean = false,
    /** 🏷️ Etiquetas para armar grupos (pacientes.etiquetas, 25/11/2026). */
    val etiquetas: List<String> = emptyList(),
) {
    /** Menor de edad (fecha de nacimiento o, si no hay, la edad guardada). */
    val esMenor: Boolean
        get() = Apoderado.esMenor(fechaNacimiento, edad)

    /** "Menor" / "Con apoderado" / null. */
    val badgeApoderado: String?
        get() = Apoderado.badge(esMenor, requiereApoderado)

    /** Lo necesita y le falta nombre o DNI del apoderado. */
    val faltaApoderado: Boolean
        get() = Apoderado.falta(Apoderado.necesita(esMenor, requiereApoderado), apoderadoNombre, apoderadoDni)

    /** Los datos del apoderado como los edita el formulario. */
    val datosApoderado: DatosApoderado
        get() = DatosApoderado(
            nombre = apoderadoNombre.orEmpty(), dni = apoderadoDni.orEmpty(),
            parentesco = apoderadoParentesco.orEmpty(), telefono = apoderadoTelefono.orEmpty(),
            requiere = requiereApoderado, recibeAvisos = apoderadoRecibeAvisos,
        )

    /** Tratamientos en curso (Activo). */
    val tratamientosActivos: List<TratamientoPaciente>
        get() = tratamientos.filter { it.estado == "Activo" }

    /** IMC calculado (si hay talla y peso). */
    val imc: Double?
        get() = if (talla != null && talla > 0 && peso != null) peso / ((talla / 100.0) * (talla / 100.0)) else null
}

/**
 * Lee pacientes (lista + ficha) directo de Supabase con la RLS de staff. Espeja el
 * SELECT de usePacientes (web): pacientes + tratamientos(procedimiento, terapeuta).
 * Las escrituras complejas (crear paciente/tratamiento, pagos) van por endpoints.
 */
/**
 * Los valores de los campos personalizados tipados según su definición
 * (booleano / número; "12,5" también es número). Antes `?.let { put } ?: put`
 * pisaba el número con el texto (put devuelve null la primera vez).
 */
fun jsonCamposCustom(campos: List<CampoPaciente>, valores: Map<String, String>): JsonObject = buildJsonObject {
    valores.forEach { (id, v) ->
        if (v.isBlank()) return@forEach
        when (campos.find { it.id == id }?.tipo) {
            "booleano" -> put(id, v == "true")
            "numero" -> {
                val n = v.replace(',', '.').toDoubleOrNull()
                if (n != null && n.isFinite()) put(id, n) else put(id, v)
            }
            else -> put(id, v)
        }
    }
}

object PacientesRepo {

    private val http = crearHttpClient()
    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    /**
     * ENCOLA un POST a un endpoint de staff (no lo envía directo).
     *
     * La operación se guarda primero en la cola local: sobrevive a la falta de
     * señal y al cierre de la app, y el Sincronizador la manda cuando hay red
     * (sin duplicar, gracias al idempotency_key que el servidor honra). Antes,
     * si la red fallaba, esto devolvía false y el registro SE PERDÍA sin rastro.
     *
     * Devuelve true = "quedó registrado" (localmente). El envío real puede ser
     * inmediato (con señal) o diferido.
     */
    private suspend fun postStaff(path: String, cuerpo: JsonObject): Boolean {
        val tipo = path.removePrefix("/api/staff/").replace('/', ':')
        return enviarOEncolar(tipo, path, cuerpo)
    }

    /** Como [postStaff], pero con el detalle del rechazo (sin mostrarlo): la pantalla decide. */
    private suspend fun postStaffDetalle(path: String, cuerpo: JsonObject): pe.saniape.app.data.offline.ResultadoEscritura {
        val tipo = path.removePrefix("/api/staff/").replace('/', ':')
        return pe.saniape.app.data.offline.enviarOEncolarDetalle(tipo, path, cuerpo)
    }

    /**
     * Crea el paciente en el servidor y devuelve su id REAL (el endpoint deduplica
     * por DNI, así que puede ser el de uno ya existente). null si no hubo conexión
     * o el servidor lo rechazó → el llamador encola.
     */
    private suspend fun crearPacienteEnServidor(cuerpo: JsonObject, idemKey: String): String? = try {
        val tk = token()
        if (tk == null) null else {
            val conClave = JsonObject(cuerpo + ("idempotency_key" to JsonPrimitive(idemKey)))
            val resp = http.post("${Supabase.SITE_URL}/api/staff/paciente/crear") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(conClave.toString())
            }
            if (resp.status != HttpStatusCode.OK) null
            else Json.parseToJsonElement(resp.bodyAsText()).jsonObject["id"]
                ?.let { (it as? JsonPrimitive)?.content }?.takeIf { it.isNotBlank() }
        }
    } catch (e: Exception) {
        null
    }

    private fun JsonObject.str(k: String): String? =
        (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
    private fun JsonObject.int(k: String): Int? =
        (this[k] as? JsonPrimitive)?.content?.toIntOrNull()
    private fun JsonObject.dbl(k: String): Double? =
        (this[k] as? JsonPrimitive)?.content?.toDoubleOrNull()
    private fun JsonObject.bool(k: String): Boolean? =
        (this[k] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

    /**
     * SELECT de la LISTA: solo lo que la tarjeta pinta (nombre, contacto, estado,
     * "N activos" y el procedimiento del primero) + `terapeuta_id`, que se usa
     * para el scope del profesional. El SELECT completo trae 4 niveles de joins
     * anidados —precios, especialidades del terapeuta, medicación, notas— que la
     * lista DESCARTA: medido en producción, 19 ms contra 0,8 ms por página
     * (2026-07-31). La ficha sigue usando el completo, que ahí sí hace falta.
     */
    private const val SELECT_LISTA = """
        id, nombre, dni, edad, fecha_nacimiento, requiere_apoderado, telefono, email, diagnostico, estado, flag, es_ejemplo, etiquetas,
        tratamientos:tratamientos(
            id, estado, terapeuta_id,
            procedimiento:procedimientos(nombre)
        )
    """

    private const val SELECT = """
        id, nombre, dni, edad, telefono, email, ocupacion, diagnostico, estado, flag,
        talla, peso, fecha_ingreso, alergias, medicacion_actual, antecedentes, observaciones, patologias, tipo_patologia,
        resumen_ia, resumen_ia_fecha, resumen_ia_estado, campos_custom,
        fecha_nacimiento, requiere_apoderado, apoderado_nombre, apoderado_dni, apoderado_parentesco,
        apoderado_telefono, apoderado_recibe_avisos, es_ejemplo, etiquetas,
        tratamientos:tratamientos(
            id, modalidad, estado, estado_pago, total_sesiones, sesiones_completadas,
            precio_paquete, precio_por_sesion, precio_acordado, terapeuta_id,
            cantidad_unidades, precio_unitario,
            diagnostico, medicacion, proximo_control, nota_recepcion, tecnicas_sugeridas,
            procedimiento_id, sesiones_base, cita_origen_id, no_volvio, motivo_cierre, cerrado_at,
            notas, motivo_precio,
            fecha_inicio, created_at, saldo_liberado_at, saldo_liberado_por, control_anclaje, control_indice, sede_id,
            ses_estados:sesiones!sesiones_tratamiento_id_fkey(id, estado, costo, numero, fecha),
            pagos_dev:pagos_tratamiento(sesion_id, monto),
            citas_estados:citas!citas_tratamiento_id_fkey(estado),
            ${TratamientoServicios.SELECT_LINEAS},
            procedimiento:procedimientos(nombre, especialidad_id, modo_cobro, precio, unidad_label, sesiones_auto, sesiones_intervalo_dias, especialidad:especialidades(nombre, usa_sesiones)),
            terapeuta:terapeutas(id, nombre, especialidades:terapeuta_especialidades(especialidad:especialidades(id, nombre)))
        )
    """

    /**
     * Los pacientes que un profesional ATIENDE aunque no sean suyos: los que
     * tienen alguna sesión o cita a su nombre.
     *
     * Hace falta porque un paciente puede repartirse entre dos profesionales
     * (6 sesiones con uno, 4 con otro, porque se complementan por especialidad)
     * y el tratamiento tiene UN solo responsable. Sin esto el segundo lo tenía
     * en su agenda pero no en Pacientes (caso DALU: Jorge Olivera, de
     * Katherine, atendido por Rodas — 2026-09-03).
     *
     * Camino VIEJO (una fila por sesión y por cita, hasta 3000 cada una): queda solo
     * de respaldo de [idsQueAtiende], cuando el servidor no responde como se espera.
     */
    private suspend fun pacientesQueAtiende(terapeutaId: String): Set<String> = try {
        val ids = mutableSetOf<String>()
        // Sesiones suyas → el paciente sale del tratamiento.
        Supabase.client.postgrest["sesiones"]
            .select(Columns.raw("tratamiento:tratamientos!inner(paciente_id)")) {
                filter { eq("terapeuta_id", terapeutaId) }
                limit(3000)
            }
            .decodeList<JsonObject>()
            .forEach { o -> (o["tratamiento"] as? JsonObject)?.str("paciente_id")?.let { ids.add(it) } }
        // Citas suyas (consultas/evaluaciones que no pasan por tratamiento).
        Supabase.client.postgrest["citas"]
            .select(Columns.list("paciente_id")) {
                filter { eq("terapeuta_id", terapeutaId) }
                limit(3000)
            }
            .decodeList<JsonObject>()
            .forEach { o -> o.str("paciente_id")?.let { ids.add(it) } }
        ids
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        // Sin red o si falla: no se cae la lista, solo se queda con el criterio
        // viejo (los tratamientos a su nombre).
        emptySet()
    }

    /**
     * Ids de los pacientes que [yo] atiende —responsable de un tratamiento, o con una
     * cita o una sesión a su nombre— pedidos al SERVIDOR con UNA fila por paciente
     * (no una por sesión/cita, como [pacientesQueAtiende]). Tres lecturas chicas en
     * paralelo. null = alguna respuesta no es confiable (ver [idsVerificados]): el
     * llamador cae al camino de siempre.
     */
    private suspend fun idsQueAtiende(yo: String): Set<String>? = coroutineScope {
        // Una fila por paciente con UNO de sus tratamientos / citas a mi nombre
        // (`!inner` + filtro embebido + `limit 1` embebido). Se trae el terapeuta_id
        // embebido para verificar que el filtro se aplicó.
        suspend fun porRelacion(embebido: String, ruta: String): Set<String>? {
            val filas = Supabase.client.postgrest["pacientes"]
                .select(Columns.raw("id, $embebido(terapeuta_id)")) {
                    filter { eq("$ruta.terapeuta_id", yo) }
                    limit(1, referencedTable = ruta)
                }
                .decodeList<JsonObject>()
            return idsVerificados(
                filas.map { o ->
                    FilaAtiende(o.str("id"), (o[ruta] as? JsonArray).orEmpty().map { (it as? JsonObject)?.str("terapeuta_id") })
                },
                yo,
            )
        }
        val responsable = async { porRelacion("tratamientos!inner", "tratamientos") }
        // `citas` llega por varias tablas que la referencian junto al paciente: el FK
        // explícito evita que el servidor la vea ambigua.
        val citas = async { porRelacion("citas!citas_paciente_id_fkey!inner", "citas") }
        // Sesiones: no tienen paciente_id, salen por su tratamiento (mismo FK que la ficha).
        val sesiones = async {
            val filas = Supabase.client.postgrest["pacientes"]
                .select(Columns.raw("id, tratamientos!inner(sesiones!sesiones_tratamiento_id_fkey!inner(terapeuta_id))")) {
                    filter { eq("tratamientos.sesiones.terapeuta_id", yo) }
                    limit(1, referencedTable = "tratamientos.sesiones")
                }
                .decodeList<JsonObject>()
            idsVerificados(
                filas.map { o ->
                    FilaAtiende(
                        o.str("id"),
                        (o["tratamientos"] as? JsonArray).orEmpty().flatMap { t ->
                            ((t as? JsonObject)?.get("sesiones") as? JsonArray).orEmpty().map { (it as? JsonObject)?.str("terapeuta_id") }
                        },
                    )
                },
                yo,
            )
        }
        val partes = listOf(responsable.await(), citas.await(), sesiones.await())
        if (partes.any { it == null }) null else partes.flatMap { it.orEmpty() }.toSet()
    }

    /** SELECT de la lista; sin teléfono ni correo para quien no los ve en ella. */
    private fun selectLista(conContacto: Boolean): String =
        if (conContacto) SELECT_LISTA else SELECT_LISTA.replace("telefono, email, ", "")

    /**
     * Ámbito propio para la lista: la petición sigue aunque quien la pidió se vaya (la
     * espera el siguiente, ver [PeticionesEnVuelo]), y el JSON se decodifica FUERA del
     * hilo de la pantalla — en un Android de gama baja, parsear cientos de pacientes en
     * el hilo principal era parte del "se congela".
     */
    private val listasEnVuelo = PeticionesEnVuelo<List<PacienteStaff>>(
        CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default),
    )

    /**
     * Lista de pacientes. [soloTerapeutaId] (scope del profesional vinculado): si no es
     * null, devuelve los pacientes que ATIENDE — responsable del tratamiento o con
     * sesiones/citas suyas. Se piden al servidor SOLO esos (antes bajaba toda la clínica
     * y filtraba en el teléfono: 609 pacientes en DALU para quedarse con los suyos).
     * [conContacto] = false no trae teléfono ni correo (la lista no se los muestra).
     * Dos pedidos iguales a la vez comparten la respuesta (ver [PeticionesEnVuelo]).
     */
    suspend fun listar(
        soloTerapeutaId: String? = null,
        /**
         * Pacientes por sede: solo los de esta sede (Admin/sin límite con una sede
         * elegida). Por defecto, la regla vigente de [SedeActiva]; null = todos.
         */
        sedeId: String? = SedeActiva.estado.value.sedePacientes,
        conContacto: Boolean = true,
        /** false = no sumarse a una petición en camino (se acaba de crear un paciente). */
        compartir: Boolean = true,
    ): List<PacienteStaff> {
        val clave = claveLista(soloTerapeutaId, sedeId)
        return listasEnVuelo.obtener("$clave|contacto=$conContacto", reutilizar = compartir) {
            medirEnDepuracion(
                if (soloTerapeutaId == null) "listar pacientes (clínica)" else "listar pacientes (profesional)",
                { "${it.size} pacientes" },
            ) {
                if (soloTerapeutaId == null) listarClinica(sedeId, conContacto, clave)
                else listarDelProfesional(soloTerapeutaId, sedeId, conContacto, clave)
            }
        }
    }

    /** Toda la clínica (quien gestiona pacientes): 1 consulta. */
    private suspend fun listarClinica(sedeId: String?, conContacto: Boolean, clave: String): List<PacienteStaff> {
        val filas = Supabase.client.postgrest["pacientes"]
            .select(Columns.raw(selectLista(conContacto))) {
                // En el SERVIDOR (no en memoria): la lista y la búsqueda solo ven esa sede.
                if (sedeId != null) filter { eq("sede_id", sedeId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<JsonObject>()
        // Se guarda para pintar al instante la próxima vez (ver `listarDeCache`).
        // Cada sede en su propia clave: nunca se pinta la lista de otra sede.
        runCatching {
            CacheLectura.guardar(clave, Json.encodeToString(JsonArray.serializer(), JsonArray(filas)))
        }
        return filas.map { mapear(it) }
    }

    /**
     * Los del profesional: 3 lecturas chicas en paralelo para saber QUÉ pacientes
     * atiende ([idsQueAtiende]) y luego solo esos, por tandas en paralelo
     * ([partirEnTandas]). Si las lecturas de ids no son confiables, el camino de
     * siempre ([listarDelProfesionalEnTelefono]): nunca se ve ni más ni menos.
     */
    private suspend fun listarDelProfesional(
        yo: String, sedeId: String?, conContacto: Boolean, clave: String,
    ): List<PacienteStaff> {
        val ids = try {
            idsQueAtiende(yo)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return listarDelProfesionalEnTelefono(yo, sedeId, conContacto, clave)
        val filas = coroutineScope {
            partirEnTandas(ids).map { tanda ->
                async {
                    Supabase.client.postgrest["pacientes"]
                        // created_at: el orden de la lista (más nuevos arriba) se rehace al juntar las tandas.
                        .select(Columns.raw("created_at, " + selectLista(conContacto))) {
                            filter {
                                isIn("id", tanda)
                                if (sedeId != null) eq("sede_id", sedeId)
                            }
                        }
                        .decodeList<JsonObject>()
                }
            }.awaitAll().flatten()
        }.sortedByDescending { it.str("created_at").orEmpty() }
        guardarListaDelProfesional(clave, filas, ids)
        return filas.map { mapear(it) }
    }

    /** Camino de siempre del profesional: toda la clínica + filtro en el teléfono. */
    private suspend fun listarDelProfesionalEnTelefono(
        yo: String, sedeId: String?, conContacto: Boolean, clave: String,
    ): List<PacienteStaff> {
        val filas = Supabase.client.postgrest["pacientes"]
            .select(Columns.raw(selectLista(conContacto))) {
                if (sedeId != null) filter { eq("sede_id", sedeId) }
                order("created_at", Order.DESCENDING)
            }
            .decodeList<JsonObject>()
        val atiende = pacientesQueAtiende(yo)
        guardarListaDelProfesional(clave, filas, atiende)
        return filas.map { mapear(it) }.filter { p ->
            p.id in atiende || p.tratamientos.any { it.terapeutaId == yo }
        }
    }

    /**
     * La lista del profesional en caché, con los ids que atiende al lado: `listarDeCache`
     * los necesita para filtrar igual cuando pinta sin red.
     */
    private fun guardarListaDelProfesional(clave: String, filas: List<JsonObject>, atiende: Set<String>) {
        runCatching {
            CacheLectura.guardar(clave, Json.encodeToString(JsonArray.serializer(), JsonArray(filas)))
            CacheLectura.guardar(
                "$clave:atiende",
                Json.encodeToString(JsonArray.serializer(), JsonArray(atiende.map { JsonPrimitive(it) })),
            )
        }
    }

    /**
     * La fila de LISTA de un paciente (al volver de su ficha con un cambio: basta con
     * releer esa, no la lista entera). null si ya no se ve (de baja en otra sede, fusionado…).
     */
    suspend fun filaLista(
        id: String,
        sedeId: String? = SedeActiva.estado.value.sedePacientes,
        conContacto: Boolean = true,
    ): PacienteStaff? = kotlinx.coroutines.withContext(Dispatchers.Default) {
        Supabase.client.postgrest["pacientes"]
            .select(Columns.raw(selectLista(conContacto))) {
                filter {
                    eq("id", id)
                    if (sedeId != null) eq("sede_id", sedeId)
                }
            }
            .decodeList<JsonObject>().firstOrNull()?.let { mapear(it) }
    }

    /**
     * Lo último que se vio, SIN tocar la red. La pantalla lo pinta al instante
     * mientras `listar()` trae lo actual por detrás: así nunca arranca en blanco.
     * Devuelve lista vacía si no hay nada guardado o si el formato cambió.
     */
    fun listarDeCache(
        soloTerapeutaId: String? = null,
        sedeId: String? = SedeActiva.estado.value.sedePacientes,
    ): List<PacienteStaff> = runCatching {
        val clave = claveLista(soloTerapeutaId, sedeId)
        val crudo = CacheLectura.leer(clave) ?: return emptyList()
        val filas = Json.parseToJsonElement(crudo).jsonArray.map { it.jsonObject }
        val pacientes = filas.map { mapear(it) }
        if (soloTerapeutaId == null) return@runCatching pacientes
        // Mismo criterio que `listar`: los que atiende + los que tiene a su nombre.
        val atiende = runCatching {
            val c = CacheLectura.leer("$clave:atiende")
                ?: return@runCatching emptySet<String>()
            Json.parseToJsonElement(c).jsonArray.mapNotNull { (it as? JsonPrimitive)?.content }.toSet()
        }.getOrDefault(emptySet())
        pacientes.filter { p ->
            p.id in atiende || p.tratamientos.any { it.terapeutaId == soloTerapeutaId }
        }
    }.getOrDefault(emptyList())

    /** Clave de la lista en caché. Sin filtro de sede, la de siempre (no invalida lo guardado). */
    private fun claveLista(soloTerapeutaId: String?, sedeId: String?): String =
        CacheLectura.claveListaPacientes(soloTerapeutaId) + (sedeId?.let { ":sede=$it" } ?: "")

    /** Un paciente por id (para la ficha). */
    suspend fun porId(id: String): PacienteStaff? {
        val o = Supabase.client.postgrest["pacientes"]
            .select(Columns.raw(SELECT)) { filter { eq("id", id) } }
            .decodeList<JsonObject>().firstOrNull() ?: return null
        return mapear(o)
    }

    /**
     * Actualiza datos del paciente desde la ficha (RLS de staff acota a su clínica).
     * Los campos con default null y [tocarExtra]=false NO se tocan (compat con llamadas
     * que solo editan lo esencial). Si [tocarExtra]=true, también escribe dni/email/
     * patologias/tipoPatologia (modal "Editar paciente" completo).
     */
    /** Busca el nombre en el padrón nacional por DNI (endpoint web con MaxFind). */
    suspend fun nombrePorDni(dni: String): String? = try {
        val tk = token() ?: return null
        val resp = http.get("${Supabase.SITE_URL}/api/dni/$dni") { header("Authorization", "Bearer $tk") }
        if (resp.status != HttpStatusCode.OK) null
        else {
            val o = Json.parseToJsonElement(resp.bodyAsText()) as? JsonObject
            val ok = (o?.get("success") as? JsonPrimitive)?.content == "true"
            if (ok) (o?.get("data") as? JsonObject)?.str("nombre_completo") else null
        }
    } catch (_: Exception) { null }

    /** Dedup: paciente EXISTENTE con ese DNI en la clínica (RLS aísla), o null. */
    suspend fun porDni(dni: String): PacienteStaff? = try {
        Supabase.client.postgrest["pacientes"]
            .select(Columns.raw(SELECT)) { filter { eq("dni", dni) } }
            .decodeList<JsonObject>().firstOrNull()?.let { mapear(it) }
    } catch (_: Exception) { null }

    /**
     * Crea un paciente (estado 'Nuevo' — arranca el flujo Consulta→Evaluación→…). Devuelve el
     * paciente creado (para abrir su ficha) o null si falló. El dedup por DNI se hace ANTES
     * (porDni) para ofrecer abrir el existente en vez de duplicar.
     */
    suspend fun crearPaciente(
        nombre: String, dni: String?, telefono: String?, edad: Int?, diagnostico: String?,
        // Alta COMPLETA (paridad con la web, 2026-09-02): la recepcionista registra
        // desde el celular y le faltaban campos. Todos opcionales.
        email: String? = null, ocupacion: String? = null,
        talla: Int? = null, peso: Double? = null,
        observaciones: String? = null, flag: String? = null,
        antecedentes: String? = null, alergias: String? = null,
        medicacionActual: String? = null, patologias: List<String> = emptyList(),
        tipoPatologia: String? = null,
        /** Apoderado (menores / adultos con representante). Vacío = no se envía. */
        apoderado: DatosApoderado = DatosApoderado(),
        /** YYYY-MM-DD. Se manda siempre: un alta sin señal que sincroniza mañana ingresó HOY. */
        fechaIngreso: String? = null,
        /** pacientes.tipo_documento ELEGIDO a mano (ver tipoDocumentoAGuardar); null = no se manda. */
        tipoDocumento: String? = null,
        /** "F" / "M" (curvas OMS de pediatría); null = no se manda (un servidor viejo lo ignora). */
        sexo: String? = null,
    ): PacienteStaff? {
        // Se ENCOLA contra /api/staff/paciente/crear (que hace dedup por DNI e
        // idempotencia) en vez de insertar directo: así no se pierde sin señal ni
        // se duplica al reintentar. Devolvemos ya un paciente con id temporal para
        // que la UI lo muestre al instante; al sincronizar se mapea al id real.
        fun kotlinx.serialization.json.JsonObjectBuilder.textoOpc(clave: String, v: String?) {
            v?.trim()?.takeIf { it.isNotBlank() }?.let { put(clave, it) }
        }
        val cuerpo = buildJsonObject {
            put("nombre", nombre.trim())
            textoOpc("dni", dni)
            textoOpc("tipo_documento", normalizarTipoDocumento(tipoDocumento))
            textoOpc("telefono", telefono)
            if (edad != null) put("edad", edad)
            textoOpc("diagnostico", diagnostico)
            textoOpc("email", email)
            textoOpc("ocupacion", ocupacion)
            if (talla != null && talla > 0) put("talla", talla)
            if (peso != null && peso > 0) put("peso", peso)
            textoOpc("observaciones", observaciones)
            textoOpc("flag", flag)
            textoOpc("antecedentes", antecedentes)
            textoOpc("alergias", alergias)
            textoOpc("medicacion_actual", medicacionActual)
            textoOpc("tipo_patologia", tipoPatologia)
            textoOpc("fecha_ingreso", fechaIngreso)
            sexoValido(sexo)?.let { put("sexo", it) }
            // Pacientes por sede: el paciente nace en la sede activa (la web hace lo mismo).
            val sedeNueva = SedeActiva.estado.value.let { sedeParaPacienteNuevo(it.pacientesPorSede, it.filtro?.sedeId) }
            if (sedeNueva != null) put("sede_id", sedeNueva)
            if (patologias.isNotEmpty()) {
                put("patologias", kotlinx.serialization.json.JsonArray(
                    patologias.mapNotNull { it.trim().takeIf { p -> p.isNotBlank() } }.map { JsonPrimitive(it) }))
            }
            // Apoderado: viaja en el alta (también sin señal, en la cola).
            if (apoderado.tieneAlgo) Apoderado.payload(apoderado).forEach { (k, v) -> put(k, v) }
        }

        // Con señal: se crea de verdad y devolvemos el paciente con su id REAL, así
        // la ficha funciona igual que siempre. Sin señal: id temporal + cola.
        val idemKey = nuevaIdemKey()
        // conIndicador: crear el paciente no pasa por enviarOEncolar, así que se
        // envuelve aquí para que también muestre el "Guardando…".
        val idReal = pe.saniape.app.ui.conIndicador {
            runCatching { crearPacienteEnServidor(cuerpo, idemKey) }.getOrNull()
        }
        if (idReal != null) {
            // Tutoriales: único punto que emite paciente_creado (con señal).
            pe.saniape.app.tutoriales.MotorTutoriales.tarea("paciente_creado")
            // El endpoint de alta puede no conocer aún las columnas del apoderado
            // (lista blanca): se escriben aparte, directo con la RLS del staff.
            if (apoderado.tieneAlgo) guardarApoderado(idReal, apoderado)
            // runCatching: el paciente YA se creó en el servidor. Si la relectura
            // falla (red intermitente), NO propagar el error — devolvemos el objeto
            // mínimo. Propagar haría que el usuario reintente y duplique.
            return runCatching { porId(idReal) }.getOrNull() ?: PacienteStaff(
                id = idReal, nombre = nombre.trim(),
                dni = dni?.trim()?.takeIf { it.isNotBlank() }, edad = edad,
                telefono = telefono?.trim()?.takeIf { it.isNotBlank() }, ocupacion = null,
                diagnostico = diagnostico?.trim()?.takeIf { it.isNotBlank() },
                estado = "Nuevo", flag = null, tratamientos = emptyList(),
            )
        }

        val idTmp = nuevoIdTemporal()
        ColaRepo.encolar(
            tipo = "paciente:crear",
            endpoint = "/api/staff/paciente/crear",
            payload = cuerpo,
            idTemporal = idTmp,
            idemKey = idemKey,
        )
        Toaster.exito("Paciente guardado — se registrará al volver la señal")
        // Tutoriales: encolado con éxito local también cuenta (contrato §1.4).
        pe.saniape.app.tutoriales.MotorTutoriales.tarea("paciente_creado")
        Sincronizador.disparar()
        return PacienteStaff(
            id = idTmp,
            nombre = nombre.trim(),
            dni = dni?.trim()?.takeIf { it.isNotBlank() },
            edad = edad,
            telefono = telefono?.trim()?.takeIf { it.isNotBlank() },
            ocupacion = null,
            diagnostico = diagnostico?.trim()?.takeIf { it.isNotBlank() },
            estado = "Nuevo",
            flag = null,
            tratamientos = emptyList(),
        )
    }

    suspend fun actualizarPaciente(
        id: String, nombre: String, telefono: String?, ocupacion: String?,
        edad: Int?, flag: String?, diagnostico: String?,
        dni: String? = null, email: String? = null,
        patologias: List<String>? = null, tipoPatologia: String? = null,
        talla: Int? = null, peso: Double? = null, observaciones: String? = null,
        tocarExtra: Boolean = false,
        /** null = no se toca el apoderado. */
        apoderado: DatosApoderado? = null,
        /** YYYY-MM-DD; null = no se toca (DALU 2026-10-07: corregir el ingreso). */
        fechaIngreso: String? = null,
        /** true = se escribe [tipoDocumento] (null lo limpia); false = no se toca. */
        tocarTipoDocumento: Boolean = false,
        tipoDocumento: String? = null,
    ): Boolean = try {
        Supabase.client.postgrest["pacientes"].update({
            set("nombre", nombre)
            set("telefono", telefono)
            set("ocupacion", ocupacion)
            set("edad", edad)
            if (flag != null) set("flag", flag)
            set("diagnostico", diagnostico)
            if (tocarExtra) {
                set("dni", dni?.trim()?.ifBlank { null })
                set("email", email?.trim()?.ifBlank { null })
                set("patologias", patologias ?: emptyList())
                set("tipo_patologia", tipoPatologia?.trim()?.ifBlank { null })
                set("talla", talla)
                set("peso", peso)
                set("observaciones", observaciones?.trim()?.ifBlank { null })
            }
            if (apoderado != null) setApoderado(apoderado)
            if (fechaIngreso != null) set("fecha_ingreso", fechaIngreso)
            if (tocarTipoDocumento) set("tipo_documento", normalizarTipoDocumento(tipoDocumento))
        }) { filter { eq("id", id) } }
        true
    } catch (_: Exception) { false }

    /**
     * Lo que rotula el documento de un paciente: su tipo (pacientes.tipo_documento),
     * su sede (para el país) y, si no tiene tipo y el documento no es un DNI, el
     * tipo de la filiación de la HC (como la web). Lecturas aparte, a prueba de
     * fallos (una base sin la columna devuelve todo null): el listado de
     * pacientes no depende de ellas.
     */
    suspend fun documentoDe(id: String, dni: String?): DocumentoPaciente {
        fun JsonObject.txt(k: String) = (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" && it.isNotBlank() }
        val fila = runCatching {
            Supabase.client.postgrest["pacientes"]
                .select(Columns.raw("tipo_documento, sede_id")) { filter { eq("id", id) } }
                .decodeList<JsonObject>().firstOrNull()
        }.getOrNull()
        val tipo = fila?.txt("tipo_documento")
        val d = dni?.trim().orEmpty()
        val tipoHc = if (tipo == null && d.isNotEmpty() && !(d.length == 8 && d.all { it.isDigit() })) runCatching {
            Supabase.client.postgrest["historias_clinicas"]
                .select(Columns.raw("tipo_documento")) { filter { eq("paciente_id", id) }; limit(1) }
                .decodeList<JsonObject>().firstOrNull()?.txt("tipo_documento")
        }.getOrNull() else null
        return DocumentoPaciente(tipo = tipo, tipoHc = tipoHc, sedeId = fila?.txt("sede_id"))
    }

    private fun io.github.jan.supabase.postgrest.query.PostgrestUpdate.setApoderado(d: DatosApoderado) {
        fun txt(k: String, v: String) = set(k, v.trim().ifBlank { null })
        txt("apoderado_nombre", d.nombre)
        txt("apoderado_dni", d.dni)
        txt("apoderado_parentesco", d.parentesco)
        txt("apoderado_telefono", d.telefono)
        set("requiere_apoderado", d.requiere)
        set("apoderado_recibe_avisos", d.recibeAvisos)
    }

    /** Escribe solo las columnas del apoderado (alta / reactivación). Nunca clinica_id. */
    suspend fun guardarApoderado(id: String, d: DatosApoderado): Boolean = try {
        Supabase.client.postgrest["pacientes"].update({ setApoderado(d) }) { filter { eq("id", id) } }
        true
    } catch (_: Exception) { false }

    /** Cambia el estado del paciente (dar de baja / reactivar). */
    suspend fun cambiarEstadoPaciente(id: String, estado: String): Boolean = try {
        Supabase.client.postgrest["pacientes"].update({ set("estado", estado) }) { filter { eq("id", id) } }
        true
    } catch (_: Exception) { false }

    /** Sesiones de un tratamiento (para la ficha), ordenadas por número desc. */
    suspend fun sesionesDe(tratamientoId: String): List<SesionFicha> {
        val filas = Supabase.client.postgrest["sesiones"]
            .select(Columns.raw(
                "id, numero, fecha, hora, estado, costo, notas, mejorias, rx_pendiente, duracion, motivo_estado, dolor_inicio, dolor_fin, terapeuta_id, " +
                    "terapeuta:terapeutas(nombre), pagos:pagos_tratamiento(id, fecha)"
            )) {
                filter { eq("tratamiento_id", tratamientoId) }
                order("numero", Order.DESCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            val pagosArr = o["pagos"] as? kotlinx.serialization.json.JsonArray
            val tienePago = pagosArr?.isNotEmpty() == true
            // Fecha del pago (la más antigua si hubiera varios): es la que decide si
            // ese cobro pudo entrar ya en un cierre de caja de un día anterior.
            val fechaDelPago = pagosArr
                ?.mapNotNull { (it as? JsonObject)?.str("fecha") }
                ?.minOrNull()
            val terNombre = (o["terapeuta"] as? JsonObject)?.str("nombre")
            SesionFicha(
                id = o.str("id") ?: return@mapNotNull null,
                numero = o.int("numero") ?: 0,
                fecha = o.str("fecha") ?: "",
                hora = o.str("hora"),
                estado = o.str("estado") ?: "Planificada",
                costo = o.dbl("costo"),
                notas = o.str("notas"),
                mejorias = o.str("mejorias"),
                rxPendiente = o.bool("rx_pendiente") == true,
                duracion = o.int("duracion"),
                terapeutaNombre = terNombre,
                motivoEstado = o.str("motivo_estado"),
                pagada = tienePago,
                fechaPago = fechaDelPago,
                dolorInicio = o.int("dolor_inicio"),
                dolorFin = o.int("dolor_fin"),
                terapeutaId = o.str("terapeuta_id"),
            )
        }
    }

    /** Cambia el estado de una sesión vía endpoint (sync cita + comisión + contador). */
    suspend fun cambiarEstadoSesion(
        sesionId: String, estado: String,
        motivo: String? = null, fecha: String? = null, hora: String? = null,
        notas: String? = null, mejorias: String? = null, rxPendiente: Boolean? = null,
        /** Odontología: ids de dientes_hallazgos hechos en esta sesión. null = no tocar el odontograma. */
        piezas: List<String>? = null,
    ): Boolean = postStaff("/api/staff/sesion/estado",
        cuerpoEstadoSesion(sesionId, estado, motivo, fecha, hora, notas, mejorias, rxPendiente, piezas, null))

    /** Como [cambiarEstadoSesion], con el detalle del rechazo (no lo muestra). */
    suspend fun cambiarEstadoSesionDetalle(
        sesionId: String, estado: String,
        motivo: String? = null, fecha: String? = null, hora: String? = null,
        notas: String? = null, mejorias: String? = null, rxPendiente: Boolean? = null,
        piezas: List<String>? = null,
        /** Fisioterapia: (dolor al entrar, al salir). null = no es fisio → no se manda nada. */
        eva: Pair<Int?, Int?>? = null,
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/sesion/estado",
        cuerpoEstadoSesion(sesionId, estado, motivo, fecha, hora, notas, mejorias, rxPendiente, piezas, eva))

    private fun cuerpoEstadoSesion(
        sesionId: String, estado: String, motivo: String?, fecha: String?, hora: String?,
        notas: String?, mejorias: String?, rxPendiente: Boolean?, piezas: List<String>?,
        eva: Pair<Int?, Int?>?,
    ): JsonObject = buildJsonObject {
        put("sesionId", sesionId)
        put("estado", estado)
        if (!motivo.isNullOrBlank()) put("motivo", motivo)
        if (!fecha.isNullOrBlank()) put("fecha", fecha)
        if (!hora.isNullOrBlank()) put("hora", hora)
        if (!notas.isNullOrBlank()) put("notas", notas)
        // mejorías: se manda siempre si no es null (cadena vacía = limpiar en el server)
        if (mejorias != null) put("mejorias", mejorias)
        // RX pendiente: columna propia en la BD (antes iba escondido como texto
        // dentro de la evolución, que ensuciaba la historia clínica).
        if (rxPendiente != null) put("rxPendiente", rxPendiente)
        // Solo sesiones DENTALES lo mandan (una lista vacía también: deja la sesión sin piezas).
        if (piezas != null) put("piezas", kotlinx.serialization.json.JsonArray(piezas.map { JsonPrimitive(it) }))
        // Fisioterapia (M1): EVA 0–10. Solo sesiones de fisio lo mandan. Un lado
        // vacío va como "" (limpiar): el servidor toma null como "no tocar".
        if (eva != null) {
            put("dolorInicio", eva.first?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
            put("dolorFin", eva.second?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
        }
    }

    /** Pagos registrados de un tratamiento (para la PagoCard de la ficha). */
    suspend fun pagosDe(tratamientoId: String): List<PagoFicha> {
        val filas = Supabase.client.postgrest["pagos_tratamiento"]
            .select(Columns.raw("id, monto, metodo, notas, fecha, saldo_tipo, saldo_uso_id, grupo_pago_id, sesion_id, sesion:sesiones(numero)")) {
                filter { eq("tratamiento_id", tratamientoId) }
                order("fecha", Order.DESCENDING)
            }
            .decodeList<JsonObject>()
        val pagos = filas.mapNotNull { o ->
            val numSes = ((o["sesion"] as? JsonObject)?.get("numero") as? JsonPrimitive)?.content?.toIntOrNull()
            PagoFicha(
                id = o.str("id") ?: return@mapNotNull null,
                monto = o.dbl("monto") ?: 0.0,
                metodo = o.str("metodo") ?: "Efectivo",
                notas = o.str("notas"),
                fecha = o.str("fecha") ?: "",
                numeroSesion = numSes,
                sesionId = o.str("sesion_id"),
                saldoTipo = o.str("saldo_tipo"),
                saldoUsoId = o.str("saldo_uso_id"),
                grupoPagoId = o.str("grupo_pago_id"),
            )
        }
        // "Saldo aplicado a <tratamiento>": el nombre del tratamiento del uso. UNA
        // lectura más, solo si este tratamiento dio saldo (casi nunca). Si falla,
        // la línea dice "otro tratamiento" (es adorno).
        val usos = pagos.filter { it.saldoTipo == SALDO_TIPO_CONSUMO }.mapNotNull { it.saldoUsoId }.distinct()
        if (usos.isEmpty()) return pagos
        val nombres = runCatching {
            Supabase.client.postgrest["pagos_tratamiento"]
                .select(Columns.raw("id, tratamiento:tratamientos(procedimiento:procedimientos(nombre))")) {
                    filter { isIn("id", usos) }
                }
                .decodeList<JsonObject>()
                .mapNotNull { o ->
                    val id = o.str("id") ?: return@mapNotNull null
                    val proc = ((o["tratamiento"] as? JsonObject)?.get("procedimiento") as? JsonObject)?.str("nombre")
                    id to (proc ?: "Tratamiento")
                }.toMap()
        }.getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it; emptyMap() }
        return pagos.map { p -> if (p.saldoTipo == SALDO_TIPO_CONSUMO) p.copy(destinoNombre = nombres[p.saldoUsoId]) else p }
    }

    /** Registra un pago vía endpoint (inserta pago + ingreso en caja + recalcula estado). */
    suspend fun registrarPago(
        tratamientoId: String, monto: Double, metodo: String,
        notas: String? = null, recordar: Boolean = false,
    ): Boolean = postStaff("/api/staff/pago/registrar", buildJsonObject {
        put("tratamientoId", tratamientoId)
        put("monto", monto)
        put("metodo", metodo)
        if (!notas.isNullOrBlank()) put("notas", notas)
        if (recordar) put("recordar", true)
    })

    /** Como [registrarPago], con el detalle del rechazo (p. ej. «más de lo que se debe»): la pantalla lo muestra. */
    suspend fun registrarPagoDetalle(
        tratamientoId: String, monto: Double, metodo: String, notas: String? = null,
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/pago/registrar", buildJsonObject {
        put("tratamientoId", tratamientoId)
        put("monto", monto)
        put("metodo", metodo)
        if (!notas.isNullOrBlank()) put("notas", notas)
    })

    /** Edita un pago (solo Admin): ajusta pago + movimiento + recalcula. */
    suspend fun editarPago(
        pagoId: String, monto: Double, metodo: String, notas: String? = null, fecha: String? = null,
    ): Boolean = postStaff("/api/staff/pago/editar", buildJsonObject {
        put("pagoId", pagoId)
        put("monto", monto)
        put("metodo", metodo)
        if (!notas.isNullOrBlank()) put("notas", notas)
        if (!fecha.isNullOrBlank()) put("fecha", fecha)
    })

    /** Borra un pago (solo Admin): elimina movimiento + pago + recalcula. */
    suspend fun borrarPago(pagoId: String): Boolean =
        postStaff("/api/staff/pago/borrar", buildJsonObject { put("pagoId", pagoId) })

    // ── Acciones de sesión (editar/revertir/borrar/reasignar) vía endpoint accion ──
    private suspend fun accionSesion(cuerpo: JsonObject): Boolean =
        postStaff("/api/staff/sesion/accion", cuerpo)

    suspend fun editarSesion(
        sesionId: String, fecha: String, hora: String?, duracion: Int, costo: Double?, notas: String?,
    ): Boolean = accionSesion(buildJsonObject {
        put("accion", "editar"); put("sesionId", sesionId)
        put("fecha", fecha); put("duracion", duracion)
        if (!hora.isNullOrBlank()) put("hora", hora)
        if (costo != null) put("costo", costo)
        // null = no se tocan (sin 'historia_clinica' no se ven ni se mandan); "" las borra.
        if (notas != null) put("notas", notas.trim())
    })

    /**
     * Corrección del ADMIN sobre una sesión del historial (completada / tratamiento
     * cerrado / ficha de baja). El servidor valida el rol; no cambia estados ni pagos
     * (el costo es solo el de la sesión, sin tocar el cobro ni la caja). Lo que va en
     * null no se toca ("" = limpiar notas/mejorías). Sin 'historia_clinica' las notas
     * van en null: no se ven, así que no se mandan.
     */
    suspend fun corregirSesion(
        sesionId: String, fecha: String, hora: String?, duracion: Int, costo: Double?,
        notas: String?, mejorias: String?, dolorInicio: Int?, dolorFin: Int?, conEva: Boolean,
        terapeutaId: String?,
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/sesion/accion", buildJsonObject {
        put("accion", "corregir"); put("sesionId", sesionId)
        put("fecha", fecha); put("duracion", duracion)
        if (!hora.isNullOrBlank()) put("hora", hora)
        if (costo != null) put("costo", costo) else put("costo", kotlinx.serialization.json.JsonNull)
        if (notas != null) put("notas", notas)
        if (mejorias != null) put("mejorias", mejorias)
        if (conEva) {
            // El servidor toma null como "no tocar": para vaciar la EVA se manda "".
            put("dolorInicio", dolorInicio?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
            put("dolorFin", dolorFin?.let { JsonPrimitive(it) } ?: JsonPrimitive(""))
        }
        if (!terapeutaId.isNullOrBlank()) put("terapeutaId", terapeutaId)
    })

    suspend fun revertirSesion(sesionId: String): Boolean = accionSesion(buildJsonObject {
        put("accion", "revertir"); put("sesionId", sesionId)
    })

    suspend fun borrarSesion(sesionId: String, borrarPagos: Boolean): Boolean = accionSesion(buildJsonObject {
        put("accion", "borrar"); put("sesionId", sesionId); put("borrarPagos", borrarPagos)
    })

    suspend fun reasignarSesion(sesionId: String, terapeutaId: String): Boolean = accionSesion(buildJsonObject {
        put("accion", "reasignar"); put("sesionId", sesionId); put("terapeutaId", terapeutaId)
    })

    /** Como [cobrarSesion], con el detalle del rechazo (no lo muestra): para reintentar SOLO el cobro. */
    suspend fun cobrarSesionDetalle(
        tratamientoId: String, sesionId: String, monto: Double, metodo: String, notas: String? = null,
        /**
         * Día del cobro: el del momento en que se actúa (Lima), no el del envío.
         * null = no se manda y el servidor usa el día de la SESIÓN si ya pasó y su
         * caja sigue abierta (decisión 22/11/2026; caso real Centro OMER 29/11).
         */
        fecha: String? = hoyClinicaIso(),
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/pago/registrar", buildJsonObject {
        put("tratamientoId", tratamientoId)
        put("sesionId", sesionId)
        put("monto", monto)
        put("metodo", metodo)
        if (fecha != null) put("fecha", fecha)
        if (!notas.isNullOrBlank()) put("notas", notas)
    })

    /** Cobrar una sesión (pago vinculado a la sesión) — reusa el endpoint de pago. */
    suspend fun cobrarSesion(
        tratamientoId: String, sesionId: String, monto: Double, metodo: String, notas: String? = null,
        fecha: String = hoyClinicaIso(),
    ): Boolean = postStaff("/api/staff/pago/registrar", buildJsonObject {
        put("tratamientoId", tratamientoId)
        put("sesionId", sesionId)
        put("monto", monto)
        put("metodo", metodo)
        put("fecha", fecha)
        if (!notas.isNullOrBlank()) put("notas", notas)
    })

    /** Profesionales activos (para reasignar). */
    suspend fun terapeutasActivos(): List<RefNombre> {
        val filas = Supabase.client.postgrest["terapeutas"]
            .select(Columns.list("id, nombre, estado")) {
                filter { eq("estado", "Activo") }
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { RefNombre(it.str("id") ?: return@mapNotNull null, it.str("nombre") ?: "Profesional") }
    }

    // ── Acciones de tratamiento (crear/editar/ampliar/estado) vía endpoint accion ──
    private suspend fun accionTratamiento(cuerpo: JsonObject): Boolean =
        postStaff("/api/staff/tratamiento/accion", cuerpo)

    suspend fun crearTratamiento(
        pacienteId: String, procedimientoId: String, terapeutaId: String?, modalidad: String,
        totalSesiones: Int?, precioPaquete: Double?, precioPorSesion: Double?, precioAcordado: Double?,
        diagnostico: String?, citaOrigenId: String? = null, medicacion: String? = null, proximoControl: String? = null,
        // Modalidad Unidades (injerto capilar, botox…): cantidad × precio unitario.
        cantidadUnidades: Int? = null, precioUnitario: Double? = null,
        // Técnicas sugeridas por sesión (de la plantilla): precargan el completar sesión.
        tecnicasSugeridas: String? = null,
        // Campaña aplicada, motivo del descuento y fecha de inicio (paridad web 2026-09-02).
        campaniaId: String? = null, motivoPrecio: String? = null, fechaInicio: String? = null,
        // Odontología: los hallazgos del odontograma que originan este
        // tratamiento. Los ata el SERVIDOR, así funciona también desde la cola
        // offline sin que la app necesite el id del tratamiento nuevo.
        hallazgoIds: List<String> = emptyList(),
        // Primera sesión en el mismo paso (servidor: lib/primera-sesion.ts). null = no.
        primeraFecha: String? = null, primeraHora: String? = null,
    ): Boolean = accionTratamiento(cuerpoCrearTratamiento(pacienteId = pacienteId, procedimientoId = procedimientoId, terapeutaId = terapeutaId, modalidad = modalidad, totalSesiones = totalSesiones, precioPaquete = precioPaquete, precioPorSesion = precioPorSesion, precioAcordado = precioAcordado, diagnostico = diagnostico, citaOrigenId = citaOrigenId, medicacion = medicacion, proximoControl = proximoControl, cantidadUnidades = cantidadUnidades, precioUnitario = precioUnitario, tecnicasSugeridas = tecnicasSugeridas, campaniaId = campaniaId, motivoPrecio = motivoPrecio, fechaInicio = fechaInicio, hallazgoIds = hallazgoIds, primeraFecha = primeraFecha, primeraHora = primeraHora))

    /**
     * Como [crearTratamiento], pero con el detalle (no muestra el rechazo): quien
     * llama lee el `id` del tratamiento creado (para ofrecer agendar su primera
     * cita) o, si quedó en la cola offline, sabe que aún no lo hay.
     */
    suspend fun crearTratamientoDetalle(cuerpo: JsonObject): pe.saniape.app.data.offline.ResultadoEscritura =
        postStaffDetalle("/api/staff/tratamiento/accion", cuerpo)

    /**
     * El cuerpo de `accion: crear` (una sola fuente): lo usa [crearTratamiento]
     * (con la cola offline) y la evaluación psicológica, que lo manda directo
     * porque necesita el `id` del tratamiento creado para atarlo al plan.
     */
    internal fun cuerpoCrearTratamiento(
        pacienteId: String, procedimientoId: String, terapeutaId: String?, modalidad: String,
        totalSesiones: Int?, precioPaquete: Double?, precioPorSesion: Double?, precioAcordado: Double?,
        diagnostico: String?, citaOrigenId: String? = null, medicacion: String? = null, proximoControl: String? = null,
        // Modalidad Unidades (injerto capilar, botox…): cantidad × precio unitario.
        cantidadUnidades: Int? = null, precioUnitario: Double? = null,
        // Técnicas sugeridas por sesión (de la plantilla): precargan el completar sesión.
        tecnicasSugeridas: String? = null,
        // Campaña aplicada, motivo del descuento y fecha de inicio (paridad web 2026-09-02).
        campaniaId: String? = null, motivoPrecio: String? = null, fechaInicio: String? = null,
        // Odontología: los hallazgos del odontograma que originan este
        // tratamiento. Los ata el SERVIDOR, así funciona también desde la cola
        // offline sin que la app necesite el id del tratamiento nuevo.
        hallazgoIds: List<String> = emptyList(),
        // Primera sesión en el mismo paso (servidor: lib/primera-sesion.ts). null = no.
        primeraFecha: String? = null, primeraHora: String? = null,
        servicios: List<LineaServicio> = emptyList(),
        /** Plan creado con la evaluación sin completar: el servidor avisa al profesional (20/11/2026). */
        avisarEvaluacionPendiente: Boolean = false,
        /** ¿Quién cerró la venta del paquete? null = la que atiende (no viaja). */
        vendidoPor: String? = null,
    ): JsonObject = buildJsonObject {
        put("accion", "crear"); put("pacienteId", pacienteId); put("procedimientoId", procedimientoId)
        if (avisarEvaluacionPendiente) put("avisarEvaluacionPendiente", true)
        if (!primeraFecha.isNullOrBlank()) put("primeraSesion", buildJsonObject {
            put("fecha", primeraFecha); put("hora", primeraHora ?: "09:00")
        })
        if (terapeutaId != null) put("terapeutaId", terapeutaId)
        if (!vendidoPor.isNullOrBlank()) put("vendidoPor", vendidoPor)
        put("modalidad", modalidad)
        if (totalSesiones != null) put("totalSesiones", totalSesiones)
        if (precioPaquete != null) put("precioPaquete", precioPaquete)
        if (precioPorSesion != null) put("precioPorSesion", precioPorSesion)
        if (precioAcordado != null) put("precioAcordado", precioAcordado)
        if (cantidadUnidades != null) put("cantidadUnidades", cantidadUnidades)
        if (precioUnitario != null) put("precioUnitario", precioUnitario)
        if (!diagnostico.isNullOrBlank()) put("diagnostico", diagnostico)
        if (!citaOrigenId.isNullOrBlank()) put("citaOrigenId", citaOrigenId)
        if (!medicacion.isNullOrBlank()) put("medicacion", medicacion)
        if (!proximoControl.isNullOrBlank()) put("proximoControl", proximoControl)
        if (!tecnicasSugeridas.isNullOrBlank()) put("tecnicasSugeridas", tecnicasSugeridas)
        if (!campaniaId.isNullOrBlank()) put("campaniaId", campaniaId)
        if (!motivoPrecio.isNullOrBlank()) put("motivoPrecio", motivoPrecio)
        if (!fechaInicio.isNullOrBlank()) put("fechaInicio", fechaInicio)
        if (hallazgoIds.isNotEmpty()) {
            put("hallazgoIds", kotlinx.serialization.json.JsonArray(hallazgoIds.map { JsonPrimitive(it) }))
        }
        // Varios servicios (2+): el servidor pone el principal y el total.
        if (servicios.size > 1) put("servicios", jsonLineas(servicios))
    }

    suspend fun editarTratamiento(
        tratamientoId: String, totalSesiones: Int?, precioPaquete: Double?,
        precioPorSesion: Double?, precioAcordado: Double?,
        // Solo Consulta (sin sesiones): datos clínicos editables. "" limpia, null = no tocar.
        diagnostico: String? = null, medicacion: String? = null, proximoControl: String? = null,
        // Modalidad Unidades: cantidad × precio unitario.
        cantidadUnidades: Int? = null, precioUnitario: Double? = null,
        // Pago único sin atender: la lista COMPLETA de servicios (1 = vuelve a ser de
        // un servicio). null = no se tocan. El servidor rechaza si ya se atendió.
        servicios: List<LineaServicio>? = null,
    ): Boolean = accionTratamiento(buildJsonObject {
        put("accion", "editar"); put("tratamientoId", tratamientoId)
        if (servicios != null) put("servicios", jsonLineas(servicios))
        if (totalSesiones != null) put("totalSesiones", totalSesiones)
        if (precioPaquete != null) put("precioPaquete", precioPaquete)
        if (precioPorSesion != null) put("precioPorSesion", precioPorSesion)
        if (precioAcordado != null) put("precioAcordado", precioAcordado)
        if (cantidadUnidades != null) put("cantidadUnidades", cantidadUnidades)
        if (precioUnitario != null) put("precioUnitario", precioUnitario)
        if (diagnostico != null) put("diagnostico", diagnostico)
        if (medicacion != null) put("medicacion", medicacion)
        if (proximoControl != null) put("proximoControl", proximoControl)
    })

    /**
     * Corrección del ADMIN sobre un tratamiento del historial o de una ficha de baja
     * (el servidor valida el rol). `valores` en snake_case, como el formulario web:
     * lo que no va no se toca. Conserva el estado (un Alta sigue en Alta) y, si cambia
     * el precio, solo recalcula estado_pago (sin tocar pagos ni caja).
     */
    suspend fun corregirTratamiento(tratamientoId: String, valores: JsonObject): pe.saniape.app.data.offline.ResultadoEscritura =
        postStaffDetalle("/api/staff/tratamiento/accion", buildJsonObject {
            put("accion", "corregir"); put("tratamientoId", tratamientoId); put("valores", valores)
        })

    suspend fun cambiarEstadoTratamiento(tratamientoId: String, estado: String): Boolean =
        accionTratamiento(buildJsonObject {
            put("accion", "estado"); put("tratamientoId", tratamientoId); put("estado", estado)
        })

    /**
     * SERVICIO ÚNICO (blanqueamiento/profilaxis): registrar la atención — marca el tratamiento
     * Completado y ACUMULA la nota de "qué se hizo" en sus notas (server-side, mismo resultado
     * que la ficha web). El cobro opcional va aparte por registrarPago (pago + kardex + recálculo).
     */
    suspend fun registrarServicio(
        tratamientoId: String, nota: String?,
        /**
         * ¿El cobro va aparte (registrarPago)? El servidor, si completa la cita del
         * servicio, NO la auto-cobra en ese caso: un solo cobro, nunca dos.
         */
        conPago: Boolean,
    ): pe.saniape.app.data.offline.ResultadoEscritura =
        postStaffDetalle("/api/staff/tratamiento/accion", buildJsonObject {
            put("accion", "estado"); put("tratamientoId", tratamientoId); put("estado", "Completado")
            put("conPago", conPago)
            if (!nota.isNullOrBlank()) put("notaAtencion", nota.trim())
        })

    /** SERVICIO ÚNICO: revertir el servicio realizado (vuelve a Activo; el pago se conserva). */
    suspend fun revertirServicio(tratamientoId: String): Boolean =
        cambiarEstadoTratamiento(tratamientoId, "Activo")

    /**
     * Fisioterapia (M4) · "No volvió": cierra el tratamiento abandonado (Suspendido +
     * no_volvio) con motivo y fecha; opcionalmente cancela lo futuro. Misma acción
     * canónica que la ficha web (`marcarNoVolvioAccion`). Reactivar = estado Activo.
     */
    suspend fun marcarNoVolvio(
        tratamientoId: String, motivo: String, detalle: String?, fecha: String, cancelarFuturas: Boolean,
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/tratamiento/accion", buildJsonObject {
        put("accion", "no_volvio"); put("tratamientoId", tratamientoId)
        put("motivo", motivo)
        if (!detalle.isNullOrBlank()) put("detalle", detalle.trim())
        put("fecha", fecha)
        put("cancelarFuturas", cancelarFuturas)
    })

    suspend fun ampliarTratamiento(tratamientoId: String, sesionesExtra: Int, montoExtra: Double, nota: String?): Boolean =
        accionTratamiento(buildJsonObject {
            put("accion", "ampliar"); put("tratamientoId", tratamientoId)
            put("sesionesExtra", sesionesExtra); put("montoExtra", montoExtra)
            if (!nota.isNullOrBlank()) put("nota", nota)
        })

    /**
     * Como [ampliarTratamiento], con el detalle (sin mostrar el rechazo): «＋ Ampliar
     * tratamiento anterior» de la cita necesita saber si quedó en la cola (sin red)
     * para no atar la cita a un tratamiento que todavía no se amplió.
     */
    suspend fun ampliarTratamientoDetalle(
        tratamientoId: String, sesionesExtra: Int, montoExtra: Double, nota: String?,
    ): pe.saniape.app.data.offline.ResultadoEscritura = postStaffDetalle("/api/staff/tratamiento/accion", buildJsonObject {
        put("accion", "ampliar"); put("tratamientoId", tratamientoId)
        put("sesionesExtra", sesionesExtra); put("montoExtra", montoExtra)
        if (!nota.isNullOrBlank()) put("nota", nota)
    })

    /** Crear una sesión para un tratamiento (reusa el endpoint de crear cita tipo Sesión). */
    suspend fun crearSesion(
        pacienteId: String, tratamientoId: String, terapeutaId: String?,
        fecha: String, hora: String,
        duracion: Int = 45, estado: String = "Planificada",
        costo: Double? = null, notas: String? = null,
    ): Boolean {
        // Multisede: la sesión va a la sede "de origen" del tratamiento (la de su
        // última cita con sede), como la web (useSesiones). Si no hay, la sede
        // activa. Sin multisede no se consulta nada y el cuerpo es el de siempre.
        val sedeId = if (!SedeActiva.estado.value.multiSede) null
            else SedesAgendaRepo.sedeUltimaCitaTratamiento(tratamientoId)
                ?.takeIf { s -> SedeActiva.estado.value.sedes.any { it.id == s } }
                ?: SedeActiva.filtro?.sedeId
        return crearSesionCuerpo(pacienteId, tratamientoId, terapeutaId, fecha, hora, duracion, estado, costo, notas, sedeId)
    }

    private suspend fun crearSesionCuerpo(
        pacienteId: String, tratamientoId: String, terapeutaId: String?,
        fecha: String, hora: String, duracion: Int, estado: String,
        costo: Double?, notas: String?, sedeId: String?,
    ): Boolean = postStaff("/api/staff/cita/crear", buildJsonObject {
        if (sedeId != null) put("sedeId", sedeId)
        put("pacienteId", pacienteId); put("tipo", "Sesión")
        put("tratamientoId", tratamientoId); put("fecha", fecha); put("hora", hora)
        if (terapeutaId != null) put("terapeutaId", terapeutaId)
        put("duracion", duracion)
        put("estadoSesion", estado)
        if (costo != null) put("costo", costo)
        if (!notas.isNullOrBlank()) put("notas", notas)
    })

    /** Procedimientos activos (con especialidad + usa_sesiones + precios + tarifarios). */
    /** Plantillas de tratamiento activas de la clínica (RLS aísla), más usadas primero. */
    suspend fun plantillas(): List<PlantillaRef> {
        val filas = Supabase.client.postgrest["plantillas_tratamiento"]
            .select(Columns.raw(
                "id, nombre, procedimiento_id, terapeuta_id, modalidad, total_sesiones, " +
                    "precio_paquete, precio_por_sesion, cantidad_unidades, precio_unitario, " +
                    "diagnostico, tecnicas_sesion, indicaciones, control_dias, usos"
            )) {
                filter { eq("estado", "Activo") }
                order("usos", Order.DESCENDING)
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            PlantillaRef(
                id = o.str("id") ?: return@mapNotNull null,
                nombre = o.str("nombre") ?: "Plantilla",
                procedimientoId = o.str("procedimiento_id"),
                terapeutaId = o.str("terapeuta_id"),
                modalidad = o.str("modalidad"),
                totalSesiones = o.int("total_sesiones"),
                precioPaquete = o.dbl("precio_paquete"),
                precioPorSesion = o.dbl("precio_por_sesion"),
                cantidadUnidades = o.int("cantidad_unidades"),
                precioUnitario = o.dbl("precio_unitario"),
                diagnostico = o.str("diagnostico"),
                tecnicasSesion = o.str("tecnicas_sesion"),
                indicaciones = o.str("indicaciones"),
                controlDias = o.int("control_dias"),
            )
        }
    }

    /**
     * Cuenta un uso de la plantilla (ordena "más usadas primero"). Se llama SOLO
     * tras crear el tratamiento. Primero la RPC atómica del servidor
     * ([RPC_USO_PLANTILLA], `usos = usos + 1` en un UPDATE: dos creaciones a la
     * vez no se pisan); si la base aún no la tiene, el camino de antes (leer y
     * escribir). Nunca muestra error: es solo un orden de la lista.
     */
    suspend fun contarUsoPlantilla(plantillaId: String) {
        try {
            Supabase.client.postgrest.rpc(RPC_USO_PLANTILLA, buildJsonObject { put("p_id", plantillaId) })
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (esFaltaFuncion(e.message)) contarUsoPlantillaLegacy(plantillaId)
        }
    }

    private suspend fun contarUsoPlantillaLegacy(plantillaId: String) {
        runCatching {
            val actual = Supabase.client.postgrest["plantillas_tratamiento"]
                .select(Columns.raw("usos")) { filter { eq("id", plantillaId) } }
                .decodeList<JsonObject>().firstOrNull()?.int("usos") ?: 0
            Supabase.client.postgrest["plantillas_tratamiento"].update(
                { set("usos", actual + 1) }
            ) { filter { eq("id", plantillaId) } }
        }
    }

    /**
     * Multisede: precios y servicios apagados de UNA sede (`sede_procedimientos`).
     * Mapa servicio → (precio propio o null = el del servicio, activo). Vacío si
     * la sede no configuró nada o no se pudo leer (se usa el precio del servicio).
     */
    suspend fun serviciosDeSede(sedeId: String): Map<String, Pair<Double?, Boolean>> = runCatching {
        Supabase.client.postgrest["sede_procedimientos"]
            .select(Columns.raw("procedimiento_id, precio, activo")) { filter { eq("sede_id", sedeId) } }
            .decodeList<JsonObject>()
            .mapNotNull { o ->
                val pid = o.str("procedimiento_id") ?: return@mapNotNull null
                pid to (o.dbl("precio") to (o.bool("activo") ?: true))
            }.toMap()
    }.getOrDefault(emptyMap())

    /** Sede de una cita (la de origen decide la sede del tratamiento). null = sin sede / no se pudo leer. */
    suspend fun sedeDeCita(citaId: String): String? = runCatching {
        Supabase.client.postgrest["citas"]
            .select(Columns.raw("sede_id")) { filter { eq("id", citaId) } }
            .decodeList<JsonObject>().firstOrNull()?.str("sede_id")
    }.getOrNull()

    /**
     * Horario de atención crudo (JSON): el propio de la sede si tiene, si no el de
     * la clínica (`configuracion.horarios_atencion`). null = nada guardado / sin
     * señal (rige el de por defecto).
     */
    suspend fun horarioAtencionCrudo(sedeId: String?): String? {
        if (sedeId != null) runCatching {
            Supabase.client.postgrest["sedes"]
                .select(Columns.raw("horarios_atencion")) { filter { eq("id", sedeId) } }
                .decodeList<JsonObject>().firstOrNull()?.get("horarios_atencion")
        }.getOrNull()?.let { v ->
            val txt = (v as? JsonPrimitive)?.content?.takeIf { it != "null" } ?: v.toString().takeIf { it != "null" }
            if (!txt.isNullOrBlank()) return txt
        }
        return runCatching {
            Supabase.client.postgrest["configuracion"]
                .select(Columns.list("valor")) { filter { eq("clave", "horarios_atencion") } }
                .decodeList<JsonObject>().firstOrNull()?.str("valor")
        }.getOrNull()
    }

    /** Sede del tratamiento (la pone el servidor al crearlo). null = sin sede / no se pudo leer. */
    suspend fun sedeDeTratamiento(tratamientoId: String): String? = runCatching {
        Supabase.client.postgrest["tratamientos"]
            .select(Columns.raw("sede_id")) { filter { eq("id", tratamientoId) } }
            .decodeList<JsonObject>().firstOrNull()?.str("sede_id")
    }.getOrNull()

    /** Definiciones de campos personalizados del paciente (por clínica, RLS aísla). */
    /** Ids de los pacientes «En tratamiento» sin nada en curso (RPC `pacientes_terminaron_sin_alta`). Si falla, vacío. */
    // ── 🏷️ Etiquetas y filtros por especialidad / diagnóstico (FISIOSALUD, 25/11/2026; como la web) ──

    /** Guarda las etiquetas del paciente (la RLS acota la clínica). */
    suspend fun guardarEtiquetas(pacienteId: String, etiquetas: List<String>): Boolean = try {
        Supabase.client.postgrest["pacientes"].update({ set("etiquetas", etiquetas) }) { filter { eq("id", pacienteId) } }
        true
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }

    /**
     * 🏷️ Etiquetar en lote (INHALA 07/12/2026, gemelo de components/pacientes/EtiquetarLote):
     * RPC etiquetar_pacientes — agrega (o quita) sin pisar lo que cada ficha ya tiene; la RLS
     * decide qué fichas se tocan. De a 1 000 ids. Devuelve (cuántas fichas cambiaron, si
     * terminó bien); si falla a mitad, lo hecho queda hecho y se dice cuántas iban.
     */
    suspend fun etiquetarLote(ids: List<String>, etiqueta: String, quitar: Boolean): Pair<Int, Boolean> {
        var cambiados = 0
        for (tanda in ids.chunked(1000)) {
            val ok = try {
                val r = Supabase.client.postgrest.rpc("etiquetar_pacientes", kotlinx.serialization.json.buildJsonObject {
                    put("p_ids", kotlinx.serialization.json.JsonArray(tanda.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    put("p_etiqueta", kotlinx.serialization.json.JsonPrimitive(etiqueta))
                    put("p_quitar", kotlinx.serialization.json.JsonPrimitive(quitar))
                }).decodeAs<kotlinx.serialization.json.JsonElement>()
                cambiados += (r as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toInt() ?: 0
                true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }
            if (!ok) return cambiados to false
        }
        return cambiados to true
    }

    /** Las etiquetas que ya usa la clínica (para sugerir y no partir un grupo en dos). */
    suspend fun etiquetasClinica(): List<String> = runCatching {
        Supabase.client.postgrest.rpc("etiquetas_de_pacientes").decodeList<JsonObject>().mapNotNull { it.str("etiqueta") }
    }.getOrDefault(emptyList())

    /**
     * Los atendidos en esa especialidad (por sus citas), como el `citas_esp:citas!inner` de la web.
     * Por páginas de 1000 (el tope del servidor). null = no se pudo leer.
     */
    suspend fun idsPorEspecialidad(especialidadId: String): Set<String>? = try {
        val ids = mutableSetOf<String>()
        var desde = 0L
        while (true) {
            val filas = Supabase.client.postgrest["pacientes"]
                .select(Columns.raw("id, citas_esp:citas!inner(id)")) {
                    filter { eq("citas_esp.especialidad_id", especialidadId) }
                    range(desde, desde + 999)
                }.decodeList<JsonObject>()
            filas.mapNotNullTo(ids) { it.str("id") }
            if (filas.size < 1000) break
            desde += 1000
        }
        ids
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }

    /**
     * «¿En qué sesión van?» (07/12/2026, gemelo del filtro de la web): los pacientes con un
     * tratamiento ACTIVO con sesiones y exactamente [completadas] hechas (el «3/10» de la
     * barrita). Por páginas de 1000. null = no se pudo leer.
     */
    /**
     * Los tratamientos ACTIVOS con sesiones (paciente, sesiones completadas): de
     * acá salen las opciones del filtro «¿en qué sesión van?». Paginado (la base
     * corta en 1 000). null = no se pudo leer.
     */
    suspend fun sesionesEnCurso(): List<Pair<String?, Int?>>? = try {
        val filas = mutableListOf<Pair<String?, Int?>>()
        var desde = 0L
        while (desde < 20_000) {
            val lote = Supabase.client.postgrest["tratamientos"]
                .select(Columns.list("paciente_id, sesiones_completadas")) {
                    filter { eq("estado", "Activo"); gt("total_sesiones", 0) }
                    order("id", Order.ASCENDING)
                    range(desde, desde + 999)
                }.decodeList<JsonObject>()
            lote.mapTo(filas) { it.str("paciente_id") to it.str("sesiones_completadas")?.toDoubleOrNull()?.toInt() }
            if (lote.size < 1000) break
            desde += 1000
        }
        filas
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }

    suspend fun idsPorSesion(completadas: Int): Set<String>? = try {
        val ids = mutableSetOf<String>()
        var desde = 0L
        while (true) {
            val filas = Supabase.client.postgrest["tratamientos"]
                .select(Columns.list("paciente_id")) {
                    filter { eq("estado", "Activo"); gt("total_sesiones", 0); eq("sesiones_completadas", completadas) }
                    range(desde, desde + 999)
                }.decodeList<JsonObject>()
            filas.mapNotNullTo(ids) { it.str("paciente_id") }
            if (filas.size < 1000) break
            desde += 1000
        }
        ids
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }

    /** Opciones del filtro «Diagnóstico» (CIE de las atenciones + diagnóstico de citas y tratamientos). */
    suspend fun diagnosticosClinica(especialidadId: String?): List<OpcionDiagnostico> = runCatching {
        Supabase.client.postgrest.rpc("diagnosticos_de_pacientes", buildJsonObject {
            if (especialidadId != null) put("p_especialidad", especialidadId) else put("p_especialidad", kotlinx.serialization.json.JsonNull)
        }).decodeList<JsonObject>().mapNotNull { o ->
            OpcionDiagnostico(o.str("clave") ?: return@mapNotNull null, o.str("diagnostico") ?: "", o.str("codigo"), o.int("pacientes") ?: 0)
        }
    }.getOrDefault(emptyList())

    /** Los pacientes con ese diagnóstico. null = no se pudo leer. */
    suspend fun idsConDiagnostico(clave: String, especialidadId: String?): Set<String>? = try {
        Supabase.client.postgrest.rpc("pacientes_con_diagnostico", buildJsonObject {
            put("p_clave", clave)
            if (especialidadId != null) put("p_especialidad", especialidadId) else put("p_especialidad", kotlinx.serialization.json.JsonNull)
        }).decodeList<JsonObject>().mapNotNull { it.str("paciente_id") }.toSet()
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }

    suspend fun terminaronSinAlta(): Set<String> = runCatching {
        Supabase.client.postgrest.rpc("pacientes_terminaron_sin_alta").decodeList<String>().toSet()
    }.getOrDefault(emptySet())

    suspend fun camposPaciente(): List<CampoPaciente> {
        val filas = Supabase.client.postgrest["campos_paciente"]
            .select(Columns.raw("id, nombre, tipo, opciones, ayuda, orden")) {
                filter { eq("estado", "Activo") }
                order("orden", Order.ASCENDING)
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            CampoPaciente(
                id = o.str("id") ?: return@mapNotNull null,
                nombre = o.str("nombre") ?: "Campo",
                tipo = o.str("tipo") ?: "texto",
                opciones = (o["opciones"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList(),
                ayuda = o.str("ayuda"),
            )
        }
    }

    /**
     * Guarda los VALORES de los campos personalizados del paciente (pacientes.campos_custom,
     * JSONB completo con clave = campo.id). Tipa cada valor según la definición (booleano/número)
     * para que la web los muestre igual; claves vacías fuera (no dejar basura en el JSON).
     */
    suspend fun guardarCamposCustom(
        pacienteId: String, campos: List<CampoPaciente>, valores: Map<String, String>,
    ): Boolean = try {
        val json = jsonCamposCustom(campos, valores)
        Supabase.client.postgrest["pacientes"].update(
            { set("campos_custom", json) }
        ) { filter { eq("id", pacienteId) } }
        true
    } catch (_: Exception) { false }

    suspend fun procedimientos(): List<ProcedimientoRef> {
        val filas = Supabase.client.postgrest["procedimientos"]
            .select(Columns.raw(
                "id, nombre, precio, precio_paquete, especialidad_id, " +
                    "modo_cobro, unidad_label, precio_unitario_sugerido, controles_dias, tipo_cita, " +
                    "sesiones_auto, sesiones_intervalo_dias, " +
                    "especialidad:especialidades(usa_sesiones), " +
                    "tarifarios:tarifario_paquetes(id, cantidad_sesiones, precio_total, estado)"
            )) {
                filter { eq("estado", "Activo") }
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            val tarifs = (o["tarifarios"] as? JsonArray ?: emptyList()).mapNotNull { rel ->
                val t = rel as? JsonObject ?: return@mapNotNull null
                if (t.str("estado") == "Inactivo") return@mapNotNull null
                TarifarioRef(
                    id = t.str("id") ?: return@mapNotNull null,
                    cantidadSesiones = t.int("cantidad_sesiones") ?: 0,
                    precioTotal = t.dbl("precio_total") ?: 0.0,
                )
            }
            ProcedimientoRef(
                id = o.str("id") ?: return@mapNotNull null,
                nombre = o.str("nombre") ?: "Servicio",
                precio = o.dbl("precio") ?: 0.0,
                precioPaquete = o.dbl("precio_paquete"),
                especialidadId = o.str("especialidad_id"),
                usaSesiones = ((o["especialidad"] as? JsonObject)?.get("usa_sesiones") as? JsonPrimitive)
                    ?.content?.let { it != "false" } ?: true,
                tarifarios = tarifs,
                modoCobro = o.str("modo_cobro"),
                unidadLabel = o.str("unidad_label"),
                precioUnitarioSugerido = o.dbl("precio_unitario_sugerido"),
                controlesDias = (o["controles_dias"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }.orEmpty(),
                tipoCita = o.str("tipo_cita"),
                sesionesAuto = o.bool("sesiones_auto") == true,
                sesionesIntervaloDias = o.str("sesiones_intervalo_dias")?.toIntOrNull(),
            )
        }
    }

    /** Profesionales activos con sus especialidades (para filtrar servicios). */
    suspend fun terapeutasConEspecialidad(): List<TerapeutaConEsp> {
        val filas = Supabase.client.postgrest["terapeutas"]
            .select(Columns.raw(
                "id, nombre, estado, " +
                    "especialidades:terapeuta_especialidades(especialidad:especialidades(id))"
            )) {
                filter { eq("estado", "Activo") }
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            val espIds = (o["especialidades"] as? JsonArray ?: emptyList()).mapNotNull { rel ->
                ((rel as? JsonObject)?.get("especialidad") as? JsonObject)?.str("id")
            }
            TerapeutaConEsp(o.str("id") ?: return@mapNotNull null, o.str("nombre") ?: "Profesional", espIds)
        }
    }

    /** Especialidades activas de la clínica (para elegir antes que profesional). */
    suspend fun especialidadesClinica(): List<EspecialidadClinica> {
        val filas = Supabase.client.postgrest["especialidades"]
            .select(Columns.list("id, nombre, usa_sesiones, chips_tipos")) {
                filter { eq("estado", "Activa") }
                order("nombre", Order.ASCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            EspecialidadClinica(
                id = o.str("id") ?: return@mapNotNull null,
                nombre = o.str("nombre") ?: "Especialidad",
                usaSesiones = (o["usa_sesiones"] as? JsonPrimitive)?.content?.let { it != "false" } ?: true,
                chipsTipos = (o["chips_tipos"] as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is kotlinx.serialization.json.JsonNull }?.content?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    ?.takeIf { it.isNotEmpty() },
            )
        }
    }

    private val especialidadesClinicaFicha = CacheCorta<List<EspecialidadClinica>>()

    /** [especialidadesClinica] recordadas unos minutos por clínica (la ficha las pedía en cada apertura). */
    suspend fun especialidadesClinicaRecientes(): List<EspecialidadClinica> {
        val clinica = StaffContextoRepo.actual?.clinicaId.orEmpty()
        especialidadesClinicaFicha.leer(clinica, relojMonotonoMs())?.let { return it }
        return especialidadesClinica().also { if (it.isNotEmpty()) especialidadesClinicaFicha.guardar(clinica, relojMonotonoMs(), it) }
    }

    /** Evaluaciones completadas del paciente (para "¿Nació de una evaluación?"). */
    suspend fun evaluacionesDe(pacienteId: String): List<EvaluacionRef> {
        val filas = Supabase.client.postgrest["citas"]
            .select(Columns.raw("id, fecha, terapeuta_id, especialidad_id, terapeuta:terapeutas(nombre)")) {
                filter { eq("paciente_id", pacienteId); eq("tipo", "Evaluación"); eq("estado", "Completada") }
                order("fecha", Order.DESCENDING)
            }
            .decodeList<JsonObject>()
        return filas.mapNotNull { o ->
            EvaluacionRef(
                id = o.str("id") ?: return@mapNotNull null,
                fecha = o.str("fecha") ?: "",
                terapeutaNombre = (o["terapeuta"] as? JsonObject)?.str("nombre"),
                terapeutaId = o.str("terapeuta_id"),
                especialidadId = o.str("especialidad_id"),
            )
        }
    }

    /**
     * Resumen de pagos GENERAL del paciente (todos sus tratamientos no cancelados).
     * Regla idéntica a la web: acordado/pagado totales y saldo = Σ max(acordado − pagado, 0).
     */
    suspend fun resumenPagosDe(tratamientos: List<TratamientoPaciente>): ResumenPagos {
        // El saldo a favor DISPONIBLE mira también los cancelados (los que un Admin
        // liberó): sus pagos se leen en la MISMA consulta. (Facturables: en resumenPagosCon.)
        val conSaldo = tratamientos.filter { it.estado != "Eliminado" }
        if (conSaldo.isEmpty()) return ResumenPagos(0.0, 0.0, 0.0)
        val ids = conSaldo.map { it.id }
        val pagados = runCatching {
            Supabase.client.postgrest["pagos_tratamiento"]
                .select(Columns.list("tratamiento_id, monto")) {
                    filter { isIn("tratamiento_id", ids) }
                }
                .decodeList<JsonObject>()
        }.getOrDefault(emptyList())
        return resumenPagosCon(tratamientos, pagados)
    }

    /**
     * Los pagos de TODOS los tratamientos del paciente, por su `paciente_id` (sin
     * esperar a tener los tratamientos): así la ficha los pide EN PARALELO con el
     * paciente en vez de después. Mismas filas que [resumenPagosDe] (que se queda con
     * las de los tratamientos no eliminados en [resumenPagosCon]).
     */
    suspend fun pagosDelPaciente(pacienteId: String): List<JsonObject> =
        Supabase.client.postgrest["pagos_tratamiento"]
            .select(Columns.raw("tratamiento_id, monto, tratamiento:tratamientos!inner(paciente_id)")) {
                filter { eq("tratamiento.paciente_id", pacienteId) }
            }
            .decodeList<JsonObject>()

    /** [resumenPagosDe] con las filas de pagos ya leídas (`tratamiento_id`, `monto`). */
    fun resumenPagosCon(tratamientos: List<TratamientoPaciente>, filasPagos: List<JsonObject>): ResumenPagos {
        val facturables = tratamientos.filter { it.estado != "Cancelado" && it.estado != "Eliminado" }
        val conSaldo = tratamientos.filter { it.estado != "Eliminado" }
        if (conSaldo.isEmpty()) return ResumenPagos(0.0, 0.0, 0.0)
        val ids = conSaldo.map { it.id }.toSet()
        val pagados = filasPagos.filter { it.str("tratamiento_id") in ids }
        val pagadoPorTrat = pagados.groupBy { it.str("tratamiento_id") }
            // En céntimos: con las filas de saldo (+uso / -consumo) la suma en coma
            // flotante dejaba restos de 0.0000001 que pintaban "debe S/ 0.00".
            .mapValues { (_, lista) -> lista.sumOf { aCentimos(it.dbl("monto") ?: 0.0) } / 100.0 }
        val acordado = facturables.sumOf { it.montoAcordado }
        val pagado = facturables.sumOf { pagadoPorTrat[it.id] ?: 0.0 }
        val saldo = facturables.sumOf { t -> (t.montoAcordado - (pagadoPorTrat[t.id] ?: 0.0)).coerceAtLeast(0.0) }
        // "A favor" = lo DISPONIBLE para pagar con saldo, como el chip de la ficha
        // web: excedentes + lo no atendido de los cancelados LIBERADOS, ya neto de
        // lo aplicado a otros tratamientos (las filas 'consumo' restan solas).
        // Gemelo de saldoDisponiblePaciente (lib/saldo-a-favor.ts).
        val cuentas = conSaldo.map { t -> t.id to t.cuentaCon(pagadoPorTrat[t.id] ?: 0.0) }
        val aFavorPorTrat = cuentas.associate { (id, cta) -> id to pe.saniape.app.data.saldoDisponibleTratamiento(cta) }
            .filterValues { it > 0.0 }
        val aFavor = pe.saniape.app.data.saldoDisponibleDe(cuentas.map { it.second })
        return ResumenPagos(acordado, pagado, saldo, pagadoPorTrat.filterKeys { it != null }.mapKeys { it.key!! }, aFavor, aFavorPorTrat)
    }

    /** Solo el saldo (atajo para la stat card). */
    suspend fun saldoPendienteDe(tratamientos: List<TratamientoPaciente>): Double =
        resumenPagosDe(tratamientos).saldo

    /**
     * La próxima cita de cada tratamiento del paciente (sin atender, de hoy en
     * adelante), para el aviso «N tratamientos abiertos». Si falla la red, vacío:
     * el aviso se ve como antes, sin la línea de la cita.
     */
    suspend fun proximasCitasPorTratamiento(pacienteId: String): Map<String, ProximaCitaPlan> {
        val hoy = pe.saniape.app.ui.clinica.agenda.hoyIso()
        val filas = runCatching {
            Supabase.client.postgrest["citas"]
                .select(Columns.raw("tratamiento_id, fecha, hora, terapeuta:terapeutas(nombre)")) {
                    filter {
                        eq("paciente_id", pacienteId)
                        gte("fecha", hoy)
                        isIn("estado", listOf("Pendiente", "Confirmada"))
                    }
                    order("fecha", Order.ASCENDING)
                    limit(100)
                }
                .decodeList<JsonObject>()
        }.getOrDefault(emptyList())
        return primeraCitaPorTratamiento(filas.mapNotNull { o ->
            val trat = o.str("tratamiento_id") ?: return@mapNotNull null
            val fecha = o.str("fecha") ?: return@mapNotNull null
            ProximaCitaPlan(trat, fecha, o.str("hora"), (o["terapeuta"] as? JsonObject)?.str("nombre"))
        })
    }

    /** Hitos del recorrido del paciente (para el FlujoGuiado y las stat cards de la ficha). */
    suspend fun hitosDe(pacienteId: String): HitosPaciente = coroutineScope {
        val hoy = pe.saniape.app.ui.clinica.agenda.hoyIso()
        // Las citas y la próxima sesión son INDEPENDIENTES → se piden EN PARALELO (async),
        // no una tras otra. Acelera la aparición de las stat cards de la ficha.
        val citasD = async {
            runCatching {
                Supabase.client.postgrest["citas"]
                    .select(Columns.raw("id, fecha, hora, tipo, estado, costo, notas, especialidad_id, tratamiento_id, sesion_id, no_asistio, terapeuta:terapeutas(nombre)")) {
                        filter { eq("paciente_id", pacienteId) }
                        order("fecha", Order.DESCENDING)
                    }
                    .decodeList<JsonObject>()
            }.getOrDefault(emptyList())
        }
        val sesionProximaD = async {
            runCatching {
                Supabase.client.postgrest["sesiones"]
                    .select(Columns.raw("fecha, hora, estado, tratamiento:tratamientos!inner(paciente_id)")) {
                        filter {
                            eq("tratamiento.paciente_id", pacienteId)
                            gte("fecha", hoy)
                            isIn("estado", listOf("Planificada", "En progreso", "Reprogramada"))
                        }
                        order("fecha", Order.ASCENDING)
                        limit(1)
                    }
                    .decodeList<JsonObject>().firstOrNull()
            }.getOrNull()
        }
        val filas = citasD.await()

        fun toHito(o: JsonObject) = CitaHito(
            id = o.str("id") ?: "",
            tipo = o.str("tipo") ?: "",
            fecha = o.str("fecha") ?: "",
            hora = o.str("hora")?.take(5),
            terapeutaNombre = (o["terapeuta"] as? JsonObject)?.str("nombre"),
            costo = o.dbl("costo"),
            notas = o.str("notas"),
            especialidadId = o.str("especialidad_id"),
            tratamientoId = o.str("tratamiento_id"),
        )

        val completadas = filas.filter { it.str("estado") == "Completada" }
        val consultas = completadas.filter { it.str("tipo") == "Consulta" }.map { toHito(it) }
        val evaluaciones = completadas.filter { it.str("tipo") == "Evaluación" }.map { toHito(it) }

        // Próxima atención = lo más cercano en el futuro entre CITAS pendientes Y
        // SESIONES planificadas (una sesión planificada también es una próxima atención).
        val citaProxima = filas
            .filter { (it.str("fecha") ?: "") >= hoy && it.str("estado") !in listOf("Cancelada", "Completada") }
            .minByOrNull { (it.str("fecha") ?: "") + (it.str("hora") ?: "") }
        val sesionProxima = sesionProximaD.await()
        // Elegir la más cercana entre la cita y la sesión.
        val cf = citaProxima?.str("fecha"); val ch = citaProxima?.str("hora")?.take(5)
        val sf = sesionProxima?.str("fecha"); val sh = sesionProxima?.str("hora")?.take(5)
        val (proxFecha, proxHora) = when {
            cf != null && (sf == null || (cf + (ch ?: "")) <= (sf + (sh ?: ""))) -> cf to ch
            sf != null -> sf to sh
            else -> null to null
        }
        val ultima = completadas.firstOrNull()
        HitosPaciente(
            consultaDone = consultas.isNotEmpty(),
            evaluacionDone = evaluaciones.isNotEmpty(),
            proximaCitaFecha = proxFecha,
            proximaCitaHora = proxHora,
            ultimaAtencionFecha = ultima?.str("fecha"),
            consultas = consultas,
            evaluaciones = evaluaciones,
            // Misma lista (sin consulta extra): faltas sin aviso y citas futuras pendientes.
            faltasSinAviso = filas.count { esFaltaSinAviso(it.str("estado"), it.str("notas"), it.bool("no_asistio") == true) },
            citasFuturasPendientes = filas
                .filter { (it.str("fecha") ?: "") >= hoy && it.str("estado") in listOf("Pendiente", "Confirmada") }
                .mapNotNull { f -> f.str("tratamiento_id")?.let { it to f.str("sesion_id") } },
            citaPorSesion = filas
                .filter { it.str("estado") != "Cancelada" }
                .mapNotNull { f -> val s = f.str("sesion_id"); val c = f.str("id"); if (s != null && c != null) s to c else null }
                .toMap(),
            citasPorTrat = filas
                .mapNotNull { f ->
                    val tid = f.str("tratamiento_id") ?: return@mapNotNull null
                    tid to CitaCtl(f.str("id") ?: "", f.str("tipo"), f.str("estado"), f.str("notas"))
                }
                .groupBy({ it.first }, { it.second }),
        )
    }

    /**
     * Editar una cita-hito (Consulta/Evaluación) ya realizada: fecha/hora/notas.
     * Escritura simple sin efectos en kardex (no toca costo) → directo a Supabase con la RLS de staff.
     */
    suspend fun editarCitaHito(citaId: String, fecha: String, hora: String, notas: String?): Boolean = try {
        Supabase.client.postgrest["citas"].update({
            set("fecha", fecha); set("hora", hora); set("notas", notas)
        }) { filter { eq("id", citaId) } }
        true
    } catch (e: Exception) { false }

    /**
     * Token del enlace público de la encuesta de satisfacción del tratamiento (lo
     * genera la base). null si no tiene o no se pudo leer. Igual que la web, que lo
     * lee con la RLS del staff tras dar de alta.
     */
    suspend fun encuestaToken(tratamientoId: String): String? = try {
        Supabase.client.postgrest["tratamientos"]
            .select(Columns.list("encuesta_token")) { filter { eq("id", tratamientoId) } }
            .decodeList<JsonObject>().firstOrNull()?.str("encuesta_token")
    } catch (_: Exception) { null }

    /** Da de alta un tratamiento (paciente pasa a Alta si no le quedan otros en curso). */
    suspend fun darDeAlta(tratamientoId: String): Boolean =
        postStaff("/api/staff/tratamiento/alta", buildJsonObject { put("tratamientoId", tratamientoId) })

    /** Como [darDeAlta], con el motivo del rechazo (p. ej. ALTA_CON_DEUDA) para mostrarlo. */
    suspend fun darDeAltaDetalle(tratamientoId: String): pe.saniape.app.data.offline.ResultadoEscritura =
        postStaffDetalle("/api/staff/tratamiento/alta", buildJsonObject { put("tratamientoId", tratamientoId) })

    /**
     * ¿El tratamiento sigue un PROTOCOLO de controles (el suyo o el del servicio)? Con
     * protocolo, el alta se da en la ficha (gemelo de `darAltaDesdeAgenda` de la web).
     * null si no se pudo leer: quien llama va a la ficha, el camino seguro.
     */
    suspend fun tieneProtocoloControles(tratamientoId: String): Boolean? = try {
        val o = Supabase.client.postgrest["tratamientos"]
            .select(Columns.raw("control_protocolo, procedimiento:procedimientos(controles_dias)")) {
                filter { eq("id", tratamientoId) }
            }.decodeList<JsonObject>().firstOrNull()
        if (o == null) null
        else {
            val propio = o["control_protocolo"] as? JsonArray
            val delServicio = (o["procedimiento"] as? JsonObject)?.get("controles_dias") as? JsonArray
            (propio ?: delServicio).isNullOrEmpty().not()
        }
    } catch (_: Exception) { null }

    private fun mapear(o: JsonObject): PacienteStaff {
        val trats = (o["tratamientos"] as? JsonArray ?: emptyList()).mapNotNull { rel ->
            val t = rel as? JsonObject ?: return@mapNotNull null
            val procObj = t["procedimiento"] as? JsonObject
            // Varios servicios en el tratamiento: «OCT + Campimetría» (TratamientoServicios).
            val proc = TratamientoServicios.nombre(t, procObj?.str("nombre"))
            val espObj = procObj?.get("especialidad") as? JsonObject
            // usa_sesiones de la especialidad del procedimiento (default true si no viene).
            val usaSes = (espObj?.get("usa_sesiones") as? JsonPrimitive)
                ?.content?.let { it != "false" } ?: true
            val ter = t["terapeuta"] as? JsonObject
            // Especialidad: del procedimiento; si falta (tratamiento sin servicio), cae a la
            // del profesional (si tiene una sola). Así un tratamiento con médico igual la tiene.
            val espsProf = (ter?.get("especialidades") as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.get("especialidad") as? JsonObject }
            val espDelProf = espsProf?.mapNotNull { it.str("nombre") }?.distinct()
            val espNombre = espObj?.str("nombre") ?: espDelProf?.singleOrNull()
            // id de especialidad: del procedimiento, o del profesional (si tiene una sola).
            val espId = procObj?.str("especialidad_id")
                ?: espsProf?.mapNotNull { it.str("id") }?.distinct()?.singleOrNull()
            TratamientoPaciente(
                id = t.str("id") ?: return@mapNotNull null,
                fechaInicio = t.str("fecha_inicio"),
                createdAt = t.str("created_at"),
                procedimiento = proc,
                terapeutaId = t.str("terapeuta_id"),
                terapeutaNombre = ter?.str("nombre"),
                modalidad = t.str("modalidad"),
                estado = t.str("estado"),
                estadoPago = t.str("estado_pago"),
                totalSesiones = t.int("total_sesiones") ?: 0,
                sesionesCompletadas = t.int("sesiones_completadas") ?: 0,
                precioPaquete = t.dbl("precio_paquete"),
                precioPorSesion = t.dbl("precio_por_sesion"),
                precioAcordado = t.dbl("precio_acordado"),
                usaSesiones = usaSes,
                diagnostico = t.str("diagnostico"),
                medicacion = t.str("medicacion"),
                proximoControl = t.str("proximo_control"),
                tecnicasSugeridas = t.str("tecnicas_sugeridas"),
                especialidadNombre = espNombre,
                especialidadId = espId,
                notaRecepcion = t.str("nota_recepcion"),
                modoCobro = procObj?.str("modo_cobro"),
                precioBase = procObj?.dbl("precio"),
                cantidadUnidades = t.int("cantidad_unidades"),
                precioUnitario = t.dbl("precio_unitario"),
                unidadLabel = procObj?.str("unidad_label"),
                procedimientoId = t.str("procedimiento_id"),
                serieIntervaloDias = procObj?.takeIf { it.bool("sesiones_auto") == true }?.str("sesiones_intervalo_dias")?.toIntOrNull(),
                sesionesBase = t.int("sesiones_base"),
                notas = t.str("notas"),
                motivoPrecio = t.str("motivo_precio"),
                citaOrigenId = t.str("cita_origen_id"),
                controlAnclaje = t.str("control_anclaje"),
                controlIndice = t.int("control_indice") ?: 0,
                noVolvio = t.bool("no_volvio") == true,
                motivoCierre = t.str("motivo_cierre"),
                cerradoAt = t.str("cerrado_at"),
                especialidadesProfesional = espsProf?.mapNotNull { it.str("id") }?.distinct().orEmpty(),
                sesionesRealizadas = (t["ses_estados"] as? JsonArray)?.count { e ->
                    (e as? JsonObject)?.str("estado") !in pe.saniape.app.data.ESTADOS_SESION_ANULADA
                },
                citasNoCanceladas = (t["citas_estados"] as? JsonArray)?.count { e ->
                    (e as? JsonObject)?.str("estado") != "Cancelada"
                },
                saldoLiberadoAt = t.str("saldo_liberado_at"),
                saldoLiberadoPor = t.str("saldo_liberado_por"),
                sedeId = t.str("sede_id"),
                sesionesDevengo = sesionesDevengoDe(t["ses_estados"]),
                pagosDevengo = pagosDevengoDe(t["pagos_dev"]),
                servicios = TratamientoServicios.lineasGuardadas(t).takeIf { it.size > 1 }.orEmpty(),
            )
        }
        return PacienteStaff(
            id = o.str("id") ?: "",
            nombre = o.str("nombre") ?: "Paciente",
            dni = o.str("dni"),
            edad = o.int("edad"),
            telefono = o.str("telefono"),
            ocupacion = o.str("ocupacion"),
            diagnostico = o.str("diagnostico"),
            estado = o.str("estado"),
            flag = o.str("flag"),
            tratamientos = trats,
            email = o.str("email"),
            talla = o.int("talla"),
            peso = o.dbl("peso"),
            fechaIngreso = o.str("fecha_ingreso"),
            alergias = o.str("alergias"),
            medicacionActual = o.str("medicacion_actual"),
            antecedentes = o.str("antecedentes"),
            observaciones = o.str("observaciones"),
            patologias = (o["patologias"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c != "null" } } ?: emptyList(),
            tipoPatologia = o.str("tipo_patologia"),
            resumenIa = o.str("resumen_ia"),
            resumenIaFecha = o.str("resumen_ia_fecha"),
            resumenIaEstado = o.str("resumen_ia_estado"),
            camposCustom = (o["campos_custom"] as? JsonObject)
                ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }
                ?.toMap() ?: emptyMap(),
            fechaNacimiento = o.str("fecha_nacimiento"),
            requiereApoderado = o.bool("requiere_apoderado") == true,
            apoderadoNombre = o.str("apoderado_nombre"),
            apoderadoDni = o.str("apoderado_dni"),
            apoderadoParentesco = o.str("apoderado_parentesco"),
            apoderadoTelefono = o.str("apoderado_telefono"),
            apoderadoRecibeAvisos = o.bool("apoderado_recibe_avisos") == true,
            esEjemplo = o.bool("es_ejemplo") == true,
            etiquetas = (o["etiquetas"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } } ?: emptyList(),
        )
    }

    /** Resultado de pedir un resumen IA. */
    sealed class ResumenPedido {
        /** Se inició la generación (async); el texto llegará al releer la ficha. */
        object Generando : ResumenPedido()
        /** El VPS ya está generando el de otro paciente; hay que esperar. */
        data class Ocupado(val mensaje: String) : ResumenPedido()
        /** No se pudo iniciar (sin plan, red, etc.). */
        data class Error(val mensaje: String) : ResumenPedido()
    }

    /**
     * DISPARA la generación del resumen clínico IA (plan Plus). El endpoint /api/ai/resumen
     * carga TODO el historial (tratamientos activos+terminados, sesiones con evolución,
     * consultas) y genera en 2do plano (el VPS tarda ~1-2 min). NO espera el texto: al
     * terminar se guarda en pacientes.resumen_ia y la ficha lo relee. El VPS hace UN resumen
     * a la vez por clínica → si está ocupado, devuelve Ocupado con el mensaje a mostrar.
     */
    suspend fun pedirResumenIA(pacienteId: String): ResumenPedido {
        return try {
            val tk = token() ?: return ResumenPedido.Error("Sesión no válida")
            val cuerpo = buildJsonObject { put("pacienteId", pacienteId) }
            val resp = http.post("${Supabase.SITE_URL}/api/ai/resumen") {
                header("Authorization", "Bearer $tk")
                contentType(ContentType.Application.Json)
                setBody(cuerpo.toString())
            }
            val txt = resp.bodyAsText()
            when (resp.status.value) {
                202 -> ResumenPedido.Generando
                409 -> ResumenPedido.Ocupado(mensajeDe(txt) ?: "Ya se está generando otro resumen. Espera un momento.")
                else -> ResumenPedido.Error(mensajeDe(txt) ?: "No se pudo iniciar el resumen.")
            }
        } catch (e: Exception) { ResumenPedido.Error("Sin conexión con el servidor") }
    }

    /** Relee SOLO el estado/texto del resumen IA del paciente (para refrescar tras generar). */
    suspend fun resumenIaDe(pacienteId: String): Triple<String?, String?, String?> {
        return try {
            val o = Supabase.client.postgrest["pacientes"]
                .select(Columns.list("resumen_ia, resumen_ia_fecha, resumen_ia_estado")) {
                    filter { eq("id", pacienteId) }
                }.decodeList<JsonObject>().firstOrNull() ?: return Triple(null, null, null)
            Triple(o.str("resumen_ia"), o.str("resumen_ia_fecha"), o.str("resumen_ia_estado"))
        } catch (e: Exception) { Triple(null, null, null) }
    }

    private fun mensajeDe(json: String): String? =
        runCatching {
            (kotlinx.serialization.json.Json.parseToJsonElement(json) as? JsonObject)
                ?.get("mensaje")?.let { (it as? JsonPrimitive)?.content }
        }.getOrNull()

    /**
     * Sugerencia IA para la próxima sesión de un tratamiento (plan Plus). Llama a
     * /api/ai/sugerir-sesion (acepta Bearer). Devuelve el texto completo o null si la IA
     * no está disponible / sin plan. La decisión siempre es del profesional.
     */
    suspend fun sugerirSesion(tratamientoId: String): String? = try {
        val tk = token() ?: return null
        val resp = http.post("${Supabase.SITE_URL}/api/ai/sugerir-sesion") {
            header("Authorization", "Bearer $tk")
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("tratamientoId", tratamientoId) }.toString())
        }
        val texto = resp.bodyAsText()
        if (resp.status != HttpStatusCode.OK) texto.ifBlank { "⚠ La IA no está disponible." } else texto.ifBlank { null }
    } catch (e: Exception) { null }

    /**
     * Historia clínica imprimible (HTML) servida por /api/staff/historia con Bearer.
     * Devuelve el HTML completo (o null si falló) para mostrarlo en el visor nativo.
     * El endpoint aplica el mismo gating que la web (Reportes=Premium) y RLS de staff.
     */
    suspend fun historiaHtml(pacienteId: String, estilo: String? = null, psico: String? = null): String? = try {
        val tk = token() ?: return null
        val resp = http.get("${Supabase.SITE_URL}/api/staff/historia/$pacienteId") {
            header("Authorization", "Bearer $tk")
            // Lo mismo que se ve en la pantalla nativa (formato y lo protegido de psicología).
            // La web vieja ignora estos parámetros y responde lo de siempre.
            estilo?.let { url.parameters.append("estilo", it) }
            psico?.let { url.parameters.append("psico", it) }
        }
        // El endpoint siempre responde HTML (incluso la página de "Función Premium").
        resp.bodyAsText().ifBlank { null }
    } catch (e: Exception) { null }

    /**
     * Historia clínica por especialidad en JSON (`?formato=json`, contrato de la web
     * `lib/historia-tipos.ts`) para dibujarla NATIVA. Si el servidor es viejo y responde
     * HTML, devuelve [CargaHistoriaHc.NoSoportado] y quien llama abre el HTML de siempre.
     */
    suspend fun historiaJson(pacienteId: String, estilo: String? = null, psico: String? = null): CargaHistoriaHc {
        val tk = token() ?: return CargaHistoriaHc.Error("Tu sesión expiró. Vuelve a entrar.", "NO_AUTENTICADO")
        return try {
            val resp = http.get("${Supabase.SITE_URL}/api/staff/historia/$pacienteId") {
                header("Authorization", "Bearer $tk")
                url.parameters.append("formato", "json")
                estilo?.let { url.parameters.append("estilo", it) }
                psico?.let { url.parameters.append("psico", it) }
            }
            interpretarRespuestaHistoria(resp.status.value, resp.bodyAsText())
        } catch (e: Exception) {
            CargaHistoriaHc.Error("Sin conexión. Revisa tu internet.", "SIN_RED")
        }
    }

    /**
     * Guarda/limpia el recordatorio de recepción de un tratamiento (banner ámbar para el
     * gestor, p.ej. "el paciente debe traer la receta"). [texto] vacío/null → lo quita.
     * RLS de staff acota a su clínica. Solo gestores (recepción/admin) lo usan.
     */
    suspend fun guardarNotaRecepcion(tratamientoId: String, texto: String?): Boolean = try {
        Supabase.client.postgrest["tratamientos"]
            .update({ set("nota_recepcion", texto?.trim()?.ifBlank { null }) }) {
                filter { eq("id", tratamientoId) }
            }
        true
    } catch (e: Exception) { false }

    /** Edita los datos clínicos del paciente (diagnóstico/alergias/medicación/antecedentes). */
    suspend fun editarDatosClinicos(
        pacienteId: String, diagnostico: String?, alergias: String?,
        medicacionActual: String?, antecedentes: String?,
    ): Boolean = try {
        Supabase.client.postgrest["pacientes"].update({
            set("diagnostico", diagnostico)
            set("alergias", alergias)
            set("medicacion_actual", medicacionActual)
            set("antecedentes", antecedentes)
        }) { filter { eq("id", pacienteId) } }
        true
    } catch (e: Exception) { false }
}
/**
 * ¿Tratamiento pagado completo? (gemelo de tratamientoSaldado en lib/pagos de la web:
 * pagado ≥ acordado − medio céntimo, y sin precio acordado NUNCA). Con [pagado] null
 * (no se cargaron los pagos) decide el `estado_pago` guardado.
 */
fun tratamientoSinSaldo(acordado: Double, pagado: Double?, estadoPago: String?): Boolean =
    if (pagado != null) acordado > 0.0 && pagado >= acordado - 0.005 else estadoPago == "Pagado"

private fun JsonObject.campo(k: String): String? =
    (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }

/**
 * Las sesiones embebidas de un tratamiento (`ses_estados`) para el acordado de
 * una suelta. null = no vinieron (select de la lista); una fila rara se salta.
 * Una sesión sin costo (null/0) vale el precio de la sesión: no rompe nada.
 */
internal fun sesionesDevengoDe(e: kotlinx.serialization.json.JsonElement?): List<pe.saniape.app.data.SesionDevengo>? =
    (e as? JsonArray)?.mapNotNull { x ->
        val o = x as? JsonObject ?: return@mapNotNull null
        pe.saniape.app.data.SesionDevengo(
            id = o.campo("id"), estado = o.campo("estado"), costo = o.campo("costo")?.toDoubleOrNull(),
            numero = o.campo("numero")?.toDoubleOrNull()?.toInt(), fecha = o.campo("fecha"),
        )
    }

/** Los pagos embebidos de un tratamiento (`pagos_dev`: sesion_id, monto). null = no vinieron. */
internal fun pagosDevengoDe(e: kotlinx.serialization.json.JsonElement?): List<pe.saniape.app.data.PagoDevengo>? =
    (e as? JsonArray)?.mapNotNull { x ->
        val o = x as? JsonObject ?: return@mapNotNull null
        pe.saniape.app.data.PagoDevengo(sesionId = o.campo("sesion_id"), monto = o.campo("monto")?.toDoubleOrNull())
    }
