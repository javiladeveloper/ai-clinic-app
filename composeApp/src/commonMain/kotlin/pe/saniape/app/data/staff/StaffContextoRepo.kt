package pe.saniape.app.data.staff

import io.github.jan.supabase.auth.auth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.crearHttpClient
import pe.saniape.app.data.offline.CacheLectura

/**
 * Carga el contexto del staff desde /api/staff/contexto (con Bearer). Cachea el
 * último contexto en memoria para que las pantallas lean permisos/plan/scope.
 */
object StaffContextoRepo {

    private val json = Json { ignoreUnknownKeys = true }
    private val http = crearHttpClient()

    /** Último contexto cargado (null si aún no se cargó o no es staff). */
    var actual: ContextoStaff? = null
        // Con el contexto llega el formato de hora de la clínica; al salir vuelve a 12 h.
        private set(v) { field = v; pe.saniape.app.data.FormatoHora.fijar(v?.formatoHora); pe.saniape.app.data.HorarioAtencion.fijar(v?.horarioAtencion) }

    private suspend fun token(): String? = Supabase.client.auth.currentSessionOrNull()?.accessToken

    private fun JsonObject.str(k: String): String? =
        (this[k] as? JsonPrimitive)?.content?.takeIf { it != "null" }
    private fun JsonObject.bool(k: String): Boolean =
        (this[k] as? JsonPrimitive)?.content == "true"
    /** `null` si la clave no vino: distinto de `false`. El flujo lo necesita
     *  porque ausente significa "sí lo usa", no "no lo usa". */
    private fun JsonObject.boolOrNull(k: String): Boolean? =
        (this[k] as? JsonPrimitive)?.content?.let { if (it == "true") true else if (it == "false") false else null }
    private fun JsonObject.intOrNull(k: String): Int? =
        (this[k] as? JsonPrimitive)?.content?.toIntOrNull()
    private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject

    private fun permisos(o: JsonObject?): Permisos = Permisos(
        pacientes = o?.bool("pacientes") ?: false,
        citas = o?.bool("citas") ?: false,
        agendar = o?.bool("agendar") ?: false,
        // Ausente → false: un backend viejo deja la agenda como estaba (cada uno lo suyo).
        agendaEquipo = o?.bool("agenda_equipo") ?: false,
        sesiones = o?.bool("sesiones") ?: false,
        pagos = o?.bool("pagos") ?: false,
        finanzas = o?.bool("finanzas") ?: false,
        comisiones = o?.bool("comisiones") ?: false,
        servicios = o?.bool("servicios") ?: false,
        equipo = o?.bool("equipo") ?: false,
        ajustes = o?.bool("ajustes") ?: false,
        reportes = o?.bool("reportes") ?: false,
        marketing = o?.bool("marketing") ?: false,
        sani = o?.bool("sani") ?: false,
        datosPersonales = o?.bool("datos_personales") ?: false,
        // Ausente → true: un backend viejo no le quita lo clínico a nadie.
        historiaClinica = o?.boolOrNull("historia_clinica") ?: true,
    )

    private fun features(o: JsonObject?, plan: JsonObject?): PlanFeatures = PlanFeatures(
        finanzas = o?.bool("finanzas") ?: false,
        comisiones = o?.bool("comisiones") ?: false,
        reportes = o?.bool("reportes") ?: false,
        whatsapp = o?.bool("whatsapp") ?: false,
        ia = o?.bool("ia") ?: false,
        reservas = o?.bool("reservas") ?: false,
        derivaciones = o?.bool("derivaciones") ?: false,
        examenes = o?.bool("examenes") ?: false,
        fotosEvolutivas = o?.bool("fotosEvolutivas") ?: false,
        recuperacion = o?.bool("recuperacion") ?: false,
        // Vive en features (resolverPlan) o suelto en planEstado: se aceptan los dos.
        maxEspacioDocumentosMB = o?.intOrNull("maxEspacioDocumentosMB") ?: plan?.intOrNull("maxEspacioDocumentosMB"),
        actividadEquipo = o?.bool("actividadEquipo") ?: false,
        calendarioSync = o?.boolOrNull("calendarioSync") ?: true,
        citasVirtualesMeet = o?.boolOrNull("citasVirtualesMeet") ?: false,
        presupuestos = o?.boolOrNull("presupuestos") ?: false,
        escalas = o?.boolOrNull("escalas") ?: false,
        evaluacionArticular = o?.boolOrNull("evaluacionArticular") ?: false,
        notificacionesFlujo = o?.boolOrNull("notificacionesFlujo") ?: false,
    )

