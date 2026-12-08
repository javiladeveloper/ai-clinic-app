package pe.saniape.app.ui.clinica.pacientes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import pe.saniape.app.ui.theme.tocable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.saniape.app.data.staff.ContextoStaff
import pe.saniape.app.data.staff.PacienteStaff
import pe.saniape.app.ui.theme.EstadosColor
import pe.saniape.app.ui.CargandoLista
import pe.saniape.app.ui.theme.Sania
import pe.saniape.app.tutoriales.tourAncla

private val ESTADOS = listOf("Nuevo", "Consultado", "Evaluado", "En tratamiento", "Alta")

/**
 * Lista de pacientes del staff. Búsqueda + filtro de estado, semáforo (flag),
 * progreso de tratamiento y contacto (DNI/teléfono solo si es gestor). Tocar abre
 * la ficha. Respeta scope del profesional vinculado.
 */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PantallaPacientes(
    ctx: ContextoStaff,
    onAbrirFicha: (PacienteStaff) -> Unit,
    // Cambia en cada vuelta de la ficha: la lista se pone al día (el progreso de
    // sesiones cambió) sin pull-to-refresh — solo lo que hace falta (ver alVolverDeFicha).
    vueltaDeFicha: VueltaDeFicha? = null,
) {
    val c = Sania.colors
    val vm: PacientesViewModel = viewModel(key = ctx.clinicaId) { PacientesViewModel(ctx) }
    var nuevoAbierto by remember { mutableStateOf(false) }
    // QR de admisión: el paciente nuevo llena su ficha desde su celular (como la web).
    var qrAdmisionAbierto by remember { mutableStateOf(false) }
    // 🏷️ / 🩺 / Diagnóstico: qué lista de opciones está abierta.
    var filtroAbierto by remember { mutableStateOf<String?>(null) }
    // 🏷️ Etiquetar en lote: el diálogo con los marcados.
    var etiquetarAbierto by remember { mutableStateOf(false) }

    // Venimos de la ficha: releer lo necesario (nada / ese paciente / la lista entera).
    // Sin vuelta (se llegó desde otra pestaña), solo si la lista ya no es fresca.
    androidx.compose.runtime.LaunchedEffect(vueltaDeFicha?.tick) {
        val v = vueltaDeFicha
        if (v != null) vm.alVolverDeFicha(v.pacienteId, v.huboCambios) else vm.alMostrar()
    }

    // …y también al VOLVER LA SEÑAL: si la lista se quedó vacía porque las lecturas
    // fallaron sin red, se repuebla sola. Sin esto el usuario ve "no hay pacientes"
    // y cree que se perdieron, cuando están intactos en el servidor.
    val tokenRed by pe.saniape.app.data.offline.EstadoRed.token.collectAsState()
    // Solo si la red volvió DESPUÉS de lo último que vio la lista: al volver a la
    // pestaña el token es el mismo de antes y no hay que recargar (era la doble carga).
    androidx.compose.runtime.LaunchedEffect(tokenRed) {
        vm.alVolverLaRed(tokenRed)
    }

    Surface(color = c.fondo, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Barra de marca (+ alta de paciente para quien gestiona pacientes)
            Row(
                Modifier.fillMaxWidth().background(c.navyDark)
                    .padding(horizontal = Sania.dim.xl, vertical = Sania.dim.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pe.saniape.app.ui.clinica.LogoMarcaChica(ctx)
                Spacer(Modifier.width(10.dp))
                Text(ctx.terminologiaPaciente.Pacientes, color = c.sobreNavy, fontSize = Sania.txt.subtitulo, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                pe.saniape.app.ui.tutoriales.BotonAyuda("Pacientes")
                Spacer(Modifier.width(8.dp))
                if (ctx.puede("pacientes")) {
                    // Mismo permiso que pide /api/staff/admision-qr.
                    Box(
                        Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
                            .border(1.dp, c.sobreNavy.copy(alpha = 0.5f), RoundedCornerShape(Sania.shape.pill.dp))
                            .clickable { qrAdmisionAbierto = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text("📱 QR", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.tourAncla("pacientes.nuevo").clip(RoundedCornerShape(Sania.shape.pill.dp)).background(c.teal)
                            .clickable { nuevoAbierto = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("+ Nuevo", color = c.sobreNavy, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Búsqueda + filtros de estado
            Column(Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = Sania.dim.sm)) {
                OutlinedTextField(colors = coloresCampoForm(), 
                    value = vm.busqueda, onValueChange = { vm.cambiarBusqueda(it) },
                    placeholder = { Text("🔍 Buscar ${ctx.terminologiaPaciente.paciente}…", color = c.textoSuave) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Sania.dim.sm))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipFiltro("Todos", vm.filtroEstado == null) { vm.cambiarFiltroEstado(null) }
                    ESTADOS.forEach { e ->
                        ChipFiltro(e, vm.filtroEstado == e) {
                            vm.cambiarFiltroEstado(if (vm.filtroEstado == e) null else e)
                        }
                    }
                    // Terminaron su tratamiento y nadie les dio de alta (gemelo del filtro web).
                    val sinAlta = pe.saniape.app.data.staff.FILTRO_SIN_ALTA
                    ChipFiltro(pe.saniape.app.data.staff.ETIQUETA_SIN_ALTA, vm.filtroEstado == sinAlta) {
                        vm.cambiarFiltroEstado(if (vm.filtroEstado == sinAlta) null else sinAlta)
                    }
                    // 🏷️ Etiquetar varios sin entrar a cada ficha (INHALA 07/12, como la web).
                    if (vm.puedeEtiquetar && vm.pacientes.isNotEmpty())
                        ChipFiltro("🏷️ Etiquetar varios", vm.marcando) { if (vm.marcando) vm.dejarDeMarcar() else vm.empezarAMarcar() }
                }
                // 🏷️ Etiqueta · 🩺 Especialidad · Diagnóstico (FISIOSALUD 25/11/2026, como la web).
                val etiquetas = vm.etiquetasDisponibles
                val conEsp = vm.especialidades.size > 1
                val conDx = vm.puedeFiltrarDiagnostico && vm.diagnosticos.isNotEmpty()
                // «¿En qué sesión van?» (07/12/2026, como la web): solo si la clínica usa sesiones.
                // Solo si hay alguien en curso (o el filtro ya está puesto), como la web.
                val conSesion = ctx.usaSesiones && vm.opcionesSesion.isNotEmpty()
                if (etiquetas.isNotEmpty() || conEsp || conDx || conSesion || vm.hayFiltrosExtra) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (etiquetas.isNotEmpty() || vm.filtroEtiqueta != null)
                            ChipFiltro("🏷️ " + (vm.filtroEtiqueta ?: "Etiqueta") + " ▾", vm.filtroEtiqueta != null) { filtroAbierto = "etiqueta" }
                        if (conEsp || vm.filtroEspecialidad != null)
                            ChipFiltro("🩺 " + (vm.especialidades.firstOrNull { it.id == vm.filtroEspecialidad }?.nombre ?: "Especialidad") + " ▾",
                                vm.filtroEspecialidad != null) { filtroAbierto = "especialidad" }
                        if (conDx || vm.filtroDiagnostico != null)
                            ChipFiltro("📋 " + (vm.diagnosticos.firstOrNull { it.clave == vm.filtroDiagnostico }?.let(::textoDiagnostico) ?: "Diagnóstico") + " ▾",
                                vm.filtroDiagnostico != null) { filtroAbierto = "diagnostico" }
                        if (conSesion || vm.filtroSesion != null)
                            ChipFiltro("🔢 " + pe.saniape.app.data.staff.etiquetaFiltroSesion(vm.filtroSesion) + " ▾",
                                vm.filtroSesion != null) { filtroAbierto = "sesion" }
                        if (vm.hayFiltrosExtra) ChipFiltro("✕ Quitar filtros", false) { vm.limpiarFiltrosExtra() }
                    }
                    if ((vm.filtroEspecialidad != null && vm.idsEspecialidad == null) || (vm.filtroDiagnostico != null && vm.idsDiagnostico == null) ||
                        (vm.filtroSesion != null && vm.idsSesion == null)) {
                        Text("Buscando…", color = c.textoSuave, fontSize = Sania.txt.mini, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                // Pacientes por sede: con una sede elegida la lista es la de ESA sede
                // y se dice cuál (como la web). En "Todas las sedes" no aparece.
                vm.sedeFiltrada?.let { sedeId ->
                    val sedeEstado by pe.saniape.app.data.staff.SedeActiva.estado.collectAsState()
                    val nombre = sedeEstado.sedes.find { it.id == sedeId }?.nombre ?: "esta sede"
                    Spacer(Modifier.height(Sania.dim.sm))
                    Text(
                        "🏢 Mostrando ${ctx.terminologiaPaciente.pacientes} de $nombre",
                        color = c.textoSuave, fontSize = Sania.txt.mini,
                    )
                }
            }

            if (vm.marcando) BarraEtiquetarLote(
                marcados = vm.seleccion.size, enFiltro = vm.filtrados.size,
                terminoPacientes = ctx.terminologiaPaciente.pacientes,
                onMarcarFiltro = { vm.marcarFiltrados() },
                onEtiquetar = { etiquetarAbierto = true },
                onSalir = { vm.dejarDeMarcar() },
                modifier = Modifier.padding(horizontal = Sania.dim.lg).padding(bottom = Sania.dim.sm),
            )

            // Pull-to-refresh: deslizar hacia abajo recarga la lista.
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = vm.cargando,
                onRefresh = { vm.cargar() },
                modifier = Modifier.fillMaxSize(),
            ) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Sania.dim.xl)) {
                // Aviso sutil al refrescar/volver de ficha: mantiene la lista visible.
                if (vm.recargando) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(color = c.navy, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Actualizando…", color = c.textoSuave, fontSize = Sania.txt.mini)
                        }
                    }
                }
                // Sin red pero con lista de la caché: se ve lo último guardado, con
                // aviso. Antes la rama de fallo de abajo TAPABA la lista cacheada y
                // el fisio veía "No se pudo cargar" con los datos ahí (2026-09-04).
                if (vm.cargaFallo && vm.pacientes.isNotEmpty()) {
                    item {
                        Text(
                            "Sin conexión — mostrando lo último guardado.",
                            color = c.textoSuave, fontSize = Sania.txt.mini,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = Sania.dim.lg, vertical = 4.dp),
                        )
                    }
                }
                when {
                    // Andamio con la forma de la lista, no un aro girando: dice QUÉ
                    // viene y evita el salto cuando llegan los datos.
                    vm.cargando -> item { CargandoLista(filas = 6) }
                    // Falló la carga (red/permiso) y no hay NADA que mostrar: NO es lo
                    // mismo que "no hay pacientes".
                    vm.cargaFallo && vm.pacientes.isEmpty() -> item {
                        Column(
                            Modifier.fillMaxWidth().padding(Sania.dim.xxl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("No se pudo cargar la lista.", color = c.textoSuave, fontSize = Sania.txt.cuerpo)
                            Spacer(Modifier.height(Sania.dim.md))
                            Box(
                                Modifier.clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.navy)
                                    .clickable { vm.cargar() }.padding(horizontal = 20.dp, vertical = 10.dp),
                            ) { Text("Reintentar", color = c.sobreNavy, fontWeight = FontWeight.Bold) }
                        }
                    }
                    vm.filtrados.isEmpty() -> item {
                        Box(Modifier.fillMaxWidth().padding(Sania.dim.lg)) {
                            if (vm.pacientes.isEmpty() && vm.sedeFiltrada != null) {
                                // Con una sede elegida, vacío = esta sede aún no tiene pacientes.
                                pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🏢",
                                    titulo = "Esta sede aún no tiene ${ctx.terminologiaPaciente.pacientes}",
                                    subtitulo = "Para ver los de todas las sedes, elige \"Todas las sedes\".",
                                    textoAccion = if (ctx.puede("pacientes")) "+ Registrar paciente" else null,
                                    onAccion = { nuevoAbierto = true },
                                )
                            } else if (vm.pacientes.isEmpty()) {
                                pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "👥",
                                    titulo = "Aún no hay ${ctx.terminologiaPaciente.pacientes}",
                                    subtitulo = if (ctx.puede("pacientes")) "Registra el primero para empezar." else null,
                                    textoAccion = if (ctx.puede("pacientes")) "+ Registrar paciente" else null,
                                    onAccion = { nuevoAbierto = true },
                                )
                            } else {
                                pe.saniape.app.ui.clinica.EstadoVacio(
                                    emoji = "🔍",
                                    titulo = "Sin resultados",
                                    subtitulo = "No hay ${ctx.terminologiaPaciente.pacientes} con esos filtros.",
                                )
                            }
                        }
                    }
                    else -> items(vm.filtrados, key = { it.id }) { p ->
                        // Al buscar o filtrar, las tarjetas se reacomodan con movimiento
                        // en vez de parpadear a otra lista distinta.
                        // Tutoriales: la PRIMERA fila de la lista es "pacientes.fila".
                        val primera = vm.filtrados.firstOrNull()?.id == p.id
                        Box(Modifier.animateItem().padding(horizontal = Sania.dim.lg, vertical = Sania.dim.sm / 2)
                            .then(if (primera) Modifier.tourAncla("pacientes.fila") else Modifier)) {
                            // Marcando: tocar marca o desmarca (no abre la ficha).
                            if (vm.marcando) TarjetaPaciente(p, verContacto = vm.verContacto, marcado = p.id in vm.seleccion) { vm.alternarMarca(p.id) }
                            else TarjetaPaciente(p, verContacto = vm.verContacto) { onAbrirFicha(p) }
                        }
                    }
                }
            }
            } // cierre PullToRefreshBox
        }
    }

    when (filtroAbierto) {
        "etiqueta" -> DialogoOpcionesFiltro("🏷️ Etiqueta", vm.etiquetasDisponibles.map { it to it }, vm.filtroEtiqueta,
            onElegir = { vm.cambiarFiltroEtiqueta(it); filtroAbierto = null }, onCerrar = { filtroAbierto = null })
        "especialidad" -> DialogoOpcionesFiltro("🩺 Atendidos en", vm.especialidades.map { it.id to it.nombre }, vm.filtroEspecialidad,
            onElegir = { vm.cambiarFiltroEspecialidad(it); filtroAbierto = null }, onCerrar = { filtroAbierto = null })
        "diagnostico" -> DialogoOpcionesFiltro("📋 Diagnóstico", vm.diagnosticos.map { it.clave to "${textoDiagnostico(it)} (${it.pacientes})" },
            vm.filtroDiagnostico, onElegir = { vm.cambiarFiltroDiagnostico(it); filtroAbierto = null }, onCerrar = { filtroAbierto = null })
        "sesion" -> DialogoOpcionesFiltro("🔢 ¿En qué sesión van?",
            vm.opcionesSesion.map { (n, t) -> n.toString() to t }, vm.filtroSesion?.toString(),
            onElegir = { vm.cambiarFiltroSesion(it?.toIntOrNull()); filtroAbierto = null }, onCerrar = { filtroAbierto = null })
    }

    if (etiquetarAbierto && vm.seleccion.isNotEmpty()) {
        DialogoEtiquetarLote(
            ids = vm.seleccion,
            onCerrar = { etiquetarAbierto = false },
            onListo = { etiqueta, quitar, completo ->
                etiquetarAbierto = false
                if (completo) vm.etiquetaAplicada(vm.seleccion, etiqueta, quitar)
                else { vm.dejarDeMarcar(); vm.cargar(trasCambio = true) }
            },
        )
    }

    if (qrAdmisionAbierto) {
        DialogoQrAdmision(
            clinicaNombre = ctx.clinicaNombre,
            // Al cerrar se recarga: quien se registró con el QR ya aparece.
            onCerrar = { qrAdmisionAbierto = false; vm.cargar(trasCambio = true) },
        )
    }

    // Alta de paciente (esencial de recepción): DNI con búsqueda + datos mínimos.
    // Al crear (o elegir un duplicado existente) se abre su ficha y se recarga la lista.
    if (nuevoAbierto) {
        ModalNuevoPaciente(
            onCancelar = { nuevoAbierto = false },
            onCreado = { p ->
                nuevoAbierto = false
                vm.cargar(trasCambio = true)
                // Si se creó SIN señal, su id es temporal: la ficha no podría leer
                // nada del servidor con ese id. Se queda en la lista (ya aparece) y
                // el aviso de "se registrará al volver la señal" ya se mostró.
                if (!pe.saniape.app.data.offline.esTemporal(p.id)) onAbrirFicha(p)
            },
        )
    }
}

