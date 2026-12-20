package pe.saniape.app.data.staff

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Contexto del staff resuelto por el servidor (/api/staff/contexto). La app NO
 * recalcula permisos/plan: lee estos flags ya resueltos por los helpers de la web
 * (resolverPermisosV2, resolverPlan). Espeja las reglas de negocio sin duplicarlas.
 */
/**
 * Cómo llama esta clínica a sus citas y cuáles usa. Lo resuelve el servidor
 * (configuracion.flujo_preset) y viene ya listo en /api/staff/contexto.
 *
 * El tipo interno de una cita ("Consulta"/"Evaluación"/"Sesión") NO cambia
 * nunca: es la mecánica del flujo y hay miles de citas históricas que dependen
 * de esos valores. Esto es solo cómo se le muestra a la gente — RENOVA CAPILAR
 * llama "Evaluación" a lo que internamente es una Consulta.
 */
data class FlujoClinica(
    val usaConsulta: Boolean = true,
    val usaEvaluacion: Boolean = true,
    val labelConsulta: String = "Consulta",
    val labelEvaluacion: String = "Evaluación",
    val labelSesiones: String = "Sesiones",
    val labelAlta: String = "Alta",
    /**
     * La cita de entrada ES el servicio (salón de uñas, cejas y pestañas,
     * 2026-11-01): no evalúa, no pide diagnóstico ni ofrece plan. Gemelo de
     * `atencion_directa` (lib/flujo.ts). Sin la marca, todo como siempre.
     */
    val atencionDirecta: Boolean = false,
) {
    /** El nombre que esta clínica le da a un tipo de cita. */
    fun nombreTipo(tipo: String?): String = when (tipo) {
        "Consulta" -> labelConsulta
        "Evaluación" -> labelEvaluacion
        // "Sesiones" es el nombre del PASO; una cita suelta va en singular.
        "Sesión" -> if (labelSesiones == "Sesiones") "Sesión" else labelSesiones
        else -> tipo ?: "Cita"
    }

    /**
     * El rótulo del chip de la cita en la agenda. La sesión de un plan dice que es
     * de un TRATAMIENTO: «Tratamiento · Procedimiento #1». Clínica García
     * (16/12/2026): con solo «Procedimiento #1» la doctora no distinguía una
     * consulta de una sesión del tratamiento. Gemelo de `etiquetaChipTipoCita` (web).
     */
    fun etiquetaChipTipo(tipo: String?, numeroSesion: Int?, conTratamiento: Boolean): String {
        val base = nombreTipo(tipo) + if (tipo == "Sesión" && numeroSesion != null) " #$numeroSesion" else ""
        return if (tipo == "Sesión" && conTratamiento) "Tratamiento · $base" else base
    }

    /**
     * ¿Esta cita EVALÚA (pide diagnóstico al completarla)? La Evaluación siempre;
     * la Consulta cuando es la única cita de entrada (medicina general, estética).
     * Gemelo de `esCitaQueEvalua()` en la web (lib/flujo.ts).
     */
    fun esCitaQueEvalua(tipo: String?): Boolean =
        tipo == "Evaluación" || (tipo == "Consulta" && usaConsulta && !usaEvaluacion && !atencionDirecta)

    /**
     * Al completar una cita, ¿se ofrece crear el plan de tratamiento? Gemelo de
     * `planTrasEvaluar` (lib/flujo.ts) → 'crear': la MISMA regla que abrió la
     * ventana "✓ Completar evaluación" ([esCitaQueEvalua]), no el tipo literal.
     * Bug: en estética / capilar la "Evaluación" es por dentro una Consulta y la
     * app solo lo ofrecía con tipo == "Evaluación".
     *
     * [porVentanaEvaluacion] = se cerró por esa ventana. El control de nutrición
     * se cierra directo (sin ventana, decidirCompletar) y no ofrece plan, como la
     * web. Lo dental lo resuelve la revisión con odontograma (quien llama).
     */
    fun ofrecePlanAlCompletar(tipo: String?, porVentanaEvaluacion: Boolean): Boolean =
        porVentanaEvaluacion && esCitaQueEvalua(tipo)

    /** ¿Se puede pasar esta cita a la Evaluación? Solo si el flujo la tiene. */
    fun pasaAEvaluacion(tipo: String?): Boolean = tipo == "Consulta" && usaEvaluacion

    /** ¿Esta clínica ofrece este tipo de cita al agendar? */
    fun usaTipo(tipo: String): Boolean = when (tipo) {
        "Consulta" -> usaConsulta
        "Evaluación" -> usaEvaluacion
        else -> true
    }

    /**
     * El flujo que rige cuando se elige una ESPECIALIDAD.
     *
     * En una clínica con fisioterapia y odontología el camino no es el mismo:
     * fisioterapia entra por Consulta —el paciente viene a contar qué le pasa—
     * y odontología no, porque ahí la primera visita YA es la revisión con
     * odontograma.
     *
     * Gemelo de `flujoDeEspecialidad()` en la web (lib/flujo.ts). Si cambia una,
     * cambia la otra.
     *
     * [propio] es el `flujo_preset` de la especialidad. NULL —el caso de casi
     * todas— devuelve este mismo flujo, que es lo que protege a las clínicas
     * que ya trabajan. Un JSON a medias se ignora ENTERO: heredar la mitad
     * dejaría una barra de recorrido sin sentido.
     */
    fun paraEspecialidad(propio: JsonObject?): FlujoClinica {
        if (propio == null) return this
        return paraEspecialidadValida(propio) ?: this
    }

    /**
     * Como [paraEspecialidad], sabiendo el NOMBRE de la especialidad: si no tiene
     * flujo propio guardado y es psiquiatría u otorrino, sigue el de medicina
     * general (Consulta → Controles → Alta, sin Evaluación). Gemelo de
     * `presetPropioDeEspecialidad` de la web. Todo lo demás, igual que antes.
     * Otorrino (2026-11-03): agregada a una clínica dental fuera del onboarding
     * heredaba el flujo dental y ofrecía «→ Evaluación» en cada consulta.
     */
    fun paraEspecialidad(propio: JsonObject?, nombre: String?): FlujoClinica {
        propio?.let { p -> paraEspecialidadValida(p)?.let { return it } }
        return if (esPsiquiatria(nombre) || esOtorrino(nombre)) FLUJO_MEDICINA_GENERAL else this
    }

    private fun paraEspecialidadValida(propio: JsonObject): FlujoClinica? {
        val usaC = (propio["usa_consulta"] as? JsonPrimitive)?.booleanOrNull ?: return null
        val usaE = (propio["usa_evaluacion"] as? JsonPrimitive)?.booleanOrNull ?: return null
        fun txt(k: String, porDefecto: String) =
            (propio[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: porDefecto
        return FlujoClinica(
            usaConsulta = usaC,
            usaEvaluacion = usaE,
            labelConsulta = txt("label_consulta", labelConsulta),
            labelEvaluacion = txt("label_evaluacion", labelEvaluacion),
            labelSesiones = txt("label_sesiones", labelSesiones),
            labelAlta = txt("label_alta", labelAlta),
            // De la especialidad, nunca heredada (como la web).
            atencionDirecta = (propio["atencion_directa"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    }
}

/** El preset de medicina general ('nutricion' en la web): Consulta → Controles → Alta. */
val FLUJO_MEDICINA_GENERAL = FlujoClinica(
    usaConsulta = true, usaEvaluacion = false,
    labelConsulta = "Consulta", labelEvaluacion = "Evaluación", labelSesiones = "Controles", labelAlta = "Alta",
)

data class ContextoStaff(
    val clinicaId: String,
    val clinicaNombre: String,
    val logoUrl: String?,
    val colorPrincipal: String?,
    val terminologiaProfesional: String,
    /** Cómo llama la clínica a sus pacientes (servidor viejo / sin configurar → Paciente). */
    val terminologiaPaciente: TerminologiaPaciente = TerminologiaPaciente(),
    val rol: String?,
    val nombre: String?,
    val permisos: Permisos,
    val plan: String?,
    val planEstado: PlanEstado,
    val miTerapeutaId: String?,
    val usaSesiones: Boolean,
    val flujo: FlujoClinica = FlujoClinica(),
    /**
     * ¿La clínica hace odontología? Decide si se muestra el odontograma. Lo
     * calcula la WEB (/api/staff/contexto, con `haceOdontologia`): la app no
     * tiene su propia versión de la regla. Default false: sin el dato, ninguna
     * clínica de otro rubro ve una pestaña que no le corresponde.
     */
    val haceOdontologia: Boolean = false,
    /**
     * Qué especialidades son dentales. En una clínica con fisio y odontología,
     * lo dental se decide POR CITA (`citaEsDental`) y por paciente
     * (`pacienteEsDental`), no por clínica. También lo arma la web.
     */
    val mapaDental: MapaDental = MapaDental(),
    /**
     * Qué especialidades son de fisioterapia (EVA, curva de dolor, renovación,
     * "No volvió"…). Por cita/tratamiento con `citaEsFisio`. Lo arma la web; un
     * backend sin el campo deja el mapa vacío y la app se comporta como antes.
     */
    val mapaFisio: MapaFisio = MapaFisio(),
    /**
     * Qué especialidades son de nutrición (pestaña ⚖️ Medidas, por paciente con
     * `pacienteEsNutricion`). Lo arma la web; un backend sin el campo deja el mapa
     * vacío y la ficha queda como antes.
     */
    val mapaNutricion: MapaNutricion = MapaNutricion(),
    /**
     * Qué especialidades son capilares (pestaña 💇 Tricoscopía, por paciente con
     * `pacienteEsCapilar`). Solo por el rubro GUARDADO. Lo arma la web; un backend
     * sin el campo deja el mapa vacío y la ficha queda como antes.
     */
    val mapaCapilar: MapaCapilar = MapaCapilar(),
    /**
     * Qué especialidades son de podología (pestaña 🦶 Evaluación del pie, por
     * paciente con `pacienteEsPodologia`; la web las reconoce por el NOMBRE).
     * Un backend sin el campo deja el mapa vacío y la pestaña no aparece.
     */
    val mapaPodologia: MapaPodologia = MapaPodologia(),
    /** Qué especialidades son de reumatología (pestaña 🦴 Evaluación articular). Backend sin el campo = vacío. */
    val mapaReumatologia: MapaReumatologia = MapaReumatologia(),
    /** 💉 Qué especialidades registran infiltraciones (y cuáles las apagaron). Backend sin el campo = vacío. */
    val mapaInfiltraciones: MapaInfiltraciones = MapaInfiltraciones(),
    /** 👂 Qué especialidades son de audiología (por el nombre, como la web). Backend sin el campo = vacío. */
    val mapaAudiologia: MapaReumatologia = MapaReumatologia(),
    /**
     * Qué especialidades son de estética (pestaña 💉 Aplicaciones, por paciente
     * con `pacienteEsEstetica`; solo el rubro guardado: capilar no cuenta). Un
     * backend sin el campo deja el mapa vacío y la pestaña no aparece.
     */
    val mapaEstetica: MapaEstetica = MapaEstetica(),
    /**
     * Qué especialidades son de ortodoncia (pestaña 😁 Ortodoncia, por paciente
     * con `pacienteEsOrtodoncia`, siempre dentro de lo dental; la web las reconoce
     * por el NOMBRE). Un backend sin el campo deja el mapa vacío y queda solo la
     * regla del servicio por nombre (`esServicioOrtodoncia`).
     */
    val mapaOrtodoncia: MapaOrtodoncia = MapaOrtodoncia(),
    /**
     * Qué especialidades son de pediatría (pestaña 👶 Crecimiento, por paciente
     * con `pacienteEsPediatria`; la web las reconoce por el NOMBRE). Un backend
     * sin `especialidadesPediatria`/`soloPediatria` deja el mapa vacío y la
     * pestaña no aparece.
     */
    val mapaPediatria: MapaPediatria = MapaPediatria(),
    /**
     * Qué especialidades son de gineco-obstetricia (pestaña 🤰 Embarazo, por
     * paciente con `pacienteEsGineco`; solo el rubro guardado 'ginecologia').
     * Un backend sin el campo deja el mapa vacío y la pestaña no aparece.
     */
    val mapaGineco: MapaGineco = MapaGineco(),
    val clinicas: List<ClinicaRef>,
    val tienePortal: Boolean,
    /** 🕘 Control de asistencia y 🧰 inventario clínico: agregados activos en la clínica (26/11/2026). Un backend viejo no los manda → false. */
    val asistenciaActiva: Boolean = false,
    val inventarioActivo: Boolean = false,
    /**
     * 💸 La caja de ESTA persona se acota al mes en curso (INHALA, 06/12/2026):
     * Finanzas sin «Año»/«Total» ni rangos viejos, el cierre sin días de meses
     * anteriores, sin la comparación con el mes pasado. Lo decide la web
     * (opción de la clínica + no es Admin ni ve Reportes); la app solo pone la
     * fecha ([CajaMesEnCurso]). Backend viejo → false → como siempre.
     */
    val cajaLimitadaAlMes: Boolean = false,
    /**
     * Multisede (lo resuelve la web en /api/staff/contexto con la MISMA regla que
     * SedeProvider: plan + interruptor + 2 sedes activas). Un backend viejo no
     * manda los campos → false / vacío / null y la app se ve igual que siempre.
     */
    val multiSede: Boolean = false,
    /** Sedes activas que ESTE usuario puede elegir (ya cruzadas con sedesPermitidas). */
    val sedes: List<SedeRef> = emptyList(),
    /** La principal: las filas SIN sede cuentan como suyas. */
    val sedePrincipalId: String? = null,
    /** perfiles.sede_actual_id (null es ambiguo: consolidado o sin elegir, como en la web). */
    val sedeActualId: String? = null,
    /** perfiles.sedes_permitidas. null = todas. */
    val sedesPermitidas: List<String>? = null,
    /**
     * Opción por clínica: los pacientes pertenecen a una sede. Solo tiene sentido con
     * multiSede. Un backend viejo no manda el campo → false (el paciente no lleva sede).
     */
    val pacientesPorSede: Boolean = false,
    /**
     * Módulos clínicos de la clínica (triaje, flujo médico, recetas). Los
     * resuelve la web con `resolverModulosClinicos` (interruptor o default del
     * rubro). Un backend sin el campo → todo apagado: la app se ve como siempre.
     */
    val modulosClinicos: ModulosClinicos = ModulosClinicos(),
    /**
     * false = el Admin no terminó el asistente de inicio (onboarding v2). Un
     * backend sin el campo → true (como siempre).
     */
    val onboardingCompleto: Boolean = true,
    /** 'visible' | 'minimizado' | 'descartado' | null (clínica de antes: DALU). */
    val primerosPasos: String? = null,
    /** Visible o minimizado: solo entonces hay tarjeta y píldoras. */
    val primerosPasosActivos: Boolean = false,
    /**
     * Multipaís: moneda ISO 4217, zona IANA y país ISO-2 POR DEFECTO de la clínica
     * (clinicas.*). Un backend viejo no los manda → PEN/America/Lima/PE (como
     * siempre). Para una sede: `ctx.monedaDeSede(id)` / `ctx.zonaDeSede(id)`
     * (ZonaClinica.kt). Formatear: `formatearDinero(monto, ctx.monedaDeSede(id))`.
     */
    val moneda: String = MONEDA_POR_DEFECTO,
    val zona: String = ZONA_POR_DEFECTO,
    val pais: String = PAIS_POR_DEFECTO,
    /** Dirección de la clínica (WhatsApp prearmado de la cita). Servidor viejo → null. */
    val clinicaDireccion: String? = null,
    /**
     * Ajuste por clínica `abono_paquete_agenda` (lo expone /api/staff/contexto
     * como `abonoPaqueteAgenda`): «💰 Abonar al paquete» también en la sesión
     * PENDIENTE de un paquete con deuda. Apagado por defecto: sin el campo
     * (backend viejo) o en false, el paquete se abona desde la ficha o en la
     * sesión ya atendida, como decidió DALU el 2026-10-14.
     */
    val abonoPaqueteAgenda: Boolean = false,
    /** 🕐 Formato de hora de la clínica ('12h' | '24h', web 03/12/2026). Servidor viejo → 12 h. */
    val formatoHora: String = pe.saniape.app.data.FormatoHora.DOCE,
    /** Horario de atención de la clínica (19/12/2026): el selector de hora va de apertura a cierre. */
    val horarioAtencion: List<pe.saniape.app.data.DiaAtencion> = emptyList(),
) {
    /** Permiso granular (mismo significado que puede() en la web). */
    fun puede(key: String): Boolean = when (key) {
        "pacientes" -> permisos.pacientes
        "citas" -> permisos.citas
        "agendar" -> permisos.agendar
        "agenda_equipo" -> permisos.agendaEquipo
        "sesiones" -> permisos.sesiones
        "pagos" -> permisos.pagos
        "finanzas" -> permisos.finanzas
        "comisiones" -> permisos.comisiones
        "servicios" -> permisos.servicios
        "equipo" -> permisos.equipo
        "ajustes" -> permisos.ajustes
        "reportes" -> permisos.reportes
        "marketing" -> permisos.marketing
        "sani" -> permisos.sani
        "datos_personales" -> permisos.datosPersonales
        "historia_clinica" -> permisos.historiaClinica
        else -> false
    }

    /** Feature del plan (gatea UI: ia, finanzas, comisiones, reservas...). */
    fun can(feature: String): Boolean = when (feature) {
        "finanzas" -> planEstado.features.finanzas
        "comisiones" -> planEstado.features.comisiones
        "reportes" -> planEstado.features.reportes
        "whatsapp" -> planEstado.features.whatsapp
        "ia" -> planEstado.features.ia
        "reservas" -> planEstado.features.reservas
        "derivaciones" -> planEstado.features.derivaciones
        "examenes" -> planEstado.features.examenes
        "fotosEvolutivas" -> planEstado.features.fotosEvolutivas
        "recuperacion" -> planEstado.features.recuperacion
        "actividadEquipo" -> planEstado.features.actividadEquipo
        "calendarioSync" -> planEstado.features.calendarioSync
        "citasVirtualesMeet" -> planEstado.features.citasVirtualesMeet
        "presupuestos" -> planEstado.features.presupuestos
        "escalas" -> planEstado.features.escalas
        "evaluacionArticular" -> planEstado.features.evaluacionArticular
        "notificacionesFlujo" -> planEstado.features.notificacionesFlujo
        else -> false
    }

    /** ¿Es gestor? (ve lista de pacientes con contacto). */
    val esGestor: Boolean get() = permisos.pacientes

    /** ¿Es Admin? (puede editar/borrar pagos; recepción solo registra). */
    val esAdmin: Boolean get() = rol == "Admin"

    /**
     * Quien mira es el PROFESIONAL que atiende (vinculado y no Admin), no
     * recepción: en la tarjeta de la cita su botón es ▶ Atender / ✓ Completar y
     * «🔔 Marcar llegada» / «✓ Confirmar» van a «⋯ Más» (16/12/2026). Gemela de
     * `esSoloAtencion` (lib/acciones-cita.ts).
     */
    val soloAtencion: Boolean get() = !esAdmin && miTerapeutaId != null

    /** Vista clínica: sin permiso de pacientes pero con sesiones/citas. */
    val modoClinico: Boolean get() = !permisos.pacientes && (permisos.sesiones || permisos.citas)

    /**
     * ¿El elemento (cita/sesión de terapeutaIdElemento) está en MI scope?
     * Si mi agenda está fijada a mí ([profesionalFijo]), solo lo mío; si no, todo.
     */
    fun enScope(terapeutaIdElemento: String?): Boolean =
        profesionalFijo == null || terapeutaIdElemento == profesionalFijo

    /**
     * Profesional al que queda FIJADO lo mío (agenda que veo; cita, sesión y
     * tratamiento que creo): el mío si estoy vinculado, salvo que sea Admin. El
     * Admin que además atiende ve la agenda de todos y elige a cualquiera, con él
     * mismo precargado — como la web. Una clínica puede tener varios Admin que
     * atienden y se asignan citas entre ellos (antes quedaban fijados a sí mismos).
     * Solo Admin (no todo gestor): la app no tiene filtro «mis citas», y un fisio
     * con permiso de pacientes (DALU) pasaría a ver la agenda de toda la clínica.
     * O quien tiene «Ver la agenda de todo el equipo» (`agenda_equipo`, 14/12/2026):
     * el permiso que la web da desde Roles para eso mismo.
     */
    val profesionalFijo: String? get() = if (esAdmin || permisos.agendaEquipo) null else miTerapeutaId

    /** ¿Puedo filtrar por personal? Solo si mi agenda no está fijada a mí ([profesionalFijo]). */
    val puedeFiltrarPorPersonal: Boolean get() = profesionalFijo == null

    /**
     * Scope para listar PACIENTES (lista y buscador). Si tengo permiso de pacientes
     * ([esGestor]) veo TODOS los de la clínica aunque esté vinculado a un terapeuta
     * (mismo criterio que la web: fisio con permiso pacientes = ve todo, como recepción).
     * Solo si NO soy gestor (modo clínico) se acota a mis pacientes ([miTerapeutaId]).
     * Antes se pasaba siempre miTerapeutaId → un fisio-gestor no veía a nadie en el
     * buscador (los pacientes en Consulta/Evaluación aún no tienen tratamiento suyo).
     */
    val scopePacientes: String? get() = if (esGestor) null else miTerapeutaId
}

data class Permisos(
    val pacientes: Boolean,
    val citas: Boolean,
    val agendar: Boolean = false,   // crear citas (recepción/admin); médicos solo ven
    /**
     * «Ver la agenda de todo el equipo» (web 14/12/2026, `agenda_equipo`): el
     * profesional vinculado que lo tiene ve a sus colegas, como recepción.
     */
    val agendaEquipo: Boolean = false,
    val sesiones: Boolean,
    val pagos: Boolean,
    val finanzas: Boolean,
    val comisiones: Boolean,
    val servicios: Boolean,
    val equipo: Boolean,
    val ajustes: Boolean,
    /** Reportes (web /reportes). Default false: un backend sin la clave no lo abre. */
    val reportes: Boolean = false,
    /** Marketing (campañas): junto con "servicios" abre Campañas, como la web. */
    val marketing: Boolean = false,
    /** Sani (conversaciones del bot). Default false: un backend sin la clave no abre la bandeja. */
    val sani: Boolean = false,
    /**
     * Datos personales (DNI, teléfono, contacto): verlos y editarlos. Default
     * false: un backend sin la clave no los muestra (antes la app no leía la
     * clave y `puede("datos_personales")` era siempre false).
     */
    val datosPersonales: Boolean = false,
    /**
     * Historia clínica: leer y escribir lo clínico (diagnóstico, notas/técnicas,
     * mejorías, observaciones, exámenes, recetas, evaluaciones, Resumen IA, PDF…).
     * Sin él (típicamente recepción de psicología) igual agenda, cobra y completa
     * sesión, pero sin ver lo clínico. Default TRUE: un backend sin la clave no le
     * quita nada a nadie (las clínicas de siempre siguen igual). El servidor
     * protege igual (403 en lecturas, ignora los campos clínicos al escribir).
     */
    val historiaClinica: Boolean = true,
)

data class PlanEstado(
    val efectivo: String,
    val vencido: Boolean,
    val diasRestantes: Int?,
    val features: PlanFeatures,
)

data class PlanFeatures(
    val finanzas: Boolean,
    val comisiones: Boolean,
    val reportes: Boolean,
    val whatsapp: Boolean,
    val ia: Boolean,
    val reservas: Boolean,
    val derivaciones: Boolean,
    val examenes: Boolean,
    val fotosEvolutivas: Boolean,
    /** Retención (CRM de recuperación): plan Plus. Backend sin el campo → false. */
    val recuperacion: Boolean = false,
    /**
     * Tope de espacio para documentos de la ficha (MB). null = sin límite
     * (Premium/Plus); Básico = 1024. Adjuntar documentos es de TODOS los planes.
     */
    val maxEspacioDocumentosMB: Int? = null,
    /** Actividad del equipo (reporte de quién registró qué): Plus. */
    val actividadEquipo: Boolean = false,
    /**
     * Agenda de Google Calendar: Premium/Plus la sincronizan sola; Básico = UNA
     * importación (lib/plan.ts `calendarioSync`). Backend sin el campo → true (lo
     * de siempre): igual el servidor decide y responde PLAN_SIN_SYNC.
     */
    val calendarioSync: Boolean = true,
    /**
     * Citas virtuales: el plan crea el Google Meet solo (Premium/Plus/prueba;
     * lib/plan.ts `citasVirtualesMeet`). Backend sin el campo → false: se ofrece
     * pegar el enlace (el servidor decide igual al crear la cita).
     */
    val citasVirtualesMeet: Boolean = false,
    /**
     * 🧾 Presupuestos y paquetes (Premium, Plus y prueba; lib/plan.ts
     * `presupuestos`). Básico o vencido: la pestaña se ve con 🔒 y el servidor
     * responde 403 PLAN_REQUERIDO. Backend sin el campo → false (candado).
     */
    val presupuestos: Boolean = false,
    /**
     * 📊 Escalas del paciente (Premium, Plus y prueba; lib/plan.ts `escalas`).
     * Básico o vencido: no aparecen al completar y el servidor responde 403
     * PLAN_REQUERIDO. Backend sin el campo → false.
     */
    val escalas: Boolean = false,
    /** 🦴 Evaluación articular y 💉 infiltraciones (Premium, Plus y prueba; lib/plan.ts `evaluacionArticular`). Backend sin el campo → false. */
    val evaluacionArticular: Boolean = false,
    /**
     * 🔔 Aviso al celular del profesional cuando llega su paciente (Plus y prueba;
     * lib/plan.ts `notificacionesFlujo`). En la agenda decide que «🔔 Llegó» sin
     * sala médica vaya a la vista ([llegoALaVista]). Backend sin el campo → false.
     */
    val notificacionesFlujo: Boolean = false,
)

data class ClinicaRef(val id: String, val nombre: String)

/** Una sede de la clínica (multisede). */
data class SedeRef(
    val id: String,
    val nombre: String,
    val direccion: String? = null,
    val distrito: String? = null,
    val esPrincipal: Boolean = false,
    /** Multipaís: ya resueltos por la web (sede → clínica). null = backend viejo → los de la clínica. */
    val moneda: String? = null,
    val zona: String? = null,
    val pais: String? = null,
)

/**
 * ¿La ficha del paciente muestra datos personales (teléfono, DNI, correo,
 * WhatsApp/portal) y deja editarlo, darlo de baja o reactivarlo? Es el
 * `!accesoClinico` de la web: solo con el permiso 'datos_personales'.
 */
fun verDatosPersonalesFicha(ctx: ContextoStaff): Boolean = ctx.puede("datos_personales")

/**
 * ¿Esta persona ve la historia clínica (diagnóstico, notas de sesión, exámenes,
 * recetas, evaluaciones, Resumen IA, PDF…)? Permiso 'historia_clinica'. Sin él,
 * la app oculta lo clínico y deja lo operativo: agendar, tratamientos y su
 * progreso, pagos, presupuestos y consentimientos.
 */
fun verHistoriaClinica(ctx: ContextoStaff): Boolean = ctx.puede("historia_clinica")

/**
 * [verHistoriaClinica] del contexto cargado, para los repos que arman listas sin
 * recibir el contexto (retención). Sin contexto todavía → true, como siempre.
 */
fun verHistoriaClinicaActual(): Boolean = StaffContextoRepo.actual?.let(::verHistoriaClinica) ?: true

/**
 * `verHistoriaClinica(ctx)` para los composables del panel de clínica (se provee
 * en `ClinicaConTabs`, junto a la terminología). Lo usan las piezas hondas
 * (filas de sesión, modales de completar) que no reciben el contexto. Default
 * true: fuera del panel, o en un test, todo se ve como siempre.
 */
val LocalVerHistoriaClinica = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Aviso sobrio que reemplaza lo clínico oculto (una sola vez por pantalla). */
const val AVISO_HISTORIA_CLINICA_OCULTA =
    "🔒 La historia clínica solo la ven los profesionales y quien autorice el administrador."
