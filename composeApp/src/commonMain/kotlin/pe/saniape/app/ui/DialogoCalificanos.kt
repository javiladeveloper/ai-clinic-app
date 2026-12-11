package pe.saniape.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.staff.COMENTARIO_CALIFICACION_MAX
import pe.saniape.app.data.staff.CalificacionRepo
import pe.saniape.app.data.staff.calificacionLista
import pe.saniape.app.ui.theme.Sania

/**
 * «¿Cómo te va con Sania?»: estrellas para el software, estrellas para el
 * soporte y un comentario. Sale sola cada tanto (lo decide el servidor, ver
 * [CalificacionRepo]). Cerrarla sin responder la pospone una semana.
 */
@Composable
fun DialogoCalificanos(onCerrar: () -> Unit) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    var software by remember { mutableIntStateOf(0) }
    var soporte by remember { mutableIntStateOf(0) }
    var comentario by remember { mutableStateOf("") }
    var enviando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val omitir = {
        if (!enviando) {
            // Se avisa al servidor sin hacer esperar a la persona.
            scope.launch { CalificacionRepo.omitir() }
            onCerrar()
        }
    }

    DialogoConTeclado(onDismissRequest = omitir) {
        Column(
            Modifier
                .padding(horizontal = Sania.dim.lg)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Sania.shape.md.dp))
                .background(c.superficie)
                .verticalScroll(rememberScrollState())
                .padding(Sania.dim.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "¿Cómo te va con Sania?",
                color = c.texto, fontSize = Sania.txt.seccion, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Sania.dim.xs))
            Text(
                "Tu opinión nos ayuda a mejorar. Solo la ve el equipo de Sania.",
                color = c.textoSuave, fontSize = Sania.txt.pequeno, textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(Sania.dim.lg))
            FilaEstrellas("El software", valor = software, onCambiar = { software = it; error = null })
            Spacer(Modifier.height(Sania.dim.md))
            FilaEstrellas(
                "El soporte que recibes", valor = soporte,
                // Tocar la misma estrella la quita: hay quien nunca le escribió a soporte.
                onCambiar = { soporte = if (soporte == it) 0 else it },
                ayuda = "Si nunca le escribiste a soporte, déjalo vacío.",
            )

            Spacer(Modifier.height(Sania.dim.lg))
            OutlinedTextField(
                value = comentario,
                onValueChange = { comentario = it.take(COMENTARIO_CALIFICACION_MAX) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                placeholder = { Text("¿Qué te parece el software y el soporte? (opcional)", color = c.textoSuave, fontSize = Sania.txt.pequeno) },
                minLines = 3, maxLines = 6,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.navy, unfocusedBorderColor = c.borde,
                    focusedTextColor = c.texto, unfocusedTextColor = c.texto, cursorColor = c.navy,
                ),
            )

            error?.let {
                Spacer(Modifier.height(Sania.dim.sm))
                Text(it, color = c.error, fontSize = Sania.txt.pequeno, textAlign = TextAlign.Center)
            }

            Spacer(Modifier.height(Sania.dim.lg))
            val lista = calificacionLista(software, soporte) && !enviando
            Text(
                if (enviando) "Enviando…" else "Enviar",
                color = c.sobreNavy, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .background(if (lista) c.navy else c.borde)
                    .clickable(enabled = lista, role = Role.Button) {
                        enviando = true
                        scope.launch {
                            val fallo = CalificacionRepo.enviar(software, soporte, comentario)
                            enviando = false
                            if (fallo == null) { Toaster.exito("¡Gracias por tu opinión!"); onCerrar() } else error = fallo
                        }
                    }
                    .padding(vertical = Sania.dim.md),
            )
            if (software == 0) {
                Spacer(Modifier.height(Sania.dim.xs))
                Text("Elige las estrellas del software para enviar.", color = c.textoSuave, fontSize = Sania.txt.pequeno)
            }
            Spacer(Modifier.height(Sania.dim.sm))
            Text(
                "Ahora no",
                color = c.textoSuave, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Sania.shape.sm.dp))
                    .clickable(enabled = !enviando, role = Role.Button) { omitir() }
                    .padding(vertical = Sania.dim.sm),
            )
        }
    }
}

@Composable
private fun FilaEstrellas(titulo: String, valor: Int, onCambiar: (Int) -> Unit, ayuda: String? = null) {
    val c = Sania.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(titulo, color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(Sania.dim.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            for (n in 1..5) {
                Text(
                    if (n <= valor) "★" else "☆",
                    color = if (n <= valor) c.pend else c.textoSuave,
                    fontSize = 34.sp, textAlign = TextAlign.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onCambiar(n) }
                        .semantics { contentDescription = "$titulo: $n de 5 estrellas" },
                )
            }
        }
        ayuda?.let { Text(it, color = c.textoSuave, fontSize = Sania.txt.pequeno, textAlign = TextAlign.Center) }
    }
}
