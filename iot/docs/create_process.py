from pathlib import Path
from docx import Document
from docx.shared import Cm, Pt, RGBColor
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

doc = Document()
sec = doc.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.top_margin = sec.bottom_margin = Cm(1.8)
sec.left_margin = sec.right_margin = Cm(2)
for name, size in [('Normal', 11), ('Title', 20), ('Heading 1', 15), ('Heading 2', 12)]:
    s = doc.styles[name]
    s.font.name = 'Arial'
    s.font.size = Pt(size)
    s.font.color.rgb = RGBColor(0, 0, 0)
    s.paragraph_format.space_after = Pt(7)
    if name != 'Normal':
        s.paragraph_format.space_before = Pt(10)
        s.paragraph_format.keep_with_next = True
doc.styles['Normal'].paragraph_format.line_spacing = 1.13
for root in [doc._element, doc.styles.element]:
    for el in list(root.iter(qn('w:pBdr'))):
        el.getparent().remove(el)
footer = sec.footer.paragraphs[0]
footer.alignment = 2
field = OxmlElement('w:fldSimple')
field.set(qn('w:instr'), 'PAGE')
footer._p.append(field)

def p(text):
    doc.add_paragraph(text)

def h(text):
    doc.add_paragraph(text, style='Heading 2')

def page(title):
    doc.add_page_break()
    doc.add_paragraph(title, style='Heading 1')

doc.add_paragraph('Cách xây dựng bảng thông báo IoT', style='Title')
p('ESP32 C3 Super Mini   •   Màn hình OLED   •   Client Java   •   MQTT')
p('Tài liệu giải thích quá trình làm ra hệ thống từ ý tưởng đến vận hành, tập trung vào cách lựa chọn, lắp ráp và kiểm tra. Người đọc có thể dùng để trình bày cách làm trước lớp mà không cần giải thích từng dòng chương trình.')
doc.add_paragraph('1 Xác định yêu cầu và chia công việc', style='Heading 1')
h('Bắt đầu từ nhu cầu thực tế')
p('Mục tiêu là thay nội dung trên một bảng điện tử bằng máy tính, thay vì phải nạp lại chương trình mỗi lần đổi chữ. Người dùng nhập tiếng Việt, Trung hoặc Anh; chữ vừa màn hình thì đứng yên, chữ dài thì tự chạy ngang. Khi có Internet và broker phù hợp, người ở xa cũng gửi được thông báo về bảng ở nhà.')
h('Chia hệ thống thành ba phần')
p('Phần thứ nhất là ứng dụng Java để nhập và xem trước nội dung. Phần thứ hai là MQTT broker, đóng vai trò trạm trung chuyển. Phần thứ ba là ESP32-C3 nối màn hình OLED để nhận và hiển thị. Cách chia này giúp kiểm tra riêng từng phần trước khi ghép thành hệ thống hoàn chỉnh.')
p('Luồng vận hành: người dùng nhập chữ → Java chuẩn bị nội dung → broker chuyển tin → ESP nhận dữ liệu → OLED hiển thị. ESP gửi phản hồi về Java để người dùng biết thiết bị đã nhận lệnh.')
h('Chuẩn bị thiết bị và công cụ')
p('Phần cứng gồm ESP32-C3 Super Mini, màn GME12864-41 V3, dây nối và cáp USB có truyền dữ liệu. Phần mềm gồm client Java, công cụ biên dịch và nạp cho ESP, cùng MQTT broker. Bản mô phỏng bổ sung dùng Wokwi với board ESP32-C3 và OLED 128×64.')
h('Vì sao chọn bộ thiết bị này')
p('ESP32-C3 có Wi-Fi để giao tiếp qua mạng và đủ khả năng điều khiển bảng nhỏ. OLED 128×64 phù hợp hiển thị chữ và ảnh đơn sắc. Java phù hợp yêu cầu môn học và cung cấp giao diện nhập liệu trên máy tính. MQTT giúp Java và ESP trao đổi qua broker mà không cần biết trực tiếp địa chỉ IP của nhau.')

