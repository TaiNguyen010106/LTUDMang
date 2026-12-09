package vn.edu.nptbrowser.ui;

import org.cef.CefApp;
import vn.edu.nptbrowser.browser.BrowserPanel;
import vn.edu.nptbrowser.config.AppConfig;
import vn.edu.nptbrowser.http.HttpTesterPanel;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

public final class BrowserFrame extends JFrame {
    private static final Color INK = new Color(5, 9, 23);
    private static final Color TEXT = new Color(241, 246, 255);
    private final CefApp cefApp;
    private final AppConfig config;
    private final BrowserPanel browserPanel;
    private final HttpTesterPanel testerPanel;
    private final JPanel mainPages = new JPanel(new CardLayout());
    private final ModeButton browserMode = new ModeButton("TRÌNH DUYỆT", new VectorIcon(VectorIcon.Kind.GLOBE, 14, TEXT));
    private final ModeButton testerMode = new ModeButton("HTTP TESTER", new VectorIcon(VectorIcon.Kind.BOLT, 14, new Color(102, 232, 255)));
    private JPanel outer;
    private JPanel header;
    private Rectangle normalBounds;
    private boolean maximized;
    private Point dragStart;
    private Rectangle dragBounds;
    private int resizeEdges;
    private static final int EDGE = 7;
    private static final int LEFT = 1, RIGHT = 2, TOP = 4, BOTTOM = 8;

    public BrowserFrame(CefApp cefApp, AppConfig config) {
        super("NPT Browser - Space Edition");
        this.cefApp = cefApp;
        this.config = config;
        setUndecorated(true);
        this.browserPanel = new BrowserPanel(cefApp, config, this::openSettings);
        this.testerPanel = new HttpTesterPanel(config);
        buildUi();
        installShortcuts();
    }

