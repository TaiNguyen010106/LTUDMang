# NPT Browser — cập nhật giao diện FTP hai khung

## Thay đổi

Cửa sổ FTP Client đã được chuyển từ một danh sách file sang giao diện quản lý hai khung:

- **CLIENT (trái):** duyệt thư mục và file trên máy đang chạy NPT Browser.
- **SERVER (phải):** duyệt thư mục và file trên FTP Server đang kết nối.
- **→ Upload:** gửi các file được chọn từ CLIENT lên thư mục hiện tại của SERVER.
- **← Download:** tải các file được chọn từ SERVER về thư mục hiện tại của CLIENT.
- Có đường dẫn riêng cho từng bên, nút thư mục cha, làm mới, mở thư mục bằng cách nhấp đúp, hiển thị loại file/kích thước/ngày sửa.
- NPT Java FTP Server dùng dải Passive cố định TCP `50000-50100` để có thể cấu hình Windows Firewall cho kết nối từ máy Client khác.
- Khi tải xuống file đã tồn tại, ứng dụng hỏi xác nhận trước khi ghi đè.

## Kết nối

- NPT FTP Server tích hợp trong NPT Browser mặc định dùng port `2121`.
- Khi Client và Server nằm trên hai máy khác nhau, cho phép TCP `2121` và `50000-50100` inbound trên máy Server. Có script `scripts/Allow-NPT-Java-FTP-Firewall.ps1` để tạo rule Firewall.
- IIS FTP thường dùng port `21`.
- `localhost` chỉ dùng khi FTP Server chạy trên cùng máy với NPT Browser; nếu chạy trên máy/VM khác, nhập IP của máy Server.

## Kiểm thử đã thực hiện

- Biên dịch `FtpClientDialog.java` với Java 17: thành công.
- Kiểm thử tích hợp với `SimpleFtpServer`: kết nối, đăng nhập, LIST, STOR, RETR và so sánh nội dung byte đều thành công.
- Chưa kiểm thử tương tác giao diện đồ họa trên Windows/VMware trong môi trường đóng gói này; cần chạy trên máy Windows để xác nhận hiển thị và kết nối qua mạng LAN.

## Giới hạn hiện tại

- Hỗ trợ Upload/Download nhiều file được chọn cùng lúc.
- Có thể duyệt thư mục ở cả hai bên, nhưng chưa truyền nguyên thư mục.
- FTP thường không mã hóa thông tin đăng nhập/nội dung; chỉ dùng trong mạng lab tin cậy. Với triển khai thật nên dùng FTPS/SFTP.