/** "🧪 Ejemplo": el paciente de prueba del asistente de inicio (se borra desde Primeros pasos). */
@Composable
internal fun BadgeEjemplo(modifier: Modifier = Modifier) {
    val c = Sania.colors
    Box(modifier.clip(RoundedCornerShape(50)).background(c.purpleBg).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text("🧪 Ejemplo", color = c.purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TarjetaPaciente(
    p: PacienteStaff, verContacto: Boolean,
    /** null = no se está marcando; si no, la casilla de «🏷️ Etiquetar varios». */
    marcado: Boolean? = null,
    onClick: () -> Unit,
) {
    val c = Sania.colors
    val flagColor = when (p.flag) {
        "rojo" -> c.error
        "amarillo" -> c.pend
        else -> c.ok
    }
    val estado = EstadosColor.paciente(p.estado)
    val activo = p.tratamientosActivos.firstOrNull()

    Row(
        Modifier.fillMaxWidth()
            .shadow(2.dp, RoundedCornerShape(Sania.shape.md.dp))
            .clip(RoundedCornerShape(Sania.shape.md.dp)).background(c.superficie)
            .border(1.dp, c.borde, RoundedCornerShape(Sania.shape.md.dp))
            .tocable { onClick() }.padding(Sania.dim.tarjeta),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (marcado != null) {
            // Casilla de etiquetar en lote, en el lugar del semáforo.
            Box(
                Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (marcado) c.navy else c.superficie)
                    .border(2.dp, if (marcado) c.navy else c.borde, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) { if (marcado) Text("✓", color = c.sobreNavy, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        } else {
            // Semáforo (flag)
            Box(Modifier.size(10.dp).clip(CircleShape).background(flagColor))
        }
        Spacer(Modifier.width(Sania.dim.md))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.nombre, color = c.texto, fontSize = Sania.txt.cuerpo, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false))
                p.badgeApoderado?.let {
                    Spacer(Modifier.width(6.dp))
                    BadgeApoderado(it)
                }
                if (p.esEjemplo) {
                    Spacer(Modifier.width(6.dp))
                    BadgeEjemplo()
                }
            }
            // Línea: motivo / procedimiento del tratamiento activo (el motivo es
            // clínico: sin 'historia_clinica', solo el servicio).
            val sub = p.diagnostico?.takeIf { pe.saniape.app.data.staff.LocalVerHistoriaClinica.current }
                ?: activo?.procedimiento
            if (!sub.isNullOrBlank()) {
                Text(sub, color = c.textoSuave, fontSize = 12.sp, maxLines = 1)
            }
            // 🏷️ Etiquetas (grupos): chips chicos de color estable.
            if (p.etiquetas.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    p.etiquetas.take(4).forEach { ChipEtiqueta(it) }
                    if (p.etiquetas.size > 4) Text("+${p.etiquetas.size - 4}", color = c.textoSuave, fontSize = 10.sp)
                }
            }
            // Contacto (solo gestor): DNI · teléfono
            if (verContacto) {
                val contacto = listOfNotNull(
                    p.dni?.let { "DNI $it" },
                    p.telefono,
                ).joinToString(" · ")
                if (contacto.isNotBlank()) {
                    Text(contacto, color = c.textoSuave, fontSize = 11.sp)
                }
            }
            // Progreso del tratamiento activo (solo especialidades por sesiones; las
            // Consultas no tienen contador, aunque tengan datos de paquete heredados).
            activo?.takeIf { it.usaSesiones && it.totalSesiones > 0 }?.let { t ->
                Spacer(Modifier.height(4.dp))
                BarraProgreso(t.sesionesCompletadas, t.totalSesiones)
            }
        }

        Spacer(Modifier.width(Sania.dim.sm))
        Column(horizontalAlignment = Alignment.End) {
            Box(Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(estado.bg)
                .padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(p.estado ?: "—", color = estado.fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (p.tratamientosActivos.isNotEmpty()) {
                Text("${p.tratamientosActivos.size} activo${if (p.tratamientosActivos.size == 1) "" else "s"}",
                    color = c.textoSuave, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun BarraProgreso(hechas: Int, total: Int) {
    val c = Sania.colors
    val frac = if (total > 0) (hechas.toFloat() / total).coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        pe.saniape.app.ui.clinica.BarraProgreso(frac, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(Sania.dim.sm))
        Text("$hechas/$total", color = c.textoSuave, fontSize = Sania.txt.mini)
    }
}

@Composable
private fun ChipFiltro(texto: String, activo: Boolean, onClick: () -> Unit) {
    val c = Sania.colors
    Box(
        Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp))
            .background(if (activo) c.navy else c.superficie)
            .border(1.dp, if (activo) c.navy else c.borde, RoundedCornerShape(Sania.shape.pill.dp))
            .tocable { onClick() }.padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(texto, color = if (activo) c.sobreNavy else c.texto, fontSize = 11.sp,
            fontWeight = if (activo) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun textoDiagnostico(d: pe.saniape.app.data.staff.OpcionDiagnostico): String =
    d.codigo?.takeIf { it.isNotBlank() }?.let { "$it · ${d.diagnostico}" } ?: d.diagnostico

/** Chip de una etiqueta del paciente (mismo color en la lista y en la ficha). */
@Composable
internal fun ChipEtiqueta(texto: String, onQuitar: (() -> Unit)? = null, icono: Boolean = false, onElegir: (() -> Unit)? = null) {
    val col = androidx.compose.ui.graphics.Color(pe.saniape.app.data.staff.colorEtiqueta(texto))
    Row(
        Modifier.clip(RoundedCornerShape(Sania.shape.pill.dp)).background(col.copy(alpha = 0.10f))
            .border(1.dp, col.copy(alpha = 0.35f), RoundedCornerShape(Sania.shape.pill.dp))
            .then(if (onQuitar != null) Modifier.clickable { onQuitar() } else if (onElegir != null) Modifier.clickable { onElegir() } else Modifier)
            .padding(horizontal = if (onQuitar != null || onElegir != null) 10.dp else 7.dp, vertical = if (onQuitar != null || onElegir != null) 6.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text((if (icono) "🏷️ " else "") + texto, color = col, fontSize = if (onQuitar != null || onElegir != null || icono) 12.sp else 10.sp, fontWeight = FontWeight.Bold)
        if (onQuitar != null) Text("  ✕", color = col, fontSize = 11.sp)
    }
}

/** Lista de opciones de un filtro (sin LazyColumn dentro de un AlertDialog: ver la regla de intrínsecos). */
@Composable
private fun DialogoOpcionesFiltro(
    titulo: String, opciones: List<Pair<String, String>>, elegido: String?,
    onElegir: (String?) -> Unit, onCerrar: () -> Unit,
) {
    val c = Sania.colors
    androidx.compose.ui.window.Dialog(onDismissRequest = onCerrar) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.superficie).padding(14.dp)) {
            Text(titulo, color = c.texto, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (opciones.isEmpty()) Text("No hay opciones todavía.", color = c.textoSuave, fontSize = 13.sp)
                opciones.forEach { (valor, texto) ->
                    val activo = valor == elegido
                    Text((if (activo) "✓ " else "") + texto, color = if (activo) c.navy else c.texto, fontSize = 14.sp,
                        fontWeight = if (activo) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onElegir(if (activo) null else valor) }
                            .padding(horizontal = 8.dp, vertical = 12.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                if (elegido != null) Text("Quitar filtro", color = c.error, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onElegir(null) }.padding(10.dp))
                Text("Cerrar", color = c.navy, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onCerrar() }.padding(10.dp))
            }
        }
    }
}
