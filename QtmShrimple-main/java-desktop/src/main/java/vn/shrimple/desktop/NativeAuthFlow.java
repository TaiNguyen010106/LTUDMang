package vn.shrimple.desktop;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class NativeAuthFlow {
    record Grant(String code, String verifier) { }
    private static final SecureRandom RANDOM = new SecureRandom();

    private NativeAuthFlow() { }

    static Grant awaitAuthorization(String webUrl, Consumer<URI> openBrowser, Duration timeout) throws Exception {
        String verifier = randomVerifier();
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String state = randomVerifier();
        CompletableFuture<String> returnedCode = new CompletableFuture<>();
        HttpServer callback = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        try {
            callback.createContext("/callback", exchange -> handleCallback(exchange, state, returnedCode));
            callback.start();
            URI redirectUri = URI.create("http://127.0.0.1:" + callback.getAddress().getPort() + "/callback");
            String query = "state=" + encode(state) + "&challenge=" + encode(challenge) + "&redirect_uri=" + encode(redirectUri.toString());
            URI authorizeUri = URI.create(webUrl + "/desktop-login?" + query);
            openBrowser.accept(authorizeUri);
            return new Grant(returnedCode.get(timeout.toMillis(), TimeUnit.MILLISECONDS), verifier);
        } finally {
            callback.stop(0);
        }
    }

    static Grant awaitSystemBrowser(String webUrl) throws Exception {
        if (!java.awt.Desktop.isDesktopSupported() || !java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
            throw new IllegalStateException("Không mở được trình duyệt mặc định trên máy này.");
        }
        return awaitAuthorization(webUrl, uri -> {
            try { java.awt.Desktop.getDesktop().browse(uri); }
            catch (IOException e) { throw new IllegalStateException("Không mở được trình duyệt đăng nhập.", e); }
        }, Duration.ofMinutes(8));
    }

    private static void handleCallback(com.sun.net.httpserver.HttpExchange exchange, String expectedState,
                                       CompletableFuture<String> returnedCode) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        boolean loopback = exchange.getRemoteAddress().getAddress().isLoopbackAddress();
        String state = query.getOrDefault("state", "");
        String code = query.getOrDefault("code", "");
        boolean validState = MessageDigest.isEqual(expectedState.getBytes(StandardCharsets.US_ASCII), state.getBytes(StandardCharsets.US_ASCII));
        if (!loopback || !validState || !code.matches("[A-Za-z0-9_-]{43}")) {
            respond(exchange, 400, "Yêu cầu đăng nhập không hợp lệ. Hãy đóng tab và thử lại.");
            return;
        }
        if (returnedCode.isDone()) {
            respond(exchange, 409, "Phiên đăng nhập này đã được sử dụng.");
            return;
        }
        respond(exchange, 200, "Đăng nhập Shrimple thành công. Bạn có thể quay lại ứng dụng.");
        returnedCode.complete(code);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String message) throws IOException {
        byte[] body = ("<!doctype html><meta charset='utf-8'><title>Shrimple</title>" +
            "<body style='background:#08090b;color:#e7e9ea;font:18px sans-serif;display:grid;place-items:center;height:90vh'>" + message + "</body>")
            .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) { output.write(body); }
        finally { exchange.close(); }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> values = new HashMap<>();
        if (raw == null) return values;
        for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            values.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "");
        }
        return values;
    }

    private static String randomVerifier() {
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
