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
    private JLayeredPane host;
    private DrawingSurface surface;
    private Canvas canvas;
    private JPanel toolbar;
    private String conversation = "";
    private ArrayNode strokes = ShrimpleApi.object().putArray("strokes");
    private ObjectNode drawing;
    private Color brush = ACCENT;
    private boolean interactive;
    private final String[] modes = {"solid", "dashed", "highlighter", "neon"};

    ChatDrawing(JFrame owner, Realtime realtime) {
        this.owner = owner;
        this.realtime = realtime;
    }

    void attach(JsonNode selected, JLayeredPane layer) {
        String nextConversation = id(selected);
        if (nextConversation.equals(conversation) && layer == host && surface != null) return;
        removeSurface();
        conversation = nextConversation;
        host = layer;
        strokes = ShrimpleApi.object().putArray("strokes");
        canvas = new Canvas();
        toolbar = createToolbar();
        surface = new DrawingSurface();
        surface.add(canvas, JLayeredPane.DEFAULT_LAYER);
        surface.add(toolbar, JLayeredPane.PALETTE_LAYER);
        host.add(surface, JLayeredPane.PALETTE_LAYER);
        host.revalidate();
        host.repaint();
        requestDrawing();
    }

    void show(JsonNode selected, JLayeredPane layer) {
        if (!realtime.connected()) {
            error(owner, new IllegalStateException("Đang kết nối lại. Vui lòng thử sau."));
            return;
        }
        attach(selected, layer);
        interactive = true;
        toolbar.setVisible(true);
        surface.repaint();
    }

    void close() {
        removeSurface();
        conversation = "";
        drawing = null;
        strokes = ShrimpleApi.object().putArray("strokes");
    }

    void event(String name, JsonNode data) {
        if (name.equals("connect")) {
            requestDrawing();
            return;
        }
        if (name.equals("conversationRemoved") && conversation.equals(data.path("conversationId").asText())) {
            close();
            return;
        }
        if (name.equals("chatScreenDrawingUpdated") && conversation.equals(data.path("conversationId").asText())
            && data.path("strokes") instanceof ArrayNode remote) {
            strokes = remote;
            repaintSurface();
        }
    }

    private JPanel createToolbar() {
        var tools = panel(new FlowLayout(FlowLayout.LEFT, 5, 4), PANEL);
        tools.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
            BorderFactory.createEmptyBorder(0, 3, 0, 3)));
        var sizes = new JSlider(2, 20, 5);
        sizes.setPreferredSize(new Dimension(86, 24));
        sizes.setToolTipText("Độ dày nét vẽ");
        var style = new JComboBox<>(new String[]{"Bút thường", "Nét đứt", "Bút dạ", "Neon"});
        tools.add(style);
        tools.add(sizes);
        tools.add(button("Màu", () -> {
            Color selectedColor = JColorChooser.showDialog(owner, "Màu bút", brush);
            if (selectedColor != null) brush = selectedColor;
        }));
        tools.add(button("Hoàn tác", () -> {
            if (!strokes.isEmpty()) {
                strokes.remove(strokes.size() - 1);
                publish();
            }
        }));
        tools.add(button("Xóa", () -> {
            if (!strokes.isEmpty() && DesktopUi.confirm(owner, "Xóa các nét vẽ của cuộc trò chuyện?")) {
                strokes.removeAll();
                repaintSurface();
                realtime.emit("clearChatScreenDrawing", ShrimpleApi.object().put("conversationId", conversation));
            }
        }));
        tools.add(button("Xong", this::hideTools));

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
        return tools;
    }

    private void hideTools() {
        interactive = false;
        if (toolbar != null) toolbar.setVisible(false);
        if (surface != null) surface.repaint();
    }

    private void point(MouseEvent event) {
        if (drawing == null || drawing.path("points").size() >= 900) return;
        int width = Math.max(1, canvas.getWidth()), height = canvas.getHeight();
        int y = Math.max(0, Math.min(height, event.getY()));
        int x = Math.max(0, Math.min(width, event.getX()));
        drawing.withArray("points").addObject().put("x", (double) x / width)
            .put("absY", y).put("bottomOffset", height - y);
        repaintSurface();
    }

    private void publish() {
        realtime.emit("updateChatScreenDrawing", ShrimpleApi.object()
            .put("conversationId", conversation).set("strokes", strokes));
        repaintSurface();
    }

    private void requestDrawing() {
        if (surface != null && !conversation.isBlank() && realtime.connected()) {
            realtime.emit("getChatScreenDrawing", ShrimpleApi.object().put("conversationId", conversation));
        }
    }

    private void repaintSurface() {
        if (surface != null) surface.repaint();
    }

    private void removeSurface() {
        interactive = false;
        drawing = null;
        if (host != null && surface != null) {
            host.remove(surface);
            host.revalidate();
            host.repaint();
        }
        host = null;
        surface = null;
        canvas = null;
        toolbar = null;
    }

    private final class DrawingSurface extends JLayeredPane {
        DrawingSurface() {
            setOpaque(false);
            setVisible(true);
        }

        @Override public void doLayout() {
            canvas.setBounds(0, 0, getWidth(), getHeight());
            Dimension preferred = toolbar.getPreferredSize();
            toolbar.setBounds(8, 8, Math.max(0, Math.min(getWidth() - 16, preferred.width)), preferred.height);
        }

        @Override public boolean contains(int x, int y) {
            return interactive && super.contains(x, y);
        }
    }

    private final class Canvas extends JPanel {
        Canvas() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        }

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
                double y = getHeight() - point.path("bottomOffset")
                    .asDouble(getHeight() - point.path("absY").asDouble(Double.NaN));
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
            g.setColor(mode.equals("highlighter")
                ? new Color(color.getRed(), color.getGreen(), color.getBlue(), 95) : color);
            g.setStroke(mode.equals("dashed")
                ? new BasicStroke(size, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{size * 2, size * 2}, 0)
                : new BasicStroke(mode.equals("highlighter") ? size * 2 : size, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(polyline);
        }
    }
}
