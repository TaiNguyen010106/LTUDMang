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

## Cập nhật chat Swing (2026-12-08)

- Điều hướng desktop có icon màu; bảng tin hiển thị preview ảnh và thumbnail video (phát bằng trình duyệt/ứng dụng hệ thống), hỗ trợ URL media tương đối và ảnh Cloudinary chuyển sang JPEG để preview.
- Chat hiển thị preview ảnh/thumbnail video, cung cấp mở/tải tệp, và hiển thị tọa độ kèm nút mở Google Maps. Khi Socket.IO mất kết nối, hội thoại đang mở đồng bộ tin mới nhất mỗi 2,5 giây; realtime vẫn là đường chính. Java có nút bắt đầu tin nhắn mới, reaction nhanh, panel thông tin và lớp chat bo tròn.
- Vẽ được tạm tắt ở Java theo yêu cầu; implementation `ChatDrawing` được giữ lại. File và voice vẫn phụ thuộc Cloudinary. Log người dùng đã cung cấp có `Invalid Signature`, nên cần sửa đúng cấu hình Cloudinary runtime phía backend; không đọc hoặc lưu secret. Web voice giờ dừng track microphone cả khi không có dữ liệu và hiển thị lỗi upload từ API.
- Backend lấy danh sách bạn bè và direct conversations song song trước khi đồng bộ hội thoại còn thiếu; test xác nhận hành vi tạo conversation cũ vẫn giữ. Đây là tối ưu giảm một lượt round-trip ở endpoint danh sách, chưa chứng minh đã xử lý độ trễ gần một phút.
- Kiểm tra trước đó: server **25 pass / 1 skip**; client **8/8 pass**, lint **0 lỗi / 9 cảnh báo**, build pass (3509 modules, cảnh báo chunk/import như trên); Java test **12/12 pass**.
- Cập nhật Java vị trí (2026-12-08): Maven biên dịch 17 source Java và chạy **14/14 tests pass**, gồm kiểm tra tọa độ hợp lệ. Chia sẻ vị trí mở trang localhost trong browser để xin quyền Geolocation rồi trả tọa độ về Swing; chưa kiểm thử tương tác cấp quyền hoặc định vị trên thiết bị thật. `mvnw.ps1 clean test` không xóa được JAR trong `target` do file đang bị tiến trình khác giữ mở; `mvnw.ps1 test` chạy thành công.
- VS Code Problems vẫn báo 35 lỗi `ChatPanel.java`, gồm helper bị cho là thiếu dù có trong file trên đĩa và lỗi ở dòng vượt EOF; chưa thể xác nhận đó là buffer chưa lưu hay Java Language Server cũ. Lệnh clean bị ngắt do có thao tác người dùng trong VS Code. Lần khởi chạy debugger mới báo Maven build exit code 1; nguyên nhân chi tiết chưa lấy được, nên chưa khởi chạy lại và chưa nghiệm thu camera, media Cloudinary, mạng gọi hoặc độ trễ thật.

## Làm mới giao diện Swing (2026-12-08)

- Bảng tin có tiêu đề/mô tả, tab có trạng thái hiện hành, khu vực tìm kiếm/đăng bài gọn hơn và thẻ bài bo góc với avatar, tên/tài khoản, thời gian tương đối. Thao tác sửa/quyền riêng tư/xóa bài của mình nằm trong menu `⋯`; thao tác thích, bình luận, lưu và đăng lại ở hàng riêng.
- Tin nhắn có dấu `⋯` khi rê/chọn; bấm khu vực dấu ba chấm hoặc chuột phải mở menu hành động. Bảng thông tin hội thoại được tổ chức thành phần đầu và các mục thao tác/nội dung/thành viên.
- Hồ sơ hiện giữ thông tin và chỉnh sửa cá nhân; thông báo, quyền riêng tư, mật khẩu, danh sách chặn và xóa tài khoản chuyển sang màn Cài đặt riêng. Các nút và tiêu đề nhóm trong bạn bè/thông báo dùng chung kiểu nút và phân cấp hàng mới.
- Kiểm tra: Maven đã biên dịch lại **17 source Java**; `mvnw.ps1 test` pass **14/14**. Thử mở UI bằng Java debugger nhưng tool báo Maven build exit 1 và không tạo debug session; không thử khởi chạy vòng lại. VS Code Problems vẫn liệt kê lỗi cú pháp cũ ở `ChatPanel.java`/`DesktopUi.java`, dù Maven vừa biên dịch thành công; nguyên nhân chênh lệch chưa xác định. Chưa duyệt trực quan tất cả màn hình/kích thước và chưa đo mức tương đồng với web; không xem kết quả build là nghiệm thu UI.

