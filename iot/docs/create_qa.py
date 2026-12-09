from docx import Document
from docx.shared import Cm,Pt,RGBColor
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from pathlib import Path
pages=[
('Tổng quan và luồng dữ liệu',[
('Đề tài của nhóm là gì','Nhóm em làm bảng thông báo IoT đa ngôn ngữ, điều khiển từ ứng dụng Java qua MQTT. Người dùng nhập nội dung trên máy tính, ESP32-C3 nhận dữ liệu và hiển thị lên OLED. Nội dung dài sẽ tự chạy ngang.'),
('Hệ thống gồm những thành phần nào','Hệ thống gồm client Java Swing, MQTT broker và ESP32-C3 Super Mini nối OLED 128×64. Java dùng để nhập chữ, chọn font, cỡ chữ và tốc độ. Broker chuyển tin. ESP nhận dữ liệu, hiển thị và gửi trạng thái về client. Nhóm có thêm bản mô phỏng ESP32-C3 và OLED trên Wokwi.'),
('Dữ liệu đi từ client tới màn hình như thế nào','Java dùng font để dựng chữ thành ảnh bitmap đen trắng, rồi gửi dữ liệu nhị phân qua MQTT broker. ESP đăng ký topic của thiết bị, nhận và kiểm tra gói dữ liệu trước khi hiển thị. Luồng chính là Java → MQTT broker → ESP32-C3 → OLED. Trạng thái phản hồi đi theo chiều ngược lại.'),
('MQTT là gì và broker là gì','MQTT là giao thức truyền tin theo mô hình publish/subscribe. Publish là gửi tin; subscribe là đăng ký nhận tin. Broker là chương trình trung gian, nhận tin từ bên gửi và chuyển tới các bên đăng ký đúng topic.'),
('Topic dùng để làm gì','Topic là tên kênh dùng để phân loại và định tuyến tin nhắn. ESP thật của nhóm dùng bangtin/6B6DFC/command để nhận nội dung và bangtin/6B6DFC/status để gửi trạng thái. Java gửi vào command và đăng ký nhận status.')]),
('Kết nối và hiển thị đa ngôn ngữ',[
('Mã ESP có phải mật khẩu không','Không. Mã 6B6DFC lấy từ sáu ký tự hex cuối địa chỉ MAC, dùng tạo topic riêng cho thiết bị. Client cần đúng địa chỉ broker và mã ESP để gửi tới đúng màn hình. Mã thiết bị không xác thực người gửi và không thay thế mật khẩu.'),
('Bạn ở xa có gửi tới ESP ở nhà được không','Có, nếu client và ESP cùng kết nối tới một broker trên Internet. Hai bên không cần cùng Wi-Fi và không cần mở cổng modem nhà. ESP phải có nguồn và Internet. Nếu broker nằm trên Internet thì máy tính ở nhà không cần bật liên tục. Broker LAN 192.168.1.5 trong cấu hình ban đầu chỉ phục vụ mạng nội bộ.'),
('ESP chưa có Wi-Fi thì cấu hình bằng cách nào','ESP phát mạng ESP-SETUP-xxxxxx. Người dùng kết nối máy tính vào mạng này, rồi dùng form Java gửi SSID, mật khẩu Wi-Fi và địa chỉ broker tới ESP qua HTTP. ESP lưu cấu hình và khởi động lại. Nếu Wi-Fi không kết nối được sau khoảng 20 giây, ESP phát lại mạng cấu hình.\nDùng HTTP ở bước này vì ESP chưa kết nối được broker. Nút Đọc mã ESP lấy mã thiết bị qua HTTP để tự điền vào client, không đọc mã nguồn hay mật khẩu.'),
('Vì sao hiển thị được tiếng Việt Trung và Anh','Java dùng font hỗ trợ các ngôn ngữ đó để vẽ nội dung thành bitmap. ESP chỉ hiển thị điểm ảnh, không cần chứa bộ font tiếng Trung lớn. Gửi chuỗi chữ sẽ tiết kiệm dữ liệu hơn, nhưng ESP phải có font và xử lý ký tự tương ứng.'),
('Khi nào chữ đứng yên và khi nào chữ chạy','Chương trình dựa trên chiều rộng ảnh theo pixel. Nội dung không quá 128 pixel thì đứng yên và căn giữa; rộng hơn thì cuộn ngang. Tốc độ là khoảng thời gian giữa hai bước dịch chuyển. Thời gian càng nhỏ, chữ chạy càng nhanh.')]),
('Giao thức và độ tin cậy',[
('Gói dữ liệu MQTT chứa gì','Gói gồm phần nhận diện định dạng, chiều rộng bitmap, thời gian mỗi bước cuộn và dữ liệu ảnh. Mỗi cột cao 64 pixel cần 8 byte. Bản hiện tại giới hạn chiều rộng 2048 pixel. ESP kiểm tra kích thước và tốc độ trước khi sao chép dữ liệu vào bộ đệm.\nChi tiết khi được hỏi sâu: phần đầu dài 7 byte, gồm B, T, phiên bản 1, chiều rộng 2 byte và thời gian cuộn 2 byte. Các số 16 bit dùng big-endian.'),
('Vì sao chọn MQTT thay vì gửi HTTP cho mỗi thông báo','MQTT cho phép Java gửi lệnh và ESP phản hồi qua kết nối duy trì với broker. Client không cần biết IP hiện tại của ESP. Thiết kế topic giúp bổ sung nhiều thiết bị dễ hơn. HTTP dùng để cấu hình trực tiếp ban đầu, còn MQTT dùng để trao đổi nội dung và trạng thái khi hoạt động.'),
('QoS và retain được dùng thế nào','Java gửi nội dung với QoS 1, nghĩa là giao nhận ít nhất một lần theo cơ chế MQTT khi phiên truyền hoạt động; tin có thể lặp. QoS 1 không bảo đảm nội dung đã hiển thị, nên nhóm có phản hồi riêng từ ESP. ESP nhận lại cùng bitmap sẽ cập nhật lại nội dung.\nLệnh không retain để broker không tự phát lại lệnh cũ khi ESP đăng ký lại. Trạng thái có retain để client nhận trạng thái gần nhất khi kết nối. ONLINE được giữ lại không đồng nghĩa thiết bị đang online ngay tại thời điểm xem.'),
('Client biết ESP đã nhận nội dung bằng cách nào','ESP gửi DISPLAYED sau khi nhận gói hợp lệ và cập nhật bộ đệm hiển thị, nếu trước đó đã nhận diện màn hình. Gửi thành công tới broker chưa chứng minh ESP đã nhận. Client cần chờ phản hồi của ESP. DISPLAYED xác nhận ở mức phần mềm, không thay thế quan sát màn hình thật.\nESP có Last Will là OFFLINE. Khi mất kết nối đột ngột, broker phát tin này sau khi phát hiện mất kết nối; phản hồi không tức thời.')]),
('Vận hành và trình bày trước lớp',[
('Mất mạng hoặc mất điện thì sao','Firmware thử kết nối lại MQTT khi Wi-Fi hoạt động. Khi Wi-Fi không kết nối được, ESP có thể mở chế độ cấu hình. Bitmap lưu trong RAM nên mất khi tắt nguồn; người dùng cần gửi lại sau khi khởi động. Cấu hình Wi-Fi và broker lưu trong bộ nhớ không mất dữ liệu khi tắt nguồn.'),
('Wokwi khác ESP thật ở điểm nào','Wokwi mô phỏng ESP32-C3 và OLED. Bản mô phỏng tự vào Wokwi-GUEST và dùng broker Internet; ESP thật dùng Wi-Fi thực tế được cấu hình từ Java. Hai bản dùng cùng client, định dạng bitmap và cách đặt topic, nhưng mã thiết bị khác nhau: ESP thật 6B6DFC, Wokwi B15A0C. Tab cài Wi-Fi dành cho ESP thật.'),
('Hệ thống đã bảo mật chưa','Bản demo chưa có xác thực MQTT và TLS. Người biết broker và mã thiết bị có thể gửi nội dung. Hướng cải tiến là broker có tài khoản, phân quyền topic và TLS. Mã thiết bị chỉ dùng định tuyến. Broker công cộng phù hợp nội dung demo, không dùng cho dữ liệu riêng tư.'),
('Kiến thức môn Lập trình ứng dụng mạng nằm ở đâu','Đề tài có giao tiếp nhiều thiết bị qua mạng, dùng HTTP và MQTT trên TCP/IP, mô hình publish/subscribe, thiết kế topic và gói dữ liệu nhị phân. Java chạy tác vụ mạng ở luồng nền để giao diện không bị đứng, đồng thời nhận phản hồi bất đồng bộ và xử lý lỗi kết nối.')])]
doc=Document(); sec=doc.sections[0]
sec.page_width=Cm(21); sec.page_height=Cm(29.7)
sec.top_margin=Cm(1.7); sec.bottom_margin=Cm(1.7); sec.left_margin=Cm(2); sec.right_margin=Cm(2)
for name in ['Normal','Title','Heading 1','Heading 2']:
 s=doc.styles[name]; s.font.name='Arial'; s.font.color.rgb=RGBColor(0,0,0)
