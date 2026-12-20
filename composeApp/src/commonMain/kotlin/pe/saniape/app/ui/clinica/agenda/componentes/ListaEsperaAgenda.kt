package pe.saniape.app.ui.clinica.agenda.componentes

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.horaEnFormato
import pe.saniape.app.data.staff.AgendaRepo
import pe.saniape.app.data.staff.DIAS_ESPERA
import pe.saniape.app.data.staff.DatosListaEspera
import pe.saniape.app.data.staff.EntradaEspera
import pe.saniape.app.data.staff.HuecoLiberado
import pe.saniape.app.data.staff.ListaEsperaRepo
import pe.saniape.app.data.staff.RefNombre
import pe.saniape.app.data.staff.ReglasListaEspera
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.CajaSelectorForm
import pe.saniape.app.ui.clinica.pacientes.DialogoForm
import pe.saniape.app.ui.clinica.pacientes.DialogoHora
import pe.saniape.app.ui.clinica.pacientes.EtqForm
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.recordarAcciones
import pe.saniape.app.ui.theme.Sania

/** Lo que «📅 Agendar» manda a la Nueva cita (gemelo de AgendarDesdeEspera). */
data class AgendarDesdeEspera(
    val entradaId: String,
    val pacienteId: String,
    val pacienteNombre: String?,
    val fecha: String? = null,
    val hora: String? = null,
    val terapeutaId: String? = null,
)