## Chỉnh theo ảnh người dùng (2026-12-08)

- Khôi phục nút chọn ảnh/video trong hộp đăng bài Swing sau khi người dùng làm rõ nút cần bỏ nằm trong hội thoại.
- Placeholder ảnh chat lỗi/đang tải gọn hơn (164 × 72), căn trái; lý do lỗi nằm trong tooltip và nhấp đúp vẫn mở URL media.
- Backend nay chấp nhận `CLOUDINARY_URL` hoặc ba biến riêng. Regression kiểm tra parse URL và cấu hình riêng; chưa upload live với Cloudinary product của người dùng. Cần restart backend sau cập nhật code; API secret không được đọc/in trong quá trình làm việc.
- Thêm seed demo chỉ cho `127.0.0.1`/`localhost`/`::1` và DB `shrimple_demo`. Seed đã tạo ba account local; script từ chối host/database khác và không đọc `server/.env`.
- Kiểm tra thực chạy: server **27 pass / 1 skip**; Java biên dịch 17 source, **14/14 tests pass**; `git diff --check` pass. Tài khoản demo chỉ dùng được khi backend nối đúng local DB `shrimple_demo`; chưa xác nhận backend đang dùng DB đó.
- Làm rõ giao diện hội thoại: bỏ nút bút vẽ khỏi header/menu chat web và menu công cụ chat; không xóa implementation/lớp nét vẽ. Trong Java, dấu `⋯` tròn nằm cạnh dưới, đối diện tin nhắn và luôn hiện; vùng click mở menu theo đúng cạnh đó. Bỏ nút Thao tác khỏi thanh tiêu đề; menu gắn trực tiếp với từng tin nhắn. Bảng thông tin cố định chiều cao hero, cấm cuộn ngang và xếp nút một cột. Java package/test pass **14/14**; client lint **0 lỗi/9 cảnh báo**, build pass với cảnh báo chunk/import đã biết.

## Sửa lỗi bố cục Video Swing (2026-12-09)

- Theo ảnh người dùng, gom player video và các thao tác thích/bình luận/lưu/đăng lại thành một cụm canh giữa; bỏ cột GridBag có trọng số đẩy cụm thao tác ra mép phải.
- Thay nhãn lượt thích/bình luận chứa HTML bị cấu hình Swing in nguyên văn bằng nhãn số lượng và mô tả riêng.
- `mvnw.ps1 -q -DskipTests package` hoàn tất; không chạy test. Đã khởi chạy JAR mới, nhưng tiện ích Computer Use không trả cửa sổ JVM trong danh sách cửa sổ để chụp xác nhận sau sửa; chưa nghiệm thu trực quan hoặc các màn khác.

## Co giãn giao diện Java theo kích thước cửa sổ (2026-12-09)

