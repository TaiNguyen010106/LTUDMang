package vn.shrimple.desktop;

import java.awt.*;
import java.time.Instant;
import java.util.function.Supplier;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class LocationDialog extends JDialog {
    private final JLabel coordinate = label("Chưa có tọa độ");
    private final JLabel accuracy = label(" ");
    private final JTextArea status = new JTextArea(3, 38);
    private final JProgressBar progress = new JProgressBar();
    private final JButton locate = button("Lấy vị trí", this::locate);
    private final JButton send = button("Gửi vị trí", this::send);
    private final Supplier<WindowsGeolocation.Request> requests;
    private WindowsGeolocation.Request request;
    private WindowsGeolocation.Coordinates current, result;
    private boolean disposed;

    LocationDialog(Component parent) { this(parent, WindowsGeolocation.Request::new); }

    LocationDialog(Component parent, Supplier<WindowsGeolocation.Request> requests) {
        super(SwingUtilities.getWindowAncestor(parent), "Chia sẻ vị trí hiện tại", Dialog.ModalityType.APPLICATION_MODAL);
        this.requests = requests;
        var content = panel(new BorderLayout(0, 18), PANEL);
        content.setBorder(new EmptyBorder(22, 22, 20, 22));
        var heading = panel(new BorderLayout(12, 0), PANEL);
        heading.add(new JLabel(colorIcon("location", 36)), BorderLayout.WEST);
        var titles = panel(new GridLayout(0, 1, 0, 5), PANEL);
        var title = label("Vị trí hiện tại");
        title.setFont(new Font("SansSerif", Font.BOLD, 20));
        titles.add(title);
        var hint = label("Lấy từ Windows · xem tọa độ trước khi gửi");
        hint.setForeground(MUTED);
        hint.setFont(new Font("SansSerif", Font.PLAIN, 12));
        titles.add(hint);
        heading.add(titles, BorderLayout.CENTER);
        content.add(heading, BorderLayout.NORTH);
        var body = panel(new BorderLayout(0, 14), PANEL);
        var card = panel(new GridLayout(0, 1, 0, 8), new Color(23, 26, 31));
        card.setBorder(new EmptyBorder(18, 16, 18, 16));
        coordinate.setFont(new Font("Monospaced", Font.BOLD, 19));
        accuracy.setFont(new Font("SansSerif", Font.PLAIN, 12));
        accuracy.setForeground(MUTED);
        card.add(coordinate);
        card.add(accuracy);
        body.add(card, BorderLayout.NORTH);
        status.setEditable(false);
        status.setFocusable(false);
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        status.setOpaque(false);
        status.setForeground(MUTED);
        status.setFont(new Font("SansSerif", Font.PLAIN, 13));
        status.setText("Nhấn Lấy vị trí để Windows xác định tọa độ của máy. Vị trí chỉ được chia sẻ khi bạn nhấn Gửi vị trí.");
        body.add(status, BorderLayout.CENTER);
        progress.setIndeterminate(true);
        progress.setVisible(false);
        body.add(progress, BorderLayout.SOUTH);
        content.add(body, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(8, 10), PANEL);
        var settings = button("Cài đặt vị trí Windows", () -> {
            try { WindowsGeolocation.openSettings(); }
            catch (java.io.IOException error) { status.setText(error.getMessage()); }
        });
        settings.setFont(new Font("SansSerif", Font.PLAIN, 12));
        footer.add(settings, BorderLayout.NORTH);
        var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
        actions.add(button("Hủy", this::dispose));
        locate.setFont(new Font("SansSerif", Font.BOLD, 13));
        send.setFont(new Font("SansSerif", Font.BOLD, 13));
        send.setEnabled(false);
        send.setBackground(ACCENT);
        send.setForeground(Color.WHITE);
        actions.add(locate);
        actions.add(send);
        footer.add(actions, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(540, 390));
        pack();
        setLocationRelativeTo(parent);
    }

    WindowsGeolocation.Coordinates choose() {
        setVisible(true);
        return result;
    }

    private void locate() {
        if (disposed || request != null) return;
        current = null;
        send.setEnabled(false);
        locate.setEnabled(false);
        coordinate.setText("Đang xác định vị trí…");
        accuracy.setText(" ");
        status.setText("Đang chờ dịch vụ vị trí Windows, tối đa khoảng 35 giây. Bạn có thể Hủy để dừng.");
        progress.setVisible(true);
        var pending = requests.get();
        request = pending;
        async(pending::get, coordinates -> {
            pending.close();
            if (disposed || request != pending) return;
            request = null;
            current = coordinates;
            progress.setVisible(false);
            locate.setEnabled(true);
            locate.setText("Lấy lại vị trí");
            coordinate.setText(String.format(java.util.Locale.ROOT, "%.6f, %.6f", coordinates.latitude(), coordinates.longitude()));
            Double meters = coordinates.accuracyMeters();
            accuracy.setText(meters == null ? "Windows không cung cấp ước tính độ chính xác"
                : String.format(java.util.Locale.ROOT, "Sai số ước tính: ±%,.0f m", meters));
            status.setText("Đây là vị trí Windows xác định cho máy. Kiểm tra tọa độ và sai số trước khi gửi vào cuộc trò chuyện.");
            send.setEnabled(true);
        }, error -> {
            pending.close();
            if (disposed || request != pending) return;
            request = null;
            progress.setVisible(false);
            coordinate.setText("Chưa lấy được vị trí");
            status.setText(error.getMessage() == null ? "Không lấy được vị trí Windows. Hãy thử lại." : error.getMessage());
            locate.setEnabled(true);
            locate.setText("Thử lại");
        });
    }

    private void send() {
        if (current == null || disposed) return;
        if (current.measuredAt().isBefore(Instant.now().minusSeconds(120))) {
            status.setText("Vị trí đã cũ. Hãy nhấn Lấy lại vị trí trước khi gửi.");
            send.setEnabled(false);
            return;
        }
        result = current;
        dispose();
    }

    @Override public void dispose() {
        disposed = true;
        if (request != null) { request.close(); request = null; }
        progress.setIndeterminate(false);
        super.dispose();
    }
}
