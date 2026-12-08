# Shrimple Java Swing

Ứng dụng desktop dùng Java 17+ và Swing. Bản web React và ứng dụng desktop cùng kết nối đến backend Express, MongoDB và Socket.IO của Shrimple. Hai ứng dụng dùng chung tài khoản, bạn bè, cuộc trò chuyện và lịch sử.

## Chạy trên Windows

1. Tạo `java-desktop/desktop.properties` theo [cấu hình mẫu](desktop.properties.example). Đặt `api.url` trỏ đến cùng backend với web và `web.url` trỏ đến frontend. Dùng HTTPS khi backend ở máy khác.
2. Khởi chạy backend Shrimple bằng quy trình hiện có hoặc từ root với `.\java-desktop\start-server.ps1`. Xem cách chuẩn bị MongoDB, tài khoản và dịch vụ ở [ACCOUNTS](ACCOUNTS.md).
3. Chạy `.\java-desktop\run.ps1 -Build`. Dùng `.\java-desktop\package.ps1` để tạo gói Windows trong `java-desktop/release/ShrimpleSwing/`.
4. Mở web và đăng nhập hai tài khoản đã kết bạn. Chọn một hội thoại hoặc tạo nhóm. Gửi tin ở mỗi đầu và tải lại lịch sử để kiểm tra.

Email OTP và khôi phục mật khẩu cần SMTP. Đăng nhập Google sử dụng trình duyệt hệ thống với PKCE và cần cấu hình OAuth của web/backend. Tệp đính kèm và bài có ảnh/video cần Cloudinary. Gói Windows mang theo thư viện WebRTC native theo kiến trúc máy build.

### Backend cục bộ

Nếu `server/.env` trỏ đến MongoDB trên máy, mở Docker Desktop và chạy hai lệnh sau từ thư mục gốc dự án. Nếu dùng Atlas, chỉ chạy lệnh khởi động backend.

```powershell
docker compose -f .\java-desktop\compose.mongo.yaml up -d
.\java-desktop\start-server.ps1
```

Giữ cửa sổ PowerShell mở trong lúc sử dụng app. Desktop mặc định kết nối qua `http://127.0.0.1:5001`.

## Tính năng và kiểm thử

Đối chiếu từng khu vực với web ở [DIFFERENCES](DIFFERENCES.md). Kết quả chạy, phạm vi kiểm thử và các tiêu chí còn mở nằm trong [evidence Java desktop](../docs/validation/java-desktop.md).

Từ thư mục gốc dự án, chạy Java và bộ tích hợp thực với client Java và client JavaScript:

```powershell
.\java-desktop\mvnw.ps1 package
$shrimpleTarget = (Resolve-Path java-desktop/target).Path
$env:SHRIMPLE_JAVA_TEST_CLASSPATH = "$shrimpleTarget/test-classes;$shrimpleTarget/classes;$shrimpleTarget/lib/*"
try { npm --prefix server test }
finally { Remove-Item Env:SHRIMPLE_JAVA_TEST_CLASSPATH }
```

Bộ tích hợp tạo MongoDB và tài khoản riêng cho mỗi lượt chạy.
