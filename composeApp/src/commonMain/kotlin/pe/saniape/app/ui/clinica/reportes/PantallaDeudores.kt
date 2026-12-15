package pe.saniape.app.ui.clinica.reportes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.InicioNegocio
import pe.saniape.app.data.staff.InicioNegocioRepo
import pe.saniape.app.data.staff.PacienteStaff
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.SedeActiva
import pe.saniape.app.data.staff.formatearDinero
import pe.saniape.app.data.staff.monedaDeSede
import pe.saniape.app.ui.ManejarAtras
import pe.saniape.app.ui.clinica.ChipSede
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.ui.theme.tarjeta
import pe.saniape.app.ui.theme.tocable

/**
 * 💸 DEUDORES (15/12/2026, CLINICA GARCIA): quién debe y cuánto, uno por paciente,
 * de mayor a menor. Misma regla que «Cuentas por cobrar» de la web (lo acordado de
 * cada tratamiento menos lo pagado). Tocar a alguien abre su ficha para cobrarle.
 * Las deudas de productos se suman cuando exista la venta a cuenta.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaDeudores(ctx: ContextoStaff, onSalir: () -> Unit, onVista: (VistaReportes) -> Unit) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    val sedeEstado by SedeActiva.estado.collectAsState()
    val sede = sedeEstado.filtro?.sedeId
    var datos by remember { mutableStateOf<InicioNegocio?>(InicioNegocioRepo.cache) }
    var cargando by remember { mutableStateOf(datos == null) }
    var fallo by remember { mutableStateOf(false) }
    var refrescando by remember { mutableStateOf(false) }
    var intento by remember { mutableIntStateOf(0) }
    var ficha by remember { mutableStateOf<PacienteStaff?>(null) }
    var cargandoFicha by remember { mutableStateOf(false) }

    ManejarAtras(activo = ficha == null, onAtras = onSalir)

    LaunchedEffect(ctx.clinicaId, sede, intento) {
        val r = InicioNegocioRepo.cargar(sede)
        if (r != null) { datos = r; fallo = false } else if (datos == null) fallo = true
        cargando = false
        refrescando = false
    }
    val moneda = datos?.moneda ?: ctx.monedaDeSede(sede)
    val dinero: (Double) -> String = { formatearDinero(it, moneda) }

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(c.navyDark)
                        .padding(horizontal = Sania.dim.xl, vertical = Sania.dim.lg),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "← Volver", color = c.sobreNavy, fontSize = Sania.txt.pequeno,
                            modifier = Modifier.clip(RoundedCornerShape(Sania.shape.sm.dp))
                                .clickable { onSalir() }.padding(vertical = 2.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text("💸 Deudores", color = c.sobreNavy, fontSize = Sania.txt.subtitulo, fontWeight = FontWeight.Bold)
                        ChipSede(Modifier.padding(top = 4.dp))
                    }
                }
                PullToRefreshBox(
                    isRefreshing = refrescando,
                    onRefresh = { refrescando = true; intento++ },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
                        verticalArrangement = Arrangement.spacedBy(Sania.dim.sm),
                    ) {
                        item(key = "vistas") { FilaVistasReportes(ctx, VistaReportes.Deudores, onVista) }
                        val d = datos
                        when {
                            cargando && d == null -> item(key = "cargando") {
                                Box(Modifier.fillMaxWidth().padding(Sania.dim.xl), Alignment.Center) { CircularProgressIndicator(color = c.navy) }
                            }
                            d == null || fallo && d.deudores.lista.isEmpty() -> item(key = "error") {
                                Text("No se pudo leer quién debe. Desliza hacia abajo para reintentar.", color = c.textoSuave, fontSize = Sania.txt.pequeno)
                            }
                            d.deudores.pacientes == 0 -> item(key = "nadie") {
                                Text("🙌 Nadie debe. Todo cobrado.", color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(vertical = Sania.dim.lg))
                            }
                            else -> {
                                item(key = "total") {
                                    Column(Modifier.fillMaxWidth().tarjeta().padding(Sania.dim.lg)) {
                                        Text("Te deben", color = c.textoSuave, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(dinero(d.deudores.total), color = c.error, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${d.deudores.pacientes} ${if (d.deudores.pacientes == 1) ctx.terminologiaPaciente.paciente else ctx.terminologiaPaciente.pacientes}" +
                                                if (d.deudores.lista.size < d.deudores.pacientes) " · se muestran los ${d.deudores.lista.size} que más deben" else "",
                                            color = c.textoSuave, fontSize = 12.sp,
                                        )
                                    }
                                }
                                items(d.deudores.lista, key = { it.pacienteId }) { f ->
                                    Row(
                                        Modifier.fillMaxWidth().tarjeta().tocable {
                                            if (cargandoFicha) return@tocable
                                            cargandoFicha = true
                                            scope.launch {
                                                val p = runCatching { PacientesRepo.porId(f.pacienteId) }.getOrNull()
                                                cargandoFicha = false
                                                if (p != null) ficha = p
                                                else pe.saniape.app.ui.Toaster.error("No se pudo abrir la ficha.")
                                            }
                                        }.padding(horizontal = Sania.dim.lg, vertical = Sania.dim.md),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(f.nombre, color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${f.tratamientos} tratamiento${if (f.tratamientos == 1) "" else "s"} con saldo",
                                                color = c.textoSuave, fontSize = 12.sp)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(dinero(f.debe), color = c.error, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        item(key = "fin") { Spacer(Modifier.height(Sania.dim.xl)) }
                    }
                }
            }
            if (cargandoFicha) {
                Box(Modifier.fillMaxSize().background(c.fondo.copy(alpha = 0.6f)), Alignment.Center) {
                    CircularProgressIndicator(color = c.navy)
                }
            }
            ficha?.let { pac ->
                Box(Modifier.fillMaxSize().background(c.fondo)) {
                    pe.saniape.app.tutoriales.PantallaTutorial("Ficha") { pe.saniape.app.ui.clinica.pacientes.PantallaFichaPaciente(
                        ctx = ctx, pacienteInicial = pac,
                        // Al volver se relee: si cobró en la ficha, ya no debe.
                        onCerrar = { ficha = null; intento++ },
                    ) }
                }
            }
        }
    }
}
