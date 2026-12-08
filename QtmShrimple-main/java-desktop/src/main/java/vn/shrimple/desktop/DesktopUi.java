package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.net.URI;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class DesktopUi {
    static final Color BACKGROUND = Color.BLACK;
    static final Color PANEL = new Color(14, 16, 20);
    static final Color BORDER = new Color(47, 51, 54);
    static final Color TEXT = new Color(231, 233, 234);
    static final Color MUTED = new Color(155, 163, 172);
    static final Color ACCENT = new Color(229, 109, 50);

    private DesktopUi() { }

    static JPanel panel(LayoutManager layout, Color color) {
        var panel = new JPanel(layout);
        panel.setBackground(color);
        return panel;
    }

    static JLabel label(String text) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", true);
        label.setForeground(TEXT);
        return label;
    }

    static JButton button(String text, Runnable action) {
        var button = new JButton(text);
        button.putClientProperty("html.disable", true);
        button.setBackground(PANEL);
        button.setForeground(TEXT);
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(7, 10, 7, 10)));
        button.addActionListener(event -> action.run());
        return button;
    }

    static JComponent avatar(String text, int size) {
        return new JComponent() {
            { setPreferredSize(new Dimension(size, size)); }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(new Color(57, 32, 22));
                drawing.fillOval(0, (getHeight() - size) / 2, size, size);
                if (!text.isBlank()) {
                    String initial = text.substring(0, text.offsetByCodePoints(0, 1)).toUpperCase(java.util.Locale.ROOT);
                    drawing.setFont(new Font("SansSerif", Font.BOLD, size / 2));
                    drawing.setColor(ACCENT);
                    var metrics = drawing.getFontMetrics();
                    drawing.drawString(initial, (size - metrics.stringWidth(initial)) / 2, (getHeight() + metrics.getAscent() - metrics.getDescent()) / 2);
                }
                drawing.dispose();
            }
        };
    }

    static JScrollPane scroll(Component component) {
        var scroll = new JScrollPane(component);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    static String id(JsonNode node) { return node.isObject() ? node.path("_id").asText() : node.asText(""); }
    static String name(JsonNode node) { return node.path("displayName").asText(node.path("username").asText("Người dùng")); }

    static void error(Component parent, Throwable error) {
        JOptionPane.showMessageDialog(parent, label(error.getMessage() == null ? "Không thể hoàn tất thao tác." : error.getMessage()),
            "Shrimple", JOptionPane.ERROR_MESSAGE);
    }

    static boolean confirm(Component parent, String text) {
        return JOptionPane.showConfirmDialog(parent, label(text), "Shrimple", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
    }

    static <T> void async(Callable<T> task, Consumer<T> success, Consumer<Throwable> failure) {
        new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() {
                try { success.accept(get()); }
                catch (Exception exception) { failure.accept(exception.getCause() == null ? exception : exception.getCause()); }
            }
        }.execute();
    }

    static void openLink(Component parent, String url) {
        async(() -> {
            URI uri = URI.create(url);
            if (uri.getHost() == null || uri.getUserInfo() != null ||
                !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                throw new IllegalArgumentException("Liên kết không hợp lệ.");
            }
            Desktop.getDesktop().browse(uri);
            return null;
        }, ignored -> {}, error -> error(parent, error));
    }
}
