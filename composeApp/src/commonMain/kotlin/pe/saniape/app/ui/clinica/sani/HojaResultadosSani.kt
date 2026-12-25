package pe.saniape.app.ui.clinica.sani

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pe.saniape.app.data.staff.FilaSaniCita
import pe.saniape.app.data.staff.FiltroSani
import pe.saniape.app.data.staff.ResultadosSaniMes
import pe.saniape.app.data.staff.SaniBandejaRepo
import pe.saniape.app.data.staff.csvResultadosSani
import pe.saniape.app.data.staff.diaCortoSani
import pe.saniape.app.data.staff.filtrarSani
import pe.saniape.app.data.staff.htmlResultadosSani
import pe.saniape.app.data.staff.mesAnteriorSani
import pe.saniape.app.data.staff.mesSiguienteSani
import pe.saniape.app.data.staff.nombreMesSani
import pe.saniape.app.data.staff.textoMonto
import pe.saniape.app.data.staff.totalCobradoSani
import pe.saniape.app.ui.ManejarAtras
import pe.saniape.app.ui.recordarAcciones
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.theme.tocable

/**
 * 📈 «Lo que trajo Sani» (gemela de /mensajes/resultados en la web, 25/12/2026): las
 * citas que agendó Sani en el mes, cada una con lo cobrado, filtro por estado, cambio
 * de mes y ⬇ Excel / 🖨 PDF. Se abre desde la franja «Sani te trajo» de la bandeja.
 * El dinero solo llega a quien tiene pagos o finanzas (lo decide el servidor).
 */
