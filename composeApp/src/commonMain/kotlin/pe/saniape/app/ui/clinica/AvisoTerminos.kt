package pe.saniape.app.ui.clinica

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import pe.saniape.app.data.Supabase
import pe.saniape.app.data.staff.EstadoTerminos
import pe.saniape.app.data.staff.LegalRepo
import pe.saniape.app.ui.theme.Sania

/**
 * 📜 Aviso en el Inicio para el Admin cuando su clínica no aceptó la versión actual de los
 * términos (07/12/2026, gemelo de components/legal/AvisoTerminos.tsx). «✓ Acepto» deja la
 * constancia (versión, usuario, fecha) y el aviso se va. No bloquea nada.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvisoTerminos(e: EstadoTerminos, onAceptado: () -> Unit) {
    val c = Sania.colors
    val acciones = pe.saniape.app.ui.recordarAcciones()
    val scope = rememberCoroutineScope()
    var enviando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(16.dp)).padding(16.dp),
    ) {
        Text("📜 Actualizamos los términos de Sania", color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Versión ${e.version}, del ${e.fecha}. Ahora explican qué hace Sania en cada módulo y cómo cuidamos " +
                "los datos de tus pacientes. Revísalos y acéptalos para dejar constancia:",
            color = c.textoSuave, fontSize = 13.sp, lineHeight = 18.sp,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                "Términos" to "/terminos", "Condiciones por módulo" to "/terminos/modulos",
                "Encargo de datos" to "/encargo-de-datos", "Privacidad" to "/privacidad",
            ).forEach { (t, ruta) ->
                Text(t, color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { acciones.abrirUrl("${Supabase.SITE_URL}$ruta") }.padding(vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).background(c.navy)
                .clickable(enabled = !enviando) {
                    enviando = true; error = null
                    scope.launch {
                        val r = LegalRepo.aceptar()
                        enviando = false
                        if (r == null) onAceptado() else error = r
                    }
                }.padding(horizontal = 16.dp, vertical = 11.dp),
        ) { Text(if (enviando) "Registrando…" else "✓ Acepto los términos", color = c.sobreNavy, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        error?.let { Text(it, color = c.error, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
    }
}
