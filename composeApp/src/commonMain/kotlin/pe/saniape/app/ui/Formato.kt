package pe.saniape.app.ui

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Una hora guardada en 24h ("HH:mm" o "HH:mm:ss") en el FORMATO DE LA CLÍNICA
 * (data/FormatoHora.kt): «2:00 p. m.» en 12 h o «14:00» en 24 h, igual que
 * horaHumana de la web. Antes decía «2:00 PM» y no seguía el ajuste (03/12/2026).
 * La BD siempre guarda 24h; esto es solo presentación.
 */
fun hora12(hora24: String?): String {
    if (hora24.isNullOrBlank()) return "—"
    return pe.saniape.app.data.horaEnFormato(hora24)
}

/**
 * Próxima hora EN PUNTO futura (en la hora de la sede activa, no la del teléfono),
 * acotada 8am–8pm. Evita que una cita/sesión nueva nazca con una hora ya pasada o
 * fuera del horario típico. Igual que proximaHora() de la web (CitaForm).
 */
fun proximaHoraEnPunto(
    ahoraInstante: Instant = Clock.System.now(),
    zona: TimeZone = pe.saniape.app.data.staff.ZONA_CLINICA,
): String {
    val ahora = ahoraInstante.toLocalDateTime(zona)
    var h = ahora.hour + (if (ahora.minute > 0) 1 else 0)
    if (h < 8) h = 8
    if (h > 20) h = 20
    return "${h.toString().padStart(2, '0')}:00"
}
/**
 * El nombre con el que saludar a alguien, saltándose el título profesional.
 *
 * Las clínicas guardan a su gente como "Lic. Fisio Prueba" o "Dra. Ana Quispe",
 * y quedarse con la primera palabra saludaba "Hola, Lic. 👋" — que no es el
 * nombre de nadie. Pasaba con casi todos los profesionales, porque casi todos se
 * registran con título.
 *
 * Si tras quitar títulos no queda nada (alguien guardado solo como "Dr."), se
 * devuelve null y quien llama saluda sin nombre: mejor "Hola 👋" que un saludo
 * con una abreviatura.
 */
fun nombreDeSaludo(nombreCompleto: String?): String? {
    val partes = nombreCompleto?.trim()?.split(" ")?.filter { it.isNotBlank() } ?: return null
    // Con y sin punto: se escribe de las dos formas. En minúsculas para comparar.
    val titulos = setOf(
        "lic", "lic.", "licenciado", "licenciada",
        "dr", "dr.", "dra", "dra.", "doctor", "doctora",
        "mg", "mg.", "mgtr", "mtro", "mtra",
        "tec", "tec.", "tecnico", "técnico",
        "sr", "sr.", "sra", "sra.", "srta", "srta.",
        "esp", "esp.", "prof", "prof.",
    )
    return partes.firstOrNull { it.lowercase() !in titulos }
}
