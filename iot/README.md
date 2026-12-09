# Bảng thông báo ESP32-C3 + Java + MQTT

Nhập tiếng Việt, Trung, Anh trong Java Swing. Java dựng chữ thành bitmap đen trắng,
gửi MQTT tới ESP32-C3. Nội dung rộng hơn 128 pixel sẽ cuộn ngang; nội dung ngắn đứng yên.
Firmware giới hạn 2048 × 64 pixel, cỡ chữ 12–48, tốc độ 10–500 ms/bước.
Nội dung đang hiển thị nằm trong RAM: mất khi tắt nguồn.

## Phần cứng

- ESP32-C3 Super Mini, USB có dây dữ liệu.
- Màn GME12864-41 V3, bản này dùng driver **SSD1306 I2C 128×64**.
  Firmware dò địa chỉ 0x3C và 0x3D. Mã trên PCB chưa đủ xác nhận controller;
  nếu màn đáp ứng I2C nhưng không hiển thị đúng, cần xác minh chip và đổi driver.

| Màn hình | ESP32-C3 |
|---|---|
| SDA | GPIO2 |
| SCK/SCL | GPIO1 |
| VDD | 3V3 |
| GND | GND |

Không nối mức logic 5V vào GPIO ESP32-C3. GPIO2 là chân liên quan boot;
nếu board không khởi động khi có màn, thử ngắt màn và kiểm tra mức kéo chân.

## Chạy trên Windows

Máy cần Java 21+ và Python 3.12. Font Noto Sans CJK đi kèm để vẽ đủ Việt/Trung/Anh,
không cần cài font vào Windows. Giấy phép font trong `java-client/fonts/LICENSE`.

1. Cài công cụ (chỉ cần một lần):

   ```powershell
   python -m pip install platformio
   python -m pip install -r broker/requirements.txt
   ```

2. Nạp firmware, thay COM12 bằng cổng thực tế:

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/upload.ps1 -Port COM12
   ```

3. Mở `start-broker.cmd`. Broker mặc định dùng Python aMQTT, cổng TCP 1883.
   Có thể dùng Mosquitto thay thế với `broker/mosquitto.conf`; chỉ chạy **một** broker.
   Bản demo không dùng tài khoản/TLS, dành cho mạng LAN tin cậy. Không mở ra Internet.
   Nếu Windows hỏi quyền mạng, cho phép trên mạng Private để ESP kết nối được.

4. Mở `start-client.cmd`. Lần đầu script tải Paho MQTT 1.2.5 từ Maven Central.

## Cài Wi-Fi lần đầu

1. ESP chưa có Wi-Fi sẽ phát `ESP-SETUP-xxxxxx`, mật khẩu `bangtin32`.
2. Trong Java, tab **Cài Wi-Fi cho ESP**, bấm **Mở cài Wi-Fi Windows** rồi kết nối vào mạng đó.
   Windows có thể báo không có Internet: giữ kết nối để cấu hình.
3. IP ESP là `192.168.4.1`. Bấm **Đọc mã ESP** để tự điền mã thiết bị.
4. Nhập Wi-Fi **2.4 GHz**, mật khẩu, IP máy tính đang chạy broker, port 1883.
   Máy tính hiện có IP Wi-Fi `192.168.1.5`; chạy `ipconfig` để kiểm tra nếu mạng thay đổi.
   Đừng dùng `localhost`, `127.0.0.1` hoặc IP card VMware/WSL cho ESP.
5. Bấm **Lưu cấu hình Wi-Fi**. ESP lưu và khởi động lại.
   Thông báo lưu thành công chỉ xác nhận lưu cấu hình, chưa xác nhận Wi-Fi đã kết nối.
6. Chuyển Wi-Fi máy tính về mạng có broker. Java tab **Bảng thông báo**:
   broker `tcp://192.168.1.5:1883`, mã ESP lấy ở bước 3, bấm **Kết nối MQTT**.
7. Chờ `ONLINE`, nhập chữ, **Xem trước**, rồi **Gửi lên màn hình**.
   `DISPLAYED` là ESP đã nhận nội dung và cập nhật bộ đệm màn hình.

Sai Wi-Fi: sau khoảng 20 giây ESP phát lại AP để cấu hình lại.
Đổi Wi-Fi khi đang hoạt động: giữ nút **BOOT** khoảng 3 giây (không bấm RESET cùng lúc).
HTTP cấu hình dùng trong mạng AP có mật khẩu; không in mật khẩu Wi-Fi ra log.

## Giao thức

- Lệnh: `bangtin/<6-hex-cuối-MAC>/command`, QoS 1, không retain.
- Trạng thái: `bangtin/<id>/status`, retain; ONLINE / OFFLINE / DISPLAYED / ERROR.
  Broker báo OFFLINE theo MQTT Last Will sau khi phát hiện mất kết nối, không tức thời.
  Trạng thái retain là trạng thái gần nhất, không phải phép đo trực tiếp.
- Payload nhị phân: `B T 0x01 width_hi width_lo delay_hi delay_lo` + `width*8` byte.
  Mỗi cột gồm 8 byte; byte `y/8`, bit `y%8` biểu diễn pixel trắng.
  Trường số 16 bit dùng big-endian. Firmware kiểm tra kích thước trước khi sao chép.

## Kiểm tra

```powershell
cd java-client
powershell -ExecutionPolicy Bypass -File run.ps1 -BuildOnly
javac -encoding UTF-8 -cp 'out;lib/paho-1.2.5.jar' -d out src/Verify.java
java '-Djava.awt.headless=true' -cp 'out;lib/paho-1.2.5.jar' Verify tcp://127.0.0.1:1883
cd ../firmware
python -m platformio run
```

Verify kiểm tra font đa ngôn ngữ, chiều rộng đứng yên/cuộn, từng pixel sau mã hóa,
từ chối nội dung quá lớn và truyền payload qua broker thật. Đây là kiểm tra phần mềm,
không thay thế quan sát màn hình thật. Ảnh thử nằm ở `java-client/out/preview-test.png`.

Bản mô phỏng Wokwi nằm trong [wokwi](wokwi/README.md).
Mở `start-wokwi-client.cmd` để chọn sẵn broker Internet và mã mô phỏng.
Bản thật và Wokwi dùng cùng client Java, cùng định dạng bitmap; cấu hình mạng khác nhau.
