package vn.edu.nptbrowser.ftp;

import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/**
 * Dual-pane FTP file manager.
 * Left side is the local Client computer; right side is the remote FTP Server.
 */
public final class FtpClientDialog extends JDialog {
    private static final Color BG = new Color(7, 13, 32);
    private static final Color PANEL = new Color(12, 21, 50);
    private static final Color FIELD = new Color(16, 28, 64);
    private static final Color TEXT = new Color(240, 245, 255);
    private static final Color MUTED = new Color(172, 190, 228);
    private static final Color BORDER = new Color(68, 96, 185);
    private static final Color PRIMARY = new Color(101, 68, 240);
    private static final Color UPLOAD = new Color(18, 145, 185);
    private static final Color DOWNLOAD = new Color(63, 104, 196);
    private static final Color DANGER = new Color(150, 45, 75);
    private static final java.awt.Font UI_FONT = new java.awt.Font("Segoe UI", java.awt.Font.PLAIN, 12);
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("dd/MM/yyyy HH:mm");

    private final JTextField hostField = new JTextField("localhost");
    private final JTextField portField = new JTextField("2121");
    private final JTextField userField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();

    // CLIENT (local computer)
    private final JTextField localPathField = new JTextField(System.getProperty("user.home", "."));
    private final LocalFileTableModel localModel = new LocalFileTableModel();
    private final JTable localTable = createTable(localModel);
    private File currentLocalDirectory = new File(System.getProperty("user.home", "."));

    // SERVER (remote FTP)
    private final JTextField remotePathField = new JTextField("/");
    private final RemoteFileTableModel remoteModel = new RemoteFileTableModel();
    private final JTable remoteTable = createTable(remoteModel);

    private final JLabel status = new JLabel("Client: sẵn sàng  |  Server: chưa kết nối");
    private final JLabel connectionStatus = new JLabel("● Chưa kết nối");
    private final JButton connectButton = new JButton("Kết nối Server");
    private final JButton uploadButton = new JButton("→ Upload");
    private final JButton downloadButton = new JButton("← Download");
    private final JButton refreshRemoteButton = new JButton("Làm mới Server");
    private FTPClient client;
    private boolean busy;

