# Thỏ thủ quỹ / Bunny Ledger
App bọc giao diện web (thư mục Web) cho iPhone (thư mục App) và Android (thư mục android).
Tên app tự đổi theo ngôn ngữ máy (tiếng Việt: Thỏ thủ quỹ; ngôn ngữ khác: Bunny Ledger).

## Dựng app
- iPhone: tab Actions, "Build IPA", Run workflow, tải artifact ThoThuQuy-ipa.
- Android: tab Actions, "Build Android APK", Run workflow, tải artifact ThoThuQuy-apk (file .apk). APK ký bằng khóa cố định trong repo nên bản sau cài đè lên bản trước được, không mất dữ liệu.

## Cách giao dịch vào app
- iPhone: Phím tắt "Thêm giao dịch từ thông báo" (tự động hóa theo thông báo ngân hàng).
- Android: app đọc thông báo trực tiếp (cấp quyền "Truy cập thông báo"), chỉ lưu thông báo của các app được chọn trong tab Rule.
- Ảnh chụp màn hình:
  - Android: bấm Chia sẻ ảnh, chọn Thỏ thủ quỹ. App tự đọc chữ trong ảnh rồi so khớp với mọi rule.
  - iPhone: tạo 1 phím tắt hiện trong bảng chia sẻ: Nhận Ảnh, "Trích xuất văn bản từ ảnh", rồi "Thêm giao dịch từ thông báo".

## Dữ liệu và đồng bộ
- Không còn Telegram / Cloudflare / thông báo 0h.
- Sao lưu và đồng bộ 2 máy chỉ qua Google Sheet (Apps Script), cài ở Tài khoản.
  - Máy chính: nhận thông báo, tự đẩy dữ liệu lên Sheet, ghi đè các máy phụ.
  - Máy phụ: chỉ xem báo cáo / tìm giao dịch, tự lấy dữ liệu mới từ Sheet, không bao giờ ghi lên Sheet.
- Nút Backup xuất file JSON (iPhone: bảng chia sẻ; Android: chọn nơi lưu). File backup không chứa link/token Sheet.
