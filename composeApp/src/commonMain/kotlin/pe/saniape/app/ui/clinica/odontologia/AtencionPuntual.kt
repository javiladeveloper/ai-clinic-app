package pe.saniape.app.ui.clinica.odontologia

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.AtencionPuntualRepo
import pe.saniape.app.data.staff.BOCA
import pe.saniape.app.data.staff.CUADRANTES_ADULTO
import pe.saniape.app.data.staff.CUADRANTES_DECIDUO
import pe.saniape.app.data.staff.ItemPuntual
import pe.saniape.app.data.staff.MapaDental
import pe.saniape.app.data.staff.OdontogramaRepo
import pe.saniape.app.data.staff.PendienteDeAntes
import pe.saniape.app.data.staff.PiezaDePlan
import pe.saniape.app.data.staff.SUPERFICIES
import pe.saniape.app.data.staff.nombreCara
import pe.saniape.app.data.staff.piezasDePlan
import pe.saniape.app.data.staff.precioSegunCaras
import pe.saniape.app.data.staff.servicioPorCaras
import pe.saniape.app.data.staff.servicioSinPrecio
import pe.saniape.app.data.staff.ProcedimientoRef
import pe.saniape.app.data.staff.pendientesDeAntes
import pe.saniape.app.data.staff.PasoQueSigue
import pe.saniape.app.data.staff.continuaEnNota
import pe.saniape.app.data.staff.diasDeVuelta
import pe.saniape.app.data.staff.fechaLegibleCorta
import pe.saniape.app.data.staff.genericoDe
import pe.saniape.app.data.staff.opcionesDe
import pe.saniape.app.data.staff.pasoDeSecuenciaEnNota
import pe.saniape.app.data.staff.precioPorDefinir
import pe.saniape.app.data.staff.rotuloNotaCita
import pe.saniape.app.data.staff.textoPendientes
import pe.saniape.app.data.staff.ReciboRepo
import pe.saniape.app.data.staff.RespuestaPuntual
import pe.saniape.app.data.staff.ResultadoPuntual
import pe.saniape.app.data.staff.dineroActivo
import pe.saniape.app.data.staff.esServicioDental
import pe.saniape.app.data.staff.montoCorto
import pe.saniape.app.data.staff.nuevoUuid
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.ChipsMetodoPago
import pe.saniape.app.ui.clinica.pacientes.DialogoForm
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.clinica.pacientes.rememberMetodoPagoInicial
import pe.saniape.app.ui.theme.Sania

/**
 * «Atender» (lo de todos los días) o «Revisar toda la boca»: dos pestañas arriba
 * de la ventana; las dos escriben el MISMO odontograma. Desde el 05/12/2026 la
 * cita dental abre en «Atender» (ningún odontólogo pasaba de la revisión
 * completa). Gemelo del selector de la web (components/odontologia/RevisionPrevia.tsx).
 */
