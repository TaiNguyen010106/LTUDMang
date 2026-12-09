package vn.edu.nptbrowser.http;

import vn.edu.nptbrowser.config.AppConfig;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;

public final class HttpTesterPanel extends JPanel {
    private static final Color BG_DARK = new Color(7, 13, 32);
    private static final Color PANEL_DARK = new Color(12, 21, 50);
    private static final Color FIELD_BG = new Color(16, 28, 64);
    private static final Color BORDER_COLOR = new Color(68, 96, 185);
    private static final Color TEXT_LIGHT = new Color(240, 245, 255);
    private static final Color MUTED_TEXT = new Color(172, 190, 228);
    private static final Color SUCCESS = new Color(72, 235, 168);
    private static final Color ERROR = new Color(255, 112, 138);

    private final AppConfig config;
    private final JComboBox<String> methodBox = new JComboBox<>(new String[]{"GET", "POST", "PUT", "PATCH", "DELETE"});
    private final JTextField urlField = new JTextField();
    private final JTextArea requestHeaders = textArea();
    private final JTextArea requestBody = textArea();
    private final JTextArea responseHeaders = textArea();
    private final JTextArea responseBody = textArea();
    private final JLabel statusLabel = new JLabel("Chưa gửi request");
    private final JLabel timeLabel = new JLabel("-");
    private final JButton sendButton = new JButton("Gửi request");
    private final HttpClientService service;

    public HttpTesterPanel(AppConfig config) {
        super(new BorderLayout(10, 10));
        this.config = config;
        this.service = new HttpClientService(Duration.ofSeconds(config.timeoutSeconds()));
        setBackground(BG_DARK);
        setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        buildUi();
    }

