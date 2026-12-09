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

### Tài khoản demo cục bộ

Để tạo ba tài khoản demo riêng, chạy MongoDB local rồi chạy từ thư mục gốc:

```powershell
docker compose -f .\java-desktop\compose.mongo.yaml up -d
npm --prefix server run seed:demo
```

Seed chỉ cho phép `localhost` và database `shrimple_demo`; không đọc `server/.env` và từ chối MongoDB bên ngoài máy. Tài khoản: `demo_linh`, `demo_minh`, `demo_an`; mật khẩu dùng chung `DemoPass123!`. Backend muốn đăng nhập được các tài khoản này phải kết nối local tới `mongodb://127.0.0.1:27017/shrimple_demo`; không đổi cấu hình database nếu chưa chắc backend đang dùng database nào.

## Tính năng và kiểm thử

Đối chiếu từng khu vực với web ở [DIFFERENCES](DIFFERENCES.md). Kết quả chạy, phạm vi kiểm thử và các tiêu chí còn mở nằm trong [evidence Java desktop](../docs/validation/java-desktop.md).

Tab Video dùng JavaFX Media để phát inline, tự chạy video đang xem và dừng video trước khi lướt sang bài khác. Maven tải và đóng gói các thư viện JavaFX phù hợp với nền tảng khi chạy `package`.

Trong chat, nút **Đính kèm → Hình ảnh / Tệp và âm thanh** mở hộp chọn tệp Swing có preview và nút xác nhận gửi. Nút micro cạnh ô soạn tin mở hộp **Bắt đầu ghi → Dừng ghi → nghe thử / Ghi lại → Gửi ghi âm** (tối đa 60 giây). Nhấn vào tin nhắn âm thanh để nghe, tạm dừng và tua ngay trong Java; không mở trình duyệt. Micro cần quyền trong Windows. Trình phát hỗ trợ codec native của JavaFX; ghi âm WebM/Opus từ Cloudinary được yêu cầu ở dạng MP3.

Nút **mặt cười** cạnh ô soạn mở bảng emoji và chèn vào vị trí con trỏ hoặc thay phần đang chọn. Chọn tin nhắn để thả reaction nhanh, hoặc mở `⋯ → Bày tỏ cảm xúc`; reaction hiện thành icon và số lượng dưới cả tin chữ/ảnh/âm thanh/tệp. Bấm reaction của mình để bỏ chọn. Trong chat nhóm, nút **biểu đồ** mở form tạo bình chọn; bấm trực tiếp đáp án trên thẻ để chọn/bỏ chọn, hỗ trợ nhiều phương án nếu poll cho phép. Thẻ hiện phần trăm, số phiếu và nút Kết thúc cho người có quyền; Enter ở tin nhắn mở menu thao tác bằng bàn phím.

48 emoji trong bảng chọn dùng ảnh màu đi kèm cho cả ô soạn, nội dung tin và reaction; ứng dụng không cần tải emoji khi chạy. Chữ gửi lên server vẫn là Unicode, có thể sao chép và đọc ở web. Emoji ngoài bộ 48 vẫn phụ thuộc font máy. Đồ họa: [Twemoji v14.0.2](https://github.com/twitter/twemoji/tree/v14.0.2), Twitter, Inc. và contributors, CC BY 4.0; xem [NOTICE và nguồn](src/main/resources/emoji/NOTICE.txt), [giấy phép](src/main/resources/emoji/LICENSE-GRAPHICS.txt). `fetch-emoji-assets.ps1` chỉ dành cho maintainer cập nhật asset từ release đã ghim, không chạy trong ứng dụng.

**Đính kèm → Chia sẻ vị trí hiện tại → Lấy vị trí** sử dụng dịch vụ vị trí Windows qua Windows PowerShell/.NET Framework. Tọa độ và sai số được xem trước trong Swing; chỉ nhấn **Gửi vị trí** mới gửi vào chat. Nút **Cài đặt vị trí Windows** mở trang quyền vị trí của hệ điều hành; bật dịch vụ vị trí và quyền cho ứng dụng desktop nếu đang tắt. Không mở trình duyệt hoặc lấy vị trí qua API IP. Nếu máy không có dữ liệu mới, ứng dụng báo lỗi và cho thử lại; không tự điền tọa độ. Chỉ hỗ trợ Windows, cần Windows PowerShell và provider vị trí của máy hoạt động.

Từ thư mục gốc dự án, chạy Java và bộ tích hợp thực với client Java và client JavaScript:

```powershell
.\java-desktop\mvnw.ps1 package
$shrimpleTarget = (Resolve-Path java-desktop/target).Path
$env:SHRIMPLE_JAVA_TEST_CLASSPATH = "$shrimpleTarget/test-classes;$shrimpleTarget/classes;$shrimpleTarget/lib/*"
try { npm --prefix server test }
finally { Remove-Item Env:SHRIMPLE_JAVA_TEST_CLASSPATH }
```

Bộ tích hợp tạo MongoDB và tài khoản riêng cho mỗi lượt chạy.
