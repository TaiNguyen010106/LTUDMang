package vn.shrimple.desktop;

import java.awt.Component;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.sound.sampled.*;
import javax.swing.*;
import static vn.shrimple.desktop.DesktopUi.*;

final class VoiceNote {
    private static final int SAMPLE_RATE = 16000;
    private static final int MAX_BYTES = SAMPLE_RATE * 2 * 60;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

    private VoiceNote() { }

    static void record(Component parent, Consumer<Path> onSend) {
        var dialog = new JDialog(SwingUtilities.getWindowAncestor(parent), "Tin nhắn thoại", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        var stop = new AtomicBoolean();
        var send = new AtomicBoolean();
        var caption = label("Đang mở micro…");
        var done = button("Dừng và gửi", () -> {
            send.set(true);
            stop.set(true);
            dialog.dispose();
        });
        done.setEnabled(false);
        var cancel = button("Hủy", () -> dialog.dispose());
        var pane = panel(new java.awt.BorderLayout(8, 10), PANEL);
        pane.setBorder(javax.swing.BorderFactory.createEmptyBorder(16, 16, 16, 16));
        pane.add(caption, java.awt.BorderLayout.NORTH);
        pane.add(ChatPanel.row(done, cancel), java.awt.BorderLayout.CENTER);
        dialog.setContentPane(pane);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        async(() -> {
            byte[] samples;
            try (TargetDataLine microphone = AudioSystem.getTargetDataLine(FORMAT)) {
                if (stop.get()) return null;
                microphone.open(FORMAT);
                microphone.start();
                SwingUtilities.invokeLater(() -> {
                    caption.setText("Đang ghi âm · tối đa 60 giây");
                    done.setEnabled(true);
                    dialog.pack();
                });
                var recorded = new ByteArrayOutputStream();
                byte[] buffer = new byte[640];
                while (!stop.get() && recorded.size() < MAX_BYTES) {
                    int read = microphone.read(buffer, 0, Math.min(buffer.length, MAX_BYTES - recorded.size()));
                    if (read <= 0) break;
                    recorded.write(buffer, 0, read);
                }
                samples = recorded.toByteArray();
            }
            return samples;
        }, samples -> {
            if (samples == null || samples.length == 0) return;
            boolean shouldSend = send.get();
            if (!stop.get() && dialog.isDisplayable()) {
                dialog.dispose();
                shouldSend = DesktopUi.confirm(parent, "Đã dừng ghi âm. Gửi đoạn ghi âm này?");
            }
            if (!shouldSend) return;
            async(() -> save(samples), onSend, error -> DesktopUi.error(parent, error));
        }, error -> {
            if (dialog.isDisplayable()) {
                dialog.dispose();
                DesktopUi.error(parent, error);
            }
        });
        dialog.setVisible(true);
        stop.set(true);
    }

    private static Path save(byte[] samples) throws Exception {
        Path file = Files.createTempFile("shrimple-voice-", ".wav");
        try (var audio = new AudioInputStream(new ByteArrayInputStream(samples), FORMAT, samples.length / FORMAT.getFrameSize())) {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, file.toFile());
            return file;
        } catch (Exception error) {
            Files.deleteIfExists(file);
            throw error;
        }
    }
}
