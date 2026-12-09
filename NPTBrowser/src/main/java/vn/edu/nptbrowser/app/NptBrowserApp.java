package vn.edu.nptbrowser.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter;
import org.cef.CefApp;
import vn.edu.nptbrowser.config.AppConfig;
import vn.edu.nptbrowser.ui.BrowserFrame;
import vn.edu.nptbrowser.ui.BrowserFrame.UiFonts;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NptBrowserApp {
    private static final Pattern JSON_MESSAGE_FIELD = Pattern.compile("\"message\"\\s*:\\s*\"((?:\\\\.|[^\\\\\"])*)\"", Pattern.DOTALL);

    private NptBrowserApp() {
    }

    public static void main(String[] args) {
        setSystemLookAndFeel();
        UiFonts.installDefaults();
        SwingUtilities.invokeLater(() -> start(args));
    }

    private static void start(String[] args) {
        LoadingWindow loading = new LoadingWindow();
        loading.setVisible(true);

        CompletableFuture.supplyAsync(() -> initialize(args, loading))
                .whenComplete((context, error) -> SwingUtilities.invokeLater(() -> {
                    loading.dispose();
                    if (error != null) {
                        Throwable cause = error.getCause() == null ? error : error.getCause();
                        JOptionPane.showMessageDialog(
                                null,
                                "Không khởi động được NPT Browser.\n" + cause.getClass().getSimpleName() + ": " + cause.getMessage(),
                                "Lỗi khởi động",
                                JOptionPane.ERROR_MESSAGE);
                        return;
                    }
                    BrowserFrame frame = new BrowserFrame(context.cefApp(), context.config());
                    frame.setVisible(true);
                }));
    }

    private static AppContext initialize(String[] args, LoadingWindow loading) {
        try {
            AppConfig config = AppConfig.load();
            startFallbackLocalApiIfPortFree(5001);
            Files.createDirectories(config.jcefInstallDir());
            Files.createDirectories(config.browserCacheDir());

            CefAppBuilder builder = new CefAppBuilder();
            builder.setInstallDir(config.jcefInstallDir().toFile());
            builder.getCefSettings().windowless_rendering_enabled = false;
            builder.getCefSettings().cache_path = config.browserCacheDir().toString();
            // Chromium packs Vietnamese locale resources in locales/vi.pak (not vi-VN.pak).
            builder.getCefSettings().locale = "vi";
            builder.addJcefArgs("--accept-lang=" + config.acceptLanguage());
            builder.addJcefArgs("--lang=vi");
            builder.addJcefArgs("--default-encoding=UTF-8");
            builder.setProgressHandler((state, percent) -> {
                String suffix = percent >= 0 ? String.format(" %.0f%%", percent) : "";
                loading.updateStatus("JCEF: " + state + suffix, percent);
            });
            builder.setAppHandler(new MavenCefAppHandlerAdapter() {
                @Override
                public void stateHasChanged(CefApp.CefAppState state) {
                    if (state == CefApp.CefAppState.TERMINATED) {
                        System.exit(0);
                    }
                }
            });
            if (args.length > 0) {
                builder.addJcefArgs(args);
            }
            return new AppContext(builder.build(), config);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Ensures port 5001 always responds for NPT Browser's own IIS Portal and HTTP Tester
     * even if an external Node.js process was not started yet. If port 5001 is already bound,
     * silently leaves the existing server untouched.
     */
    public static HttpServer startFallbackLocalApiIfPortFree(int port) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "npt-embedded-api");
                t.setDaemon(true);
                return t;
            }));
            server.createContext("/", NptBrowserApp::handleApiExchange);
            server.start();
            return server;
        } catch (IOException ignored) {
            // Port is already in use by external Node.js API server.
            return null;
        }
    }

    private static void handleApiExchange(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Accept, Authorization");
        String method = ex.getRequestMethod().toUpperCase();
        if ("OPTIONS".equals(method)) {
            ex.sendResponseHeaders(204, -1);
            ex.close();
            return;
        }
        String path = ex.getRequestURI().getPath();
        if ("/api/time".equals(path)) {
            if (!"GET".equals(method)) {
                ex.getResponseHeaders().set("Allow", "GET");
                writeJson(ex, 405, "{\"error\":\"Method Not Allowed\"}");
                return;
            }
            String now = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            writeJson(ex, 200, "{\"time\":\"" + now + "\",\"iso\":\"" + Instant.now() + "\"}");
            return;
        }
        if ("/api/students".equals(path)) {
            if (!"GET".equals(method)) {
                ex.getResponseHeaders().set("Allow", "GET");
                writeJson(ex, 405, "{\"error\":\"Method Not Allowed\"}");
                return;
            }
            writeJson(ex, 200, "[{\"id\":1,\"name\":\"Nguyễn Văn A\"},{\"id\":2,\"name\":\"Trần Văn B\"}]");
            return;
        }
        if ("/api/message".equals(path)) {
            if (!"POST".equals(method)) {
                ex.getResponseHeaders().set("Allow", "POST");
                writeJson(ex, 405, "{\"error\":\"Method Not Allowed\"}");
                return;
            }
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!raw.startsWith("{") || !raw.endsWith("}")) {
                writeJson(ex, 400, "{\"error\":\"Invalid JSON body\"}");
                return;
            }
            Matcher m = JSON_MESSAGE_FIELD.matcher(raw);
            if (!m.find()) {
                writeJson(ex, 400, "{\"error\":\"message must be a non-empty string\"}");
                return;
            }
            String msg = m.group(1).replace("\\\"", "\"").trim();
            if (msg.isEmpty()) {
                writeJson(ex, 400, "{\"error\":\"message must be a non-empty string\"}");
                return;
            }
            String safeMsg = msg.replace("\\", "\\\\").replace("\"", "\\\"");
            writeJson(ex, 200, "{\"message\":\"" + safeMsg + "\",\"length\":" + msg.length() + ",\"receivedAt\":\"" + Instant.now() + "\"}");
            return;
        }
        writeJson(ex, 404, "{\"error\":\"Not Found\",\"path\":\"" + path + "\"}");
    }

    private static void writeJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private static void setSystemLookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
    }

    private record AppContext(CefApp cefApp, AppConfig config) {
    }

    private static final class LoadingWindow extends JFrame {
        private final JLabel status = new JLabel("Đang khởi tạo Chromium...", SwingConstants.CENTER);
        private final JProgressBar progress = new JProgressBar(0, 100);

        private LoadingWindow() {
            super("NPT Browser - Khởi động");
            setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            JPanel content = new JPanel(new BorderLayout(8, 13)) {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D g = (Graphics2D) graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setPaint(new GradientPaint(0, 0, new Color(18, 22, 55),
                            getWidth(), getHeight(), new Color(20, 55, 91)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.dispose();
                    super.paintComponent(graphics);
                }
            };
            content.setOpaque(false);
            content.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

            JLabel title = new JLabel("NPT Browser", SwingConstants.CENTER);
            title.setForeground(Color.WHITE);
            title.setFont(UiFonts.ui(Font.BOLD, 27));
            JLabel subtitle = new JLabel("BROWSER STUDIO  -  CHROMIUM ENGINE", SwingConstants.CENTER);
            subtitle.setForeground(new Color(156, 220, 238));
            subtitle.setFont(UiFonts.ui(Font.BOLD, 10));
            JPanel heading = new JPanel(new BorderLayout(0, 3));
            heading.setOpaque(false);
            heading.add(title, BorderLayout.CENTER);
            heading.add(subtitle, BorderLayout.SOUTH);
            content.add(heading, BorderLayout.NORTH);

            status.setForeground(new Color(220, 231, 249));
            status.setFont(UiFonts.ui(Font.PLAIN, 12));
            content.add(status, BorderLayout.CENTER);
            progress.setIndeterminate(true);
            progress.setBorderPainted(false);
            progress.setForeground(new Color(43, 218, 231));
            progress.setBackground(new Color(46, 59, 91));
            content.add(progress, BorderLayout.SOUTH);
            setContentPane(content);
            setPreferredSize(new Dimension(500, 205));
            pack();
            setResizable(false);
            setLocationRelativeTo(null);
        }

        private void updateStatus(String text, float percent) {
            SwingUtilities.invokeLater(() -> {
                status.setText(text);
                progress.setIndeterminate(percent < 0);
                if (percent >= 0) progress.setValue(Math.round(percent));
            });
        }
    }
}
