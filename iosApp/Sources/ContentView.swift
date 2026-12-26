import SwiftUI
import shared

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        LanBridge.shared.provider = NativeLAN.sharedInstance
        PlayerEngineBridge.shared.engine = MPVPlayerEngine.sharedInstance.controller
        PlayerEngineBridge.shared.video = MPVPlayerEngine.sharedInstance
        PlayerEngineBridge.shared.cast = NativeCast.shared
        PlayerEngineBridge.shared.trust = NativeTrust.shared
        PlayerEngineBridge.shared.scrubThumbnails = NativeScrubThumbnails.shared
        HlsCrypto.shared.bridge = NativeHlsCrypto.shared
        return MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            .onOpenURL { url in
                IosExternalOpen.shared.open(url: url)
            }
            .ignoresSafeArea(.keyboard) // Compose handles the keyboard itself
            .ignoresSafeArea(.all)      // edge to edge; Compose applies the safe-area insets
            // Never let the black window show through if the Compose view is ever inset.
            .background(Color(UIColor.systemBackground).ignoresSafeArea())
    }
}
