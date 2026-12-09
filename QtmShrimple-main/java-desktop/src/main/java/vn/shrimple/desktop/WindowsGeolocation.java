package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;

/** One-shot Windows Location API access through the .NET Framework installed with Windows PowerShell. */
final class WindowsGeolocation {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final String SCRIPT = """
        $ErrorActionPreference = 'Stop'
        $ProgressPreference = 'SilentlyContinue'
        [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
        $watcher = $null
        try {
            Add-Type -AssemblyName System.Device
            $watcher = New-Object System.Device.Location.GeoCoordinateWatcher ([System.Device.Location.GeoPositionAccuracy]::High)
            $timer = [Diagnostics.Stopwatch]::StartNew()
            $watcher.Start($false)
            $result = $null
            while ($timer.Elapsed.TotalSeconds -lt 25) {
                if ($watcher.Permission -eq [System.Device.Location.GeoPositionPermission]::Denied) {
                    $result = @{status='permission_denied'}
                    break
                }
                if ($watcher.Status -eq [System.Device.Location.GeoPositionStatus]::Disabled) {
                    $result = @{status='disabled'}
                    break
                }
                $position = $watcher.Position
                $point = $position.Location
                if (-not $point.IsUnknown -and ([DateTimeOffset]::UtcNow - $position.Timestamp).TotalSeconds -le 120) {
                    $accuracy = $null
                    if (-not [double]::IsNaN($point.HorizontalAccuracy) -and -not [double]::IsInfinity($point.HorizontalAccuracy)) {
                        $accuracy = $point.HorizontalAccuracy
                    }
                    $result = @{status='ok'; latitude=$point.Latitude; longitude=$point.Longitude;
                        accuracy=$accuracy; epochMillis=$position.Timestamp.ToUnixTimeMilliseconds()}
                    break
                }
                Start-Sleep -Milliseconds 150
            }
            if ($null -eq $result) { $result = @{status='no_data'} }
            $result | ConvertTo-Json -Compress
        } catch [System.UnauthorizedAccessException] {
            @{status='permission_denied'} | ConvertTo-Json -Compress
        } catch {
            @{status='unavailable'} | ConvertTo-Json -Compress
        } finally {
            if ($null -ne $watcher) { $watcher.Stop(); $watcher.Dispose() }
        }
        """;

