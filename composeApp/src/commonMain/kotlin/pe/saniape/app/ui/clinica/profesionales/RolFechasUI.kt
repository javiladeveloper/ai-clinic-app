package pe.saniape.app.ui.clinica.profesionales

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.horaEnFormato
import pe.saniape.app.data.staff.DIAS_HORARIO
import pe.saniape.app.data.staff.RolFechasRepo
import pe.saniape.app.data.staff.RolMes
import pe.saniape.app.data.staff.SedesAgendaRepo
import pe.saniape.app.data.staff.fechaCortaRol
import pe.saniape.app.data.staff.fechasDelDiaEnMes
import pe.saniape.app.data.staff.finDespuesDeInicio
import pe.saniape.app.data.staff.semanasDelMes
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.DialogoHora
import pe.saniape.app.ui.theme.Sania

private fun rango(i: String, f: String) = "${horaEnFormato(i.take(5))} – ${horaEnFormato(f.take(5))}"

/**
 * 📅 ROL POR FECHAS en la ficha del profesional (04/12/2026), gemelo de RolFechasEditor (web):
 * el calendario del mes, se tocan los días en que atiende, se pone el turno una vez y se agrega
 * a todos. «Copiar este rol a <mes>». Las reglas las aplica el servidor (/api/staff/profesional/rol).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeccionRolFechas(terapeutaId: String, turno: String?) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var rol by remember(terapeutaId) { mutableStateOf<RolMes?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var mes by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var elegidas by remember { mutableStateOf(setOf<String>()) }
    var guardando by remember { mutableStateOf(false) }
    var confirmarCopia by remember { mutableStateOf(false) }

    LaunchedEffect(terapeutaId, mes, recarga) {
        when (val r = RolFechasRepo.cargar(terapeutaId, mes)) {
            is RolFechasRepo.R.Ok -> { rol = r.rol; error = null }
            is RolFechasRepo.R.Error -> if (rol == null) error = r.mensaje else Toaster.error(r.mensaje)
        }
    }

    /** Aplica la respuesta de una escritura. */
    fun aplicar(r: RolFechasRepo.R, exito: (RolMes) -> String): Boolean = when (r) {
        is RolFechasRepo.R.Ok -> {
            rol = r.rol; mes = r.rol.mes; elegidas = emptySet()
            SedesAgendaRepo.limpiarCache()
            Toaster.exito(exito(r.rol)); true
        }
        is RolFechasRepo.R.Error -> { Toaster.error(r.mensaje); false }
    }

    val h = rol
    if (h == null) {
        if (error != null) Text(error!!, color = c.textoSuave, fontSize = 13.sp, modifier = Modifier.clickable { error = null; recarga++ }.padding(8.dp))
        else Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator(color = c.navy) }
        return
    }

    if (confirmarCopia) {
        AlertDialog(
            onDismissRequest = { confirmarCopia = false },
            title = { Text("¿Copiar el rol a ${h.nombreMesSiguiente}?") },
            text = { Text("Se cargan los mismos turnos con la misma forma: el 1.er jueves va al 1.er jueves, el 2.º martes al 2.º martes. Lo que ya esté cargado no se repite. Después puedes quitar o agregar días sueltos.") },
            confirmButton = {
                TextButton({
                    confirmarCopia = false; guardando = true
                    scope.launch {
                        aplicar(RolFechasRepo.copiar(terapeutaId, h.mes)) { r ->
                            val sin = if (r.sinEquivalente.isNotEmpty()) " · sin equivalente: ${r.sinEquivalente.joinToString(", ") { fechaCortaRol(it) }}" else ""
                            if ((r.copiadas ?: 0) == 0) "${r.nombreMes} ya tenía esos turnos" else "${r.copiadas} turnos copiados a ${r.nombreMes}$sin"
                        }
                        guardando = false
                    }
                }) { Text("Copiar", color = c.navy) }
            },
            dismissButton = { TextButton({ confirmarCopia = false }) { Text("Cancelar", color = c.textoSuave) } },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(Sania.dim.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📅 Rol por fechas", color = c.texto, fontSize = Sania.txt.seccion, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            turno?.let {
                Box(Modifier.clip(RoundedCornerShape(50)).background(c.chipBg).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(it, color = c.navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (!h.puedeEditar) Aviso("👀 Tu rol lo arma el administrador de la clínica.", c.info, c.infoBg)
        if (h.proximas.isNotBlank()) Text("Próximas fechas: ${h.proximas}.", color = c.textoSuave, fontSize = 12.sp)
        else Aviso("Todavía no tiene fechas cargadas: hasta que las pongas no aparece para agendar.", c.pend, c.pendBg)
        h.porAcabar?.takeIf { it.ultima.isNotBlank() }?.let { Aviso("${it.titulo}. ${it.cuerpo}", c.pend, c.pendBg) }

        // ‹ mes ›
        Row(verticalAlignment = Alignment.CenterVertically) {
            Flecha("‹") { mes = sumarMesLocal(h.mes, -1); elegidas = emptySet() }
            Text(h.nombreMes.replaceFirstChar { it.uppercase() }, color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Flecha("›") { mes = h.mesSiguiente; elegidas = emptySet() }
        }

        // Cabecera de días: tocar «Jue» elige todos los jueves que vienen.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DIAS_HORARIO.forEach { d ->
                Text(
                    d, color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = h.puedeEditar) {
                            val fs = fechasDelDiaEnMes(h.mes, d, h.hoy)
                            elegidas = if (fs.all { it in elegidas }) elegidas - fs.toSet() else elegidas + fs
                        }.padding(vertical = 4.dp),
                )
            }
        }
        semanasDelMes(h.mes).forEach { semana ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                semana.forEach { f ->
                    if (f == null) Box(Modifier.weight(1f)) {}
                    else {
                        val bloques = h.delDia(f)
                        val pasada = f < h.hoy
                        val sel = f in elegidas
                        val forma = RoundedCornerShape(8.dp)
                        Column(
                            Modifier.weight(1f).heightIn(min = 52.dp).alpha(if (pasada) 0.45f else 1f).clip(forma)
                                .background(if (sel) c.chipBg else if (bloques.isNotEmpty()) c.okBg else c.superficie)
                                .border(1.5.dp, if (sel) c.navy else if (bloques.isNotEmpty()) c.ok else c.borde, forma)
                                .clickable(enabled = h.puedeEditar && !pasada) { elegidas = if (sel) elegidas - f else elegidas + f }
                                .padding(horizontal = 3.dp, vertical = 3.dp),
                        ) {
                            Text(f.takeLast(2).trimStart('0'), color = if (f == h.hoy) c.navy else c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            bloques.forEach { b ->
                                Text(horaEnFormato(b.horaInicio.take(5)), color = c.ok, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip)
                            }
                        }
                    }
                }
            }
        }
        if (h.puedeEditar) Text("Toca los días en que atiende (o el nombre del día para elegir todos). En verde, los que ya tienen turno.", color = c.textoSuave, fontSize = 11.sp)

        if (h.puedeEditar && elegidas.isNotEmpty()) {
            FormTurnoRol(h, elegidas.size, guardando, onLimpiar = { elegidas = emptySet() }) { ini, fin, sede ->
                guardando = true
                scope.launch {
                    aplicar(RolFechasRepo.agregar(terapeutaId, elegidas.sorted(), ini, fin, sede)) { r ->
                        val n = r.agregadas ?: 0
                        "$n fecha${if (n == 1) "" else "s"} agregada${if (n == 1) "" else "s"}" + ((r.saltadas ?: 0).takeIf { it > 0 }?.let { " · $it ya tenía ese turno" } ?: "")
                    }
                    guardando = false
                }
            }
        }

        if (h.puedeEditar && h.filas.isNotEmpty()) {
            Boton("Copiar este rol a ${h.nombreMesSiguiente.substringBefore(" de ")}", lleno = false, habilitado = !guardando, modifier = Modifier.fillMaxWidth()) { confirmarCopia = true }
        }

        // Lista del mes: cada día con sus turnos (✕ solo en los que vienen).
        h.filas.map { it.fecha }.distinct().sorted().forEach { f ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.sm.dp)).background(c.superficie)
                    .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.sm.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(fechaCortaRol(f), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(92.dp))
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    h.delDia(f).forEach { b ->
                        val editable = h.puedeEditar && !guardando && f >= h.hoy && b.id != null
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(c.chipBg)
                                .padding(start = 10.dp, end = if (editable) 2.dp else 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val sede = if (h.multiSede) h.nombreSede(b.sedeId)?.let { " · $it" } ?: "" else ""
                            Text("${rango(b.horaInicio, b.horaFin)}$sede", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            if (editable) Text(
                                "✕", color = c.textoSuave, fontSize = 12.sp,
                                modifier = Modifier.clip(CircleShape).clickable {
                                    guardando = true
                                    scope.launch { aplicar(RolFechasRepo.quitar(terapeutaId, b.id!!)) { "Turno quitado" }; guardando = false }
                                }.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormTurnoRol(h: RolMes, cuantas: Int, guardando: Boolean, onLimpiar: () -> Unit, onAgregar: (String, String, String?) -> Unit) {
    val c = Sania.colors
    var inicio by remember { mutableStateOf(h.rangoTurno?.inicio ?: "08:00") }
    var fin by remember { mutableStateOf(h.rangoTurno?.fin ?: "13:00") }
    var sede by remember { mutableStateOf(h.sedeDefectoId ?: h.sedes.firstOrNull { it.esPrincipal }?.id) }
    var eligiendo by remember { mutableStateOf<String?>(null) }
    val valido = finDespuesDeInicio(inicio, fin)
    eligiendo?.let { cual ->
        DialogoHora(horaInicial = if (cual == "ini") inicio else fin, onElegir = { if (cual == "ini") inicio = it else fin = it }, onCerrar = { eligiendo = null })
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.navy, RoundedCornerShape(Sania.shape.md.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Turno para $cuantas fecha${if (cuantas == 1) "" else "s"} elegida${if (cuantas == 1) "" else "s"}", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Selector("Desde", horaEnFormato(inicio), Modifier.weight(1f)) { eligiendo = "ini" }
            Selector("Hasta", horaEnFormato(fin), Modifier.weight(1f)) { eligiendo = "fin" }
        }
        if (h.multiSede && h.sedes.isNotEmpty()) {
            Text("Sede", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                h.sedes.forEach { s -> Chip(s.nombre, s.id == sede) { sede = s.id } }
            }
        }
        if (!valido) Text("La hora de fin debe ser después de la de inicio.", color = c.error, fontSize = 12.sp)
        Text("Para un día con dos turnos (mañana y tarde), agrégalo dos veces.", color = c.textoSuave, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Boton(if (cuantas > 1) "✓ Agregar a las $cuantas" else "✓ Agregar", lleno = true, habilitado = valido && !guardando, modifier = Modifier.weight(1f)) {
                onAgregar(inicio, fin, if (h.multiSede) sede else null)
            }
            Boton("Limpiar", lleno = false, habilitado = !guardando, modifier = Modifier.weight(1f), onClick = onLimpiar)
        }
    }
}

@Composable
private fun Flecha(t: String, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, c.borde, RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) { Text(t, color = c.navy, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

/** 'AAAA-MM' + n meses (solo para navegar hacia atrás; el siguiente lo da el servidor). */
internal fun sumarMesLocal(mes: String, n: Int): String {
    val a = mes.take(4).toIntOrNull() ?: return mes
    val m = mes.drop(5).take(2).toIntOrNull() ?: return mes
    val total = a * 12 + (m - 1) + n
    return "${total / 12}-${(total % 12 + 1).toString().padStart(2, '0')}"
}
