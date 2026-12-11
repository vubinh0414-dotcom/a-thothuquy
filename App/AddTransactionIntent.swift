import AppIntents

/// Hành động hiện trong app Phím tắt: "Thêm giao dịch từ thông báo".
struct AddTransactionTextIntent: AppIntent {
    static let title: LocalizedStringResource = "Thêm giao dịch từ thông báo"
    static let description = IntentDescription("Gửi nội dung thông báo ngân hàng vào Thỏ thủ quỹ.")
    static let openAppWhenRun: Bool = false

    @Parameter(title: "Nội dung")
    var text: String

    static var parameterSummary: some ParameterSummary {
        Summary("Thêm giao dịch từ \(\.$text)")
    }

    func perform() async throws -> some IntentResult & ProvidesDialog {
        Store.append(text)
        return .result(dialog: "Đã lưu")
    }
}

struct ThoThuQuyShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: AddTransactionTextIntent(),
            phrases: ["Thêm giao dịch trong \(.applicationName)"],
            shortTitle: "Thêm giao dịch",
            systemImageName: "plus.circle"
        )
    }
}