    private void buildUi() {
        JPanel topContainer = new JPanel(new BorderLayout(0, 8));
        topContainer.setOpaque(false);

        JPanel requestLine = new JPanel(new BorderLayout(8, 0));
        requestLine.setOpaque(false);
        methodBox.setPrototypeDisplayValue("DELETE");
        methodBox.setFont(new Font("Segoe UI", Font.BOLD, 13));
        requestLine.add(methodBox, BorderLayout.WEST);

        urlField.setText(config.apiBaseUrl() + "/api/time");
        urlField.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        urlField.setBackground(FIELD_BG);
        urlField.setForeground(TEXT_LIGHT);
        urlField.setCaretColor(new Color(39, 214, 255));
        urlField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        urlField.addActionListener(event -> sendRequest());
        requestLine.add(urlField, BorderLayout.CENTER);

        stylePrimaryButton(sendButton);
        sendButton.addActionListener(event -> sendRequest());
        requestLine.add(sendButton, BorderLayout.EAST);
        topContainer.add(requestLine, BorderLayout.NORTH);

        JPanel presets = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        presets.setOpaque(false);
        JLabel presetTitle = new JLabel("Mẫu kiểm thử nhanh:");
        presetTitle.setForeground(MUTED_TEXT);
        presetTitle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        presets.add(presetTitle);
        presets.add(presetButton("GET /api/time", "GET", "/api/time", ""));
        presets.add(presetButton("POST /api/message", "POST", "/api/message", "{\"message\":\"Xin chào NPT Browser\"}"));
        presets.add(presetButton("GET /api/students", "GET", "/api/students", ""));
        presets.add(presetButton("GET /abc (404)", "GET", "/abc", ""));
        presets.add(presetButton("POST /api/time (405)", "POST", "/api/time", "{}"));
        topContainer.add(presets, BorderLayout.SOUTH);

        add(topContainer, BorderLayout.NORTH);

        requestHeaders.setText("Accept: application/json\nContent-Type: application/json; charset=utf-8");
        responseHeaders.setEditable(false);
        responseBody.setEditable(false);

        JTabbedPane requestTabs = new JTabbedPane();
        requestTabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        requestTabs.addTab("Header yêu cầu", wrapScroll(requestHeaders));
        requestTabs.addTab("Nội dung yêu cầu (Body)", wrapScroll(requestBody));

        JTabbedPane responseTabs = new JTabbedPane();
        responseTabs.setFont(new Font("Segoe UI", Font.BOLD, 12));
        responseTabs.addTab("Nội dung phản hồi (Body)", wrapScroll(responseBody));
        responseTabs.addTab("Header phản hồi", wrapScroll(responseHeaders));

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, requestTabs, responseTabs);
        split.setOpaque(false);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setResizeWeight(0.42);
        split.setDividerLocation(250);
        add(split, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JPanel metrics = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        metrics.setOpaque(false);
        JLabel stateTitle = new JLabel("Trạng thái:");
        stateTitle.setForeground(MUTED_TEXT);
        stateTitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(TEXT_LIGHT);
        statusLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        JLabel timeTitle = new JLabel("Thời gian:");
        timeTitle.setForeground(MUTED_TEXT);
        timeTitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        timeLabel.setForeground(TEXT_LIGHT);
        timeLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        metrics.add(stateTitle);
        metrics.add(statusLabel);
        metrics.add(timeTitle);
        metrics.add(timeLabel);
        footer.add(metrics, BorderLayout.WEST);

        JButton clearButton = new JButton("Xóa kết quả");
        styleSecondaryButton(clearButton);
        clearButton.addActionListener(event -> clearResult());
        footer.add(clearButton, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private JButton presetButton(String label, String method, String path, String body) {
        JButton button = new JButton(label);
        styleSecondaryButton(button);
        button.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        button.addActionListener(e -> {
            methodBox.setSelectedItem(method);
            urlField.setText(config.apiBaseUrl() + path);
            requestBody.setText(body);
        });
        return button;
    }

    private static JScrollPane wrapScroll(JTextArea area) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_COLOR, 1));
        scroll.getViewport().setBackground(PANEL_DARK);
        return scroll;
    }

    private static void stylePrimaryButton(JButton button) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setBackground(new Color(102, 68, 240));
        button.setForeground(Color.WHITE);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
    }

    private static void styleSecondaryButton(JButton button) {
        button.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        button.setBackground(new Color(22, 36, 78));
        button.setForeground(TEXT_LIGHT);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(74, 102, 185), 1),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
    }

    private void sendRequest() {
        try {
            String method = (String) methodBox.getSelectedItem();
            URI uri = HttpClientService.parseHttpUri(urlField.getText());
            urlField.setText(uri.toASCIIString());
            Map<String, List<String>> headers = HttpClientService.parseHeaders(requestHeaders.getText());
            HttpRequestData request = new HttpRequestData(
                    method,
                    uri,
                    headers,
                    requestBody.getText(),
                    Duration.ofSeconds(config.timeoutSeconds()));

            sendButton.setEnabled(false);
            statusLabel.setForeground(MUTED_TEXT);
            statusLabel.setText("Đang gửi " + method + "...");
            timeLabel.setText("-");
            responseHeaders.setText("");
            responseBody.setText("");

            service.send(request).whenComplete((response, error) -> SwingUtilities.invokeLater(() -> {
                sendButton.setEnabled(true);
                if (error != null) {
                    showError(error);
                } else {
                    showResponse(response);
                }
            }));
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Request không hợp lệ", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void showResponse(HttpResponseData response) {
        statusLabel.setText(response.statusCode() + " " + reasonPhrase(response.statusCode()));
        statusLabel.setForeground(response.statusCode() >= 200 && response.statusCode() < 400 ? SUCCESS : ERROR);
        timeLabel.setText(response.elapsed().toMillis() + " ms");

        StringBuilder headersText = new StringBuilder();
        response.headers().forEach((name, values) ->
                values.forEach(value -> headersText.append(name).append(": ").append(value).append('\n')));
        responseHeaders.setText(headersText.toString());
        responseHeaders.setCaretPosition(0);
        responseBody.setText(response.body());
        responseBody.setCaretPosition(0);
    }

    private void showError(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        statusLabel.setText("Lỗi kết nối");
        statusLabel.setForeground(ERROR);
        responseBody.setText(cause.getClass().getSimpleName() + ": " + cause.getMessage());
    }

    private void clearResult() {
        responseHeaders.setText("");
        responseBody.setText("");
        statusLabel.setText("Chưa gửi request");
        statusLabel.setForeground(TEXT_LIGHT);
        timeLabel.setText("-");
    }

    public void refreshApiBaseUrl() {
        urlField.setText(config.apiBaseUrl() + "/api/time");
    }

    private static JTextArea textArea() {
        JTextArea area = new JTextArea();
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setBackground(PANEL_DARK);
        area.setForeground(TEXT_LIGHT);
        area.setCaretColor(new Color(39, 214, 255));
        area.setLineWrap(false);
        area.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        return area;
    }

    private static String reasonPhrase(int status) {
        return switch (status) {
            case 200 -> "OK";
            case 201 -> "Created";
            case 204 -> "No Content";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 500 -> "Internal Server Error";
            case 502 -> "Bad Gateway";
            case 503 -> "Service Unavailable";
            default -> "";
        };
    }
}
