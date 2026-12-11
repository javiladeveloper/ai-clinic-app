import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import java.util.Properties

// Firma de release: lee las claves desde keystore.properties (ignorado por git).
// Si el archivo no existe (ej. CI sin secretos), el release queda sin firmar y el
// build normal/debug sigue funcionando.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

// Base de datos local (cola offline): genera SaniaDb a partir de los .sq de
// composeApp/src/commonMain/sqldelight.
sqldelight {
    databases {
        create("SaniaDb") {
            packageName.set("pe.saniape.app.db")
        }
    }
}

kotlin {
    androidTarget {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions {
                    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
                }
            }
        }
    }

    // Targets iOS: iPhone real (arm64), simulador en Mac Intel (x64) y simulador
    // en Mac con Apple Silicon (simulatorArm64). Los tres empaquetan un mismo
    // Framework llamado "ComposeApp" que el proyecto Xcode (iosApp) enlaza.
    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            // HÍBRIDO (6-nov-2026): el link RELEASE full-optimizado de Kotlin/Native
            // es inviable para esta app grande (508 archivos): se arrastra >75 min
            // monohilo en la fase LLVM, y con K2.1.0 pedía 10g+ de heap (OOM en CI).
            // Por defecto va SIN optimizar -> link ~6 min y ~5 GB de heap, apto para
            // dev/TestFlight/CI. Solo el release final al App Store usa la
            // optimización completa, con: ./gradlew ... -PiosOptimized=true
            optimized = (project.findProperty("iosOptimized") == "true")
        }
    }

    sourceSets {
        androidMain.dependencies {
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            // Driver de la BD local (cola offline)
            implementation(libs.sqldelight.android)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)
            // Engine Ktor de Android (Supabase lo usa en Android). Es platform-specific:
            // va aquí, NO en commonMain, porque no tiene variante iOS (rompía el sync KMP).
            implementation(libs.ktor.client.android)
            // Coil: decodificador de GIF animados (ejercicios de apoyo). Solo existe para
            // Android; se registra en SaniaApplication.newImageLoader.
            implementation(libs.coil.gif)
            // Login Google nativo
            implementation(libs.androidx.credentials)
            implementation(libs.androidx.credentials.play.services)
            implementation(libs.googleid)
            // Mapa OSM + ubicación
            implementation(libs.osmdroid)
            implementation(libs.play.location)
            // Actualización en segundo plano (In-App Updates, modo flexible):
            // Play baja el APK mientras se sigue trabajando y recién al final
            // se ofrece "Instalar", sin salir de la app.
            implementation(libs.play.app.update.ktx)
            // Reseña en Play Store sin salir de la app (ver ResenaTienda).
            implementation(libs.play.review.ktx)
            // Rotación EXIF al comprimir fotos clínicas antes de subirlas
            implementation("androidx.exifinterface:exifinterface:1.3.7")
            // Notificaciones FCM (init programática — sin plugin google-services; los valores
            // del proyecto Firebase van en push/FirebaseCfg.kt)
            implementation("com.google.firebase:firebase-messaging:24.1.0")
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            // Cola offline: base local para que ninguna escritura se pierda sin señal
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.navigation.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)

            // Supabase: mismo backend que la web
            implementation(project.dependencies.platform(libs.supabase.bom))
            implementation(libs.supabase.auth)
            implementation(libs.supabase.postgrest)
            implementation(libs.supabase.realtime)
            implementation(libs.supabase.compose.auth)
            // Solo el core común de Ktor; el engine lo pone cada plataforma
            // (Android: OkHttp en androidMain — iOS: Darwin en iosMain).
            implementation(libs.ktor.client.core)

            // Coil 3: carga de imágenes remotas (fotos evolutivas) con motor de red ktor
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor)
        }
        iosMain.dependencies {
            // Ktor con engine Darwin (NSURLSession) — el que usa Supabase en iOS.
            implementation(libs.ktor.client.darwin)
            // Driver nativo de la BD local (cola offline)
            implementation(libs.sqldelight.native)
        }
        // Tests de la lógica pura crítica (traducción de ids temporales, orden de la cola).
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    namespace = "pe.saniape.app"
    // SDK 36 (Android 16): Google Play EXIGE apuntar aquí desde el 30/08/2026 — sin
    // esto rechaza cualquier actualización, incluidas las correcciones urgentes.
    compileSdk = 36

    defaultConfig {
        applicationId = "pe.saniape.app"
        minSdk = 26
        targetSdk = 36
        // La TWA anterior (mismo packageId pe.saniape.app) llegó a versionCode 4;
        // esta app nativa debe subir con un código MAYOR para actualizar la ficha.
        // v6 = AAB manual; v7 = primer deploy CI/CD; v8 = mejoras staff (repetir cita,
        // buscador, caja, resumen semanal), fluidez, popup actualización, seguridad portal.
        // v9 = fix buscador fisio-gestor, form nueva sesión sin #N, versión en pantalla Más.
        // v10 = prueba del circuito CI completo con VERCEL_DEPLOY_HOOK ya configurado.
        // v11 = agilizar flujo del fisio (técnicas precargadas, chips, agendar próxima 1-tap,
        //       hora próxima, monto=saldo) + buscador de paciente al crear cita.
        // v12 = fix CI: publicar en PRUEBAS CERRADAS (track alpha, completed), no en interna.
        // v13 = Inicio no recarga ni parpadea al volver de otro tab (fluidez).
        // v14 = banner citas 7 días, login Google todas las cuentas, portal sin error si no vinculado.
        // v15 = OFFLINE: cola local (SQLDelight) para que ninguna escritura se pierda sin
        //       señal; se envía inline si hay red y se encola solo si falla; chip de pendientes.
        // v16 = indicador de carga visible en TODAS las pantallas (antes solo vivía en el
        //       header de Inicio, así que al borrar/crear en la ficha no se veía nada), con
        //       rótulo honesto (Cargando/Guardando/Eliminando/Actualizando) y estable durante
        //       toda la ráfaga; las pantallas se recargan solas al volver la señal (antes la
        //       lista quedaba vacía y parecía que se habían perdido los datos); borrar sesión
        //       borra también su pago, avisando si es de un día ya cerrado en caja.
        // v17 = Android 16 (SDK 36), que Google Play EXIGE desde el 30/08/2026 — sin
        //       esto rechaza cualquier actualización. Además: autofill del gestor de
        //       contraseñas en el login, y "Eliminar mi cuenta" en el portal del
        //       paciente (requisito de Apple 5.1.1(v) para poder enviar a la App Store).
        // v18 = sonido propio de Sania en las notificaciones (mismo acorde que la intro,
        //       para que el fisio reconozca que es de Sania) + popup de resumen clínico
        //       al tocar el paciente en la agenda (motivo, diagnóstico, tratamiento en
        //       curso e historial — consume /api/staff/paciente/resumen-clinico).
        // v19/2.6.4 = intento fix iOS con -ld_classic (no basto, seguia colgado).
        // v20/2.6.5 = fix REAL del build iOS: el cuelgue era el linker ld-prime de
        //       Xcode 26 enlazando GoogleSignIn-iOS + su arbol Firebase/AppAuth/AppCheck
        //       (que FitCore/controlgym NO tiene, por eso ese si compilaba en el runner
        //       gratis). Solucion: Xcode 16.2 (linker clasico ld64) en el CI + sin dSYM.
        //       Runner sigue siendo el gratis (macos-15). Solo iOS; Android no cambia.
        // v25/2.7.0 = Agenda en TIEMPO REAL (Supabase Realtime): si agendan/cambian/cancelan
        //       una cita desde la web u otro dispositivo, la agenda del fisio se actualiza
        //       sola sin recargar. + Campo "Diagnóstico / Motivo" con typeahead que APRENDE
        //       de lo que se escribe (tabla diagnosticos_frecuentes, como las técnicas).
        // v26/2.8.0 = NUEVO FLUJO DEL PACIENTE: tras entrar con Google se pide el DNI SÍ o SÍ
        //       (llave de su historial); luego "Mis clínicas" (solo donde tiene atenciones,
        //       SIN mapa ni directorio de terceros). En las clínicas Plus puede reservar; en
        //       las demás solo ve su historial (pestaña Salud). Endpoint /api/paciente/mis-clinicas.
        // v37/2.9.7 = legibilidad: los campos de texto del flujo de pacientes se veían
        //       "borrosos" (contraste bajo) en varias pantallas; se unificaron los colores.
        // v38/2.9.8 = EL FISIO LLEGA SABIENDO Y REGISTRA LEYENDO: la ficha se actualiza sola
        //       (Realtime en sesiones/citas/tratamientos: lo que hace recepción en la web
        //       aparece en el celular sin recargar); la nueva sesión llega precargada con lo
        //       que se hizo LA VEZ ANTERIOR (no con el plan del tratamiento); el aviso de RX
        //       tiene columna propia y ya no ensucia la evolución; comparador ANTES/DESPUÉS
        //       de fotos para mostrarle al paciente su avance; colores por solapamiento en agenda.
        // v39/2.9.9 = ABRE MÁS RÁPIDO: la lista de pacientes pedía al servidor cuatro niveles de
        //       datos anidados que después descartaba (19 ms → 0,8 ms). Además guarda en el
        //       teléfono lo último que se vio, así la pantalla pinta al instante y se refresca
        //       por detrás: con señal irregular ya no se espera a la red mirando una lista vacía.
        // v40/2.9.10 = EL PACIENTE ESTRENA AVISOS Y CLARIDAD: modo oscuro coherente en todo
        //       el portal (antes Inicio/Mis clinicas quedaban claras y el DNI se veia
        //       invisible al escribir); "Mis clinicas" ya no grita "revisa tu conexion"
        //       cuando simplemente no hay historial (y tiene Reintentar); la clinica
        //       pendiente explica "pide en recepcion que confirmen tu cuenta"; y la app
        //       registra el token push del paciente: campañas de su clinica y recordatorio
        //       de tratamiento a medias le llegan al celular.
        // v41/2.9.11 = EL PACIENTE YA NO SOLO MIRA: desde el celular confirma, cancela o
        //       reprograma su cita, ve a que local ir (mapa) y escribe por WhatsApp a la
        //       clinica; opina de la atencion con estrellas cuando termina; y le llegan
        //       avisos de su cita aunque su clinica no tenga WhatsApp — al tocarlos cae
        //       en la cita con Confirmar delante. La app se actualiza sola cuando la
        //       clinica confirma su cuenta (antes habia que cerrar sesion). Si el
        //       profesional que eligio no puede, le ofrece quien si o a que otra hora.
        //       Y el calendario en espanol, con hora en 12h y sin dias pasados.
        // v42/2.9.12 = EL PACIENTE PAGA DESDE SU CELULAR: boton "Pagar S/ X" con su
        //       saldo real, que abre Mercado Pago y le acredita el pago en su
        //       tratamiento y en la caja de la clinica. Solo aparece si la clinica
        //       conecto su cuenta; si no, se le dice que pague en recepcion. Si le
        //       cobran en el mostrador, su deuda baja SOLA en la pantalla, y antes de
        //       pagar se le confirma el monto para que no pague dos veces. Al reservar,
        //       el profesional va en un desplegable cerrado en "Cualquiera" (repartir el
        //       trabajo en vez de saturar al mismo), y el formulario carga en menos de
        //       un segundo en vez de tres.
        // v43/2.9.13 = LA APP SE SIENTE VIVA: hasta ahora todo aparecia y desaparecia de
        //       golpe — al cambiar de pestaña o abrir una ficha la pantalla saltaba y
        //       costaba seguir donde quedo uno. Ahora el contenido entra y sale con
        //       movimiento, las tarjetas se hunden al tocarlas (se nota que registro el
        //       toque, aunque el servidor tarde), las listas acomodan sus filas en vez de
        //       parpadear y los avisos bajan desde arriba en lugar de aparecer encima.
        //       Nada cambia de sitio ni de funcion: es la misma app, mejor terminada.
        //       Respeta "reducir movimiento" del telefono.
        // v44/2.9.14 = ESPERAR YA NO ES UNA PANTALLA VACIA: pacientes, agenda y ficha
        //       mostraban un aro girando en medio de la nada — no se sabia si venia una
        //       lista, una ficha o si algo se habia roto, y al llegar los datos todo
        //       saltaba de golpe. Ahora se dibuja el molde de lo que viene (tarjetas,
        //       nombres, estados) y el contenido lo reemplaza sin salto, porque el
        //       espacio ya estaba tomado.
        // v45/2.9.15 = LAS NOTIFICACIONES DEL CELULAR AL FIN LLEGAN: el aviso de una
        //       cita nueva aparecia en el panel pero NUNCA en el telefono. Eran tres
        //       fallos encadenados: se pedia el permiso de notificaciones y se seguia
        //       de largo sin esperar la respuesta; al cambiar de cuenta en el mismo
        //       celular el telefono seguia registrado con el usuario anterior; y los
        //       errores se tragaban en silencio, asi que no habia forma de saberlo.
        //       Ademas el saludo decia "Hola, Lic." — tomaba la primera palabra del
        //       nombre, que en "Lic. Ana Quispe" es el titulo; ahora dice "Hola, Ana".
        // 2.10.0: paridad de recepción con la web — alta de paciente completa
        //       (RUT/pasaporte, email, talla/peso, observaciones, antecedentes),
        //       duración de cita editable, pago al crear/completar sesión, editar
        //       sesión con pickers, métodos de pago de la clínica, campañas de
        //       descuento, caja con registro manual y resumen clínico con cache.
        //       OJO: salió con tag android-v*, o sea a prueba INTERNA, no a
        //       producción. Para producción el tag va con prefijo produccion-*.
        // 2.10.1: el profesional ve en Pacientes a quien ATIENDE, no solo a
        //       quien tiene a su nombre (paciente repartido entre dos fisios).
        //       Primera de las dos que llega a producción.
        // 2.10.2: en la vista LISTA de la agenda la fecha manda: el historial va
        //       de lo más reciente a lo más antiguo. Antes ordenaba solo por
        //       hora y una cita de julio a las 9:00 se colaba encima de una de
        //       septiembre a las 18:00.
        // 2.11.1: tocar el aviso de "cita nueva" lleva al profesional A esa cita
        //       (tab Agenda, posicionada en su día). Antes caía en Inicio y
        //       tenía que buscarla a mano; una cita de la semana siguiente ni
        //       se veía. Necesita el lado servidor, que manda citaId+citaFecha.
        // 2.11.2: buscar un paciente por nombre y apellido. "jorge oli" no
        //       encontraba a "JORGE YOCELYN OLIVERA GAMERO" porque se buscaba
        //       la frase literal y estorbaba el segundo nombre. Ahora cada
        //       palabra por separado y sin tildes, igual que en la web.
        // 2.12.0: el flujo de atención puede ser distinto POR ESPECIALIDAD. En
        //       una clínica con fisioterapia y odontología, fisioterapia entra
        //       por Consulta y odontología directo al Diagnóstico (ahí la
        //       primera visita YA es la revisión). Al agendar, la especialidad
        //       se pregunta antes del tipo de cita. De paso: la pantalla de
        //       crear cita ofrecía SIEMPRE los tres tipos con los nombres
        //       internos — RENOVA veía una "Consulta" que no hace.
        versionCode = 207
        versionName = "2.110.0"
    }
    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildFeatures {
        buildConfig = true
    }
    buildTypes {
        getByName("debug") {
            // En debug, los endpoints /api apuntan al Next.js local (npm run dev).
            // 10.0.2.2 = localhost del PC visto desde el emulador.
            buildConfigField("String", "SITE_URL", "\"http://10.0.2.2:3000\"")
        }
        getByName("release") {
            isMinifyEnabled = false
            buildConfigField("String", "SITE_URL", "\"https://www.saniape.com\"")
            // Firmar el bundle solo si hay keystore.properties (si no, .aab sin firmar).
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
// Novedades de cada versión (novedades/<versionName>.txt): la app las embebe y el
// CI las manda a Play Console. Ver composeApp/novedades.gradle.kts y
// docs/ci-cd-despliegue.md → "Novedades de cada versión".
extra["versionNameApp"] = android.defaultConfig.versionName
extra["versionCodeApp"] = android.defaultConfig.versionCode
apply(from = "novedades.gradle.kts")
kotlin.sourceSets.getByName("commonMain").kotlin.srcDir(tasks.named("generarNovedades"))
