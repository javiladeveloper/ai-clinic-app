package pe.saniape.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * La app es SOLO para clínicas (decisión 14/12/2026). Un paciente que había
 * entrado con Google en una versión anterior conserva su sesión: en vez del
 * portal ve dónde está ahora su información y puede cerrar sesión.
 */
@Composable
fun PantallaSoloClinicas(onCerrarSesion: () -> Unit) {
    val acciones = recordarAcciones()
    Surface(color = Sand, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LogoSania(size = 64.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                "Esta app ahora es solo para clínicas",
                color = Navy, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Tus citas, resultados, recetas y pagos siguen disponibles en la web, con la misma cuenta de Google.",
                color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "saniape.com/portal",
                color = Navy, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = if (pe.saniape.app.data.permiteEnlacesDePago)
                    Modifier.clickable { acciones.abrirUrl("https://www.saniape.com/portal") }
                else Modifier,
            )
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onCerrarSesion,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Navy, contentColor = Blanco),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("Cerrar sesión", fontWeight = FontWeight.Bold)
            }
        }
    }
}
