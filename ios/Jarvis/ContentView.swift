import SwiftUI

/// Minimal screen to ask permission, add a reminder, fire a 10-second test, and see what is scheduled.
struct ContentView: View {
    @StateObject private var manager = JarvisReminderManager.shared
    @Environment(\.scenePhase) private var scenePhase

    @State private var title = ""
    @State private var fireDate = Date().addingTimeInterval(5 * 60)
    @State private var message = ""

    var body: some View {
        NavigationStack {
            List {
                Section("Status") {
                    statusRow("Notifications", manager.isAuthorized)
                    statusRow("Time Sensitive", manager.timeSensitiveAllowed)
                    if !manager.isAuthorized {
                        Button("Allow notifications") {
                            Task { await manager.requestAuthorization() }
                        }
                    }
                }

                Section("New reminder") {
                    TextField("What should Jarvis remind you about?", text: $title)
                    DatePicker("When", selection: $fireDate, in: Date()..., displayedComponents: [.date, .hourAndMinute])
                    Button("Schedule reminder") {
                        Task {
                            let name = title.trimmingCharacters(in: .whitespaces)
                            let ok = await manager.schedule(title: name.isEmpty ? "Reminder" : name, at: fireDate)
                            message = ok != nil ? "Scheduled for \(fireDate.formatted(date: .abbreviated, time: .shortened))"
                                                : "Pick a time in the future (and allow notifications)."
                            if ok != nil { title = "" }
                        }
                    }
                    Button("Test: fire in 10 seconds") {
                        Task {
                            let ok = await manager.schedule(
                                title: "Jarvis test", body: "Lock your phone and wait.",
                                at: Date().addingTimeInterval(10)
                            )
                            message = ok != nil ? "Test set. Lock the phone now." : "Allow notifications first."
                        }
                    }
                    if !message.isEmpty {
                        Text(message).font(.footnote).foregroundStyle(.secondary)
                    }
                }

                Section("Scheduled (\(manager.pending.count))") {
                    if manager.pending.isEmpty {
                        Text("Nothing scheduled").foregroundStyle(.secondary)
                    }
                    ForEach(manager.pending) { item in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.title).font(.headline)
                            if let d = item.fireDate {
                                Text(d.formatted(date: .abbreviated, time: .standard))
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                        .swipeActions(edge: .trailing) {
                            Button(role: .destructive) {
                                Task { await manager.cancel(id: item.id) }
                            } label: { Label("Delete", systemImage: "trash") }
                            Button {
                                Task { await manager.reschedule(id: item.id, to: Date().addingTimeInterval(15 * 60)) }
                            } label: { Label("+15 min", systemImage: "clock") }
                            .tint(.orange)
                        }
                    }
                }
            }
            .navigationTitle("Jarvis")
            .task {
                await manager.requestAuthorization()
            }
            .onChange(of: scenePhase) { phase in
                if phase == .active { Task { await manager.refreshStatus() } }
            }
        }
    }

    private func statusRow(_ label: String, _ ok: Bool) -> some View {
        HStack {
            Text(label)
            Spacer()
            Image(systemName: ok ? "checkmark.circle.fill" : "xmark.circle")
                .foregroundStyle(ok ? .green : .secondary)
        }
    }
}

#Preview { ContentView() }
