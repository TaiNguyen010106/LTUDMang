package vn.edu.nptbrowser.browser;

import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefFocusHandlerAdapter;
import org.cef.handler.CefKeyboardHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.misc.EventFlags;
import vn.edu.nptbrowser.config.AppConfig;
import vn.edu.nptbrowser.config.QuickLinkStore;
import vn.edu.nptbrowser.config.QuickLinkStore.HistoryStore;
import vn.edu.nptbrowser.config.QuickLinkStore.HistoryStore.HistoryEntry;
import vn.edu.nptbrowser.config.QuickLinkStore.QuickLink;
import vn.edu.nptbrowser.ftp.FtpClientDialog;
import vn.edu.nptbrowser.ftp.FtpServerPanel;
import vn.edu.nptbrowser.ui.BrowserFrame.UiFonts;
import vn.edu.nptbrowser.ui.BrowserFrame.VectorIcon;
import vn.edu.nptbrowser.util.NavigationInput;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SPACE-themed multi-tab Chromium browser with:
 * - Immediate first-click QuickLink & Enter navigation (handles JCEF lazy HWND creation via pendingUrl + onAfterCreated),
 * - Official java-cef clearGlobalFocusOwner() focus handshake between JTextField and CefBrowser,
 * - Always-visible horizontal top tab bar + per-tab Back/Forward history + persistent HistoryStore,
 * - Pure Java2D VectorIcons and Vietnamese-verified fonts.
 */
public final class BrowserPanel extends JPanel {
    private static final Color INK = new Color(5, 10, 25);
    private static final Color PANEL = new Color(7, 14, 34);
    private static final Color CYAN = new Color(39, 214, 255);
    private static final Color TEXT = new Color(245, 248, 255);
    private static final Color MUTED = new Color(169, 187, 220);
    private static final Color ERROR = new Color(255, 119, 145);
    private static final int RAIL_WIDTH = 62;

    public record NavHistoryStep(String title, String url, boolean home) {
    }

    private final CefApp cefApp;
    private final AppConfig config;
    private final Runnable settingsAction;
    private final QuickLinkStore quickLinkStore;
    private final HistoryStore historyStore;
    private final List<HomePage> homePages = new ArrayList<>();
    private final List<BrowserTab> tabs = new ArrayList<>();
    private final Map<String, String> bookmarks = new LinkedHashMap<>();
    private final AtomicInteger tabSequence = new AtomicInteger();
    private final JPanel workspace = new JPanel(new CardLayout());
    private final JPanel topTabStrip = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    private final JPanel railTabList = new JPanel();
    private final JPanel rail = new JPanel(new BorderLayout());
    private final JTextField addressField = new PlaceholderField("Nhập URL hoặc từ khóa tìm kiếm...");
    private final JLabel statusLabel = new JLabel("Sẵn sàng cho hành trình mới");
    private final JLabel engineStatus = new JLabel("Đã kết nối");
    private final JProgressBar progressBar = new JProgressBar();

    private final Icon reloadIcon = new VectorIcon(VectorIcon.Kind.RELOAD, 16, Color.WHITE);
    private final Icon stopIcon = new VectorIcon(VectorIcon.Kind.STOP, 16, Color.WHITE);
    private final Icon bookmarkEmptyIcon = new VectorIcon(VectorIcon.Kind.BOOKMARK_EMPTY, 16, Color.WHITE);
    private final Icon bookmarkFilledIcon = new VectorIcon(VectorIcon.Kind.BOOKMARK_FILLED, 16, new Color(255, 214, 70));

    private final ActionButton backButton = new ActionButton(new VectorIcon(VectorIcon.Kind.BACK, 16, Color.WHITE), "Quay lại (Alt+Left)", false);
    private final ActionButton forwardButton = new ActionButton(new VectorIcon(VectorIcon.Kind.FORWARD, 16, Color.WHITE), "Tiến tới (Alt+Right)", false);
    private final ActionButton reloadButton = new ActionButton(reloadIcon, "Tải lại trang (Ctrl+R / F5)", false);
    private final ActionButton homeToolbarButton = new ActionButton(new VectorIcon(VectorIcon.Kind.HOME, 16, Color.WHITE), "Về Trang chủ", false);
    private final ActionButton clearAddressButton = new ActionButton(new VectorIcon(VectorIcon.Kind.CLEAR, 13, new Color(195, 212, 248)), "Xóa nhanh để nhập URL/từ khóa mới", false);
    private final ActionButton goAddressButton = new ActionButton(new VectorIcon(VectorIcon.Kind.GO_ARROW, 15, Color.WHITE), "Mở URL hoặc tìm kiếm", true);
    private final ActionButton historyButton = new ActionButton(new VectorIcon(VectorIcon.Kind.HISTORY, 16, Color.WHITE), "Lịch sử duyệt web (Ctrl+H)", false);
    private final ActionButton bookmarkButton = new ActionButton(bookmarkEmptyIcon, "Lưu dấu trang", false);
    private final ActionButton settingsButton = new ActionButton(new VectorIcon(VectorIcon.Kind.SETTINGS, 16, Color.WHITE), "Cài đặt NPT Browser", false);
    private final ActionButton ftpButton = new ActionButton("FTP", "Kết nối FTP, tải lên hoặc tải xuống file", true);
    private final ActionButton ftpServerButton = new ActionButton("SVR", "Mở/Đóng FTP Server (điều khiển port)", true);
    private final ActionButton addTabButton = new ActionButton(new VectorIcon(VectorIcon.Kind.PLUS, 16, Color.WHITE), "Mở tab mới (Ctrl+T)", true);

    private BrowserTab activeTab;
    /**
     * Tracks whether the native CEF browser currently holds OS focus (official java-cef pattern).
     * When true and a Swing JTextField gains focus, we call clearGlobalFocusOwner() + requestFocus()
     * so Windows transfers keyboard focus back from the native Chromium HWND to Swing.
     */
    private volatile boolean browserFocus;
    private volatile long lastShortcutTimeMillis;

    public BrowserPanel(CefApp cefApp, AppConfig config) {
        this(cefApp, config, () -> { });
    }

    public BrowserPanel(CefApp cefApp, AppConfig config, Runnable settingsAction) {
        super(new BorderLayout(0, 0));
        UiFonts.installDefaults();
        this.cefApp = cefApp;
        this.config = config;
        this.settingsAction = settingsAction == null ? () -> { } : settingsAction;
        QuickLinkStore loadedLinks;
        try {
            loadedLinks = QuickLinkStore.load(config.configPath().resolveSibling("quick-links.properties"), config.homeUrl());
        } catch (IOException ex) {
            loadedLinks = null;
        }
        this.quickLinkStore = loadedLinks;
        HistoryStore loadedHistory;
        try {
            loadedHistory = HistoryStore.load(config.configPath().resolveSibling("history.properties"));
        } catch (IOException ex) {
            loadedHistory = null;
        }
        this.historyStore = loadedHistory;

        setBackground(INK);
        buildUi();
        installActions();
        addBrowserTab("", true, false, true);
        if (quickLinkStore == null) {
            statusLabel.setForeground(ERROR);
            statusLabel.setText("Không đọc được quick-links.properties; hãy kiểm tra quyền ghi thư mục config.");
        }
    }

