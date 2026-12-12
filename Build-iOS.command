#!/bin/bash
# Dựng ThoThuQuy.ipa trên Mac chỉ bằng 1 thao tác. Đặt file này trong thư mục project (cạnh project.yml).
#   Cách 1: bấm đúp file này.
#   Cách 2 (nếu Mac chặn): mở Terminal, gõ  bash  rồi một dấu cách, KÉO file này vào cửa sổ Terminal, bấm Enter.
cd "$(dirname "$0")" || exit 1

pause() { echo; read -n 1 -s -r -p "Bấm phím bất kỳ để đóng..."; echo; }
fail() { echo; echo "$1"; pause; exit 1; }

command -v xcodebuild >/dev/null 2>&1 || fail "Máy này chưa có Xcode."
if xcodebuild -version 2>&1 | grep -qi "license"; then
  fail "Xcode chưa được đồng ý điều khoản. Mở app Xcode một lần, bấm Agree, rồi chạy lại file này."
fi

# Tự tải xcodegen nếu máy chưa có (tải bằng curl nên không bị Mac chặn)
if ! command -v xcodegen >/dev/null 2>&1; then
  T="$HOME/.xcodegen-tool"
  if [ ! -x "$T/xcodegen/bin/xcodegen" ]; then
    echo "Đang tải xcodegen..."
    mkdir -p "$T" \
      && curl -fsSL -o "$T/xcodegen.zip" "https://github.com/yonaskolb/XcodeGen/releases/latest/download/xcodegen.zip" \
      && unzip -q -o "$T/xcodegen.zip" -d "$T" \
      && xattr -dr com.apple.quarantine "$T" 2>/dev/null
    [ -x "$T/xcodegen/bin/xcodegen" ] || fail "Tải xcodegen lỗi (kiểm tra mạng của máy ảo)."
  fi
  export PATH="$PATH:$T/xcodegen/bin"
fi

# Nếu khi tải lên GitHub bị lồng cả project vào trong thư mục App thì Xcode thấy file trùng ("Multiple commands produce").
# Chuyển các thứ thừa (bản sao của project) ra ngoài, không xóa, để build được. Các file Swift thật trong App được giữ nguyên.
B="../App-thua-$(date +%H%M%S)"
for n in App Web android .github project.yml build-ipa.sh README.md Build-iOS.command ThoThuQuy.xcodeproj build; do
  if [ -e "App/$n" ]; then
    mkdir -p "$B" && mv "App/$n" "$B/" && echo "Đã chuyển App/$n (bản sao thừa) ra $B"
  fi
done
echo "Các file InfoPlist.strings đang có:"
find . -name InfoPlist.strings -not -path "./build/*"

echo "Đang tạo project..."
xcodegen generate || fail "xcodegen báo lỗi (có phải đang đứng trong thư mục có project.yml không?)."

echo "Đang build, mất vài phút..."
rm -rf build Payload ThoThuQuy.ipa
set -o pipefail
if xcodebuild -project ThoThuQuy.xcodeproj -scheme ThoThuQuy \
     -configuration Release -sdk iphoneos -destination 'generic/platform=iOS' -derivedDataPath build \
     CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" 2>&1 | tee build.log | tail -n 25
then
  APP="build/Build/Products/Release-iphoneos/ThoThuQuy.app"
  [ -d "$APP" ] || fail "Build xong nhưng không thấy ThoThuQuy.app. Chụp màn hình gửi Claude."
  mkdir Payload && cp -R "$APP" Payload/ && zip -qry ThoThuQuy.ipa Payload && rm -rf Payload
  echo
  echo "XONG. File ThoThuQuy.ipa nằm trong thư mục này."
  open -R ThoThuQuy.ipa 2>/dev/null || open .
else
  echo
  if grep -qi "is not installed" build.log; then
    echo "Thiếu nền tảng iOS cho Xcode. Gõ lệnh này (tải vài GB, cần mạng và chỗ trống), xong chạy lại file này:"
    echo "    xcodebuild -downloadPlatform iOS"
  else
    echo "Build lỗi. Chụp màn hình các dòng báo lỗi ở trên gửi cho Claude."
  fi
fi
pause
