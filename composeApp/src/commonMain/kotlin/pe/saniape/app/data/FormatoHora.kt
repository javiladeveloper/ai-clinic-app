package pe.saniape.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * FORMATO DE HORA de la clínica (03/12/2026). Gemelo de lib/formato-hora.ts de la web.
 *
 * «Debemos uniformizar la hora… si usamos 24h o 12h… configurable… y que esté en
 * todos lados». La clínica lo elige en la web (Configuración → Operación) y llega
 * en /api/staff/contexto como `formatoHora`. StaffContextoRepo lo fija al cargar el
 * contexto. Es estado de Compose: si cambia, las pantallas se vuelven a pintar.
 *
 * Sin el campo (servidor viejo) o en el portal del paciente: 12 h, lo de siempre.
 * Lo que se GUARDA no cambia: siempre "HH:MM" en 24 h.
 */
object FormatoHora {
    const val DOCE = "12h"
    const val VEINTICUATRO = "24h"

    var actual: String by mutableStateOf(DOCE)
        private set

    val es24: Boolean get() = actual == VEINTICUATRO

    /** Lo desconocido o vacío = 12 h. */
    fun leer(valor: String?): String = if (valor == VEINTICUATRO) VEINTICUATRO else DOCE

    fun fijar(valor: String?) {
        val f = leer(valor)
        if (f != actual) actual = f
    }
}

/** 19, 30 → «7:30 p. m.» (12 h) o «19:30» (24 h). */
fun horaEnFormato(h24: Int, minuto: Int, formato: String = FormatoHora.actual): String {
    val h = ((h24 % 24) + 24) % 24
    val mm = minuto.toString().padStart(2, '0')
    if (formato == FormatoHora.VEINTICUATRO) return "${h.toString().padStart(2, '0')}:$mm"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12:$mm ${if (h < 12) "a. m." else "p. m."}"
}

/** "HH:MM" / "HH:MM:SS" → en el formato de la clínica; lo que no es hora vuelve tal cual. */
fun horaEnFormato(hora24: String, formato: String = FormatoHora.actual): String {
    val partes = hora24.trim().split(":")
    val h = partes.getOrNull(0)?.toIntOrNull() ?: return hora24.take(5)
    val m = partes.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0
    return horaEnFormato(h, m, formato)
}
