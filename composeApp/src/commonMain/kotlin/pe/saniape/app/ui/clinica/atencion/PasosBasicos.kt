package pe.saniape.app.ui.clinica.atencion

import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.AtencionRepo
import pe.saniape.app.data.staff.ConsentimientoApp
import pe.saniape.app.data.staff.DatosConsultaApp
import pe.saniape.app.data.staff.FraseFrecuenteApp
import pe.saniape.app.data.staff.MEDICIONES_TRIAJE
import pe.saniape.app.data.staff.leerCamposTriaje
import pe.saniape.app.data.staff.requiereConsentimiento
import pe.saniape.app.ui.AccionesNativas
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.agenda.modales.VitalesCampos
import pe.saniape.app.ui.clinica.odontologia.recordarReconocedorVoz
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.theme.Sania

// ─────────────────────────────────────────────────────────────────────────────
// PASOS BÁSICOS de la consulta guiada: Motivo, Vitales, Examen y Procedimiento.
// Gemelos de los bloques de ConsultaGuiada.tsx (mismos textos) y del campo con
// frases rápidas (CampoConFrases.tsx). Todo escribe en el borrador del VM; el
// guardado (a mano o al cambiar de paso) lo hace AtencionViewModel.
// ─────────────────────────────────────────────────────────────────────────────

/** Paso "Motivo y anamnesis" (solo consulta). */
@Composable
internal fun PasoMotivo(vm: AtencionViewModel, d: DatosConsultaApp, soloLectura: Boolean) {
    val dental = d.flags.dental
    val t = vm.borrador.textos
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CampoTextoClinico(
            label = "Motivo de consulta",
            valor = t["motivo_consulta"].orEmpty(), onChange = { vm.texto("motivo_consulta", it) },
            frases = frasesDe(d, "motivo", vm.pediatria, vm.derma, vm.oftalmo, vm.otorrino, vm.nutri), soloLectura = soloLectura, minLineas = 2,
            placeholder = when {
                dental -> "Ej. Dolor dental al masticar"
                vm.nutri -> "Ej. Quiere bajar de peso · control mensual"
                d.flags.variante == "fisio" -> "Ej. Dolor lumbar al agacharse"
                d.flags.variante == "estetica" -> "Ej. Arrugas en la frente y manchas"
                d.flags.variante == "capilar" -> "Ej. Caída del cabello desde hace 6 meses"
                d.flags.variante == "podologia" -> "Ej. Uña encarnada en el dedo gordo"
                vm.oftalmo -> "Ej. Ve borroso de cerca, le cuesta leer"
                vm.otorrino -> "Ej. Oído tapado y zumbido desde hace 1 semana"
                vm.reuma -> "Ej. Dolor e hinchazón en manos, rigidez por las mañanas"
                vm.trauma -> "Ej. Dolor de rodilla tras una caída"
                else -> "Ej. Dolor de garganta y fiebre"
            },
        )
        CampoTextoClinico(
            label = if (dental) "Tiempo de enfermedad (opcional)" else if (vm.nutri) "Desde cuándo (opcional)" else "Tiempo de enfermedad",
            valor = t["tiempo_enfermedad"].orEmpty(), onChange = { vm.texto("tiempo_enfermedad", it) },
            frases = frasesDe(d, "tiempo", vm.pediatria, vm.derma, vm.oftalmo, vm.otorrino, vm.nutri), soloLectura = soloLectura, minLineas = 1,
            placeholder = if (vm.nutri) "Ej. Hace 1 año · subió 8 kg tras el embarazo" else "Ej. 3 días · inicio brusco · curso progresivo",
        )
        CampoTextoClinico(
            label = if (dental) "Enfermedad actual" else if (vm.nutri) "Cómo le fue desde la última vez" else "Relato / síntomas y signos principales",
            valor = t["relato"].orEmpty(), onChange = { vm.texto("relato", it) },
            frases = emptyList(), soloLectura = soloLectura, minLineas = 4,
            placeholder = if (vm.nutri) "Pudo seguir el plan, qué le costó, cómo se siente, cambios de ánimo o energía…" else "Relato cronológico…",
        )
        // Oftalmología: «Antecedentes oftalmológicos» (en `observaciones`, como la web) en vez de funciones biológicas.
        if (vm.oftalmo) {
            CampoTextoClinico(
                label = "Antecedentes oftalmológicos",
                valor = t["observaciones"].orEmpty(), onChange = { vm.texto("observaciones", it) },
                frases = emptyList(), soloLectura = soloLectura, minLineas = 2,
                placeholder = "Uso de lentes desde…, cirugías o golpes en los ojos, glaucoma en la familia, diabetes, hipertensión…",
            )
        }
        if (!dental && !vm.oftalmo) {
            CampoTextoClinico(
                label = if (vm.nutri) "Apetito, digestión y sueño (opcional)" else "Funciones biológicas",
                valor = t["funciones_biologicas"].orEmpty(), onChange = { vm.texto("funciones_biologicas", it) },
                frases = emptyList(), soloLectura = soloLectura, minLineas = 1,
                placeholder = if (vm.nutri) "Apetito, sed, digestión, deposiciones, sueño" else "Apetito, sed, sueño, orina, deposiciones",
            )
        }
        // Nutrición: su evaluación (el `examen_fisico` de su consulta) va aquí, sin paso aparte (como la web).
        if (vm.nutri) {
            CampoTextoClinico(
                label = "Evaluación nutricional: hábitos y alimentación",
                valor = t["examen_fisico"].orEmpty(), onChange = { vm.texto("examen_fisico", it) },
                frases = frasesDe(d, "examen", nutri = true), soloLectura = soloLectura, minLineas = 3,
                placeholder = "Qué come en un día normal (recordatorio de 24 horas), horarios, antojos, alergias o intolerancias, actividad física…",
                porLinea = true,
            )
        }
    }
}

