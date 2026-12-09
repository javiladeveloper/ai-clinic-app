package pe.saniape.app.data.staff

/**
 * Autocompletar la razón social al tipear el RUC (Ajustes → Perfil comercial).
 * La ficha sale de FacturacionSunatRepo.ruc (SUNAT vía Norac). Gemela de
 * app/(app)/configuracion/page.tsx → cambiarRuc.
 */
object RucSunat {
    /** Mismo cálculo que la web (lib/facturacion-norac.ts → rucValido): prefijo y dígito verificador. */
    fun valido(ruc: String): Boolean {
        if (!Regex("^(10|15|17|20)[0-9]{9}$").matches(ruc)) return false
        val pesos = intArrayOf(5, 4, 3, 2, 7, 6, 5, 4, 3, 2)
        val suma = pesos.indices.sumOf { pesos[it] * (ruc[it] - '0') }
        return (11 - suma % 11) % 10 == ruc[10] - '0'
    }

    /** El RUC a consultar: solo en Perú y con los 11 dígitos escritos; si no, null. */
    fun paraConsultar(texto: String, pais: String): String? =
        texto.trim().takeIf { pais == "PE" && it.length == 11 && it.all(Char::isDigit) }

    /** Baja, suspendido o no habido: se avisa antes de facturar. */
    fun conAlerta(f: FichaRuc): Boolean {
        val estado = f.estado.orEmpty().trim()
        val condicion = f.condicion.orEmpty().trim()
        return (estado.isNotEmpty() && !estado.equals("ACTIVO", ignoreCase = true)) ||
            (condicion.isNotEmpty() && !condicion.equals("HABIDO", ignoreCase = true))
    }
}
