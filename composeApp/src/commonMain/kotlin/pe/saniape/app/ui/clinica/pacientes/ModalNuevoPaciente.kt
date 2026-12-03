package pe.saniape.app.ui.clinica.pacientes

import pe.saniape.app.data.staff.LocalTerminologiaPaciente
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pe.saniape.app.data.staff.Apoderado
import pe.saniape.app.data.staff.DatosApoderado
import pe.saniape.app.data.staff.FichaDeBaja
import pe.saniape.app.data.staff.FichaSinDocumento
import pe.saniape.app.data.staff.FichasSinDocumentoRepo
import pe.saniape.app.data.staff.datosFichaSinDocumento
import pe.saniape.app.data.staff.ReactivarRepo
import pe.saniape.app.data.staff.documentoCompleto
import pe.saniape.app.data.staff.textoFichaDeBaja
import pe.saniape.app.data.staff.PacienteStaff
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.tutoriales.tourAncla
import androidx.compose.foundation.layout.FlowRow

/**
 * Alta de paciente desde la app — PARIDAD con PacienteForm de la web (2026-09-02: la
 * recepcionista registraba desde el celular y le faltaban campos). DNI PRIMERO con
 * búsqueda en el padrón; documento con país (Tacna es frontera: 1 de cada 7 pacientes
 * de DALU trae RUT chileno, no DNI — solo dígitos los dejaba sin documento y nacían
 * fichas duplicadas). Anti-duplicados por documento antes de crear. Los antecedentes
 * clínicos van colapsados para que el alta rápida siga siendo rápida.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ModalNuevoPaciente(
    onCancelar: () -> Unit,
    onCreado: (PacienteStaff) -> Unit,       // creado (o el existente elegido) → abrir ficha
) {
    val tpl = LocalTerminologiaPaciente.current
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    // Multipaís: el documento por defecto es el del país de la sede (RENIEC y los
    // 8 dígitos solo en Perú; en Bolivia es el CI). Perú: igual que siempre.
    val paisSede = remember { pe.saniape.app.data.staff.paisActivo() }
    val opcionesDoc = remember(paisSede) { pe.saniape.app.data.staff.opcionesDocumento(paisSede) }
    // Los demás tipos (carné de extranjería, CI, otro…), detrás de "Otro tipo".
    val extrasDoc = remember(paisSede) { pe.saniape.app.data.staff.opcionesDocumentoExtra(paisSede) }
    // Tipo elegido = lo que se guarda en pacientes.tipo_documento (DNI / RUT /
    // Pasaporte / CI / Carné de extranjería / Otro; "" = nacional genérico → NULL).
    var paisDoc by remember { mutableStateOf(opcionesDoc.first().first) }
    var verOtrosTipos by remember { mutableStateOf(false) }
    // ¿Se ELIGIÓ el tipo a mano? Solo entonces se guarda: uno adivinado (RUT por
    // tener letras, DNI por defecto) queda null = el del país y ni se manda.
    var tipoTocado by remember { mutableStateOf(false) }
    val esDniPeruano = paisDoc == "DNI"
    var sinDocumento by remember { mutableStateOf(false) }
    var dni by remember { mutableStateOf("") }
    var nombre by remember { mutableStateOf("") }
    var telefono by remember { mutableStateOf("") }
    var edad by remember { mutableStateOf("") }
    // Sexo (opcional; curvas OMS de pediatría). null = sin dato: no se manda.
    var sexo by remember { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf("") }
    var ocupacion by remember { mutableStateOf("") }
    // Fecha de ingreso (DALU 2026-10-07): hoy por defecto, corregible.
    var fechaIngreso by remember { mutableStateOf(pe.saniape.app.data.staff.hoyClinicaIso()) }
    var talla by remember { mutableStateOf("") }
    var peso by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var observaciones by remember { mutableStateOf("") }
    var flag by remember { mutableStateOf("verde") }
    // Antecedentes clínicos (colapsados por defecto: el alta rápida sigue rápida).
    var verAntecedentes by remember { mutableStateOf(false) }
    var tipoPatologia by remember { mutableStateOf("") }
    var antecedentes by remember { mutableStateOf("") }
    var sintomas by remember { mutableStateOf("") }
    var alergias by remember { mutableStateOf("") }
    var medicacion by remember { mutableStateOf("") }
    // Apoderado: aparece solo con edad < 18 (o la casilla del adulto representado).
    var apoderado by remember { mutableStateOf(DatosApoderado()) }

    var buscandoDni by remember { mutableStateOf(false) }
    var avisoDni by remember { mutableStateOf<String?>(null) }
    var existente by remember { mutableStateOf<PacienteStaff?>(null) }   // duplicado detectado
    // Fichas SIN documento con el mismo nombre (importados, 17/11/2026): «¿Es esta
    // persona?» antes de crear otra. [sinDocIgnorado] = «es otra» para ese nombre +
    // documento: el siguiente «Crear» crea igual.
    var sinDoc by remember { mutableStateOf<List<FichaSinDocumento>?>(null) }
    var sinDocIgnorado by remember { mutableStateOf<String?>(null) }
    var asignandoSinDoc by remember { mutableStateOf<String?>(null) }
    fun elegirTipo(v: String) {
        if (v != paisDoc) { paisDoc = v; tipoTocado = true }
        avisoDni = null; existente = null; sinDoc = null
    }
    var guardando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Qué campos usa la clínica (03/12/2026): DNI, nombre y teléfono siempre; email,
    // ocupación, fecha de ingreso y comportamiento solo si los activó (gemelo de la web).
    var campos by remember { mutableStateOf(pe.saniape.app.data.staff.CamposFicha()) }
    LaunchedEffect(Unit) { campos = pe.saniape.app.data.staff.CamposFichaRepo.cargar() }

    // ── Paciente DADO DE BAJA que vuelve (paridad con PacienteForm web) ──
    // Al escribir su documento se detecta su ficha de baja: sus datos se cargan
    // (solo en lo que está vacío) y "Reactivar" ACTUALIZA esa misma ficha —con
    // todo su historial— en vez de crear otra o chocar con su DNI.
    var fichaBaja by remember { mutableStateOf<FichaDeBaja?>(null) }
    var reactivando by remember { mutableStateOf(false) }

    fun cargarFichaBaja(f: FichaDeBaja) {
        fun vacio(v: String) = v.isBlank()
        if (vacio(nombre)) nombre = f.nombre
        f.dni?.let { d ->
            dni = d; sinDocumento = false; tipoTocado = false
            paisDoc = pe.saniape.app.data.staff.deducirTipoDocumento(d, paisSede, f.tipoDocumento)
            // Sin tipo propio y documento que no es DNI: se muestra el de su HC (como la web).
            if (f.tipoDocumento == null && !(d.length == 8 && d.all { it.isDigit() })) scope.launch {
                val doc = PacientesRepo.documentoDe(f.id, d)
                if (!tipoTocado) pe.saniape.app.data.staff.tipoDocumentoDeHc(doc.tipoHc)?.let { paisDoc = it }
            }
        }
        if (paisDoc in extrasDoc.map { it.first }) verOtrosTipos = true
        if (vacio(telefono)) f.telefono?.let { telefono = it }
        if (vacio(edad)) f.edad?.let { edad = it.toString() }
        if (vacio(email)) f.email?.let { email = it }
        if (vacio(ocupacion)) f.ocupacion?.let { ocupacion = it }
        if (vacio(talla)) f.talla?.let { talla = it.toString() }
        if (vacio(peso)) f.peso?.let { peso = it.toString() }
        if (vacio(motivo)) f.diagnostico?.let { motivo = it }
        if (vacio(observaciones)) f.observaciones?.let { observaciones = it }
        f.flag?.let { flag = it }
        if (vacio(tipoPatologia)) f.tipoPatologia?.let { tipoPatologia = it }
        if (vacio(antecedentes)) f.antecedentes?.let { antecedentes = it }
        if (vacio(sintomas) && f.patologias.isNotEmpty()) sintomas = f.patologias.joinToString(", ")
        if (vacio(alergias)) f.alergias?.let { alergias = it }
        if (vacio(medicacion)) f.medicacionActual?.let { medicacion = it }
        if (antecedentes.isNotBlank() || alergias.isNotBlank() || medicacion.isNotBlank()) verAntecedentes = true
        fichaBaja = f
        reactivando = true
        existente = null
        avisoDni = null
        error = null
    }

    fun descartarReactivacion() {
        fichaBaja = null; reactivando = false
        dni = ""; nombre = ""; telefono = ""; edad = ""; email = ""; ocupacion = ""; sexo = null
        fechaIngreso = pe.saniape.app.data.staff.hoyClinicaIso()
        talla = ""; peso = ""; motivo = ""; observaciones = ""; flag = "verde"
        tipoPatologia = ""; antecedentes = ""; sintomas = ""; alergias = ""; medicacion = ""
        apoderado = DatosApoderado()
    }

    // Detección al escribir (con pausa): una consulta chica a la base propia, no
    // al padrón. Con el formulario aún vacío (el DNI va primero) se carga sola.
    LaunchedEffect(dni, paisDoc, reactivando, sinDocumento) {
        if (reactivando || sinDocumento || !documentoCompleto(dni, paisDoc)) {
            if (!reactivando) fichaBaja = null
            return@LaunchedEffect
        }
        delay(350)
        val f = ReactivarRepo.porDocumento(dni.trim())
        fichaBaja = f
        if (f != null && nombre.isBlank() && telefono.isBlank()) cargarFichaBaja(f)
    }

    fun buscarDni() {
        val d = dni.trim()
        if (!pe.saniape.app.data.staff.buscaPadronDoc(paisSede, paisDoc) || d.length != 8 || buscandoDni) return
        buscandoDni = true; avisoDni = null; existente = null; sinDoc = null
        scope.launch {
            // 1) ¿Ya existe en la clínica? (anti-duplicados)
            val ya = PacientesRepo.porDni(d)
            val baja = if (ya?.estado == "Inactivo") ReactivarRepo.porDocumento(d) else null
            if (baja != null) {
                cargarFichaBaja(baja)
            } else if (ya != null) {
                existente = ya
                avisoDni = "Ya registrado: ${ya.nombre}"
            } else {
                // 2) Padrón nacional (autocompleta el nombre).
                val n = PacientesRepo.nombrePorDni(d)
                if (n != null) { nombre = n; avisoDni = "✓ Encontrado en el padrón" }
                else avisoDni = "No encontrado — escribe el nombre manualmente"
            }
            buscandoDni = false
        }
    }

    DialogoForm(
        titulo = if (reactivando) "Reactivar ${LocalTerminologiaPaciente.current.paciente}" else "Nuevo ${LocalTerminologiaPaciente.current.paciente}",
        subtitulo = if (reactivando) "Corrige solo lo que cambió" else "Los antecedentes clínicos son opcionales",
        textoAccion = when {
            reactivando && guardando -> "Reactivando…"
            reactivando -> "↻ Reactivar ${LocalTerminologiaPaciente.current.paciente}"
            guardando -> "Creando…"
            else -> "Crear ${LocalTerminologiaPaciente.current.paciente}"
        },
        accionHabilitada = nombre.isNotBlank() && !guardando && existente == null,
        ancla = "paciente_form",
        anclaAccion = "paciente_form.guardar",
        onCancelar = { if (!guardando) onCancelar() },
        onAccion = {
            if (nombre.isBlank() || guardando) return@DialogoForm
            guardando = true; error = null
            scope.launch {
                // Reactivar: se ACTUALIZA su ficha de siempre (mismo id, mismo
                // historial) y el servidor decide el estado de vuelta.
                val fb = fichaBaja
                if (reactivando && fb != null) {
                    val cambios = buildJsonObject {
                        fun t(k: String, v: String) { v.trim().takeIf { it.isNotBlank() }?.let { put(k, it) } }
                        t("nombre", nombre); t("telefono", telefono); t("email", email)
                        t("ocupacion", ocupacion); t("diagnostico", motivo); t("observaciones", observaciones)
                        t("antecedentes", antecedentes); t("alergias", alergias)
                        t("medicacion_actual", medicacion); t("tipo_patologia", tipoPatologia)
                        t("flag", flag)
                        if (fb.dni == null && !sinDocumento) t("dni", dni)
                        if (!sinDocumento) pe.saniape.app.data.staff.tipoDocumentoAGuardar(paisDoc, fb.dni ?: dni, tipoTocado)?.let { put("tipo_documento", it) }
                        edad.toIntOrNull()?.let { put("edad", it) }
                        sexo?.let { put("sexo", it) }
                        talla.toIntOrNull()?.takeIf { it > 0 }?.let { put("talla", it) }
                        peso.toDoubleOrNull()?.takeIf { it > 0 }?.let { put("peso", it) }
                        val pats = sintomas.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        if (pats.isNotEmpty()) put("patologias", JsonArray(pats.map { JsonPrimitive(it) }))
                    }
                    val r = ReactivarRepo.reactivar(fb.id, cambios)
                    guardando = false
                    if (!r.ok || r.id == null) { error = r.error ?: "No se pudo reactivar"; return@launch }
                    if (apoderado.tieneAlgo) PacientesRepo.guardarApoderado(r.id, apoderado)
                    pe.saniape.app.ui.Toaster.exito("Ficha reactivada · ${r.estado ?: ""}".trimEnd(' ', '·'))
                    val p = runCatching { PacientesRepo.porId(r.id) }.getOrNull()
                    if (p != null) onCreado(p) else onCancelar()
                    return@launch
                }
                // Dedup final por si no usó el botón buscar (cualquier documento).
                val d = if (sinDocumento) "" else dni.trim()
                val ya = if (d.length >= 5) PacientesRepo.porDni(d) else null
                if (ya?.estado == "Inactivo") {
                    // Dado de baja: pasar a reactivar SU ficha (lo escrito se respeta).
                    val baja = ReactivarRepo.porDocumento(d)
                    guardando = false
                    if (baja != null) { cargarFichaBaja(baja); return@launch }
                }
                if (ya != null) { existente = ya; avisoDni = "Ya registrado: ${ya.nombre}"; guardando = false; return@launch }
                // ¿Ya está SIN documento (importado de otro sistema)? Se pregunta antes de crear.
                val claveSinDoc = "${nombre.trim().lowercase()}|$d"
                if (d.isNotBlank() && sinDocIgnorado != claveSinDoc) {
                    val fichas = FichasSinDocumentoRepo.buscar(nombre)
                    if (fichas.isNotEmpty()) { sinDoc = fichas; sinDocIgnorado = claveSinDoc; guardando = false; return@launch }
                }
                val creado = PacientesRepo.crearPaciente(
                    nombre = nombre, dni = d.ifBlank { null },
                    telefono = telefono.trim().ifBlank { null },
                    edad = edad.toIntOrNull(), diagnostico = motivo.trim().ifBlank { null },
                    email = email.trim().ifBlank { null },
                    ocupacion = ocupacion.trim().ifBlank { null },
                    talla = talla.toIntOrNull(), peso = peso.toDoubleOrNull(),
                    observaciones = observaciones.trim().ifBlank { null },
                    flag = flag,
                    fechaIngreso = fechaIngreso.takeIf { fechaIngresoValida(it) },
                    antecedentes = antecedentes.trim().ifBlank { null },
                    alergias = alergias.trim().ifBlank { null },
                    medicacionActual = medicacion.trim().ifBlank { null },
                    patologias = sintomas.split(",").map { it.trim() }.filter { it.isNotBlank() },
                    tipoPatologia = tipoPatologia.trim().ifBlank { null },
                    apoderado = apoderado,
                    tipoDocumento = pe.saniape.app.data.staff.tipoDocumentoAGuardar(paisDoc, d, tipoTocado),
                    sexo = sexo,
                )
                guardando = false
                if (creado != null) {
                    pe.saniape.app.ui.Toaster.exito("${tpl.Paciente} registrado")
                    onCreado(creado)
                }
                else error = "No se pudo crear. Revisa tu conexión."
            }
        },
    ) {
        TarjetaForm(titulo = "Identidad", icono = "🪪") {
            // País del documento: define cómo se valida y si se busca en el padrón
            // (el padrón es peruano — para RUT/pasaporte no hay búsqueda).
            EtqForm("Documento")
            val extraElegido = paisDoc in extrasDoc.map { it.first }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (opcionesDoc + ("+otro" to if (extraElegido || verOtrosTipos) "Otro tipo ▴" else "Otro tipo ▾")).forEach { (v, etq) ->
                    val activo = paisDoc == v || (v == "+otro" && extraElegido)
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .background(if (activo) c.navy else c.superficie)
                            .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                            .clickable {
                                if (v == "+otro") verOtrosTipos = !verOtrosTipos
                                else { elegirTipo(v); verOtrosTipos = false }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(etq, color = if (activo) c.sobreNavy else c.textoSuave,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // Los demás tipos (carné de extranjería, CI, otro…): se guardan en la
            // ficha y la rotulan ("Pasaporte: …", no "DNI: …").
            if (verOtrosTipos || extraElegido) {
                Spacer(Modifier.height(6.dp))
                pe.saniape.app.ui.clinica.ajustes.ChipsEleccion(extrasDoc, paisDoc) {
                    elegirTipo(it)
                }
            }
            if (!sinDocumento) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.tourAncla("paciente_form.dni", valor = dni), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(colors = coloresCampoForm(),
                        value = dni,
                        onValueChange = {
                            // Solo el DNI peruano es "8 dígitos": un RUT trae guion
                            // ("12345678-9") y un pasaporte letras. Filtrar todo a
                            // dígitos dejaba a los extranjeros SIN documento.
                            dni = if (esDniPeruano) it.filter { ch -> ch.isDigit() }.take(8) else it.take(20)
                            avisoDni = null; existente = null; sinDoc = null
                        },
                        placeholder = { Text(when (paisDoc) {
                            "DNI" -> "8 dígitos"; "RUT" -> "12345678-9"; "Pasaporte" -> "Nº de pasaporte"
                            "CI" -> "Nº de CI"; "Carné de extranjería" -> "Nº de carné"
                            "" -> "Nº de ${pe.saniape.app.data.staff.nombreDocumentoNacional(paisSede)}"
                            else -> "Nº de documento"
                        }, color = c.textoSuave) },
                        singleLine = true,
                        // Reactivando: el documento es la llave de su ficha ("Cambiar documento").
                        readOnly = reactivando && fichaBaja?.dni != null,
                        keyboardOptions = if (esDniPeruano)
                            KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                        modifier = Modifier.weight(1f),
                    )
                    if (pe.saniape.app.data.staff.buscaPadronDoc(paisSede, paisDoc)) Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                            .background(if (dni.length == 8 && !buscandoDni) c.navy else c.borde)
                            .clickable(enabled = dni.length == 8 && !buscandoDni) { buscarDni() }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                    ) {
                        Text(if (buscandoDni) "…" else "🔍 Buscar", color = c.sobreNavy,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            // Escape para quien llega sin papeles. Sin documento NI teléfono no hay
            // forma de reconocerlo cuando vuelva (así nacieron duplicados) — se
            // advierte abajo, sin bloquear.
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { sinDocumento = !sinDocumento; if (sinDocumento) dni = "" }) {
                Checkbox(checked = sinDocumento, onCheckedChange = { sinDocumento = it; if (it) dni = "" },
                    colors = CheckboxDefaults.colors(checkedColor = c.navy))
                Text("No tiene documento", color = c.textoSuave, fontSize = 12.sp)
            }
            if ((sinDocumento || dni.isBlank()) && telefono.isBlank()) {
                Text("⚠ Sin documento ni teléfono no habrá forma de reconocerlo cuando vuelva (se puede guardar igual).",
                    color = c.pend, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            avisoDni?.let {
                Text(it, color = if (existente != null) c.error else c.textoSuave,
                    fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
            }
            // Duplicado: ofrecer abrir la ficha existente (nunca crear dos veces).
            existente?.let { p ->
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.navy).clickable { onCreado(p) }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("→ Abrir la ficha de ${p.nombre}", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }

            // Ya existe SIN documento con este nombre (pacientes de antes): ponerle el
            // documento a esa ficha en vez de crear otra (la historia quedaría partida).
            sinDoc?.takeIf { it.isNotEmpty() }?.let { fichas ->
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.pend.copy(alpha = 0.10f))
                        .border(1.5.dp, c.pend, RoundedCornerShape(Sania.shape.sm.dp))
                        .padding(12.dp),
                ) {
                    Text("¿Es esta persona?", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(
                        (if (fichas.size == 1) "Ya hay una ficha" else "Ya hay ${fichas.size} fichas") +
                            " SIN documento con el nombre «${nombre.trim()}». Si es " + (if (fichas.size == 1) "ella" else "una de ellas") +
                            ", se le pone el documento y conserva su historia.",
                        color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                    )
                    fichas.forEach { fi ->
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .background(c.superficie)
                                .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable(enabled = asignandoSinDoc == null) {
                                    asignandoSinDoc = fi.id
                                    scope.launch {
                                        val r = FichasSinDocumentoRepo.asignar(
                                            fi.id, dni.trim(),
                                            pe.saniape.app.data.staff.tipoDocumentoAGuardar(paisDoc, dni.trim(), tipoTocado),
                                            telefono.trim().ifBlank { null },
                                        )
                                        asignandoSinDoc = null
                                        if (!r.ok || r.id == null) { error = r.error; return@launch }
                                        pe.saniape.app.ui.Toaster.exito("Listo: ${fi.nombre} ya tiene su documento")
                                        val p = runCatching { PacientesRepo.porId(r.id) }.getOrNull()
                                        if (p != null) onCreado(p) else onCancelar()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                        ) {
                            Text(fi.nombre, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(datosFichaSinDocumento(fi), color = c.textoSuave, fontSize = 11.sp)
                            Text(
                                if (asignandoSinDoc == fi.id) "Guardando…" else "✓ Es esta: ponerle el documento y abrir su ficha",
                                color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    Text("Si es otra persona, toca «Crear» de nuevo y se crea una ficha nueva.",
                        color = c.textoSuave, fontSize = 11.sp)
                }
            }

            // Volvió un paciente dado de baja: su ficha, con sus datos.
            fichaBaja?.let { f ->
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.ok.copy(alpha = 0.12f))
                        .border(1.5.dp, c.ok, RoundedCornerShape(Sania.shape.sm.dp))
                        .padding(12.dp),
                ) {
                    Text("↻ " + if (reactivando) textoFichaDeBaja(f).substringBefore(" · ¿") else textoFichaDeBaja(f),
                        color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (reactivando) "Sus datos ya están cargados: corrige solo lo que cambió. Al reactivar se usa SU ficha —no se crea otra— y su historial" +
                            (if (f.nTratamientos > 0) " (${f.nTratamientos} tratamiento${if (f.nTratamientos > 1) "s" else ""})" else "") + " queda tal cual."
                        else "Su documento ya está registrado en la clínica.",
                        color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!reactivando) Box(
                            Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.ok)
                                .clickable { cargarFichaBaja(f) }.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text("Cargar sus datos y reactivar", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Box(
                            Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable { descartarReactivacion() }.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) { Text("Cambiar documento", color = c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            EtqForm("Nombre completo *")
            OutlinedTextField(colors = coloresCampoForm(), value = nombre, onValueChange = { nombre = it },
                placeholder = { Text("Nombres y apellidos", color = c.textoSuave) },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(2f)) {
                    EtqForm("Teléfono")
                    OutlinedTextField(colors = coloresCampoForm(), value = telefono, onValueChange = { telefono = it.filter { ch -> ch.isDigit() || ch == '+' } },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth())
                }
                Column(Modifier.weight(1f)) {
                    EtqForm("Edad")
                    OutlinedTextField(colors = coloresCampoForm(), value = edad, onValueChange = { edad = it.filter { ch -> ch.isDigit() }.take(3) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(10.dp))
            EtqForm("Sexo — opcional")
            SelectorSexo(sexo) { sexo = it }

            if (campos.visible("email", email.isNotBlank())) {
            Spacer(Modifier.height(10.dp))
            EtqForm("Email — opcional")
            OutlinedTextField(colors = coloresCampoForm(), value = email, onValueChange = { email = it },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth())
            }

            val verOcupacion = campos.visible("ocupacion", ocupacion.isNotBlank())
            val verTallaPeso = campos.visible("talla_peso")
            if (verOcupacion || verTallaPeso) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (verOcupacion) Column(Modifier.weight(2f)) {
                    EtqForm("Ocupación")
                    OutlinedTextField(colors = coloresCampoForm(), value = ocupacion, onValueChange = { ocupacion = it },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                if (verTallaPeso) Column(Modifier.weight(1f)) {
                    EtqForm("Talla (cm)")
                    OutlinedTextField(colors = coloresCampoForm(), value = talla,
                        onValueChange = { talla = it.filter { ch -> ch.isDigit() }.take(3) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth())
                }
                if (verTallaPeso) Column(Modifier.weight(1f)) {
                    EtqForm("Peso (kg)")
                    OutlinedTextField(colors = coloresCampoForm(), value = peso,
                        onValueChange = { peso = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth())
                }
            }
            }

            // Solo al CREAR: una ficha de baja que se reactiva conserva su ingreso.
            if (!reactivando && campos.visible("fecha_ingreso")) {
                Spacer(Modifier.height(10.dp))
                CampoFechaIngreso(fecha = fechaIngreso, onCambio = { fechaIngreso = it }, habilitado = !guardando)
            }

            Spacer(Modifier.height(10.dp))
            EtqForm("Motivo (por qué viene) — opcional")
            OutlinedTextField(colors = coloresCampoForm(), value = motivo, onValueChange = { motivo = it },
                placeholder = { Text("Ej. dolor lumbar, evaluación general…", color = c.textoSuave) },
                minLines = 2, modifier = Modifier.fillMaxWidth())

            Spacer(Modifier.height(10.dp))
            EtqForm("Observaciones — opcional")
            OutlinedTextField(colors = coloresCampoForm(), value = observaciones, onValueChange = { observaciones = it },
                placeholder = { Text("Lo que quieras recordar: \"trajo radiografía\", \"la hija paga por ella\"…", color = c.textoSuave) },
                minLines = 2, modifier = Modifier.fillMaxWidth())
        }

        // Apoderado (menores / adultos con representante) — gemelo de la web.
        Spacer(Modifier.height(4.dp))
        SeccionApoderado(
            esMenor = Apoderado.esMenor(null, edad.toIntOrNull()),
            datos = apoderado,
            onChange = { apoderado = it },
        )

        if (campos.visible("comportamiento", flag != "verde")) {
        Spacer(Modifier.height(12.dp))
        TarjetaForm(titulo = "Comportamiento", icono = "🚦") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("verde", "Confiable", c.ok),
                    Triple("amarillo", "En observación", c.pend),
                    Triple("rojo", "Problemático", c.error),
                ).forEach { (v, etq, col) ->
                    val activo = flag == v
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(Sania.shape.md.dp))
                            .background(if (activo) col.copy(alpha = 0.15f) else c.superficie)
                            .border(1.5.dp, if (activo) col else c.borde, RoundedCornerShape(Sania.shape.md.dp))
                            .clickable { flag = v }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.width(10.dp).height(10.dp).clip(CircleShape).background(col))
                        Spacer(Modifier.height(4.dp))
                        Text(etq, color = if (activo) col else c.textoSuave, fontSize = 10.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
        }

        Spacer(Modifier.height(12.dp))
        // Antecedentes clínicos, colapsables (como el <details> de la web): el alta
        // rápida en mostrador no debe pelearse con 5 campos que casi nunca se llenan ahí.
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie).border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
                .clickable { verAntecedentes = !verAntecedentes }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("🩺", fontSize = 15.sp)
            Spacer(Modifier.width(7.dp))
            Text("Antecedentes clínicos — opcional", color = c.texto, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (verAntecedentes) "▲" else "▼", color = c.textoSuave, fontSize = 12.sp)
        }
        // Chips de patología y síntomas: los de las especialidades activas (los
        // personalizados mandan) + unos pocos del rubro (pool). Se piden al abrir.
        val chipsPac = pe.saniape.app.ui.clinica.rememberChipsPaciente(verAntecedentes)
        if (verAntecedentes) {
            Spacer(Modifier.height(8.dp))
            TarjetaForm(titulo = "Antecedentes clínicos", icono = "🩺") {
                EtqForm("Tipo de patología")
                OutlinedTextField(colors = coloresCampoForm(), value = tipoPatologia, onValueChange = { tipoPatologia = it },
                    placeholder = { Text("Ej. Traumatológica, Neurológica…", color = c.textoSuave) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                pe.saniape.app.ui.clinica.FilaChipsSugeridos(
                    chipsPac.tipos,
                    puesto = { pe.saniape.app.data.staff.claveChip(it) == pe.saniape.app.data.staff.claveChip(tipoPatologia) },
                    onToca = { t ->
                        tipoPatologia = if (pe.saniape.app.data.staff.claveChip(t) == pe.saniape.app.data.staff.claveChip(tipoPatologia)) "" else t
                    },
                )
                Spacer(Modifier.height(10.dp))
                EtqForm("Antecedentes médicos")
                OutlinedTextField(colors = coloresCampoForm(), value = antecedentes, onValueChange = { antecedentes = it },
                    placeholder = { Text("Cirugías previas, enfermedades crónicas…", color = c.textoSuave) },
                    minLines = 2, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                EtqForm("Síntomas (separa con comas)")
                OutlinedTextField(colors = coloresCampoForm(), value = sintomas, onValueChange = { sintomas = it },
                    placeholder = { Text("Dolor lumbar, cervicalgia…", color = c.textoSuave) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                pe.saniape.app.ui.clinica.FilaChipsSugeridos(
                    chipsPac.sintomas,
                    puesto = { pe.saniape.app.data.staff.chipPuesto(sintomas, it) },
                    onToca = { sintomas = pe.saniape.app.data.staff.alternarChip(sintomas, it) },
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        EtqForm("Alergias")
                        OutlinedTextField(colors = coloresCampoForm(), value = alergias, onValueChange = { alergias = it },
                            placeholder = { Text("Látex, AINES…", color = c.textoSuave) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f)) {
                        EtqForm("Medicación actual")
                        OutlinedTextField(colors = coloresCampoForm(), value = medicacion, onValueChange = { medicacion = it },
                            placeholder = { Text("Ibuprofeno 400mg…", color = c.textoSuave) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        error?.let {
            Text("⚠ $it", color = c.error, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
