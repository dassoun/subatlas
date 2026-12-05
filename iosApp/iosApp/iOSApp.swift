import SwiftUI
import Shared

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea()
                // Connexion à Sensidive.com : sensidive://connect?server=…&code=… (l'ancien subatlas://connect est aussi accepté)
                .onOpenURL { url in
                    IncomingLink.shared.pending = url.absoluteString
                }
        }
    }
}
