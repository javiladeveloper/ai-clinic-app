package pe.saniape.app

import androidx.compose.ui.window.ComposeUIViewController
import pe.saniape.app.data.ResenaTienda
import platform.StoreKit.SKStoreReviewController
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIViewController
import platform.UIKit.UIWindowScene

/**
 * Punto de entrada de iOS: envuelve el App() de Compose en un UIViewController que el
 * proyecto Xcode (iosApp) monta con UIViewControllerRepresentable en SwiftUI.
 *
 * Equivale a lo que en Android hace MainActivity.setContent { App() }.
 * A diferencia de Android, iOS no necesita Preferencias.init(): NSUserDefaults está
 * siempre disponible.
 */
fun MainViewController(): UIViewController {
    ResenaTienda.lanzador = { pedirResenaAppStore() }
    return ComposeUIViewController { App() }
}

/**
 * Reseña en el App Store: la hoja la dibuja iOS (y decide si la muestra; a lo
 * más unas pocas veces al año por persona). Necesita la escena en primer plano.
 */
private fun pedirResenaAppStore() {
    val escena = UIApplication.sharedApplication.connectedScenes
        .mapNotNull { it as? UIWindowScene }
        .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
        ?: return
    SKStoreReviewController.requestReviewInScene(escena)
}
