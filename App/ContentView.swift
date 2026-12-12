import SwiftUI

struct ContentView: View {
    @StateObject private var model = WebModel()
    @Environment(\.scenePhase) private var phase

    var body: some View {
        WebHost(model: model)
            .ignoresSafeArea()
            .onChange(of: phase) { _, newPhase in
                if newPhase == .active {
                    model.becameActive()
                    model.appState("active")
                } else {
                    model.appState("inactive")
                }
            }
    }
}
