package pe.saniape.app.ui.clinica.finanzas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.datetime.toLocalDateTime
import pe.saniape.app.data.staff.CajaApertura
import pe.saniape.app.data.staff.DiaCierre
import pe.saniape.app.data.staff.Finanzas
import pe.saniape.app.data.staff.FinanzasRepo
import pe.saniape.app.data.staff.SedeActiva
import pe.saniape.app.data.staff.hoyClinicaIso
import pe.saniape.app.data.staff.formatearDinero
import pe.saniape.app.data.staff.formatearTotalesPorMoneda
import pe.saniape.app.data.staff.monedaActiva
import pe.saniape.app.data.staff.monedaDeFila
import pe.saniape.app.data.staff.simboloMoneda
import pe.saniape.app.tutoriales.tourAncla
import pe.saniape.app.ui.CargandoLista
import pe.saniape.app.ui.Gestion
import pe.saniape.app.ui.Toaster
import pe.saniape.app.ui.clinica.pacientes.CajaSelectorForm
import pe.saniape.app.ui.clinica.pacientes.DialogoFecha
import pe.saniape.app.ui.clinica.pacientes.coloresCampoForm
import pe.saniape.app.ui.conIndicador
import pe.saniape.app.ui.theme.Sania

/**
 * Pestaña "Cierre de caja" (gemela de components/finanzas/CierreCaja.tsx): el
 * día, lo que entró por método, el efectivo esperado vs el contado, la
 * diferencia y la nota, y cerrar (o actualizar el cierre). Los totales que se
 * guardan los recalcula el servidor (/api/staff/caja/cierre); la diferencia que
 * se ve mientras se escribe es solo una vista previa con la misma regla.
 * Multisede: cada local cierra su cajón; en "todas las sedes" no se cierra.
 */