    private void buildUi() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1050, 690));
        setSize(1450, 900);
        outer = new JPanel(new BorderLayout());
        outer.setBackground(new Color(6, 11, 30));
        outer.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        JPanel shell = new JPanel(new BorderLayout());
        shell.setBackground(INK);
        shell.setBorder(BorderFactory.createLineBorder(new Color(44, 70, 149), 1));
        outer.add(shell, BorderLayout.CENTER);
        setContentPane(outer);

        header = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(5, 11, 30), getWidth() * .52f, getHeight(), new Color(19, 26, 73)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(76, 91, 176, 130));
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 7));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        JPanel logo = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(157, 66, 255), getWidth(), getHeight(), new Color(10, 211, 255)));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 15, 15));
                g.setColor(new Color(255, 255, 255, 120));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 1, getHeight() - 1, 15, 15));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        logo.setOpaque(false);
        logo.setPreferredSize(new Dimension(35, 35));
        JLabel n = new JLabel("N", SwingConstants.CENTER);
        n.setForeground(Color.WHITE);
        n.setFont(UiFonts.ui(Font.BOLD, 22));
        logo.add(n, BorderLayout.CENTER);
        brand.add(logo);
        JPanel brandText = new JPanel(new BorderLayout(0, 1));
        brandText.setOpaque(false);
        JLabel title = new JLabel("NPT BROWSER");
        title.setForeground(TEXT);
        title.setFont(UiFonts.ui(Font.BOLD, 14));
        JLabel subtitle = new JLabel("EXPLORE BEYOND THE ORDINARY");
        subtitle.setForeground(new Color(141, 169, 231));
        subtitle.setFont(UiFonts.ui(Font.BOLD, 8));
        brandText.add(title, BorderLayout.CENTER);
        brandText.add(subtitle, BorderLayout.SOUTH);
        brand.add(brandText);
        header.add(brand, BorderLayout.WEST);

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headerRight.setOpaque(false);
        browserMode.addActionListener(e -> showMode("browser"));
        testerMode.addActionListener(e -> showMode("tester"));
        headerRight.add(browserMode);
        headerRight.add(testerMode);
        headerRight.add(windowButton(new VectorIcon(VectorIcon.Kind.MINIMIZE, 15, new Color(218, 229, 255)),
                "Thu nhỏ", () -> setState(JFrame.ICONIFIED), false));
        headerRight.add(windowButton(new VectorIcon(VectorIcon.Kind.MAXIMIZE, 15, new Color(218, 229, 255)),
                "Phóng to / khôi phục", this::toggleMaximize, false));
        headerRight.add(windowButton(new VectorIcon(VectorIcon.Kind.CLOSE, 15, new Color(255, 174, 194)),
                "Đóng NPT Browser", this::closeApp, true));
        header.add(headerRight, BorderLayout.EAST);
        shell.add(header, BorderLayout.NORTH);

        mainPages.setOpaque(false);
        mainPages.add(browserPanel, "browser");
        mainPages.add(testerPanel, "tester");
        shell.add(mainPages, BorderLayout.CENTER);
        showMode("browser");

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { closeApp(); }
        });
        installWindowDraggingAndResizing();
        setLocationRelativeTo(null);
    }

    private JButton windowButton(Icon icon, String tooltip, Runnable action, boolean close) {
        JButton button = new JButton(icon) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isRollover() || getModel().isPressed()) {
                    g.setColor(close ? new Color(222, 57, 91, 220) : new Color(75, 92, 151, 200));
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 9, 9);
                }
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setToolTipText(tooltip);
        button.setPreferredSize(new Dimension(38, 34));
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setFocusable(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(e -> action.run());
        return button;
    }

    private void showMode(String card) {
        ((CardLayout) mainPages.getLayout()).show(mainPages, card);
        browserMode.setSelectedMode("browser".equals(card));
        testerMode.setSelectedMode("tester".equals(card));
    }

    private void openSettings() {
        SettingsDialog dialog = new SettingsDialog(this, config);
        dialog.setVisible(true);
        if (dialog.wasSaved()) {
            browserPanel.syncSettings();
            browserPanel.goHome();
            testerPanel.refreshApiBaseUrl();
        }
    }

    private void closeApp() {
        try { browserPanel.close(); } catch (Exception ignored) { }
        try { if (cefApp != null) cefApp.dispose(); } catch (Exception ignored) { }
        dispose();
    }

    private void toggleMaximize() {
        if (!maximized) {
            normalBounds = getBounds();
            setBounds(GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds());
            maximized = true;
        } else {
            if (normalBounds != null) setBounds(normalBounds);
            maximized = false;
        }
    }

    private void installWindowDraggingAndResizing() {
        MouseAdapter adapter = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                int edges = getResizeEdges(e.getPoint());
                outer.setCursor(Cursor.getPredefinedCursor(cursorFor(edges)));
            }
            @Override public void mouseExited(MouseEvent e) { if (dragStart == null) outer.setCursor(Cursor.getDefaultCursor()); }
            @Override public void mousePressed(MouseEvent e) {
                Point p = SwingUtilities.convertPoint((Component) e.getSource(), e.getPoint(), outer);
                resizeEdges = getResizeEdges(p);
                if (resizeEdges != 0 && !maximized) {
                    dragStart = e.getLocationOnScreen();
                    dragBounds = getBounds();
                } else if (e.getY() <= 44 && e.getSource() == outer) {
                    dragStart = e.getLocationOnScreen();
                    dragBounds = getBounds();
                    resizeEdges = 0;
                }
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (dragStart == null) return;
                Point now = e.getLocationOnScreen();
                int dx = now.x - dragStart.x;
                int dy = now.y - dragStart.y;
                if (resizeEdges == 0) {
                    setLocation(dragBounds.x + dx, dragBounds.y + dy);
                    return;
                }
                int x = dragBounds.x, y = dragBounds.y, w = dragBounds.width, h = dragBounds.height;
                if ((resizeEdges & LEFT) != 0) { x += dx; w -= dx; }
                if ((resizeEdges & RIGHT) != 0) w += dx;
                if ((resizeEdges & TOP) != 0) { y += dy; h -= dy; }
                if ((resizeEdges & BOTTOM) != 0) h += dy;
                if (w < getMinimumSize().width) { if ((resizeEdges & LEFT) != 0) x = dragBounds.x + dragBounds.width - getMinimumSize().width; w = getMinimumSize().width; }
                if (h < getMinimumSize().height) { if ((resizeEdges & TOP) != 0) y = dragBounds.y + dragBounds.height - getMinimumSize().height; h = getMinimumSize().height; }
                setBounds(x, y, w, h);
            }
            @Override public void mouseReleased(MouseEvent e) { dragStart = null; dragBounds = null; resizeEdges = 0; }
        };
        outer.addMouseListener(adapter);
        outer.addMouseMotionListener(adapter);
        MouseAdapter dragHeader = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (e.getClickCount() == 2) { toggleMaximize(); return; }
                if (SwingUtilities.isLeftMouseButton(e)) { dragStart = e.getLocationOnScreen(); dragBounds = getBounds(); }
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (dragStart != null && !maximized) {
                    Point now = e.getLocationOnScreen();
                    setLocation(dragBounds.x + now.x - dragStart.x, dragBounds.y + now.y - dragStart.y);
                }
            }
            @Override public void mouseReleased(MouseEvent e) { dragStart = null; dragBounds = null; }
        };
        header.addMouseListener(dragHeader);
        header.addMouseMotionListener(dragHeader);
        for (Component child : header.getComponents()) attachDragHandlers(child, dragHeader);
    }

    private static void attachDragHandlers(Component component, MouseAdapter adapter) {
        if (component instanceof JButton) return;
        component.addMouseListener(adapter);
        component.addMouseMotionListener(adapter);
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) attachDragHandlers(child, adapter);
        }
    }

    private int getResizeEdges(Point p) {
        int edges = 0;
        if (p.x <= EDGE) edges |= LEFT;
        else if (p.x >= outer.getWidth() - EDGE) edges |= RIGHT;
        if (p.y <= EDGE) edges |= TOP;
        else if (p.y >= outer.getHeight() - EDGE) edges |= BOTTOM;
        return edges;
    }

    private int cursorFor(int edges) {
        if ((edges & LEFT) != 0 && (edges & TOP) != 0) return Cursor.NW_RESIZE_CURSOR;
        if ((edges & RIGHT) != 0 && (edges & TOP) != 0) return Cursor.NE_RESIZE_CURSOR;
        if ((edges & LEFT) != 0 && (edges & BOTTOM) != 0) return Cursor.SW_RESIZE_CURSOR;
        if ((edges & RIGHT) != 0 && (edges & BOTTOM) != 0) return Cursor.SE_RESIZE_CURSOR;
        if ((edges & LEFT) != 0 || (edges & RIGHT) != 0) return Cursor.E_RESIZE_CURSOR;
        if ((edges & TOP) != 0 || (edges & BOTTOM) != 0) return Cursor.N_RESIZE_CURSOR;
        return Cursor.DEFAULT_CURSOR;
    }

    private void installShortcuts() {
        var input = getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        var actions = getRootPane().getActionMap();
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_T, InputEvent.CTRL_DOWN_MASK), "npt-new-tab");
        actions.put("npt-new-tab", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { showMode("browser"); browserPanel.newTab(); } });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK), "npt-close-tab");
        actions.put("npt-close-tab", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { browserPanel.closeActiveTab(); } });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_L, InputEvent.CTRL_DOWN_MASK), "npt-focus-address");
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.ALT_DOWN_MASK), "npt-focus-address");
        actions.put("npt-focus-address", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { showMode("browser"); browserPanel.focusAddress(); } });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "npt-reload");
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "npt-reload");
        actions.put("npt-reload", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { browserPanel.reloadActiveTab(); } });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.CTRL_DOWN_MASK), "npt-next-tab");
        actions.put("npt-next-tab", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { browserPanel.nextTab(); } });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_H, InputEvent.CTRL_DOWN_MASK), "npt-history");
        actions.put("npt-history", new AbstractAction() { @Override public void actionPerformed(java.awt.event.ActionEvent e) { showMode("browser"); browserPanel.showHistoryDialog(); } });
    }

    private static final class ModeButton extends JButton {
        private boolean selectedMode;
        private ModeButton(String text, Icon icon) {
            super(text, icon);
            setIconTextGap(7);
            setForeground(TEXT);
            setFont(UiFonts.ui(Font.BOLD, 11));
            setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
            setContentAreaFilled(false);
            setOpaque(false);
            setFocusable(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        private void setSelectedMode(boolean selected) { selectedMode = selected; repaint(); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (selectedMode || getModel().isRollover()) {
                g.setPaint(new GradientPaint(0, 0, new Color(116, 63, 255, 230), getWidth(), getHeight(), new Color(24, 116, 237, 230)));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 13, 13));
                g.setColor(new Color(144, 175, 255, 170));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 2, getHeight() - 2, 13, 13));
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /**
     * Provides fonts verified to render full Vietnamese diacritics without missing-glyph boxes,
     * and installs them as Swing UIManager defaults.
     */
    public static final class UiFonts {
        private static final String VIETNAMESE_SAMPLE =
                "Tìm kiếm hoặc nhập địa chỉ web Tiếng Việt ăâđêôơư ĂÂĐÊÔƠƯ ảấẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỷỹỵ";
        private static final String UI_FAMILY = resolveVietnameseFamily();

        private UiFonts() {
        }

        public static Font ui(int style, int size) {
            return new Font(UI_FAMILY, style, size);
        }

        public static Font mono(int style, int size) {
            return new Font(Font.MONOSPACED, style, size);
        }

        public static boolean canDisplayVietnamese(Font font) {
            return font != null && font.canDisplayUpTo(VIETNAMESE_SAMPLE) == -1;
        }

        public static void installDefaults() {
            FontUIResource regular13 = new FontUIResource(ui(Font.PLAIN, 13));
            FontUIResource bold13 = new FontUIResource(ui(Font.BOLD, 13));
            FontUIResource regular12 = new FontUIResource(ui(Font.PLAIN, 12));
            Enumeration<Object> keys = UIManager.getDefaults().keys();
            while (keys.hasMoreElements()) {
                Object key = keys.nextElement();
                Object value = UIManager.get(key);
                if (value instanceof FontUIResource) {
                    UIManager.put(key, regular13);
                }
            }
            UIManager.put("Button.font", bold13);
            UIManager.put("Label.font", regular13);
            UIManager.put("TextField.font", regular13);
            UIManager.put("TextArea.font", new FontUIResource(mono(Font.PLAIN, 13)));
            UIManager.put("ComboBox.font", regular13);
            UIManager.put("TabbedPane.font", bold13);
            UIManager.put("OptionPane.messageFont", regular13);
            UIManager.put("OptionPane.buttonFont", bold13);
            UIManager.put("ToolTip.font", regular12);
        }

        private static String resolveVietnameseFamily() {
            try {
                String[] available = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames(Locale.ROOT);
                for (String candidate : List.of("Segoe UI", "Inter", "Arial", Font.SANS_SERIF, Font.DIALOG)) {
                    for (String existing : available) {
                        if (existing.equalsIgnoreCase(candidate)) {
                            Font test = new Font(existing, Font.PLAIN, 14);
                            if (test.canDisplayUpTo(VIETNAMESE_SAMPLE) == -1) {
                                return existing;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return Font.SANS_SERIF;
        }
    }

    /**
     * Pure Java2D vector icons so UI controls never depend on OS symbol fonts or Unicode glyphs.
     */
    public static final class VectorIcon implements Icon {
        public enum Kind {
            BACK,
            FORWARD,
            RELOAD,
            STOP,
            HOME,
            SEARCH,
            GO_ARROW,
            CLEAR,
            HISTORY,
            BOOKMARK_EMPTY,
            BOOKMARK_FILLED,
            SETTINGS,
            PLUS,
            CLOSE,
            MINIMIZE,
            MAXIMIZE,
            BOLT,
            GLOBE,
            SHRIMPLE,
            GITHUB,
            JAVA,
            YOUTUBE
        }

        private final Kind kind;
        private final int size;
        private final Color color;

        public VectorIcon(Kind kind, int size, Color color) {
            this.kind = kind;
            this.size = size;
            this.color = color;
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }

        @Override
        public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.translate(x, y);
            Color drawColor = (c != null && !c.isEnabled())
                    ? new Color(color.getRed(), color.getGreen(), color.getBlue(), 95)
                    : color;
            g.setColor(drawColor);
            float s = size;
            float strokeWidth = Math.max(1.6f, s * 0.115f);
            g.setStroke(new BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (kind) {
                case BACK -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.64f, s * 0.22f);
                    p.lineTo(s * 0.34f, s * 0.50f);
                    p.lineTo(s * 0.64f, s * 0.78f);
                    g.draw(p);
                }
                case FORWARD -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.36f, s * 0.22f);
                    p.lineTo(s * 0.66f, s * 0.50f);
                    p.lineTo(s * 0.36f, s * 0.78f);
                    g.draw(p);
                }
                case RELOAD -> {
                    float pad = s * 0.20f;
                    g.draw(new Arc2D.Float(pad, pad, s - 2 * pad, s - 2 * pad, 45, 275, Arc2D.OPEN));
                    Path2D head = new Path2D.Float();
                    head.moveTo(s * 0.78f, s * 0.18f);
                    head.lineTo(s * 0.80f, s * 0.42f);
                    head.lineTo(s * 0.56f, s * 0.38f);
                    g.draw(head);
                }
                case STOP, CLOSE, CLEAR -> {
                    float pad = kind == Kind.CLEAR ? s * 0.28f : s * 0.26f;
                    g.draw(new Line2D.Float(pad, pad, s - pad, s - pad));
                    g.draw(new Line2D.Float(s - pad, pad, pad, s - pad));
                }
                case PLUS -> {
                    float pad = s * 0.24f;
                    g.draw(new Line2D.Float(s * 0.50f, pad, s * 0.50f, s - pad));
                    g.draw(new Line2D.Float(pad, s * 0.50f, s - pad, s * 0.50f));
                }
                case HOME -> {
                    Path2D roof = new Path2D.Float();
                    roof.moveTo(s * 0.16f, s * 0.48f);
                    roof.lineTo(s * 0.50f, s * 0.18f);
                    roof.lineTo(s * 0.84f, s * 0.48f);
                    g.draw(roof);
                    Path2D walls = new Path2D.Float();
                    walls.moveTo(s * 0.26f, s * 0.44f);
                    walls.lineTo(s * 0.26f, s * 0.82f);
                    walls.lineTo(s * 0.74f, s * 0.82f);
                    walls.lineTo(s * 0.74f, s * 0.44f);
                    g.draw(walls);
                }
                case SEARCH -> {
                    float r = s * 0.50f;
                    g.draw(new Ellipse2D.Float(s * 0.16f, s * 0.16f, r, r));
                    g.draw(new Line2D.Float(s * 0.58f, s * 0.58f, s * 0.84f, s * 0.84f));
                }
                case GO_ARROW -> {
                    g.draw(new Line2D.Float(s * 0.20f, s * 0.50f, s * 0.78f, s * 0.50f));
                    Path2D tip = new Path2D.Float();
                    tip.moveTo(s * 0.52f, s * 0.24f);
                    tip.lineTo(s * 0.78f, s * 0.50f);
                    tip.lineTo(s * 0.52f, s * 0.76f);
                    g.draw(tip);
                }
                case HISTORY -> {
                    float pad = s * 0.17f;
                    g.draw(new Ellipse2D.Float(pad, pad, s - 2 * pad, s - 2 * pad));
                    Path2D hands = new Path2D.Float();
                    hands.moveTo(s * 0.50f, s * 0.32f);
                    hands.lineTo(s * 0.50f, s * 0.52f);
                    hands.lineTo(s * 0.66f, s * 0.60f);
                    g.draw(hands);
                }
                case BOOKMARK_EMPTY, BOOKMARK_FILLED -> {
                    Path2D star = createStar(s * 0.50f, s * 0.50f, s * 0.38f, s * 0.17f);
                    if (kind == Kind.BOOKMARK_FILLED) {
                        g.fill(star);
                    } else {
                        g.draw(star);
                    }
                }
                case SETTINGS -> {
                    float cx = s * 0.50f;
                    float cy = s * 0.50f;
                    float outer = s * 0.36f;
                    float inner = s * 0.24f;
                    for (int i = 0; i < 8; i++) {
                        double angle = i * Math.PI / 4.0;
                        float x1 = cx + (float) Math.cos(angle) * inner;
                        float y1 = cy + (float) Math.sin(angle) * inner;
                        float x2 = cx + (float) Math.cos(angle) * outer;
                        float y2 = cy + (float) Math.sin(angle) * outer;
                        g.draw(new Line2D.Float(x1, y1, x2, y2));
                    }
                    g.draw(new Ellipse2D.Float(cx - inner, cy - inner, inner * 2, inner * 2));
                }
                case MINIMIZE -> g.draw(new Line2D.Float(s * 0.25f, s * 0.52f, s * 0.75f, s * 0.52f));
                case MAXIMIZE -> g.draw(new RoundRectangle2D.Float(s * 0.24f, s * 0.24f, s * 0.52f, s * 0.52f, 4, 4));
                case BOLT -> {
                    Path2D bolt = new Path2D.Float();
                    bolt.moveTo(s * 0.56f, s * 0.14f);
                    bolt.lineTo(s * 0.26f, s * 0.54f);
                    bolt.lineTo(s * 0.48f, s * 0.54f);
                    bolt.lineTo(s * 0.42f, s * 0.86f);
                    bolt.lineTo(s * 0.74f, s * 0.46f);
                    bolt.lineTo(s * 0.52f, s * 0.46f);
                    bolt.closePath();
                    g.fill(bolt);
                }
                case SHRIMPLE -> {
                    Polygon hex = new Polygon();
                    float cx = s * 0.50f;
                    float cy = s * 0.50f;
                    float r = s * 0.36f;
                    for (int i = 0; i < 6; i++) {
                        double a = Math.toRadians(60 * i - 30);
                        hex.addPoint(Math.round(cx + (float) Math.cos(a) * r), Math.round(cy + (float) Math.sin(a) * r));
                    }
                    g.drawPolygon(hex);
                    g.fill(new Ellipse2D.Float(cx - s * 0.10f, cy - s * 0.10f, s * 0.20f, s * 0.20f));
                }
                case GITHUB -> {
                    float pad = s * 0.18f;
                    g.draw(new Ellipse2D.Float(pad, pad, s - 2 * pad, s - 2 * pad));
                    float in = s * 0.33f;
                    g.fill(new Ellipse2D.Float(in, in, s - 2 * in, s - 2 * in));
                }
                case JAVA -> {
                    g.draw(new RoundRectangle2D.Float(s * 0.22f, s * 0.42f, s * 0.44f, s * 0.34f, 8, 8));
                    g.draw(new Arc2D.Float(s * 0.58f, s * 0.45f, s * 0.20f, s * 0.22f, -90, 180, Arc2D.OPEN));
                    g.draw(new Line2D.Float(s * 0.18f, s * 0.82f, s * 0.72f, s * 0.82f));
                    g.draw(new Arc2D.Float(s * 0.34f, s * 0.18f, s * 0.10f, s * 0.18f, 60, 200, Arc2D.OPEN));
                    g.draw(new Arc2D.Float(s * 0.48f, s * 0.18f, s * 0.10f, s * 0.18f, 60, 200, Arc2D.OPEN));
                }
                case YOUTUBE -> {
                    Path2D tri = new Path2D.Float();
                    tri.moveTo(s * 0.32f, s * 0.24f);
                    tri.lineTo(s * 0.76f, s * 0.50f);
                    tri.lineTo(s * 0.32f, s * 0.76f);
                    tri.closePath();
                    g.fill(tri);
                }
                case GLOBE -> {
                    float pad = s * 0.18f;
                    float d = s - 2 * pad;
                    g.draw(new Ellipse2D.Float(pad, pad, d, d));
                    g.draw(new Ellipse2D.Float(s * 0.34f, pad, s * 0.32f, d));
                    g.draw(new Line2D.Float(pad, s * 0.50f, s - pad, s * 0.50f));
                }
            }
            g.dispose();
        }

        private static Path2D createStar(float cx, float cy, float outerR, float innerR) {
            Path2D path = new Path2D.Float();
            for (int i = 0; i < 10; i++) {
                double angle = Math.toRadians(-90 + i * 36);
                float r = (i % 2 == 0) ? outerR : innerR;
                float px = cx + (float) Math.cos(angle) * r;
                float py = cy + (float) Math.sin(angle) * r;
                if (i == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            path.closePath();
            return path;
        }
    }
}
