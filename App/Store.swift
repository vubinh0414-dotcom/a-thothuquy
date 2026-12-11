import Foundation

/// Hàng chờ các đoạn chữ nhận từ Phím tắt (file JSON trong máy).
/// App mở thì chuyển hàng chờ này vào giao diện rồi xóa các mục đã chuyển.
struct PendingItem: Codable, Identifiable {
    var id = UUID()
    var text: String
    var date: Date
}

enum Store {
    private static let lock = NSLock()

    private static var url: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("pending.json")
    }

    private static func read() -> [PendingItem] {
        guard let data = try? Data(contentsOf: url) else { return [] }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        return (try? dec.decode([PendingItem].self, from: data)) ?? []
    }

    private static func write(_ items: [PendingItem]) {
        let enc = JSONEncoder()
        enc.dateEncodingStrategy = .iso8601
        if let data = try? enc.encode(items) {
            try? data.write(to: url, options: .atomic)
        }
    }

    static func load() -> [PendingItem] {
        lock.lock(); defer { lock.unlock() }
        return read()
    }

    static func append(_ text: String) {
        lock.lock(); defer { lock.unlock() }
        var all = read()
        all.insert(PendingItem(text: text, date: Date()), at: 0)
        write(all)
    }

    static func remove(ids: [UUID]) {
        lock.lock(); defer { lock.unlock() }
        write(read().filter { !ids.contains($0.id) })
    }
}