@Composable
fun SelectorModoAtencion(puntual: Boolean, onCambiar: (Boolean) -> Unit) {
    val c = Sania.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.fondo)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(3.dp),
    ) {
        listOf(true to "Atender", false to "Revisar toda la boca").forEach { (k, t) ->
            val activo = puntual == k
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape((Sania.shape.sm - 2).dp))
                    .background(if (activo) c.superficie else Color.Transparent)
                    .clickable { onCambiar(k) }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(t, color = if (activo) c.navy else c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}

private class FilaPuntual(diente: String, procedimientoId: String, precio: String, val plan: PiezaDePlan? = null) {
    val diente = diente
    var procedimientoId by mutableStateOf(procedimientoId)
    var precio by mutableStateOf(precio)
    /** «📅 Otra cita»: queda pendiente en el odontograma, sin cobro hoy. */
    var pendiente by mutableStateOf(false)
    /** O M D V L de una restauración (07/12/2026). */
    var caras by mutableStateOf<List<String>>(emptyList())
    /** Pieza de un plan: se registra como su siguiente sesión (no crea otro tratamiento). */
    val filaId: String? get() = plan?.filaId
    /** «↻ Continúa»: hoy se trabajó pero no se terminó; la pieza queda en curso. */
    var continua by mutableStateOf(false)
    /** Lo que abona hoy de un servicio NUEVO que continúa ([precio] es el total). */
    var abono by mutableStateOf("")
    /** «Vuelve en N días»: la próxima visita se agenda sola. Vacío = no. */
    var vuelve by mutableStateOf("7")
    /** Vino de un chip «quedó pendiente»: si hoy se hace con otro servicio, esa pendiente se retira. */
    var deAntes by mutableStateOf<PendienteDeAntes?>(null)
    /** Genérico con opciones: el precio lo pone la opción que se elija. */
    var porDefinir by mutableStateOf(false)
}

private fun etiquetaPieza(d: String) = if (d == BOCA) "Boca" else d

/**
 * ATENCIÓN PUNTUAL — "vino por algo concreto". Tres preguntas: ¿qué piezas?,
 * ¿qué se hizo?, ¿alguna nota? Después, el cobro (solo con permiso de caja) y
 * el recibo. La lógica es de la web (AtencionPuntualRepo).
 * Gemelo de components/odontologia/AtencionPuntual.tsx.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DialogoAtencionPuntual(
    pacienteId: String,
    pacienteNombre: String?,
    citaId: String,
    mapaDental: MapaDental,
    /** Quién atendió (id), si se sabe. null = el servidor lo resuelve o lo pide. */
    terapeutaId: String?,
    /** Nombre de quien atendió, para mostrarlo. */
    atendio: String?,
    /** Motivo de la cita (notas), para tenerlo a la vista. */
    motivo: String?,
    /** Consulta/evaluación de la cita por cobrar (null = no tiene o ya se cobró). */
    costoConsulta: Double?,
    /** "Evaluación" o "Consulta": cómo se llama la consulta en la casilla. */
    tipoCita: String?,
    puedeCobrar: Boolean,
    /** null = la cita no es una evaluación (tratamiento directo): solo «Atender». */
    onVolverARevision: (() -> Unit)?,
    /** Quedó registrada: la cita ya está completada (refrescar la agenda). */
    onRegistrada: () -> Unit,
    onCerrar: () -> Unit,
    /** «📅 Agendar la próxima» cuando quedó algo para otra cita. null = no se ofrece (sin permiso). */
    onAgendarProxima: (() -> Unit)? = null,
    /**
     * «📝 Receta o indicaciones» al terminar (QA 06/12/2026: tras una extracción no había
     * dónde dar la receta). null = la clínica no usa recetas o no ve la historia: no se ofrece.
     */
    onReceta: (() -> Unit)? = null,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    val acciones = pe.saniape.app.ui.recordarAcciones()

    var servicios by remember { mutableStateOf<List<ProcedimientoRef>>(emptyList()) }
    var colores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var deAntes by remember { mutableStateOf<List<PendienteDeAntes>>(emptyList()) }
    var dePlan by remember { mutableStateOf<List<PiezaDePlan>>(emptyList()) }
    var cargado by remember { mutableStateOf(false) }
    LaunchedEffect(pacienteId) {
        servicios = OdontogramaRepo.procedimientos()
            .filter { esServicioDental(it.especialidadId, mapaDental) }
            .sortedBy { it.nombre.lowercase() }
        // Un punto en las piezas que ya tienen algo: contexto, sin ruido.
        val catalogo = OdontogramaRepo.catalogo()
        val cat = catalogo.associateBy { it.id }
        val hallazgos = OdontogramaRepo.hallazgos(pacienteId)
        colores = hallazgos.groupBy { it.diente }.mapValues { (_, hs) ->
            hs.firstOrNull { it.estado != "Realizado" }?.let { cat[it.hallazgoId]?.color } ?: "#1d6fa8"
        }
        // Lo que quedó pendiente de antes, a un toque.
        deAntes = pendientesDeAntes(hallazgos, catalogo, servicios)
        // Las piezas pendientes de un PLAN (presupuesto de antes): se continúan, no se duplican.
        val idsPlan = hallazgos.filter { it.estado == "Pendiente" }.mapNotNull { it.tratamientoId }.distinct()
        dePlan = piezasDePlan(hallazgos, AtencionPuntualRepo.planes(idsPlan))
        cargado = true
    }
    /** Con caras marcadas y precio por caras: el tramo que corresponde. */
    fun precioDe(id: String, caras: Int = 0): String {
        val s = servicios.find { it.id == id } ?: return ""
        val tramo = if (caras > 0) precioSegunCaras(s.precioPorCaras, caras) else null
        return (tramo?.takeIf { it > 0 } ?: s.precio.takeIf { it > 0 })?.let { montoCorto(it) } ?: ""
    }
    fun porCaras(id: String) = servicios.find { it.id == id }?.let { servicioPorCaras(it) } == true
    /** Sin precio de lista (garantía, control sin costo): se registra en S/ 0. */
    fun sinPrecio(id: String) = servicios.find { it.id == id }?.let { servicioSinPrecio(it) } == true
    fun precioInicial(id: String) = precioDe(id).ifEmpty { if (sinPrecio(id)) "0" else "" }

    val filas = remember { mutableStateListOf<FilaPuntual>() }
    var temporales by remember { mutableStateOf(false) }
    var nota by remember { mutableStateOf("") }
    var cobrarConsulta by remember { mutableStateOf(true) }
    var guardando by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<ResultadoPuntual?>(null) }
    val idemRegistro = remember { mutableStateOf<String?>(null) }

    fun alternar(d: String) {
        if (resultado != null) return
        val i = filas.indexOfFirst { it.diente == d }
        if (i >= 0) { filas.removeAt(i); return }
        // Lo común es hacer lo mismo en varias piezas: se propone el último servicio.
        val ultimo = filas.lastOrNull()?.procedimientoId ?: ""
        filas.add(FilaPuntual(d, ultimo, if (ultimo.isNotEmpty()) precioInicial(ultimo) else ""))
    }

    fun definir(id: String) = precioPorDefinir(id, servicios)

    fun agregarDePlan(x: PiezaDePlan) {
        if (resultado != null) return
        val fila = FilaPuntual(x.diente, x.procedimientoId, montoCorto(x.precio), plan = x)
        val i = filas.indexOfFirst { it.diente == x.diente }
        if (i >= 0) filas[i] = fila else filas.add(fila)
    }

    fun cambiarServicio(f: FilaPuntual, id: String) {
        // Si el servicio nuevo no va por caras, las caras marcadas ya no aplican.
        if (!porCaras(id)) f.caras = emptyList()
        f.procedimientoId = id
        // Genérico con opciones: sin precio hasta elegir la opción.
        f.porDefinir = definir(id)
        f.precio = if (f.porDefinir) "" else precioDe(id, f.caras.size).ifEmpty { if (sinPrecio(id)) "0" else f.precio }
    }

    fun alternarCara(f: FilaPuntual, cara: String) {
        if (resultado != null) return
        val pedidas = if (cara in f.caras) f.caras - cara else f.caras + cara
        f.caras = SUPERFICIES.filter { it in pedidas }
        // El precio sigue a las caras solo si el servicio tiene precio por caras;
        // en una pieza de un plan el precio ya está acordado: las caras no lo mueven.
        if (f.caras.isNotEmpty() && f.filaId == null) {
            val s = servicios.find { it.id == f.procedimientoId }
            precioSegunCaras(s?.precioPorCaras, f.caras.size)?.takeIf { it > 0 }?.let { f.precio = montoCorto(it) }
        }
    }

    fun agregarDeAntes(x: PendienteDeAntes) {
        if (resultado != null) return
        // Paso de una secuencia: su «precio en cadena» (0 = incluido); si no, el de lista.
        // Genérico con opciones (perno, corona): el precio lo pone la opción que se elija.
        val porDefinir = definir(x.procedimientoId)
        val precio = when {
            porDefinir -> ""
            x.precioSugerido != null -> montoCorto(x.precioSugerido)
            else -> precioInicial(x.procedimientoId)
        }
        val f = filas.firstOrNull { it.diente == x.diente }
        if (f != null && f.plan == null) {
            f.procedimientoId = x.procedimientoId
            if (porDefinir) f.precio = "" else precio.takeIf { it.isNotEmpty() }?.let { f.precio = it }
            f.pendiente = false; f.deAntes = x; f.porDefinir = porDefinir
        } else {
            val nueva = FilaPuntual(x.diente, x.procedimientoId, precio).also { it.deAntes = x; it.porDefinir = porDefinir }
            val i = filas.indexOfFirst { it.diente == x.diente }
            if (i >= 0) filas[i] = nueva else filas.add(nueva)
        }
    }

    // La cita ES un paso de secuencia («Control — pieza 36») o la próxima visita de
    // un servicio que continúa («↻ Endodoncia — pieza 45»): su pieza entra ya elegida. Una vez.
    var puesto by remember { mutableStateOf(false) }
    LaunchedEffect(cargado) {
        if (!cargado || puesto || resultado != null) return@LaunchedEffect
        puesto = true
        pasoDeSecuenciaEnNota(motivo)?.let { paso ->
            deAntes.filter { it.secuenciaSesionId == paso.sesionId && it.procedimientoId == paso.procedimientoId }.forEach(::agregarDeAntes)
        }
        continuaEnNota(motivo)?.let { sigue ->
            dePlan.filter { it.tratamientoId == sigue.tratamientoId }.forEach(::agregarDePlan)
        }
    }

    fun precioNum(f: FilaPuntual) = f.precio.replace(',', '.').toDoubleOrNull() ?: 0.0
    val consulta = costoConsulta?.takeIf { it > 0 }
    fun abonoNum(f: FilaPuntual) = f.abono.replace(',', '.').toDoubleOrNull() ?: 0.0
    // Lo «para otra cita» no se cobra hoy; lo que continúa (servicio nuevo) suma solo su abono.
    val totalServicios = filas.sumOf {
        when {
            it.pendiente -> 0.0
            it.continua && it.filaId == null -> abonoNum(it)
            else -> precioNum(it)
        }
    }
    val total = totalServicios + (if (consulta != null && cobrarConsulta) consulta else 0.0)
    // S/ 0 ESCRITO vale (garantía, control, paso incluido en la secuencia): se pone a
    // propósito. El olvido es el campo vacío, y ese no deja terminar (como la web).
    fun ceroEscrito(f: FilaPuntual) = f.precio.isNotBlank() && precioNum(f) == 0.0
    val listo = filas.isNotEmpty() && filas.all {
        it.procedimientoId.isNotEmpty() && (it.pendiente || it.filaId != null || precioNum(it) > 0 || ceroEscrito(it))
    }
    // Sin piezas: vino, se lo revisó y no se le hizo nada → se termina como consulta.
    val soloConsulta = filas.isEmpty()

    fun terminar() {
        if (guardando) return
        if (!listo && !soloConsulta) {
            val sinOpcion = filas.firstOrNull { it.porDefinir && !it.pendiente && it.precio.isBlank() }
            Toaster.error(
                if (sinOpcion != null) "Elige la opción de ${servicios.find { it.id == sinOpcion.procedimientoId }?.nombre ?: "servicio"} en la pieza ${etiquetaPieza(sinOpcion.diente)}, o escribe su precio."
                else "Elige qué se le hizo a cada pieza y su precio.",
            )
            return
        }
        filas.firstOrNull { it.continua && !it.pendiente && it.filaId == null && abonoNum(it) > precioNum(it) }?.let {
            Toaster.error("Lo que abona hoy por la pieza ${etiquetaPieza(it.diente)} no puede pasar del total del servicio.")
            return
        }
        guardando = true
        val clave = idemRegistro.value ?: nuevoUuid().also { idemRegistro.value = it }
        scope.launch {
            val r = AtencionPuntualRepo.registrar(
                citaId, filas.map {
                    ItemPuntual(
                        it.diente, it.procedimientoId, precioNum(it), it.pendiente && it.filaId == null,
                        caras = if (porCaras(it.procedimientoId)) it.caras else emptyList(),
                        filaId = it.filaId,
                        sinCosto = it.filaId == null && !it.pendiente && ceroEscrito(it),
                        continua = it.continua && !it.pendiente,
                        abonoHoy = abonoNum(it),
                        vuelveEnDias = diasDeVuelta(it.vuelve),
                        // Era una pendiente con otro servicio (otro tipo de corona): esa se retira.
                        sustituyeFilaId = it.deAntes?.takeIf { d -> d.procedimientoId != it.procedimientoId && d.filaId.isNotEmpty() }?.filaId,
                    )
                },
                terapeutaId, nota, cobrarConsulta, clave,
            )
            guardando = false
            when (r) {
                is RespuestaPuntual.Ok -> { resultado = r.valor; OdontogramaRepo.limpiarCache(); onRegistrada() }
                is RespuestaPuntual.Error -> Toaster.error(r.mensaje)
            }
        }
    }

    // ── Después de registrar: cobro y recibo ──────────────────────────────
    resultado?.let { res -> CierrePuntual(res, citaId, pacienteId, puedeCobrar, onCerrar, acciones, onAgendarProxima, onReceta, onRegistrada); return }

    DialogoForm(
        titulo = "🦷 Atender",
        subtitulo = pacienteNombre,
        textoAccion = when {
            guardando -> "Guardando…"
            soloConsulta -> "✓ Solo consulta"
            else -> "✓ Terminar atención"
        },
        // Siempre se puede tocar: si falta algo, dice QUÉ falta (la opción, el precio).
        accionHabilitada = !guardando,
        onCancelar = { if (!guardando) onCerrar() },
        onAccion = ::terminar,
        textoCancelar = "Salir sin completar",
    ) {
        // La cita de tratamiento directa no evalúa: no hay «Revisar toda la boca».
        if (onVolverARevision != null) SelectorModoAtencion(puntual = true) { if (!it) onVolverARevision() }
        motivo?.takeIf { it.isNotBlank() }?.let {
            Text(rotuloNotaCita(it), color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
        }

        // Lo que quedó pendiente de antes: un toque = se hace hoy. Las piezas de un
        // plan van primero: se registran como su siguiente sesión.
        if (deAntes.isNotEmpty() || dePlan.isNotEmpty()) {
            EtqForm("Quedó pendiente")
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                dePlan.forEach { x ->
                    val ya = filas.any { it.filaId == x.filaId }
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (ya) c.fondo else c.superficie)
                            .border(1.5.dp, if (ya) c.navy else c.pend, RoundedCornerShape(8.dp))
                            .clickable(enabled = !ya) { agregarDePlan(x) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text((if (ya) "✓ " else if (x.enCurso) "↻ " else "＋ ") + "${etiquetaPieza(x.diente)} · ${x.nombre} (${if (x.enCurso) "continuar" else "plan"})",
                            color = if (ya) c.navy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                deAntes.forEach { x ->
                    val ya = filas.any { it.diente == x.diente && it.procedimientoId == x.procedimientoId && !it.pendiente }
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (ya) c.fondo else c.superficie)
                            .border(1.5.dp, if (ya) c.navy else c.pend, RoundedCornerShape(8.dp))
                            .clickable(enabled = !ya) { agregarDeAntes(x) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text((if (ya) "✓ " else "＋ ") + "${etiquetaPieza(x.diente)} · ${x.nombre}",
                            color = if (ya) c.navy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 1 · Piezas
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { EtqForm("1 · ¿Qué piezas?") }
            val boca = filas.any { it.diente == BOCA }
            Text((if (boca) "✓ " else "") + "Toda la boca", color = if (boca) c.navy else c.textoSuave, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.clickable { alternar(BOCA) }.padding(6.dp))
            Text(if (temporales) "Permanentes" else "Temporales", color = c.navy, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.clickable { temporales = !temporales }.padding(6.dp))
        }
        val cuadrantes = if (temporales) CUADRANTES_DECIDUO else CUADRANTES_ADULTO
        cuadrantes.forEachIndexed { i, q ->
            if (i == 2) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(c.borde))
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                q.forEach { d ->
                    val sel = filas.any { it.diente == d }
                    Box(
                        Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(7.dp))
                            .background(if (sel) c.navy else c.superficie)
                            .border(1.5.dp, if (sel) c.navy else c.borde, RoundedCornerShape(7.dp))
                            .clickable { alternar(d) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(d, color = if (sel) c.sobreNavy else c.texto, fontSize = 12.sp,
                            fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold)
                        val previo = colores[d]
                        if (previo != null && !sel) {
                            Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(5.dp).clip(CircleShape)
                                .background(colorHex(previo)))
                        }
                    }
                }
            }
        }

        if (filas.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Toca las piezas que atendiste. Si solo fue consulta, termina con «Solo consulta».",
                color = c.textoSuave, fontSize = 12.sp)
            if (consulta != null) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp).clickable { cobrarConsulta = !cobrarConsulta },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = cobrarConsulta, onCheckedChange = { cobrarConsulta = it },
                        colors = CheckboxDefaults.colors(checkedColor = c.navy))
                    Text("Cobrar consulta (${dineroActivo(consulta)})", color = c.texto, fontSize = 13.sp)
                }
            }
        } else {
            // 2 · Qué se hizo
            Spacer(Modifier.height(14.dp))
            EtqForm("2 · ¿Qué se hizo?")
            filas.forEach { f ->
                FilaServicio(
                    f, servicios, porCaras = f.diente != BOCA && porCaras(f.procedimientoId),
                    opciones = if (!f.pendiente && f.filaId == null) opcionesDe(f.procedimientoId, servicios) else emptyList(),
                    onOpcion = { o -> cambiarServicio(f, if (o.id == f.procedimientoId) genericoDe(o.id, servicios) else o.id) },
                    onServicio = { id -> cambiarServicio(f, id) },
                    onCara = { cara -> alternarCara(f, cara) },
                    onQuitar = { alternar(f.diente) },
                )
            }
            if (servicios.isEmpty()) {
                Text("No hay servicios dentales activos. Créalos en Servicios.", color = c.pend, fontSize = 12.sp)
            }

            // 3 · Nota
            Spacer(Modifier.height(10.dp))
            EtqForm("3 · Nota (opcional)")
            OutlinedTextField(
                value = nota, onValueChange = { nota = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                placeholder = { Text("Ej.: pulpitis en 46, se indicó analgésico.", fontSize = 13.sp) },
                colors = coloresCampoForm(), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
            )

            // Total (y la consulta, si tiene precio)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.borde))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (consulta != null) {
                    Row(Modifier.weight(1f).clickable { cobrarConsulta = !cobrarConsulta }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = cobrarConsulta, onCheckedChange = { cobrarConsulta = it },
                            colors = CheckboxDefaults.colors(checkedColor = c.navy))
                        Text("Cobrar consulta (${dineroActivo(consulta)})",
                            color = c.texto, fontSize = 13.sp)
                    }
                } else Spacer(Modifier.weight(1f))
                Text("Total ", color = c.textoSuave, fontSize = 13.sp)
                Text(dineroActivo(total), color = c.navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            if (atendio != null) "Atendió: $atendio" else "Atiende: tú (o el profesional de la cita)",
            color = c.textoSuave, fontSize = 12.sp,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilaServicio(
    f: FilaPuntual, servicios: List<ProcedimientoRef>, porCaras: Boolean,
    opciones: List<ProcedimientoRef>, onOpcion: (ProcedimientoRef) -> Unit,
    onServicio: (String) -> Unit, onCara: (String) -> Unit, onQuitar: () -> Unit,
) {
    val c = Sania.colors
    var abierto by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.widthIn(min = 44.dp).clip(RoundedCornerShape(7.dp)).background(c.navy).padding(horizontal = 8.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center) {
            Text(etiquetaPieza(f.diente), color = c.sobreNavy, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.width(8.dp))
        if (f.plan != null) {
            // Pieza de un plan: el servicio ya está decidido; se registra como su siguiente sesión.
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(f.plan.nombre, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text((if (f.plan.enCurso) "en curso" else "del plan") + " · cobra hoy (0 si ya pagó)", color = c.textoSuave, fontSize = 11.sp, maxLines = 1)
            }
        } else Box(Modifier.weight(1f)) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).clickable { abierto = true }
                    .padding(horizontal = 10.dp, vertical = 13.dp),
            ) {
                val nombre = servicios.find { it.id == f.procedimientoId }?.nombre
                Text(nombre ?: "Elige el servicio…", color = if (nombre != null) c.texto else c.textoSuave, fontSize = 13.sp, maxLines = 1)
            }
            // Con buscador y el precio en gris (como el selector de servicio de la web).
            if (abierto) {
                pe.saniape.app.ui.clinica.DialogoElegirBuscable(
                    titulo = "Servicio · ${etiquetaPieza(f.diente)}",
                    opciones = servicios, etiqueta = { it.nombre },
                    detalle = { s -> s.precio.takeIf { it > 0 }?.let { dineroActivo(it) } },
                    onElegir = { s -> abierto = false; s?.let { onServicio(it.id) } },
                    onCerrar = { abierto = false },
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = f.precio, onValueChange = { v -> f.precio = v.filter { it.isDigit() || it == '.' || it == ',' } },
            modifier = Modifier.width(92.dp).alpha(if (f.pendiente) 0.5f else 1f), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, textAlign = TextAlign.End),
            placeholder = if (f.porDefinir) ({ Text("por definir", fontSize = 11.sp, color = c.textoSuave) }) else null,
            colors = coloresCampoForm(),
        )
        Box(Modifier.size(44.dp).clickable { onQuitar() }, contentAlignment = Alignment.Center) {
            Text("×", color = c.textoSuave, fontSize = 20.sp)
        }
    }
    // Caras de la restauración (O M D V L): el precio sigue a las caras si el servicio
    // tiene precio por caras (gemelo de la web, 07/12/2026).
    if (porCaras) {
        Row(Modifier.fillMaxWidth().padding(start = 52.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Caras", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            SUPERFICIES.forEach { cara ->
                val sel = cara in f.caras
                Box(
                    Modifier.size(width = 40.dp, height = 40.dp).clip(RoundedCornerShape(7.dp))
                        .background(if (sel) c.navy else c.superficie)
                        .border(1.5.dp, if (sel) c.navy else c.borde, RoundedCornerShape(7.dp))
                        .clickable { onCara(cara) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(cara, color = if (sel) c.sobreNavy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (f.caras.isNotEmpty()) {
                Text(f.caras.joinToString(", ") { nombreCara(it) }, color = c.textoSuave, fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false))
            }
        }
    }
    // ¿Cuál? — el servicio es un genérico con opciones (perno, corona): el paciente
    // decide el material ahí mismo y recién entonces entra el precio.
    if (opciones.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(start = 52.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("¿Cuál?", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            opciones.forEach { o ->
                val sel = o.id == f.procedimientoId
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) c.navy else c.superficie)
                        .border(1.5.dp, if (sel) c.navy else c.borde, RoundedCornerShape(8.dp))
                        .clickable { onOpcion(o) }.padding(horizontal = 10.dp, vertical = 11.dp),
                ) {
                    Text(o.nombre + (if (o.precio > 0) " · ${dineroActivo(o.precio)}" else ""),
                        color = if (sel) c.sobreNavy else c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    // ¿Se terminó hoy, continúa en otra cita, o queda para otra cita? Lo de otra cita
    // queda pendiente en el odontograma, sin tratamiento ni cobro. Lo que continúa
    // registra la visita y deja la pieza en curso. Una pieza de un plan: hoy o continúa.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(start = 52.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val estados = buildList {
            add("hoy" to "✓ Hoy"); add("continua" to "↻ Continúa")
            if (f.plan == null) add("otra" to "📅 Otra cita")
        }
        val actual = if (f.pendiente) "otra" else if (f.continua) "continua" else "hoy"
        estados.forEach { (k, t) ->
            val activo = actual == k
            val tono = when (k) { "otra" -> c.pend; "continua" -> c.navy; else -> c.ok }
            val fondo = when (k) { "otra" -> c.pendBg; "continua" -> c.fondo; else -> c.okBg }
            Box(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (activo) fondo else c.superficie)
                    .border(1.5.dp, if (activo) tono else c.borde, RoundedCornerShape(8.dp))
                    .clickable { f.pendiente = k == "otra"; f.continua = k == "continua" }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(t, color = if (activo) tono else c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (f.continua && !f.pendiente) {
        Row(Modifier.fillMaxWidth().padding(start = 52.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (f.plan == null) {
                Text("Hoy abona", color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                OutlinedTextField(
                    value = f.abono, onValueChange = { v -> f.abono = v.filter { it.isDigit() || it == '.' || it == ',' } },
                    modifier = Modifier.width(88.dp), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    placeholder = { Text("0", fontSize = 13.sp, color = c.textoSuave) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, textAlign = TextAlign.End),
                    colors = coloresCampoForm(),
                )
                Spacer(Modifier.width(12.dp))
            }
            Text("Vuelve en", color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(
                value = f.vuelve, onValueChange = { v -> f.vuelve = v.filter { it.isDigit() }.take(3) },
                modifier = Modifier.width(64.dp), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = { Text("—", fontSize = 13.sp, color = c.textoSuave) },
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, textAlign = TextAlign.Center),
                colors = coloresCampoForm(),
            )
            Spacer(Modifier.width(6.dp))
            Text("días", color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            (if (diasDeVuelta(f.vuelve) != null) "Su próxima visita queda en la agenda sola; al terminar confirmas la hora. "
            else "Sin días, la próxima visita la agendas tú. ") +
                (if (f.plan != null) "Sigue en curso: se registra la visita y la pieza no se da por terminada."
                else "No se termina hoy: el precio es el total del servicio y la pieza queda en curso."),
            color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(start = 52.dp, bottom = 6.dp),
        )
    }
}

/** Atención registrada → cobro (si tiene caja) → recibo. */
@Composable
private fun CierrePuntual(
    res: ResultadoPuntual, citaId: String, pacienteId: String, puedeCobrar: Boolean,
    onCerrar: () -> Unit, acciones: pe.saniape.app.ui.AccionesNativas,
    onAgendarProxima: (() -> Unit)?,
    onReceta: (() -> Unit)?,
    onCambioAgenda: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    // Lo que sigue: la hora que se acuerda con el paciente (por cita) y cuáles ya se confirmaron.
    val horas = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val confirmadas = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var eligiendoHora by remember { mutableStateOf<PasoQueSigue?>(null) }
    var confirmando by remember { mutableStateOf<String?>(null) }
    fun confirmarHora(s: PasoQueSigue) {
        val hora = (horas[s.citaId] ?: s.hora ?: "").take(5)
        if (hora.isBlank() || confirmando != null) return
        confirmando = s.citaId
        scope.launch {
            when (val r = AtencionPuntualRepo.confirmarHora(s.citaId, s.fecha, hora)) {
                is RespuestaPuntual.Ok -> { confirmadas[s.citaId] = true; horas[s.citaId] = hora; Toaster.exito("Hora confirmada"); onCambioAgenda() }
                is RespuestaPuntual.Error -> Toaster.error(r.mensaje)
            }
            confirmando = null
        }
    }
    eligiendoHora?.let { s ->
        pe.saniape.app.ui.clinica.pacientes.DialogoHora(
            horaInicial = horas[s.citaId] ?: s.hora ?: "10:00",
            onElegir = { h -> horas[s.citaId] = h.take(5); eligiendoHora = null },
            onCerrar = { eligiendoHora = null },
            agenda = true, fecha = s.fecha,
        )
    }
    var metodo by rememberMetodoPagoInicial(pacienteId)
    var cobrando by remember { mutableStateOf(false) }
    var cobrado by remember { mutableStateOf<Double?>(null) }
    var bajando by remember { mutableStateOf(false) }
    val idemCobro = remember { mutableStateOf<String?>(null) }
    val pendiente = res.porCobrar > 0 && cobrado == null
    val conCobro = pendiente && puedeCobrar

    fun cobrar() {
        if (cobrando || metodo.isBlank()) return
        cobrando = true
        val clave = idemCobro.value ?: nuevoUuid().also { idemCobro.value = it }
        scope.launch {
            when (val r = AtencionPuntualRepo.cobrar(citaId, metodo, clave)) {
                is RespuestaPuntual.Ok -> cobrado = r.valor
                is RespuestaPuntual.Error -> { idemCobro.value = null; Toaster.error(r.mensaje) }
            }
            cobrando = false
        }
    }
    fun recibo(formato: String) {
        if (bajando) return
        bajando = true
        scope.launch {
            val pdf = ReciboRepo.pdf("atencion", citaId, formato)
            bajando = false
            if (pdf == null) Toaster.error("No se pudo generar el recibo. Revisa tu conexión.")
            else acciones.abrirPdf("recibo-atencion-$formato.pdf", pdf)
        }
    }

    DialogoForm(
        titulo = "🦷 Atender",
        subtitulo = null,
        textoAccion = when {
            conCobro && cobrando -> "Cobrando…"
            conCobro -> "Cobrar ${dineroActivo(res.porCobrar)}"
            else -> "Listo"
        },
        accionHabilitada = !cobrando,
        onCancelar = { if (!cobrando) onCerrar() },
        onAccion = { if (conCobro) cobrar() else onCerrar() },
        textoCancelar = if (conCobro) "Dejar por cobrar" else "Cerrar",
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.okBg).padding(12.dp),
        ) {
            val conAtencion = res.resumen.isNotBlank()
            Text(if (conAtencion) "✓ Atención registrada" else "✓ Consulta registrada", color = c.ok, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            if (conAtencion) {
                Text(res.resumen, color = c.texto, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                Text(if (res.soloContinua) "La visita quedó registrada; la pieza sigue en curso." else "Ya está en su odontograma como realizado.",
                    color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        // 📝 Receta o indicaciones de lo que se hizo (gemelo de la web, QA 06/12/2026).
        if (onReceta != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("¿Le das medicación o cuidados para la casa?", color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).border(1.dp, c.navy, RoundedCornerShape(Sania.shape.sm.dp))
                        .clickable { onReceta() }.padding(horizontal = 10.dp, vertical = 8.dp),
                ) { Text("📝 Receta o indicaciones", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }
        // Lo que sigue (paso de la secuencia, o la próxima visita de lo que continúa): ya
        // está en la agenda; aquí se acuerda la hora con el paciente.
        if (res.siguientes.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.fondo)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(12.dp),
            ) {
                Text((if (res.siguientes.all { it.continua }) "↻" else "⛓️") + " Lo que sigue ya quedó en la agenda",
                    color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                res.siguientes.forEach { s ->
                    val lista = s.confirmada || confirmadas[s.citaId] == true
                    val hora = horas[s.citaId] ?: s.hora
                    Text("${s.nombre} · ${fechaLegibleCorta(s.fecha)}", color = c.texto, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    if (lista) {
                        Text("✓ Confirmada" + (hora?.let { " · ${pe.saniape.app.ui.hora12(it)}" } ?: ""), color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    } else Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                                .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable { eligiendoHora = s }.padding(horizontal = 12.dp, vertical = 11.dp),
                        ) { Text(hora?.let { pe.saniape.app.ui.hora12(it) } ?: "Elegir hora", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        Box(
                            Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).border(1.dp, c.navy, RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable(enabled = confirmando == null && !hora.isNullOrBlank()) { confirmarHora(s) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                        ) { Text(if (confirmando == s.citaId) "Guardando…" else "Confirmar hora", color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                if (res.siguientes.any { !it.confirmada && confirmadas[it.citaId] != true }) {
                    Text("El día ya quedó propuesto. Acuerda la hora con el paciente y confírmala aquí, o después desde la agenda.",
                        color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        // Lo que continúa en otra cita: la pieza queda en curso.
        if (res.enCurso.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.fondo)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(12.dp),
            ) {
                Text("↻ Continúa en otra cita: ${textoPendientes(res.enCurso)}", color = c.texto, fontSize = 13.sp)
                Text("La pieza queda en curso. Al atenderlo otra vez aparece arriba para seguir; lo que falte pagar se cobra en esas citas.",
                    color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                if (onAgendarProxima != null && res.pendientes.isEmpty() && res.siguientes.none { it.continua }) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                            .clickable { onAgendarProxima() }.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) { Text("📅 Agendar la próxima", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
        if (res.yaCobrado > 0 && cobrado == null) {
            Spacer(Modifier.height(10.dp))
            Text("✓ Ya estaba cobrado ${dineroActivo(res.yaCobrado)}" + (if (res.porCobrar > 0) "" else ": no hay nada por cobrar."),
                color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        // Lo que quedó «para otra cita»: a la vista, con el atajo para agendarla.
        if (res.pendientes.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.pendBg).padding(12.dp),
            ) {
                Text("Queda para otra cita: ${textoPendientes(res.pendientes)}", color = c.texto, fontSize = 13.sp)
                if (onAgendarProxima != null) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.navy)
                            .clickable { onAgendarProxima() }.padding(horizontal = 14.dp, vertical = 11.dp),
                    ) { Text("📅 Agendar la próxima", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            conCobro -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { EtqForm("Medio de pago") }
                    Text(dineroActivo(res.porCobrar), color = c.navy, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
                ChipsMetodoPago(metodo) { metodo = it }
            }
            pendiente -> Text(
                "Quedó por cobrar (${dineroActivo(res.porCobrar)}): recepción lo cobra y entrega el recibo.",
                color = c.textoSuave, fontSize = 13.sp,
            )
            cobrado != null -> {
                Text("Cobrado ${dineroActivo(cobrado)} · $metodo", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Facturación electrónica activa: la boleta/factura SUNAT reemplaza al recibo (como la web).
                    if (pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.activa) {
                        BotonRecibo("🧾 Boleta", Modifier.weight(1f)) { pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.abrir("atencion", citaId, "03") }
                        BotonRecibo("🏢 Factura", Modifier.weight(1f)) { pe.saniape.app.ui.clinica.comprobante.FacturacionSunat.abrir("atencion", citaId, "01") }
                    } else {
                        BotonRecibo("🧾 Recibo A4", Modifier.weight(1f)) { recibo("a4") }
                        BotonRecibo("🎫 Ticket", Modifier.weight(1f)) { recibo("ticket") }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotonRecibo(texto: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
            .border(1.5.dp, c.ok, RoundedCornerShape(Sania.shape.sm.dp)).clickable { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = c.ok, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
}

private fun colorHex(hex: String): Color = runCatching {
    val h = hex.removePrefix("#")
    Color(("FF" + h.padStart(6, '0').take(6)).toLong(16))
}.getOrDefault(Color(0xFF1D6FA8))
