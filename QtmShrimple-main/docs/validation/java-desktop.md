# Java desktop và cấu hình tài khoản riêng

## Hộp thoại tài khoản và backend cục bộ

Đã kiểm tra bố cục đăng ký, gửi mã khôi phục và nhập mã/mật khẩu mới trên Windows với dữ liệu mẫu. Các trường cùng chiều rộng, nút chính căn theo form. Bước nhập mã có gửi lại và đổi email. Maven package và 7 bài kiểm thử Java pass. MongoDB local lắng nghe cổng 27017, backend lắng nghe cổng 5001 và trả HTTP 400 đúng hợp đồng cho yêu cầu đăng nhập thiếu trường. Chưa gửi email OTP thật trong lần kiểm tra này. [Cách chạy backend](../../java-desktop/README.md#backend-cục-bộ).

## Bản Java Swing ngày 2026-12-02

Phạm vi QS-I24 / FR-24 gồm các màn hình Swing và kết nối đến backend Shrimple dùng chung. Gói chạy trên Windows tại `java-desktop/release/ShrimpleSwing/`. Danh sách chức năng và phần còn mở nằm trong [đối chiếu web và Swing](../../java-desktop/DIFFERENCES.md).

| Kiểm tra | Kết quả | Phạm vi |
| --- | --- | --- |
| Maven `clean package` | Pass, Java **7/7** | Auth REST/PKCE, refresh cookie, QR round-trip, hai peer WebRTC native kết nối với thiết bị audio giả lập |
| `npm --prefix server test` kèm `SHRIMPLE_JAVA_TEST_CLASSPATH` | Pass **25/25**, không skip | MongoDB và tài khoản tạm. Hai client Java và JavaScript gửi/nhận hai chiều trong chat riêng và nhóm. Client Java đọc lại lịch sử, đánh dấu đã đọc, tham gia/rời phòng gọi qua signaling |
| `npm --prefix client test` | Pass **8/8** | Tracker unit tests |
| `npm --prefix client run lint` | 0 lỗi, 9 cảnh báo hook dependencies | Bản web hiện tại |
| `npm --prefix client run build` | Pass, 3509 modules | Còn cảnh báo bundle lớn và static/dynamic import chung |
| `package.ps1 -SkipBuild` và khởi chạy gói Windows | Pass | Gói chứa đúng 11 JAR runtime từ Maven. Kiểm tra tên file không tìm thấy `.env` trong gói |
| Quan sát trên Windows | Đăng nhập, chat và bảng tin hiển thị | Kiểm tra trực quan ở kích thước mặc định. Chat/bảng tin dùng dữ liệu mẫu, không dùng tài khoản thật |

Còn mở hai giao diện web ↔ Swing trong cùng kịch bản người dùng, thiết bị camera/micro, cuộc gọi khác mạng, media Cloudinary, SMTP/OAuth và AI hoạt động thật. Tỷ lệ giao diện 95% chưa được đo. Gọi nhóm đã có luồng phòng thoại nhưng chia sẻ màn hình, gửi camera từ phòng nhóm và dịch cuộc gọi còn thiếu. JDK 25 phát cảnh báo native access khi test nạp WebRTC, cả bộ Java vẫn pass. [Hướng dẫn tái chạy](../../java-desktop/README.md).

## Evidence ngày 2026-11-29

> **Cập nhật 2026-11-29:** source hiện tại trong `java-desktop/` là Swing native, đã bỏ JCEF/web bundle. Login được dựng lại theo bố cục web; logo giữ đúng tỷ lệ, card có giới hạn kích thước. `localhost` được chuẩn hóa IPv4 cho Java HttpClient. Signup email/OTP dùng auth REST; Google mở web auth ngoài rồi nhận code PKCE tại loopback. Client production build pass; server suite 24/24; Java 5/5 test và package pass. OTP thật cần SMTP; Google live cần client ID/cấu hình OAuth; chưa dùng tài khoản thật.

## Kiểm tra native Swing (2026-11-29)

| Command/check | Kết quả | Giới hạn |
| --- | --- | --- |
| `java-desktop/mvnw.ps1 test` | 5/5 pass | Config, auth REST signup/OTP/refresh, desktop exchange, local callback state/PKCE |
| `server npm test` | 24/24 pass | Bao gồm kiểm tra đăng nhập bằng email và username trên MongoMemoryServer |
| `java-desktop/build.ps1` | Maven clean package thành công | Không chứng minh hành vi UI, parity hoặc runtime backend |
| `npm run build` ở `client/` | Vite build thành công | Không xác minh Google OAuth credentials hoặc email OTP trên máy thật |
| Backend `localhost:5001` | Listener hoạt động; `/api/auth/signin` trả 400 cho body `{}` | Không gửi hoặc kiểm tra thông tin đăng nhập người dùng |
| Frontend `localhost:5173/desktop-login` | HTTP 200 | Chưa thực hiện live browser Google OAuth |
| UI/native feature walkthrough | Chưa chạy đầy đủ | Chưa kiểm tra login với user thật, media, chat/realtime hay feature chưa port |

## Evidence lịch sử cho phiên bản hybrid (2026-11-27)

Ngày: 2026-11-27, Asia/Saigon. Scope: Java hybrid ở `java-desktop/`, kết nối backend hiện có, bỏ host tài khoản cũ, tạo cấu hình localhost mới và tài liệu khác biệt. Không deploy, không tạo tài khoản cloud, không dùng DB thật để chạy test.

## Thay đổi

- Java 17/Swing + JCEF Maven 152.0.6. Java phục vụ asset đóng gói qua HTTP loopback 5180; dùng cùng source React/CSS/asset, API/Socket.IO/DB với web. Build Java bỏ qua env client, chỉ chứa public resources.
- `DesktopConfig`, `WebBundleServer`, `DesktopAuth`, `ShrimpleDesktop`: runtime public config, profile Chromium riêng, local origin/state/nonce checks, native download, chặn điều hướng ngoài app và cấp lựa chọn media lúc khởi động.
- Google desktop đi qua browser hệ thống + PKCE grant 2 phút dùng một lần; thêm desktop-code/exchange, không truyền access/refresh token trong URL. Code grants ở RAM, chưa hỗ trợ backend nhiều instance.
- Bỏ hardcoded Render/Netlify của chủ cũ trong client env fallback, server CORS fallback và deploy proxies. Web production cần explicit endpoint/env của người dùng.
- Tạo private localhost configs mới từ setup `-LocalDefaults`, không có giá trị cloud/email/OAuth; JWT và AI key tạo ngẫu nhiên. Không đọc/in env cũ; trước khi tạo workspace chỉ có `.env.example`.
- Mailer bỏ log OTP và không trả thành công khi thiếu email transport. Có regression cho thiếu transport; chưa test gửi email thật.
- Lint ban đầu có 1 error/9 warnings; tách helper mention khỏi component với ba consumers để sửa lỗi Fast Refresh, giữ nội dung hàm.

## Kiểm tra thực chạy

| Command/check | Kết quả | Giới hạn |
| --- | --- | --- |
| `npm --prefix client ci --ignore-scripts`, server tương tự | Cài dependency thành công | Npm báo client 33 vulnerabilities, server 20 tại thời điểm cài; chưa sửa dependency hoặc audit toàn bộ |
| `npm --prefix client run lint` | 0 errors / 9 warnings | Còn hook dependencies; không dùng baseline 8 warnings trong tài liệu cũ làm số hiện tại |
| `npm --prefix client test` | 8/8 pass | Tracker unit suite; không camera |
| `npm --prefix server test` | 23/23 pass | MongoMemoryServer tạm, không DB thật; 20 cases có sẵn + PKCE unit + interop/session integration + mailer configuration |
| `java-desktop/build.ps1` | Vite 3509 modules, pass 15.88s; Maven BUILD SUCCESS | Mixed authStore import và large bundle warnings còn có |
| `npm --prefix client run build` | Pass, 3509 modules, 24.02s | Web bundle còn mixed import và large chunk warnings |
| Maven JUnit | 3/3 pass | URL validation, state/replay, static SPA resources/traversal/private paths và cross-origin rejection; không UI device |
| `run.ps1 -NoMedia` | Chromium native download/initialize thành công; process Java có title Shrimple Java; loopback trả HTTP cho signin | Không cấp camera/mic; đã dừng process thử sau smoke |
| Computer Use qua skill | Không kết nối được native pipe: system cannot find the file specified | Không screenshot/native UI walkthrough; không đo 95% |
| Docker compose mongo và AI CPU `config --quiet` | Pass | Docker daemon chưa chạy; không start DB, AI, tải model hoặc thử inference |
| Git ignore | Env thật, desktop.properties và target JAR đều ignored | Repo hiện là folder untracked trong Git cha; không commit/stage |
| `package.ps1 -SkipBuild` | Có `java-desktop/release/ShrimpleJava/` với JAR, lib, launcher và public config mẫu | Backend chạy riêng; không có env/profile thật trong gói |
| Packaged JAR inspection | Không env/desktop.properties; bundled JS không có host Render/Netlify cũ | Chỉ kiểm tra nội dung đóng gói, không chứng minh mọi network request runtime |
| PowerShell parser / backend node --check | Pass | Syntax, không thay runtime tests |

Integration interop tạo hai user fixture trong Mongo tạm, kết bạn, đăng nhập bằng API, cấp/exchange grant desktop, xác nhận refresh cookie khác browser, từ chối replay/sai verifier và nhận newMessage hai chiều cùng history. Đây là bằng chứng **protocol/session**, chưa phải hai người dùng thao tác trên UI web và Java thật. Test không dùng tài khoản/cloud/OTP/mật khẩu thật và không in fixture credentials.

## Giới hạn và việc cần hoàn tất

1. Người dùng chưa có Atlas/Cloudinary/Google/email riêng. Các phần này chưa được kích hoạt; hướng dẫn [ACCOUNTS](../../java-desktop/ACCOUNTS.md). Mongo local cũng cần Docker Desktop mở trước.
2. Mục tiêu Java thuần chưa được xác nhận. Bản này là hybrid dùng React trong Java shell, không phải port toàn bộ component/business logic sang Java. [Khác biệt](../../java-desktop/DIFFERENCES.md) ghi rõ trước khi dùng nộp đồ án.
3. Google thật, OTP/mail thật, upload Cloudinary, media codecs, QR camera, vị trí, screen share, WebRTC giữa thiết bị/mạng và AI chưa chạy. Không tuyên bố đầy đủ chức năng hoặc production-ready.
4. Source hiện tại chưa mount AntiPeepProvider và settings không có tab Anti-Peep; theme store ép dark. Giữ nguyên scope đó, không mô tả các tính năng này đã hoạt động trong app.
5. QS-B01/B02/B03/B05/B11 và các QA gates vẫn tồn tại. Java dùng cùng backend nên không giải quyết privacy, cascade deletion hoặc TURN/NAT chỉ bằng việc build desktop.

Không dùng kết quả test/build để khẳng định giao diện giống 95%, toàn bộ bài toán đã chuyển sang Java, hay cấu hình tài khoản cloud của người dùng đã hoàn tất.
