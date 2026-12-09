# Báo cáo kiểm thử NPT Browser 1.3.0 (Bản sửa triệt để 3 lỗi: Focus Tìm kiếm lần 2, Thanh Tab/Lịch sử & Lỗi Ký tự/Font chữ)

Cập nhật: 17/10/2026 (Asia/Saigon).

## Kết quả biên dịch & kiểm thử tự động

- Biên dịch sạch toàn bộ `src/main/java` và `src/test/java` bằng `javac -encoding UTF-8 --release 17`: **thành công (0 lỗi)**.
- Làm sạch hoàn toàn các class cũ trong `release/npt-browser-1.3.0-all.jar` trước khi đóng gói class mới (loại bỏ các inner class rác còn sót từ các bản trước).
- Chạy `ManualTestRunner` trực tiếp trên JAR phát hành: **37 đạt, 0 không đạt**.
- Kết xuất ảnh chụp bố cục giao diện thực tế (`NPTBrowser-1.3.0-preview.png`) để kiểm chứng trực quan thanh Tab Bar ngang, các icon vector Java2D và hiển thị tiếng Việt.

## Nguyên nhân gốc rễ & Bản sửa cho 3 lỗi người dùng phát hiện

### Lỗi 1: Tìm kiếm xong lần 1 thì không nhập lại vào thanh URL/tìm kiếm được nữa
- **Nguyên nhân gốc rễ:**
  1. Khi tìm kiếm lần 1 từ Trang chủ, `BrowserPanel` chuyển sang card `"browser"` chứa `CefBrowserWr` (cửa sổ con Win32 `HWND` chạy trên luồng riêng của Chromium). Cửa sổ con Chromium lập tức gọi Win32 `::SetFocus(cef_hwnd)` để giữ bàn phím.
  2. Trong OpenJDK 17 (`java.awt.Component.requestFocusHelper`), lời gọi `addressField.requestFocusInWindow()` luôn truyền `focusedWindowChangeAllowed = false`. Thậm chí khi người dùng bấm chuột vào `addressField`, `requestFocusHelper` thấy sự kiện gốc là `MouseEvent` trong cùng một `Window` nên cũng ép `focusedWindowChangeAllowed = false`. Khi cửa sổ giữ focus Win32 là `cef_hwnd` (thuộc luồng ngoại lai của Chromium), AWT từ chối gọi `::SetFocus(awt_frame_hwnd)`.
  3. Trong CEF chế độ windowed trên Windows, `browser.setFocus(false)` không tự trả focus về cửa sổ cha, trong khi việc chuyển tab lại gọi `setWindowVisibility(false)` (`ShowWindow(SW_HIDE)`) buộc Windows (`user32.dll`) trả focus bàn phím về `BrowserFrame`.
- **Cách sửa triệt để:**
  1. Bổ sung `releaseNativeFocusFromBrowser(tab)`: khi người dùng nhấn Enter, nhấn `Ctrl+L` / `Alt+D`, hoặc bấm chuột vào thanh URL, hệ thống gọi `browser.setFocus(false)` kèm xung `setWindowVisibility(false); setWindowVisibility(true)` trên cùng một nhịp EDT để buộc `user32.dll` nhả focus khỏi `cef_hwnd` về `BrowserFrame` ngay lập tức mà không cần chuyển tab.
  2. Gọi `window.requestFocus()` và `addressField.requestFocus()` (thay vì `requestFocusInWindow()`) bên trong `SwingUtilities.invokeLater(...)` để `focusedWindowChangeAllowed = true`.
  3. Chặn `onSetFocus` với `FOCUS_SOURCE_NAVIGATION` trả về `true` để Chromium không tự cướp focus khi đang tải trang.
  4. Trong `CefKeyboardHandler.onPreKeyEvent`, nếu người dùng gõ phím ngay khi `addressFocusLock` đang bật mà focus Win32 chưa kịp chuyển xong, ký tự gõ (`KEYEVENT_CHAR`, `Backspace`, `Enter`) được chuyển tiếp trực tiếp vào `addressField`.
  5. Thêm nút **`×` (Xóa nhanh)** và nút **`➜` (Đi/Tìm kiếm)** ngay bên phải thanh URL để chỉ cần 1 cú nhấp chuột là xóa trắng và nhập từ khóa mới.

