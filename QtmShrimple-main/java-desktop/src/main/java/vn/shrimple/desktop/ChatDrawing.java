package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import javax.swing.*;
import static vn.shrimple.desktop.DesktopUi.*;

final class ChatDrawing {
    private final JFrame owner;
    private final Realtime realtime;
    private JDialog dialog;
    private Canvas canvas;
    private String conversation;
    private ArrayNode strokes = ShrimpleApi.object().putArray("strokes");
    private ObjectNode drawing;
    private Color brush = ACCENT;
    private final String[] modes = {"solid", "dashed", "highlighter", "neon"};

    ChatDrawing(JFrame owner, Realtime realtime) {
        this.owner = owner;
        this.realtime = realtime;
    }

    void show(JsonNode selected) {
        if (!realtime.connected()) {
            error(owner, new IllegalStateException("Đang kết nối lại. Vui lòng thử sau."));
            return;
        }
        close();
        conversation = id(selected);
        dialog = new JDialog(owner, "Vẽ trong cuộc trò chuyện", false);
        var root = panel(new BorderLayout(0, 5), PANEL);
        var toolbar = panel(new FlowLayout(FlowLayout.LEFT), PANEL);
        var sizes = new JSlider(2, 20, 5);
        sizes.setPreferredSize(new Dimension(85, 25));
        var style = new JComboBox<>(new String[]{"Bút thường", "Nét đứt", "Bút dạ", "Neon"});
        toolbar.add(style);
        toolbar.add(sizes);
        toolbar.add(button("Chọn màu", () -> {
            Color selectedColor = JColorChooser.showDialog(dialog, "Màu bút", brush);
            if (selectedColor != null) brush = selectedColor;
        }));
        toolbar.add(button("Hoàn tác", () -> {
            if (!strokes.isEmpty()) {
                strokes.remove(strokes.size() - 1);
                publish();
            }
        }));
        toolbar.add(button("Xóa nét vẽ", () -> {
            if (!strokes.isEmpty() && DesktopUi.confirm(dialog, "Xóa các nét vẽ của cuộc trò chuyện?")) {
                strokes.removeAll();
                canvas.repaint();
                realtime.emit("clearChatScreenDrawing", ShrimpleApi.object().put("conversationId", conversation));
            }
        }));
        canvas = new Canvas();
        canvas.setPreferredSize(new Dimension(630, 410));
        var listener = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event) || !realtime.connected()) return;
                drawing = ShrimpleApi.object().put("id", java.util.UUID.randomUUID().toString())
                    .put("mode", modes[style.getSelectedIndex()]).put("size", sizes.getValue())
                    .put("color", String.format("#%06x", brush.getRGB() & 0xffffff));
                drawing.putArray("points");
                point(event);
            }
            @Override public void mouseDragged(MouseEvent event) { point(event); }
            @Override public void mouseReleased(MouseEvent event) {
                if (drawing == null) return;
                strokes.add(drawing);
                drawing = null;
                while (strokes.size() > 250) strokes.remove(0);
                publish();
            }
        };
        canvas.addMouseListener(listener);
        canvas.addMouseMotionListener(listener);
        root.add(toolbar, BorderLayout.NORTH);
        root.add(canvas, BorderLayout.CENTER);
        dialog.setContentPane(root);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        realtime.emit("getChatScreenDrawing", ShrimpleApi.object().put("conversationId", conversation));
    }

    private void point(MouseEvent event) {
        if (drawing == null || drawing.path("points").size() >= 900) return;
        int width = Math.max(1, canvas.getWidth()), height = canvas.getHeight();
        int y = Math.max(0, Math.min(height, event.getY()));
        int x = Math.max(0, Math.min(width, event.getX()));
        drawing.withArray("points").addObject().put("x", (double) x / width).put("absY", y).put("bottomOffset", height - y);
        canvas.repaint();
    }

    private void publish() {
        realtime.emit("updateChatScreenDrawing", ShrimpleApi.object().put("conversationId", conversation).set("strokes", strokes));
        canvas.repaint();
    }

    void event(String name, JsonNode data) {
        if (dialog == null || !dialog.isDisplayable()) return;
        if (name.equals("disconnect") || (name.equals("conversationRemoved") && conversation.equals(data.path("conversationId").asText()))) {
            close();
        } else if (name.equals("chatScreenDrawingUpdated") && conversation.equals(data.path("conversationId").asText())
            && data.path("strokes") instanceof ArrayNode remote) {
            strokes = remote;
            canvas.repaint();
        }
    }

    void close() {
        if (dialog != null) dialog.dispose();
        dialog = null;
        drawing = null;
        strokes = ShrimpleApi.object().putArray("strokes");
    }

    private final class Canvas extends JPanel {
        Canvas() { setBackground(BACKGROUND); }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            var g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (JsonNode entry : strokes) stroke(g, entry);
            if (drawing != null) stroke(g, drawing);
            g.dispose();
        }

        private void stroke(Graphics2D g, JsonNode value) {
            String mode = value.path("mode").asText();
            if (mode.equals("eraser")) return;
            var polyline = new Path2D.Double();
            int count = 0;
            for (JsonNode point : value.path("points")) {
                if (count > 2000) break;
                double x = point.path("x").asDouble(Double.NaN) * getWidth();
                double y = getHeight() - point.path("bottomOffset").asDouble(getHeight() - point.path("absY").asDouble(Double.NaN));
                if (!Double.isFinite(x) || !Double.isFinite(y)) continue;
                if (count++ == 0) { polyline.moveTo(x, y); polyline.lineTo(x + 0.1, y); }
                else polyline.lineTo(x, y);
            }
            Color color;
            try { color = Color.decode(value.path("color").asText()); }
            catch (NumberFormatException error) { color = ACCENT; }
            float size = Math.max(1, Math.min(25, value.path("size").asInt(5)));
            if (mode.equals("neon")) {
                g.setStroke(new BasicStroke(size + 5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 80));
                g.draw(polyline);
            }
            g.setColor(mode.equals("highlighter") ? new Color(color.getRed(), color.getGreen(), color.getBlue(), 95) : color);
            g.setStroke(mode.equals("dashed")
                ? new BasicStroke(size, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{size * 2, size * 2}, 0)
                : new BasicStroke(mode.equals("highlighter") ? size * 2 : size, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(polyline);
        }
    }
}
