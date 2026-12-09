package vn.edu.nptbrowser.ftp;

import javax.swing.*;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.nio.file.Path;

/**
 * Cửa sổ điều khiển FTP Server — cho phép nhập Port, chọn thư mục,
 * bấm Start để mở port và Stop để đóng port.
 * <p>
 * Khi server đang chạy: client FTP kết nối bình thường.
 * Khi server đã dừng: client FTP nhận lỗi "Connection refused".
 */
public final class FtpServerPanel extends JDialog {
    private static final Color BG = new Color(7, 13, 32);
    private static final Color PANEL = new Color(12, 21, 50);
    private static final Color FIELD = new Color(16, 28, 64);
    private static final Color TEXT = new Color(240, 245, 255);
    private static final Color MUTED = new Color(172, 190, 228);
    private static final Color BORDER = new Color(68, 96, 185);
    private static final Color GREEN = new Color(34, 180, 85);
    private static final Color RED = new Color(200, 55, 55);
    private static final Color ORANGE = new Color(220, 140, 30);

    private final JTextField portField = new JTextField("2121");
    private final JTextField dirField = new JTextField(getDefaultDir());
    private final JTextArea logArea = new JTextArea();
    private final JButton startBtn;
    private final JButton stopBtn;
    private final JLabel statusDot = new JLabel("\u25CF");
    private final JLabel statusLabel = new JLabel("Tr\u1ea1ng th\u00e1i: C\u1ed5ng \u0111ang \u0111\u00f3ng \u2014 Client s\u1ebd b\u00e1o l\u1ed7i k\u1ebft n\u1ed1i");

    private SimpleFtpServer server;
    private Thread serverThread;

    public FtpServerPanel(Window owner) {
        super(owner, "FTP Server - \u0110i\u1ec1u khi\u1ec3n M\u1edf/\u0110\u00f3ng Port", Dialog.ModalityType.MODELESS);
        setMinimumSize(new Dimension(700, 480));
        setSize(780, 540);
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBackground(BG);
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // ---- Title ----
        JLabel title = new JLabel("NPT FTP Server");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        title.setForeground(TEXT);

        // ---- Config row ----
        JPanel config = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        config.setOpaque(false);

        config.add(label("C\u1ed5ng (Port):"));
        portField.setPreferredSize(new Dimension(70, 30));
        styleField(portField);
        // Ch\u1ec9 cho ph\u00e9p nh\u1eadp s\u1ed1
        ((AbstractDocument) portField.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override public void insertString(FilterBypass fb, int offset, String str, AttributeSet attr) throws BadLocationException {
                if (str.matches("\\d*")) super.insertString(fb, offset, str, attr);
            }
            @Override public void replace(FilterBypass fb, int offset, int length, String str, AttributeSet attr) throws BadLocationException {
                if (str.matches("\\d*")) super.replace(fb, offset, length, str, attr);
            }
        });
        config.add(portField);

        config.add(label("Th\u01b0 m\u1ee5c:"));
        dirField.setPreferredSize(new Dimension(260, 30));
        styleField(dirField);
        config.add(dirField);

        JButton browse = styledButton("...", new Color(60, 80, 140));
        browse.setPreferredSize(new Dimension(40, 30));
        browse.addActionListener(e -> chooseDir());
        config.add(browse);

        startBtn = styledButton("\u25B6 M\u1edf Port (Start)", GREEN);
        stopBtn  = styledButton("\u25A0 \u0110\u00f3ng Port (Stop)", RED);
        stopBtn.setEnabled(false);

        startBtn.addActionListener(e -> startServer());
        stopBtn.addActionListener(e -> stopServer());

        config.add(startBtn);
        config.add(stopBtn);

        // ---- Status ----
        JPanel statusBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        statusBar.setOpaque(false);
        statusDot.setFont(new Font("Segoe UI", Font.PLAIN, 16));
        statusDot.setForeground(RED);
        statusBar.add(statusDot);
        statusLabel.setForeground(MUTED);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusBar.add(statusLabel);