### Lỗi 2: Thanh Tab Bar bị loạn và không ghi nhớ lịch sử
- **Nguyên nhân gốc rễ:**
  1. Bản 1.2.0–1.3.0 giấu danh sách tab vào một popup nổi (`expandedTabs`) bung ra khi rê chuột vào thanh dọc bên trái, đồng thời mỗi khi trang web phát sự kiện `onLoadingStateChange`, `onTitleChange`, `onAddressChange` (hàng chục lần mỗi giây khi tải trang), hàm `refreshTabSurfaces()` lại gọi `removeAll()` xóa trắng và tạo lại toàn bộ nút tab ngay dưới con trỏ chuột, làm danh sách tab nhấp nháy, mất click và che khuất trang web.
  2. Mỗi tab khởi tạo Chromium ở `"about:blank"` nhưng không có danh sách lịch sử điều hướng riêng (`NavHistoryStep`). Khi từ Trang chủ (`npt://home`) mở `youtube.com` rồi bấm **Back (`‹`)**, trình duyệt hoặc không lùi được, hoặc lùi về `"about:blank"` (màn hình đen) thay vì quay lại Trang chủ; khi bấm **Home (`⌂`)** thì cả nút Back lẫn Forward đều bị khóa cứng. Ngoài ra ứng dụng chưa có kho lưu lịch sử duyệt web/tìm kiếm.
- **Cách sửa triệt để:**
  1. Đưa **Thanh Tab Ngang cố định lên phía trên cùng** (`topTabStrip`, luôn hiển thị rõ icon, tiêu đề tab, nút đóng `×` và nút `+ Tab mới`). Cập nhật tiêu đề/trạng thái tab **tại chỗ (`TabChip.refresh()`)** mà không gọi `removeAll()` khi đang tải trang, loại bỏ hoàn toàn popup nổi gây loạn giao diện.
  2. Thiết lập bộ nhớ lịch sử riêng cho từng tab (`List<NavHistoryStep> historyEntries`, `historyIndex`): ghi nhận đầy đủ từ `Trang chủ (npt://home)` qua từng URL/từ khóa tìm kiếm. Nhấn **Back (`‹`)** từ trang web đầu tiên sẽ quay về đúng **Trang chủ SPACE** (không bao giờ rơi vào `"about:blank"` đen) và cho phép nhấn **Forward (`›`)** để tiến tới lại trang web.
  3. Bổ sung `HistoryStore` lưu bền toàn bộ lịch sử tìm kiếm và duyệt web theo chuẩn UTF-8 tại `config/history.properties`, kèm nút **Lịch sử (`Ctrl+H`)** trên thanh công cụ và thanh rail trái để xem lại, mở lại trang hoặc xóa lịch sử.

### Lỗi 3: Lỗi ký tự và font chữ (ô vuông `□` / vỡ font)
- **Nguyên nhân gốc rễ:**
  1. Bản cũ dùng trực tiếp 14 ký tự Unicode đặc biệt (`⌕`, `⌂`, `↻`, `☆`, `★`, `⚙`, `⚡`, `⬡`, `◈`, `◉`, `♨`, `▶`, `➜`, `＋`) trộn lẫn với chữ tiếng Việt trên font vật lý `new Font("Segoe UI", ...)` và `new Font("Segoe UI Symbol", ...)`. Trên Windows 11, `Segoe UI` thiếu các glyph hình học (`⬡`, `◈`, `⌕`, `⌂`, `⚡`, `♨`) nên hiển thị thành ô vuông `□`, còn `Segoe UI Symbol` thiếu nguyên âm tiếng Việt có dấu kết hợp (`ớ`, `ư`, `ệ`) nên làm lỗi chữ tiếng Việt.
  2. Trong `NptBrowserApp.java`, `CefSettings.locale` được đặt là `"vi-VN"`, nhưng thư mục `locales/` của Chromium chỉ có tệp `vi.pak` (không có `vi-VN.pak`), làm Chromium không nạp được gói ngôn ngữ và bảng font mặc định.
- **Cách sửa triệt để:**
  1. Xây dựng lớp `VectorIcon` vẽ toàn bộ 22 biểu tượng giao diện (Back, Forward, Reload, Stop, Home, Search, Go, Clear, History, Bookmark, Settings, Plus, Close, Minimize, Maximize, Bolt, Globe, Shrimple, GitHub, Java, YouTube) bằng hình học vector `Graphics2D` khử răng cưa — **không dùng bất kỳ ký tự icon Unicode nào trong văn bản UI**.
  2. Xây dựng lớp `UiFonts` tự động kiểm tra `Font.canDisplayUpTo` với bảng chữ cái tiếng Việt đầy đủ dấu và áp dụng đồng bộ cho toàn bộ `UIManager`.
  3. Đổi `CefSettings.locale = "vi"` khớp chính xác với `locales/vi.pak` của JCEF/Chromium.
