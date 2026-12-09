package vn.shrimple.desktop;

import java.awt.*;
import javax.swing.JComponent;

/** JList renderers paint buttons but don't dispatch their mouse events. Resolve the clicked child explicitly. */
final class ChatCellActions {
    private ChatCellActions() { }
    static String at(Component renderer, Dimension size, Point point) {
        renderer.setSize(size);
        layout(renderer);
        return find(renderer, point);
    }
    private static void layout(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) layout(child);
        }
    }
    private static String find(Component component, Point point) {
        if (!component.isVisible() || !component.isEnabled() || point.x < 0 || point.y < 0 ||
            point.x >= component.getWidth() || point.y >= component.getHeight()) return null;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                String found = find(child, new Point(point.x - child.getX(), point.y - child.getY()));
                if (found != null) return found;
            }
        }
        if (component instanceof JComponent view && view.getClientProperty("chat-action") instanceof String action) return action;
        return null;
    }
}