/**
 * Paso "Funciones vitales": las del triaje, editables. Muestra las mediciones
 * que toma la clínica ([leerCamposTriaje]) más la presión (la consulta siempre
 * la ofrece) y cualquier otra que ya tenga un valor guardado (no se esconde un
 * dato cargado).
 */
@Composable
internal fun PasoVitales(vm: AtencionViewModel, d: DatosConsultaApp, soloLectura: Boolean) {
    val c = Sania.colors
    val valores = vm.borrador.vitales
    val campos = remember(d.modulos.camposTriaje, valores) { camposVitalesConsulta(d.modulos.camposTriaje, valores) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Triaje PRESTADO de otra cita de hoy: solo se usa si el médico toca el botón.
        val triajeHoy = vm.triajePrestado
        if (triajeHoy != null && !soloLectura) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.infoBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                if (vm.triajeUsado) {
                    Text("✓ " + pe.saniape.app.data.staff.avisoTriajeHoy(triajeHoy) +
                        ". Revísalas; se guardan en esta consulta al guardar.",
                        color = c.info, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Text("🩺 Ya le tomaron los signos vitales hoy en otra cita.",
                        color = c.info, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.info)
                            .clickable { vm.usarTriajeDeHoy() }.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(pe.saniape.app.data.staff.botonUsarTriajeHoy(triajeHoy),
                            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text(
            (if (d.atencion?.triaje_at != null || vm.triajeUsado) "Tomadas en el triaje; puedes corregirlas." else "Sin triaje: regístralas aquí.") +
                (if (d.flags.dental) " En odontología son opcionales." else ""),
            color = c.textoSuave, fontSize = 12.sp,
        )
        VitalesCampos(
            valores = valores,
            // Solo se mandan al VM las claves que cambiaron (cada vital() marca sucio).
            onChange = { m -> m.forEach { (k, v) -> if (valores[k].orEmpty() != v) vm.vital(k, v) } },
            edad = d.flags.edad,
            campos = campos,
            habilitado = !soloLectura,
        )
    }
}

/**
 * Paso "Examen físico" / "Examen estomatológico" (solo consulta). En
 * PSIQUIATRÍA (vm.psiq) va primero el "Examen mental" con sus frases y las
 * "📋 Escalas"; el examen físico pasa a opcional (como ConsultaGuiada.tsx).
 */
@Composable
internal fun PasoExamen(vm: AtencionViewModel, d: DatosConsultaApp, soloLectura: Boolean, acciones: AccionesNativas) {
    val dental = d.flags.dental
    val psiq = vm.psiq
    val examenOft = vm.borrador.examenOftalmo
    val oftalmo = vm.examenOftalmoActivo && examenOft != null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Oftalmología (2026-10-30): el examen estructurado primero; el campo de texto queda para "otros hallazgos".
        if (oftalmo && examenOft != null) {
            ExamenOftalmologico(valor = examenOft, onChange = { vm.examenOftalmo(it) }, soloLectura = soloLectura)
            BotonRecetaLentes(vm, d, examenOft, acciones)
        }
        // 👂 Audiología (24/11/2026, como la web): la evaluación auditiva por pasos, ligada a esta cita.
        val mapaAudio = pe.saniape.app.data.staff.StaffContextoRepo.actual?.mapaAudiologia
        val pacId = d.cita.paciente_id ?: d.cita.paciente?.id
        if (!soloLectura && mapaAudio != null && pacId != null &&
            pe.saniape.app.data.staff.citaEsReumatologia(mapaAudio, d.cita.especialidad_id)) {
            pe.saniape.app.ui.clinica.audiologia.EvaluacionAuditivaDeCita(
                pacienteId = pacId, pacienteNombre = d.cita.paciente?.nombre.orEmpty(), citaId = d.cita.id, fechaCita = d.cita.fecha,
            )
        }
        if (psiq) {
            CampoTextoClinico(
                label = "Examen mental",
                valor = vm.borrador.examenMental.orEmpty(), onChange = { vm.examenMental(it) },
                frases = frasesExamenMental(d), soloLectura = soloLectura, minLineas = 7,
                placeholder = "Porte, conciencia, atención, lenguaje, afecto, pensamiento, percepción, juicio, riesgo…",
                porLinea = true,
            )
            EscalasConsulta(
                valor = vm.borrador.escalas.orEmpty(),
                instrumentos = vm.instrumentos,
                cargando = vm.cargandoInstrumentos,
                soloLectura = soloLectura,
                sexo = pe.saniape.app.data.staff.sexoHc(d.cita.paciente),
                onReintentarInstrumentos = { vm.cargarInstrumentos() },
                onChange = { vm.escalas(it) },
            )
        }
        CampoTextoClinico(
            label = when {
                dental -> "Examen clínico estomatológico (extra e intraoral)"
                psiq -> "Examen físico (opcional)"
                oftalmo -> "Otros hallazgos del examen (opcional)"
                vm.otorrino -> "Examen otorrinolaringológico (oídos, nariz, garganta y cuello)"
                else -> "Examen físico: general y regional"
            },
            valor = vm.borrador.textos["examen_fisico"].orEmpty(), onChange = { vm.texto("examen_fisico", it) },
            frases = frasesDe(d, "examen", vm.pediatria, vm.derma, vm.oftalmo, vm.otorrino, vm.nutri), soloLectura = soloLectura, minLineas = if (psiq || oftalmo) 3 else 6,
            placeholder = when {
                dental -> "Ej. Tejidos blandos sin alteraciones; pieza 36 con cavidad profunda…"
                vm.reuma -> "Ej. BEG. Sinovitis en MCF e IFP de ambas manos, squeeze test positivo…"
                vm.trauma -> "Ej. Rodilla derecha: edema leve, dolor en interlínea medial, McMurray positivo…"
                else -> "Ej. BEG, LOTEP. Orofaringe congestiva, amígdalas hipertróficas con exudado…"
            },
            porLinea = true,
        )
        if (dental) {
            Text("Los hallazgos por pieza van en el 🦷 Odontograma (arriba).", color = Sania.colors.textoSuave, fontSize = 12.sp)
        }
    }
}

/**
 * Paso "Consentimiento y procedimiento" (cita de procedimiento): estado del
 * consentimiento con 🖨 Imprimir y ✍ Firmó / No aceptó, y la nota del
 * procedimiento realizado.
 */
@Composable
internal fun PasoProcedimiento(vm: AtencionViewModel, d: DatosConsultaApp, soloLectura: Boolean, acciones: AccionesNativas) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var imprimiendo by remember { mutableStateOf<String?>(null) }
    val cis = d.consentimientos.filter { it.estado != "Anulado" }
    // Regla de la web: lo pide el servicio si tiene alguna plantilla ACTIVA
    // (sin plantilla el servidor no emite nada ni avisa).
    val requiere = requiereConsentimiento(d.cita)

    fun imprimir(ci: ConsentimientoApp) {
        if (imprimiendo != null) return
        imprimiendo = ci.id
        scope.launch {
            val html = AtencionRepo.htmlImprimible("consentimiento", ci.id)
            imprimiendo = null
            if (html != null) acciones.abrirHtml(html, "Consentimiento informado")
            else Toaster.error("No se pudo abrir el consentimiento. Revisa tu conexión.")
        }
    }

    // En el scope del VM (vm.accionando = "firma:<id>"): cambiar de paso a mitad
    // del envío no lo corta ni rehabilita los botones.
    fun marcar(ci: ConsentimientoApp, resultado: String) {
        vm.lanzar("firma:${ci.id}") {
            val ok = vm.accionPlan { AtencionRepo.firmaConsentimiento(d.cita.id, ci.id, resultado) }
            if (ok) Toaster.exito(if (resultado == "Firmado") "Consentimiento firmado registrado" else "Negativa registrada")
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            Text("📄 Consentimiento informado", color = c.navy, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            when {
                cis.isEmpty() && !requiere -> Text(
                    "Este servicio no tiene plantilla de consentimiento asociada (Configuración → Historia clínica). " +
                        "Si el procedimiento la requiere, emítela desde la ficha.",
                    color = c.textoSuave, fontSize = 13.sp,
                )
                cis.isEmpty() -> Text(
                    "El consentimiento todavía no se generó. Vuelve a abrir la atención o emítelo desde la ficha.",
                    color = c.textoSuave, fontSize = 13.sp,
                )
                else -> cis.forEach { ci ->
                    FilaConsentimiento(
                        ci = ci,
                        puedeFirmar = ci.estado == "Pendiente" && !soloLectura,
                        ocupado = vm.accionando != null,
                        imprimiendo = imprimiendo == ci.id,
                        onImprimir = { imprimir(ci) },
                        onFirmo = { marcar(ci, "Firmado") },
                        onNoAcepto = { marcar(ci, "Rechazado") },
                    )
                }
            }
            if (cis.any { it.estado == "Pendiente" }) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Imprímelo, que lo firmen el ${LocalTerminologiaPaciente.current.paciente} (con huella) y el profesional, y regístralo aquí antes de " +
                        "realizar el procedimiento. La foto del papel firmado se adjunta desde la ficha.",
                    color = c.pend, fontSize = 12.sp,
                )
            }
        }
        CampoTextoClinico(
            label = "Procedimiento realizado",
            valor = vm.borrador.textos["nota_procedimiento"].orEmpty(), onChange = { vm.texto("nota_procedimiento", it) },
            frases = emptyList(), soloLectura = soloLectura, minLineas = 6,
            placeholder = "Técnica, anestesia usada, hallazgos, material, complicaciones…",
        )
    }
}