/**
 * ⏳ LISTA DE ESPERA en la Agenda — gemelo de components/citas/ListaEspera.tsx.
 * Chip «⏳ Lista de espera · 3», o «Se liberó 1 horario · 2 en espera» cuando una
 * cancelación dejó un hueco que le sirve a alguien. Abierto: los huecos con
 * quiénes esperan (💬 WhatsApp prearmado · 📅 Agendar prellenado), la lista
 * (✕ Quitar) y «＋ Anotar». SIN auto-reserva: decide recepción.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvisoListaEspera(
    datos: DatosListaEspera,
    huecos: List<HuecoLiberado>,
    terapeutas: List<Pair<String, String>>,
    servicios: List<Pair<String, String>>,
    clinicaNombre: String,
    puedeEditar: Boolean,
    abierto: Boolean,
    onAlternar: () -> Unit,
    onAgendar: (AgendarDesdeEspera) -> Unit,
    onAnotar: () -> Unit,
    onCambio: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    val acciones = recordarAcciones()
    val lista = datos.lista
    val titulo = ReglasListaEspera.titulo(huecos.size, lista.size)
    val color = if (huecos.isNotEmpty()) c.teal else c.navy
    val fondo = if (huecos.isNotEmpty()) c.tealBg else c.chipBg
    if (!abierto) {
        ChipAviso("⏳", titulo, color, fondo, onAlternar)
        return
    }
    fun nombreTer(id: String?) = id?.let { i -> terapeutas.firstOrNull { it.first == i }?.second }
    fun nombreServ(id: String?) = id?.let { i -> servicios.firstOrNull { it.first == i }?.second }
    fun nombrePac(e: EntradaEspera) = e.pacienteNombre?.trim()?.takeIf { it.isNotEmpty() } ?: "Paciente"
    var quitando by remember { mutableStateOf<EntradaEspera?>(null) }

    TarjetaAviso("⏳", titulo,
        "Quien quiere un horario que hoy no hay. Cuando se cancela uno que le sirve, aparece aquí para escribirle o agendarlo.",
        color, fondo, onAlternar) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            huecos.forEach { (h, enEspera) ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .background(c.tealBg).border(1.dp, c.teal.copy(alpha = 0.4f), RoundedCornerShape(Sania.shape.sm.dp))
                        .padding(10.dp),
                ) {
                    Text("Se liberó ${ReglasListaEspera.cuandoHueco(h)}${nombreTer(h.terapeutaId)?.let { " con $it" } ?: ""}",
                        color = c.teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    enEspera.forEach { e ->
                        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(nombrePac(e), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(ReglasListaEspera.textoPreferencia(e, nombreTer(e.terapeutaId), nombreServ(e.procedimientoId)),
                                color = c.textoSuave, fontSize = 11.sp)
                            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                e.telefono?.takeIf { it.isNotBlank() }?.let { tel ->
                                    pe.saniape.app.data.staff.enlaceWhatsAppSede(tel,
                                        ReglasListaEspera.mensajeWhatsApp(nombrePac(e), h, nombreTer(h.terapeutaId), clinicaNombre))
                                        ?.let { url -> Mini("💬 Escribir", Color(0xFF128C7E)) { acciones.abrirUrl(url) } }
                                }
                                if (puedeEditar) Mini("📅 Agendar", c.ok) {
                                    onAgendar(AgendarDesdeEspera(e.id, e.pacienteId, e.pacienteNombre, h.fecha, h.hora?.take(5), h.terapeutaId))
                                }
                            }
                        }
                    }
                }
            }
            if (lista.isNotEmpty()) {
                Text("EN ESPERA · ${lista.size}", color = c.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp))
                lista.forEach { e ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(nombrePac(e), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(ReglasListaEspera.textoPreferencia(e, nombreTer(e.terapeutaId), nombreServ(e.procedimientoId)),
                            color = c.textoSuave, fontSize = 11.sp)
                        e.nota?.takeIf { it.isNotBlank() }?.let { Text(it, color = c.textoSuave, fontSize = 11.sp) }
                        if (puedeEditar) {
                            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Mini("📅 Agendar", c.navy) { onAgendar(AgendarDesdeEspera(e.id, e.pacienteId, e.pacienteNombre, terapeutaId = e.terapeutaId)) }
                                Mini("✕ Quitar", c.textoSuave) { quitando = e }
                            }
                        }
                    }
                }
            } else {
                Text("Nadie en espera. Anota a quien quiere un horario que hoy no hay.", color = c.textoSuave, fontSize = 12.sp,
                    modifier = Modifier.padding(vertical = 4.dp))
            }
            if (puedeEditar) {
                Spacer(Modifier.height(6.dp))
                Mini("＋ Anotar en lista de espera", c.navy) { onAnotar() }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    quitando?.let { e ->
        pe.saniape.app.ui.AlertaConTeclado(
            onDismissRequest = { quitando = null },
            title = { Text("Quitar de la lista de espera", color = c.texto, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = { Text("${nombrePac(e)} deja de estar en espera.", color = c.textoSuave, fontSize = 13.sp) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    quitando = null
                    scope.launch {
                        if (ListaEsperaRepo.quitar(e.id)) { Toaster.exito("${nombrePac(e)} salió de la lista de espera"); onCambio() }
                        else Toaster.error("No se pudo quitar de la lista")
                    }
                }) { Text("Quitar", color = c.error, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { quitando = null }) { Text("Cancelar", color = c.textoSuave) } },
        )
    }
}

/** «＋ Anotar en lista de espera» (gemelo de AnotarEspera). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogoAnotarEspera(
    terapeutas: List<Pair<String, String>>,
    servicios: List<Pair<String, String>>,
    onCerrar: () -> Unit,
    onGuardado: () -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var pacientes by remember { mutableStateOf<List<RefNombre>>(emptyList()) }
    LaunchedEffect(Unit) { pacientes = runCatching { AgendaRepo.pacientesParaSelector() }.getOrDefault(emptyList()) }
    var paciente by remember { mutableStateOf<RefNombre?>(null) }
    var terapeutaId by remember { mutableStateOf<String?>(null) }
    var servicioId by remember { mutableStateOf<String?>(null) }
    var dias by remember { mutableStateOf<List<String>>(emptyList()) }
    var desde by remember { mutableStateOf<String?>(null) }
    var hasta by remember { mutableStateOf<String?>(null) }
    var nota by remember { mutableStateOf("") }
    var guardando by remember { mutableStateOf(false) }
    var eligiendo by remember { mutableStateOf<String?>(null) } // "ter" | "serv" | "desde" | "hasta"
    val error = ReglasListaEspera.validar(paciente?.id, dias, desde, hasta)

    DialogoForm(
        titulo = "⏳ Anotar en lista de espera",
        subtitulo = null,
        textoAccion = if (guardando) "Guardando…" else "Anotar",
        accionHabilitada = error == null && !guardando,
        onCancelar = onCerrar,
        onAccion = {
            val p = paciente ?: return@DialogoForm
            guardando = true
            scope.launch {
                val ok = ListaEsperaRepo.anotar(p.id, terapeutaId, servicioId, dias, desde, hasta, nota)
                guardando = false
                if (ok) { Toaster.exito("Anotado en la lista de espera"); onGuardado() }
                else Toaster.error("No se pudo anotar en la lista de espera")
            }
        },
    ) {
        EtqForm("Paciente")
        pe.saniape.app.ui.clinica.SelectorPacienteBuscable(items = pacientes, elegido = paciente, onElegir = { paciente = it })
        Spacer(Modifier.height(10.dp))
        EtqForm("Profesional")
        CajaSelectorForm(terapeutas.firstOrNull { it.first == terapeutaId }?.second ?: "Cualquiera") { eligiendo = "ter" }
        Spacer(Modifier.height(10.dp))
        EtqForm("Servicio")
        CajaSelectorForm(servicios.firstOrNull { it.first == servicioId }?.second ?: "Cualquiera") { eligiendo = "serv" }
        Spacer(Modifier.height(10.dp))
        EtqForm("Días que le sirven (ninguno = cualquiera)")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            DIAS_ESPERA.forEach { d ->
                val on = d in dias
                Box(
                    Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(if (on) c.navy else c.superficie)
                        .border(1.dp, if (on) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
                        .clickable { dias = if (on) dias - d else dias + d }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) { Text(d, color = if (on) c.sobreNavy else c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                EtqForm("Desde (opcional)")
                CajaSelectorForm(desde?.let { horaEnFormato(it) } ?: "Cualquier hora") { eligiendo = "desde" }
                if (desde != null) Text("Quitar", color = c.textoSuave, fontSize = 11.sp,
                    modifier = Modifier.clickable { desde = null }.padding(top = 2.dp))
            }
            Column(Modifier.weight(1f)) {
                EtqForm("Hasta (opcional)")
                CajaSelectorForm(hasta?.let { horaEnFormato(it) } ?: "Cualquier hora") { eligiendo = "hasta" }
                if (hasta != null) Text("Quitar", color = c.textoSuave, fontSize = 11.sp,
                    modifier = Modifier.clickable { hasta = null }.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        EtqForm("Nota (opcional)")
        OutlinedTextField(
            value = nota, onValueChange = { nota = it.take(200) }, singleLine = true,
            placeholder = { Text("Ej.: prefiere a primera hora", fontSize = 12.sp) },
            colors = coloresCampoForm(), modifier = Modifier.fillMaxWidth(),
        )
        if (paciente != null && error != null) {
            Text(error, color = c.error, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }

    when (eligiendo) {
        "ter", "serv" -> {
            val opciones = listOf<Pair<String?, String>>(null to "Cualquiera") +
                (if (eligiendo == "ter") terapeutas else servicios).map { it.first to it.second }
            pe.saniape.app.ui.AlertaConTeclado(
                onDismissRequest = { eligiendo = null },
                title = { Text(if (eligiendo == "ter") "Profesional" else "Servicio", color = c.texto, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                text = {
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.height(320.dp)) {
                        items(opciones.size) { i ->
                            val (id, nombre) = opciones[i]
                            Text(nombre, color = c.texto, fontSize = 14.sp, modifier = Modifier.fillMaxWidth()
                                .clickable {
                                    if (eligiendo == "ter") terapeutaId = id else servicioId = id
                                    eligiendo = null
                                }.padding(vertical = 10.dp))
                        }
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { eligiendo = null }) { Text("Cerrar", color = c.textoSuave) } },
            )
        }
        "desde", "hasta" -> DialogoHora(
            horaInicial = (if (eligiendo == "desde") desde else hasta) ?: if (eligiendo == "desde") "08:00" else "12:00",
            onElegir = { h -> if (eligiendo == "desde") desde = h else hasta = h },
            onCerrar = { eligiendo = null },
            agenda = true,
        )
    }
}

@Composable
private fun Mini(texto: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color, RoundedCornerShape(Sania.shape.sm.dp))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    ) { Text(texto, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
}
