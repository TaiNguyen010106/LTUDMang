package vn.shrimple.desktop;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

record DesktopConfig(String apiUrl, String webUrl) {
    static DesktopConfig load(Path file) throws IOException {
        Properties properties = new Properties();
        if (Files.exists(file)) try (var stream = Files.newInputStream(file)) { properties.load(stream); }
        String value = properties.getProperty("api.url", "http://localhost:5001").trim().replaceAll("/+$", "");
        URI uri = URI.create(value);
        if (!java.util.Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null ||
            uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null ||
            (uri.getPath() != null && !uri.getPath().isEmpty())) {
            throw new IllegalArgumentException("api.url must be an HTTP(S) origin without path or credentials");
        }
        if (uri.getScheme().equals("http") && !java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost())) {
            throw new IllegalArgumentException("api.url: use HTTPS for remote servers");
        }
        if ("localhost".equalsIgnoreCase(uri.getHost())) {
            String port = uri.getPort() < 0 ? "" : ":" + uri.getPort();
            value = uri.getScheme() + "://127.0.0.1" + port;
        }
        String web = properties.getProperty("web.url", "http://localhost:5173").trim().replaceAll("/+$", "");
        URI webUri = URI.create(web);
        if (!java.util.Set.of("http", "https").contains(webUri.getScheme()) || webUri.getHost() == null ||
            webUri.getUserInfo() != null || webUri.getQuery() != null || webUri.getFragment() != null ||
            (webUri.getPath() != null && !webUri.getPath().isEmpty())) {
            throw new IllegalArgumentException("web.url must be an HTTP(S) origin without path or credentials");
        }
        if (webUri.getScheme().equals("http") && !java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(webUri.getHost())) {
            throw new IllegalArgumentException("web.url: use HTTPS for remote servers");
        }
        return new DesktopConfig(value, web);
    }
}
