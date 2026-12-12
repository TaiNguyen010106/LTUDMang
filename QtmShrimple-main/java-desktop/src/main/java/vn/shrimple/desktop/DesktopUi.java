package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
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

    static JButton navigationButton(String iconName, String text, Runnable action) {
        var button = new JButton(text, colorIcon(iconName, 22)) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (getClientProperty("nav-unread-badge") instanceof Icon badge) {
                    int x = getWidth() - getInsets().right - badge.getIconWidth();
                    badge.paintIcon(this, graphics, x, (getHeight() - badge.getIconHeight()) / 2);
                }
            }
        };
        button.putClientProperty("nav-icon", iconName);
        button.putClientProperty("html.disable", true);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setIconTextGap(14);
        button.setBackground(BACKGROUND);
        button.setForeground(TEXT);
        button.setFont(button.getFont().deriveFont(Font.PLAIN, 15f));
        button.setBorder(new EmptyBorder(10, 14, 10, 14));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) {
                if (!Boolean.TRUE.equals(button.getClientProperty("nav-active"))) button.setBackground(PANEL);
            }
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                if (!Boolean.TRUE.equals(button.getClientProperty("nav-active"))) button.setBackground(BACKGROUND);
            }
        });
        button.addActionListener(event -> action.run());
        return button;
    }

    static void setNavigationUnread(JButton button, long count) {
        button.putClientProperty("nav-unread-badge", count > 0 ? unreadBadge(count) : null);
        button.getAccessibleContext().setAccessibleDescription(count > 0 ? unreadDescription(count) : null);
        button.repaint();
    }

    static String unreadDescription(long count) {
        return count + " tin nhắn chưa đọc";
    }

    static Icon unreadBadge(long count) {
        String text = count > 5 ? "5+" : Long.toString(count);
        return new Icon() {
            @Override public int getIconWidth() { return text.length() == 1 ? 20 : 28; }
            @Override public int getIconHeight() { return 20; }

            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                var drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int height = getIconHeight(), width = getIconWidth();
                drawing.setColor(new Color(198, 38, 58));
                drawing.fillRoundRect(x, y, width, height, height, height);
                drawing.setFont(new Font("SansSerif", Font.BOLD, 12));
                drawing.setColor(Color.WHITE);
                var metrics = drawing.getFontMetrics();
                drawing.drawString(text, x + (width - metrics.stringWidth(text)) / 2,
                    y + (height + metrics.getAscent() - metrics.getDescent()) / 2);
                drawing.dispose();
            }
        };
    }

    static void setNavigationActive(JButton button, boolean active) {
        String iconName = String.valueOf(button.getClientProperty("nav-icon"));
        Color color = active ? ACCENT : TEXT;
        button.putClientProperty("nav-active", active);
        button.setForeground(color);
        button.setFont(button.getFont().deriveFont(active ? Font.BOLD : Font.PLAIN, 15f));
        button.setBackground(active ? new Color(32, 23, 18) : BACKGROUND);
        button.setIcon(colorIcon(iconName, 22));
    }

    static JButton iconButton(String iconName, String description, Runnable action) {
        var button = new JButton(colorIcon(iconName, 18));
        button.setToolTipText(description);
        button.getAccessibleContext().setAccessibleName(description);
        button.setPreferredSize(new Dimension(36, 36));
        button.setBorder(new EmptyBorder(6, 6, 6, 6));
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) {
                button.setIcon(colorIcon(iconName, 18));
            }
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                button.setIcon(colorIcon(iconName, 18));
            }
        });
        button.addActionListener(event -> action.run());
        return button;
    }

    static Icon outlineIcon(String name, int size, Color color) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create(x, y, size, size);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color);
                g.setStroke(new BasicStroke(Math.max(1.5f, size / 12f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double unit = size / 24d;
                g.scale(unit, unit);
                switch (name) {
                    case "feed" -> {
                        g.drawRoundRect(3, 3, 18, 18, 3, 3);
                        g.drawLine(8, 3, 8, 21);
                        g.drawLine(11, 8, 18, 8);
                        g.drawLine(11, 12, 18, 12);
                        g.drawLine(11, 16, 16, 16);
                    }
                    case "chat" -> {
                        g.drawRoundRect(3, 4, 18, 14, 4, 4);
                        Path2D tail = new Path2D.Double();
                        tail.moveTo(7, 18); tail.lineTo(6, 22); tail.lineTo(12, 18);
                        g.draw(tail);
                    }
                    case "video" -> {
                        g.drawRoundRect(2, 6, 14, 12, 3, 3);
                        Path2D lens = new Path2D.Double();
                        lens.moveTo(16, 10); lens.lineTo(22, 7); lens.lineTo(22, 17); lens.lineTo(16, 14);
                        lens.closePath(); g.draw(lens);
                    }
                    case "friends" -> {
                        g.drawOval(8, 3, 7, 7); g.drawOval(17, 6, 5, 5);
                        g.draw(new Arc2D.Double(3, 11, 17, 11, 0, 180, Arc2D.OPEN));
                        g.draw(new Arc2D.Double(15, 13, 9, 8, 0, 180, Arc2D.OPEN));
                    }
                    case "profile" -> {
                        g.drawOval(8, 3, 8, 8);
                        g.draw(new Arc2D.Double(4, 12, 16, 10, 0, 180, Arc2D.OPEN));
                    }
                    case "settings" -> {
                        g.drawOval(8, 8, 8, 8);
                        for (int angle = 0; angle < 360; angle += 45) {
                            double radians = Math.toRadians(angle);
                            int x1 = (int) Math.round(12 + Math.cos(radians) * 7);
                            int y1 = (int) Math.round(12 + Math.sin(radians) * 7);
                            int x2 = (int) Math.round(12 + Math.cos(radians) * 10);
                            int y2 = (int) Math.round(12 + Math.sin(radians) * 10);
                            g.drawLine(x1, y1, x2, y2);
                        }
                    }
                    case "bell" -> {
                        Path2D bell = new Path2D.Double();
                        bell.moveTo(5, 17); bell.lineTo(7, 15); bell.lineTo(7, 10);
                        bell.curveTo(7, 3, 17, 3, 17, 10); bell.lineTo(17, 15);
                        bell.lineTo(19, 17); bell.closePath(); g.draw(bell);
                        g.drawLine(9, 20, 15, 20);
                        g.drawOval(11, 21, 2, 2);
                    }
                    case "qr" -> {
                        for (int[] point : new int[][]{{3, 3}, {15, 3}, {3, 15}}) {
                            g.drawRect(point[0], point[1], 6, 6);
                            g.drawRect(point[0] + 2, point[1] + 2, 2, 2);
                        }
                        g.drawRect(15, 15, 2, 2); g.drawRect(19, 15, 2, 2);
                        g.drawRect(15, 19, 2, 2); g.drawLine(20, 19, 20, 21);
                    }
                    case "smile" -> {
                        g.drawOval(2, 2, 20, 20); g.fillOval(7, 8, 2, 2); g.fillOval(15, 8, 2, 2);
                        g.drawArc(7, 10, 10, 8, 180, 180);
                    }
                    case "poll" -> {
                        g.drawLine(5, 21, 5, 12); g.drawLine(12, 21, 12, 3); g.drawLine(19, 21, 19, 8);
                    }
                    case "microphone" -> {
                        g.drawRoundRect(9, 2, 6, 12, 6, 6);
                        g.drawArc(6, 7, 12, 11, 180, 180);
                        g.drawLine(12, 18, 12, 22);
                        g.drawLine(8, 22, 16, 22);
                    }
                    case "play" -> {
                        Path2D triangle = new Path2D.Double();
                        triangle.moveTo(8, 4); triangle.lineTo(20, 12); triangle.lineTo(8, 20); triangle.closePath();
                        g.fill(triangle);
                    }
                    case "compose" -> {
                        g.drawRoundRect(4, 4, 15, 16, 2, 2);
                        g.drawLine(8, 17, 18, 7);
                        g.drawLine(17, 6, 19, 8);
                    }
                    case "logout" -> {
                        g.drawRoundRect(3, 3, 12, 18, 2, 2);
                        g.drawLine(10, 12, 21, 12);
                        g.drawLine(17, 8, 21, 12);
                        g.drawLine(17, 16, 21, 12);
                    }
                    case "close" -> {
                        g.drawLine(6, 6, 18, 18);
                        g.drawLine(18, 6, 6, 18);
                    }
                    case "file" -> {
                        Path2D page = new Path2D.Double();
                        page.moveTo(6, 2); page.lineTo(15, 2); page.lineTo(20, 7);
                        page.lineTo(20, 22); page.lineTo(6, 22); page.closePath(); g.draw(page);
                        g.drawLine(15, 2, 15, 7); g.drawLine(15, 7, 20, 7);
                        g.drawLine(9, 12, 17, 12); g.drawLine(9, 16, 17, 16);
                    }
                    case "image" -> {
                        g.drawRoundRect(2, 4, 20, 16, 3, 3);
                        g.drawOval(6, 7, 3, 3);
                        Path2D mountains = new Path2D.Double();
                        mountains.moveTo(4, 18); mountains.lineTo(10, 12); mountains.lineTo(13, 15);
                        mountains.lineTo(16, 11); mountains.lineTo(21, 17); g.draw(mountains);
                    }
                    case "location" -> {
                        Path2D pin = new Path2D.Double();
                        pin.moveTo(12, 22); pin.curveTo(10, 18, 5, 14, 5, 10);
                        pin.curveTo(5, 6, 8, 3, 12, 3); pin.curveTo(16, 3, 19, 6, 19, 10);
                        pin.curveTo(19, 14, 14, 18, 12, 22); g.draw(pin);
                        g.drawOval(9, 7, 6, 6);
                    }
                    default -> g.drawOval(4, 4, 16, 16);
                }
                g.dispose();
            }
        };
    }

    static Icon colorIcon(String name, int size) {
        Color fill = switch (name) {
            case "feed" -> new Color(46, 125, 210);
            case "chat" -> new Color(142, 68, 173);
            case "video" -> new Color(212, 67, 82);
            case "friends" -> new Color(29, 153, 117);
            case "profile" -> new Color(46, 155, 175);
            case "settings" -> new Color(103, 113, 125);
            case "bell" -> new Color(216, 146, 34);
            case "qr" -> new Color(47, 150, 100);
            case "compose" -> new Color(229, 109, 50);
            case "poll" -> new Color(168, 79, 29);
            case "smile" -> new Color(186, 131, 35);
            case "logout" -> new Color(200, 57, 57);
            case "close" -> new Color(155, 163, 172);
            case "file" -> new Color(54, 126, 190);
            case "image" -> new Color(195, 72, 131);
            default -> new Color(112, 93, 164);
        };
        int glyphSize = Math.max(10, size - 7);
        Icon glyph = outlineIcon(name, glyphSize, Color.WHITE);
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(fill);
                int inset = size >= 20 ? 1 : 0;
                drawing.fillRoundRect(x + inset, y + inset, size - inset * 2, size - inset * 2, size / 2, size / 2);
                glyph.paintIcon(component, drawing, x + (size - glyphSize) / 2, y + (size - glyphSize) / 2);
                drawing.dispose();
            }
        };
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
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        var dialog = new JDialog(owner, "Shrimple", Dialog.ModalityType.APPLICATION_MODAL);
        boolean[] confirmed = {false};

        var content = panel(new BorderLayout(0, 18), PANEL);
        content.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER), new EmptyBorder(18, 20, 16, 20)));
        var messageRow = panel(new BorderLayout(13, 0), PANEL);
        var icon = new JComponent() {
            {
                setPreferredSize(new Dimension(38, 38));
            }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(new Color(229, 109, 50, 35));
                drawing.fillOval(0, 0, getWidth(), getHeight());
                drawing.setColor(ACCENT);
                drawing.setFont(new Font("SansSerif", Font.BOLD, 22));
                FontMetrics metrics = drawing.getFontMetrics();
                drawing.drawString("?", (getWidth() - metrics.stringWidth("?")) / 2,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
                drawing.dispose();
            }
        };
        messageRow.add(icon, BorderLayout.WEST);

        var message = new JTextArea(text);
        message.setFont(new Font("SansSerif", Font.PLAIN, 13));
        message.setForeground(TEXT);
        message.setBackground(PANEL);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setEditable(false);
        message.setFocusable(false);
        message.setOpaque(false);
        message.setColumns(42);
        message.setRows(3);
        message.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        messageRow.add(message, BorderLayout.CENTER);
        content.add(messageRow, BorderLayout.CENTER);

        var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
        var cancel = new JButton("Hủy");
        styleDialogButton(cancel, false);
        cancel.addActionListener(event -> dialog.dispose());
        var accept = new JButton("Tiếp tục");
        styleDialogButton(accept, true);
        accept.addActionListener(event -> {
            confirmed[0] = true;
            dialog.dispose();
        });
        actions.add(cancel);
        actions.add(accept);
        content.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);
        dialog.getRootPane().setDefaultButton(accept);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
            KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(420, dialog.getHeight()));
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        return confirmed[0];
    }

    private static void styleDialogButton(JButton button, boolean primary) {
        button.setFont(button.getFont().deriveFont(Font.BOLD, 13f));
        button.setForeground(TEXT);
        button.setBackground(primary ? ACCENT : new Color(34, 37, 42));
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(primary ? ACCENT : BORDER), new EmptyBorder(8, 15, 8, 15)));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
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
