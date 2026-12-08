package pe.saniape.app.ui.clinica.pacientes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.PacientesRepo
import pe.saniape.app.data.staff.etiquetaParaLote
import pe.saniape.app.data.staff.mensajeEtiquetarLote
import pe.saniape.app.ui.Gestion
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.conIndicador
import pe.saniape.app.ui.theme.Sania

// 🏷️ ETIQUETAR EN LOTE (INHALA, 07/12/2026; gemelo de components/pacientes/EtiquetarLote.tsx):
// «que no tenga que obligar ir a la ficha del paciente para colocarle el tag». En la lista se
// marcan fichas (o todas las del filtro) y se les pone o quita una etiqueta de una vez.

/** La barra mientras se marca: cuántos van, marcar todos los del filtro, etiquetar y salir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BarraEtiquetarLote(
    marcados: Int,
    enFiltro: Int,
    terminoPacientes: String,
    onMarcarFiltro: () -> Unit,
    onEtiquetar: () -> Unit,
    onSalir: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Sania.colors
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.chipBg).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            if (marcados == 0) "Toca a $terminoPacientes para marcarlos y ponerles una etiqueta."
            else "$marcados ${if (marcados == 1) "marcado" else "marcados"}",
            color = c.texto, fontSize = 13.sp, fontWeight = if (marcados == 0) FontWeight.Normal else FontWeight.Bold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (enFiltro > 0 && marcados < enFiltro)
                BotonBarra(if (enFiltro == 1) "Marcar el único de la lista" else "Marcar los $enFiltro de la lista", primario = false, onClick = onMarcarFiltro)
            if (marcados > 0) BotonBarra("🏷️ Etiquetar", primario = true, onClick = onEtiquetar)
            BotonBarra(if (marcados > 0) "Quitar selección" else "Cancelar", primario = false, onClick = onSalir)
        }
    }
}

@Composable
private fun BotonBarra(texto: String, primario: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Text(texto, color = if (primario) c.sobreNavy else c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
            .background(if (primario) c.navy else c.superficie)
            .border(1.dp, c.navy, RoundedCornerShape(Sania.shape.pill.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

/**
 * «🏷️ Etiquetar»: poner o quitar UNA etiqueta (nueva o de las que ya usa la clínica) a los
 * [ids]. Escribe por la RPC etiquetar_pacientes; [onListo] recibe la etiqueta guardada.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DialogoEtiquetarLote(
    ids: Set<String>,
    onCerrar: () -> Unit,
    /** [completo] = falso si se cortó a mitad: lo que entró, entró; la lista se relee. */
    onListo: (etiqueta: String, quitar: Boolean, completo: Boolean) -> Unit,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var quitar by remember { mutableStateOf(false) }
    var texto by remember { mutableStateOf("") }
    var guardando by remember { mutableStateOf(false) }
    var conocidas by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) { conocidas = PacientesRepo.etiquetasClinica() }
    val etiqueta = etiquetaParaLote(texto, conocidas)
    val quien = "${ids.size} ${if (ids.size == 1) "paciente" else "pacientes"}"

    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!guardando) onCerrar() }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.superficie).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("🏷️ Etiquetar", color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(false to "Poner etiqueta", true to "Quitar etiqueta").forEach { (q, t) ->
                    val activo = quitar == q
                    Text(t, color = if (activo) c.sobreNavy else c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .background(if (activo) c.navy else c.chipBg)
                            .clickable(enabled = !guardando) { quitar = q }.padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
            OutlinedTextField(
                colors = coloresCampoForm(), value = texto, onValueChange = { texto = it.take(40) },
                label = { Text(if (quitar) "Etiqueta a quitar" else "Etiqueta (nueva o una que ya usas)") },
                placeholder = { Text("Ej.: Paquete mix", color = c.textoSuave) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (etiqueta != null && texto.trim().isNotEmpty() && etiqueta != texto.trim())
                Text("Se guarda como «$etiqueta».", color = c.textoSuave, fontSize = 11.sp)
            if (conocidas.isNotEmpty()) {
                Text("Las que ya usas", color = c.textoSuave, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        conocidas.take(24).forEach { e -> ChipEtiqueta(e, onQuitar = null, icono = false, onElegir = { texto = e }) }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Cancelar", color = c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !guardando) { onCerrar() }.padding(10.dp))
                val listo = etiqueta != null && !guardando
                Text(
                    when {
                        guardando -> "Guardando…"
                        etiqueta == null -> "Escribe o elige una"
                        quitar -> "Quitar «$etiqueta» a $quien"
                        else -> "Poner «$etiqueta» a $quien"
                    },
                    color = if (listo) c.sobreNavy else c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                        .background(if (!listo) c.borde else if (quitar) c.error else c.navy)
                        .clickable(enabled = listo) {
                            val e = etiqueta ?: return@clickable
                            guardando = true
                            scope.launch {
                                val (cambiados, ok) = conIndicador(Gestion.GUARDANDO) { PacientesRepo.etiquetarLote(ids.toList(), e, quitar) }
                                guardando = false
                                if (!ok) {
                                    Toaster.error(if (cambiados > 0) "Se actualizaron $cambiados y luego falló. Inténtalo de nuevo."
                                        else "No se pudo guardar la etiqueta. Inténtalo de nuevo.")
                                    // Lo que alcanzó a entrar ya está en la base: la lista se relee.
                                    if (cambiados > 0) onListo(e, quitar, false)
                                    return@launch
                                }
                                Toaster.exito(mensajeEtiquetarLote(quitar, e, cambiados, ids.size))
                                onListo(e, quitar, true)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}
