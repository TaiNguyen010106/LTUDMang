# Đối chiếu tính năng web và Java Swing

| Khu vực | Swing hiện có | Phần còn thiếu hoặc cần kiểm chứng |
| --- | --- | --- |
| Đăng nhập và tài khoản | Email/tên tài khoản, signup OTP, đăng nhập Google qua PKCE, refresh cookie trong phiên, đăng xuất, đặt lại/đổi mật khẩu, hoàn tất hồ sơ | Google OAuth và gửi SMTP thật cần cấu hình và kiểm thử |
| Hồ sơ và bạn bè | Sửa hồ sơ, vị trí hồ sơ và ảnh đại diện, tìm/gợi ý bạn, quản lý lời mời đến, xem lời mời đã gửi, hủy kết bạn, chặn/bỏ chặn, mở bài viết theo người dùng | Bố cục hồ sơ và các trường hiển thị công khai chưa giống web |
| Chat | Chat 1–1 và nhóm realtime, lịch sử phân trang, trạng thái chưa đọc, reaction, thu hồi, xóa với mình, ghim, chuyển tiếp, chia sẻ ảnh/tệp, ghi âm, tọa độ nhập tay, xem nội dung đã chia sẻ | Mở tệp/ảnh/audio trong trình duyệt hệ thống. Vị trí tự lấy từ thiết bị và trình phát media trong chat chưa chuyển |
| Nhóm và bình chọn | Tạo nhóm, cập nhật thông tin, quản lý thành viên/phân quyền, rời/xóa, tạo/đổi link mời, tạo mã QR và đọc từ ảnh, preview/xác nhận tham gia, tạo/vote/đóng poll | Chưa quét QR trực tiếp qua camera và chưa dựng mẫu TreeQR |
| Vẽ trong chat | Vẽ tự do, màu/cỡ bút, hoàn tác/xóa và đồng bộ nét qua sự kiện chung | Mở bằng cửa sổ Swing riêng. Chưa ghim nét lên từng tin, tẩy cục bộ hoặc xuất nét thành ảnh |
| Cuộc gọi | Signaling WebRTC gọi 1–1 thoại/video, nhận/từ chối, mute/camera, kết thúc. Phòng thoại nhóm có tham gia/rời, mute và thu nhỏ | Chưa nghiệm thu camera/micro hoặc đường truyền thật giữa Swing và web. Chưa có gửi camera và chia sẻ màn hình từ phòng nhóm hoặc dịch cuộc gọi |
| Bảng tin | Đọc feed/video, đăng chữ và ảnh/video, chỉnh nội dung/quyền xem, xóa, thích, bình luận/trả lời/reaction, đăng lại, lưu bài, tìm kiếm và xu hướng | Media mở ngoài ứng dụng. Chưa có trình phát video dạng cuộn và chi tiết bài như web |
| Thông báo và thiết lập | Danh sách cập nhật theo Socket.IO, đánh dấu đã đọc và xóa, cài đặt thông báo, riêng tư và yêu cầu xóa tài khoản | Chưa chuyển thao tác mở đích từ thông báo, ngôn ngữ và màu tùy chỉnh. Việc xóa tài khoản dùng hành vi backend hiện tại |
| Anti-Peep | Chưa chuyển | Mã web hiện diện trong repo. Luồng camera/enrollment/overlay cần đánh giá theo bản web đang bật và kiểm thử riêng |
| Giao diện | Màn đăng nhập bố cục hai cột, giao diện tối, rail điều hướng, danh sách hội thoại và bong bóng tin nhắn | Chưa đo độ tương đồng 95% hoặc duyệt mọi màn hình |

Mã Java nằm trong [source desktop](src/main/java/vn/shrimple/desktop). Các hợp đồng dùng chung và nội dung kiểm thử hiện tại có trong [thiết kế](../docs/design.md) và [evidence](../docs/validation/java-desktop.md).