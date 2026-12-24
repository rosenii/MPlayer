import SwiftUI
import shared

@main
struct iOSApp: App {
    init() {
        NSSetUncaughtExceptionHandler { exception in
            AppLog.shared.crashText(
                threadName: Thread.current.name ?? "main",
                message: "\(exception.name.rawValue): \(exception.reason ?? "")",
                detail: exception.callStackSymbols.joined(separator: "\n")
            )
        }
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
