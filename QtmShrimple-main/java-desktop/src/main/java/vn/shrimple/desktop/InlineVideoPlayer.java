package vn.shrimple.desktop;

import java.awt.Color;
import java.awt.BorderLayout;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

final class InlineVideoPlayer extends JPanel {
    private final JFXPanel fxPanel = new JFXPanel();
    private final Runnable onReady;
    private final Consumer<String> onError;
    private final AtomicBoolean errorReported = new AtomicBoolean();
    private volatile boolean disposed;
    private volatile boolean shouldPlay = true;
    private volatile boolean muted = true;
    private MediaPlayer player;

    InlineVideoPlayer(String url, Runnable onReady, Consumer<String> onError) {
        super(new BorderLayout());
        this.onReady = onReady;
        this.onError = onError;
        setBackground(Color.BLACK);
        fxPanel.setBackground(Color.BLACK);
        add(fxPanel, BorderLayout.CENTER);

        Platform.runLater(() -> initialize(url));
    }

    private void initialize(String url) {
        if (disposed) return;
        try {
            Media media = new Media(url);
            media.setOnError(() -> reportError());
            MediaPlayer created = new MediaPlayer(media);
            player = created;
            created.setMute(muted);
            created.setCycleCount(MediaPlayer.INDEFINITE);
            created.setOnReady(() -> {
                if (shouldPlay) created.play();
                SwingUtilities.invokeLater(() -> {
                    if (!disposed) this.onReady.run();
                });
            });
            created.setOnError(this::reportError);

            var view = new MediaView(created);
            view.setPreserveRatio(true);
            var root = new StackPane(view);
            root.setStyle("-fx-background-color: #000000;");
            view.fitWidthProperty().bind(root.widthProperty());
            view.fitHeightProperty().bind(root.heightProperty());
            fxPanel.setScene(new Scene(root, javafx.scene.paint.Color.BLACK));
        } catch (RuntimeException error) {
            reportError();
        }
    }

    void setMuted(boolean value) {
        muted = value;
        Platform.runLater(() -> {
            if (!disposed && player != null) player.setMute(value);
        });
    }

    void setPlaying(boolean value) {
        shouldPlay = value;
        Platform.runLater(() -> {
            if (disposed || player == null) return;
            if (value) player.play();
            else player.pause();
        });
    }

    void close() {
        if (disposed) return;
        disposed = true;
        Platform.runLater(() -> {
            if (player != null) {
                player.stop();
                player.dispose();
                player = null;
            }
            fxPanel.setScene(null);
        });
    }

    private void reportError() {
        if (disposed || !errorReported.compareAndSet(false, true)) return;
        SwingUtilities.invokeLater(() -> {
            if (!disposed) onError.accept("Không phát được video. Hãy thử video khác hoặc kiểm tra kết nối.");
        });
    }
}