page('2 Lắp mạch và chuẩn bị ESP')
h('Nối màn hình khi đã ngắt nguồn')
p('Trong mạch đang dùng, SDA của màn nối GPIO2, SCK hoặc SCL nối GPIO1, VDD nối 3V3 và GND nối GND của ESP. Hai chân SDA và SCL tạo đường giao tiếp I2C: một đường mang dữ liệu, một đường tạo nhịp để hai thiết bị trao đổi.')
table = doc.add_table(rows=1, cols=3)
table.autofit = False
for cell, text in zip(table.rows[0].cells, ['Chân màn hình', 'Chân ESP32 C3', 'Vai trò']):
    cell.text = text
for row in [('SDA', 'GPIO2', 'Dữ liệu I2C'), ('SCK hoặc SCL', 'GPIO1', 'Nhịp I2C'), ('VDD', '3V3', 'Nguồn màn hình'), ('GND', 'GND', 'Mass chung')]:
    for cell, text in zip(table.add_row().cells, row): cell.text = text
for index, row in enumerate(table.rows):
    for j, cell in enumerate(row.cells):
        cell.width = Cm([4, 4, 9][j] / 1.0)
        cell.vertical_alignment = 1
        pr = cell._tc.get_or_add_tcPr()
        borders = OxmlElement('w:tcBorders')
        for side in ['top', 'left', 'bottom', 'right']:
            border = OxmlElement('w:' + side)
            border.set(qn('w:val'), 'single'); border.set(qn('w:sz'), '4'); border.set(qn('w:color'), 'D9D9D9')
            borders.append(border)
        pr.append(borders)
        if index == 0:
            shade = OxmlElement('w:shd'); shade.set(qn('w:fill'), 'E8EEF3'); pr.append(shade)
            for run in cell.paragraphs[0].runs: run.bold = True
        for para in cell.paragraphs:
            para.paragraph_format.space_before = Pt(5)
            para.paragraph_format.space_after = Pt(5)
h('Kiểm tra nguồn và loại màn hình')
p('Mạch này cấp màn từ 3V3 để phù hợp mức logic của ESP. Không đưa tín hiệu 5V vào GPIO. Chương trình hiện dùng driver SSD1306 và dò màn tại địa chỉ I2C 0x3C hoặc 0x3D. Mã in trên mạch màn hình chưa đủ để khẳng định chip điều khiển; nếu nhận I2C nhưng ảnh sai, cần kiểm tra lại driver.')
h('Kết nối USB và nạp chương trình lần đầu')
p('Cắm ESP vào máy tính bằng cáp dữ liệu, kiểm tra máy nhận cổng COM rồi chọn đúng loại chip ESP32-C3 để biên dịch và nạp. Lần triển khai này máy nhận board tại COM12; khi đổi máy hoặc đổi cổng USB, số COM có thể thay đổi.')
p('Chương trình nạp sẵn chịu trách nhiệm kết nối Wi-Fi, liên lạc MQTT, nhận nội dung và điều khiển màn hình. Sau bước này, mỗi lần đổi thông báo chỉ dùng client Java, không cần nạp lại ESP.')
h('Kiểm tra từng phần trước khi ghép mạng')
p('Trước tiên xác nhận nạp thành công và ESP khởi động được. Tiếp theo kiểm tra thiết bị có nhận màn I2C và màn có hiện thông báo khởi động hay không. Nhận được địa chỉ I2C mới chỉ xác nhận có thiết bị phản hồi, chưa chứng minh toàn bộ hình ảnh hiển thị chính xác.')

