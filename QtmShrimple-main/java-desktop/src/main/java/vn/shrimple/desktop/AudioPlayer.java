package vn.shrimple.desktop;

import java.awt.*;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

/** Swing controls over the native media engine; no browser or WebView. */
final class AudioPlayer extends JPanel implements AutoCloseable {
    private final JButton play = button("Phát", this::toggle);
    private final JSlider progress = new JSlider(0, 1000, 0);
    private final JLabel clock = label("00:00 / 00:00");
    private final JLabel status = label("Đang tải âm thanh…");
    private final Timer timer = new Timer(200, event -> updateProgress());
    private volatile boolean closed, playing, ready, loadFailed;
    private final long loadStarted = System.nanoTime();
    private volatile double position, total;
    private boolean updating;
    private MediaPlayer player; // JavaFX thread only

    AudioPlayer(String source, boolean autoPlay) {
        super(new BorderLayout(12, 12));
        setBackground(PANEL);
        setBorder(new EmptyBorder(14, 14, 14, 14));
        play.setPreferredSize(new Dimension(98, 44));
        play.setFont(new Font("SansSerif", Font.BOLD, 13));
        play.setBackground(ACCENT);
        play.setForeground(Color.WHITE);
        play.setEnabled(false);
        progress.setOpaque(false);
        progress.setForeground(ACCENT);
        progress.setEnabled(false);
        progress.getAccessibleContext().setAccessibleName("Vị trí phát âm thanh");
        progress.addChangeListener(event -> {
            if (!updating && !progress.getValueIsAdjusting() && total > 0) {
                double seconds = total * progress.getValue() / 1000d;
                Platform.runLater(() -> { if (!closed && player != null) player.seek(Duration.seconds(seconds)); });
            }
        });
        var timeline = panel(new BorderLayout(0, 4), PANEL);
        timeline.add(progress, BorderLayout.CENTER);
        clock.setForeground(MUTED);
        clock.setFont(new Font("SansSerif", Font.PLAIN, 12));
        timeline.add(clock, BorderLayout.SOUTH);
        var playbackAction = panel(new GridBagLayout(), PANEL);
        playbackAction.add(play);
        add(playbackAction, BorderLayout.WEST);
        add(timeline, BorderLayout.CENTER);
        status.setForeground(MUTED);
        status.setFont(new Font("SansSerif", Font.PLAIN, 11));
        add(status, BorderLayout.SOUTH);
        try {
            new JFXPanel(); // Initialize the JavaFX runtime once, including when no video has been opened.
            Platform.setImplicitExit(false);
            Platform.runLater(() -> initialize(source, autoPlay));
            timer.start();
        } catch (RuntimeException | LinkageError error) {
            failed();
        }
    }

    private void initialize(String source, boolean autoPlay) {
        if (closed) return;
        try {
            Media media = new Media(source);
            media.setOnError(this::failed);
            MediaPlayer created = new MediaPlayer(media);
            player = created;
            created.setOnError(this::failed);
            created.currentTimeProperty().addListener((observable, before, after) -> position = after.toSeconds());
            created.setOnPlaying(() -> playing = true);
            created.setOnPaused(() -> playing = false);
            created.setOnEndOfMedia(() -> {
                playing = false;
                created.pause();
                created.seek(Duration.ZERO);
            });
            created.setOnReady(() -> {
                if (closed || loadFailed) return;
                ready = true;
                total = created.getTotalDuration().toSeconds();
                SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    play.setEnabled(true);
                    progress.setEnabled(Double.isFinite(total) && total > 0);
                    status.setText("Nhấn Phát để nghe · kéo thanh để tua");
                });
                if (autoPlay) created.play();
            });
        } catch (RuntimeException error) {
            failed();
        }
    }

    private void toggle() {
        Platform.runLater(() -> {
            if (closed || player == null) return;
            if (playing) player.pause();
            else player.play();
        });
    }

    private void updateProgress() {
        if (!ready && !loadFailed && System.nanoTime() - loadStarted > 20_000_000_000L) {
            failed();
            return;
        }
        updating = true;
        if (!progress.getValueIsAdjusting() && total > 0 && Double.isFinite(total))
            progress.setValue((int) Math.round(position * 1000 / total));
        updating = false;
        clock.setText(time(position) + " / " + time(total));
        play.setText(playing ? "Tạm dừng" : "Phát");
    }

    private void failed() {
        if (closed || loadFailed) return;
        loadFailed = true;
        SwingUtilities.invokeLater(() -> {
            if (closed) return;
            timer.stop();
            play.setEnabled(false);
            progress.setEnabled(false);
            status.setForeground(new Color(244, 128, 120));
            status.setText("Không phát được âm thanh. Hãy tải lại hoặc thử tệp WAV / MP3 / M4A.");
        });
        try {
            Platform.runLater(() -> {
                if (player != null) { player.dispose(); player = null; }
            });
        } catch (IllegalStateException error) { /* Runtime initialization failed; no player to dispose. */ }
    }

    static String time(double seconds) {
        int value = Double.isFinite(seconds) ? Math.max(0, (int) seconds) : 0;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", value / 60, value % 60);
    }

    @Override public void close() { close(() -> { }); }

    void close(Runnable afterClose) {
        if (closed) { afterClose.run(); return; }
        closed = true;
        timer.stop();
        try {
            Platform.runLater(() -> {
                try {
                    if (player != null) { player.dispose(); player = null; }
                } finally { SwingUtilities.invokeLater(afterClose); }
            });
        } catch (IllegalStateException error) { afterClose.run(); }
    }
}