    public FtpClientDialog(Window owner) {
        super(owner, "NPT FTP Manager — Client ⇄ Server", Dialog.ModalityType.MODELESS);
        setMinimumSize(new Dimension(1050, 620));
        setSize(1240, 740);
        setLocationRelativeTo(owner);
        buildUi();
        refreshLocalDirectory();
    }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(14, 14, 12, 14));

        root.add(buildConnectionBar(), BorderLayout.NORTH);
        root.add(buildDualPane(), BorderLayout.CENTER);
        root.add(buildFooter(), BorderLayout.SOUTH);
        setContentPane(root);

        connectButton.addActionListener(e -> connect());
        uploadButton.addActionListener(e -> uploadSelected());
        downloadButton.addActionListener(e -> downloadSelected());
    }

    private JPanel buildConnectionBar() {
        JPanel outer = new JPanel(new BorderLayout(10, 8));
        outer.setOpaque(false);

        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel title = new JLabel("NPT FTP FILE TRANSFER");
        title.setForeground(TEXT);
        title.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 18));
        JLabel subtitle = new JLabel("Quản lý file hai chiều giữa máy Client và FTP Server  •  NPT Server: 2121  |  IIS FTP: 21");
        subtitle.setForeground(MUTED);
        subtitle.setFont(UI_FONT);
        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
        titles.setOpaque(false);
        titles.add(title);
        titles.add(subtitle);
        titleRow.add(titles, BorderLayout.WEST);
        connectionStatus.setForeground(new Color(255, 190, 90));
        connectionStatus.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 12));
        titleRow.add(connectionStatus, BorderLayout.EAST);
        outer.add(titleRow, BorderLayout.NORTH);

        JPanel fields = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 7));
        fields.setBackground(PANEL);
        fields.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(3, 8, 3, 8)));
        addConnectionField(fields, "Host", hostField, 145);
        addConnectionField(fields, "Port", portField, 58);
        addConnectionField(fields, "Tài khoản", userField, 115);
        addConnectionField(fields, "Mật khẩu", passwordField, 115);
        connectButton.setToolTipText("Kết nối đến FTP Server đã nhập");
        styleButton(connectButton, PRIMARY);
        fields.add(connectButton);
        outer.add(fields, BorderLayout.CENTER);
        return outer;
    }

    private void addConnectionField(JPanel parent, String label, JTextField field, int width) {
        JLabel caption = new JLabel(label);
        caption.setForeground(MUTED);
        caption.setFont(UI_FONT);
        parent.add(caption);
        field.setPreferredSize(new Dimension(width, 30));
        styleField(field);
        parent.add(field);
    }

    private JPanel buildDualPane() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;

        c.gridx = 0;
        c.weightx = 0.48;
        c.insets = new Insets(0, 0, 0, 7);
        wrapper.add(buildLocalPanel(), c);

        c.gridx = 1;
        c.weightx = 0;
        c.insets = new Insets(0, 3, 0, 3);
        wrapper.add(buildTransferControls(), c);

        c.gridx = 2;
        c.weightx = 0.52;
        c.insets = new Insets(0, 7, 0, 0);
        wrapper.add(buildRemotePanel(), c);
        return wrapper;
    }

    private JPanel buildLocalPanel() {
        JPanel panel = createFilePanel();
        JPanel heading = buildPaneHeading("CLIENT", "Máy tính của bạn", new Color(61, 160, 230));

        JPanel pathBar = new JPanel(new BorderLayout(5, 0));
        pathBar.setOpaque(false);
        styleField(localPathField);
        localPathField.addActionListener(e -> navigateLocal(localPathField.getText().trim()));
        pathBar.add(localPathField, BorderLayout.CENTER);
        JButton parent = smallButton("↑", new Color(49, 76, 145));
        parent.setToolTipText("Thư mục cha");
        parent.addActionListener(e -> localParent());
        JButton refresh = smallButton("↻", new Color(36, 65, 125));
        refresh.setToolTipText("Làm mới danh sách Client");
        refresh.addActionListener(e -> refreshLocalDirectory());
        JPanel pathActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        pathActions.setOpaque(false);
        pathActions.add(parent);
        pathActions.add(refresh);
        pathBar.add(pathActions, BorderLayout.EAST);

        JPanel top = new JPanel(new BorderLayout(0, 7));
        top.setOpaque(false);
        top.add(heading, BorderLayout.NORTH);
        top.add(pathBar, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(localTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildRemotePanel() {
        JPanel panel = createFilePanel();
        JPanel heading = buildPaneHeading("SERVER", "Thư mục trên FTP Server", new Color(49, 202, 150));

        JPanel pathBar = new JPanel(new BorderLayout(5, 0));
        pathBar.setOpaque(false);
        styleField(remotePathField);
        remotePathField.addActionListener(e -> navigateRemote(remotePathField.getText().trim()));
        pathBar.add(remotePathField, BorderLayout.CENTER);
        JButton parent = smallButton("↑", new Color(49, 76, 145));
        parent.setToolTipText("Thư mục cha trên Server");
        parent.addActionListener(e -> remoteParent());
        refreshRemoteButton.setToolTipText("Làm mới danh sách Server");
        styleButton(refreshRemoteButton, new Color(36, 65, 125));
        JPanel pathActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        pathActions.setOpaque(false);
        pathActions.add(parent);
        pathActions.add(refreshRemoteButton);
        pathBar.add(pathActions, BorderLayout.EAST);
        refreshRemoteButton.addActionListener(e -> refreshRemoteDirectory());

        JPanel top = new JPanel(new BorderLayout(0, 7));
        top.setOpaque(false);
        top.add(heading, BorderLayout.NORTH);
        top.add(pathBar, BorderLayout.SOUTH);
        panel.add(top, BorderLayout.NORTH);
        panel.add(new JScrollPane(remoteTable), BorderLayout.CENTER);
        return panel;
    }

    private JPanel createFilePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 9));
        panel.setBackground(PANEL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(10, 10, 10, 10)));
        return panel;
    }

    private JPanel buildPaneHeading(String tag, String description, Color accent) {
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JLabel name = new JLabel(tag);
        name.setForeground(accent);
        name.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 15));
        JLabel detail = new JLabel(description);
        detail.setForeground(MUTED);
        detail.setFont(UI_FONT);
        JPanel labels = new JPanel(new GridLayout(2, 1, 0, 2));
        labels.setOpaque(false);
        labels.add(name);
        labels.add(detail);
        heading.add(labels, BorderLayout.WEST);
        return heading;
    }

    private JPanel buildTransferControls() {
        JPanel controls = new JPanel();
        controls.setOpaque(false);
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setBorder(new EmptyBorder(0, 1, 0, 1));

        JLabel transfer = new JLabel("TRANSFER");
        transfer.setAlignmentX(Component.CENTER_ALIGNMENT);
        transfer.setForeground(MUTED);
        transfer.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 10));
        controls.add(Box.createVerticalGlue());
        controls.add(transfer);
        controls.add(Box.createVerticalStrut(12));

        uploadButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        uploadButton.setToolTipText("Gửi file đã chọn từ Client sang Server");
        styleButton(uploadButton, UPLOAD);
        uploadButton.setPreferredSize(new Dimension(104, 39));
        uploadButton.setMaximumSize(new Dimension(110, 39));
        controls.add(uploadButton);
        controls.add(Box.createVerticalStrut(9));

        downloadButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        downloadButton.setToolTipText("Tải file đã chọn từ Server về thư mục Client đang mở");
        styleButton(downloadButton, DOWNLOAD);
        downloadButton.setPreferredSize(new Dimension(104, 39));
        downloadButton.setMaximumSize(new Dimension(110, 39));
        controls.add(downloadButton);
        controls.add(Box.createVerticalGlue());
        return controls;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setOpaque(false);
        status.setForeground(MUTED);
        status.setFont(UI_FONT);
        footer.add(status, BorderLayout.CENTER);
        JButton close = new JButton("Đóng");
        styleButton(close, DANGER);
        close.addActionListener(e -> dispose());
        footer.add(close, BorderLayout.EAST);
        return footer;
    }

    private JTable createTable(AbstractTableModel model) {
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setBackground(FIELD);
        table.setForeground(TEXT);
        table.setSelectionBackground(new Color(83, 63, 174));
        table.setSelectionForeground(Color.WHITE);
        table.setGridColor(new Color(40, 58, 105));
        table.setRowHeight(27);
        table.setFont(UI_FONT);
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setBackground(new Color(22, 37, 79));
        table.getTableHeader().setForeground(TEXT);
        table.getTableHeader().setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        table.getTableHeader().setReorderingAllowed(false);
        table.setAutoCreateRowSorter(false);
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && event.getButton() == MouseEvent.BUTTON1) {
                    if (table == localTable) openLocalSelection();
                    else if (table == remoteTable) openRemoteSelection();
                }
            }
        });
        JScrollPane holder = new JScrollPane(table);
        holder.setBorder(BorderFactory.createLineBorder(BORDER));
        holder.getViewport().setBackground(FIELD);
        return table;
    }

    private void connect() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            showError("Bạn chưa nhập địa chỉ FTP Server.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            showError("Port phải nằm trong khoảng 1–65535.");
            return;
        }

        String user = userField.getText().isBlank() ? "anonymous" : userField.getText().trim();
        String password = new String(passwordField.getPassword());
        if (password.isBlank() && "anonymous".equalsIgnoreCase(user)) password = "nptbrowser@example.com";
        final String loginPassword = password;
        setBusy(true, "Đang kết nối tới " + host + ":" + port + "...");

        new SwingWorker<FTPClient, Void>() {
            @Override protected FTPClient doInBackground() throws Exception {
                FTPClient next = new FTPClient();
                next.setConnectTimeout(7000);
                next.setDataTimeout(15000);
                next.setControlEncoding("UTF-8");
                next.connect(host, port);
                if (!next.login(user, loginPassword)) {
                    String reply = next.getReplyString();
                    next.disconnect();
                    throw new IOException("Đăng nhập FTP thất bại. " + reply);
                }
                next.enterLocalPassiveMode();
                next.setFileType(FTP.BINARY_FILE_TYPE);
                next.sendCommand("OPTS", "UTF8 ON");
                if (!next.changeWorkingDirectory("/")) {
                    next.logout();
                    next.disconnect();
                    throw new IOException("Đăng nhập được nhưng không truy cập được thư mục gốc FTP.");
                }
                return next;
            }

            @Override protected void done() {
                try {
                    FTPClient connectedClient = get();
                    disconnectQuietly();
                    client = connectedClient;
                    String pwd = client.printWorkingDirectory();
                    remotePathField.setText(pwd == null ? "/" : pwd);
                    connectionStatus.setText("● Đã kết nối: " + host + ":" + port);
                    connectionStatus.setForeground(new Color(75, 220, 150));
                    setBusy(false, "Đã kết nối FTP Server. Chọn file hai bên để Upload hoặc Download.");
                    refreshRemoteDirectory();
                } catch (Exception ex) {
                    connectionStatus.setText("● Kết nối thất bại");
                    connectionStatus.setForeground(new Color(255, 110, 120));
                    setBusy(false, "Không thể kết nối FTP Server.");
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    // ------------------------------ Local Client ------------------------------

    private void refreshLocalDirectory() {
        File[] entries = currentLocalDirectory == null ? null : currentLocalDirectory.listFiles();
        if (entries == null) {
            status.setText("Không thể đọc thư mục Client: " + currentLocalDirectory);
            return;
        }
        Arrays.sort(entries, Comparator.comparing(File::isFile)
                .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        localModel.setFiles(entries);
        localPathField.setText(currentLocalDirectory.getAbsolutePath());
        status.setText("Client: " + entries.length + " mục trong " + currentLocalDirectory.getAbsolutePath());
    }

    private void navigateLocal(String path) {
        if (path == null || path.isBlank()) return;
        File target = new File(path).getAbsoluteFile();
        if (!target.isDirectory()) {
            showError("Thư mục Client không tồn tại hoặc không thể truy cập:\n" + target);
            localPathField.setText(currentLocalDirectory.getAbsolutePath());
            return;
        }
        currentLocalDirectory = target;
        refreshLocalDirectory();
    }

    private void localParent() {
        File parent = currentLocalDirectory.getParentFile();
        if (parent != null && parent.isDirectory()) {
            currentLocalDirectory = parent;
            refreshLocalDirectory();
        }
    }

    private void openLocalSelection() {
        int row = localTable.getSelectedRow();
        if (row < 0) return;
        File selected = localModel.getFile(row);
        if (selected.isDirectory()) {
            currentLocalDirectory = selected;
            refreshLocalDirectory();
        }
    }

    private List<File> selectedLocalFiles() {
        int[] rows = localTable.getSelectedRows();
        List<File> selected = new ArrayList<>();
        for (int row : rows) selected.add(localModel.getFile(row));
        return selected;
    }

    // ------------------------------ Remote Server -----------------------------

    private boolean isConnected() {
        return client != null && client.isConnected() && client.isAvailable();
    }

    private void refreshRemoteDirectory() {
        if (!isConnected()) {
            status.setText("Server: chưa kết nối. Hãy nhập Host/Port và chọn Kết nối Server.");
            return;
        }
        setBusy(true, "Đang đọc danh sách file trên Server...");
        new SwingWorker<FTPFile[], Void>() {
            @Override protected FTPFile[] doInBackground() throws IOException {
                return client.listFiles();
            }
            @Override protected void done() {
                try {
                    FTPFile[] entries = get();
                    remoteModel.setFiles(entries);
                    String pwd = client.printWorkingDirectory();
                    remotePathField.setText(pwd == null ? "/" : pwd);
                    setBusy(false, "Server: " + entries.length + " mục tại " + remotePathField.getText());
                } catch (Exception ex) {
                    setBusy(false, "Không đọc được thư mục trên Server.");
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    private void navigateRemote(String path) {
        if (!isConnected()) {
            showError("Hãy kết nối FTP Server trước.");
            return;
        }
        if (path == null || path.isBlank()) return;
        setBusy(true, "Đang mở thư mục Server " + path + "...");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws IOException {
                if (!client.changeWorkingDirectory(path)) throw new IOException("Không thể mở thư mục Server: " + path);
                return client.printWorkingDirectory();
            }
            @Override protected void done() {
                try {
                    remotePathField.setText(get());
                    setBusy(false, "Đã chuyển thư mục Server.");
                    refreshRemoteDirectory();
                } catch (Exception ex) {
                    setBusy(false, "Không mở được thư mục Server.");
                    remotePathField.setText(safeRemotePwd());
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    private void remoteParent() {
        if (!isConnected()) return;
        setBusy(true, "Đang mở thư mục cha trên Server...");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws IOException {
                if (!client.changeToParentDirectory()) throw new IOException("Bạn đang ở thư mục gốc Server.");
                return client.printWorkingDirectory();
            }
            @Override protected void done() {
                try {
                    remotePathField.setText(get());
                    setBusy(false, "Đã chuyển lên thư mục cha.");
                    refreshRemoteDirectory();
                } catch (Exception ex) {
                    setBusy(false, rootMessage(ex));
                }
            }
        }.execute();
    }

    private void openRemoteSelection() {
        int row = remoteTable.getSelectedRow();
        if (row < 0) return;
        FTPFile selected = remoteModel.getFile(row);
        if (selected.isDirectory()) navigateRemote(selected.getName());
    }

    private List<FTPFile> selectedRemoteFiles() {
        int[] rows = remoteTable.getSelectedRows();
        List<FTPFile> selected = new ArrayList<>();
        for (int row : rows) selected.add(remoteModel.getFile(row));
        return selected;
    }

    // -------------------------------- Transfers -------------------------------

    private void uploadSelected() {
        if (!isConnected()) {
            showError("Chưa kết nối FTP Server.");
            return;
        }
        List<File> files = selectedLocalFiles();
        if (files.isEmpty()) {
            showError("Hãy chọn ít nhất một file ở khung CLIENT bên trái.");
            return;
        }
        for (File file : files) {
            if (!file.isFile()) {
                showError("Chỉ Upload file, không Upload trực tiếp thư mục.\nBỏ chọn thư mục: " + file.getName());
                return;
            }
        }
        final List<File> transferFiles = new ArrayList<>(files);
        setBusy(true, "Đang Upload " + transferFiles.size() + " file lên Server...");
        new SwingWorker<Integer, String>() {
            @Override protected Integer doInBackground() throws Exception {
                int completed = 0;
                for (File file : transferFiles) {
                    publish("Đang Upload: " + file.getName());
                    try (FileInputStream input = new FileInputStream(file)) {
                        if (!client.storeFile(file.getName(), input)) {
                            throw new IOException("Server từ chối Upload " + file.getName() + ": " + client.getReplyString());
                        }
                    }
                    completed++;
                }
                return completed;
            }
            @Override protected void process(List<String> messages) {
                if (!messages.isEmpty()) status.setText(messages.get(messages.size() - 1));
            }
            @Override protected void done() {
                try {
                    int count = get();
                    setBusy(false, "Upload thành công " + count + " file lên Server.");
                    refreshRemoteDirectory();
                } catch (Exception ex) {
                    setBusy(false, "Upload chưa hoàn tất.");
                    showError(rootMessage(ex));
                    refreshRemoteDirectory();
                }
            }
        }.execute();
    }

    private void downloadSelected() {
        if (!isConnected()) {
            showError("Chưa kết nối FTP Server.");
            return;
        }
        List<FTPFile> files = selectedRemoteFiles();
        if (files.isEmpty()) {
            showError("Hãy chọn ít nhất một file ở khung SERVER bên phải.");
            return;
        }
        for (FTPFile file : files) {
            if (!file.isFile()) {
                showError("Chỉ Download file, không Download trực tiếp thư mục.\nBỏ chọn thư mục: " + file.getName());
                return;
            }
        }
        boolean hasExistingFile = files.stream()
                .anyMatch(file -> new File(currentLocalDirectory, file.getName()).exists());
        if (hasExistingFile) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "Có ít nhất một file đã tồn tại trong thư mục Client. Bạn muốn ghi đè các file trùng tên?",
                    "Xác nhận ghi đè", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) return;
        }
        final List<FTPFile> transferFiles = new ArrayList<>(files);
        final File targetDirectory = currentLocalDirectory;
        setBusy(true, "Đang Download " + transferFiles.size() + " file về Client...");
        new SwingWorker<Integer, String>() {
            @Override protected Integer doInBackground() throws Exception {
                int completed = 0;
                for (FTPFile remote : transferFiles) {
                    File target = new File(targetDirectory, remote.getName());
                    publish("Đang Download: " + remote.getName());
                    try (FileOutputStream output = new FileOutputStream(target)) {
                        if (!client.retrieveFile(remote.getName(), output)) {
                            throw new IOException("Server không gửi được " + remote.getName() + ": " + client.getReplyString());
                        }
                    }
                    completed++;
                }
                return completed;
            }
            @Override protected void process(List<String> messages) {
                if (!messages.isEmpty()) status.setText(messages.get(messages.size() - 1));
            }
            @Override protected void done() {
                try {
                    int count = get();
                    refreshLocalDirectory();
                    setBusy(false, "Download thành công " + count + " file về Client.");
                } catch (Exception ex) {
                    refreshLocalDirectory();
                    setBusy(false, "Download chưa hoàn tất.");
                    showError(rootMessage(ex));
                }
            }
        }.execute();
    }

    // -------------------------------- Helpers ---------------------------------

    private void setBusy(boolean value, String message) {
        busy = value;
        status.setText(message);
        connectButton.setEnabled(!value);
        uploadButton.setEnabled(!value && isConnected());
        downloadButton.setEnabled(!value && isConnected());
        refreshRemoteButton.setEnabled(!value && isConnected());
    }

    private String safeRemotePwd() {
        try { return client == null ? "/" : client.printWorkingDirectory(); }
        catch (IOException ignored) { return "/"; }
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) current = current.getCause();
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.toString() : message;
    }

    private void styleField(JTextField field) {
        field.setBackground(FIELD);
        field.setForeground(TEXT);
        field.setCaretColor(new Color(39, 214, 255));
        field.setSelectionColor(new Color(83, 63, 174));
        field.setSelectedTextColor(Color.WHITE);
        field.setFont(UI_FONT);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER), new EmptyBorder(5, 8, 5, 8)));
    }

    private JButton smallButton(String text, Color background) {
        JButton button = new JButton(text);
        styleButton(button, background);
        button.setPreferredSize(new Dimension(35, 30));
        return button;
    }

    private void styleButton(JButton button, Color background) {
        button.setBackground(background);
        button.setForeground(TEXT);
        button.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 11));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(brighter(background)), new EmptyBorder(7, 10, 7, 10)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setOpaque(true);
    }

    private Color brighter(Color color) {
        return new Color(Math.min(255, color.getRed() + 30),
                Math.min(255, color.getGreen() + 30), Math.min(255, color.getBlue() + 30));
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message == null ? "Lỗi FTP không xác định." : message,
                "NPT FTP Manager", JOptionPane.ERROR_MESSAGE);
    }

    private void disconnectQuietly() {
        try {
            if (client != null && client.isConnected()) {
                client.logout();
                client.disconnect();
            }
        } catch (IOException ignored) { }
        client = null;
    }

    @Override public void dispose() {
        disconnectQuietly();
        super.dispose();
    }

    // ------------------------------- Table models -----------------------------

    private static final class LocalFileTableModel extends AbstractTableModel {
        private final String[] columns = {"Tên", "Loại", "Kích thước", "Ngày sửa"};
        private List<File> files = new ArrayList<>();

        void setFiles(File[] entries) {
            files = new ArrayList<>(Arrays.asList(entries));
            fireTableDataChanged();
        }
        File getFile(int row) { return files.get(row); }
        @Override public int getRowCount() { return files.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) {
            File file = files.get(row);
            return switch (column) {
                case 0 -> file.getName().isEmpty() ? file.getAbsolutePath() : file.getName();
                case 1 -> file.isDirectory() ? "Thư mục" : "Tệp tin";
                case 2 -> file.isDirectory() ? "—" : humanSize(file.length());
                case 3 -> DATE_FORMAT.format(new Date(file.lastModified()));
                default -> "";
            };
        }
    }

    private static final class RemoteFileTableModel extends AbstractTableModel {
        private final String[] columns = {"Tên", "Loại", "Kích thước", "Ngày sửa"};
        private List<FTPFile> files = new ArrayList<>();

        void setFiles(FTPFile[] entries) {
            files = new ArrayList<>();
            for (FTPFile file : entries) if (!".".equals(file.getName()) && !"..".equals(file.getName())) files.add(file);
            files.sort(Comparator.comparing((FTPFile f) -> !f.isDirectory())
                    .thenComparing(FTPFile::getName, String.CASE_INSENSITIVE_ORDER));
            fireTableDataChanged();
        }
        FTPFile getFile(int row) { return files.get(row); }
        @Override public int getRowCount() { return files.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }
        @Override public Object getValueAt(int row, int column) {
            FTPFile file = files.get(row);
            return switch (column) {
                case 0 -> file.getName();
                case 1 -> file.isDirectory() ? "Thư mục" : "Tệp tin";
                case 2 -> file.isDirectory() ? "—" : humanSize(file.getSize());
                case 3 -> file.getTimestamp() == null ? "—" : DATE_FORMAT.format(file.getTimestamp().getTime());
                default -> "";
            };
        }
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