/** Nombre de cada estado del consentimiento (NOMBRE_ESTADO_CI de la web). */
internal val NOMBRE_ESTADO_CI = mapOf(
    "Pendiente" to "Pendiente de firma",
    "Firmado" to "Firmado (aceptó)",
    "Rechazado" to "Rechazado (no aceptó)",
    "Revocado" to "Revocado",
    "Anulado" to "Anulado",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaConsentimiento(
    ci: ConsentimientoApp,
    puedeFirmar: Boolean,
    ocupado: Boolean,
    imprimiendo: Boolean,
    onImprimir: () -> Unit,
    onFirmo: () -> Unit,
    onNoAcepto: () -> Unit,
) {
    val c = Sania.colors
    val (fg, bg) = when (ci.estado) {
        "Pendiente" -> c.pend to c.pendBg
        "Firmado" -> c.ok to c.okBg
        "Rechazado" -> c.error to c.errorBg
        "Revocado" -> c.purple to c.purpleBg
        else -> c.textoSuave to c.chipBg
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(ci.procedimiento.ifBlank { "Procedimiento" }, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.CenterVertically))
            Insignia(NOMBRE_ESTADO_CI[ci.estado] ?: ci.estado, fg, bg, Modifier.align(Alignment.CenterVertically))
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonChico(if (imprimiendo) "Abriendo…" else "🖨 Imprimir", c.navy, c.superficie, borde = c.borde,
                habilitado = !imprimiendo, onClick = onImprimir)
            if (puedeFirmar) {
                BotonChico("✍ Firmó (aceptó)", c.sobreNavy, c.ok, habilitado = !ocupado, onClick = onFirmo)
                BotonChico("No aceptó", c.textoSuave, c.superficie, borde = c.borde, habilitado = !ocupado, onClick = onNoAcepto)
            }
        }
    }
}