@Composable
internal fun TabCierre(
    /** "± Registrar retiro o ingreso de efectivo": permiso finanzas (el servidor lo vuelve a validar). */
    puedeAjustar: Boolean = false,
    /** «🧮 Cerrar mi caja» (agenda / Caja de hoy): solo el día de hoy, sin elegir fecha. */
    soloHoy: Boolean = false,
    /**
     * Quien cobra sin ver las finanzas: cerrar, no reportes (sin el listado de
     * movimientos; el servidor con alcance 'mi-caja' ya no lo manda).
     */
    sinDetalle: Boolean = false,
    /** 💸 Caja solo del mes en curso: no se eligen días de meses anteriores. */
    limitadaAlMes: Boolean = false,
    /** 🧾 Anotar vales al personal: quien cobra o ve las finanzas (el servidor lo vuelve a validar). */
    puedeVale: Boolean = false,
) {
    val c = Sania.colors
    val scope = rememberCoroutineScope()
    // "Hoy" se recalcula al volver la app al frente (puede quedar abierta de un día para otro).
    var hoy by remember { mutableStateOf(hoyClinicaIso()) }
    var fecha by remember { mutableStateOf(hoy) }
    LaunchedEffect(pe.saniape.app.ui.Reanudacion.contador) {
        val nuevo = hoyClinicaIso()
        if (nuevo != hoy) { if (fecha == hoy) fecha = nuevo; hoy = nuevo }
    }
    var dia by remember { mutableStateOf<DiaCierre?>(null) }
    var fallo by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var contado by remember { mutableStateOf("") }
    var nota by remember { mutableStateOf("") }
    var eligiendo by remember { mutableStateOf(false) }
    var verMovs by remember { mutableStateOf(false) }
    var guardando by remember { mutableStateOf(false) }
    // Ajuste de caja (retiro / ingreso de efectivo) de HOY.
    var ajusteAbierto by remember { mutableStateOf(false) }
    var ajusteTipo by remember { mutableStateOf("retiro") }
    var ajusteMonto by remember { mutableStateOf("") }
    var ajusteMotivo by remember { mutableStateOf("") }
    var guardandoAjuste by remember { mutableStateOf(false) }
    val sede by SedeActiva.estado.collectAsState()
    // "Hoy" es el de la SEDE de la caja (multipaís: otra zona horaria). Al cambiar de
    // sede se recalcula: el ajuste y el cierre solo valen para el hoy de esa sede.
    LaunchedEffect(sede.sedeId) {
        val nuevo = hoyClinicaIso()
        if (nuevo != hoy) { if (fecha == hoy) fecha = nuevo; hoy = nuevo }
    }

    // ⏰ Citas del día que siguen sin cerrar (03/12/2026, igual que la web).
    var citasAbiertas by remember { mutableStateOf<List<pe.saniape.app.data.staff.CitaParaCierre>>(emptyList()) }
    LaunchedEffect(fecha, sede.filtro, recarga) {
        citasAbiertas = pe.saniape.app.data.staff.CitasSinCerrarRepo.abiertasDelDia(fecha, sede.filtro)
    }
    LaunchedEffect(fecha, sede.filtro, sede.sedeId, recarga) {
        fallo = null; dia = null
        val (d, err) = FinanzasRepo.cierre(fecha)
        if (d == null) { fallo = err ?: "No se pudo cargar la caja."; return@LaunchedEffect }
        dia = d
        // Si el día ya se cerró, se muestra lo que se contó ESE día (no un campo
        // en blanco que invite a recontar sin querer).
        contado = d.cierre?.efectivoContado?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
        nota = d.cierre?.nota ?: ""
    }

    // Lo mismo al elegir en el selector que con «Hoy».
    fun elegirFecha(f: String) {
        val primerDia = if (limitadaAlMes)
            pe.saniape.app.data.staff.CajaMesEnCurso.primerDiaVisible(kotlinx.datetime.LocalDate.parse(hoy)).toString() else null
        when {
            f > hoy -> Toaster.error("No se puede cerrar un día que todavía no llega")
            primerDia != null && f < primerDia -> Toaster.error("Solo puedes ver la caja del mes en curso")
            else -> fecha = f
        }
    }
    if (eligiendo) DialogoFecha(
        inicial = fecha,
        onElegir = { f -> elegirFecha(f) },
        onCerrar = { eligiendo = false },
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Sania.dim.lg), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                CajaSelectorForm("📅 " + (if (fecha == hoy) "Hoy · " else "") + fechaCortaFin(fecha) + " (" + fecha + ")") { if (!soloHoy) eligiendo = true }
            }
            if (!soloHoy) {
                Spacer(Modifier.width(8.dp))
                // «Hoy» de la sede activa (la de esta caja).
                pe.saniape.app.ui.componentes.BotonAhora(
                    modo = pe.saniape.app.ui.componentes.ModoAhora.FECHA,
                    onAhora = { a -> elegirFecha(a.fecha) },
                )
            }
            val d = dia
            if (d != null) {
                Spacer(Modifier.width(8.dp))
                val (txt, fg, bg) = when {
                    !d.cerrable && d.cerradasConsolidado != null -> Triple("🔒 ${d.cerradasConsolidado} de ${sede.sedes.size} sedes", c.navy, c.chipBg)
                    d.cierre != null -> Triple("🔒 Caja cerrada", c.ok, c.okBg)
                    d.cerrable -> Triple("Sin cerrar", c.pend, c.pendBg)
                    else -> Triple("", c.textoSuave, c.fondo)
                }
                if (txt.isNotEmpty()) Text(txt, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(bg).padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }

        val d = dia
        when {
            d == null && fallo != null -> Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(fallo!!, color = c.textoSuave, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                BotonFin("Reintentar") { recarga++ }
            }
            d == null -> CargandoLista(filas = 3, conAvatar = false, conMargen = false)
            else -> {
                // Multipaís: la moneda del día es la de la sede; en "todas las sedes" con
                // varias monedas, un total por moneda (nunca se suman).
                val moneda = d.moneda ?: monedaActiva()
                val porMoneda = d.totalesPorMoneda.takeIf { it.size > 1 }
                if (porMoneda != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CifraFinTexto("Ingresos del día", formatearTotalesPorMoneda(porMoneda.map { it.moneda to it.ingresos }), c.ok, Modifier.weight(1f))
                    CifraFinTexto("Egresos del día", formatearTotalesPorMoneda(porMoneda.map { it.moneda to it.egresos }), c.error, Modifier.weight(1f))
                    CifraFinTexto("Neto", formatearTotalesPorMoneda(porMoneda.map { it.moneda to it.neto }), c.navy, Modifier.weight(1f))
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CifraFin("Ingresos del día", d.totalIngresos, c.ok, Modifier.weight(1f), moneda)
                    CifraFin("Egresos del día", d.totalEgresos, c.error, Modifier.weight(1f), moneda)
                    CifraFin("Neto", d.neto, c.navy, Modifier.weight(1f), moneda)
                }
                TarjetaFin {
                    RotuloFin("Ingresos por método de pago", modifier = Modifier.padding(bottom = 8.dp))
                    if (d.porMetodo.isEmpty()) Text("Sin ingresos este día.", color = c.textoSuave, fontSize = 12.sp)
                    d.porMetodo.forEach { (met, total) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text("${iconoMetodoFin(met)}  $met", color = c.texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text(formatearDinero(total, moneda), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                TarjetaFin(Modifier.tourAncla("caja.efectivo")) {
                    RotuloFin("Arqueo de efectivo", modifier = Modifier.padding(bottom = 8.dp))
                    // Servidor con la apertura automática: manda `esperadoMovimientos`.
                    val conApertura = d.cerrable && d.esperadoMovimientos != null
                    if (conApertura) {
                        // Días sin cerrar entre el último cierre y este: su efectivo ya va
                        // en la apertura, pero cada día cuadra solo si se cierra.
                        d.apertura?.takeIf { it.diasSinCerrar.isNotEmpty() }?.let { a ->
                            AvisoFin("⚠ " + CajaApertura.mensajeDiasSinCerrar(a.diasSinCerrar), c.pend, c.pendBg)
                            Spacer(Modifier.height(6.dp))
                        }
                        // La apertura sale sola y NO se edita: si salió o entró efectivo,
                        // eso es un ajuste con motivo.
                        d.apertura?.let { a ->
                            FilaArqueo("🔓 Apertura", CajaApertura.origenApertura(a), "🔒 " + formatearDinero(a.monto, moneda))
                        }
                        FilaArqueo("± Cobros − gastos en efectivo del día", null, formatearDinero(d.esperadoMovimientos ?: 0.0, moneda))
                        d.ajustes.forEach { a ->
                            val hora = a.createdAt?.let { horaFin(it) }
                            val sub = listOfNotNull(hora, a.creadoPorNombre).joinToString(" · ") +
                                (if (a.despuesDelCierre) " · después del cierre (va a la apertura de mañana)" else "")
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text((if (a.monto < 0) "↘ " else "↗ ") + CajaApertura.etiquetaAjuste(a.monto) + ": " + a.motivo,
                                        color = if (a.despuesDelCierre) c.textoSuave else c.texto, fontSize = 12.sp)
                                    if (sub.isNotBlank()) Text(sub, color = c.textoSuave, fontSize = 10.sp)
                                }
                                Text((if (a.monto < 0) "−" else "+") + formatearDinero(kotlin.math.abs(a.monto), moneda),
                                    color = if (a.monto < 0) c.error else c.ok, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        // ± Retiro / ingreso: solo HOY, sin un cierre posterior, con la base lista y permiso finanzas.
                        if (puedeAjustar && fecha == hoy && d.cierrePosterior == null && d.ajustesDisponibles) {
                            if (!ajusteAbierto) {
                                Text("± Registrar retiro o ingreso de efectivo", color = c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                        .clickable { ajusteAbierto = true }.padding(vertical = 4.dp))
                            } else {
                                Column(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(Sania.shape.sm.dp))
                                        .background(c.fondo).padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("retiro" to "Retiro de efectivo", "ingreso" to "Ingreso de efectivo").forEach { (v, t) ->
                                            val activo = ajusteTipo == v
                                            Text(t, color = if (activo) c.sobreNavy else c.navy, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                                                    .background(if (activo) c.navy else c.chipBg)
                                                    .clickable { ajusteTipo = v }.padding(horizontal = 12.dp, vertical = 7.dp))
                                        }
                                    }
                                    OutlinedTextField(
                                        colors = coloresCampoForm(), value = ajusteMonto,
                                        onValueChange = { ajusteMonto = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(12) },
                                        placeholder = { Text("0.00", color = c.textoSuave) }, singleLine = true,
                                        label = { Text("Monto (${simboloMoneda(moneda)})") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    OutlinedTextField(
                                        colors = coloresCampoForm(), value = ajusteMotivo, onValueChange = { ajusteMotivo = it.take(300) },
                                        placeholder = { Text(if (ajusteTipo == "retiro") "Motivo (ej. depósito al banco)" else "Motivo (ej. fondo de cambio)", color = c.textoSuave) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text("Queda registrado con tu nombre y no se puede borrar.", color = c.textoSuave, fontSize = 11.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BotonFin("Cancelar", Modifier.weight(1f), color = c.textoSuave, habilitado = !guardandoAjuste) { ajusteAbierto = false }
                                        BotonFin(if (guardandoAjuste) "Guardando…" else "Registrar", Modifier.weight(1f), habilitado = !guardandoAjuste) {
                                            val monto = Finanzas.parsearMonto(ajusteMonto)
                                            CajaApertura.validarAjuste(monto, ajusteMotivo)?.let { Toaster.error(it); return@BotonFin }
                                            guardandoAjuste = true
                                            scope.launch {
                                                val r = conIndicador(Gestion.GUARDANDO) { FinanzasRepo.ajusteCaja(ajusteTipo, monto!!, ajusteMotivo) }
                                                guardandoAjuste = false
                                                if (r.ok) {
                                                    Toaster.exito(if (ajusteTipo == "retiro") "Retiro registrado" else "Ingreso de efectivo registrado")
                                                    ajusteAbierto = false; ajusteMonto = ""; ajusteMotivo = ""
                                                    recarga++
                                                } else if (r.sinRed) {
                                                    // La respuesta se perdió: el ajuste PUDO entrar. Se relee la caja
                                                    // y el formulario se cierra (no queda listo para reenviarlo a ciegas).
                                                    Toaster.error("Sin conexión: puede haber entrado. Revisa la lista antes de repetir.")
                                                    ajusteAbierto = false
                                                    recarga++
                                                } else Toaster.error(r.error ?: "No se pudo registrar el ajuste")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    // 🧾 Vales al personal (INHALA 08/12): ya son gastos del día (bajan el
                    // esperado); se anotan solo hoy y con la caja abierta.
                    if (d.cerrable) SeccionVales(
                        fecha = fecha, sedeId = sede.filtro?.sedeId, moneda = moneda,
                        puedeAnotar = puedeVale && fecha == hoy && d.cierre == null && d.cierrePosterior == null,
                        recarga = recarga, onAnotado = { recarga++ },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("💵 Efectivo esperado en caja", color = c.texto, fontSize = 13.sp)
                            Text(CajaApertura.rotuloEsperado(conApertura, d.totalAjustes != 0.0), color = c.textoSuave, fontSize = 11.sp)
                        }
                        Text(formatearDinero(d.esperado, moneda), color = c.texto, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    val contadoNum = Finanzas.parsearMonto(contado)
                    if (d.cerrable) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Efectivo contado", color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            OutlinedTextField(
                                colors = coloresCampoForm(), value = contado,
                                onValueChange = { contado = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } },
                                placeholder = { Text("0.00", color = c.textoSuave) }, singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(130.dp),
                            )
                        }
                    }
                    // La vista previa es lo que se GUARDARÍA al cerrar o recontar (la apertura de
                    // ahora y todos los ajustes del día); con el día cerrado y ajustes posteriores,
                    // se muestran los dos: lo guardado y lo que daría recontar.
                    val esperadoAlGuardar = d.esperadoAlActualizar ?: d.esperado
                    val recuentoCambia = CajaApertura.recuentoCambia(d.cierre != null, d.cerrable, d.esperado, d.esperadoAlActualizar)
                    if (recuentoCambia) d.cierre?.let { ci ->
                        val guardado = Finanzas.compararArqueo(d.esperado, ci.efectivoContado, moneda)
                        Spacer(Modifier.height(6.dp))
                        Text("Cierre guardado: ${guardado.mensaje.lowercase()}. Si actualizas el cierre, los ajustes posteriores al cierre entran en el arqueo de este día: esperado ${formatearDinero(esperadoAlGuardar, moneda)}.",
                            color = c.textoSuave, fontSize = 11.sp)
                    }
                    val arqueo = contadoNum?.let { Finanzas.compararArqueo(esperadoAlGuardar, it, moneda) }
                    if (arqueo != null) {
                        Spacer(Modifier.height(8.dp))
                        val cuadra = arqueo.estado == Finanzas.EstadoArqueo.CUADRA
                        AvisoFin((if (cuadra) "✓ " else "⚠ ") + (if (recuentoCambia) "Al actualizar el cierre: " else "") + arqueo.mensaje,
                            if (cuadra) c.ok else c.error, if (cuadra) c.okBg else c.errorBg)
                        // La nota explica el descuadre: sin ella, un "faltan S/5" de hace dos semanas es un misterio.
                        if (!cuadra && d.cerrable) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                colors = coloresCampoForm(), value = nota, onValueChange = { nota = it.take(500) },
                                placeholder = { Text("¿Por qué no cuadra? (ej. vuelto de la Sra. Rosa)", color = c.textoSuave) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (!d.cerrable) {
                        Text("🏢 Estás viendo todas las sedes. Cada local cuenta y cierra su propio cajón: elige una sede arriba para cerrar su caja.",
                            color = c.textoSuave, fontSize = 12.sp)
                    } else if (d.cierrePosterior != null) {
                        // Ya se cerró un día posterior que abrió con lo contado antes: este no se recuenta.
                        Text("🔒 " + CajaApertura.mensajeCierrePosterior(d.cierrePosterior), color = c.textoSuave, fontSize = 12.sp)
                    } else {
                        val ahoraCaja = pe.saniape.app.data.staff.ahoraEn(null)
                        val sinCerrar = pe.saniape.app.data.staff.citasSinCerrarDelDia(citasAbiertas, fecha, hoy, ahoraCaja.hora)
                        if (sinCerrar.isNotEmpty()) {
                            androidx.compose.foundation.layout.Column(
                                Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                    .background(c.pendBg, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                            ) {
                                Text("⏰ " + pe.saniape.app.data.staff.tituloSinCerrar(sinCerrar.size, fecha, hoy),
                                    color = c.pend, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                Text(
                                    sinCerrar.take(6).joinToString(" · ") { "${pe.saniape.app.ui.hora12(it.hora ?: "")} ${it.pacienteNombre ?: "—"}" } +
                                        (if (sinCerrar.size > 6) " · y ${sinCerrar.size - 6} más" else ""),
                                    color = c.texto, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
                                )
                                Text(pe.saniape.app.data.staff.AYUDA_SIN_CERRAR, color = c.textoSuave, fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        d.cierre?.let { ci ->
                            Text("Cerrada" + (ci.cerradoAt?.let { " el " + fechaHoraFin(it) } ?: "") + (ci.nota?.let { " · $it" } ?: ""),
                                color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                        } ?: Text(
                            if (d.esperadoMovimientos != null) "Cuenta el efectivo y cierra el día. Si retiras efectivo al cerrar, regístralo antes como retiro: mañana la caja abre con lo que cuentes."
                            else "Cuenta el efectivo y cierra el día.",
                            color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp),
                        )
                        BotonFin(
                            if (guardando) "Guardando…" else if (d.cierre != null) "↻ Actualizar cierre" else "🔒 Cerrar caja del día",
                            Modifier.fillMaxWidth().tourAncla("caja.cerrar"),
                            habilitado = !guardando && contadoNum != null,
                        ) {
                            val n = contadoNum ?: return@BotonFin
                            guardando = true
                            scope.launch {
                                val r = conIndicador(Gestion.GUARDANDO) { FinanzasRepo.cerrar(fecha, n, nota, actualizar = d.cierre != null) }
                                guardando = false
                                if (r.ok) { Toaster.exito(if (d.cierre != null) "Cierre actualizado" else "Caja cerrada"); recarga++ }
                                else Toaster.error(r.error ?: "No se pudo cerrar la caja")
                            }
                        }
                    }
                }
                // 💰 Cobros de hoy (20/11/2026): la recepción sin finanzas no veía los
                // pagos que iba haciendo. Solo cobros a pacientes: quién, qué, cómo y a qué hora.
                if ((sinDetalle || d.alcance == "mi-caja") && d.cobros.isNotEmpty()) TarjetaFin {
                    RotuloFin("💰 Cobros de hoy (${d.cobros.size})")
                    Spacer(Modifier.height(6.dp))
                    d.cobros.sortedByDescending { it.createdAt ?: "" }.forEach { k ->
                        val monedaK = k.moneda ?: moneda
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(k.createdAt?.let { horaFin(it) } ?: "—", color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                            Text(iconoMetodoFin(k.metodoPago), fontSize = 12.sp)
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(k.paciente ?: k.descripcion ?: "Cobro", color = c.texto, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                if (k.paciente != null && k.descripcion != null) Text(k.descripcion, color = c.textoSuave, fontSize = 11.sp, maxLines = 1)
                            }
                            Text(formatearDinero(k.monto, monedaK), color = c.ok, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    val porMoneda = d.cobros.groupBy { it.moneda ?: moneda }
                    porMoneda.forEach { (mon, lista) ->
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text("Total cobrado", color = c.textoSuave, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(formatearDinero(lista.sumOf { it.monto }, mon), color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // Movimientos del día: si el arqueo no cuadra, se revisan aquí mismo.
                // «Cerrar mi caja» sin finanzas: no (el servidor tampoco manda el listado).
                if (!sinDetalle && d.alcance != "mi-caja") TarjetaFin {
                    Row(Modifier.fillMaxWidth().clickable { verMovs = !verMovs }, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (verMovs) "▾ " else "▸ ", color = c.textoSuave, fontSize = 12.sp)
                        RotuloFin("Movimientos del día (${d.movimientos.size})")
                    }
                    if (verMovs) {
                        Spacer(Modifier.height(6.dp))
                        if (d.movimientos.isEmpty()) Text("Sin movimientos este día.", color = c.textoSuave, fontSize = 12.sp)
                        d.movimientos.forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.createdAt?.let { horaFin(it) } ?: "—", color = c.textoSuave, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                                Text(iconoMetodoFin(m.metodoPago), fontSize = 12.sp)
                                Spacer(Modifier.width(6.dp))
                                Text(m.descripcion, color = c.texto, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                val esIn = m.tipo == "Ingreso"
                                val monedaMov = if (m.sedeId != null) monedaDeFila(m.sedeId) else moneda
                                Text((if (esIn) "+" else "−") + formatearDinero(m.monto, monedaMov).removePrefix("${simboloMoneda(monedaMov)} "), color = if (esIn) c.ok else c.error,
                                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Sania.dim.xxl))
            }
        }
    }
}

/** Una fila del arqueo: rótulo (con su aclaración en gris) y el monto a la derecha. */
@Composable
private fun FilaArqueo(rotulo: String, detalle: String?, valor: String) {
    val c = Sania.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rotulo, color = c.textoSuave, fontSize = 13.sp)
            detalle?.let { Text(it, color = c.textoSuave, fontSize = 10.sp) }
        }
        Text(valor, color = c.texto, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Timestamp (UTC) → "14:05" en la hora de la clínica. */
internal fun horaFin(ts: String): String = runCatching {
    val t = kotlinx.datetime.Instant.parse(ts).toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA)
    pe.saniape.app.data.horaEnFormato(t.hour, t.minute)
}.getOrDefault("—")

/** Timestamp (UTC) → "8 oct, 19:40" en la hora de la clínica. */
internal fun fechaHoraFin(ts: String): String = runCatching {
    val t = kotlinx.datetime.Instant.parse(ts).toLocalDateTime(pe.saniape.app.data.staff.ZONA_CLINICA)
    "${fechaCortaFin(t.date.toString())}, ${pe.saniape.app.data.horaEnFormato(t.hour, t.minute)}"
}.getOrDefault(ts)