        JPanel topPanel = new JPanel(new BorderLayout(4, 4));
        topPanel.setOpaque(false);
        topPanel.add(title, BorderLayout.NORTH);
        topPanel.add(config, BorderLayout.CENTER);
        topPanel.add(statusBar, BorderLayout.SOUTH);
        root.add(topPanel, BorderLayout.NORTH);

        // ---- Log area ----
        logArea.setEditable(false);
        logArea.setBackground(FIELD);
        logArea.setForeground(TEXT);
        logArea.setCaretColor(TEXT);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(BORDER), " Nh\u1eadt k\u00fd ho\u1ea1t \u0111\u1ed9ng ",
                javax.swing.border.TitledBorder.LEFT, javax.swing.border.TitledBorder.TOP,
                new Font("Segoe UI", Font.PLAIN, 11), MUTED));
        scroll.getViewport().setBackground(FIELD);
        root.add(scroll, BorderLayout.CENTER);

        // ---- Bottom ----
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        bottom.setOpaque(false);
        JButton clear = styledButton("X\u00f3a log", new Color(80, 80, 100));
        clear.addActionListener(e -> logArea.setText(""));
        JButton close = styledButton("\u0110\u00f3ng", new Color(150, 45, 75));
        close.addActionListener(e -> { stopServer(); dispose(); });
        bottom.add(clear);
        bottom.add(close);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
        appendLog("S\u1eb5n s\u00e0ng. Nh\u1eadp c\u1ed5ng (m\u1eb7c \u0111\u1ecbnh 2121) r\u1ed3i nh\u1ea5n [M\u1edf Port] \u0111\u1ec3 kh\u1edfi \u0111\u1ed9ng FTP Server.");
        appendLog("Khi server \u0111ang ch\u1ea1y \u2192 client FTP k\u1ebft n\u1ed1i \u0111\u01b0\u1ee3c.");
        appendLog("Khi server d\u1eebng \u2192 client FTP s\u1ebd b\u00e1o l\u1ed7i \"Connection refused\".\n");

        // D\u1eebng server khi \u0111\u00f3ng c\u1eeda s\u1ed5
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { stopServer(); }
        });
    }

    // ---- Start / Stop ----

    private void startServer() {
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "C\u1ed5ng ph\u1ea3i l\u00e0 s\u1ed1 t\u1eeb 1 \u0111\u1ebfn 65535.", "L\u1ed7i", JOptionPane.ERROR_MESSAGE);
            return;
        }

        // Ki\u1ec3m tra port c\u00f3 \u0111ang tr\u1ed1ng kh\u00f4ng tr\u01b0\u1edbc khi kh\u1edfi \u0111\u1ed9ng
        if (!SimpleFtpServer.isPortAvailable(port)) {
            appendLog("L\u1ed6I: C\u1ed5ng " + port + " \u0111ang b\u1ecb chi\u1ebfm b\u1edfi ch\u01b0\u01a1ng tr\u00ecnh kh\u00e1c!");
            appendLog("H\u00e3y ch\u1ecdn c\u1ed5ng kh\u00e1c ho\u1eb7c \u0111\u00f3ng ch\u01b0\u01a1ng tr\u00ecnh \u0111ang d\u00f9ng c\u1ed5ng " + port + ".\n");
            JOptionPane.showMessageDialog(this,
                    "C\u1ed5ng " + port + " \u0111ang b\u1ecb chi\u1ebfm b\u1edfi ch\u01b0\u01a1ng tr\u00ecnh kh\u00e1c.\n"
                    + "H\u00e3y ch\u1ecdn c\u1ed5ng kh\u00e1c (v\u00ed d\u1ee5: 2122, 3000, 8021...)",
                    "C\u1ed5ng \u0111ang b\u1eadn", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String dir = dirField.getText().trim();
        if (dir.isEmpty()) dir = getDefaultDir();
        Path ftpDir = Path.of(dir);

        // V\u00f4 hi\u1ec7u h\u00f3a n\u00fat Start ngay \u0111\u1ec3 tr\u00e1nh nh\u1ea5n 2 l\u1ea7n
        startBtn.setEnabled(false);
        portField.setEnabled(false);
        dirField.setEnabled(false);
        appendLog("\u0110ang kh\u1edfi \u0111\u1ed9ng FTP Server tr\u00ean c\u1ed5ng " + port + "...");

        final int finalPort = port;
        server = new SimpleFtpServer(port, ftpDir, msg -> SwingUtilities.invokeLater(() -> appendLog(msg)));

        // Ch\u1ec9 c\u1eadp nh\u1eadt UI "running" khi server \u0111\u00e3 bind th\u00e0nh c\u00f4ng
        server.setOnReady(() -> SwingUtilities.invokeLater(() -> setServerRunning(finalPort)));

        serverThread = new Thread(() -> {
            try {
                server.start();
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    appendLog("L\u1ed6I: " + e.getMessage());
                    setServerStopped();
                });
            }
        }, "ftp-server-main");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private void stopServer() {
        if (server != null && server.isRunning()) {
            server.stop();
        }
        server = null;
        if (serverThread != null) {
            serverThread.interrupt();
            serverThread = null;
        }
        setServerStopped();
    }

    private void setServerRunning(int port) {
        stopBtn.setEnabled(true);
        statusDot.setForeground(GREEN);
        statusLabel.setText("Tr\u1ea1ng th\u00e1i: C\u1ed5ng " + port + " \u0111ang M\u1ede \u2014 Client k\u1ebft n\u1ed1i \u0111\u01b0\u1ee3c");
        statusLabel.setForeground(GREEN);
        appendLog("\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550");
        appendLog("FTP Server \u0110ANG CH\u1ea0Y tr\u00ean c\u1ed5ng " + port);
        appendLog("Passive FTP Data Port: TCP " + SimpleFtpServer.PASV_PORT_MIN + "-" + SimpleFtpServer.PASV_PORT_MAX + " (mở dải này trên Firewall nếu Client ở máy khác). ");
        appendLog("Client c\u00f3 th\u1ec3 k\u1ebft n\u1ed1i: ftp://localhost:" + port + "/");
        appendLog("\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550");
    }

    private void setServerStopped() {
        startBtn.setEnabled(true);
        stopBtn.setEnabled(false);
        portField.setEnabled(true);
        dirField.setEnabled(true);
        statusDot.setForeground(RED);
        statusLabel.setText("Tr\u1ea1ng th\u00e1i: C\u1ed5ng \u0111ang \u0110\u00d3NG \u2014 Client s\u1ebd b\u00e1o l\u1ed7i k\u1ebft n\u1ed1i");
        statusLabel.setForeground(RED);
        appendLog("\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550");
        appendLog("FTP Server \u0110\u00c3 D\u1eecNG \u2014 C\u1ed5ng \u0111\u00e3 \u0111\u00f3ng.");
        appendLog("Client k\u1ebft n\u1ed1i s\u1ebd nh\u1eadn l\u1ed7i: Connection refused");
        appendLog("\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\n");
    }

    // ---- UI helpers ----

    private void appendLog(String text) {
        logArea.append(text + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void chooseDir() {
        JFileChooser chooser = new JFileChooser(dirField.getText());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            dirField.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }

    private JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(MUTED);
        l.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        return l;
    }

    private void styleField(JTextField field) {
        field.setBackground(FIELD);
        field.setForeground(TEXT);
        field.setCaretColor(new Color(39, 214, 255));
        field.setSelectionColor(new Color(83, 63, 174));
        field.setSelectedTextColor(Color.WHITE);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        field.setFont(new Font("Segoe UI", Font.PLAIN, 12));
    }

    private JButton styledButton(String text, Color bg) {
        JButton btn = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color c = isEnabled() ? bg : bg.darker().darker();
                g2.setColor(getModel().isPressed() ? c.darker() : getModel().isRollover() ? c.brighter() : c);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setForeground(TEXT);
        btn.setFont(new Font("Segoe UI", Font.BOLD, 12));
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
        btn.setContentAreaFilled(false);
        btn.setOpaque(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static String getDefaultDir() {
        return System.getProperty("user.dir") + File.separator + "ftp-data";
    }
}
