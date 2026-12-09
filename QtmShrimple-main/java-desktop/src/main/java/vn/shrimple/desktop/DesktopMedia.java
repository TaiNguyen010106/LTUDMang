package vn.shrimple.desktop;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

final class DesktopMedia {
    private static final Pattern INLINE_IMAGE = Pattern.compile(
        "^data:image/(png|jpeg|gif|bmp);base64,([A-Za-z0-9+/]*={0,2})$", Pattern.CASE_INSENSITIVE);

    private DesktopMedia() { }

    static String inlineImage(Path file, long maxBytes) throws IOException {
        long length = Files.size(file);
        if (length > maxBytes) throw new IOException("Ảnh vượt quá giới hạn gửi " + (maxBytes / 1024 / 1024) + " MiB.");
        String extension = file.getFileName().toString().toLowerCase(Locale.ROOT);
        String mime = switch (extension.substring(extension.lastIndexOf('.') + 1)) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            default -> throw new IOException("Gửi ảnh trực tiếp hiện hỗ trợ PNG, JPEG, GIF hoặc BMP.");
        };
        byte[] bytes = Files.readAllBytes(file);
        if (readImage(bytes) == null) throw new IOException("Tệp đã chọn không phải ảnh hợp lệ.");
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    static boolean isInlineImageUrl(String value) {
        return value != null && value.startsWith("data:image/");
    }

    static boolean isInlineImage(String value) {
        return value != null && INLINE_IMAGE.matcher(value).matches();
    }

    static URI resolve(String baseUrl, String rawUrl) throws IOException {
        try {
            URI reference = URI.create(rawUrl.strip());
            URI base = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
            URI resolved = reference.isAbsolute() ? reference : base.resolve(reference);
            if (resolved.getHost() == null || resolved.getUserInfo() != null ||
                !("https".equalsIgnoreCase(resolved.getScheme()) || "http".equalsIgnoreCase(resolved.getScheme()))) {
                throw new IOException("Liên kết media không hợp lệ.");
            }
            String apiHost = base.getHost();
            String mediaHost = resolved.getHost().toLowerCase(java.util.Locale.ROOT);
            if (apiHost == null || (!mediaHost.equalsIgnoreCase(apiHost) && !mediaHost.endsWith(".cloudinary.com"))) {
                throw new IOException("Media phải đến từ Shrimple hoặc Cloudinary.");
            }
            return resolved;
        } catch (IllegalArgumentException error) {
            throw new IOException("Liên kết media không hợp lệ.", error);
        }
    }

    static URI audioPlaybackUri(String baseUrl, String rawUrl) throws IOException {
        URI source = resolve(baseUrl, rawUrl);
        String path = source.getRawPath();
        // Browser voice notes commonly use WebM/Opus, which the native player cannot decode.
        // Cloudinary can supply an MP3 rendition of the same uploaded audio.
        if (source.getHost().toLowerCase(Locale.ROOT).endsWith(".cloudinary.com") && path != null &&
            path.contains("/video/upload/") && path.toLowerCase(Locale.ROOT).matches(".*\\.(webm|ogg|opus|flac)$")) {
            String transformed = path.replaceFirst("/video/upload/", "/video/upload/f_mp3/")
                .replaceFirst("\\.[^/.]+$", ".mp3");
            return URI.create(source.getScheme() + "://" + source.getRawAuthority() + transformed +
                (source.getRawQuery() == null ? "" : "?" + source.getRawQuery()));
        }
        return source;
    }

    static BufferedImage preview(String baseUrl, String rawUrl, boolean video, int maxBytes) throws IOException {
        if (isInlineImage(rawUrl)) return decodeInlineImage(rawUrl, maxBytes);
        URI source = resolve(baseUrl, rawUrl);
        List<URI> candidates = previewUris(source, video);
        IOException lastError = null;
        for (URI candidate : candidates) {
            try {
                byte[] bytes = read(candidate, maxBytes, "image/*");
                BufferedImage image = readImage(bytes);
                if (image != null) return image;
                lastError = new IOException("Định dạng ảnh không được hỗ trợ.");
            } catch (IOException error) {
                lastError = error;
            }
        }
        if (lastError != null) throw lastError;
        throw new IOException(video ? "Không thể tạo ảnh xem trước cho video này." : "Không thể đọc ảnh này.");
    }