page('3 Thiết lập mạng và đường truyền')
h('Cho ESP biết Wi-Fi cần kết nối')
p('Khi chưa có cấu hình, ESP phát Wi-Fi riêng tên ESP-SETUP-xxxxxx. Người dùng cho máy tính kết nối vào mạng đó, mở tab Cài Wi-Fi cho ESP trên Java, rồi nhập tên Wi-Fi 2.4 GHz, mật khẩu và địa chỉ broker. Java gửi cấu hình trực tiếp tới ESP qua HTTP tại 192.168.4.1.')
p('Nút Đọc mã ESP lấy mã thiết bị để tự điền sang phần điều khiển. ESP lưu cấu hình và khởi động lại để thử kết nối. Thông báo lưu thành công chỉ xác nhận đã lưu; cần đợi thiết bị thực sự vào mạng và MQTT. Sau đó máy tính phải chuyển lại mạng dùng bình thường.')
h('Chọn broker theo cách sử dụng')
p('Nếu demo trong một mạng nội bộ, có thể chạy broker trên máy tính. Bản hiện tại có broker aMQTT và cấu hình Mosquitto để lựa chọn. Chỉ chạy một broker trên cùng cổng 1883. Địa chỉ 192.168.1.5 là IP của máy trong lần thiết lập, không phải địa chỉ cố định cho mọi mạng.')
p('Nếu muốn bạn bè ở xa gửi tới ESP ở nhà, cả hai bên phải dùng cùng broker trên Internet. ESP kết nối bằng Wi-Fi nhà, còn bạn bè dùng Internet ở nơi khác. Không cần mở cổng modem cho ESP và không cần giữ máy tính ở nhà bật nếu broker do bên ngoài vận hành.')
h('Chọn đúng thiết bị nhận')
p('Mỗi ESP có một mã dùng tạo tên kênh MQTT. ESP thật trong dự án có mã 6B6DFC. Client gửi vào kênh lệnh của mã đó; ESP gửi kết quả về kênh trạng thái tương ứng. Vì vậy, muốn điều khiển đúng bảng cần có cả địa chỉ broker và mã thiết bị, không chỉ riêng mã.')
p('Mã thiết bị dùng để chọn nơi nhận, không phải mật khẩu. Broker công cộng trong bản demo chỉ phù hợp nội dung thử nghiệm. Muốn dùng riêng giữa các thành viên, bước phát triển tiếp theo là bổ sung tài khoản, phân quyền kênh và mã hóa kết nối.')
h('Tách cài đặt ban đầu khỏi sử dụng hằng ngày')
p('Cài Wi-Fi thực hiện khi ở gần ESP để vào mạng cấu hình của thiết bị. Sau khi ESP đã có Internet và kết nối broker, người dùng có thể gửi thông báo từ xa. Khi đổi mạng hoặc nhập sai cấu hình, mở lại chế độ cài đặt để thiết lập lại.')

page('4 Làm nội dung hiển thị và bản mô phỏng')
h('Giải quyết tiếng Việt Trung và Anh')
p('Màn hình nhỏ không tự hiểu mọi ngôn ngữ. Thay vì đưa bộ font lớn vào ESP, hệ thống để Java làm phần chuẩn bị chữ. Người dùng chọn font hỗ trợ ký tự cần nhập, Java vẽ câu chữ thành ảnh đen trắng, rồi gửi ảnh tới ESP. ESP chỉ cần biết điểm nào sáng và điểm nào tắt.')
p('Cách làm này giúp dấu tiếng Việt và chữ Trung được xử lý trên máy tính. Bản hiện tại có font Noto Sans CJK. Phần xem trước cho người dùng kiểm tra ký tự và bố cục trước khi gửi, tránh gửi nội dung bị thiếu chữ do font không hỗ trợ.')
h('Cho chữ dài tự chạy ngang')
p('OLED có chiều rộng 128 điểm ảnh. Nếu ảnh chữ rộng không quá 128 điểm, hệ thống căn giữa và giữ yên. Nếu ảnh dài hơn, màn chỉ hiển thị một phần rồi dịch dần sang ngang, giống nhìn qua một cửa sổ nhỏ trên một dải chữ dài. Giữa các lượt có khoảng trống để dễ nhận ra điểm bắt đầu.')
p('Người dùng thay đổi thời gian giữa các bước dịch chuyển để chỉnh tốc độ. Bản hiện tại giới hạn chiều rộng nội dung ở 2048 điểm ảnh để phù hợp bộ nhớ; nội dung quá dài cần rút gọn hoặc giảm cỡ chữ. Một lần nhập là một dòng, không phải bố cục nhiều đoạn văn.')
h('Dựng bản Wokwi')
p('Tạo dự án ESP32-C3 trên Wokwi, thêm OLED SSD1306 128×64 và nối các chân giống chức năng của mạch thật. Đưa chương trình, sơ đồ và danh sách thư viện đã chuẩn bị vào dự án rồi chạy mô phỏng. Wokwi dùng board DevKitM-1 cùng dòng chip C3, không phải hình dạng Super Mini thật.')
p('Bản mô phỏng tự kết nối Wokwi-GUEST và dùng broker Internet. Trên Java chọn Wokwi để điền broker và mã B15A0C. Gateway công cộng mặc định không truy cập broker LAN ở máy tính, nên không dùng địa chỉ 192.168.1.5 trong chế độ này. Tab cài Wi-Fi nhà dành cho ESP thật.')
h('Giữ cách sử dụng nhất quán')
p('ESP thật và Wokwi nhận cùng định dạng ảnh và đều gửi trạng thái về client. Người dùng thao tác nhập, xem trước và gửi theo cùng một cách. Điểm cần đổi là chế độ, địa chỉ broker và mã thiết bị; sau khi đổi phải kết nối MQTT lại.')