    /** Módulos clínicos. Sin el objeto (backend viejo) → todo apagado, como siempre. */
    private fun modulos(o: JsonObject?): ModulosClinicos {
        if (o == null) return ModulosClinicos()
        val campos = (o["camposTriaje"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } }
        fun ids(k: String) = (o[k] as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } }
        val flujoMedico = o.bool("flujoMedico")
        val recetas = o.bool("recetas")
        return ModulosClinicos(
            flujoMedico = flujoMedico,
            recetas = recetas,
            recetasOptIn = o.bool("recetasOptIn"),
            // Por atención (2026-11-07, aditivo): sin la clave → vacía (como la clínica).
            especialidadesPrescriben = ids("especialidadesPrescriben"),
            triaje = o.bool("triaje"),
            camposTriaje = leerCamposTriaje(campos),
            // Por especialidad (2026-11-05). Sin la clave (backend viejo) → null: como antes.
            especialidadesSinTriaje = if (o.containsKey("especialidadesSinTriaje")) ids("especialidadesSinTriaje") else null,
            // Con el interruptor apagado el mapa no cuenta aunque viniera lleno.
            mapaMedico = if (flujoMedico) MapaClinico(ids("especialidadesMedicas"), o.bool("soloMedico")) else MapaClinico(),
            mapaReceta = if (recetas) MapaClinico(ids("especialidadesReceta"), o.bool("soloReceta")) else MapaClinico(),
            documentosMedicos = o.boolOrNull("documentosMedicos"),
            campanitaLlego = o.boolOrNull("campanitaLlego") ?: true,
        )
    }

    /** Resultado de cargar el contexto. */
    sealed class Resultado {
        data class Ok(val contexto: ContextoStaff) : Resultado()
        data object NoEsClinica : Resultado()     // 403: la cuenta no tiene clínica
        data class Suspendida(val nombre: String) : Resultado()
        data class Error(val mensaje: String) : Resultado()
    }

    suspend fun cargar(): Resultado {
        val tk = token() ?: return Resultado.Error("Sesión expirada")
        // Toda la llamada de red va protegida: si el servidor no responde (offline,
        // conexión rechazada, timeout) devolvemos Error en vez de crashear la app.
        return try {
            cargarInterno(tk)
        } catch (e: Exception) {
            // SIN RED: se entra con el último contexto que se vio (caché local),
            // igual que la lista de pacientes. Sin esto, cerrar la app en una zona
            // sin señal dejaba al fisio AFUERA aunque su cola offline estuviera
            // intacta (hallazgo de la prueba en modo avión, 2026-09-04). Permisos
            // o plan pueden quedar un rato desactualizados: el servidor los vuelve
            // a validar en cada escritura, así que no es un riesgo.
            desdeCache() ?: Resultado.Error("No se pudo conectar con el servidor. Revisa tu conexión.")
        }
    }

    private fun claveCache(): String? =
        Supabase.client.auth.currentSessionOrNull()?.user?.id?.let { CacheLectura.claveContexto(it) }

    private fun desdeCache(): Resultado.Ok? = runCatching {
        val clave = claveCache() ?: return null
        val crudo = CacheLectura.leer(clave) ?: return null
        val ctx = parsear(json.parseToJsonElement(crudo).jsonObject)
        actual = ctx
        Resultado.Ok(ctx)
    }.getOrNull()

    private suspend fun cargarInterno(tk: String): Resultado {
        val resp = http.get("${Supabase.SITE_URL}/api/staff/contexto") {
            header("Authorization", "Bearer $tk")
        }
        if (resp.status == HttpStatusCode.Forbidden) return Resultado.NoEsClinica
        if (resp.status != HttpStatusCode.OK) return Resultado.Error("No se pudo cargar el contexto")

        val crudo = resp.bodyAsText()
        val o = json.parseToJsonElement(crudo).jsonObject
        if (o.bool("suspendida")) return Resultado.Suspendida(o.str("clinicaNombre") ?: "Tu clínica")

        val ctx = parsear(o)
        // Se guarda tal cual para poder ENTRAR sin red la próxima vez (ver `cargar`).
        claveCache()?.let { CacheLectura.guardar(it, crudo) }
        actual = ctx
        return Resultado.Ok(ctx)
    }

    internal fun parsear(o: JsonObject): ContextoStaff {
        val plan = o.obj("planEstado")
        return ContextoStaff(
            clinicaId = o.str("clinicaId") ?: "",
            clinicaNombre = o.str("clinicaNombre") ?: "Clínica",
            clinicaDireccion = o.str("clinicaDireccion")?.takeIf { it.isNotBlank() },
            logoUrl = o.str("logoUrl"),
            colorPrincipal = o.str("colorPrincipal"),
            terminologiaProfesional = o.str("terminologiaProfesional") ?: "Profesional",
            terminologiaPaciente = TerminologiaPaciente.de(o.str("terminologiaPaciente"), o.str("terminologiaPacientePlural")),
            rol = o.str("rol"),
            nombre = o.str("nombre"),
            permisos = permisos(o.obj("permisos")),
            plan = o.str("plan"),
            planEstado = PlanEstado(
                efectivo = plan?.str("efectivo") ?: "Basico",
                vencido = plan?.bool("vencido") ?: false,
                diasRestantes = plan?.intOrNull("diasRestantes"),
                features = features(plan?.obj("features"), plan),
            ),
            miTerapeutaId = o.str("miTerapeutaId"),
            usaSesiones = o.bool("usaSesiones"),
            haceOdontologia = o.bool("haceOdontologia"),
            mapaDental = MapaDental(
                ids = (o["especialidadesOdontologia"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                // Un backend sin el campo nuevo responde como antes, por
                // clínica: si hace odontología, todo es dental.
                solo = o.boolOrNull("soloOdontologia") ?: o.bool("haceOdontologia"),
            ),
            // Fisioterapia: sin el campo (backend viejo) queda vacío → nada nuevo se muestra.
            mapaFisio = MapaFisio(
                ids = (o["especialidadesFisio"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloFisio") ?: false,
            ),
            // Nutrición: igual que fisio, sin el campo (backend viejo) → vacío y nada nuevo.
            mapaNutricion = MapaNutricion(
                ids = (o["especialidadesNutricion"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloNutricion") ?: false,
            ),
            // Capilar (💇 Tricoscopía): igual, sin el campo (backend viejo) → vacío y nada nuevo.
            mapaCapilar = MapaCapilar(
                ids = (o["especialidadesCapilar"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloCapilar") ?: false,
            ),
            // Podología y estética: igual que nutrición, sin el campo (backend viejo) → vacío y nada nuevo.
            mapaPodologia = MapaPodologia(
                ids = (o["especialidadesPodologia"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloPodologia") ?: false,
            ),
            mapaReumatologia = MapaReumatologia(
                ids = (o["especialidadesReumatologia"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloReumatologia") ?: false,
            ),
            mapaInfiltraciones = MapaInfiltraciones(
                ids = (o["especialidadesInfiltraciones"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloInfiltraciones") ?: false,
                apagadas = (o["especialidadesInfiltracionesApagadas"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
            ),
            mapaAudiologia = MapaReumatologia(
                ids = (o["especialidadesAudiologia"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloAudiologia") ?: false,
            ),
            mapaEstetica = MapaEstetica(
                ids = (o["especialidadesEstetica"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloEstetica") ?: false,
            ),
            // Ortodoncia (😁): sin el campo (backend viejo) → vacío; queda la regla del servicio.
            mapaOrtodoncia = MapaOrtodoncia(
                ids = (o["especialidadesOrtodoncia"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
            ),
            // Pediatría: igual, sin el campo (backend viejo) → vacío y nada nuevo.
            mapaPediatria = MapaPediatria(
                ids = (o["especialidadesPediatria"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloPediatria") ?: false,
            ),
            // Gineco-obstetricia (🤰 Embarazo): igual, sin el campo (backend viejo) → vacío y nada nuevo.
            mapaGineco = MapaGineco(
                ids = (o["especialidadesGineco"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } },
                solo = o.boolOrNull("soloGineco") ?: false,
            ),
            // Con defaults: una app nueva contra un backend viejo (o al revés)
            // no puede quedarse sin nombres para sus citas.
            flujo = o.obj("flujo")?.let { f ->
                FlujoClinica(
                    usaConsulta = f.boolOrNull("usa_consulta") ?: true,
                    usaEvaluacion = f.boolOrNull("usa_evaluacion") ?: true,
                    labelConsulta = f.str("label_consulta") ?: "Consulta",
                    labelEvaluacion = f.str("label_evaluacion") ?: "Evaluación",
                    labelSesiones = f.str("label_sesiones") ?: "Sesiones",
                    labelAlta = f.str("label_alta") ?: "Alta",
                    atencionDirecta = f.boolOrNull("atencion_directa") ?: false,
                )
            } ?: FlujoClinica(),
            clinicas = (o["clinicas"]?.jsonArray ?: emptyList()).mapNotNull {
                val c = it.jsonObject
                val id = c.str("id") ?: return@mapNotNull null
                ClinicaRef(id, c.str("nombre") ?: "Clínica")
            },
            tienePortal = o.bool("tienePortal"),
            asistenciaActiva = o.bool("asistenciaActiva"),
            inventarioActivo = o.bool("inventarioActivo"),
            cajaLimitadaAlMes = o.bool("cajaLimitadaAlMes"),
            // Multisede: parseo tolerante. Sin los campos (backend viejo, o
            // clínica de un solo local) todo queda en su default y no cambia nada.
            multiSede = o.bool("multiSede"),
            sedes = (o["sedes"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull {
                val s = it as? JsonObject ?: return@mapNotNull null
                SedeRef(
                    id = s.str("id") ?: return@mapNotNull null,
                    nombre = s.str("nombre") ?: "Sede",
                    direccion = s.str("direccion"),
                    distrito = s.str("distrito"),
                    esPrincipal = s.bool("es_principal"),
                    moneda = s.str("moneda"),
                    zona = s.str("zona"),
                    // ISO-2 válido o null (= el de la clínica → PE), como moneda/zona.
                    pais = paisValidoONull(s.str("pais")),
                )
            },
            sedePrincipalId = o.str("sedePrincipalId"),
            sedeActualId = o.str("sedeActualId"),
            pacientesPorSede = o.bool("pacientesPorSede"),
            sedesPermitidas = (o["sedesPermitidas"] as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() && c != "null" } }
                ?.takeIf { it.isNotEmpty() },
            modulosClinicos = modulos(o.obj("modulosClinicos")),
            // Onboarding v2 (aditivo): sin los campos todo queda como antes.
            onboardingCompleto = o.boolOrNull("onboardingCompleto") ?: true,
            primerosPasos = o.str("primerosPasos"),
            primerosPasosActivos = o.bool("primerosPasosActivos"),
            // Multipaís (aditivo): sin los campos (o con basura) → PEN/America/Lima/PE.
            moneda = o.str("moneda")?.takeIf { it.isNotBlank() }?.let(::normalizarMoneda) ?: MONEDA_POR_DEFECTO,
            zona = o.str("zona")?.takeIf { esZonaValida(it) } ?: ZONA_POR_DEFECTO,
            pais = paisValidoONull(o.str("pais")) ?: PAIS_POR_DEFECTO,
            // Ajuste por clínica, apagado por defecto: sin el campo → false (como siempre).
            abonoPaqueteAgenda = o.bool("abonoPaqueteAgenda"),
            // 🕐 Formato de hora (aditivo): sin el campo → 12 h, como siempre.
            formatoHora = pe.saniape.app.data.FormatoHora.leer(o.str("formatoHora")),
            // 🕐 Horario de atención (aditivo, 19/12/2026): el selector de hora ofrece solo
            // de apertura a cierre. Sin el campo → vacío y el reloj de siempre.
            horarioAtencion = ((o["horarioAtencion"] as? kotlinx.serialization.json.JsonArray) ?: emptyList()).mapNotNull {
                val d = it as? JsonObject ?: return@mapNotNull null
                pe.saniape.app.data.DiaAtencion(
                    dia = d.str("dia") ?: return@mapNotNull null,
                    activo = d.bool("activo"),
                    apertura = d.str("apertura") ?: "",
                    cierre = d.str("cierre") ?: "",
                    pausaInicio = d.str("pausa_inicio"),
                    pausaFin = d.str("pausa_fin"),
                )
            },
        )
    }

    fun limpiar() {
        // Al salir se borra el contexto guardado: en un celular compartido, el
        // siguiente que entre no debe poder arrancar con la clínica del anterior.
        claveCache()?.let { CacheLectura.borrar(it) }
        actual = null
        pe.saniape.app.tutoriales.MotorTutoriales.limpiar()
        SedeActiva.limpiar()
        SedesAgendaRepo.limpiarCache()
        FotosRepo.limpiarCache()
        // Chips clínicos: lo de una clínica nunca se sirve a la siguiente sesión.
        ChipsRepo.limpiar()
        FrasesCampoRepo.limpiar()
    }
}
