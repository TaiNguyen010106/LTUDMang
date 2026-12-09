package vn.shrimple.desktop;

import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DesktopMediaTest {
    @TempDir Path temp;

    @Test void resolvesRelativeMediaAgainstApiOrigin() throws Exception {
        assertEquals("http://127.0.0.1:5001/uploads/image.png",
            DesktopMedia.resolve("http://127.0.0.1:5001", "/uploads/image.png").toString());
        assertThrows(java.io.IOException.class,
            () -> DesktopMedia.resolve("https://example.test", "file:///secret.txt"));
        assertThrows(java.io.IOException.class,
            () -> DesktopMedia.resolve("https://api.shrimple.test", "http://127.0.0.1:8080/admin"));
        assertEquals("https://res.cloudinary.com/demo/image/upload/a.jpg",
            DesktopMedia.resolve("https://api.shrimple.test", "https://res.cloudinary.com/demo/image/upload/a.jpg").toString());
    }

    @Test void previewsHttpImageAndRejectsOversizedResponse() throws Exception {
        var image = new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        byte[] png = bytes.toByteArray();
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/image.png", exchange -> {
                requests.incrementAndGet();
                exchange.getResponseHeaders().add("Content-Type", "image/png");
                exchange.sendResponseHeaders(200, png.length);
                exchange.getResponseBody().write(png);
                exchange.close();
            });
            server.createContext("/large.png", exchange -> {
                exchange.sendResponseHeaders(200, 4096);
                exchange.getResponseBody().write(new byte[4096]);
                exchange.close();
            });
            server.start();
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var preview = DesktopMedia.preview(base, "/image.png", false, 1024);
            assertEquals(12, preview.getWidth());
            assertEquals(8, preview.getHeight());
            assertEquals(1, requests.get());
            assertThrows(java.io.IOException.class, () -> DesktopMedia.preview(base, "/large.png", false, 32));
        } finally {
            server.stop(0);
        }
    }

    @Test void encodesInlineImagesForChatPreviewAndDownload() throws Exception {
        var image = new BufferedImage(12, 8, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        byte[] png = bytes.toByteArray();
        Path source = temp.resolve("chat-image.png");
        Files.write(source, png);

        String inline = DesktopMedia.inlineImage(source, png.length);
        assertTrue(DesktopMedia.isInlineImageUrl(inline));
        assertTrue(DesktopMedia.isInlineImage(inline));
        var preview = DesktopMedia.preview("http://127.0.0.1:5001", inline, false, png.length);
        assertEquals(12, preview.getWidth());
        assertEquals(8, preview.getHeight());

        Path target = temp.resolve("downloaded-image.png");
        DesktopMedia.download("http://127.0.0.1:5001", inline, target, png.length);
        assertArrayEquals(png, Files.readAllBytes(target));
        assertThrows(java.io.IOException.class, () -> DesktopMedia.inlineImage(source, png.length - 1));
    }

    @Test void downloadsFileAtomicallyAndLeavesExistingTargetOnLimitFailure() throws Exception {
        byte[] payload = "media-content".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/media.bin", exchange -> {
                exchange.sendResponseHeaders(200, payload.length);
                exchange.getResponseBody().write(payload);
                exchange.close();
            });
            server.start();
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            Path target = temp.resolve("saved.bin");
            Files.writeString(target, "keep-me");
            assertThrows(java.io.IOException.class, () -> DesktopMedia.download(base, "/media.bin", target, 4));
            assertEquals("keep-me", Files.readString(target));
            DesktopMedia.download(base, "/media.bin", target, 128);
            assertArrayEquals(payload, Files.readAllBytes(target));
        } finally {
            server.stop(0);
        }
    }

    @Test void createsJpegThumbnailUrlsForCloudinaryImageAndVideo() throws Exception {
        var image = DesktopMedia.previewUris(java.net.URI.create(
            "https://res.cloudinary.com/demo/image/upload/v123/photos/cat.webp"), false);
        assertEquals("https://res.cloudinary.com/demo/image/upload/f_jpg/v123/photos/cat.webp", image.get(0).toString());
        var video = DesktopMedia.previewUris(java.net.URI.create(
            "https://res.cloudinary.com/demo/video/upload/v123/clips/demo.mp4"), true);
        assertEquals("https://res.cloudinary.com/demo/video/upload/so_0,f_jpg/v123/clips/demo.mp4", video.get(0).toString());
        assertEquals(1, video.size());
    }

    @Test void adaptsBrowserVoiceNotesForNativeAudioWithoutChangingOtherOrigins() throws Exception {
        String base = "https://api.shrimple.test";
        assertEquals("https://res.cloudinary.com/demo/video/upload/f_mp3/v123/voice/note.mp3?version=1",
            DesktopMedia.audioPlaybackUri(base,
                "https://res.cloudinary.com/demo/video/upload/v123/voice/note.webm?version=1").toString());
        assertEquals("https://res.cloudinary.com/demo/video/upload/v123/note.wav",
            DesktopMedia.audioPlaybackUri(base, "https://res.cloudinary.com/demo/video/upload/v123/note.wav").toString());
        assertEquals(base + "/uploads/note.ogg",
            DesktopMedia.audioPlaybackUri(base, "/uploads/note.ogg").toString());
        assertThrows(java.io.IOException.class,
            () -> DesktopMedia.audioPlaybackUri(base, "https://untrusted.test/note.mp3"));
    }
}
