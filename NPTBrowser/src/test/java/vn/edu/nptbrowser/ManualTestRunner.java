package vn.edu.nptbrowser;

import com.sun.net.httpserver.HttpServer;
import vn.edu.nptbrowser.browser.BrowserPanel;
import vn.edu.nptbrowser.config.AppConfig;
import vn.edu.nptbrowser.config.QuickLinkStore.HistoryStore;
import vn.edu.nptbrowser.config.QuickLinkStore;
import vn.edu.nptbrowser.config.QuickLinkStore.QuickLink;
import vn.edu.nptbrowser.http.HttpClientService;
import vn.edu.nptbrowser.http.HttpRequestData;
import vn.edu.nptbrowser.http.HttpResponseData;
import vn.edu.nptbrowser.http.HttpTesterPanel;
import vn.edu.nptbrowser.ui.BrowserFrame.UiFonts;
import vn.edu.nptbrowser.ui.BrowserFrame.VectorIcon;
import vn.edu.nptbrowser.util.NavigationInput;
import vn.edu.nptbrowser.util.NetworkUtils;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.text.JTextComponent;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ManualTestRunner {
    private static final String FORBIDDEN_UNICODE_SYMBOLS = "⌕⌂↻☆★⚙⚡⬡◈◉♨▶➜＋";
    private int passed;
    private int failed;

    public static void main(String[] args) throws Exception {
        ManualTestRunner runner = new ManualTestRunner();
        runner.run();
    }

    private void run() throws Exception {
        check("Them http:// khi URL thieu scheme",
                "http://192.168.1.2/".equals(NetworkUtils.normalizeHttpUrl("192.168.1.2/")));
        check("Giu nguyen HTTPS hop le",
                "https://example.com/a?q=1".equals(NetworkUtils.normalizeHttpUrl("https://example.com/a?q=1")));
        checkThrows("Tu choi file://", () -> NetworkUtils.normalizeHttpUrl("file:///tmp/a"));
        checkThrows("Tu choi URL thieu host", () -> NetworkUtils.normalizeHttpUrl("http:///abc"));
        check("Thanh dia chi nhan IP va port", "http://localhost:5001/api/time".equals(
                NavigationInput.resolve("localhost:5001/api/time")));
        check("Ten mien co HTTPS mo truc tiep", "https://example.com".equals(
                NavigationInput.resolve("https://example.com")));
        check("Ten mien cong khai tu dong uu tien HTTPS", "https://example.com".equals(
                NavigationInput.resolve("example.com")));
        check("Tu khoa duoc chuyen thanh tim kiem", "https://www.google.com/search?q=java+desktop".equals(
                NavigationInput.resolve("java desktop")));
        check("Tu khoa tieng Viet va ky tu dac biet duoc ma hoa UTF-8", (
                "https://www.google.com/search?q=C%2B%2B+%26+Java+%231+ti%E1%BA%BFng+Vi%E1%BB%87t+%25")
                .equals(NavigationInput.resolve("C++ & Java #1 tiếng Việt %")));
        check("URL co khoang trang va tieng Viet duoc ma hoa", (
                "https://example.com/search?q=ti%E1%BA%BFng%20Vi%E1%BB%87t&n=100%25")
                .equals(NetworkUtils.normalizeHttpUrl("https://example.com/search?q=tiếng Việt&n=100%")));
        check("URL khong scheme co path va query Unicode duoc mo truc tiep", (
                "https://example.com/search?q=ti%E1%BA%BFng%20Vi%E1%BB%87t&x=100%25")
                .equals(NavigationInput.resolve("example.com/search?q=tiếng Việt&x=100%")));
        check("Dau ngoac va khoang trang trong URL duoc escape", (
                "https://example.com/search?q=%5BC++%5D%20%7BJava%7D")
                .equals(NetworkUtils.normalizeHttpUrl("https://example.com/search?q=[C++] {Java}")));
        check("URL ten mien Unicode duoc chuyen thanh IDN", (
                "https://xn--bcher-kva.example/")
                .equals(NetworkUtils.normalizeHttpUrl("https://bücher.example/")));
        check("Tu don duoc xu ly nhu tim kiem", NavigationInput.resolve("java").startsWith(
                "https://www.google.com/search?q="));
        check("Hostname noi bo kem port (DC1:5001) mo truc tiep HTTP",
                "http://dc1:5001/api/time".equals(NavigationInput.resolve("DC1:5001/api/time")));
        check("Chuoi phien ban hoac IP sai (1.3.0, 999.999.999.999) chuyen sang tim kiem",
                "https://www.google.com/search?q=1.3.0".equals(NavigationInput.resolve("1.3.0"))
                        && "https://www.google.com/search?q=999.999.999.999".equals(NavigationInput.resolve("999.999.999.999")));
        check("Dia chi IPv6 kem port ([::1]:5001) mo truc tiep HTTP",
                "http://[::1]:5001/api/time".equals(NavigationInput.resolve("[::1]:5001/api/time")));
        String firstResolved = NavigationInput.resolve("C++ & Java #1 tiếng Việt %");
        check("Khong ma hoa lap khi resolve lai URL tim kiem da tao",
                firstResolved.equals(NavigationInput.resolve(firstResolved)));

        Map<String, List<String>> headers = HttpClientService.parseHeaders(
                "Accept: application/json\nX-Test: one\nX-Test: two");
        check("Parse header lap", List.of("one", "two").equals(headers.get("X-Test")));
        checkThrows("Tu choi header sai dinh dang", () -> HttpClientService.parseHeaders("Invalid"));
        check("HTTP Tester chuan hoa URL thieu scheme va co tieng Viet/khoang trang",
                "http://192.168.1.2:5001/api/message?name=Nguy%E1%BB%85n%20V%C4%83n%20A&x=100%25"
                        .equals(HttpClientService.parseHttpUri("192.168.1.2:5001/api/message?name=Nguyễn Văn A&x=100%").toASCIIString()));

        Path tempDir = Files.createTempDirectory("npt-config-test-");
        Path configFile = tempDir.resolve("application.properties");
        AppConfig config = AppConfig.load(configFile);
        config.updateUserSettings("http://10.0.0.10/", "http://10.0.0.10:5001", 15);
        AppConfig reloaded = AppConfig.load(configFile);
        check("Luu va doc cau hinh", reloaded.homeUrl().equals("http://10.0.0.10/")
                && reloaded.apiBaseUrl().equals("http://10.0.0.10:5001")
                && reloaded.timeoutSeconds() == 15);

        Path quickLinksFile = tempDir.resolve("quick-links.properties");
        QuickLinkStore links = QuickLinkStore.load(quickLinksFile, "http://192.168.1.2/");
        check("Kho loi tat tao bon trang mac dinh", links.list().size() == 4);
        QuickLink special = new QuickLink("Tài liệu C++ & Java", "https://example.com/?q=C%2B%2B%26Java", "LINK", "68AAFF");
        links.add(special);
        QuickLinkStore savedLinks = QuickLinkStore.load(quickLinksFile, "http://192.168.1.2/");
        check("Luu va doc ten tieng Viet va ky tu dac biet trong loi tat",
                savedLinks.list().stream().anyMatch(link -> link.title().equals("Tài liệu C++ & Java")
                        && link.url().equals("https://example.com/?q=C%2B%2B%26Java")));
        checkThrows("Tu choi loi tat URL bi trung", () -> savedLinks.add(special));
        checkThrows("Tu choi loi tat URL trung khi khac dau gach cheo cuoi",
                () -> savedLinks.add(new QuickLink("Shrimple 2", "http://192.168.1.2", "LINK", "7246FF")));
        savedLinks.syncHomeUrl("http://192.168.1.50/");
        check("Dong bo URL loi tat Shrimple khi doi home.url",
                QuickLinkStore.load(quickLinksFile, "http://192.168.1.50/").list().stream()
                        .anyMatch(link -> link.title().equals("Shrimple") && link.url().equals("http://192.168.1.50/")));
        for (QuickLink link : savedLinks.list()) savedLinks.remove(link);
        check("Cho phep xoa het loi tat va giu trang thai sau khoi dong lai",
                QuickLinkStore.load(quickLinksFile, "http://192.168.1.2/").list().isEmpty());

        Path rawUtf8LinksFile = tempDir.resolve("raw-utf8-links.properties");
        Files.writeString(rawUtf8LinksFile,
                "count=1\nlink.0.title=Trường Đại học & C++ Tiếng Việt\nlink.0.url=https://example.edu.vn\nlink.0.glyph=LINK\nlink.0.color=7246FF\n",
                StandardCharsets.UTF_8);
        QuickLinkStore rawUtf8Store = QuickLinkStore.load(rawUtf8LinksFile, "http://192.168.1.2/");
        check("Doc truc tiep file quick-links.properties luu bang UTF-8 thuan",
                rawUtf8Store.list().size() == 1
                        && "Trường Đại học & C++ Tiếng Việt".equals(rawUtf8Store.list().get(0).title()));

        testRealAsyncPost();
        testUiBugsAndNavigationHistory(tempDir);

        System.out.printf("MANUAL TESTS: %d dat, %d khong dat%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private void testUiBugsAndNavigationHistory(Path tempDir) throws Exception {
        Path uiConfigFile = tempDir.resolve("ui-test/application.properties");
        AppConfig uiConfig = AppConfig.load(uiConfigFile);
        BrowserPanel panel = new BrowserPanel(null, uiConfig);
        HttpTesterPanel tester = new HttpTesterPanel(uiConfig);

        // Bug 1 check: Repeated consecutive searches/navigations in the same tab without switching tabs
        panel.navigateAddress("youtube.com");
        boolean firstNavOk = "https://youtube.com".equals(panel.getActiveTabUrl())
                && !panel.isActiveTabHome()
                && "https://youtube.com".equals(panel.getAddressField().getText());
        panel.navigateAddress("C++ & Java #1 tiếng Việt %");
        boolean secondNavOk = "https://www.google.com/search?q=C%2B%2B+%26+Java+%231+ti%E1%BA%BFng+Vi%E1%BB%87t+%25".equals(panel.getActiveTabUrl())
                && panel.getAddressField().isEditable()
                && panel.getAddressField().isEnabled();
        panel.navigateAddress("github.com");
        boolean thirdNavOk = "https://github.com".equals(panel.getActiveTabUrl());
        check("Bug 1: Tim kiem/nhap URL lien tiep nhieu lan tren cung 1 tab khong can chuyen tab",
                firstNavOk && secondNavOk && thirdNavOk);

        // Bug 2a check: Per-tab Back/Forward history including returning to HomePage (npt://home)
        check("Bug 2a: Tab ghi nho day du 4 buoc lich su (Trang chu -> youtube -> tim kiem -> github)",
                panel.getActiveTabHistory().size() == 4 && panel.getActiveTabHistoryIndex() == 3);

        panel.goBack(); // -> search
        boolean back1 = panel.getActiveTabUrl().startsWith("https://www.google.com/search?q=C%2B%2B");
        panel.goBack(); // -> youtube
        boolean back2 = "https://youtube.com".equals(panel.getActiveTabUrl());
        panel.goBack(); // -> Trang chu (npt://home)
        boolean back3Home = panel.isActiveTabHome() && "npt://home".equals(panel.getActiveTabUrl())
                && panel.getAddressField().getText().isEmpty();
        panel.goForward(); // -> youtube
        boolean forward1 = !panel.isActiveTabHome() && "https://youtube.com".equals(panel.getActiveTabUrl());
        check("Bug 2b: Back/Forward trong tab quay ve Trang chu va tien toi trang web chinh xac",
                back1 && back2 && back3Home && forward1);

        // Bug 2c check: Persistent HistoryStore saved in config/history.properties
        HistoryStore reloadedHistory = HistoryStore.load(uiConfigFile.resolveSibling("history.properties"));
        check("Bug 2c: Luu ben lich su tim kiem va duyet web vao history.properties (UTF-8)",
                reloadedHistory.list().size() >= 3
                        && reloadedHistory.list().get(0).url().equals("https://github.com"));

        // Bug 2d check: Multi-tab add, switch, and close stability
        panel.newTab();
        boolean twoTabs = panel.getTabCount() == 2 && panel.isActiveTabHome();
        panel.nextTab();
        boolean switchedToFirst = !panel.isActiveTabHome() && "https://youtube.com".equals(panel.getActiveTabUrl());
        panel.closeActiveTab();
        boolean closedCleanly = panel.getTabCount() == 1 && panel.isActiveTabHome();
        check("Bug 2d: Thanh Tab Bar them, chuyen va dong tab on dinh",
                twoTabs && switchedToFirst && closedCleanly);

        // Bug 3 check: Verify Vietnamese font support and zero broken Unicode symbol characters across all UI components
        boolean vietnameseFontOk = UiFonts.canDisplayVietnamese(UiFonts.ui(Font.PLAIN, 14));
        List<String> offendingTexts = new ArrayList<>();
        inspectComponentTreeForFontAndSymbols(panel, offendingTexts);
        inspectComponentTreeForFontAndSymbols(tester, offendingTexts);
        check("Bug 3a: Khong con ky tu symbol Unicode de loi (o vuong) trong toan bo UI va ho tro day du dau tieng Viet",
                vietnameseFontOk && offendingTexts.isEmpty());

        BufferedImage iconCanvas = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = iconCanvas.createGraphics();
        boolean allVectorsRender = true;
        for (VectorIcon.Kind kind : VectorIcon.Kind.values()) {
            try {
                new VectorIcon(kind, 24, Color.WHITE).paintIcon(panel, g2, 4, 4);
            } catch (Exception ex) {
                allVectorsRender = false;
            }
        }
        g2.dispose();
        check("Bug 3b: Tat ca 22 VectorIcon Java2D ve thanh cong khong phu thuoc font he thong",
                allVectorsRender);
    }

    private void inspectComponentTreeForFontAndSymbols(Component comp, List<String> offending) {
        String text = null;
        if (comp instanceof JLabel label) text = label.getText();
        else if (comp instanceof AbstractButton btn) text = btn.getText();
        else if (comp instanceof JTextComponent tc) text = tc.getText();

        if (text != null && !text.isEmpty()) {
            for (int i = 0; i < FORBIDDEN_UNICODE_SYMBOLS.length(); i++) {
                char bad = FORBIDDEN_UNICODE_SYMBOLS.charAt(i);
                if (text.indexOf(bad) >= 0) {
                    offending.add("Forbidden symbol '" + bad + "' in: " + text);
                }
            }
            Font f = comp.getFont();
            if (f != null && f.canDisplayUpTo(text) != -1) {
                offending.add("Font cannot display text: " + text);
            }
        }
        if (comp instanceof Container container) {
            for (Component child : container.getComponents()) {
                inspectComponentTreeForFontAndSymbols(child, offending);
            }
        }
    }

    private void testRealAsyncPost() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/echo", exchange -> {
            byte[] requestBody = exchange.getRequestBody().readAllBytes();
            String response = exchange.getRequestMethod() + ":"
                    + new String(requestBody, StandardCharsets.UTF_8);
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/echo");
            HttpClientService service = new HttpClientService(Duration.ofSeconds(2));
            HttpRequestData request = new HttpRequestData(
                    "POST", endpoint, Map.of("Content-Type", List.of("text/plain")),
                    "hello", Duration.ofSeconds(2));
            HttpResponseData response = service.send(request).join();
            check("Gui POST bat dong bo toi HTTP server that",
                    response.statusCode() == 200 && response.body().equals("POST:hello"));
        } finally {
            server.stop(0);
        }
    }

    private void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("[DAT] " + name);
        } else {
            failed++;
            System.out.println("[KHONG DAT] " + name);
        }
    }

    private void checkThrows(String name, ThrowingAction action) {
        try {
            action.run();
            check(name, false);
        } catch (IllegalArgumentException expected) {
            check(name, true);
        } catch (Exception unexpected) {
            check(name, false);
        }
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
