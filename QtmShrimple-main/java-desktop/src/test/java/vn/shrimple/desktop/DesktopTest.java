package vn.shrimple.desktop;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class DesktopTest {
    @TempDir Path temp;

    @Test void inviteQrPreservesWebRouteAndFullToken() throws Exception {
        String url = "http://localhost:5173/groups/join/" + "9fa3".repeat(16);
        Path target = temp.resolve("invite.png");
        javax.imageio.ImageIO.write(InviteQr.render(url), "png", target.toFile());
        assertEquals(url, InviteQr.read(target));
    }

    @Test void validatesConfigAndRejectsRemotePlaintextAndUrlCredentials() throws Exception {
        Path file = temp.resolve("desktop.properties");
        assertEquals("http://127.0.0.1:5001", DesktopConfig.load(file).apiUrl());
        Files.writeString(file, "api.url=http://some-remote-host.test\n");
        assertThrows(IllegalArgumentException.class, () -> DesktopConfig.load(file));
        Files.writeString(file, "api.url=https://user:secret@example.test\n");
        assertThrows(IllegalArgumentException.class, () -> DesktopConfig.load(file));
    }

    @Test void nativeClientUsesBackendAuthAndBearerTokenForFeedAndPostActions() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/auth/signin", exchange -> {
                byte[] response = "{\"success\":true,\"accessToken\":\"test-access\",\"user\":{\"_id\":\"u1\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/posts", exchange -> {
                assertEquals("Bearer test-access", exchange.getRequestHeaders().getFirst("Authorization"));
                assertTrue(exchange.getRequestURI().getPath().startsWith("/api/posts"));
                byte[] response = "{\"posts\":[]}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.start();
            var api = new ShrimpleApi("http://127.0.0.1:" + server.getAddress().getPort());
            assertEquals("test-access", api.signIn("test@example.test", "password").path("accessToken").asText());
            assertTrue(api.feed().path("posts").isArray());
            assertTrue(api.createPost("Native Swing").isObject());
            assertTrue(api.like("post1").isObject());
        } finally { server.stop(0); }
    }

    @Test void nativeClientKeepsRefreshCookieAndRenewsExpiredAccessToken() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger feedAttempts = new AtomicInteger();
        try {
            server.createContext("/api/auth/signin", exchange -> {
                exchange.getResponseHeaders().add("Set-Cookie", "refreshToken=refresh-test; Path=/; HttpOnly");
                byte[] response = "{\"accessToken\":\"expired-token\",\"user\":{}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/auth/refresh", exchange -> {
                assertTrue(exchange.getRequestHeaders().getFirst("Cookie").contains("refreshToken=refresh-test"));
                byte[] response = "{\"accessToken\":\"fresh-token\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/posts", exchange -> {
                if (feedAttempts.incrementAndGet() == 1) {
                    exchange.sendResponseHeaders(401, -1); exchange.close(); return;
                }
                assertEquals("Bearer fresh-token", exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] response = "{\"posts\":[]}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.start();
            var api = new ShrimpleApi("http://127.0.0.1:" + server.getAddress().getPort());
            api.signIn("test@example.test", "password");
            assertTrue(api.feed().path("posts").isArray());
            assertEquals(2, feedAttempts.get());
        } finally { server.stop(0); }
    }

    @Test void nativeClientSupportsEmailSignupOtpAndBrowserSessionExchange() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/auth/signup", exchange -> {
                byte[] response = "{\"success\":true,\"requiresOtp\":true,\"pendingToken\":\"pending\",\"email\":\"person@example.test\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(202, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/auth/signup/resend-otp", exchange -> {
                byte[] response = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/auth/signup/verify-otp", exchange -> {
                exchange.getResponseHeaders().add("Set-Cookie", "refreshToken=signup-refresh; Path=/; HttpOnly");
                byte[] response = "{\"accessToken\":\"signup-access\",\"user\":{\"_id\":\"signup-user\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(201, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.createContext("/api/auth/desktop-exchange", exchange -> {
                exchange.getResponseHeaders().add("Set-Cookie", "refreshToken=browser-refresh; Path=/; HttpOnly");
                byte[] response = "{\"accessToken\":\"browser-access\",\"user\":{\"_id\":\"google-user\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length); exchange.getResponseBody().write(response); exchange.close();
            });
            server.start();
            var api = new ShrimpleApi("http://127.0.0.1:" + server.getAddress().getPort());
            assertTrue(api.signUp("Person", "person@example.test", "password").path("requiresOtp").asBoolean());
            assertTrue(api.resendSignupOtp("pending").path("success").asBoolean());
            assertEquals("signup-user", api.verifySignupOtp("pending", "123456").path("user").path("_id").asText());
            assertEquals("google-user", api.exchangeDesktopCode("code", "verifier").path("user").path("_id").asText());
        } finally { server.stop(0); }
    }

    @Test void nativeBrowserCallbackValidatesStateAndReturnsSingleUsePkceGrant() throws Exception {
        String[] browserChallenge = new String[1];
        var grant = NativeAuthFlow.awaitAuthorization("http://localhost:5173", authorizeUri -> {
            Map<String, String> params = query(authorizeUri.getRawQuery());
            browserChallenge[0] = params.get("challenge");
            assertEquals("/desktop-login", authorizeUri.getPath());
            URI redirect = URI.create(params.get("redirect_uri"));
            var http = HttpClient.newHttpClient();
            var invalid = HttpRequest.newBuilder(URI.create(redirect + "?state=wrong&code=" + "A".repeat(43))).GET().build();
            var valid = HttpRequest.newBuilder(URI.create(redirect + "?state=" + params.get("state") + "&code=" + "A".repeat(43))).GET().build();
            try {
                assertEquals(400, http.send(invalid, HttpResponse.BodyHandlers.ofString()).statusCode());
                assertEquals(200, http.send(valid, HttpResponse.BodyHandlers.ofString()).statusCode());
            } catch (Exception e) { throw new RuntimeException(e); }
        }, Duration.ofSeconds(5));
        assertEquals("A".repeat(43), grant.code());
        String expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(grant.verifier().getBytes(StandardCharsets.US_ASCII)));
        assertEquals(expectedChallenge, browserChallenge[0]);
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> result = new HashMap<>();
        for (String part : raw.split("&")) {
            String[] pair = part.split("=", 2);
            result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        return result;
    }
}
