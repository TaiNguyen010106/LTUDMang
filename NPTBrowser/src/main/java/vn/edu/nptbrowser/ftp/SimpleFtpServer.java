package vn.edu.nptbrowser.ftp;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * FTP Server đơn giản chạy trên cổng tùy chọn (mặc định 2121).
 * <p>
 * Khi chạy → cổng mở → client FTP kết nối được.
 * Khi tắt  → cổng đóng → client FTP báo lỗi "Connection refused".
 * <p>
 * Hỗ trợ: USER, PASS, SYST, FEAT, TYPE, PWD, CWD, CDUP, LIST, NLST,
 *          PASV, RETR (tải xuống), STOR (tải lên), DELE, MKD, RMD,
 *          SIZE, NOOP, QUIT.
 * <p>
 * Dùng cho bài lab Lập trình mạng. Không dùng cho production.
 */
public final class SimpleFtpServer {

    /** Passive data ports must be predictable so the Windows Firewall can allow LAN transfers. */
    public static final int PASV_PORT_MIN = 50000;
    public static final int PASV_PORT_MAX = 50100;

    private final int port;
    private final Path rootDir;
    private ServerSocket serverSocket;
    private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ftp-worker");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean running;

    // Callback cho giao diện ghi log
    private final java.util.function.Consumer<String> logger;
    // Callback khi server bind thành công (port đã mở)
    private Runnable onReady;

    public SimpleFtpServer(int port, Path rootDir, java.util.function.Consumer<String> logger) {
        this.port = port;
        this.rootDir = rootDir.toAbsolutePath().normalize();
        this.logger = logger != null ? logger : System.out::println;
    }

    /** Gán callback được gọi khi server đã bind thành công và sẵn sàng nhận kết nối. */
    public void setOnReady(Runnable onReady) {
        this.onReady = onReady;
    }

    /** Khởi động server — chặn thread hiện tại cho tới khi gọi {@link #stop()}. */
    public void start() throws IOException {
        if (!Files.isDirectory(rootDir)) {
            Files.createDirectories(rootDir);
        }
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress("0.0.0.0", port));
        running = true;
        log("FTP Server đang lắng nghe trên cổng " + port);
        log("Thư mục gốc: " + rootDir);
        log("Đang chờ kết nối từ client...");

        // Báo cho UI biết server đã bind thành công
        if (onReady != null) {
            onReady.run();
        }

