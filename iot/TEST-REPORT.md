# Kết quả kiểm tra — 2026-11-14

- Java client: biên dịch thành công với JDK 25; mở cửa sổ Swing thành công.
- Font Noto Sans CJK: vẽ thành công `Xin chào! 你好! Hello!`.
- Kiểm tra chiều rộng nội dung ngắn/dài, từng pixel sau mã hóa, giới hạn 2048 pixel: PASS.
- Truyền nguyên payload bitmap giữa hai Java MQTT client qua aMQTT localhost: PASS.
- Firmware ESP32-C3: build thành công, RAM tĩnh 56204/327680 byte,
  flash 789482/1310720 byte.
- Nạp COM12: thành công; esptool xác minh hash dữ liệu flash.
- Chip thực: ESP32-C3 revision v0.4, flash 4MB, MAC `20:6e:f1:6b:6d:fc`.
- Chẩn đoán qua USB sau nạp: device `6B6DFC`, `OLED I2C: detected`,
  AP cấu hình `ESP-SETUP-6B6DFC`, chưa kết nối Wi-Fi/MQTT.
- Chưa xác minh bằng mắt hình ảnh trên OLED; chưa chạy trọn luồng từ Java qua MQTT
  tới board thật vì cần người dùng nhập thông tin Wi-Fi trên client.

Broker đang nghe TCP 1883. IP Wi-Fi máy tính lúc triển khai là `192.168.1.5`.
Xem README để cấu hình Wi-Fi lần đầu và chạy lại chương trình.

## Bản Wokwi

- Đã thêm sketch ESP32-C3, sơ đồ OLED SDA=2/SCL=1, thư viện cố định phiên bản,
  cấu hình PlatformIO và Wokwi VS Code.
- Build `wokwi-c3`: PASS, RAM tĩnh 55692/327680 byte,
  flash 755314/1310720 byte. Wrapper PlatformIO include đúng sketch dùng trên web.
- Kiểm tra tên chân trong diagram theo định nghĩa board chính thức Wokwi:
  GPIO2, GPIO1, 3V3.1, GND.1.
- Java đã biên dịch lại với lựa chọn ESP thật / Wokwi và launcher Wokwi riêng.
- Font, bitmap và MQTT roundtrip qua `broker.hivemq.com:1883`: PASS.
  Kiểm tra dùng client ID/topic ngẫu nhiên, không retain dữ liệu test.
- Mã mô phỏng `B15A0C`, broker Internet được cấu hình thống nhất ở hai phía.
- Đã đóng gói bốn file web vào `wokwi/wokwi-project.zip`.
- Chưa chạy simulator hoặc xác minh OLED ảo: công cụ UI báo không có browser khả dụng.
  Build và MQTT roundtrip không thay thế kiểm thử trọn luồng trong Wokwi.