    static void download(String baseUrl, String rawUrl, Path destination, long maxBytes) throws IOException {
        if (isInlineImage(rawUrl)) {
            byte[] bytes = decodeInlineImageBytes(rawUrl, maxBytes);
            Path parent = destination.toAbsolutePath().getParent();
            if (parent == null) throw new IOException("Thư mục lưu tệp không hợp lệ.");
            Path temporary = Files.createTempFile(parent, "shrimple-download-", ".tmp");
            boolean moved = false;
            try {
                Files.write(temporary, bytes);
                moveIntoPlace(temporary, destination);
                moved = true;
            } finally {
                if (!moved) Files.deleteIfExists(temporary);
            }
            return;
        }
        URI source = resolve(baseUrl, rawUrl);
        Path parent = destination.toAbsolutePath().getParent();
        if (parent == null) throw new IOException("Thư mục lưu tệp không hợp lệ.");
        Path temporary = Files.createTempFile(parent, "shrimple-download-", ".tmp");
        boolean moved = false;
        try {
            URLConnection connection = open(source, "*/*");
            long length = connection.getContentLengthLong();
            if (length > maxBytes) throw new IOException("Tệp vượt quá giới hạn tải xuống.");
            try (InputStream input = connection.getInputStream();
                 var output = Files.newOutputStream(temporary)) {
                byte[] buffer = new byte[8192];
                long total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > maxBytes) throw new IOException("Tệp vượt quá giới hạn tải xuống.");
                    output.write(buffer, 0, count);
                }
            }
            moveIntoPlace(temporary, destination);
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }

    private static BufferedImage decodeInlineImage(String value, int maxBytes) throws IOException {
        byte[] bytes = decodeInlineImageBytes(value, maxBytes);
        BufferedImage image = readImage(bytes);
        if (image == null) throw new IOException("Định dạng ảnh trong tin nhắn không được hỗ trợ.");
        return image;
    }

    private static byte[] decodeInlineImageBytes(String value, long maxBytes) throws IOException {
        var matcher = INLINE_IMAGE.matcher(value);
        if (!matcher.matches()) throw new IOException("Dữ liệu ảnh trong tin nhắn không hợp lệ.");
        long maxEncodedLength = ((maxBytes + 2) / 3) * 4 + 64;
        if (value.length() > maxEncodedLength) throw new IOException("Ảnh vượt quá giới hạn cho phép.");
        try {
            byte[] bytes = Base64.getDecoder().decode(matcher.group(2));
            if (bytes.length > maxBytes) throw new IOException("Ảnh vượt quá giới hạn cho phép.");
            return bytes;
        } catch (IllegalArgumentException error) {
            throw new IOException("Dữ liệu ảnh trong tin nhắn không hợp lệ.", error);
        }
    }

    private static BufferedImage readImage(byte[] bytes) throws IOException {
        try (var input = ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return null;
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if ((long) width * height > 20_000_000) throw new IOException("Kích thước ảnh vượt quá giới hạn xem trước.");
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static void moveIntoPlace(Path temporary, Path destination) throws IOException {
        try {
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException error) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static List<URI> previewUris(URI source, boolean video) {
        List<URI> candidates = new ArrayList<>();
        URI transformed = cloudinaryPreview(source, video);
        if (transformed != null) candidates.add(transformed);
        if (!video) candidates.add(source);
        return candidates;
    }

    private static URI cloudinaryPreview(URI source, boolean video) {
        String host = source.getHost();
        String path = source.getRawPath();
        if (host == null || !host.toLowerCase(java.util.Locale.ROOT).endsWith(".cloudinary.com") ||
            path == null || !(path.contains("/image/upload/") || path.contains("/video/upload/"))) return null;
        String transformation = video ? "so_0,f_jpg/" : "f_jpg/";
        String transformedPath = path.replaceFirst("/upload/", "/upload/" + transformation);
        StringBuilder value = new StringBuilder(source.getScheme()).append("://").append(source.getRawAuthority()).append(transformedPath);
        if (source.getRawQuery() != null) value.append('?').append(source.getRawQuery());
        if (source.getRawFragment() != null) value.append('#').append(source.getRawFragment());
        return URI.create(value.toString());
    }

    private static byte[] read(URI uri, int maxBytes, String accept) throws IOException {
        URLConnection connection = open(uri, accept);
        long length = connection.getContentLengthLong();
        if (length > maxBytes) throw new IOException("Media vượt quá giới hạn xem trước.");
        try (InputStream input = connection.getInputStream(); var output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) throw new IOException("Media vượt quá giới hạn xem trước.");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static URLConnection open(URI uri, String accept) throws IOException {
        URLConnection connection = uri.toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept", accept);
        connection.setRequestProperty("User-Agent", "ShrimpleDesktop/1.0");
        connection.setUseCaches(true);
        if (connection instanceof HttpURLConnection http) {
            int status = http.getResponseCode();
            if (status < 200 || status >= 300) {
                http.disconnect();
                throw new IOException("Máy chủ media trả HTTP " + status + ".");
            }
        }
        return connection;
    }
}
