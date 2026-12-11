package pe.saniape.app.data

/**
 * Reseña en Play Store / App Store (la ventana NATIVA de la tienda).
 *
 * La dibuja la tienda: no se puede personalizar, la app no se entera de qué
 * puso la persona, y la tienda decide si la muestra (limita cuántas veces al
 * año). Por eso aquí solo se elige un BUEN MOMENTO para pedirla:
 *
 *  - después de varias cosas que salieron bien (avisos de éxito), no al abrir;
 *  - no antes de una semana usando la app;
 *  - a lo más una vez cada [DIAS_ENTRE_RESENAS] días;
 *  - nunca pegada a nuestra encuesta «Califícanos»: Google pide no hacer
 *    preguntas de opinión justo antes de su ventana, así que van separadas por
 *    al menos [DIAS_LEJOS_DE_ENCUESTA] días y nunca en la misma sesión.
 *
 * El estado vive en las preferencias del teléfono (no es dato de la clínica).
 */
object ResenaTienda {
    const val MOMENTOS_NECESARIOS = 15
    const val DIAS_DE_USO = 7
    const val DIAS_ENTRE_RESENAS = 120
    const val DIAS_LEJOS_DE_ENCUESTA = 7

    private const val DIA_MS = 86_400_000L
    private const val K_MOMENTOS = "resena_momentos"
    private const val K_PRIMERO = "resena_primer_momento"
    private const val K_ULTIMA = "resena_ultima"
    private const val K_ENCUESTA = "resena_encuesta_mostrada"

    /** Lo pone cada plataforma (Android: In-App Review; iOS: StoreKit). null = no hay tienda. */
    var lanzador: (() -> Unit)? = null

    /** En esta sesión ya se mostró nuestra encuesta: la tienda espera a otro día. */
    private var encuestaEnEstaSesion = false

    /** Regla pura (para probarla): ¿se pide la reseña ahora? */
    fun debePedir(
        momentos: Int, primerMomentoMs: Long?, ultimaResenaMs: Long?, encuestaMs: Long?,
        ahoraMs: Long, encuestaEnEstaSesion: Boolean,
    ): Boolean {
        if (encuestaEnEstaSesion) return false
        if (momentos < MOMENTOS_NECESARIOS) return false
        if (primerMomentoMs == null || ahoraMs - primerMomentoMs < DIAS_DE_USO * DIA_MS) return false
        if (ultimaResenaMs != null && ahoraMs - ultimaResenaMs < DIAS_ENTRE_RESENAS * DIA_MS) return false
        if (encuestaMs != null && ahoraMs - encuestaMs < DIAS_LEJOS_DE_ENCUESTA * DIA_MS) return false
        return true
    }

    private fun leer(k: String): Long? = Preferencias.texto(k)?.toLongOrNull()

    /** Nuestra encuesta se acaba de mostrar: se anota para no pegarle la de la tienda. */
    fun encuestaMostrada(ahoraMs: Long) {
        encuestaEnEstaSesion = true
        Preferencias.setTexto(K_ENCUESTA, ahoraMs.toString())
    }

    /**
     * Algo salió bien (se guardó, se completó). Cuenta el momento y devuelve true
     * si ESTE es un buen momento para pedir la reseña; quien llama espera a que
     * pase el aviso y recién entonces llama a [pedir].
     */
    fun momentoFeliz(ahoraMs: Long): Boolean {
        if (lanzador == null) return false
        val momentos = (leer(K_MOMENTOS)?.toInt() ?: 0) + 1
        Preferencias.setTexto(K_MOMENTOS, momentos.toString())
        if (leer(K_PRIMERO) == null) Preferencias.setTexto(K_PRIMERO, ahoraMs.toString())
        return debePedir(momentos, leer(K_PRIMERO), leer(K_ULTIMA), leer(K_ENCUESTA), ahoraMs, encuestaEnEstaSesion)
    }

    /** Pide la ventana de la tienda y reinicia la cuenta. Nunca lanza. */
    fun pedir(ahoraMs: Long) {
        Preferencias.setTexto(K_ULTIMA, ahoraMs.toString())
        Preferencias.setTexto(K_MOMENTOS, "0")
        runCatching { lanzador?.invoke() }
    }
}