    private void buildUi() {
        JPanel northContainer = new JPanel(new BorderLayout(0, 0));
        northContainer.setOpaque(false);

        // 1. Always-visible Horizontal Tab Bar at the top
        JPanel tabBarContainer = new JPanel(new BorderLayout(8, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(4, 9, 24), getWidth(), 0, new Color(10, 18, 45)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(52, 77, 156, 110));
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        tabBarContainer.setOpaque(false);
        tabBarContainer.setBorder(BorderFactory.createEmptyBorder(6, 10, 5, 10));
        topTabStrip.setOpaque(false);
        JScrollPane tabScroll = new JScrollPane(topTabStrip,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tabScroll.setBorder(BorderFactory.createEmptyBorder());
        tabScroll.setOpaque(false);
        tabScroll.getViewport().setOpaque(false);
        tabScroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 4));
        tabScroll.setPreferredSize(new Dimension(600, 38));
        tabBarContainer.add(tabScroll, BorderLayout.CENTER);

        JButton topNewTabBtn = new JButton("Tab mới", new VectorIcon(VectorIcon.Kind.PLUS, 13, Color.WHITE)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(115, 66, 245), getWidth(), getHeight(), new Color(28, 132, 245)));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 14, 14));
                g.setColor(new Color(132, 196, 255, 175));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 2, getHeight() - 2, 14, 14));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        topNewTabBtn.setFont(UiFonts.ui(Font.BOLD, 11));
        topNewTabBtn.setForeground(Color.WHITE);
        topNewTabBtn.setIconTextGap(6);
        topNewTabBtn.setFocusable(false);
        topNewTabBtn.setOpaque(false);
        topNewTabBtn.setContentAreaFilled(false);
        topNewTabBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        topNewTabBtn.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        topNewTabBtn.setToolTipText("Mở tab mới (Ctrl+T)");
        topNewTabBtn.addActionListener(e -> newTab());
        tabBarContainer.add(topNewTabBtn, BorderLayout.EAST);
        northContainer.add(tabBarContainer, BorderLayout.NORTH);

        // 2. Navigation & Omnibox Toolbar
        JPanel toolbar = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(6, 12, 31), getWidth(), getHeight(), new Color(14, 23, 58)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(69, 97, 195, 95));
                g.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createEmptyBorder(8, 12, 9, 12));

        JPanel navButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        navButtons.setOpaque(false);
        for (ActionButton button : List.of(backButton, forwardButton, reloadButton, homeToolbarButton)) {
            button.setPreferredSize(new Dimension(38, 38));
            navButtons.add(button);
        }
        toolbar.add(navButtons, BorderLayout.WEST);

        JPanel addressShell = new JPanel(new BorderLayout(8, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(4, 10, 28, 245), getWidth(), getHeight(), new Color(8, 17, 43, 245)));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 28, 28));
                g.setPaint(new GradientPaint(0, 0, new Color(47, 206, 255), getWidth(), getHeight(), new Color(153, 90, 255)));
                g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 2, getHeight() - 2, 28, 28));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        addressShell.setOpaque(false);
        addressShell.setBorder(BorderFactory.createEmptyBorder(3, 14, 3, 6));
        JLabel searchIcon = new JLabel(new VectorIcon(VectorIcon.Kind.SEARCH, 17, new Color(195, 220, 255)));
        addressShell.add(searchIcon, BorderLayout.WEST);

        addressField.setFont(UiFonts.ui(Font.PLAIN, 14));
        addressField.setHorizontalAlignment(SwingConstants.LEFT);
        addressField.setForeground(TEXT);
        addressField.setCaretColor(CYAN);
        addressField.setSelectionColor(new Color(83, 63, 174));
        addressField.setSelectedTextColor(Color.WHITE);
        addressField.setOpaque(false);
        addressField.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
        addressField.setToolTipText("Nhập địa chỉ web hoặc từ khóa tìm kiếm (Ctrl+L)");
        addressShell.add(addressField, BorderLayout.CENTER);

        JPanel addressRightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        addressRightControls.setOpaque(false);
        clearAddressButton.setPreferredSize(new Dimension(30, 30));
        goAddressButton.setPreferredSize(new Dimension(34, 32));
        addressRightControls.add(clearAddressButton);
        addressRightControls.add(goAddressButton);
        addressShell.add(addressRightControls, BorderLayout.EAST);
        addressShell.setPreferredSize(new Dimension(500, 42));

        MouseAdapter focusAddressOnClick = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                takeFocusFromBrowserToField(addressField, true);
            }
        };
        addressShell.addMouseListener(focusAddressOnClick);
        searchIcon.addMouseListener(focusAddressOnClick);
        addressField.addMouseListener(focusAddressOnClick);
        toolbar.add(addressShell, BorderLayout.CENTER);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightActions.setOpaque(false);
        for (ActionButton btn : List.of(historyButton, bookmarkButton, ftpButton, ftpServerButton, settingsButton)) {
            btn.setPreferredSize(new Dimension(38, 38));
            rightActions.add(btn);
        }
        toolbar.add(rightActions, BorderLayout.EAST);
        northContainer.add(toolbar, BorderLayout.SOUTH);
        add(northContainer, BorderLayout.NORTH);

        // 3. Left Rail + Center Workspace
        buildRail();
        workspace.setBackground(INK);
        workspace.setOpaque(true);
        JPanel body = new JPanel(new BorderLayout(0, 0));
        body.setOpaque(true);
        body.setBackground(INK);
        body.add(rail, BorderLayout.WEST);
        body.add(workspace, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        // 4. Status Bar
        JPanel statusBar = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setPaint(new GradientPaint(0, 0, new Color(5, 12, 31), getWidth(), 0, new Color(10, 17, 43)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(76, 94, 182, 130));
                g.drawLine(0, 0, getWidth(), 0);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        statusBar.setOpaque(false);
        statusBar.setBorder(BorderFactory.createEmptyBorder(7, 16, 7, 16));
        statusLabel.setForeground(MUTED);
        statusLabel.setFont(UiFonts.ui(Font.PLAIN, 11));
        statusBar.add(statusLabel, BorderLayout.CENTER);
        JPanel statusRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        statusRight.setOpaque(false);
        JLabel privacy = new JLabel("Chế độ riêng tư: Tắt", new VectorIcon(VectorIcon.Kind.SHRIMPLE, 12, new Color(156, 186, 245)), SwingConstants.LEFT);
        privacy.setForeground(new Color(188, 204, 236));
        privacy.setFont(UiFonts.ui(Font.PLAIN, 11));
        engineStatus.setForeground(new Color(99, 255, 202));
        engineStatus.setFont(UiFonts.ui(Font.BOLD, 11));
        statusRight.add(privacy);
        statusRight.add(engineStatus);
        progressBar.setPreferredSize(new Dimension(92, 4));
        progressBar.setBorderPainted(false);
        progressBar.setForeground(CYAN);
        progressBar.setBackground(new Color(39, 49, 80));
        progressBar.setIndeterminate(true);
        progressBar.setVisible(false);
        statusRight.add(progressBar);
        statusBar.add(statusRight, BorderLayout.EAST);
        add(statusBar, BorderLayout.SOUTH);

        setBorder(BorderFactory.createLineBorder(new Color(39, 66, 137, 180), 1));
    }

    private void buildRail() {
        rail.setOpaque(true);
        rail.setBackground(PANEL);
        rail.setPreferredSize(new Dimension(RAIL_WIDTH, 100));
        rail.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, new Color(56, 84, 166, 170)));
        rail.setLayout(new BorderLayout(0, 8));

        JPanel topIcons = new JPanel();
        topIcons.setOpaque(false);
        topIcons.setBorder(BorderFactory.createEmptyBorder(10, 8, 6, 8));
        topIcons.setLayout(new BoxLayout(topIcons, BoxLayout.Y_AXIS));
        ActionButton logo = new ActionButton("N", "Trang chủ NPT Browser", true);
        logo.setFont(UiFonts.ui(Font.BOLD, 20));
        logo.setPreferredSize(new Dimension(44, 44));
        logo.setMaximumSize(new Dimension(44, 44));
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        logo.addActionListener(e -> goHome());

        ActionButton home = new ActionButton(new VectorIcon(VectorIcon.Kind.HOME, 18, Color.WHITE), "Trang chủ", false);
        home.setPreferredSize(new Dimension(44, 42));
        home.setMaximumSize(new Dimension(44, 42));
        home.setAlignmentX(Component.CENTER_ALIGNMENT);
        home.addActionListener(e -> goHome());

        ActionButton hist = new ActionButton(new VectorIcon(VectorIcon.Kind.HISTORY, 18, Color.WHITE), "Xem lịch sử duyệt web (Ctrl+H)", false);
        hist.setPreferredSize(new Dimension(44, 42));
        hist.setMaximumSize(new Dimension(44, 42));
        hist.setAlignmentX(Component.CENTER_ALIGNMENT);
        hist.addActionListener(e -> showHistoryDialog());

        topIcons.add(logo);
        topIcons.add(Box.createVerticalStrut(10));
        topIcons.add(home);
        topIcons.add(Box.createVerticalStrut(8));
        topIcons.add(hist);
        rail.add(topIcons, BorderLayout.NORTH);

        railTabList.setOpaque(false);
        railTabList.setLayout(new BoxLayout(railTabList, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(railTabList, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(3, 0));
        scroll.getVerticalScrollBar().setUnitIncrement(26);
        rail.add(scroll, BorderLayout.CENTER);

        JPanel lower = new JPanel();
        lower.setOpaque(false);
        lower.setBorder(BorderFactory.createEmptyBorder(5, 8, 10, 8));
        lower.setLayout(new BoxLayout(lower, BoxLayout.Y_AXIS));
        addTabButton.setPreferredSize(new Dimension(44, 44));
        addTabButton.setMaximumSize(new Dimension(44, 44));
        addTabButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        addTabButton.addActionListener(e -> newTab());

        ActionButton testerHint = new ActionButton(new VectorIcon(VectorIcon.Kind.BOLT, 18, new Color(95, 228, 255)),
                "Chuyển sang HTTP Tester ở thanh trên", false);
        testerHint.setPreferredSize(new Dimension(44, 40));
        testerHint.setMaximumSize(new Dimension(44, 40));
        testerHint.setAlignmentX(Component.CENTER_ALIGNMENT);
        testerHint.addActionListener(e -> statusLabel.setText("Nhấn nút 'HTTP TESTER' ở góc trên bên phải để kiểm thử API."));
        lower.add(addTabButton);
        lower.add(Box.createVerticalStrut(8));
        lower.add(testerHint);
        rail.add(lower, BorderLayout.SOUTH);
    }

    private void installActions() {
        backButton.addActionListener(e -> goBack());
        forwardButton.addActionListener(e -> goForward());
        reloadButton.addActionListener(e -> withActive(tab -> {
            if (tab.isHome || tab.browser == null) return;
            if (tab.loading) tab.browser.stopLoad(); else tab.browser.reload();
        }));
        homeToolbarButton.addActionListener(e -> goHome());
        clearAddressButton.addActionListener(e -> {
            addressField.setText("");
            takeFocusFromBrowserToField(addressField, false);
        });
        goAddressButton.addActionListener(e -> navigateAddress(addressField.getText()));
        addressField.addActionListener(e -> navigateAddress(addressField.getText()));
        addressField.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                if (browserFocus) {
                    browserFocus = false;
                    if (activeTab != null && activeTab.browser != null) {
                        try { activeTab.browser.setFocus(false); } catch (Exception ignored) { }
                    }
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
                    addressField.requestFocus();
                    return;
                }
                SwingUtilities.invokeLater(() -> {
                    if (addressField.isFocusOwner() && !addressField.getText().isEmpty()) {
                        addressField.selectAll();
                    }
                });
            }
        });
        addressField.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE && activeTab != null) {
                    addressField.setText(activeTab.isHome ? "" : activeTab.currentUrl);
                    if (!activeTab.isHome && activeTab.browser != null) {
                        browserFocus = true;
                        KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
                        activeTab.browser.setFocus(true);
                    }
                    e.consume();
                }
            }
        });
        historyButton.addActionListener(e -> showHistoryDialog());
        bookmarkButton.addActionListener(e -> toggleBookmark());
        ftpButton.addActionListener(e -> new FtpClientDialog(SwingUtilities.getWindowAncestor(this)).setVisible(true));
        ftpServerButton.addActionListener(e -> new FtpServerPanel(SwingUtilities.getWindowAncestor(this)).setVisible(true));
        settingsButton.addActionListener(e -> settingsAction.run());
    }

    /**
     * Official java-cef focus transfer from Chromium child HWND to a Swing JTextField.
     */
    private void takeFocusFromBrowserToField(JTextField field, boolean selectAll) {
        browserFocus = false;
        if (activeTab != null && activeTab.browser != null) {
            try { activeTab.browser.setFocus(false); } catch (Exception ignored) { }
        }
        SwingUtilities.invokeLater(() -> {
            Window window = SwingUtilities.getWindowAncestor(this);
            if (window != null && !window.isFocused()) {
                window.toFront();
            }
            KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
            field.requestFocus();
            if (selectAll && !field.getText().isEmpty()) {
                field.selectAll();
            }
        });
    }

    private void addBrowserTab(String initialUrl, boolean activate, boolean focusAddress, boolean homeScreen) {
        BrowserTab tab = new BrowserTab(tabSequence.incrementAndGet());
        tab.isHome = homeScreen;
        tab.currentUrl = homeScreen ? "npt://home" : initialUrl;
        tab.title = homeScreen ? "Trang chủ" : "Tab mới " + tab.number;
        tab.historyEntries.add(new NavHistoryStep("Trang chủ", "npt://home", true));
        tab.historyIndex = 0;

        tab.localCards = new JPanel(new CardLayout());
        tab.homePage = new HomePage(quickLinkStore, config::homeUrl,
                url -> navigateInTab(tab, url, false),
                this::addQuickLinkFromDialog, this::removeQuickLink,
                field -> takeFocusFromBrowserToField(field, false));
        homePages.add(tab.homePage);
        tab.localCards.add(tab.homePage, "home");

        if (cefApp != null) {
            tab.client = cefApp.createClient();
            tab.browser = tab.client.createBrowser("about:blank", false, false);
            tab.browserComponent = tab.browser.getUIComponent();
            tab.browserComponent.setBackground(Color.BLACK);
            tab.localCards.add(tab.browserComponent, "browser");
            installBrowserHandlers(tab);
            // Trigger immediate background creation of the native CefBrowser so first click/Enter doesn't wait!
            try {
                tab.browser.createImmediately();
            } catch (Exception ignored) {
            }
        } else {
            JPanel placeholder = new JPanel(new BorderLayout());
            placeholder.setBackground(INK);
            tab.browserComponent = placeholder;
            tab.nativeBrowserCreated = true;
            tab.localCards.add(placeholder, "browser");
        }

        tab.localLayout = (CardLayout) tab.localCards.getLayout();
        tab.localLayout.show(tab.localCards, homeScreen ? "home" : "browser");
        workspace.add(tab.localCards, tab.cardKey);

        tab.tabChip = new TabChip(tab);
        topTabStrip.add(tab.tabChip);
        ActionButton railBtn = new ActionButton(iconForTab(tab), "Chuyển tới: " + tab.title, false);
        railBtn.setPreferredSize(new Dimension(44, 42));
        railBtn.setMaximumSize(new Dimension(44, 42));
        railBtn.setMinimumSize(new Dimension(44, 42));
        railBtn.setAlignmentX(Component.CENTER_ALIGNMENT);
        railBtn.addActionListener(e -> selectTab(tab, false));
        tab.railButton = railBtn;

        tabs.add(tab);
        rebuildTabListsStructure();

        if (!homeScreen && initialUrl != null && !initialUrl.isBlank()) {
            navigateInTab(tab, initialUrl, focusAddress);
        }
        if (activate) {
            selectTab(tab, focusAddress);
        } else {
            refreshTabSurfaces();
        }
        workspace.revalidate();
        workspace.repaint();
    }

    private void installBrowserHandlers(BrowserTab tab) {
        tab.client.addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override public void onAddressChange(CefBrowser source, CefFrame frame, String url) {
                if (!frame.isMain() || url == null || url.isBlank() || "about:blank".equals(url)) return;
                SwingUtilities.invokeLater(() -> {
                    tab.pendingLoadUrl = null;
                    tab.currentUrl = url;
                    if (!url.startsWith("npt:")) {
                        tab.isHome = false;
                        tab.localLayout.show(tab.localCards, "browser");
                        recordStepInTabIfChanged(tab, safeHostTitle(url), url, false);
                        if (historyStore != null) {
                            historyStore.record(tab.title, url);
                        }
                    }
                    if (activeTab == tab && !addressField.hasFocus()) {
                        addressField.setText(url);
                    }
                    refreshTabSurfaces();
                });
            }

            @Override public void onTitleChange(CefBrowser source, String title) {
                SwingUtilities.invokeLater(() -> {
                    if (title != null && !title.isBlank() && !tab.isHome && !"about:blank".equalsIgnoreCase(title.trim())) {
                        tab.title = title.trim();
                        updateCurrentStepTitle(tab, tab.title);
                        if (historyStore != null) {
                            historyStore.updateTitle(tab.currentUrl, tab.title);
                        }
                    }
                    refreshTabSurfaces();
                });
            }

            @Override public void onStatusMessage(CefBrowser source, String value) {
                if (value != null && !value.isBlank()) SwingUtilities.invokeLater(() -> {
                    tab.status = value;
                    if (activeTab == tab) {
                        statusLabel.setForeground(MUTED);
                        statusLabel.setText(value);
                    }
                });
            }
        });
        tab.client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override public void onLoadingStateChange(CefBrowser source, boolean loading, boolean canGoBack, boolean canGoForward) {
                SwingUtilities.invokeLater(() -> {
                    tab.loading = loading;
                    tab.cefCanGoBack = canGoBack;
                    tab.cefCanGoForward = canGoForward;
                    if (!loading) {
                        tab.navigatingHistory = false;
                    }
                    if (activeTab == tab) {
                        progressBar.setVisible(loading);
                        reloadButton.setIcon(loading ? stopIcon : reloadIcon);
                        reloadButton.setToolTipText(loading ? "Dừng tải trang" : "Tải lại trang (Ctrl+R / F5)");
                        statusLabel.setForeground(MUTED);
                        if (loading) statusLabel.setText("Đang tải nội dung...");
                        else if (!tab.isHome) statusLabel.setText("Đã tải xong - " + shortHost(tab.currentUrl));
                        refreshNavigationButtons();
                    }
                    refreshTabSurfaces();
                });
            }

            @Override public void onLoadEnd(CefBrowser source, CefFrame frame, int httpStatusCode) {
                if (frame != null && frame.isMain()) {
                    SwingUtilities.invokeLater(() -> {
                        String loadedUrl = frame.getURL();
                        // If CefBrowserWr just finished initializing its default "about:blank" while a user navigation is pending, load it immediately!
                        if (tab.pendingLoadUrl != null && (loadedUrl == null || loadedUrl.isBlank() || "about:blank".equals(loadedUrl))) {
                            source.loadURL(tab.pendingLoadUrl);
                        }
                    });
                }
            }

            @Override public void onLoadError(CefBrowser source, CefFrame frame, CefLoadHandler.ErrorCode errorCode, String errorText, String failedUrl) {
                if (frame.isMain() && errorCode != CefLoadHandler.ErrorCode.ERR_ABORTED) SwingUtilities.invokeLater(() -> {
                    if (!tab.searchFallbackAttempted && failedUrl != null
                            && failedUrl.startsWith("https://www.google.com/search?")) {
                        tab.searchFallbackAttempted = true;
                        int queryStart = failedUrl.indexOf('?');
                        String fallbackUrl = "https://www.bing.com/search?" + failedUrl.substring(queryStart + 1);
                        tab.currentUrl = fallbackUrl;
                        tab.pendingLoadUrl = fallbackUrl;
                        tab.title = "Tìm kiếm trên web";
                        tab.status = "Google không phản hồi, đang thử Bing...";
                        if (activeTab == tab) statusLabel.setText(tab.status);
                        source.loadURL(fallbackUrl);
                        return;
                    }
                    tab.status = "Không tải được trang: " + errorText;
                    if (activeTab == tab) {
                        statusLabel.setForeground(ERROR);
                        statusLabel.setText(tab.status);
                        progressBar.setVisible(false);
                    }
                });
            }
        });
        tab.client.addFocusHandler(new CefFocusHandlerAdapter() {
            @Override
            public void onGotFocus(CefBrowser source) {
                if (activeTab != tab) {
                    SwingUtilities.invokeLater(() -> selectTab(tab, false));
                }
                if (browserFocus) return;
                browserFocus = true;
                SwingUtilities.invokeLater(() -> {
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
                    source.setFocus(true);
                });
            }

            @Override
            public void onTakeFocus(CefBrowser source, boolean next) {
                browserFocus = false;
            }
        });
        tab.client.addKeyboardHandler(new CefKeyboardHandlerAdapter() {
            @Override
            public boolean onPreKeyEvent(CefBrowser source, CefKeyEvent event, BoolRef isKeyboardShortcut) {
                if (event.type != CefKeyEvent.EventType.KEYEVENT_RAWKEYDOWN
                        && event.type != CefKeyEvent.EventType.KEYEVENT_KEYDOWN) {
                    return false;
                }
                boolean ctrl = (event.modifiers & EventFlags.EVENTFLAG_CONTROL_DOWN) != 0;
                boolean alt = (event.modifiers & EventFlags.EVENTFLAG_ALT_DOWN) != 0;
                int code = event.windows_key_code;
                boolean matchesShortcut = (ctrl && (code == KeyEvent.VK_L || code == KeyEvent.VK_T
                        || code == KeyEvent.VK_W || code == KeyEvent.VK_R || code == KeyEvent.VK_TAB || code == KeyEvent.VK_H))
                        || (alt && (code == KeyEvent.VK_D || code == KeyEvent.VK_LEFT || code == KeyEvent.VK_RIGHT))
                        || code == KeyEvent.VK_F5;
                if (!matchesShortcut) {
                    return false;
                }
                long now = System.currentTimeMillis();
                if (now - lastShortcutTimeMillis < 80L) {
                    return true;
                }
                lastShortcutTimeMillis = now;
                if ((ctrl && code == KeyEvent.VK_L) || (alt && code == KeyEvent.VK_D)) {
                    SwingUtilities.invokeLater(BrowserPanel.this::focusAddress);
                    return true;
                }
                if (ctrl && code == KeyEvent.VK_T) {
                    SwingUtilities.invokeLater(BrowserPanel.this::newTab);
                    return true;
                }
                if (ctrl && code == KeyEvent.VK_W) {
                    SwingUtilities.invokeLater(BrowserPanel.this::closeActiveTab);
                    return true;
                }
                if ((ctrl && code == KeyEvent.VK_R) || code == KeyEvent.VK_F5) {
                    SwingUtilities.invokeLater(BrowserPanel.this::reloadActiveTab);
                    return true;
                }
                if (ctrl && code == KeyEvent.VK_TAB) {
                    SwingUtilities.invokeLater(BrowserPanel.this::nextTab);
                    return true;
                }
                if (ctrl && code == KeyEvent.VK_H) {
                    SwingUtilities.invokeLater(BrowserPanel.this::showHistoryDialog);
                    return true;
                }
                if (alt && code == KeyEvent.VK_LEFT) {
                    SwingUtilities.invokeLater(BrowserPanel.this::goBack);
                    return true;
                }
                if (alt && code == KeyEvent.VK_RIGHT) {
                    SwingUtilities.invokeLater(BrowserPanel.this::goForward);
                    return true;
                }
                return false;
            }
        });
        tab.client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
            @Override
            public void onAfterCreated(CefBrowser source) {
                SwingUtilities.invokeLater(() -> {
                    tab.nativeBrowserCreated = true;
                    // Critical fix: if the user clicked a QuickLink or pressed Enter before CefBrowserWr finished
                    // creating the native CefBrowser (100ms delayedUpdate_), load the pending URL right now!
                    if (tab.pendingLoadUrl != null && !tab.pendingLoadUrl.isBlank()) {
                        source.loadURL(tab.pendingLoadUrl);
                    }
                });
            }

            @Override
            public boolean onBeforePopup(CefBrowser source, CefFrame frame, String targetUrl, String targetFrameName) {
                String popupUrl = targetUrl == null || targetUrl.isBlank() ? "about:blank" : targetUrl;
                SwingUtilities.invokeLater(() -> addBrowserTab(popupUrl, true, false, false));
                return true;
            }
        });
    }

    public void navigateAddress(String input) {
        if (input == null || input.isBlank()) return;
        navigateInTab(activeTab, input, false);
    }

    private void navigateInTab(BrowserTab tab, String input, boolean keepAddressFocus) {
        if (tab == null || input == null || input.isBlank()) return;
        try {
            String resolved = NavigationInput.resolve(input);
            tab.searchFallbackAttempted = false;
            tab.isHome = false;
            tab.currentUrl = resolved;
            tab.pendingLoadUrl = resolved;
            tab.title = isSearchUrl(resolved) ? ("Tìm: " + input.trim()) : safeHostTitle(resolved);
            if (tab.homePage != null) {
                tab.homePage.clearSearchField();
            }
            pushHistoryStep(tab, new NavHistoryStep(tab.title, resolved, false));
            if (historyStore != null) {
                historyStore.record(tab.title, resolved);
            }

            // Show the browser card first and validate layout so CefBrowserWr's Canvas has valid bounds immediately.
            tab.localLayout.show(tab.localCards, "browser");
            tab.localCards.revalidate();
            tab.localCards.validate();
            if (tab.browserComponent != null) {
                tab.browserComponent.validate();
            }
            workspace.revalidate();
            workspace.repaint();

            dispatchBrowserLoadWithRetry(tab, resolved);

            if (activeTab == tab) {
                addressField.setText(resolved);
                statusLabel.setForeground(MUTED);
                statusLabel.setText(isSearchUrl(resolved) ? "Đang tìm kiếm trên web..." : "Đang mở trang...");
                progressBar.setVisible(tab.browser != null);
                refreshNavigationButtons();
                if (keepAddressFocus) {
                    takeFocusFromBrowserToField(addressField, true);
                } else {
                    // Release Swing focus owner so the next click on addressField is guaranteed to fire focusGained!
                    KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
                    if (tab.browser != null) {
                        browserFocus = true;
                        tab.browser.setFocus(true);
                    }
                }
            }
            refreshTabSurfaces();
        } catch (IllegalArgumentException ex) {
            if (activeTab == tab) {
                statusLabel.setForeground(ERROR);
                statusLabel.setText(ex.getMessage());
            }
        }
    }

    /**
     * Dispatches loadURL immediately and schedules follow-up checks at 130ms and 320ms
     * in case CefBrowserWr's 100ms delayedUpdate_ timer was still creating the native CefBrowser
     * when the card switched from "home" to "browser".
     */
    private void dispatchBrowserLoadWithRetry(BrowserTab tab, String targetUrl) {
        if (tab.browser == null) return;
        try {
            tab.browser.createImmediately();
        } catch (Exception ignored) {
        }
        tab.browser.loadURL(targetUrl);
        for (int delayMs : new int[]{130, 320}) {
            Timer retry = new Timer(delayMs, e -> {
                if (!tab.isHome && targetUrl.equals(tab.pendingLoadUrl) && tab.browser != null) {
                    String current = tab.browser.getURL();
                    if (current == null || current.isBlank() || "about:blank".equals(current)) {
                        tab.browser.loadURL(targetUrl);
                    }
                }
            });
            retry.setRepeats(false);
            retry.start();
        }
    }

    private void pushHistoryStep(BrowserTab tab, NavHistoryStep step) {
        if (tab.historyIndex >= 0 && tab.historyIndex < tab.historyEntries.size()) {
            NavHistoryStep current = tab.historyEntries.get(tab.historyIndex);
            if (current.url().equalsIgnoreCase(step.url()) && current.home() == step.home()) {
                tab.historyEntries.set(tab.historyIndex, step);
                return;
            }
        }
        while (tab.historyEntries.size() > tab.historyIndex + 1) {
            tab.historyEntries.remove(tab.historyEntries.size() - 1);
        }
        tab.historyEntries.add(step);
        tab.historyIndex = tab.historyEntries.size() - 1;
    }

    private void recordStepInTabIfChanged(BrowserTab tab, String title, String url, boolean home) {
        if (tab.navigatingHistory) return;
        if (tab.historyIndex >= 0 && tab.historyIndex < tab.historyEntries.size()) {
            NavHistoryStep current = tab.historyEntries.get(tab.historyIndex);
            if (current.url().equalsIgnoreCase(url)) {
                return;
            }
        }
        pushHistoryStep(tab, new NavHistoryStep(title, url, home));
    }

    private void updateCurrentStepTitle(BrowserTab tab, String newTitle) {
        if (tab.historyIndex >= 0 && tab.historyIndex < tab.historyEntries.size()) {
            NavHistoryStep current = tab.historyEntries.get(tab.historyIndex);
            if (!current.home()) {
                tab.historyEntries.set(tab.historyIndex, new NavHistoryStep(newTitle, current.url(), false));
            }
        }
    }

    private boolean canTabGoBack(BrowserTab tab) {
        return tab != null && tab.historyIndex > 0;
    }

    private boolean canTabGoForward(BrowserTab tab) {
        return tab != null && tab.historyIndex + 1 < tab.historyEntries.size();
    }

    public void goBack() { withActive(this::goBackInTab); }
    public void goForward() { withActive(this::goForwardInTab); }

    private void goBackInTab(BrowserTab tab) {
        if (!canTabGoBack(tab)) return;
        tab.historyIndex--;
        applyHistoryStep(tab, tab.historyEntries.get(tab.historyIndex));
    }

    private void goForwardInTab(BrowserTab tab) {
        if (!canTabGoForward(tab)) return;
        tab.historyIndex++;
        applyHistoryStep(tab, tab.historyEntries.get(tab.historyIndex));
    }

    private void applyHistoryStep(BrowserTab tab, NavHistoryStep step) {
        tab.navigatingHistory = true;
        if (step.home()) {
            tab.isHome = true;
            tab.loading = false;
            tab.pendingLoadUrl = null;
            tab.currentUrl = "npt://home";
            tab.title = "Trang chủ";
            if (tab.homePage != null) {
                tab.homePage.clearSearchField();
            }
            tab.localLayout.show(tab.localCards, "home");
            if (activeTab == tab) {
                addressField.setText("");
                statusLabel.setForeground(MUTED);
                statusLabel.setText("Trang chủ - Chọn lối tắt hoặc nhập từ khóa tìm kiếm");
                progressBar.setVisible(false);
                reloadButton.setIcon(reloadIcon);
                takeFocusFromBrowserToField(addressField, false);
            }
            tab.navigatingHistory = false;
        } else {
            tab.isHome = false;
            tab.currentUrl = step.url();
            tab.pendingLoadUrl = step.url();
            tab.title = step.title();
            tab.localLayout.show(tab.localCards, "browser");
            tab.localCards.revalidate();
            tab.localCards.validate();
            if (tab.browser != null) {
                dispatchBrowserLoadWithRetry(tab, step.url());
            } else {
                tab.navigatingHistory = false;
            }
            if (activeTab == tab) {
                addressField.setText(step.url());
                statusLabel.setForeground(MUTED);
                statusLabel.setText("Đang mở lại từ lịch sử: " + shortHost(step.url()));
                progressBar.setVisible(tab.browser != null);
            }
        }
        refreshNavigationButtons();
        refreshTabSurfaces();
    }

    private void selectTab(BrowserTab tab, boolean focusAddress) {
        if (tab == null || !tabs.contains(tab)) return;
        activeTab = tab;
        ((CardLayout) workspace.getLayout()).show(workspace, tab.cardKey);
        addressField.setText(tab.isHome ? "" : (tab.currentUrl == null ? "" : tab.currentUrl));
        statusLabel.setForeground(tab.status.startsWith("Không tải") ? ERROR : MUTED);
        statusLabel.setText(tab.isHome ? "Sẵn sàng khám phá - Chọn lối tắt hoặc tìm kiếm trên web" : (tab.loading ? "Đang tải nội dung..." : tab.status));
        progressBar.setVisible(tab.loading && !tab.isHome);
        reloadButton.setIcon(tab.loading ? stopIcon : reloadIcon);
        refreshNavigationButtons();
        refreshTabSurfaces();
        if (focusAddress || tab.isHome) {
            takeFocusFromBrowserToField(addressField, true);
        } else if (tab.browser != null) {
            browserFocus = true;
            KeyboardFocusManager.getCurrentKeyboardFocusManager().clearGlobalFocusOwner();
            tab.browser.setFocus(true);
        }
    }

    private void closeTab(BrowserTab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        boolean wasActive = activeTab == tab;
        tabs.remove(tab);
        topTabStrip.remove(tab.tabChip);
        workspace.remove(tab.localCards);
        try { if (tab.browser != null) tab.browser.close(true); } catch (Exception ignored) { }
        try { if (tab.client != null) tab.client.dispose(); } catch (Exception ignored) { }
        homePages.remove(tab.homePage);
        rebuildTabListsStructure();
        if (tabs.isEmpty()) {
            addBrowserTab("", true, true, true);
        } else if (wasActive) {
            selectTab(tabs.get(Math.min(index, tabs.size() - 1)), false);
        } else {
            refreshTabSurfaces();
        }
        workspace.revalidate();
        workspace.repaint();
    }

    private void rebuildTabListsStructure() {
        railTabList.removeAll();
        railTabList.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        for (BrowserTab tab : tabs) {
            railTabList.add(tab.railButton);
            railTabList.add(Box.createVerticalStrut(7));
        }
        railTabList.revalidate();
        railTabList.repaint();
        topTabStrip.revalidate();
        topTabStrip.repaint();
    }

    /** Updates existing tab chips and rail icons in-place without destroying components via removeAll(). */
    private void refreshTabSurfaces() {
        for (BrowserTab tab : tabs) {
            if (tab.tabChip != null) {
                tab.tabChip.refresh();
            }
            if (tab.railButton != null) {
                tab.railButton.setIcon(iconForTab(tab));
                tab.railButton.setToolTipText("Chuyển tới: " + (tab.isHome ? "Trang chủ" : tab.title));
                tab.railButton.setAccent(tab == activeTab);
                tab.railButton.repaint();
            }
        }
        topTabStrip.revalidate();
        topTabStrip.repaint();
        if (activeTab != null) {
            refreshNavigationButtons();
            bookmarkButton.setIcon(bookmarks.containsKey(activeTab.currentUrl) ? bookmarkFilledIcon : bookmarkEmptyIcon);
        }
    }

    private void refreshNavigationButtons() {
        backButton.setEnabled(canTabGoBack(activeTab));
        forwardButton.setEnabled(canTabGoForward(activeTab));
    }

    private void toggleBookmark() {
        if (activeTab == null || activeTab.isHome || activeTab.currentUrl == null || activeTab.currentUrl.isBlank()) {
            statusLabel.setText("Mở một trang web trước khi lưu dấu trang.");
            return;
        }
        if (bookmarks.containsKey(activeTab.currentUrl)) {
            bookmarks.remove(activeTab.currentUrl);
            statusLabel.setText("Đã bỏ dấu trang.");
        } else {
            bookmarks.put(activeTab.currentUrl, activeTab.title);
            statusLabel.setText("Đã lưu dấu trang: " + activeTab.title);
        }
        bookmarkButton.setIcon(bookmarks.containsKey(activeTab.currentUrl) ? bookmarkFilledIcon : bookmarkEmptyIcon);
    }

    public void showHistoryDialog() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, "Lịch sử duyệt web & tìm kiếm", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout(8, 8));
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        DefaultListModel<HistoryEntry> model = new DefaultListModel<>();
        if (historyStore != null) {
            for (HistoryEntry entry : historyStore.list()) {
                model.addElement(entry);
            }
        }
        JList<HistoryEntry> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFont(UiFonts.ui(Font.PLAIN, 13));
        list.setCellRenderer((jList, value, index, isSelected, cellHasFocus) -> {
            JLabel label = new JLabel("[" + value.visitedAt() + "]  " + value.title() + "  —  " + value.url());
            label.setOpaque(true);
            label.setFont(UiFonts.ui(Font.PLAIN, 13));
            label.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
            label.setBackground(isSelected ? new Color(75, 58, 175) : new Color(16, 26, 58));
            label.setForeground(Color.WHITE);
            return label;
        });
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && list.getSelectedValue() != null) {
                    String target = list.getSelectedValue().url();
                    dialog.dispose();
                    navigateInTab(activeTab, target, false);
                }
            }
        });

        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(680, 340));
        content.add(scroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton openBtn = new JButton("Mở trang đã chọn");
        openBtn.addActionListener(e -> {
            HistoryEntry selected = list.getSelectedValue();
            if (selected != null) {
                dialog.dispose();
                navigateInTab(activeTab, selected.url(), false);
            }
        });
        JButton clearBtn = new JButton("Xóa lịch sử");
        clearBtn.addActionListener(e -> {
            if (historyStore != null) {
                try {
                    historyStore.clear();
                    model.clear();
                    statusLabel.setText("Đã xóa toàn bộ lịch sử duyệt web.");
                } catch (IOException ignored) {
                }
            }
        });
        JButton closeBtn = new JButton("Đóng");
        closeBtn.addActionListener(e -> dialog.dispose());
        actions.add(clearBtn);
        actions.add(openBtn);
        actions.add(closeBtn);
        content.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private static Icon iconForTab(BrowserTab tab) {
        if (tab == null || tab.isHome) {
            return new VectorIcon(VectorIcon.Kind.HOME, 15, Color.WHITE);
        }
        return vectorIconForTitle(tab.title, 15, Color.WHITE);
    }

    private static Icon vectorIconForTitle(String title, int size, Color defaultColor) {
        String value = title == null ? "" : title.toLowerCase();
        if (value.contains("shrimple") || value.contains("trang chủ")) {
            return new VectorIcon(VectorIcon.Kind.SHRIMPLE, size, defaultColor);
        }
        if (value.contains("github")) {
            return new VectorIcon(VectorIcon.Kind.GITHUB, size, defaultColor);
        }
        if (value.contains("java")) {
            return new VectorIcon(VectorIcon.Kind.JAVA, size, new Color(255, 148, 94));
        }
        if (value.contains("youtube")) {
            return new VectorIcon(VectorIcon.Kind.YOUTUBE, size, new Color(255, 82, 104));
        }
        if (value.contains("tìm:") || value.contains("google") || value.contains("bing")) {
            return new VectorIcon(VectorIcon.Kind.SEARCH, size, new Color(110, 220, 255));
        }
        return new VectorIcon(VectorIcon.Kind.GLOBE, size, defaultColor);
    }

    private static boolean isSearchUrl(String url) {
        return url != null && (url.startsWith("https://www.google.com/search?q=")
                || url.startsWith("https://www.bing.com/search?q="));
    }

    private static String safeHostTitle(String url) {
        try {
            URI uri = URI.create(url);
            return uri.getHost() == null ? url : uri.getHost().replaceFirst("^www\\.", "");
        } catch (Exception ignored) { return url; }
    }

    private static String shortHost(String url) {
        if (url == null || url.isBlank() || url.startsWith("npt:")) return "Trang chủ";
        try {
            URI uri = URI.create(url);
            return uri.getHost() == null ? url : uri.getHost();
        } catch (Exception ignored) { return url; }
    }

    private void withActive(java.util.function.Consumer<BrowserTab> action) {
        if (activeTab != null) action.accept(activeTab);
    }

    public void syncSettings() {
        if (quickLinkStore != null) {
            try {
                quickLinkStore.syncHomeUrl(config.homeUrl());
            } catch (IOException ignored) {
            }
        }
        refreshAllHomeShortcuts();
    }

    public void goHome() {
        withActive(tab -> {
            if (!tab.isHome) {
                pushHistoryStep(tab, new NavHistoryStep("Trang chủ", "npt://home", true));
            }
            applyHistoryStep(tab, new NavHistoryStep("Trang chủ", "npt://home", true));
        });
    }

    public void newTab() { addBrowserTab("", true, true, true); }
    public void closeActiveTab() { if (activeTab != null) closeTab(activeTab); }
    public void reloadActiveTab() {
        if (activeTab != null && !activeTab.isHome && activeTab.browser != null) {
            if (activeTab.loading) activeTab.browser.stopLoad(); else activeTab.browser.reload();
        }
    }
    public void nextTab() {
        if (tabs.size() > 1 && activeTab != null) selectTab(tabs.get((tabs.indexOf(activeTab) + 1) % tabs.size()), false);
    }
    public void focusAddress() {
        takeFocusFromBrowserToField(addressField, true);
    }

    // Package/test helpers for automated verification of tabs, focus, pending URLs, and navigation history:
    public int getTabCount() { return tabs.size(); }
    public String getActiveTabUrl() { return activeTab == null ? "" : activeTab.currentUrl; }
    public String getActiveTabPendingUrl() { return activeTab == null ? null : activeTab.pendingLoadUrl; }
    public boolean isActiveTabHome() { return activeTab != null && activeTab.isHome; }
    public List<NavHistoryStep> getActiveTabHistory() { return activeTab == null ? List.of() : List.copyOf(activeTab.historyEntries); }
    public int getActiveTabHistoryIndex() { return activeTab == null ? -1 : activeTab.historyIndex; }
    public JTextField getAddressField() { return addressField; }
    public HistoryStore getHistoryStore() { return historyStore; }

    private void refreshAllHomeShortcuts() {
        for (HomePage page : new ArrayList<>(homePages)) page.refreshShortcuts();
    }

    private void addQuickLinkFromDialog() {
        if (quickLinkStore == null) {
            JOptionPane.showMessageDialog(this, "Không mở được kho lối tắt. Kiểm tra thư mục config.", "NPT Browser", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JTextField titleField = new JTextField(24);
        JTextField urlField = new JTextField(24);
        titleField.setFont(UiFonts.ui(Font.PLAIN, 13));
        urlField.setFont(UiFonts.ui(Font.PLAIN, 13));
        JPanel fields = new JPanel(new java.awt.GridLayout(0, 1, 5, 5));
        fields.add(new JLabel("Tên trang web"));
        fields.add(titleField);
        fields.add(new JLabel("Địa chỉ URL"));
        fields.add(urlField);
        int result = JOptionPane.showConfirmDialog(this, fields, "Thêm lối tắt", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;
        try {
            String rawUrl = urlField.getText().trim();
            if (rawUrl.isBlank()) throw new IllegalArgumentException("Hãy nhập địa chỉ trang web.");
            String resolved = NavigationInput.resolve(rawUrl);
            if (!(resolved.startsWith("http://") || resolved.startsWith("https://")) || isSearchUrl(resolved)) {
                throw new IllegalArgumentException("Địa chỉ lối tắt phải là URL hoặc tên miền, không phải từ khóa tìm kiếm.");
            }
            String title = titleField.getText().trim();
            if (title.isBlank()) title = safeHostTitle(resolved);
            quickLinkStore.add(new QuickLink(title, resolved, "LINK", "7246FF"));
            refreshAllHomeShortcuts();
            statusLabel.setForeground(MUTED);
            statusLabel.setText("Đã thêm lối tắt: " + title);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Không thể thêm lối tắt", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void removeQuickLink(QuickLink link) {
        if (quickLinkStore == null) return;
        int answer = JOptionPane.showConfirmDialog(this,
                "Xóa lối tắt '" + link.title() + "'?", "Xác nhận xóa", JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;
        try {
            quickLinkStore.remove(link);
            refreshAllHomeShortcuts();
            statusLabel.setForeground(MUTED);
            statusLabel.setText("Đã xóa lối tắt: " + link.title());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Không lưu được thay đổi: " + ex.getMessage(), "Lỗi lưu lối tắt", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void close() {
        for (BrowserTab tab : new ArrayList<>(tabs)) {
            try { if (tab.browser != null) tab.browser.close(true); } catch (Exception ignored) { }
            try { if (tab.client != null) tab.client.dispose(); } catch (Exception ignored) { }
        }
        tabs.clear();
    }

    private final class BrowserTab {
        private final int number;
        private final String cardKey;
        private CefClient client;
        private CefBrowser browser;
        private Component browserComponent;
        private JPanel localCards;
        private CardLayout localLayout;
        private HomePage homePage;
        private TabChip tabChip;
        private ActionButton railButton;
        private final List<NavHistoryStep> historyEntries = new ArrayList<>();
        private int historyIndex = -1;
        private boolean navigatingHistory;
        private String title = "Trang chủ";
        private String currentUrl = "npt://home";
        private volatile String pendingLoadUrl;
        private volatile boolean nativeBrowserCreated;
        private String status = "Sẵn sàng";
        private boolean isHome = true;
        private boolean loading;
        private boolean cefCanGoBack;
        private boolean cefCanGoForward;
        private boolean searchFallbackAttempted;
        private BrowserTab(int number) { this.number = number; this.cardKey = "browser-tab-" + number; }
    }

    /** Horizontal tab chip rendered in the top tab bar; updates in-place without removeAll(). */
    private final class TabChip extends JPanel {
        private final BrowserTab tab;
        private final JLabel iconLabel = new JLabel();
        private final JLabel titleLabel = new JLabel();
        private boolean hovering;

        private TabChip(BrowserTab tab) {
            super(new BorderLayout(7, 0));
            this.tab = tab;
            setOpaque(false);
            setPreferredSize(new Dimension(195, 32));
            setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 6));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            add(iconLabel, BorderLayout.WEST);
            titleLabel.setFont(UiFonts.ui(Font.BOLD, 12));
            titleLabel.setForeground(TEXT);
            add(titleLabel, BorderLayout.CENTER);

            JButton closeBtn = new JButton(new VectorIcon(VectorIcon.Kind.CLOSE, 11, new Color(210, 224, 255)));
            closeBtn.setPreferredSize(new Dimension(20, 20));
            closeBtn.setBorder(BorderFactory.createEmptyBorder());
            closeBtn.setContentAreaFilled(false);
            closeBtn.setOpaque(false);
            closeBtn.setFocusable(false);
            closeBtn.setToolTipText("Đóng tab (Ctrl+W)");
            closeBtn.addActionListener(e -> closeTab(tab));
            add(closeBtn, BorderLayout.EAST);

            MouseAdapter clickSelect = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isMiddleMouseButton(e)) {
                        closeTab(tab);
                    } else if (SwingUtilities.isLeftMouseButton(e)) {
                        selectTab(tab, false);
                    }
                }
                @Override public void mouseEntered(MouseEvent e) { hovering = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovering = false; repaint(); }
            };
            addMouseListener(clickSelect);
            iconLabel.addMouseListener(clickSelect);
            titleLabel.addMouseListener(clickSelect);
            refresh();
        }

        private void refresh() {
            iconLabel.setIcon(iconForTab(tab));
            String displayTitle = tab.isHome ? "Trang chủ" : (tab.title == null || tab.title.isBlank() ? "Tab " + tab.number : tab.title);
            titleLabel.setText(displayTitle);
            setToolTipText(displayTitle + (tab.isHome ? "" : " (" + tab.currentUrl + ")"));
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean active = (tab == activeTab);
            Color c1 = active ? new Color(92, 58, 210, 235) : (hovering ? new Color(28, 44, 92, 220) : new Color(15, 25, 56, 200));
            Color c2 = active ? new Color(28, 92, 188, 235) : new Color(10, 18, 42, 200);
            g.setPaint(new GradientPaint(0, 0, c1, getWidth(), getHeight(), c2));
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 14, 14));
            g.setColor(active ? new Color(90, 210, 255, 220) : new Color(68, 92, 160, 140));
            g.draw(new RoundRectangle2D.Float(.5f, .5f, getWidth() - 2, getHeight() - 2, 14, 14));
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    @FunctionalInterface private interface NavigateHandler { void navigate(String destination); }

    private static final class HomePage extends JPanel {
        private static final Image BACKGROUND = loadBackground();
        private final JTextField searchField = new PlaceholderField("Tìm kiếm hoặc nhập địa chỉ web");
        private final QuickLinkStore quickLinkStore;
        private final java.util.function.Supplier<String> homeUrlSupplier;
        private final NavigateHandler navigate;
        private final Runnable addLinkAction;
        private final java.util.function.Consumer<QuickLink> removeLinkAction;
        private final java.util.function.Consumer<JTextField> focusFieldHandler;
        private final JPanel shortcuts = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        private final JScrollPane shortcutsScroll = new JScrollPane(shortcuts,
                JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);

        private HomePage(QuickLinkStore quickLinkStore, java.util.function.Supplier<String> homeUrlSupplier,
                         NavigateHandler navigate, Runnable addLinkAction,
                         java.util.function.Consumer<QuickLink> removeLinkAction,
                         java.util.function.Consumer<JTextField> focusFieldHandler) {
            super(new BorderLayout());
            this.quickLinkStore = quickLinkStore;
            this.homeUrlSupplier = homeUrlSupplier;
            this.navigate = navigate;
            this.addLinkAction = addLinkAction;
            this.removeLinkAction = removeLinkAction;
            this.focusFieldHandler = focusFieldHandler;
            setOpaque(true);
            setBackground(INK);
            JPanel center = new JPanel();
            center.setOpaque(false);
            center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
            center.setBorder(BorderFactory.createEmptyBorder(12, 24, 5, 24));
            center.add(Box.createVerticalGlue());

            LogoMark logo = new LogoMark();
            logo.setAlignmentX(Component.CENTER_ALIGNMENT);
            center.add(logo);
            center.add(Box.createVerticalStrut(1));
            GradientTitle title = new GradientTitle("NPT BROWSER");
            title.setAlignmentX(Component.CENTER_ALIGNMENT);
            center.add(title);
            JLabel tagline = new JLabel("E X P L O R E   B E Y O N D   T H E   O R D I N A R Y", SwingConstants.CENTER);
            tagline.setForeground(new Color(194, 211, 255));
            tagline.setFont(UiFonts.ui(Font.PLAIN, 10));
            tagline.setAlignmentX(Component.CENTER_ALIGNMENT);
            center.add(tagline);
            center.add(Box.createVerticalStrut(28));

            JPanel search = buildHomeSearch(navigate);
            search.setAlignmentX(Component.CENTER_ALIGNMENT);
            search.setMaximumSize(new Dimension(760, 62));
            center.add(search);
            center.add(Box.createVerticalStrut(24));

            shortcuts.setOpaque(false);
            refreshShortcuts();
            shortcuts.setAlignmentX(Component.CENTER_ALIGNMENT);
            shortcutsScroll.setOpaque(false);
            shortcutsScroll.getViewport().setOpaque(false);
            shortcutsScroll.setBorder(BorderFactory.createEmptyBorder());
            shortcutsScroll.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 7));
            shortcutsScroll.setPreferredSize(new Dimension(800, 172));
            shortcutsScroll.setMaximumSize(new Dimension(1060, 172));
            shortcutsScroll.setAlignmentX(Component.CENTER_ALIGNMENT);
            center.add(shortcutsScroll);
            center.add(Box.createVerticalGlue());
            add(center, BorderLayout.CENTER);

            JPanel quote = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 10));
            quote.setOpaque(false);
            quote.setBorder(BorderFactory.createEmptyBorder(0, 20, 12, 10));
            JLabel orbit = new JLabel(new VectorIcon(VectorIcon.Kind.SHRIMPLE, 20, new Color(144, 130, 255)));
            quote.add(orbit);
            JPanel quoteWords = new JPanel(new BorderLayout(0, 2));
            quoteWords.setOpaque(false);
            JLabel phrase = new JLabel("Công nghệ mở ra những chân trời mới");
            phrase.setForeground(new Color(226, 234, 255));
            phrase.setFont(UiFonts.ui(Font.PLAIN, 11));
            JLabel sub = new JLabel("NPT BROWSER  -  SPACE EDITION");
            sub.setForeground(new Color(130, 159, 220));
            sub.setFont(UiFonts.ui(Font.BOLD, 9));
            quoteWords.add(phrase, BorderLayout.NORTH);
            quoteWords.add(sub, BorderLayout.SOUTH);
            quote.add(quoteWords);
            add(quote, BorderLayout.SOUTH);
        }

        private void clearSearchField() {
            searchField.setText("");
        }

        private void refreshShortcuts() {
            shortcuts.removeAll();
            List<QuickLink> links = quickLinkStore == null
                    ? QuickLinkStore.defaults(homeUrlSupplier.get()) : quickLinkStore.list();
            for (QuickLink link : links) {
                Color glow = colorFromHex(link.color());
                Icon badgeIcon = vectorIconForTitle(link.title(), 26, Color.WHITE);
                shortcuts.add(new ShortcutTile(badgeIcon, link.title(), shortDisplay(link.url()), glow,
                        () -> navigate.navigate(link.url()), () -> removeLinkAction.accept(link)));
            }
            shortcuts.add(new ShortcutTile(new VectorIcon(VectorIcon.Kind.PLUS, 24, Color.WHITE),
                    "Thêm lối tắt", "Thêm trang web", new Color(39, 214, 255),
                    addLinkAction, null));
            shortcuts.revalidate();
            shortcuts.repaint();
        }

        private static Color colorFromHex(String value) {
            try { return new Color(Integer.parseInt(value.replace("#", ""), 16)); }
            catch (Exception ignored) { return new Color(114, 70, 255); }
        }

        private JPanel buildHomeSearch(NavigateHandler navigate) {
            JPanel search = new JPanel(new BorderLayout(10, 0)) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setPaint(new GradientPaint(0, 0, new Color(8, 20, 58, 225), getWidth(), getHeight(), new Color(12, 17, 56, 238)));
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 28, 28));
                    g.setPaint(new GradientPaint(0, 0, CYAN, getWidth(), getHeight(), new Color(155, 79, 255)));
                    g.draw(new RoundRectangle2D.Float(.7f, .7f, getWidth() - 2, getHeight() - 2, 28, 28));
                    g.dispose();
                    super.paintComponent(graphics);
                }
            };
            search.setOpaque(false);
            search.setPreferredSize(new Dimension(720, 62));
            search.setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 10));
            JLabel glass = new JLabel(new VectorIcon(VectorIcon.Kind.SEARCH, 20, Color.WHITE), SwingConstants.CENTER);
            glass.setPreferredSize(new Dimension(42, 42));
            search.add(glass, BorderLayout.WEST);
            searchField.setOpaque(false);
            searchField.setForeground(TEXT);
            searchField.setCaretColor(CYAN);
            searchField.setFont(UiFonts.ui(Font.PLAIN, 15));
            searchField.setHorizontalAlignment(SwingConstants.CENTER);
            searchField.setBorder(BorderFactory.createEmptyBorder(7, 8, 7, 8));
            searchField.addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (focusFieldHandler != null) focusFieldHandler.accept(searchField);
                }
            });
            searchField.addActionListener(e -> {
                if (navigate != null) navigate.navigate(searchField.getText());
            });
            search.add(searchField, BorderLayout.CENTER);
            ActionButton go = new ActionButton(new VectorIcon(VectorIcon.Kind.GO_ARROW, 18, Color.WHITE), "Tìm kiếm / mở trang", true);
            go.setPreferredSize(new Dimension(42, 42));
            go.addActionListener(e -> {
                if (navigate != null) navigate.navigate(searchField.getText());
            });
            search.add(go, BorderLayout.EAST);
            return search;
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (BACKGROUND != null) {
                double scale = Math.max((double) getWidth() / BACKGROUND.getWidth(null), (double) getHeight() / BACKGROUND.getHeight(null));
                int width = (int) Math.ceil(BACKGROUND.getWidth(null) * scale);
                int height = (int) Math.ceil(BACKGROUND.getHeight(null) * scale);
                g.drawImage(BACKGROUND, (getWidth() - width) / 2, (getHeight() - height) / 2, width, height, null);
            } else {
                g.setPaint(new GradientPaint(0, 0, new Color(6, 17, 51), getWidth(), getHeight(), new Color(33, 14, 83)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
            g.setComposite(AlphaComposite.SrcOver.derive(0.13f));
            g.setColor(new Color(3, 8, 30));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.dispose();
        }

        private static Image loadBackground() {
            try { return ImageIO.read(HomePage.class.getResourceAsStream("/space-background.jpg")); }
            catch (IOException | IllegalArgumentException ex) { return null; }
        }

        private static String shortDisplay(String url) {
            try { URI uri = URI.create(url); return uri.getHost() == null ? url : uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : ""); }
            catch (Exception ignored) { return url; }
        }
    }

    private static final class LogoMark extends JPanel {
        private LogoMark() { setOpaque(false); setPreferredSize(new Dimension(118, 105)); setMaximumSize(new Dimension(118, 105)); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            g.setColor(new Color(0, 171, 255, 35));
            g.fill(new Ellipse2D.Double(cx - 46, cy - 40, 92, 80));
            g.rotate(-0.23, cx, cy);
            g.setStroke(new java.awt.BasicStroke(4.3f));
            g.setPaint(new GradientPaint(cx - 49, cy, new Color(36, 233, 255), cx + 48, cy, new Color(133, 76, 255)));
            g.drawOval(cx - 51, cy - 22, 102, 45);
            g.rotate(0.23, cx, cy);
            g.setFont(UiFonts.ui(Font.BOLD, 76));
            g.setPaint(new GradientPaint(cx - 36, cy - 37, new Color(0, 226, 255), cx + 34, cy + 34, new Color(135, 74, 255)));
            String n = "N";
            int width = g.getFontMetrics().stringWidth(n);
            g.drawString(n, cx - width / 2, cy + 27);
            g.dispose();
        }
    }

    private static final class GradientTitle extends JLabel {
        private GradientTitle(String text) { super(text, SwingConstants.CENTER); setFont(UiFonts.ui(Font.BOLD, 38)); setPreferredSize(new Dimension(600, 51)); setMaximumSize(new Dimension(740, 51)); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font font = getFont();
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics();
            int x = (getWidth() - fm.stringWidth(getText())) / 2;
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g.setColor(new Color(28, 127, 255, 130));
            g.drawString(getText(), x + 1, y + 2);
            g.setPaint(new GradientPaint(x, y - 30, Color.WHITE, x + fm.stringWidth(getText()), y, new Color(149, 180, 255)));
            g.drawString(getText(), x, y);
            g.dispose();
        }
    }

    private static final class GlyphBadge extends JPanel {
        private final Icon icon;
        private final Color glow;

        private GlyphBadge(Icon icon, Color glow, int size) {
            this.icon = icon;
            this.glow = glow;
            setOpaque(false);
            Dimension dim = new Dimension(size, size);
            setPreferredSize(dim);
            setMinimumSize(dim);
            setMaximumSize(dim);
            setAlignmentX(Component.CENTER_ALIGNMENT);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 85));
            g.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, 16, 16));
            g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 165));
            g.draw(new RoundRectangle2D.Float(.5f, .5f, w - 2, h - 2, 16, 16));
            if (icon != null) {
                int ix = (w - icon.getIconWidth()) / 2;
                int iy = (h - icon.getIconHeight()) / 2;
                icon.paintIcon(this, g, ix, iy);
            }
            g.dispose();
        }
    }

    private static final class ShortcutTile extends JPanel {
        private boolean hovering;
        private final Runnable action;

        private ShortcutTile(Icon badgeIcon, String titleText, String host, Color glow, Runnable action, Runnable removeAction) {
            this.action = action;
            setOpaque(false);
            setPreferredSize(new Dimension(144, 152));
            setMinimumSize(new Dimension(136, 148));
            setMaximumSize(new Dimension(156, 152));
            setBorder(BorderFactory.createEmptyBorder(6, 9, 10, 9));
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.setPreferredSize(new Dimension(126, 20));
            top.setMaximumSize(new Dimension(126, 20));
            top.setMinimumSize(new Dimension(126, 20));
            top.setAlignmentX(Component.CENTER_ALIGNMENT);
            if (removeAction != null) {
                JButton remove = new JButton(new VectorIcon(VectorIcon.Kind.CLOSE, 11, new Color(211, 221, 255)));
                remove.setToolTipText("Xóa lối tắt");
                remove.setFocusable(false);
                remove.setMargin(new Insets(0, 0, 0, 0));
                remove.setOpaque(false);
                remove.setContentAreaFilled(false);
                remove.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
                remove.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                remove.addActionListener(e -> removeAction.run());
                top.add(remove, BorderLayout.EAST);
            }
            add(top);
            add(Box.createVerticalStrut(3));

            GlyphBadge glyph = new GlyphBadge(badgeIcon, glow, 56);
            add(glyph);
            add(Box.createVerticalStrut(9));

            JLabel title = new JLabel(titleText, SwingConstants.CENTER);
            title.setForeground(Color.WHITE);
            title.setFont(UiFonts.ui(Font.BOLD, 12));
            title.setHorizontalAlignment(SwingConstants.CENTER);
            title.setPreferredSize(new Dimension(126, 18));
            title.setMaximumSize(new Dimension(126, 18));
            title.setAlignmentX(Component.CENTER_ALIGNMENT);
            title.setToolTipText(titleText);
            add(title);
            add(Box.createVerticalStrut(4));

            JLabel detail = new JLabel(host, SwingConstants.CENTER);
            detail.setForeground(new Color(190, 205, 235));
            detail.setFont(UiFonts.ui(Font.PLAIN, 10));
            detail.setHorizontalAlignment(SwingConstants.CENTER);
            detail.setPreferredSize(new Dimension(126, 16));
            detail.setMaximumSize(new Dimension(126, 16));
            detail.setAlignmentX(Component.CENTER_ALIGNMENT);
            detail.setToolTipText(host);
            add(detail);

            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter listener = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovering = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovering = false; repaint(); }
                // Use mousePressed so clicking a ShortcutTile triggers immediately on first press without mouseClicked drift!
                @Override public void mousePressed(MouseEvent e) {
                    if (ShortcutTile.this.action != null && SwingUtilities.isLeftMouseButton(e)) {
                        ShortcutTile.this.action.run();
                    }
                }
            };
            addMouseListener(listener);
            glyph.addMouseListener(listener);
            title.addMouseListener(listener);
            detail.addMouseListener(listener);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0, 0, hovering ? new Color(42, 60, 135, 235) : new Color(12, 23, 59, 225), getWidth(), getHeight(), new Color(5, 12, 36, 235)));
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 23, 23));
            g.setPaint(new GradientPaint(0, 0, hovering ? new Color(61, 219, 255, 245) : new Color(77, 112, 218, 205), getWidth(), getHeight(), new Color(129, 75, 255, 210)));
            g.draw(new RoundRectangle2D.Float(.6f, .6f, getWidth() - 2, getHeight() - 2, 23, 23));
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class PlaceholderField extends JTextField {
        private final String placeholder;
        private PlaceholderField(String placeholder) { this.placeholder = placeholder; }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (getText().isEmpty()) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setFont(getFont());
                g.setColor(hasFocus() ? new Color(115, 136, 182, 160) : new Color(146, 165, 207));
                Insets insets = getInsets();
                int textWidth = g.getFontMetrics().stringWidth(placeholder);
                int contentWidth = Math.max(0, getWidth() - insets.left - insets.right);
                int x = switch (getHorizontalAlignment()) {
                    case SwingConstants.CENTER -> insets.left + (contentWidth - textWidth) / 2;
                    case SwingConstants.RIGHT, SwingConstants.TRAILING -> getWidth() - insets.right - textWidth;
                    default -> insets.left + 1;
                };
                int baseline = (getHeight() - g.getFontMetrics().getHeight()) / 2 + g.getFontMetrics().getAscent();
                g.drawString(placeholder, x, baseline);
                g.dispose();
            }
        }
    }

    private static final class ActionButton extends JButton {
        private boolean accent;
        private ActionButton(String text, String tooltip, boolean accent) {
            super(text);
            initStyle(tooltip, accent);
        }
        private ActionButton(Icon icon, String tooltip, boolean accent) {
            super(icon);
            initStyle(tooltip, accent);
        }
        private void initStyle(String tooltip, boolean accent) {
            this.accent = accent;
            setToolTipText(tooltip);
            setForeground(Color.WHITE);
            setFont(UiFonts.ui(Font.BOLD, 15));
            setFocusable(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setOpaque(false);
            setContentAreaFilled(false);
            setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        }
        private void setAccent(boolean accent) {
            this.accent = accent;
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int pad = accent ? 0 : 2;
            if (accent) {
                g.setPaint(new GradientPaint(0, 0, new Color(137, 74, 255), getWidth(), getHeight(), new Color(22, 136, 255)));
                g.fill(new RoundRectangle2D.Float(pad, pad, getWidth() - 2 * pad - 1, getHeight() - 2 * pad - 1, 16, 16));
                g.setColor(new Color(112, 194, 255, 180));
                g.draw(new RoundRectangle2D.Float(pad + .5f, pad + .5f, getWidth() - 2 * pad - 2, getHeight() - 2 * pad - 2, 16, 16));
            } else {
                Color bg = getModel().isPressed() ? new Color(92, 64, 191, 230) : getModel().isRollover() ? new Color(52, 69, 126, 210) : new Color(20, 33, 69, 175);
                g.setColor(bg);
                g.fill(new RoundRectangle2D.Float(pad, pad, getWidth() - 2 * pad - 1, getHeight() - 2 * pad - 1, 14, 14));
                g.setColor(new Color(83, 109, 178, 105));
                g.draw(new RoundRectangle2D.Float(pad + .5f, pad + .5f, getWidth() - 2 * pad - 2, getHeight() - 2 * pad - 2, 14, 14));
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
