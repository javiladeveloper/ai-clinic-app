package pe.saniape.app.ui

import androidx.compose.runtime.mutableStateOf

/**
 * La campaña de Meta que se quiere activar porque alguien tocó el aviso
 * «Tu campaña … está corriendo en Meta y Sani no la ofrece» (01/12/2026).
 *
 * Mismo patrón que [CitaPendienteDeAbrir]: el push puede llegar con la app cerrada
 * (MainActivity) o abierta (onNewIntent) y los dos caminos terminan en Campañas con
 * el formulario de ESA campaña prellenado. Se limpia al consumirlo.
 */
object CampaniaMetaPendiente {
    private val estado = mutableStateOf<String?>(null)

    /** El aviso trae `/campanias?meta=<id>`: se guarda el id de la campaña de Meta. */
    fun pedirDesdeUrl(url: String?) {
        idDeUrl(url)?.let { estado.value = it }
    }

    val actual: String? get() = estado.value

    fun consumir() { estado.value = null }

    /** `/campanias?meta=120257…` → `120257…` (o null si la ruta es otra). */
    fun idDeUrl(url: String?): String? =
        url?.let { Regex("^/campanias\\?meta=(\\d{6,30})$").find(it)?.groupValues?.get(1) }
}