- Feed giới hạn thẻ bài ở 620 px như cột timeline web, giữ khung video trong 760 px và tính lại kích thước player theo viewport. Thumbnail bài viết được scale theo kích thước tile hiện tại; lưới 1/2/3/4 ảnh dùng khung cân đối. Đã bổ sung cuộn con lăn cho feed thường trong khi giữ cuộn từng video.
- Chat và danh sách cuộc trò chuyện theo chiều rộng viewport; panel thông tin và sidebar co theo kích thước cửa sổ. Ảnh tin nhắn giữ nguyên tỉ lệ, giới hạn theo chiều ngang còn trống; chiều cao hàng được tính lại khi preview ảnh tải xong hoặc viewport đổi cỡ. Tên tệp dài trong bubble ảnh được rút gọn thay vì ép rộng hàng.
- Renderer chat cache tối đa 512 biến thể hàng để cuộn không dựng lại cây Swing và scale ảnh mỗi lần vẽ; tin nhắn thay đổi và preview mới chỉ làm mới hàng liên quan. Kiểm tra Maven package với `-DskipTests` pass; chưa chạy tests hoặc kiểm tra cuộn trực quan.
- Java chat xử lý sự kiện Socket.IO `getOnlineUsers` theo danh sách ID đã được server lọc theo cài đặt riêng tư. Hiển thị chấm trạng thái ở avatar hội thoại 1-1, trạng thái hoạt động/ngoại tuyến ở header và thông tin chat, cùng trạng thái thành viên nhóm; xóa trạng thái tạm thời khi socket ngắt. Maven package với `-DskipTests` pass; chưa xác minh trực quan nhiều client.
- Thanh công cụ feed thu nhỏ ô tìm kiếm khi thiếu chỗ; form đăng nhập có thể co vào cột phải ở kích thước cửa sổ nhỏ hơn.
- `mvnw.ps1 -q -DskipTests package` pass sau cập nhật; không chạy tests. Chưa có screenshot kiểm tra trực quan sau sửa, do cửa sổ JVM không được công cụ Computer Use liệt kê.

## Hộp chọn tệp, ghi âm và nghe âm thanh trong Swing (2026-12-09)

- `AttachmentPicker`: hộp thoại tối, nhãn tiếng Việt, lối tắt thư mục, ảnh preview đọc bằng worker và xác nhận Gửi ảnh/Gửi tệp; chọn/hủy chưa gọi API. Chặn tệp trên 50 MiB trước khi upload, đồng bộ giới hạn upload hiện tại của backend.
- `VoiceNote`: nút micro trong composer, bắt đầu/dừng riêng, thời lượng và mức âm lấy từ PCM thực, dừng tự động sau 60 giây, nghe thử/ghi lại/gửi riêng. Hủy/đóng ngắt micro và xóa bản ghi chưa gửi; chờ player nghe thử nhả file trước khi chuyển quyền sở hữu file cho upload.
- `AudioPlayer`: điều khiển Swing trên JavaFX Media native, không gọi browser/WebView khi nghe âm thanh. Có phát/tạm dừng/tua, thời gian và lỗi tải; đóng/rời chat/chuyển hội thoại giải phóng player. Cloudinary WebM/OGG/Opus/FLAC dùng rendition MP3, URL vẫn qua allowlist media hiện có.
- `powershell -NoProfile -ExecutionPolicy Bypass -File .\mvnw.ps1 -q package` từ `java-desktop/` pass, **15/15 tests**, gồm regression cho URL audio và giữ kiểm tra host. `git diff --check` pass trên các file liên quan; có cảnh báo đổi LF/CRLF.
- Chạy GUI smoke bằng ảnh mẫu và WAV im lặng: chọn/confirm ảnh, mở/hủy recorder không thu micro, native WAV ready/play/pause/seek/close đều pass. Đã xem ảnh chụp hộp chọn ảnh, recorder và player dưới `java-desktop/target/ui-review/`. Lần đầu sandbox không truy cập Windows Shell; chạy cùng probe ngoài sandbox thành công. Cảnh báo JavaFX unnamed module/native access vẫn còn.
- Chưa thu micro thật, gửi bản ghi lên backend thật hoặc kiểm chứng rendition MP3 Cloudinary với tài khoản người dùng. Không gọi đây là nghiệm thu thiết bị hoặc codec đầy đủ.

## Định vị Windows trong Swing (2026-12-09)

