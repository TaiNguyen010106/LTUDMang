package vn.shrimple.desktop;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WindowsGeolocationTest {
    private static final Instant NOW = Instant.parse("2026-12-09T06:00:00Z");
    private static String position(String latitude, String longitude, Instant measuredAt, String accuracy) {
        return "{\"status\":\"ok\",\"latitude\":" + latitude + ",\"longitude\":" + longitude +
            ",\"epochMillis\":" + measuredAt.toEpochMilli() + ",\"accuracy\":" + accuracy + "}";
    }

    @Test void acceptsMeasuredCoordinatesAndOptionalAccuracy() throws Exception {
        var point = WindowsGeolocation.parseResponse(position("90", "-180", NOW, "12.5"), NOW);
        assertEquals(90, point.latitude());
        assertEquals(-180, point.longitude());
        assertEquals(12.5, point.accuracyMeters());
        assertEquals(NOW, point.measuredAt());
        assertNull(WindowsGeolocation.parseResponse(position("0", "0", NOW, "null"), NOW).accuracyMeters());
    }

    @Test void rejectsInvalidMissingOrStalePositions() {
        for (String response : new String[]{position("90.1", "0", NOW, "null"), position("0", "-180.1", NOW, "null"),
            position("\"12\"", "0", NOW, "null"), position("0", "0", NOW, "-1"), position("0", "0", NOW, "\"10\""),
            position("0", "0", NOW.minusSeconds(121), "null"), position("0", "0", NOW.plusSeconds(31), "null"),
            "{\"status\":\"ok\",\"latitude\":0,\"longitude\":0}", "{}", "[]", "", "not JSON"})
            assertThrows(IOException.class, () -> WindowsGeolocation.parseResponse(response, NOW));
    }

    @Test void reportsPermissionAndProviderFailuresWithoutInventingCoordinates() {
        for (String state : new String[]{"permission_denied", "disabled", "no_data", "unavailable"}) {
            IOException error = assertThrows(IOException.class,
                () -> WindowsGeolocation.parseResponse("{\"status\":\"" + state + "\"}", NOW));
            assertFalse(error.getMessage().isBlank());
        }
    }

    @Test void parsesBoundedProcessOutputAndRejectsFailedProcess() throws Exception {
        var completed = new StubProcess(position("1", "2", Instant.now(), "30"), false, 0);
        try (var request = new WindowsGeolocation.Request(() -> completed, Duration.ofSeconds(1))) {
            assertEquals(1, request.get().latitude());
        }
        var tooLarge = new StubProcess("x".repeat(5000), false, 0);
        try (var request = new WindowsGeolocation.Request(() -> tooLarge, Duration.ofSeconds(1))) {
            assertThrows(IOException.class, request::get);
        }
        var failed = new StubProcess("", false, 1);
        try (var request = new WindowsGeolocation.Request(() -> failed, Duration.ofSeconds(1))) {
            assertThrows(IOException.class, request::get);
        }
    }

    @Test void timeoutKillsOnlyThePendingProvider() {
        var hung = new StubProcess("", true, 0);
        try (var request = new WindowsGeolocation.Request(() -> hung, Duration.ofMillis(20))) {
            assertThrows(IOException.class, request::get);
            assertTrue(hung.destroyed);
        }
    }

    @Test void cancellingBeforeStartDoesNotLaunchProvider() {
        var starts = new AtomicInteger();
        var request = new WindowsGeolocation.Request(() -> { starts.incrementAndGet(); return new StubProcess("", true, 0); }, Duration.ofSeconds(1));
        request.close();
        assertThrows(CancellationException.class, request::get);
        assertEquals(0, starts.get());
    }

    @Test void cancellingWhileProcessStartsDiscardsResultAndReleasesProcess() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var started = new StubProcess("", true, 0);
        var pool = Executors.newSingleThreadExecutor();
        try (var request = new WindowsGeolocation.Request(() -> {
            entered.countDown();
            try { if (!release.await(2, TimeUnit.SECONDS)) throw new IOException("Test startup timed out"); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IOException(error); }
            return started;
        }, Duration.ofSeconds(3))) {
            var result = pool.submit(request::get);
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            request.close();
            release.countDown();
            assertInstanceOf(CancellationException.class, assertThrows(ExecutionException.class,
                () -> result.get(2, TimeUnit.SECONDS)).getCause());
            assertTrue(started.destroyed);
        } finally { release.countDown(); pool.shutdownNow(); }
    }

    private static final class StubProcess extends Process {
        private final InputStream output;
        private final int code;
        private volatile boolean alive, destroyed;
        StubProcess(String response, boolean alive, int code) {
            output = new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
            this.alive = alive;
            this.code = code;
        }
        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public InputStream getInputStream() { return output; }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public int waitFor() throws InterruptedException { while (alive) Thread.sleep(5); return code; }
        @Override public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            if (alive) Thread.sleep(Math.max(1, Math.min(5, unit.toMillis(timeout))));
            return !alive;
        }
        @Override public int exitValue() { if (alive) throw new IllegalThreadStateException(); return code; }
        @Override public boolean isAlive() { return alive; }
        @Override public void destroy() { destroyed = true; alive = false; }
        @Override public Process destroyForcibly() { destroy(); return this; }
    }
}