// ── Campo de texto clínico con frases rápidas y dictado ──────────────────────

/**
 * Dueño del dictado de la pantalla: el campo que tiene el micrófono (su token),
 * o null. Uno a la vez: dos reconocedores continuos se pelean el micrófono. Lo
 * provee [PantallaAtencion]; sin proveedor cada campo dicta por su cuenta.
 */
internal val LocalDictadoActivo = staticCompositionLocalOf<MutableState<Any?>?> { null }

/** Chips visibles antes de "+N más" (en móvil una lista larga empuja el formulario). */
private const val CHIPS_VISIBLES = 10

/**
 * Campo de texto de la atención (gemelo de CampoConFrases.tsx):
 *  - Chips debajo con las frases que aprendió la clínica: tocar uno AGREGA su
 *    frase al final (con coma, o en otra línea si [porLinea]); nunca reemplaza.
 *    Puesto = ✓; tocarlo otra vez lo quita.
 *  - 🎤 dicta con el reconocedor del sistema: cada frase terminada se AGREGA al
 *    final con un espacio. Un toque graba sin parar (manos libres); otro toque
 *    lo detiene.
 * El texto sigue siendo libre: el médico edita lo que quiera.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CampoTextoClinico(
    label: String,
    valor: String,
    onChange: (String) -> Unit,
    frases: List<FraseFrecuenteApp>,
    soloLectura: Boolean,
    minLineas: Int = 3,
    placeholder: String? = null,
    /** true = las frases van una por línea (examen, indicaciones); false = con coma. */
    porLinea: Boolean = false,
    /**
     * Autocompletado (gemelo de CampoConFrases.tsx): lo que se ofrece para el
     * fragmento en curso mientras se escribe. Vacío = sin autocompletado.
     */
    opciones: List<String> = emptyList(),
    /** Chips visibles antes de "+N más". */
    chipsVisibles: Int = CHIPS_VISIBLES,
    /** false = sin la etiqueta encima (el contexto ya la muestra, p. ej. el tiempo de comida). */
    mostrarEtiqueta: Boolean = true,
) {
    val c = Sania.colors
    var enfocado by remember { mutableStateOf(false) }
    val sugerencias = remember(valor, opciones, porLinea) {
        if (opciones.isEmpty()) emptyList() else sugerirPara(fragmentoEnCurso(valor, porLinea), opciones)
    }
    // El dictado llega por callback: siempre sobre el valor y el onChange de AHORA.
    val valorActual by rememberUpdatedState(valor)
    val onChangeActual by rememberUpdatedState(onChange)
    var escuchando by remember { mutableStateOf(false) }
    var parcial by remember { mutableStateOf("") }
    var todos by remember { mutableStateOf(false) }
    // Un solo dictado por pantalla: este campo es dueño si su token es el activo.
    val dueno = LocalDictadoActivo.current
    val yo = remember { Any() }
    val esActivo = dueno == null || dueno.value === yo

    val dictado = recordarReconocedorVoz(
        onTexto = { t, final ->
            if (final) {
                parcial = ""
                if (t.isNotBlank()) onChangeActual(agregarDictado(valorActual, t))
            } else parcial = t
        },
        onEscuchando = {
            escuchando = it
            if (!it) {
                parcial = ""
                // Terminó (■, error o fin): suelta el micrófono si todavía era suyo.
                if (dueno != null && dueno.value === yo) dueno.value = null
            }
        },
        onError = { Toaster.error(it) },
    )
    // Si el campo pasa a solo lectura se deja de escuchar.
    LaunchedEffect(soloLectura) { if (soloLectura && escuchando) dictado.detener() }
    // Otro campo tomó el micrófono (o la pantalla lo soltó): este se detiene.
    LaunchedEffect(esActivo) { if (!esActivo && escuchando) dictado.detener() }
    // Al salir de la composición (cambio de paso, salir de la atención) se corta
    // y se libera el turno.
    DisposableEffect(Unit) {
        onDispose {
            if (escuchando) dictado.detener()
            if (dueno != null && dueno.value === yo) dueno.value = null
        }
    }

    Column(Modifier.fillMaxWidth()) {
        if (mostrarEtiqueta) EtqForm(label)
        OutlinedTextField(
            value = valor,
            onValueChange = onChange,
            enabled = !soloLectura,
            minLines = minLineas,
            colors = coloresCampoClinico(),
            placeholder = placeholder?.let { p -> { Text(p, color = c.textoSuave, fontSize = 13.sp) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, color = c.texto),
            trailingIcon = if (!soloLectura && dictado.disponible) {
                {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .background(if (escuchando) c.error else c.chipBg)
                            .clickable {
                                if (escuchando) dictado.detener()
                                else {
                                    dueno?.value = yo
                                    dictado.iniciarContinuo()
                                }
                            }
                            .semantics { contentDescription = if (escuchando) "Detener dictado" else "Dictar $label" },
                        contentAlignment = Alignment.Center,
                    ) { Text(if (escuchando) "■" else "🎤", fontSize = 15.sp, color = if (escuchando) c.sobreNavy else c.navy) }
                }
            } else null,
            modifier = Modifier.fillMaxWidth().onFocusChanged { enfocado = it.isFocused },
        )
        // Autocompletado: solo en el campo donde se escribe; tocar una opción
        // completa el fragmento en curso y conserva lo anterior.
        if (!soloLectura && enfocado && sugerencias.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(c.fondo).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)),
            ) {
                sugerencias.forEach { s ->
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 40.dp)
                            .clickable { onChange(completarFragmento(valor, s, porLinea)) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text(s, color = c.texto, fontSize = 13.sp) }
                }
            }
        }
        if (escuchando) {
            Text(
                if (parcial.isBlank()) "🎙 Escuchando… toca ■ para terminar." else "🎙 $parcial",
                color = c.error, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (!soloLectura && frases.isNotEmpty()) {
            val visibles = if (todos) frases else frases.take(chipsVisibles)
            val ocultos = frases.size - visibles.size
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visibles.forEach { f ->
                    val puesto = fraseUsada(valor, f.texto)
                    ChipFrase(
                        texto = (if (puesto) "✓ " else "+ ") + (f.etiqueta ?: etiquetaFrase(f.texto)),
                        puesto = puesto,
                        onClick = { onChange(if (puesto) quitarFrase(valor, f.texto, porLinea) else insertarFrase(valor, f.texto, porLinea)) },
                    )
                }
                if (ocultos > 0) {
                    Box(
                        Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .clickable { todos = true }.padding(horizontal = 12.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("+$ocultos más", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

/**
 * Los colores del formulario, pero en solo lectura el texto se lee entero (el
 * gris apagado de Material es para campos inactivos, no para leer una HC).
 */
@Composable
private fun coloresCampoClinico(): TextFieldColors {
    val c = Sania.colors
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.texto, unfocusedTextColor = c.texto, disabledTextColor = c.texto,
        cursorColor = c.navy,
        focusedBorderColor = c.navy, unfocusedBorderColor = c.borde, disabledBorderColor = c.borde,
        focusedContainerColor = c.superficie, unfocusedContainerColor = c.superficie, disabledContainerColor = c.fondo,
    )
}

@Composable
private fun ChipFrase(texto: String, puesto: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.pill.dp)
    Box(
        Modifier.heightIn(min = 32.dp).widthIn(max = 300.dp).clip(forma)
            .background(if (puesto) c.navy else c.chipBg)
            .border(1.dp, if (puesto) c.navy else c.borde, forma)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(texto, color = if (puesto) c.sobreNavy else c.navy, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Insignia(texto: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(texto, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun BotonChico(
    texto: String, fg: Color, bg: Color, borde: Color? = null, habilitado: Boolean = true, onClick: () -> Unit,
) {
    val forma = RoundedCornerShape(Sania.shape.sm.dp)
    var m = Modifier.heightIn(min = 36.dp).clip(forma).background(if (habilitado) bg else bg.copy(alpha = 0.5f))
    if (borde != null) m = m.border(1.dp, borde, forma)
    Box(
        m.clickable(enabled = habilitado, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
}

// ── Puras (gemelas de lib/frases-clinicas.ts) ────────────────────────────────

/**
 * Frases aprendidas de un campo, las más usadas primero. Odontología guarda
 * aparte con prefijo (`odonto_motivo`), como `claveFrase` de la web.
 * PEDIATRÍA, DERMATOLOGÍA, OFTALMOLOGÍA y OTORRINO (varianteFrases de la web):
 * su base delante, y lo aprendido en las mismas claves que medicina
 * (frasesConBase). En las ACOTADAS (oftalmo, otorrino) lo aprendido que es
 * base de otra variante no sale y va después de su base (como la web).
 */
internal fun frasesDe(
    d: DatosConsultaApp, campo: String, pediatria: Boolean = false, derma: Boolean = false,
    oftalmo: Boolean = false, otorrino: Boolean = false, nutri: Boolean = false,
): List<FraseFrecuenteApp> {
    val clave = if (d.flags.dental) "odonto_$campo" else campo
    val aprendidas = d.frases.filter { it.campo == clave && it.texto.isNotBlank() }
        .distinctBy { normalizarFrase(it.texto) }
        .sortedByDescending { it.usos }
    // Fisioterapia, estética, capilar y podología (2026-11-28): la variante la manda el servidor
    // (`flags.variante`); cada una con su base y sin nada de medicina.
    val delServidor = d.flags.variante?.takeIf { it in VARIANTES_DEL_SERVIDOR }
    val variante = if (d.flags.dental) "odonto" else delServidor
        ?: varianteFrases(derma = derma, pediatria = pediatria, oftalmo = oftalmo, otorrino = otorrino, nutri = nutri)
    return frasesConBase(
        basePropia(variante, campo), aprendidas,
        ajenas = frasesAjenas(variante, campo), baseAntes = tieneBasePropia(variante, campo),
    )
}

/**
 * La variante de frases (varianteFrases de la web, sin dental/gineco/psiq, que
 * se deciden antes): dermatología gana a pediatría, pediatría a oftalmología y
 * oftalmología a otorrino. Ninguna → "medicina".
 */
internal fun varianteFrases(
    derma: Boolean = false, pediatria: Boolean = false, oftalmo: Boolean = false, otorrino: Boolean = false, nutri: Boolean = false,
): String = when {
    derma -> "derma"
    pediatria -> "pediatria"
    oftalmo -> "oftalmo"
    otorrino -> "otorrino"
    // Nutrición (2026-11-28): sus motivos, hábitos e indicaciones; nunca los de medicina.
    nutri -> "nutri"
    else -> "medicina"
}

/** Las bases que la app MUESTRA como chips (medicina, odonto… solo aprenden: no traen base en la app). */
private fun basesConChips(variante: String): Map<String, List<FraseFrecuenteApp>>? = when (variante) {
    "derma" -> FRASES_BASE_DERMA
    "pediatria" -> FRASES_BASE_PEDIATRIA
    "oftalmo" -> FRASES_BASE_OFTALMO
    "otorrino" -> FRASES_BASE_OTORRINO
    "nutri" -> FRASES_BASE_NUTRICION
    "fisio" -> FRASES_BASE_FISIO
    "estetica" -> FRASES_BASE_ESTETICA
    "capilar" -> FRASES_BASE_CAPILAR
    "podologia" -> FRASES_BASE_PODOLOGIA
    // Reumatología y traumatología (07/12/2026): la variante la manda el servidor.
    "reuma" -> FRASES_BASE_REUMA
    "trauma" -> FRASES_BASE_TRAUMA
    else -> null
}

private fun basePropia(variante: String, campo: String): List<FraseFrecuenteApp> = basesConChips(variante)?.get(campo).orEmpty()

/** Especialidades de UN órgano (VARIANTES_ACOTADAS de la web): lo general de medicina no les sirve. */
internal val VARIANTES_ACOTADAS = setOf("oftalmo", "otorrino", "reuma", "trauma", "nutri", "fisio", "estetica", "capilar", "podologia")

/** Las variantes que la app toma de `flags.variante` (no tienen bandera propia en el ViewModel). */
internal val VARIANTES_DEL_SERVIDOR = setOf("fisio", "estetica", "capilar", "podologia", "reuma", "trauma")

/** Todos los textos base de una variante para un campo (los que la app muestra y los que solo conoce). */
private fun textosBase(variante: String, campo: String): List<String> =
    basesConChips(variante)?.get(campo)?.map { it.texto } ?: TEXTOS_BASE_OTRAS_VARIANTES[variante]?.get(campo).orEmpty()

/** Las variantes de FRASES_BASE de la web. */
private val TODAS_LAS_VARIANTES = listOf("medicina", "odonto", "psiq", "psico", "gineco", "derma", "oftalmo", "otorrino", "pediatria", "nutri",
    "fisio", "estetica", "capilar", "podologia", "reuma", "trauma")

/**
 * frasesAjenas de la web: las frases base de OTRAS variantes para ese campo
 * (sin las que también tiene la propia), normalizadas. Solo en las acotadas;
 * las demás no excluyen nada (lo de siempre).
 */
internal fun frasesAjenas(variante: String, campo: String): Set<String> {
    if (variante !in VARIANTES_ACOTADAS) return emptySet()
    val propias = textosBase(variante, campo).flatMap { lineasDe(it) }.map { normalizarFrase(it) }.toSet()
    return TODAS_LAS_VARIANTES.filter { it != variante }
        .flatMap { v -> textosBase(v, campo).flatMap { lineasDe(it) } }
        .map { normalizarFrase(it) }
        .filter { it !in propias }
        .toSet()
}

/** ¿Variante acotada con base propia para ese campo? Lo aprendido va después de su base. */
internal fun tieneBasePropia(variante: String, campo: String): Boolean =
    variante in VARIANTES_ACOTADAS && basesConChips(variante)?.containsKey(campo) == true

/**
 * Frases base del examen mental (EXAMEN_MENTAL de lib/frases-clinicas.ts): el
 * bloque "normal" y cada componente por separado.
 */
internal val FRASES_BASE_EXAMEN_MENTAL: List<String> = run {
    val porte = "Porte y actitud: aseado, colaborador, contacto visual adecuado"
    val conciencia = "Lúcido, orientado en tiempo, espacio y persona"
    val atencion = "Atención y concentración conservadas"
    val lenguaje = "Lenguaje fluido, coherente, de tono y velocidad normales"
    val afecto = "Afecto eutímico, resonante, congruente con el discurso"
    val pensamiento = "Pensamiento de curso y contenido normales, sin ideas delusivas"
    val percepcion = "Sin alteraciones sensoperceptivas"
    val riesgo = "Niega ideación suicida u homicida"
    val juicio = "Juicio y conciencia de enfermedad conservados"
    listOf(
        listOf(porte, conciencia, atencion, lenguaje, afecto, pensamiento, percepcion, riesgo, juicio).joinToString("\n"),
        porte, conciencia, atencion, lenguaje,
        "Afecto hipotímico, ansioso", afecto, pensamiento,
        "Ideas de minusvalía y desesperanza", percepcion, riesgo,
        "Refiere ideación suicida pasiva, sin plan ni intento", juicio,
    )
}

/**
 * Chips del examen mental (chipsYOpciones de la web, simplificado): la base de
 * psiquiatría y, después, lo que aprendió la clínica bajo la clave
 * 'examen_mental' que no esté ya en la base, lo más usado primero.
 */
internal fun frasesExamenMental(d: DatosConsultaApp): List<FraseFrecuenteApp> {
    val base = FRASES_BASE_EXAMEN_MENTAL.map { FraseFrecuenteApp("examen_mental", it, 0) }
    val enBase = FRASES_BASE_EXAMEN_MENTAL.flatMap { it.split('\n') }.map { normalizarFrase(it) }.toSet()
    val aprendidas = d.frases.filter { it.campo == "examen_mental" && it.texto.isNotBlank() && normalizarFrase(it.texto) !in enBase }
        .distinctBy { normalizarFrase(it.texto) }
        .sortedByDescending { it.usos }
    return base + aprendidas
}

/**
 * Mediciones a mostrar en el paso de vitales: las de la clínica + la presión +
 * las que ya tienen valor, en el orden de siempre.
 */
internal fun camposVitalesConsulta(camposClinica: List<String>, valores: Map<String, String>): List<String> {
    val base = leerCamposTriaje(camposClinica.takeIf { it.isNotEmpty() }).toMutableSet()
    base += "presion"
    for (m in MEDICIONES_TRIAJE) {
        val columnas = if (m == "presion") listOf("presion_sistolica", "presion_diastolica") else listOf(m)
        if (columnas.any { !valores[it].isNullOrBlank() }) base += m
    }
    return MEDICIONES_TRIAJE.filter { it in base }
}

/** Texto del chip: la primera línea de la frase (un bloque puede tener varias). */
internal fun etiquetaFrase(texto: String): String {
    val lineas = lineasDe(texto)
    val primera = lineas.firstOrNull() ?: texto.trim()
    return if (lineas.size > 1) "$primera…" else primera
}

/** Lo dictado se suma al final con un espacio (nunca reemplaza). */
internal fun agregarDictado(texto: String, dictado: String): String {
    val d = dictado.trim()
    if (d.isEmpty()) return texto
    val base = texto.trimEnd()
    return if (base.isEmpty()) d.replaceFirstChar { it.uppercase() } else "$base $d"
}

private val TILDES = mapOf('á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ü' to 'u', 'à' to 'a', 'è' to 'e', 'ì' to 'i', 'ò' to 'o', 'ù' to 'u')

/** Sin tildes, minúsculas, espacios colapsados y sin puntuación al final. */
internal fun normalizarFrase(s: String): String =
    s.lowercase().map { TILDES[it] ?: it }.joinToString("")
        .replace(Regex("\\s+"), " ").trim().replace(Regex("[\\s.,;:]+$"), "")

private fun lineasDe(texto: String): List<String> = texto.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

// ── ¿Está la frase COMPLETA? (gemelo de lib/frases-clinicas.ts, 2026-10-16) ──
// Antes se buscaba como subcadena: en dermatología, tocar "Granitos" marcaba
// también "Tos" (grani-TOS), y tocar "Tos" para deshacerlo dejaba "Grani". Lo
// mismo "Dolor" dentro de "Dolor de cabeza". Ahora el texto se parte en ÍTEMS
// por sus separadores y un chip cuenta solo si coincide con un ítem entero (o
// con varios seguidos, si la frase misma trae separadores, como las líneas del
// examen). Separadores: coma, punto y coma, salto de línea, punto de fin de
// oración, dos puntos, paréntesis, "/", " - ", " y ", " o ", y el marcador de
// lista al inicio de una línea ("- ", "• ", "1. ", "2) ").
// Decisión de la web: "Dolor lumbar crónico" NO marca "Dolor lumbar" (otro ítem).

/** Marcador de lista solo, al inicio de la línea ("- ", "1. "). */
private val MARCADOR_LISTA = Regex("""^[ \t]*(?:[-•*·]|\d+[.)])[ \t]+$""")

/**
 * SEPARADOR_ITEMS de la web. El `(?<=^|\n)` del marcador de lista se escribe
 * con MULTILINE (`^` = inicio de cada línea), que es lo mismo.
 */
private val SEPARADOR_ITEMS = Regex(
    """^[ \t]*(?:[-•*·]|\d+[.)])[ \t]+|[,;\n:()]|\.(?=\s|$)|[ \t]*/[ \t]*|[ \t]+-[ \t]+|[ \t]+(?:y|o)[ \t]+""",
    setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE),
)

/** Un ítem del texto: su forma normalizada y dónde está (sin los espacios de los bordes). */
private class ItemTexto(val n: String, val ini: Int, val fin: Int)

private fun itemsDe(texto: String): List<ItemTexto> {
    val out = mutableListOf<ItemTexto>()
    fun agregar(desde: Int, hasta: Int) {
        val crudo = texto.substring(desde, hasta)
        val contenido = crudo.trim()
        val n = normalizarFrase(contenido)
        if (n.isEmpty()) return
        val ini = desde + (crudo.length - crudo.trimStart().length)
        out += ItemTexto(n, ini, ini + contenido.length)
    }
    var pos = 0
    for (m in SEPARADOR_ITEMS.findAll(texto)) {
        agregar(pos, m.range.first)
        pos = m.range.last + 1
    }
    agregar(pos, texto.length)
    return out
}

/** Dónde está la frase como ítems seguidos del texto: (primero, último) o null. */
private fun ubicarFrase(items: List<ItemTexto>, frase: String): Pair<Int, Int>? {
    val f = itemsDe(frase).map { it.n }
    if (f.isEmpty()) return null
    var i = 0
    while (i + f.size <= items.size) {
        if (f.indices.all { k -> items[i + k].n == f[k] }) return i to (i + f.size - 1)
        i++
    }
    return null
}

/**
 * ¿La frase está en el texto COMPLETA (como ítem, no como pedazo de otra
 * palabra o de otra frase)? "Granitos" no contiene "Tos"; "Dolor lumbar" no
 * contiene "Dolor"; "Fiebre y tos", "Fiebre; tos", "Tos: 3 días" sí contienen "Tos".
 */
internal fun contieneFraseCompleta(texto: String, frase: String): Boolean =
    ubicarFrase(itemsDe(texto), frase) != null

/** ¿El chip ya está en el texto? (un bloque, si están todas sus líneas). */
internal fun fraseUsada(texto: String, frase: String): Boolean {
    if (normalizarFrase(texto).isEmpty()) return false
    val partes = lineasDe(frase)
    return partes.isNotEmpty() && partes.all { contieneFraseCompleta(texto, it) }
}

private val MAYUSCULA = Regex("[A-ZÁÉÍÓÚÑ]")

/** Minúscula inicial al encadenar con coma ("Fiebre, tos"), salvo siglas ("PA", "ATM"). */
private fun enMinuscula(f: String): String {
    if (f.length > 1 && MAYUSCULA.matches(f[1].toString())) return f
    return f.replaceFirstChar { it.lowercase() }
}

private fun enMayuscula(f: String): String = f.replaceFirstChar { it.uppercase() }

/**
 * Agrega la frase AL FINAL con su separador (coma o salto de línea). Un bloque
 * de varias líneas agrega solo las que faltan. Nunca reemplaza.
 */
internal fun insertarFrase(texto: String, frase: String, porLinea: Boolean): String {
    var r = texto
    for (p in lineasDe(frase).filter { !fraseUsada(texto, it) }) {
        val base = r.trimEnd()
        r = when {
            base.isEmpty() -> if (porLinea) p else enMayuscula(p)
            porLinea -> "$base\n$p"
            base.endsWith(",") || base.endsWith(";") -> "$base ${enMinuscula(p)}"
            base.endsWith(".") -> "$base $p"
            else -> "$base, ${enMinuscula(p)}"
        }
    }
    return r
}

/**
 * El fragmento que se está escribiendo ahora (desde el último separador), para
 * el autocompletado. Gemelo de `fragmentoEnCurso` de lib/frases-clinicas.ts.
 */
internal fun fragmentoEnCurso(texto: String, porLinea: Boolean): String {
    var frag = if (porLinea) texto.substringAfterLast('\n')
    else texto.substring(texto.lastIndexOfAny(charArrayOf(',', ';', '\n')) + 1)
    // Por líneas, una línea puede tener varias oraciones: cuenta la última.
    if (porLinea) frag = frag.split(Regex("""\.\s+""")).last()
    return frag.trimStart()
}

/** Reemplaza el fragmento en curso por la opción elegida (conserva lo anterior). */
internal fun completarFragmento(texto: String, opcion: String, porLinea: Boolean): String {
    val frag = fragmentoEnCurso(texto, porLinea)
    val antes = texto.substring(0, texto.length - frag.length)
    val pegado = antes.trimEnd()
    val valor = if (!porLinea && (pegado.endsWith(",") || pegado.endsWith(";"))) enMinuscula(opcion) else opcion
    return antes + valor
}

/** Sugerencias para el fragmento en curso: contienen lo escrito y aún no coinciden (máx. [max]). */
internal fun sugerirPara(fragmento: String, opciones: List<String>, max: Int = 6): List<String> {
    val q = normalizarFrase(fragmento)
    if (q.length < 2) return emptyList()
    val vistos = HashSet<String>()
    val r = mutableListOf<String>()
    for (o in opciones) {
        val n = normalizarFrase(o)
        if (n in vistos || n == q || !n.contains(q)) continue
        vistos += n; r += o
        if (r.size >= max) break
    }
    return r
}

/**
 * Quita la frase (deshacer un chip): solo si está como ítem completo (misma
 * regla y misma normalización que [fraseUsada]); si el médico ya la editó, no
 * toca nada. También quita el separador que la acompañaba: el de DESPUÉS si
 * sigue otro ítem ("Motivo: tos, fiebre" → "Motivo: fiebre"), el de ANTES si
 * era el último ("Fiebre, tos." → "Fiebre.", "Fiebre y tos" → "Fiebre"), los
 * dos paréntesis si iba sola entre ellos ("Fiebre (tos)" → "Fiebre"), y la
 * línea entera si la ocupaba (con su marcador de lista y su punto final).
 * Gemelo de `quitarFrase` de lib/frases-clinicas.ts.
 */
internal fun quitarFrase(texto: String, frase: String, porLinea: Boolean): String {
    var r = texto
    for (p in lineasDe(frase)) {
        val items = itemsDe(r)
        val u = ubicarFrase(items, p) ?: continue
        var ini = items[u.first].ini
        var fin = items[u.second].fin
        // Los paréntesis separan ítems: una frase que los trae ("Control de niño
        // sano (CRED)") termina como ítem ANTES del ")": se lo come también (y el
        // "(" si la frase empieza así).
        val pt = p.trim()
        if (pt.endsWith(")")) CIERRA_PARENTESIS.find(r.substring(fin))?.let { fin += it.value.length }
        if (pt.startsWith("(")) ABRE_PARENTESIS_AL_FINAL.find(r.substring(0, ini))?.let { ini -= it.value.length }
        // La frase ocupa su línea entera (con su punto final): se va la línea con
        // su salto, sin dejar una línea en blanco ni un punto suelto.
        val iniLinea = r.lastIndexOf('\n', ini - 1) + 1
        val finLineaN = r.indexOf('\n', fin)
        val finLinea = if (finLineaN < 0) r.length else finLineaN
        val previoEnLinea = r.substring(iniLinea, ini)
        if ((previoEnLinea.isBlank() || MARCADOR_LISTA.matches(previoEnLinea)) && RESTO_DE_LINEA_VACIO.matches(r.substring(fin, finLinea))) {
            r = (if (finLineaN >= 0) r.substring(0, iniLinea) + r.substring(finLineaN + 1) else r.substring(0, maxOf(0, iniLinea - 1))).trim()
            continue
        }
        var antes = r.substring(0, ini)
        var despues = r.substring(fin)
        val haySiguiente = u.second + 1 < items.size && items[u.second + 1].ini >= fin
        if (ABRE_PARENTESIS_AL_FINAL.containsMatchIn(antes) && CIERRA_PARENTESIS.containsMatchIn(despues)) {
            antes = antes.replaceFirst(Regex("""[ \t]*\([ \t]*$"""), "")
            despues = despues.replaceFirst(CIERRA_PARENTESIS, "")
        } else if (haySiguiente) {
            despues = despues.replaceFirst(Regex("""^[ \t]*(?:[,;:/\n.-]|[yo](?=[ \t]))?[ \t]*""", RegexOption.IGNORE_CASE), "")
        } else {
            antes = antes.replaceFirst(Regex("""(?:[ \t]*[,;:/\n(.-]|[ \t]+[yo])?[ \t]*$""", RegexOption.IGNORE_CASE), "")
        }
        // Era lo único: no queda un separador suelto ("Tos." → "").
        if (antes.isBlank()) despues = despues.replaceFirst(Regex("""^[\s.,;:/)-]+"""), "")
        r = (antes + despues).trim()
        if (!porLinea && antes.isBlank()) r = enMayuscula(r)
    }
    return r
}

private val CIERRA_PARENTESIS = Regex("""^[ \t]*\)""")
private val ABRE_PARENTESIS_AL_FINAL = Regex("""\([ \t]*$""")
private val RESTO_DE_LINEA_VACIO = Regex("""^[ \t.]*$""")