- Thay `BrowserGeolocation` bằng `WindowsGeolocation` (.NET GeoCoordinateWatcher qua Windows PowerShell STA ẩn). Đã kiểm tra không còn consumer của bridge browser trước khi gỡ bridge và chuyển regression tọa độ sang provider mới. Không mở trình duyệt hoặc HTTP loopback cho vị trí.
- `LocationDialog`: người dùng chủ động Lấy vị trí, preview tọa độ/sai số, xác nhận Gửi; có thử lại, hủy và mở Cài đặt vị trí Windows. Hủy/rời chat/đổi hội thoại đóng tiến trình đang chờ. Giữ nguyên contract location `lat/lng/address` dùng chung với web.
- Validation: miền latitude/longitude, kiểu dữ liệu, độ chính xác không âm, timestamp không quá 120 giây/không tương lai quá 30 giây, output tối đa 4096 byte. Provider giới hạn 25 giây; Java timeout toàn tiến trình 35 giây. Không log tọa độ hoặc thay bằng vị trí giả khi không lấy được.
- `System.Device` tải được và khởi tạo `GeoCoordinateWatcher` được trên máy; kiểm tra cú pháp bridge bằng Windows PowerShell pass. Không gọi Start trong probe này, không thu tọa độ thật.
- Maven package và **20/20 tests pass** trong output riêng `java-desktop/target/location-review/`, với POM tạm chỉ đổi build.directory. `clean package` ở target mặc định bị khóa bởi JAR của client đang mở; không dừng client của người dùng. POM tạm đã xóa. Regression mới kiểm tra dữ liệu hợp lệ/lỗi/quyền/stale/output giới hạn/exit code/timeout/cancel trước và trong startup.
- GUI smoke bằng provider giả: preview và xác nhận Gửi, quyền bị từ chối, Hủy dọn tiến trình đều pass. Đã xem ảnh chụp `target/location-review/ui-review/location-preview.png` và `location-permission.png`. Không gửi tin qua backend thật hoặc định vị thiết bị thật; độ chính xác phụ thuộc provider và quyền Windows. `git diff --check` pass trên file liên quan.

## Reaction, chọn emoji và bình chọn trong chat Swing (2026-12-09)

- FR-09/FR-24: tách reaction khỏi text body, hiển thị chip icon/count trên text/image/video/audio/file/location/poll; nhận `messageReaction` cập nhật partial và invalidate cache dòng. Chip của mình có màu và giữ raw alias khi bấm lại để server bỏ chọn đúng reaction. Sáu icon cơ bản vẽ Java2D; emoji khác dùng font hệ thống, văn bản chat dùng logical font giữ dấu tiếng Việt.
- Bảng emoji cạnh input chèn tại caret/vùng chọn; menu và thanh reaction nhanh dùng cùng picker. Chat nhóm có nút tạo poll; form thêm/xóa 2–10 đáp án và kiểm tra question/option length như web, pending/lỗi giữ form để thử lại.
- Thẻ poll có đáp án bấm trực tiếp, đã chọn, phần trăm/số phiếu/tổng lượt, trạng thái kết thúc và nút đóng theo membership/creator/admin. Click trong renderer JList được định tuyến rõ; Enter mở menu. Request pending theo message, giữ dữ liệu cũ khi lỗi và cho thử lại; server vẫn là authority.
- Maven package ở output riêng `target/interactions-review/` pass, **28/28 tests**. Có **8 regression mới**: alias/raw toggle, reaction mọi type + socket update, closed/pending hit testing, populated voter/tổng phiếu, validation/font tiếng Việt, click vote→HTTP optionId + chống request trùng, quyền nút đóng, HTTP failure→retry. Test dùng HTTP loopback giả, không DB thật.
- GUI smoke pass với lịch sử mẫu: render reaction/poll, popup emoji, chèn thay selection, form tạo bình chọn; đã xem ảnh `target/ui-interactions/chat-reactions-poll.png`, `chat-emoji-picker.png`, `poll-composer.png`. Chưa chạy hai tài khoản Java↔web trên backend thật cho các thay đổi này; không tuyên bố nghiệm thu đa client. `git diff --check` pass; thay đổi chưa commit.

