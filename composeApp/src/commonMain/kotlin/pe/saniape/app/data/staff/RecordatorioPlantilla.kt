package pe.saniape.app.data.staff

/**
 * La plantilla del recordatorio de cita y sus horarios (02/12/2026, gemela de
 * lib/recordatorio-plantilla.ts y lib/recordatorio-momento.ts de la web).
 *
 * Jonathan: «texto fijo de Sania por defecto, pero con posibilidad que ellos
 * puedan editar» y «una sección para que puedan configurar a qué hora se hacen
 * los recordatorios». La validación del texto propio la hace el servidor (la
 * misma regla que la web); aquí solo lo que la pantalla necesita mostrar.
 */
object RecordatorioPlantilla {
    /** Las variables que puede llevar el texto, con el nombre que ve la clínica. */
    val VARIABLES = listOf(
        "nombre" to "Nombre del paciente",
        "clinica" to "Nombre de la clínica",
        "fecha" to "Fecha de la cita",
        "hora" to "Hora de la cita",
    )
    val BOTONES = listOf("Confirmo", "Reprogramar")
    const val MAX_TEXTO = 550

    val HORAS_VISPERA = listOf(16, 17, 18, 19, 20)
    val HORAS_ANTES = listOf(1, 2, 3)

    fun etiquetaVispera(h: Int): String = "${h - 12}:00 p. m."
    fun etiquetaAntes(h: Int): String = if (h == 1) "1 hora antes" else "$h horas antes"

    private fun normalizar(crudo: String): String? {
        val k = crudo.trim().lowercase().replace('í', 'i').replace('á', 'a')
        return when (k) {
            "nombre", "paciente" -> "nombre"
            "clinica", "centro" -> "clinica"
            "fecha", "dia" -> "fecha"
            "hora" -> "hora"
            else -> null
        }
    }

    /** El texto con las variables puestas, como lo lee el paciente (sin «p. m..»). */
    fun vista(texto: String, valores: Map<String, String>): String =
        Regex("""\{([^{}]*)\}(\.?)""").replace(texto) { m ->
            val clave = normalizar(m.groupValues[1]) ?: return@replace m.value
            val valor = (valores[clave] ?: "").trim()
            val punto = m.groupValues[2]
            if (punto.isNotEmpty() && valor.endsWith(".")) valor else valor + punto
        }

    /** Cuántos mensajes puede recibir un paciente por cita (Meta cobra cada uno). */
    fun mensajesPorCita(vispera: Boolean, manana: Boolean, previo: Boolean, alAgendar: Boolean = false): Int =
        listOf(vispera, manana, previo, alAgendar).count { it }

    /** El estado en Meta, en palabras de la clínica. */
    fun estadoLegible(estado: String?): String = when (estado) {
        "aprobada" -> "✅ Aprobada por Meta"
        "revision" -> "⏳ En revisión de Meta"
        "rechazada" -> "❌ Rechazada por Meta"
        "marketing" -> "⚠ Meta la tomó como publicidad"
        else -> "Aún no enviada a Meta"
    }
}
