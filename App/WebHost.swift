import SwiftUI
import UIKit
import WebKit
import LocalAuthentication

/// Phục vụ các file giao diện web nằm trong thư mục Web của app qua địa chỉ app://local/...
final class AppSchemeHandler: NSObject, WKURLSchemeHandler {
    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let url = urlSchemeTask.request.url else {
            urlSchemeTask.didFailWithError(URLError(.badURL))
            return
        }
        var rel = String(url.path.dropFirst())
        if rel.isEmpty { rel = "index.html" }
        let ns = rel as NSString
        let ext = ns.pathExtension
        let name = ns.deletingPathExtension
        guard let fileURL = Bundle.main.url(forResource: name, withExtension: ext.isEmpty ? nil : ext, subdirectory: "Web"),
              let data = try? Data(contentsOf: fileURL) else {
            let resp = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
            urlSchemeTask.didReceive(resp)
            urlSchemeTask.didFinish()
            return
        }
        let headers = ["Content-Type": Self.mime(ext), "Content-Length": "\(data.count)", "Cache-Control": "no-cache"]
        let resp = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        urlSchemeTask.didReceive(resp)
        urlSchemeTask.didReceive(data)
        urlSchemeTask.didFinish()
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {}

    static func mime(_ ext: String) -> String {
        switch ext.lowercased() {
        case "html": return "text/html; charset=utf-8"
        case "js": return "text/javascript; charset=utf-8"
        case "json": return "application/json"
        case "css": return "text/css; charset=utf-8"
        case "png": return "image/png"
        case "svg": return "image/svg+xml"
        default: return "application/octet-stream"
        }
    }
}

/// Lấy màn hình trên cùng để hiện hộp thoại / bảng chia sẻ.
func topViewController() -> UIViewController? {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
    let window = scene?.windows.first(where: { $0.isKeyWindow }) ?? scene?.windows.first
    var top = window?.rootViewController
    while let next = top?.presentedViewController { top = next }
    return top
}

/// Ghi file tạm rồi mở bảng chia sẻ của iOS (Lưu vào Tệp, AirDrop...).
/// WKWebView không tải được file kiểu blob nên nút Backup phải đi đường này.
func shareFile(name: String, text: String) {
    let safe = name.replacingOccurrences(of: "/", with: "-")
    let url = FileManager.default.temporaryDirectory.appendingPathComponent(safe)
    do {
        try text.write(to: url, atomically: true, encoding: .utf8)
    } catch {
        return
    }
    DispatchQueue.main.async {
        guard let top = topViewController() else { return }
        let vc = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        top.present(vc, animated: true)
    }
}

/// WKWebView mặc định KHÔNG hiện alert / confirm / prompt của JavaScript (confirm luôn trả về false,
/// nên nút Xóa giao dịch, Khôi phục... bị thoát ngay). Lớp này hiện hộp thoại thật.
final class UIHandler: NSObject, WKUIDelegate {
    private var vi: Bool { Locale.preferredLanguages.first?.hasPrefix("vi") ?? false }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
        guard let top = topViewController() else { completionHandler(); return }
        top.present(alert, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: vi ? "Hủy" : "Cancel", style: .cancel) { _ in completionHandler(false) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) })
        guard let top = topViewController() else { completionHandler(false); return }
        top.present(alert, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String, defaultText: String?,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (String?) -> Void) {
        let alert = UIAlertController(title: nil, message: prompt, preferredStyle: .alert)
        alert.addTextField { $0.text = defaultText }
        alert.addAction(UIAlertAction(title: vi ? "Hủy" : "Cancel", style: .cancel) { _ in completionHandler(nil) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { [weak alert] _ in
            completionHandler(alert?.textFields?.first?.text)
        })
        guard let top = topViewController() else { completionHandler(nil); return }
        top.present(alert, animated: true)
    }
}

/// Nhận tin nhắn từ trang web: "ready" (đã tải xong), "haptic" (rung nhẹ khi chuyển tab)
/// và "export" (xuất file backup qua bảng chia sẻ).
final class Bridge: NSObject, WKScriptMessageHandler {
    var onReady: (() -> Void)?
    weak var web: WKWebView?
    private let haptic = UIImpactFeedbackGenerator(style: .light)

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let type = body["type"] as? String else { return }
        switch type {
        case "ready": onReady?()
        case "haptic": haptic.impactOccurred()
        case "export":
            if let name = body["name"] as? String, let text = body["text"] as? String {
                shareFile(name: name, text: text)
            }
        case "auth":
            authenticate(reason: body["reason"] as? String ?? "Mở khóa ứng dụng")
        default: break
        }
    }

    /// Face ID / Touch ID cho màn hình khóa. Không dùng mật mã máy làm đường vòng, thất bại thì người dùng nhập PIN của app.
    private func authenticate(reason: String) {
        let ctx = LAContext()
        ctx.localizedFallbackTitle = ""
        var err: NSError?
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &err) else {
            reply(false, "unavailable")
            return
        }
        ctx.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: reason) { ok, _ in
            DispatchQueue.main.async { self.reply(ok, nil) }
        }
    }

    private func reply(_ ok: Bool, _ err: String?) {
        let e = err.map { "'\($0)'" } ?? "null"
        web?.evaluateJavaScript("typeof onAuth === 'function' ? onAuth(\(ok), \(e)) : 0", completionHandler: nil)
    }
}

final class WebModel: ObservableObject {
    let webView: WKWebView
    private let bridge = Bridge()
    private let ui = UIHandler()
    private var ready = false

    init() {
        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(AppSchemeHandler(), forURLScheme: "app")
        cfg.userContentController.add(bridge, name: "native")
        webView = WKWebView(frame: .zero, configuration: cfg)
        webView.uiDelegate = ui
        bridge.web = webView
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = true
        bridge.onReady = { [weak self] in
            self?.ready = true
            self?.flush()
        }
        if let url = URL(string: "app://local/index.html") {
            webView.load(URLRequest(url: url))
        }
    }

    /// App vừa được mở lại: nhận tin từ Phím tắt và báo cho trang web (máy phụ tự lấy dữ liệu mới từ Sheet).
    func becameActive() {
        flush()
        if ready {
            webView.evaluateJavaScript("typeof onAppActive === 'function' ? onAppActive() : 0", completionHandler: nil)
        }
    }

    /// "active" / "inactive": để màn hình khóa che nội dung khi ra khỏi app và đòi PIN khi quay lại.
    func appState(_ state: String) {
        guard ready else { return }
        webView.evaluateJavaScript("typeof onAppState === 'function' ? onAppState('\(state)') : 0", completionHandler: nil)
    }

    /// Chuyển các tin trong hàng chờ vào giao diện, thành công rồi mới xóa khỏi hàng chờ.
    func flush() {
        guard ready else { return }
        let items = Store.load()
        guard !items.isEmpty else { return }
        let payload: [[String: Any]] = items.map {
            ["id": "n" + $0.id.uuidString, "text": $0.text, "ts": Int($0.date.timeIntervalSince1970 * 1000)]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: payload),
              let json = String(data: data, encoding: .utf8) else { return }
        webView.evaluateJavaScript("typeof ingestPending === 'function' ? ingestPending(\(json)) : -1") { result, _ in
            if let n = result as? Int, n >= 0 {
                Store.remove(ids: items.map { $0.id })
            }
        }
    }
}

struct WebHost: UIViewRepresentable {
    let model: WebModel
    func makeUIView(context: Context) -> WKWebView { model.webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