s=doc.styles['Normal']; s.font.size=Pt(11); s.paragraph_format.line_spacing=1.13; s.paragraph_format.space_after=Pt(6)
for name,sz in [('Title',20),('Heading 1',15),('Heading 2',11.5)]:
 s=doc.styles[name]; s.font.size=Pt(sz); s.paragraph_format.space_before=Pt(10); s.paragraph_format.space_after=Pt(5)
 s.paragraph_format.keep_with_next=True
footer=sec.footer.paragraphs[0]; footer.alignment=2
r=footer.add_run(); fld=OxmlElement('w:fldSimple'); fld.set(qn('w:instr'),'PAGE'); r._r.addnext(fld)
num=0
for page,(heading,items) in enumerate(pages):
 if page: doc.add_page_break()
 else:
  doc.add_paragraph('Ôn tập bảo vệ bảng thông báo IoT',style='Title')
  doc.add_paragraph('ESP32 C3   •   Java Swing   •   MQTT   •   Wokwi')
  doc.add_paragraph('Tài liệu gồm 18 câu hỏi và câu trả lời mẫu để ôn trước khi trình bày. Khi trả lời, dùng “nhóm em” và chỉ khẳng định các bước nhóm đã thực sự kiểm thử.')
 doc.add_paragraph(heading,style='Heading 1')
 for q,a in items:
  num+=1; doc.add_paragraph(f'{num}. {q}?',style='Heading 2')
  for line in a.split('\n'): doc.add_paragraph(line)
 if page==3:
  doc.add_paragraph('Đoạn giới thiệu ngắn',style='Heading 2')
  doc.add_paragraph('Nhóm em làm bảng thông báo IoT dùng ESP32-C3 và OLED 128×64. Người dùng nhập chữ Việt, Trung hoặc Anh trên client Java. Java dựng chữ thành bitmap rồi gửi qua MQTT broker tới ESP. ESP hiển thị đứng yên hoặc cuộn ngang tùy chiều rộng và gửi trạng thái về client. Khi dùng broker Internet, người dùng có thể điều khiển bảng từ xa.')
doc.core_properties.title='Ôn tập bảo vệ bảng thông báo IoT'
doc.core_properties.subject='18 câu hỏi và trả lời về ESP32-C3 Java MQTT và Wokwi'
doc.core_properties.author=''
output=Path('iot/docs/On_tap_bao_ve_IoT.docx'); doc.save(output)
print(output.resolve())