        while (running) {
            try {
                Socket client = serverSocket.accept();
                log("Client kết nối: " + client.getRemoteSocketAddress());
                pool.submit(new ClientHandler(client));
            } catch (SocketException e) {
                if (running) log("Lỗi accept: " + e.getMessage());
            }
        }
    }

    /** Dừng server — đóng cổng ngay lập tức. */
    public void stop() {
        running = false;
        try { if (serverSocket != null && !serverSocket.isClosed()) serverSocket.close(); }
        catch (IOException ignored) {}
        pool.shutdownNow();
        log("FTP Server đã dừng. Cổng " + port + " đã đóng.");
    }

    public boolean isRunning() { return running; }
    public int getPort() { return port; }

    private void log(String msg) { logger.accept("[FTP] " + msg); }

    /** Kiểm tra xem cổng có đang trống không. */
    public static boolean isPortAvailable(int port) {
        try (ServerSocket ss = new ServerSocket()) {
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress("0.0.0.0", port));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // =========================================================================
    // Handler cho mỗi phiên client FTP
    // =========================================================================
    private final class ClientHandler implements Runnable {
        private final Socket socket;
        private BufferedReader in;
        private BufferedWriter out;
        private Path currentDir;
        private boolean loggedIn;
        private String username = "";
        private boolean binaryMode = true;
        private ServerSocket pasvSocket;

        ClientHandler(Socket socket) {
            this.socket = socket;
            this.currentDir = rootDir;
        }

        @Override
        public void run() {
            try {
                in  = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                send(220, "NPT FTP Server sẵn sàng. Chào mừng bạn đến với bài lab LTM!");

                String line;
                while ((line = in.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty()) continue;
                    String cmd = line.contains(" ") ? line.substring(0, line.indexOf(' ')).toUpperCase() : line.toUpperCase();
                    String arg = line.contains(" ") ? line.substring(line.indexOf(' ') + 1) : "";
                    log(socket.getRemoteSocketAddress() + " > " + cmd + (arg.isEmpty() ? "" : " " + arg));
                    handleCommand(cmd, arg);
                }
            } catch (IOException e) {
                log("Client ngắt kết nối: " + socket.getRemoteSocketAddress());
            } finally {
                closePasv();
                try { socket.close(); } catch (IOException ignored) {}
            }
        }

        private void handleCommand(String cmd, String arg) throws IOException {
            switch (cmd) {
                case "USER" -> { username = arg; send(331, "Vui lòng nhập mật khẩu."); }
                case "PASS" -> { loggedIn = true; send(230, "Đăng nhập thành công. Xin chào " + username + "!"); }
                case "SYST" -> send(215, "WINDOWS Type: L8");
                case "FEAT" -> { send(211, "Features:"); sendRaw(" PASV"); sendRaw(" UTF8"); sendRaw(" SIZE"); send(211, "End"); }
                case "OPTS" -> send(200, "OK");
                case "TYPE" -> { binaryMode = !"A".equalsIgnoreCase(arg); send(200, "Kiểu truyền: " + (binaryMode ? "Binary" : "ASCII")); }
                case "PWD", "XPWD" -> send(257, "\"" + relativePath(currentDir) + "\" là thư mục hiện tại.");
                case "CWD", "XCWD" -> changeDir(arg);
                case "CDUP", "XCUP" -> changeDirUp();
                case "PASV" -> enterPassive();
                case "LIST", "MLSD" -> listFiles(false);
                case "NLST" -> listFiles(true);
                case "RETR" -> downloadFile(arg);
                case "STOR" -> uploadFile(arg);
                case "DELE" -> deleteFile(arg);
                case "MKD", "XMKD" -> makeDir(arg);
                case "RMD", "XRMD" -> removeDir(arg);
                case "SIZE" -> fileSize(arg);
                case "NOOP" -> send(200, "OK");
                case "QUIT" -> { send(221, "Tạm biệt!"); socket.close(); }
                default -> send(502, "Lệnh chưa được hỗ trợ: " + cmd);
            }
        }

        // ---- Directory ----
        private void changeDir(String dir) throws IOException {
            Path target = resolveSecure(dir);
            if (target != null && Files.isDirectory(target)) {
                currentDir = target;
                send(250, "Đã chuyển thư mục thành công.");
            } else {
                send(550, "Thư mục không tồn tại.");
            }
        }

        private void changeDirUp() throws IOException {
            if (currentDir.equals(rootDir)) {
                send(550, "Đã ở thư mục gốc.");
            } else {
                currentDir = currentDir.getParent();
                if (currentDir == null || !currentDir.startsWith(rootDir)) currentDir = rootDir;
                send(250, "Đã quay về thư mục cha.");
            }
        }

        // ---- Passive mode ----
        private void enterPassive() throws IOException {
            closePasv();
            IOException lastError = null;
            int pasvPort = -1;
            for (int candidatePort = PASV_PORT_MIN; candidatePort <= PASV_PORT_MAX; candidatePort++) {
                ServerSocket candidate = new ServerSocket();
                try {
                    candidate.setReuseAddress(false);
                    candidate.bind(new InetSocketAddress(socket.getLocalAddress(), candidatePort), 1);
                    candidate.setSoTimeout(30000);
                    pasvSocket = candidate;
                    pasvPort = candidatePort;
                    break;
                } catch (IOException ex) {
                    lastError = ex;
                    try { candidate.close(); } catch (IOException ignored) { }
                }
            }
            if (pasvSocket == null) {
                throw new IOException("Không còn cổng Passive FTP trống trong dải "
                        + PASV_PORT_MIN + "-" + PASV_PORT_MAX, lastError);
            }
            byte[] addr = socket.getLocalAddress().getAddress();
            if (addr.length != 4) {
                closePasv();
                throw new IOException("NPT FTP Server hiện hỗ trợ Passive FTP qua IPv4.");
            }
            String response = String.format("(%d,%d,%d,%d,%d,%d)",
                    addr[0] & 0xff, addr[1] & 0xff, addr[2] & 0xff, addr[3] & 0xff,
                    pasvPort / 256, pasvPort % 256);
            send(227, "Entering Passive Mode " + response);
        }

        private Socket acceptDataConnection() throws IOException {
            if (pasvSocket == null) throw new IOException("Chưa vào chế độ Passive.");
            Socket ds = pasvSocket.accept();
            return ds;
        }

        private void closePasv() {
            try { if (pasvSocket != null && !pasvSocket.isClosed()) pasvSocket.close(); }
            catch (IOException ignored) {}
            pasvSocket = null;
        }

        // ---- LIST / NLST ----
        private void listFiles(boolean namesOnly) throws IOException {
            send(150, "Đang mở kết nối dữ liệu...");
            try (Socket ds = acceptDataConnection();
                 BufferedWriter dw = new BufferedWriter(new OutputStreamWriter(ds.getOutputStream(), StandardCharsets.UTF_8))) {

                try (DirectoryStream<Path> stream = Files.newDirectoryStream(currentDir)) {
                    SimpleDateFormat sdf = new SimpleDateFormat("MMM dd HH:mm", Locale.US);
                    for (Path entry : stream) {
                        if (namesOnly) {
                            dw.write(entry.getFileName().toString());
                        } else {
                            boolean isDir = Files.isDirectory(entry);
                            long size = isDir ? 0 : Files.size(entry);
                            String modified = sdf.format(new Date(Files.getLastModifiedTime(entry).toMillis()));
                            String perm = isDir ? "drwxrwxrwx" : "-rw-rw-rw-";
                            dw.write(String.format("%s 1 ftp ftp %13d %s %s",
                                    perm, size, modified, entry.getFileName()));
                        }
                        dw.write("\r\n");
                    }
                }
                dw.flush();
            }
            send(226, "Đã gửi danh sách thư mục.");
        }

        // ---- RETR (download) ----
        private void downloadFile(String name) throws IOException {
            Path file = resolveSecure(name);
            if (file == null || !Files.isRegularFile(file)) {
                send(550, "File không tồn tại: " + name);
                return;
            }
            send(150, "Đang gửi file " + name + " (" + Files.size(file) + " bytes)...");
            try (Socket ds = acceptDataConnection();
                 OutputStream dos = ds.getOutputStream();
                 InputStream fis = Files.newInputStream(file)) {
                fis.transferTo(dos);
                dos.flush();
            }
            log("Đã gửi file: " + name);
            send(226, "Truyền file thành công.");
        }

        // ---- STOR (upload) ----
        private void uploadFile(String name) throws IOException {
            Path file = currentDir.resolve(name).normalize();
            if (!file.startsWith(rootDir)) {
                send(550, "Đường dẫn không hợp lệ.");
                return;
            }
            send(150, "Đang nhận file " + name + "...");
            try (Socket ds = acceptDataConnection();
                 InputStream dis = ds.getInputStream();
                 OutputStream fos = Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                dis.transferTo(fos);
                fos.flush();
            }
            log("Đã nhận file: " + name + " (" + Files.size(file) + " bytes)");
            send(226, "Nhận file thành công.");
        }

        // ---- DELE ----
        private void deleteFile(String name) throws IOException {
            Path file = resolveSecure(name);
            if (file == null || !Files.isRegularFile(file)) {
                send(550, "File không tồn tại.");
                return;
            }
            Files.delete(file);
            send(250, "Đã xóa file: " + name);
        }

        // ---- MKD / RMD ----
        private void makeDir(String name) throws IOException {
            Path dir = currentDir.resolve(name).normalize();
            if (!dir.startsWith(rootDir)) { send(550, "Không hợp lệ."); return; }
            Files.createDirectories(dir);
            send(257, "\"" + relativePath(dir) + "\" đã tạo.");
        }

        private void removeDir(String name) throws IOException {
            Path dir = resolveSecure(name);
            if (dir == null || !Files.isDirectory(dir) || dir.equals(rootDir)) {
                send(550, "Thư mục không tồn tại hoặc không thể xóa.");
                return;
            }
            Files.delete(dir);
            send(250, "Đã xóa thư mục: " + name);
        }

        // ---- SIZE ----
        private void fileSize(String name) throws IOException {
            Path file = resolveSecure(name);
            if (file == null || !Files.isRegularFile(file)) {
                send(550, "File không tồn tại.");
                return;
            }
            send(213, String.valueOf(Files.size(file)));
        }

        // ---- Helpers ----
        private void send(int code, String msg) throws IOException {
            String line = code + " " + msg + "\r\n";
            out.write(line);
            out.flush();
        }

        private void sendRaw(String text) throws IOException {
            out.write(text + "\r\n");
            out.flush();
        }

        private Path resolveSecure(String path) {
            Path target;
            if (path.startsWith("/")) {
                target = rootDir.resolve(path.substring(1)).normalize();
            } else {
                target = currentDir.resolve(path).normalize();
            }
            if (!target.startsWith(rootDir)) return null;
            return target;
        }

        private String relativePath(Path path) {
            String rel = rootDir.relativize(path).toString().replace('\\', '/');
            return "/" + rel;
        }
    }

    // =========================================================================
    // Main — chạy trực tiếp từ command line
    // =========================================================================
    public static void main(String[] args) {
        int port = 2121;
        String dir = System.getProperty("user.dir") + File.separator + "ftp-data";

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "-p", "--port" -> { if (i + 1 < args.length) port = Integer.parseInt(args[++i]); }
                case "-d", "--dir"  -> { if (i + 1 < args.length) dir = args[++i]; }
            }
        }

        Path ftpDir = Path.of(dir);
        SimpleFtpServer server = new SimpleFtpServer(port, ftpDir, System.out::println);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\nĐang dừng FTP Server...");
            server.stop();
        }));

        System.out.println("====================================");
        System.out.println("  NPT Simple FTP Server");
        System.out.println("  Cổng : " + port);
        System.out.println("  Thư mục: " + ftpDir.toAbsolutePath());
        System.out.println("  Nhấn Ctrl+C để dừng.");
        System.out.println("====================================");

        try {
            server.start();
        } catch (IOException e) {
            System.err.println("Không thể khởi động FTP Server: " + e.getMessage());
            System.exit(1);
        }
    }
}