## Sửa emoji thành ô vuông trong Java (2026-12-09)

- Thay bộ icon sáu biểu tượng Java2D/font máy bằng 48 PNG Twemoji v14.0.2 đi kèm trong `src/main/resources/emoji/`. Cùng ảnh được dùng cho picker, input, message body và chip reaction; icon scale được cache. Có NOTICE, giấy phép CC BY 4.0 và manifest SHA-256; đã đối chiếu **48/48 hashes**.
- `EmojiText` dùng StyledDocument giữ nguyên Unicode và thuộc tính icon cho từng span UTF-16. View riêng xử lý leaf đổi từ chữ sang icon, tránh lỗi icon cuối dòng; dùng FlowStrategy phù hợp cho đoạn chữ/ảnh, wrap chuỗi emoji dài thành nhiều dòng cân đối. Chèn, xóa, selection/copy và con trỏ qua surrogate pair giữ dữ liệu Unicode; icon lặp không gộp thành một hình. Ô soạn giữ một dòng và có viewport cuộn ngang khi nội dung dài.
- `EmojiRenderingTest` có 6 ca: mọi asset có màu/không rơi về glyph, input/message giữ Unicode + đủ 48 span, emoji lặp và sửa/xóa, variation selector/offset, wrap + vẽ emoji cuối dòng, di chuyển con trỏ. `ChatInteractionsTest` thêm ca HTTP fake xác nhận content gửi backend đúng Unicode của cả palette, không phải ký tự thay thế của ảnh.
- Maven package ở output riêng `target/emoji-package/` pass, **35/35 tests**. Kiểm tra JAR chứa đúng 48 PNG + NOTICE + license pass. Không ngắt client đang mở hoặc ghi đè JAR đang dùng; POM kiểm tra tạm đã xóa.
- GUI smoke từ classpath JAR đóng gói pass; đã xem screenshot `target/emoji-review/emoji-in-compose-and-messages.png`, `emoji-picker-all-color.png`, `emoji-inserted.png`. Đã kiểm tra palette màu, đủ 48 emoji wrap trong tin, emoji lặp và chèn biểu tượng từng bị lỗi; dùng dữ liệu mẫu, không truy cập mạng trong luồng GUI. Backend thật Java↔web chưa chạy lại; kiểm tra payload dùng HTTP loopback.
- 48 emoji của picker không còn phụ thuộc font máy; emoji ngoài palette vẫn dùng fallback hệ thống. `fetch-emoji-assets.ps1` là utility maintainer tải release cố định qua mirror, không được ứng dụng gọi lúc chạy. `git diff --check` pass; thay đổi chưa commit.

## Viền nút cảm xúc trong chat Swing (2026-12-11)

- Nút cảm xúc dưới tin nhắn dùng nền bo tròn không viền. Ảnh render từ Swing xác nhận biểu tượng và số lượt ở cả hai bên hội thoại. Kiểm tra với dữ liệu mẫu xác nhận vùng bấm và trạng thái chờ vẫn hoạt động.
- `mvnw.ps1 '-Dmaven.test.skip=true' package` tạo JAR thành công. Kiểm tra giao diện sử dụng renderer Swing độc lập với backend.

## Huy hiệu tin nhắn chưa đọc trong Swing (2026-12-12)

- FR-24. Hiển thị huy hiệu đỏ theo hội thoại và tại mục Tin nhắn, ưu tiên hội thoại chưa đọc và cập nhật nội dung xem trước khi có tin mới.
- Tạo JAR thành công bằng `mvnw.ps1 '-Dmaven.test.skip=true' package`. Kiểm tra Swing với HTTP loopback xác nhận số đếm ban đầu, sự kiện tin mới, thứ tự hội thoại, `5+`, lọc danh sách, thao tác điều hướng, giữ trạng thái chưa đọc khi chat bị ẩn và xóa huy hiệu sau khi đọc. Đã xem ảnh render `java-desktop/target/unread-review/preview.png` với dữ liệu mẫu.
