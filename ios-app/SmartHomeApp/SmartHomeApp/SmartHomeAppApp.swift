import SwiftUI
import SmartHomeKit

@main
struct SmartHomeAppApp: App {
    var body: some Scene {
        WindowGroup {
            Text("SmartHomeKit \(SmartHomeKit.version)")
        }
    }
}
