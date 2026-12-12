package pe.saniape.app.ui.clinica.agenda.modales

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.CitaExtrasRepo
import pe.saniape.app.data.staff.DatosSalud
import pe.saniape.app.data.staff.ResultadoSalud
import pe.saniape.app.data.staff.resumenSalud
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.theme.Sania

/**
 * 🩺 Los datos de salud del paciente, DENTRO de «Completar evaluación» (gemelo de
 * components/citas/DatosSaludEnCierre de la web, 12/12/2026): la doctora los
 * completa mientras atiende, sin salir a la ficha. Son los mismos campos que el
 * paciente declara al firmar su consentimiento, así que lo que él ya llenó llega
 * escrito. Plegado muestra lo que hay; se guarda con su propio botón, para que
 * cerrar la evaluación nunca dependa de esto. Sin permiso o sin red no aparece.
 */
@Composable
fun DatosSaludEnCierre(pacienteId: String, nombre: String?) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var salud by remember(pacienteId) { mutableStateOf<DatosSalud?>(null) }
    var ocultos by remember(pacienteId) { mutableStateOf<Set<String>>(emptySet()) }
    var abierto by remember(pacienteId) { mutableStateOf(false) }
    var sucio by remember(pacienteId) { mutableStateOf(false) }
    var guardando by remember(pacienteId) { mutableStateOf(false) }

    LaunchedEffect(pacienteId) {
        val r = CitaExtrasRepo.datosSalud(pacienteId)
        salud = r?.salud
        ocultos = r?.ocultos.orEmpty()
    }
    val d = salud ?: return
    fun cambiar(n: DatosSalud) { salud = n; sucio = true }
    val resumen = resumenSalud(d)
    val forma = RoundedCornerShape(Sania.shape.sm.dp)

    Column(
        Modifier.fillMaxWidth().padding(top = Sania.dim.md).clip(forma)
            .border(1.dp, c.borde, forma).background(c.superficie).padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().clickable { abierto = !abierto }, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("🩺 DATOS DE SALUD" + (nombre?.trim()?.split(" ")?.firstOrNull()?.let { " DE ${it.uppercase()}" } ?: ""),
                    color = c.navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(resumen ?: "Todavía no hay nada anotado.",
                    color = if (resumen != null) c.texto else c.textoSuave, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp))
            }
            Text(if (abierto) "Cerrar" else if (resumen != null) "Editar" else "Completar",
                color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
        }
        if (abierto) {
            Text("Queda en su ficha. Lo que dejes en blanco no borra lo que ya estaba.",
                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            if ("talla_peso" !in ocultos) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Talla (cm)", d.talla, Modifier.weight(1f), numero = true, activo = !guardando) { cambiar(d.copy(talla = it.take(10))) }
                    Campo("Peso (kg)", d.peso, Modifier.weight(1f), numero = true, activo = !guardando) { cambiar(d.copy(peso = it.take(10))) }
                }
            }
            Campo("Enfermedades o patologías", d.enfermedades, activo = !guardando) { cambiar(d.copy(enfermedades = it.take(500))) }
            if ("sintomas" !in ocultos) {
                Campo("Síntomas o molestias", d.sintomas, activo = !guardando) { cambiar(d.copy(sintomas = it.take(500))) }
            }
            Campo("Alergias", d.alergias, activo = !guardando) { cambiar(d.copy(alergias = it.take(300))) }
            Campo("Medicación actual", d.medicacion, activo = !guardando) { cambiar(d.copy(medicacion = it.take(300))) }
            if ("accidentes" !in ocultos) {
                Text("¿ACCIDENTES, GOLPES, CIRUGÍAS U HOSPITALIZACIÓN?", color = c.textoSuave, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Sí", "No").forEach { op ->
                        val sel = d.accidentes == op
                        Box(
                            Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                                .background(if (sel) c.navy else c.superficie)
                                .border(1.dp, if (sel) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
                                .clickable(enabled = !guardando) { cambiar(d.copy(accidentes = if (sel) "" else op)) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) { Text(op, color = if (sel) c.sobreNavy else c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                if (d.accidentes == "Sí") {
                    Campo("¿Cuál?", d.accidentesCual, activo = !guardando) { cambiar(d.copy(accidentesCual = it.take(500))) }
                    Campo("¿Cuándo y dónde?", d.accidentesCuandoDonde, activo = !guardando) { cambiar(d.copy(accidentesCuandoDonde = it.take(500))) }
                }
            }
            Spacer(Modifier.height(10.dp))
            val puede = sucio && !guardando && !d.vacio
            Box(
                Modifier.align(Alignment.End).clip(RoundedCornerShape(Sania.shape.pill.dp))
                    .background(if (puede) c.navy else c.borde)
                    .clickable(enabled = puede) {
                        guardando = true
                        scope.launch {
                            when (val r = CitaExtrasRepo.guardarDatosSalud(pacienteId, d)) {
                                is ResultadoSalud.Ok -> {
                                    salud = r.salud; sucio = false; abierto = false
                                    Toaster.exito("Datos de salud guardados en la ficha")
                                }
                                is ResultadoSalud.Error -> Toaster.error(r.mensaje)
                            }
                            guardando = false
                        }
                    }.padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(if (guardando) "Guardando…" else "Guardar en la ficha",
                    color = if (puede) c.sobreNavy else c.textoSuave, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Campo(
    etiqueta: String, valor: String, modifier: Modifier = Modifier,
    numero: Boolean = false, activo: Boolean = true, onCambio: (String) -> Unit,
) {
    val c = Sania.colors
    Column(modifier.padding(top = 8.dp)) {
        Text(etiqueta.uppercase(), color = c.textoSuave, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp))
        OutlinedTextField(
            value = valor, onValueChange = onCambio, enabled = activo,
            colors = coloresCampoForm(), singleLine = numero,
            keyboardOptions = if (numero) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
