import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import javax.swing.*;
import java.awt.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.*;
import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;

public class Main extends JFrame {
    final JTextField broker = new JTextField("tcp://192.168.1.5:1883"), device = new JTextField(12);
    final JTextField text = new JTextField("Xin chào! 你好! Hello!", 30);
    final JTextField ssid = new JTextField(), espIp = new JTextField("192.168.4.1");
    final JTextField wifiBroker = new JTextField("192.168.1.5"), port = new JTextField("1883");
    final JPasswordField password = new JPasswordField();
    final JComboBox<String> fonts = new JComboBox<>(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
    final JSpinner size = new JSpinner(new SpinnerNumberModel(32, 12, 48, 1));
    final JSpinner speed = new JSpinner(new SpinnerNumberModel(40, 10, 500, 5));
    final JTextArea log = new JTextArea(7, 65);
    final JLabel preview = new JLabel("Xem trước nội dung");
    final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
    volatile MqttClient mqtt;
    String activeDevice;
    JComboBox<String> mode;
    String lanBroker = "tcp://192.168.1.5:1883", lanDevice = "";
    Main(boolean startWokwi) {
        super("Bảng thông báo ESP32-C3 — MQTT");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        try {
            Font cjk = Font.createFont(Font.TRUETYPE_FONT, new File("fonts/NotoSansCJKsc-Regular.otf"));
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(cjk);
            fonts.addItem(cjk.getFamily()); fonts.setSelectedItem(cjk.getFamily());
        } catch(Exception ex) { fonts.setSelectedItem("Dialog"); }
        log.setEditable(false); log.setLineWrap(true);
        JTabbedPane tabs = new JTabbedPane(); tabs.addTab("Bảng thông báo", controlPanel()); tabs.addTab("Cài Wi-Fi cho ESP", wifiPanel());
        add(tabs, BorderLayout.CENTER); add(new JScrollPane(log), BorderLayout.SOUTH);
        pack(); setMinimumSize(new Dimension(800, 620)); setLocationRelativeTo(null);
        if (startWokwi) mode.setSelectedIndex(1);
    }
    JPanel form() { JPanel p = new JPanel(new GridLayout(0, 2, 8, 8)); p.setBorder(BorderFactory.createEmptyBorder(12,12,12,12)); return p; }
    void row(JPanel p, String label, Component c) { p.add(new JLabel(label)); p.add(c); }
    JButton button(String title, Runnable action) { JButton b = new JButton(title); b.addActionListener(e -> { try { action.run(); } catch(Exception ex) { error(ex); } }); return b; }
    JPanel controlPanel() {
        JPanel outer = new JPanel(new BorderLayout()), p = form();
        mode = new JComboBox<>(new String[] {"ESP thật (LAN)", "Wokwi (Internet)"});
        mode.addActionListener(e -> {
            if (mode.getSelectedIndex() == 1) {
                Properties config = new Properties();
                try (var input = new FileInputStream("wokwi.properties")) { config.load(input); }
                catch (Exception ex) { mode.setSelectedIndex(0); error(ex); return; }
                lanBroker = broker.getText(); lanDevice = device.getText();
                broker.setText(config.getProperty("broker")); device.setText(config.getProperty("device"));
                setTitle("Bảng thông báo — Wokwi ESP32-C3");
                note("Wokwi: bấm Kết nối MQTT. Mô phỏng dùng Wokwi-GUEST; broker công cộng chỉ dùng nội dung demo.");
            } else {
                broker.setText(lanBroker); device.setText(lanDevice);
                setTitle("Bảng thông báo ESP32-C3 — MQTT");
                note("ESP thật: bấm Kết nối MQTT để dùng lại broker LAN.");
            }
        });
        row(p, "Chế độ", mode);
        row(p, "MQTT broker (tcp://IP:1883)", broker); row(p, "Mã thiết bị (6 ký tự hex) (esp32 thật 6B6DFC) (wokwi B15A0C)", device);
        row(p, "Kết nối", button("Kết nối MQTT", this::connect));
        row(p, "Nội dung", text); row(p, "Font (cần hỗ trợ ký tự đã nhập)", fonts); row(p, "Cỡ chữ", size);
        row(p, "Thời gian mỗi bước (ms; nhỏ = nhanh)", speed);
        p.add(button("Xem trước", () -> render())); p.add(button("Gửi lên màn hình", this::send));
        outer.add(p, BorderLayout.NORTH);
        preview.setOpaque(true); preview.setBackground(Color.DARK_GRAY); preview.setForeground(Color.WHITE);
        outer.add(new JScrollPane(preview), BorderLayout.CENTER); return outer;
    }
    JPanel wifiPanel() {
        JPanel outer = new JPanel(new BorderLayout()), p = form();
        JTextArea help = new JTextArea("1. Kết nối Wi-Fi máy tính vào ESP-SETUP-xxxxxx, mật khẩu bangtin32.\n2. Nhập Wi-Fi 2.4 GHz và IP máy đang chạy broker.\n3. Gửi cấu hình, rồi kết nối máy tính về mạng có broker.\nNếu sai Wi-Fi, ESP phát lại mạng cài đặt sau khoảng 20 giây.");
        help.setEditable(false); help.setLineWrap(true); help.setWrapStyleWord(true); help.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
        row(p, "IP ESP", espIp); row(p, "Tên Wi-Fi (SSID)", ssid); row(p, "Mật khẩu Wi-Fi", password);
        row(p, "IP/hostname broker (không có tcp://)", wifiBroker); row(p, "Port broker", port);
        p.add(button("Đọc mã ESP", this::readDevice)); p.add(button("Lưu cấu hình Wi-Fi", this::configure));
        p.add(button("Mở cài Wi-Fi Windows", () -> background(() -> new ProcessBuilder("explorer.exe", "ms-settings:network-wifi").start())));
        p.add(new JLabel("Mật khẩu ESP-SETUP: bangtin32"));
        outer.add(help, BorderLayout.NORTH); outer.add(p, BorderLayout.CENTER); return outer;
    }
    BitmapCodec.Rendered render() {
        var r = BitmapCodec.render(text.getText(), new Font((String)fonts.getSelectedItem(), Font.PLAIN, (Integer)size.getValue()), (Integer)speed.getValue());
        preview.setText(""); preview.setIcon(new ImageIcon(r.image().getScaledInstance(r.image().getWidth()*2,128,Image.SCALE_REPLICATE)));
        return r;
    }
    String id() {
        String id = device.getText().trim().toUpperCase();
        if (!id.matches("[0-9A-F]{6}")) throw new IllegalArgumentException("Mã ESP cần có 6 ký tự hex, ví dụ A1B2C3.");
        return id;
    }
    void connect() {
        String uri = broker.getText().trim(), target = id();
        background(() -> {
            if (mqtt != null) { if (mqtt.isConnected()) mqtt.disconnect(); mqtt.close(); mqtt = null; }
            MqttClient next = new MqttClient(uri, "java-" + UUID.randomUUID(), new MemoryPersistence());
            next.setCallback(new MqttCallback() {
                public void connectionLost(Throwable cause) { note("Mất kết nối broker. Bấm Kết nối để thử lại."); }
                public void messageArrived(String topic, MqttMessage message) { note(topic + ": " + new String(message.getPayload(), StandardCharsets.UTF_8)); }
                public void deliveryComplete(IMqttDeliveryToken token) {}
            });
            MqttConnectOptions opts = new MqttConnectOptions(); opts.setConnectionTimeout(5); opts.setKeepAliveInterval(20);
            try { next.connect(opts); next.subscribe("bangtin/" + target + "/status", 1); }
            catch(Exception ex) { next.close(); throw ex; }
            activeDevice = target; mqtt = next; note("Đã kết nối broker. Chờ trạng thái ESP " + target + ".");
        });
    }
    void send() {
        String target = id(); byte[] data = render().packet();
        background(() -> {
            if (mqtt == null || !mqtt.isConnected()) throw new IllegalStateException("Hãy kết nối MQTT trước.");
            if (!target.equals(activeDevice)) throw new IllegalStateException("Mã ESP đã đổi. Hãy kết nối lại.");
            mqtt.publish("bangtin/" + target + "/command", data, 1, false);
            note("Broker đã nhận " + data.length + " byte. Chờ ESP phản hồi DISPLAYED.");
        });
    }
    URI endpoint(String ip, String path) { return URI.create("http://" + ip + path); }
    void readDevice() {
        URI uri = endpoint(espIp.getText().trim(), "/info");
        background(() -> {
            String body = http(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).GET().build());
            for (String line : body.split("\n")) if (line.startsWith("device=")) { String found = line.substring(7).trim(); SwingUtilities.invokeLater(() -> device.setText(found)); }
            note(body);
        });
    }
    String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    void configure() {
        URI uri = endpoint(espIp.getText().trim(), "/configure");
        if (ssid.getText().isBlank()) throw new IllegalArgumentException("Hãy nhập SSID.");
        int number = Integer.parseInt(port.getText().trim());
        if (number < 1 || number > 65535) throw new IllegalArgumentException("Port không hợp lệ.");
        char[] secret = password.getPassword();
        String body = "ssid=" + enc(ssid.getText()) + "&password=" + enc(new String(secret)) + "&broker=" + enc(wifiBroker.getText().trim()) + "&port=" + number;
        java.util.Arrays.fill(secret, '\0'); password.setText("");
        background(() -> note(http(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(body)).build())));
    }
    String http(HttpRequest request) throws Exception {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("ESP trả HTTP " + response.statusCode() + ": " + response.body());
            return response.body();
        }
    }
    interface Work { void run() throws Exception; }
    void background(Work work) { worker.submit(() -> { try { work.run(); } catch(Exception ex) { error(ex); } }); }
    void note(String message) { SwingUtilities.invokeLater(() -> { log.append(message + "\n"); log.setCaretPosition(log.getDocument().getLength()); }); }
    void error(Exception ex) { note("Lỗi: " + ex.getMessage()); }
    public static void main(String[] args) {
        boolean wokwi = java.util.Arrays.asList(args).contains("--wokwi");
        SwingUtilities.invokeLater(() -> new Main(wokwi).setVisible(true));
    }
}
