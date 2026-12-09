# Hướng dẫn Cài đặt & Cấu hình FTP Server (IIS FTP & Standalone FTP)

Tài liệu này hướng dẫn thiết lập FTP Server để phục vụ bài lab Lập trình mạng (LTM) và kết nối với chức năng FTP trong **NPT Browser** (`FtpClientDialog`) hoặc **FileZilla Client**.

---

## Cách 1: Cấu hình tự động 1-Click bằng Script (Khuyên dùng)

Trong thư mục `NPTBrowser`, đã tạo sẵn script cấu hình toàn bộ:

1. Mở thư mục `c:\code\LTM\NPTBrowser`.
2. Nhấp đúp vào tệp **`setup-ftp-server.cmd`** (hoặc chuột phải chọn **Run as administrator**).
3. Khi hộp thoại UAC hỏi cấp quyền Administrator, chọn **Yes**.
4. Script sẽ tự động:
   - Kích hoạt tính năng IIS FTP (`IIS-FTPServer`, `IIS-FTPSvc`, `IIS-FTPExtensibility`).
   - Tạo thư mục gốc `C:\inetpub\ftproot` và file mẫu `welcome-npt.txt`.
   - Phân quyền NTFS (cho phép `IUSR`, `IIS_IUSRS`, `Users` đọc và ghi file).
   - Tạo FTP Site trên cổng **21** (Tắt SSL, cho phép Anonymous và Basic Authentication).
   - Mở Windows Firewall cho cổng 21.
   - Khởi động dịch vụ `ftpsvc`.

---

## Cách 2: Cấu hình thủ công bằng giao diện IIS Manager (GUI)

Dành cho sinh viên cần chụp ảnh màn hình từng bước làm báo cáo bài tập:

### Bước 1: Bật tính năng IIS FTP trên Windows
1. Nhấn phím `Windows + R`, gõ `optionalfeatures` rồi nhấn Enter.
2. Tìm đến mục **Internet Information Services**:
   - Tích chọn **FTP Server** -> chọn cả **FTP Service** và **FTP Extensibility**.
   - Đảm bảo mục **Web Management Tools** -> **IIS Management Console** đã được tích.
3. Nhấn **OK** và đợi Windows cài đặt xong.

### Bước 2: Tạo thư mục FTP và phân quyền NTFS
1. Mở ổ `C:\inetpub`, tạo thư mục `ftproot` (đường dẫn: `C:\inetpub\ftproot`).
2. Chuột phải vào `ftproot` -> chọn **Properties** -> tab **Security** -> chọn **Edit...**.
3. Bấm **Add...**, gõ `Everyone` hoặc `Users` và `IUSR` -> bấm **Check Names** -> **OK**.
4. Tích chọn **Modify**, **Read & execute**, **List folder contents**, **Read**, **Write** -> bấm **OK**.

### Bước 3: Tạo FTP Site trong IIS Manager
1. Nhấn `Windows + R`, gõ `inetmgr` rồi nhấn Enter để mở **Internet Information Services (IIS) Manager**.
2. Ở cây bên trái, bấm mở rộng tên máy tính -> chuột phải vào mục **Sites** -> chọn **Add FTP Site...**.
3. **Site Information**:
   - **FTP site name**: Nhập `NPT FTP Site`
   - **Physical path**: Chọn đường dẫn `C:\inetpub\ftproot`
   - Bấm **Next**.
4. **Binding and SSL Settings**:
   - **IP Address**: Chọn `All Unassigned` (hoặc IP LAN của máy).
   - **Port**: `21`
   - **SSL**: Chọn **No SSL** (để các client bài lab kết nối không cần chứng chỉ).
   - Bấm **Next**.
5. **Authentication and Authorization Information**:
   - **Authentication**: Tích chọn cả **Anonymous** và **Basic**.
   - **Authorization**:
     - *Allow access to*: Chọn **All users** (hoặc *Anonymous users*).
     - *Permissions*: Tích cả **Read** và **Write** (để có thể vừa tải về vừa upload file).
   - Bấm **Finish**.

