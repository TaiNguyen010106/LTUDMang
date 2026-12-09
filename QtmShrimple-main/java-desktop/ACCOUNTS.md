# Tài khoản của bạn và các dịch vụ miễn phí

Không có tài khoản cloud nào được tạo tự động. Bạn cần tự đăng ký/xác minh email và điền credentials trên máy. Không gửi secret qua chat. Cấu hình localhost mới đã thay các địa chỉ mặc định của chủ cũ; tài khoản cũ và dữ liệu cũ không được sử dụng hoặc di chuyển.

## Dịch vụ nào cần

| Dịch vụ | Vai trò | Phương án |
| --- | --- | --- |
| MongoDB | Lưu tài khoản, quan hệ, chat, post | Mongo local qua Docker không cần tài khoản; hoặc Atlas Free cho nhiều máy |
| Cloudinary | Lưu ảnh/video/audio/file theo code hiện tại | Đăng ký gói Free, theo quota đang hiển thị trong console |
| Google OAuth | Nút đăng nhập Google | Một Google Cloud project và OAuth Web client của bạn |
| Gmail SMTP | Gửi OTP đăng ký/khôi phục | Gmail của bạn, bật 2-Step Verification và tạo App Password nếu tài khoản hỗ trợ |
| AI local | Dịch âm thanh | whisper.cpp + Qwen qua Docker; không cần khóa OpenAI hoặc dịch vụ trả phí |
| Cloudflare | DNS/tunnel nếu cần public | **Không phải Cloudinary**; code hiện không cần Cloudflare để chat local |

Đối chiếu tài liệu chính thức ngày 2026-11-27: [Atlas Free](https://www.mongodb.com/docs/atlas/tutorial/deploy-free-tier-cluster/), [Cloudinary integration](https://cloudinary.com/documentation/how_to_integrate_cloudinary), [Google OAuth client](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid), [Google App Password](https://support.google.com/accounts/answer/185833). Chọn tier Free hiển thị trong console; không bật nâng cấp hoặc tài nguyên trả phí. Không cam kết quota đủ mọi workload.

## 1. MongoDB

Nhanh nhất trên máy: mở Docker Desktop và chạy compose.mongo.yaml theo README. `.env` đã trỏ `mongodb://127.0.0.1:27017/shrimple`; collection được Mongoose tạo khi ứng dụng ghi dữ liệu.

Nếu dùng Atlas:

1. Tạo account/project thuộc bạn. Chọn **Free** cluster, không chọn Flex/dedicated có phí.
2. Tạo Database User cho ứng dụng; đây là user DB, khác tài khoản đăng nhập Atlas.
3. Network Access: cho IP của backend/máy bạn; cập nhật khi IP thay đổi.
4. Connect → Drivers → lấy URI, thêm database `shrimple`, URL-encode ký tự đặc biệt trong password.
5. Trên máy, sửa `server/.env`: `MONGODB_CONNECTIONSTRING`. Không đặt URI trong client hoặc Java.

Không cần đổi schema Java: web và desktop dùng cùng API. Restart backend sau khi đổi URI. DB mới trống là bình thường; không sao chép tài khoản/media của chủ cũ.

## 2. Cloudinary

1. Đăng ký Free và mở Console → API Keys.
2. Trên máy, điền cấu hình của đúng product environment vào `server/.env`: hoặc `CLOUDINARY_URL` nguyên chuỗi do Cloudinary cung cấp, hoặc ba biến riêng `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`. Không trộn URL của một product với API key/secret từ product khác.
3. Restart backend rồi thử upload avatar, ảnh chat, file/audio và video. Chọn file nhỏ để kiểm tra trước.

Không đặt API secret ở `.env` client hoặc `desktop.properties`. App đang upload có chữ ký từ backend nên không cần tạo unsigned preset để vượt qua backend. URL media cũ không tự chuyển sang cloud mới; media hiện chưa có cơ chế private CDN theo viewer hoàn chỉnh (QS-B11).

## 3. Google OAuth

1. Tạo Google Cloud project của bạn, cấu hình Google Auth Platform/consent screen. Nếu dùng chế độ testing, thêm email thử nghiệm theo console.
2. Tạo OAuth client loại **Web application** cho flow Google Identity Services đang có.
3. Cấu hình Authorized JavaScript origins cho frontend web, ví dụ `http://localhost:5173` khi dev. Khi triển khai thêm HTTPS origin của frontend.
4. Điền **cùng một Client ID** ở `server/.env` (`GOOGLE_CLIENT_ID`) và `client/.env.development` (`VITE_GOOGLE_CLIENT_ID`). Cấu hình Java `web.url` trỏ đến frontend có Google OAuth.
5. Restart backend/web/Java. Google Client ID là public; không đưa Google client secret vào frontend hay Java app.

Java Swing mở trình duyệt hệ thống tới `web.url/desktop-login`. Sau khi đăng nhập bằng Google ở web, session được chuyển về Java bằng code một lần + PKCE; access/refresh token không nằm trong URL. Google config và web phải truy cập được trên cùng máy.

## 4. Email OTP

Với Gmail của bạn, bật 2-Step Verification, tạo App Password nếu Google cho phép. Trong `server/.env`, điền `EMAIL_SERVICE=gmail`, `EMAIL_USER` là địa chỉ gửi và `EMAIL_PASS` là App Password. Không dùng mật khẩu Gmail thường.

Có thể dùng SMTP khác qua `EMAIL_HOST`, `EMAIL_PORT`, `EMAIL_SECURE`, hoặc các transport Brevo/webhook có sẵn trong mailer, nhưng chưa được kiểm tra với tài khoản của bạn.

Mailer hiện không in OTP ra log; thiếu transport trả lỗi gửi email và hủy OTP vừa tạo. Vì vậy cấu hình mặc định trống **chưa dùng được signup/Google signup/reset qua email**. Java UI sẽ hiện lỗi từ backend. Cấu hình SMTP ở backend trước khi thử; không bật lại việc ghi OTP để nộp demo trên hệ thống công khai.

## 5. Backend public hoặc nhiều máy

Web và Java Swing dùng chung REST, MongoDB và Socket.IO để nhắn tin thời gian thực. Trước khi build web production, đặt VITE_API_URL/VITE_SOCKET_URL/VITE_ASSET_BASE_URL trỏ đến backend của bạn.

Java `api.url` chỉ nhận HTTPS với backend remote; localhost dùng HTTP. Nếu triển khai qua Cloudflare, dùng domain/HTTPS/tunnel của bạn. Chưa có tunnel/domain/deployment nào được tạo trong công việc này.

Gọi khác mạng còn phụ thuộc STUN/TURN/NAT; code cũ chưa có TURN được nghiệm thu. Free cloud không đồng nghĩa bảo đảm cuộc gọi trên mọi mạng hoặc AI đủ nhanh. Không có quota, uptime hay chi phí hosting được cam kết ở đây.

## 6. Checklist tự điền, không chia sẻ secret

- [ ] DB local hoặc Atlas của mình đã chạy/kết nối.
- [ ] Cloudinary của mình upload được.
- [ ] SMTP của mình gửi OTP tới một địa chỉ thử nghiệm.
- [ ] Google Client ID khớp cả ba nơi và origins đúng.
- [ ] Web A ↔ Java B nhắn tin, reload giữ lịch sử.
- [ ] Hai thiết bị thử gọi/mic/camera và một file media.
- [ ] Nếu dùng dịch: AI health ready, clip audio thật được dịch, được người tham gia đồng ý.

Chỉ sau các bước này mới xác nhận đầy đủ chức năng trong môi trường của bạn.
