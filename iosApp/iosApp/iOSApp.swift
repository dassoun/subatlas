import SwiftUI
import Shared

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .ignoresSafeArea()
                // Connexion à SubAtlas.com : subatlas://connect?server=…&code=…
                .onOpenURL { url in
                    IncomingLink.shared.pending = url.absoluteString
                }
        }
    }
}