    record Coordinates(double latitude, double longitude, Double accuracyMeters, Instant measuredAt) {
        Coordinates {
            if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || Math.abs(latitude) > 90 || Math.abs(longitude) > 180)
                throw new IllegalArgumentException("Tọa độ Windows trả về không hợp lệ.");
            if (accuracyMeters != null && (!Double.isFinite(accuracyMeters) || accuracyMeters < 0))
                throw new IllegalArgumentException("Độ chính xác vị trí không hợp lệ.");
            java.util.Objects.requireNonNull(measuredAt);
        }
    }

    @FunctionalInterface interface ProcessStarter { Process start() throws IOException; }

    static final class Request implements AutoCloseable {
        private final ProcessStarter starter;
        private final Duration timeout;
        private volatile Process process;
        private volatile boolean closed;

        Request() { this(WindowsGeolocation::startProvider, Duration.ofSeconds(35)); }
        Request(ProcessStarter starter, Duration timeout) { this.starter = starter; this.timeout = timeout; }

        Coordinates get() throws IOException, InterruptedException {
            if (closed) throw new CancellationException();
            Process started = starter.start();
            process = started;
            try {
                long deadline = System.nanoTime() + timeout.toNanos();
                while (true) {
                    if (closed) throw new CancellationException();
                    if (started.waitFor(100, TimeUnit.MILLISECONDS)) break;
                    if (System.nanoTime() >= deadline) throw new IOException("Hết thời gian chờ Windows định vị. Hãy kiểm tra dịch vụ vị trí rồi thử lại.");
                }
                if (closed) throw new CancellationException();
                if (started.exitValue() != 0) throw new IOException("Không khởi chạy được dịch vụ định vị Windows. Kiểm tra Windows PowerShell và quyền chạy ứng dụng.");
                byte[] output = started.getInputStream().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (output.length > MAX_RESPONSE_BYTES) throw new IOException("Phản hồi định vị Windows không hợp lệ.");
                return parseResponse(new String(output, StandardCharsets.UTF_8), Instant.now());
            } finally {
                if (started.isAlive()) started.destroyForcibly();
                started.getInputStream().close();
                started.getErrorStream().close();
                started.getOutputStream().close();
                process = null;
            }
        }

        @Override public void close() {
            closed = true;
            Process current = process;
            if (current != null && current.isAlive()) current.destroyForcibly();
        }
    }

    private WindowsGeolocation() { }

    private static Process startProvider() throws IOException {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows"))
            throw new IOException("Tự lấy vị trí hiện chỉ hỗ trợ Windows.");
        Path executable = windowsDirectory().resolve("System32/WindowsPowerShell/v1.0/powershell.exe");
        if (!Files.isRegularFile(executable)) throw new IOException("Không tìm thấy Windows PowerShell để truy cập dịch vụ vị trí.");
        String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        return new ProcessBuilder(executable.toString(), "-NoLogo", "-NoProfile", "-NonInteractive", "-STA",
            "-WindowStyle", "Hidden", "-EncodedCommand", encoded).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    static void openSettings() throws IOException {
        Path explorer = windowsDirectory().resolve("explorer.exe");
        new ProcessBuilder(explorer.toString(), "ms-settings:privacy-location").start();
    }

    private static Path windowsDirectory() throws IOException {
        String root = System.getenv("SystemRoot");
        if (root == null || root.isBlank()) throw new IOException("Không tìm thấy thư mục Windows.");
        return Path.of(root);
    }

    static Coordinates parseResponse(String output, Instant now) throws IOException {
        JsonNode payload;
        try { payload = JSON.readTree(output.strip().replace("\uFEFF", "")); }
        catch (IOException error) { throw new IOException("Không đọc được phản hồi định vị Windows."); }
        if (payload == null || !payload.isObject()) throw new IOException("Phản hồi định vị Windows không hợp lệ.");
        String state = payload.path("status").asText();
        if (!"ok".equals(state)) throw new IOException(switch (state) {
            case "permission_denied" -> "Windows chưa cấp quyền vị trí. Bật quyền vị trí cho ứng dụng desktop trong Cài đặt vị trí rồi thử lại.";
            case "disabled" -> "Dịch vụ vị trí Windows đang tắt hoặc bị chính sách máy chặn. Mở Cài đặt vị trí để kiểm tra.";
            case "no_data" -> "Windows chưa xác định được vị trí mới trên máy này. Kiểm tra dịch vụ vị trí, kết nối và thử lại.";
            default -> "Không truy cập được dịch vụ định vị Windows trên máy này.";
        });
        if (!payload.path("latitude").isNumber() || !payload.path("longitude").isNumber() || !payload.path("epochMillis").isIntegralNumber())
            throw new IOException("Windows trả về vị trí thiếu tọa độ hoặc thời gian đo.");
        JsonNode accuracy = payload.path("accuracy");
        if (!accuracy.isMissingNode() && !accuracy.isNull() && !accuracy.isNumber())
            throw new IOException("Windows trả về độ chính xác không hợp lệ.");
        try {
            Instant measuredAt = Instant.ofEpochMilli(payload.path("epochMillis").longValue());
            if (measuredAt.isBefore(now.minusSeconds(120)) || measuredAt.isAfter(now.plusSeconds(30)))
                throw new IOException("Vị trí Windows trả về đã cũ. Hãy lấy lại vị trí trước khi gửi.");
            return new Coordinates(payload.path("latitude").doubleValue(), payload.path("longitude").doubleValue(),
                accuracy.isNumber() ? accuracy.doubleValue() : null, measuredAt);
        } catch (IllegalArgumentException error) { throw new IOException("Windows trả về tọa độ không hợp lệ."); }
    }
}
