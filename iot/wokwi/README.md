# Bản Wokwi — ESP32-C3 + OLED 128×64

Mô phỏng dùng ESP32-C3-DevKitM-1 (cùng chip với Super Mini thật), SDA GPIO2,
SCL GPIO1, OLED SSD1306. Java gửi bitmap nên hỗ trợ tiếng Việt, Trung và Anh;
chữ rộng hơn 128 pixel tự chạy ngang như bản thật.

## Chạy trên website Wokwi

1. Mở https://wokwi.com/projects/new/esp32-c3 .
2. Thay nội dung `sketch.ino`, `diagram.json` bằng hai file cùng tên trong thư mục này.
3. Thêm hai file `DemoConfig.h` và `libraries.txt`, dán nội dung tương ứng.
   Bốn file cần trên web: `sketch.ino`, `DemoConfig.h`, `diagram.json`, `libraries.txt`.
   Có bản đóng gói `wokwi-project.zip` để lưu/chuyển bốn file, không cần copy `.pio` lên web.
4. Bấm nút Play. Serial Monitor cần hiện `OLED I2C: detected` rồi `ONLINE`.
   OLED hiện `MQTT connected`, mã `B15A0C`.
5. Trên máy tính, mở `../start-wokwi-client.cmd`.
   Client tự chọn chế độ **Wokwi (Internet)** với:
   - Broker: `tcp://broker.hivemq.com:1883`
   - Mã thiết bị: `B15A0C`
6. Bấm **Kết nối MQTT**, chờ trạng thái ONLINE (hoặc trạng thái gần nhất của mô phỏng).
   Nhập `Xin chào! 你好! Hello!`, bấm **Gửi lên màn hình**.
   Đợi `DISPLAYED` rồi quan sát chữ chạy trên OLED trong Wokwi.
7. Thử `Hi`: chữ ngắn đứng yên. Thử thay tốc độ 20 / 80 ms rồi gửi lại.

Không cần chạy broker LAN trên máy tính cho chế độ Wokwi mặc định.
Khi đổi chế độ trong client, cần bấm **Kết nối MQTT** lại để chuyển kết nối thực tế.

## Wi-Fi và broker khác bản thật thế nào?

Mô phỏng tự kết nối `Wokwi-GUEST` không mật khẩu. Không dùng tab cài Wi-Fi để cấu hình
SSID nhà bạn cho Wokwi. Tab đó dành cho ESP thật.

Gateway công cộng của Wokwi truy cập Internet nhưng không truy cập LAN máy bạn,
nên broker `192.168.1.5` không dùng được với cấu hình mặc định này.
Nếu có Private Gateway, có thể đổi `MQTT_HOST` trong `DemoConfig.h` thành
`host.wokwi.internal`, Java dùng `tcp://127.0.0.1:1883` và chạy broker local.
Tham khảo https://docs.wokwi.com/guides/esp32-wifi .

Broker công cộng không có tài khoản/TLS: chỉ nhập nội dung demo, không gửi mật khẩu hay
thông tin riêng tư. Topic mô phỏng tách khỏi ESP thật:

```text
bangtin/B15A0C/command
bangtin/B15A0C/status
```

Nếu chia sẻ bản sao cho nhóm khác, đổi DEVICE_ID thành 6 ký tự hex khác trong
`DemoConfig.h` và đổi `device` trong `../java-client/wokwi.properties` cho trùng nhau.

## Build tại máy và Wokwi VS Code

```powershell
cd C:\code\LTM\iot\wokwi
python -m platformio run
```

Đã có `platformio.ini` và `wokwi.toml`; chọn cấu hình này trong Wokwi VS Code
(lệnh **Wokwi: Select Config File**) rồi **Wokwi: Start Simulator** nếu đã có
extension/giấy phép phù hợp. Phần `src/main.cpp` chỉ include sketch để bản build local
và bản web dùng cùng mã nguồn.

Tài liệu chính thức:
- Board C3: https://docs.wokwi.com/guides/esp32
- OLED: https://docs.wokwi.com/parts/board-ssd1306
- Cấu hình VS Code: https://docs.wokwi.com/vscode/project-config

## Khi không nhận nội dung

- Serial `MQTT error: -2`: chưa mở được kết nối broker; kiểm tra Internet, host và cổng.
- Client phải dùng broker và mã thiết bị giống `DemoConfig.h`.
- Trạng thái ONLINE là tin retain gần nhất; hãy chờ DISPLAYED sau mỗi lần gửi để xác nhận nhận lệnh.
- Khi mô phỏng khởi động lại, nội dung trong RAM bị mất; gửi lại từ Java.