page('5 Kiểm thử và trình bày cách làm')
h('Kiểm tra từ đơn giản đến hoàn chỉnh')
p('Bắt đầu bằng việc cấp nguồn, kiểm tra cổng USB và phản hồi của màn. Sau đó kiểm tra ESP vào Wi-Fi, rồi kiểm tra hai phía kết nối cùng broker. Cuối cùng mới gửi nội dung và đối chiếu phản hồi trên Java với hình ảnh thực tế. Thứ tự này giúp xác định lỗi nằm ở dây nối, mạng hay phần hiển thị.')
p('Dùng câu ngắn như Hi để kiểm tra chữ đứng yên. Dùng Xin chào để kiểm tra dấu tiếng Việt, một câu chữ Trung để kiểm tra font, rồi một câu dài có cả ba ngôn ngữ để kiểm tra cuộn. Thay tốc độ để quan sát sự khác nhau. Thử mất nguồn và gửi lại sau khi thiết bị kết nối lại.')
h('Hiểu đúng các dấu hiệu thành công')
p('ONLINE là trạng thái MQTT gần nhất được broker giữ lại, không phải phép đo tức thời. Java gửi thành công mới chứng minh broker đã nhận. DISPLAYED cho biết ESP đã nhận dữ liệu hợp lệ và cập nhật bộ đệm khi màn được nhận diện; vẫn cần nhìn OLED để xác nhận hình ảnh thực tế.')
p('Biên dịch được, nạp được, truyền được qua broker và hiển thị đúng là các bước kiểm tra khác nhau. Chỉ báo cáo hoàn thành một bước khi đã quan sát hoặc có kết quả kiểm tra cho chính bước đó. Bản Wokwi đã được biên dịch và thử đường truyền MQTT từ Java; phần chạy mô phỏng trực quan cần được kiểm tra riêng trên Wokwi.')
h('Xử lý lỗi theo vị trí')
p('Không thấy COM: kiểm tra cáp dữ liệu và kết nối USB. Màn không phản hồi: ngắt nguồn rồi kiểm tra 3V3, GND, SDA và SCL. Có Wi-Fi nhưng không có MQTT: kiểm tra host, cổng broker và khả năng truy cập từ mạng của ESP. Client gửi nhưng bảng không đổi: đối chiếu broker, mã thiết bị và phản hồi của ESP. Chữ thiếu hoặc thành ô vuông: kiểm tra font trong phần xem trước.')
h('Đoạn trình bày quá trình thực hiện')
p('“Nhóm em bắt đầu từ yêu cầu gửi thông báo từ máy tính tới một bảng điện tử. Nhóm chia hệ thống thành Java để nhập nội dung, broker để chuyển tin và ESP32-C3 để hiển thị. Sau khi nối OLED, nhóm nạp chương trình cho ESP và làm bước cấu hình Wi-Fi từ client. Để hỗ trợ nhiều ngôn ngữ, Java chuyển chữ thành ảnh trước khi gửi. ESP hiển thị yên hoặc cuộn tùy chiều rộng. Nhóm xây dựng thêm bản Wokwi và kiểm tra từng bước từ phần cứng, kết nối mạng đến nội dung hiển thị.”')

doc.core_properties.title = 'Cách xây dựng bảng thông báo IoT'
doc.core_properties.subject = 'Quy trình thực hiện không đi sâu vào mã nguồn'
doc.core_properties.author = ''
out = Path(__file__).parent / 'Cach_xay_dung_bang_thong_bao_IoT.docx'
doc.save(out)
print(out.resolve())
