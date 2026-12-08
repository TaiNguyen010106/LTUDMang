package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

final class ShrimpleApi {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String baseUrl;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient client;
    private volatile String accessToken;

    ShrimpleApi(String baseUrl) {
        this.baseUrl = baseUrl;
        var builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).cookieHandler(cookies);
        // Socket.IO owns the upgrade handler on the shared HTTP listener.
        if ("http".equals(URI.create(baseUrl).getScheme())) builder.version(HttpClient.Version.HTTP_1_1);
        client = builder.build();
    }

    JsonNode signIn(String email, String password) throws Exception {
        ObjectNode body = JSON.createObjectNode().put("email", email).put("password", password);
        JsonNode response = send("POST", "/api/auth/signin", body, false);
        acceptSession(response);
        return response;
    }

    JsonNode signUp(String fullName, String email, String password) throws Exception {
        return send("POST", "/api/auth/signup", JSON.createObjectNode()
            .put("fullName", fullName).put("email", email).put("password", password), false);
    }

    JsonNode verifySignupOtp(String pendingToken, String otp) throws Exception {
        JsonNode response = send("POST", "/api/auth/signup/verify-otp", JSON.createObjectNode()
            .put("pendingToken", pendingToken).put("otp", otp), false);
        acceptSession(response);
        return response;
    }

    JsonNode resendSignupOtp(String pendingToken) throws Exception {
        return send("POST", "/api/auth/signup/resend-otp", JSON.createObjectNode().put("pendingToken", pendingToken), false);
    }

    JsonNode exchangeDesktopCode(String code, String verifier) throws Exception {
        JsonNode response = send("POST", "/api/auth/desktop-exchange", JSON.createObjectNode()
            .put("code", code).put("verifier", verifier), false);
        acceptSession(response);
        return response;
    }

    private void acceptSession(JsonNode response) {
        String token = response.path("accessToken").asText("");
        if (token.isBlank()) throw new IllegalStateException("Backend không trả access token");
        accessToken = token;
    }

    String baseUrl() { return baseUrl; }
    String token() { return accessToken; }

    synchronized String refresh(String rejectedToken) throws Exception {
        if (accessToken == null) throw new IllegalStateException("Cần đăng nhập lại");
        if (accessToken.equals(rejectedToken)) acceptSession(send("POST", "/api/auth/refresh", null, false));
        return accessToken;
    }

    synchronized void signOut() throws Exception {
        try { send("POST", "/api/auth/signout", null, false); }
        finally { accessToken = null; cookies.getCookieStore().removeAll(); }
    }

    static ObjectNode object() { return JSON.createObjectNode(); }
    static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    JsonNode request(String method, String path, JsonNode body) throws Exception {
        return send(method, path, body, true);
    }

    JsonNode passwordRecovery(String step, ObjectNode body) throws Exception {
        return send("POST", "/api/auth/" + step, body, false);
    }

    JsonNode upload(String path, String field, Path file, Map<String, String> fields) throws Exception {
        return multipart("POST", path, field, java.util.List.of(file), fields);
    }

    JsonNode multipart(String method, String path, String field, java.util.List<Path> files, Map<String, String> fields) throws Exception {
        String boundary = UUID.randomUUID().toString();
        StringBuilder parts = new StringBuilder();
        fields.forEach((name, value) -> parts.append("--").append(boundary)
            .append("\r\nContent-Disposition: form-data; name=\"").append(name)
            .append("\"\r\n\r\n").append(value).append("\r\n"));
        var publishers = new java.util.ArrayList<HttpRequest.BodyPublisher>();
        publishers.add(HttpRequest.BodyPublishers.ofString(parts.toString()));
        for (Path file : files) {
            if (Files.size(file) > 50L * 1024 * 1024) throw new IllegalArgumentException("Tệp vượt quá 50 MiB");
            String filename = file.getFileName().toString().replaceAll("[\\p{Cntrl}\"\\\\]", "_");
            String mime = Files.probeContentType(file);
            String header = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field
                + "\"; filename=\"" + filename + "\"\r\nContent-Type: " + (mime == null ? "application/octet-stream" : mime) + "\r\n\r\n";
            publishers.add(HttpRequest.BodyPublishers.ofString(header));
            publishers.add(HttpRequest.BodyPublishers.ofFile(file));
            publishers.add(HttpRequest.BodyPublishers.ofString("\r\n"));
        }
        publishers.add(HttpRequest.BodyPublishers.ofString("--" + boundary + "--\r\n"));
        var body = HttpRequest.BodyPublishers.concat(publishers.toArray(HttpRequest.BodyPublisher[]::new));
        return transmit(method, path, body, "multipart/form-data; boundary=" + boundary, true, Duration.ofMinutes(2));
    }
    JsonNode feed() throws Exception { return send("GET", "/api/posts?limit=20", null, true); }

    JsonNode createPost(String content) throws Exception {
        return send("POST", "/api/posts/create", JSON.createObjectNode().put("content", content).put("privacy", "public"), true);
    }

    JsonNode like(String postId) throws Exception { return send("PUT", "/api/posts/like/" + postId, null, true); }

    private JsonNode send(String method, String path, JsonNode body, boolean authenticated) throws Exception {
        var publisher = body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body));
        return transmit(method, path, publisher, body == null ? null : "application/json", authenticated, Duration.ofSeconds(20));
    }

    private JsonNode transmit(String method, String path, HttpRequest.BodyPublisher body, String contentType,
                              boolean authenticated, Duration timeout) throws Exception {
        String token = authenticated ? accessToken : null;
        if (authenticated && token == null) throw new IllegalStateException("Cần đăng nhập lại");
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(timeout)
            .header("Accept", "application/json").method(method, body);
        if (contentType != null) request.header("Content-Type", contentType);
        if (token != null) request.setHeader("Authorization", "Bearer " + token);
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 401 && authenticated) {
            request.setHeader("Authorization", "Bearer " + refresh(token));
            response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String message = "Backend trả lỗi HTTP " + response.statusCode();
            if (response.headers().firstValue("Content-Type").orElse("").contains("json")) {
                try {
                    JsonNode error = JSON.readTree(response.body());
                    if (error != null) message = error.path("message").asText(message);
                } catch (com.fasterxml.jackson.core.JsonProcessingException ignored) { }
            }
            throw new ApiError(response.statusCode(), message);
        }
        return response.body().isBlank() ? object() : JSON.readTree(response.body());
    }

    static final class ApiError extends Exception {
        final int status;
        ApiError(int status, String message) { super(message); this.status = status; }
    }
}