@Composable
fun HojaResultadosSani(mesInicial: String, mesActual: String, onCerrar: () -> Unit) {
    val c = Sania.colors
    val acciones = recordarAcciones()
    var mes by remember { mutableStateOf(mesInicial) }
    var filtro by remember { mutableStateOf(FiltroSani.TODAS) }
    var datos by remember { mutableStateOf<ResultadosSaniMes?>(null) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(mes) {
        cargando = true; error = false
        val r = SaniBandejaRepo.resultadosDetalle(mes)
        datos = r; error = r == null; cargando = false
    }
    ManejarAtras(activo = true) { onCerrar() }

    val d = datos?.takeIf { it.mes.isEmpty() || it.mes == mes }
    val conDinero = d?.cobrado != null
    val filas = d?.let { filtrarSani(it.filas, filtro) }.orEmpty()
    val nombre = "${nombreMesSani(mes)} ${mes.take(4)}"

    Dialog(onDismissRequest = onCerrar, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().background(c.navyDark).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Lo que trajo Sani", color = c.sobreNavy, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("✕", color = c.sobreNavy, fontSize = 16.sp, modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                        .tocable { onCerrar() }.padding(horizontal = 8.dp, vertical = 2.dp))
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "mes") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Flecha("‹") { mes = mesAnteriorSani(mes) }
                            Text(nombre.replaceFirstChar { it.uppercase() }, color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp))
                            if (mes < mesActual) Flecha("›") { mes = mesSiguienteSani(mes) }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text("Las citas que agendó Sani por WhatsApp y lo que se cobró por cada una: la cita en caja y los pagos del tratamiento que nació de ella.",
                            color = c.textoSuave, fontSize = 12.sp)
                    }
                    when {
                        cargando && d == null -> item(key = "cargando") { Aviso("Cargando…") }
                        error || d == null -> item(key = "error") { Aviso("No se pudo cargar lo que trajo Sani. Revisa tu conexión.", c.error) }
                        else -> {
                            item(key = "cifras") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (conDinero) Cifra("S/ ${textoMonto(d.cobrado ?: 0.0)}", "cobrados", c.ok, Modifier.weight(1f))
                                        Cifra(d.agendadas.toString(), if (d.agendadas == 1) "cita agendada" else "citas agendadas", c.texto, Modifier.weight(1f))
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Cifra(d.atendidas.toString(), if (d.atendidas == 1) "atendida" else "atendidas", c.ok, Modifier.weight(1f))
                                        Cifra(d.pacientesNuevos.toString(), if (d.pacientesNuevos == 1) "paciente nuevo" else "pacientes nuevos", c.texto, Modifier.weight(1f))
                                    }
                                }
                            }
                            if (d.agendadas == 0) {
                                item(key = "vacio") { Aviso("En ${nombreMesSani(mes)} Sani todavía no agendó citas. Cuando agende una, aparece aquí con lo que se cobró.") }
                            } else {
                                item(key = "filtros") {
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FiltroSani.entries.forEach { f -> Chip(f.texto, f == filtro) { filtro = f } }
                                    }
                                }
                                item(key = "exportar") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Chip("⬇ Excel", false) {
                                            acciones.compartirArchivo("sani-resultados-$mes.csv", csvResultadosSani(filas, conDinero), "text/csv")
                                        }
                                        Chip("🖨 PDF", false) {
                                            acciones.abrirHtml(htmlResultadosSani(filas, conDinero, "Lo que trajo Sani - $nombre",
                                                "Citas que agendó Sani por WhatsApp y lo cobrado por cada una (${filtro.texto.lowercase()})."), "Lo que trajo Sani")
                                        }
                                    }
                                }
                                if (filas.isEmpty()) item(key = "nada") { Aviso("Ninguna cita con ese filtro.") }
                                items(filas, key = { it.citaId }) { f -> TarjetaCita(f, conDinero) }
                                if (conDinero && filas.isNotEmpty()) item(key = "total") {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                                        Text("Total", color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text("S/ ${textoMonto(totalCobradoSani(filas))}", color = c.ok, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun colorEstado(estado: String): Color {
    val c = Sania.colors
    return when (estado) {
        "Atendida" -> c.ok
        "Cancelada", "No vino" -> c.error
        "Sin cerrar" -> c.pend
        else -> c.navy
    }
}

@Composable
private fun TarjetaCita(f: FilaSaniCita, conDinero: Boolean) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Column(Modifier.fillMaxWidth().clip(forma).background(c.superficie).border(1.dp, c.borde, forma).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.paciente, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (conDinero) {
                Spacer(Modifier.width(8.dp))
                val monto = f.cobrado ?: 0.0
                Text(if (monto > 0) "S/ ${textoMonto(monto)}" else "—", color = if (monto > 0) c.texto else c.textoSuave, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(f.servicio, color = c.texto, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${diaCortoSani(f.fecha)} ${f.hora}".trim() + " · ${f.profesional}", color = c.textoSuave, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(f.estado, color = colorEstado(f.estado), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text("Agendada el ${diaCortoSani(f.agendada)}", color = c.textoSuave, fontSize = 11.sp)
    }
}

@Composable
private fun Cifra(valor: String, etiqueta: String, color: Color, modifier: Modifier = Modifier) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.md.dp)
    Column(modifier.clip(forma).background(c.superficie).border(1.dp, c.borde, forma).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(valor, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(etiqueta, color = c.textoSuave, fontSize = 12.sp)
    }
}

@Composable
private fun Chip(texto: String, activo: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.pill.dp)
    Text(texto, color = if (activo) c.sobreNavy else c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(forma).background(if (activo) c.navy else c.superficie)
            .border(1.dp, if (activo) c.navy else c.borde, forma).tocable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp))
}

@Composable
private fun Flecha(texto: String, onClick: () -> Unit) {
    val c = Sania.colors
    val forma = RoundedCornerShape(Sania.shape.sm.dp)
    Text(texto, color = c.navy, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(forma).border(1.dp, c.borde, forma).tocable { onClick() }.padding(horizontal = 12.dp, vertical = 2.dp))
}

@Composable
private fun Aviso(texto: String, color: Color = Sania.colors.textoSuave) {
    Text(texto, color = color, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
}