### Bước 4: Mở Firewall cho cổng FTP 21
Mở PowerShell (Run as Administrator) và chạy:
```powershell
Enable-NetFirewallRule -DisplayGroup "FTP Server" -ErrorAction SilentlyContinue
New-NetFirewallRule -DisplayName "FTP Port 21" -Direction Inbound -Protocol TCP -LocalPort 21 -Action Allow
```

---

## Cách 3: Chạy nhanh Standalone FTP bằng Python (Không cần IIS)

Nếu đang ở môi trường chưa thể cài IIS, có thể chạy một FTP server tức thì:
```powershell
pip install pyftpdlib
python -m pyftpdlib -w -p 21 -d C:\inetpub\ftproot
```
*(Nếu cổng 21 yêu cầu quyền Admin, có thể đổi sang `-p 2121`)*.

---

## Hướng dẫn Kiểm tra & Kết nối

### 1. Kết nối bằng NPT Browser (giao diện hai khung)
1. Mở **NPT Browser** bằng cách chạy `start-npt-browser.cmd`.
2. Nhấn nút **FTP** trên thanh công cụ.
3. Cửa sổ NPT FTP Manager hiển thị đồng thời hai danh sách:
   - **CLIENT (bên trái)**: file và thư mục trên máy đang chạy NPT Browser.
   - **SERVER (bên phải)**: file và thư mục trên FTP Server.
4. Nhập Host, Port, tài khoản và mật khẩu rồi nhấn **Kết nối Server**:
   - NPT FTP Server tích hợp trong NPT Browser: Port mặc định `2121`.
   - IIS FTP: Port thường dùng `21`.
   - Host là `localhost` khi Server chạy cùng máy; nếu Server ở máy khác thì nhập IP của máy Server.
   - Để trống tài khoản/mật khẩu sẽ dùng `anonymous` (nếu Server cho phép).
5. Duyệt thư mục Client ở khung trái và thư mục Server ở khung phải. Nhấp đúp vào thư mục để mở; nút `↑` quay về thư mục cha; nút `↻` làm mới.
6. **Upload:** chọn một hoặc nhiều file trong khung CLIENT bên trái, sau đó nhấn `→ Upload` để gửi lên thư mục đang mở ở SERVER.
7. **Download:** chọn một hoặc nhiều file trong khung SERVER bên phải, sau đó nhấn `← Download` để tải về thư mục đang mở ở CLIENT.
8. Nếu file Download đã tồn tại ở Client, chương trình hỏi xác nhận trước khi ghi đè. Sau khi truyền xong, danh sách file được làm mới.

> Lưu ý: phiên bản giao diện này hỗ trợ truyền nhiều file cùng lúc; thư mục có thể được mở để duyệt nhưng chưa hỗ trợ Upload/Download nguyên thư mục.

### 3. Mở Firewall cho NPT FTP Server viết bằng Java (kết nối qua LAN)

Nếu chạy nút **SVR** để khởi động NPT FTP Server trên máy Server/VMware, cần mở:

- TCP `2121`: kênh điều khiển FTP (nếu giữ Port mặc định trong cửa sổ Server).
- TCP `50000-50100`: kênh dữ liệu Passive FTP dùng để LIST, Upload và Download.

Trên máy Server, mở PowerShell bằng **Run as administrator**, chạy script:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\scripts\Allow-NPT-Java-FTP-Firewall.ps1
```

Sau đó, trên máy Client mở NPT FTP Manager, nhập Host là IP LAN của máy Server, Port `2121`, rồi nhấn **Kết nối Server**. Nếu đổi Port điều khiển trong cửa sổ SVR, cần tạo quy tắc Firewall tương ứng cho Port mới.

> IIS FTP là dịch vụ riêng: thường dùng TCP 21 và cấu hình dải Passive trong IIS FTP Firewall Support. Không nhầm Port 21 của IIS với Port 2121 mặc định của NPT Java FTP Server.

### 2. Kết nối bằng FileZilla Client
- **Host**: `localhost` (hoặc IP Server)
- **Username**: `anonymous` (hoặc tài khoản Windows)
- **Password**: Để trống (hoặc mật khẩu Windows)
- **Port**: `21`
- Nhấn **Quickconnect**.

