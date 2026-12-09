package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class PollCard extends JPanel {
    PollCard(JsonNode poll, String userId, boolean canClose, boolean pending, int width,
             Consumer<String> onVote, Runnable onClose) {
        super(new BorderLayout(0, 14));
        setOpaque(false);
        setBorder(new EmptyBorder(16, 16, 13, 16));
        int textWidth = Math.max(80, width - 32);
        var header = panel(new BorderLayout(10, 0), PANEL);
        header.setOpaque(false);
        header.add(new JLabel(colorIcon("poll", 34)), BorderLayout.WEST);
        var titles = panel(new BorderLayout(0, 4), PANEL);
        titles.setOpaque(false);
        boolean closed = poll.path("closed").asBoolean();
        var hint = label((poll.path("allowMultiple").asBoolean() ? "Chọn nhiều phương án" : "Chọn 1 phương án") + (closed ? " · Đã kết thúc" : ""));
        hint.setForeground(MUTED);
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        titles.add(hint, BorderLayout.NORTH);
        titles.add(wrapped(poll.path("question").asText("Bình chọn"), Math.max(60, textWidth - 44), true), BorderLayout.CENTER);
        header.add(titles, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        var options = panel(new GridBagLayout(), PANEL);
        options.setOpaque(false);
        int total = totalVotes(poll);
        int index = 0;
        for (JsonNode option : poll.path("options")) {
            int count = option.path("votes").size();
            int percent = total == 0 ? 0 : (int) Math.round(count * 100d / total);
            boolean voted = votedBy(option, userId);
            var button = new JButton() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(new Color(29, 32, 36));
                    g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                    Shape clip = g.getClip();
                    g.clip(new java.awt.geom.RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, 14, 14));
                    g.setColor(new Color(229, 109, 50, 28));
                    g.fillRect(0, 0, getWidth() * percent / 100, getHeight());
                    g.setClip(clip);
                    g.setColor(voted ? ACCENT : BORDER);
                    g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                    g.dispose();
                }
            };
            button.setLayout(new BorderLayout(9, 0));
            button.setContentAreaFilled(false);
            button.setBorder(new EmptyBorder(11, 12, 11, 12));
            button.setEnabled(!closed && !pending);
            button.putClientProperty("chat-action", "vote:" + option.path("id").asText());
            button.addActionListener(event -> onVote.accept(option.path("id").asText()));
            button.setToolTipText((voted ? "Bạn đã chọn · " : "") + (closed ? "Bình chọn đã kết thúc" : "Nhấn để chọn hoặc bỏ chọn"));
            var check = new JLabel(new Icon() {
                public int getIconWidth() { return 18; }
                public int getIconHeight() { return 18; }
                public void paintIcon(Component component, Graphics graphics, int x, int y) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(voted ? ACCENT : MUTED); g.drawRoundRect(x, y, 17, 17, 5, 5);
                    if (voted) { g.setStroke(new BasicStroke(2)); g.drawLine(x + 4, y + 9, x + 7, y + 12); g.drawLine(x + 7, y + 12, x + 13, y + 5); }
                    g.dispose();
                }
            });
            button.add(check, BorderLayout.WEST);
            String score = percent + "%  (" + count + ")";
            var votes = label(score);
            votes.setFont(new Font("SansSerif", Font.BOLD, 12));
            votes.setForeground(ACCENT);
            button.add(votes, BorderLayout.EAST);
            int scoreWidth = votes.getPreferredSize().width;
            button.add(wrapped(option.path("text").asText(), Math.max(50, textWidth - scoreWidth - 65), true), BorderLayout.CENTER);
            button.getAccessibleContext().setAccessibleName(option.path("text").asText() + ", " + score + (voted ? ", đã chọn" : ""));
            var constraints = new GridBagConstraints();
            constraints.gridx = 0; constraints.gridy = index++; constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL; constraints.insets = new Insets(0, 0, 7, 0);
            options.add(button, constraints);
        }
        add(options, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(8, 0), PANEL);
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER), new EmptyBorder(11, 0, 0, 0)));
        var totalLabel = label(pending ? "Đang cập nhật…" : total + " lượt bình chọn");
        totalLabel.setForeground(MUTED);
        totalLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        footer.add(totalLabel, BorderLayout.CENTER);
        if (canClose && !closed) {
            var close = button("Kết thúc bình chọn", onClose);
            close.setFont(new Font("SansSerif", Font.BOLD, 11));
            close.setForeground(new Color(255, 91, 77));
            close.setBorder(BorderFactory.createEmptyBorder());
            close.setContentAreaFilled(false);
            close.setEnabled(!pending);
            close.putClientProperty("chat-action", "close-poll");
            footer.add(close, width < 300 ? BorderLayout.SOUTH : BorderLayout.EAST);
        }
        add(footer, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(width, super.getPreferredSize().height));
    }

    static int totalVotes(JsonNode poll) {
        int total = 0;
        for (JsonNode option : poll.path("options")) total += option.path("votes").size();
        return total;
    }

    static boolean votedBy(JsonNode option, String userId) {
        for (JsonNode vote : option.path("votes")) if (id(vote).equals(userId)) return true;
        return false;
    }

    private static JTextArea wrapped(String value, int width, boolean bold) {
        var text = new JTextArea(value);
        text.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, 13));
        text.setForeground(TEXT); text.setOpaque(false); text.setEditable(false);
        text.setLineWrap(true); text.setWrapStyleWord(true);
        text.setSize(width, Short.MAX_VALUE);
        text.setPreferredSize(new Dimension(width, text.getPreferredSize().height));
        return text;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(22, 25, 29)); g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
        g.setColor(BORDER); g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24);
        g.dispose();
    }
}
