package vn.shrimple.desktop;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class VoiceNote {
    private static final int SAMPLE_RATE = 16000;
    private static final int MAX_BYTES = SAMPLE_RATE * 2 * 60;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

    private VoiceNote() { }
    static void record(Component parent, Consumer<Path> onSend) { new Recorder(parent, onSend).setVisible(true); }

    private static final class Recorder extends JDialog {
        private final Consumer<Path> onSend;
        private final AtomicBoolean stop = new AtomicBoolean();
        private final JLabel caption = label("Nhấn Bắt đầu để ghi âm tin nhắn");
        private final JLabel duration = label("00:00");
        private final Meter meter = new Meter();
        private final JPanel preview = panel(new BorderLayout(), PANEL);
        private final JButton record = button("Bắt đầu ghi", this::record);
        private final JButton send = button("Gửi ghi âm", this::send);
        private final Timer timer = new Timer(100, event -> tick());
        private volatile TargetDataLine microphone;
        private volatile int capturedBytes;
        private volatile double level;
        private volatile boolean cancelled;
        private boolean recording, busy;
        private Path recordingFile;
        private AudioPlayer player;

        Recorder(Component parent, Consumer<Path> onSend) {
            super(SwingUtilities.getWindowAncestor(parent), "Ghi âm tin nhắn", Dialog.ModalityType.APPLICATION_MODAL);
            this.onSend = onSend;
            var content = panel(new BorderLayout(0, 20), PANEL);
            content.setBorder(new EmptyBorder(24, 24, 20, 24));
            var heading = panel(new BorderLayout(12, 0), PANEL);
            heading.add(new JLabel(colorIcon("microphone", 40)), BorderLayout.WEST);
            var titles = panel(new GridLayout(0, 1, 0, 5), PANEL);
            var title = label("Tin nhắn thoại");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
            titles.add(title);
            var hint = label("Ghi tối đa 60 giây · nghe thử trước khi gửi");
            hint.setForeground(MUTED);
            hint.setFont(new Font("SansSerif", Font.PLAIN, 12));
            titles.add(hint);
            heading.add(titles, BorderLayout.CENTER);
            content.add(heading, BorderLayout.NORTH);
            var body = panel(new BorderLayout(0, 14), PANEL);
            var visualization = panel(new BorderLayout(0, 8), PANEL);
            duration.setHorizontalAlignment(SwingConstants.CENTER);
            duration.setFont(new Font("SansSerif", Font.BOLD, 36));
            visualization.add(duration, BorderLayout.NORTH);
            meter.setPreferredSize(new Dimension(400, 64));
            visualization.add(meter, BorderLayout.CENTER);
            caption.setForeground(MUTED);
            caption.setFont(new Font("SansSerif", Font.PLAIN, 12));
            caption.setHorizontalAlignment(SwingConstants.CENTER);
            visualization.add(caption, BorderLayout.SOUTH);
            body.add(visualization, BorderLayout.NORTH);
            preview.setVisible(false);
            body.add(preview, BorderLayout.CENTER);
            content.add(body, BorderLayout.CENTER);
            var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
            actions.add(button("Hủy", this::dispose));
            record.setFont(new Font("SansSerif", Font.BOLD, 13));
            send.setFont(new Font("SansSerif", Font.BOLD, 13));
            actions.add(record);
            send.setBackground(ACCENT);
            send.setForeground(Color.WHITE);
            send.setEnabled(false);
            actions.add(send);
            content.add(actions, BorderLayout.SOUTH);
            setContentPane(content);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
            addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) { cleanup(); }
            });
            setMinimumSize(new Dimension(470, 340));
            pack();
            setLocationRelativeTo(parent);
            timer.start();
        }

        private void record() {
            if (recording) {
                stopCapture();
                record.setEnabled(false);
                caption.setText("Đang hoàn tất bản ghi…");
                return;
            }
            if (busy || cancelled) return;
            discardPreview();
            preview.setVisible(false);
            meter.clear();
            capturedBytes = 0;
            level = 0;
            stop.set(false);
            busy = recording = true;
            record.setText("Dừng ghi");
            send.setEnabled(false);
            caption.setText("Đang mở micro…");
            async(this::capture, file -> {
                busy = recording = false;
                record.setEnabled(true);
                record.setText("Ghi lại");
                if (cancelled) { delete(file); return; }
                recordingFile = file;
                caption.setText("Bản ghi đã sẵn sàng · nghe thử hoặc ghi lại");
                player = new AudioPlayer(file.toUri().toString(), false);
                preview.removeAll();
                preview.add(player, BorderLayout.CENTER);
                preview.setVisible(true);
                send.setEnabled(true);
                pack();
            }, error -> {
                busy = recording = false;
                record.setEnabled(true);
                record.setText("Thử lại");
                if (!cancelled) {
                    caption.setText(capturedBytes > 0 && capturedBytes < SAMPLE_RATE / 2
                        ? "Bản ghi quá ngắn. Hãy ghi lại ít nhất một giây."
                        : "Không ghi được. Kiểm tra micro và quyền micro trong Windows.");
                    caption.setToolTipText(error.getMessage());
                }
            });
        }

        private Path capture() throws Exception {
            var recorded = new ByteArrayOutputStream();
            try (TargetDataLine line = AudioSystem.getTargetDataLine(FORMAT)) {
                microphone = line;
                if (stop.get()) throw new java.io.IOException("Đã hủy ghi âm.");
                line.open(FORMAT);
                if (stop.get()) throw new java.io.IOException("Đã hủy ghi âm.");
                line.start();
                SwingUtilities.invokeLater(() -> {
                    if (!cancelled && !stop.get()) caption.setText("Đang ghi âm · nhấn Dừng khi hoàn tất");
                });
                byte[] buffer = new byte[640];
                while (!stop.get() && recorded.size() < MAX_BYTES) {
                    int read;
                    try { read = line.read(buffer, 0, Math.min(buffer.length, MAX_BYTES - recorded.size())); }
                    catch (IllegalStateException error) { if (stop.get()) break; else throw error; }
                    if (read <= 0) break;
                    recorded.write(buffer, 0, read);
                    capturedBytes = recorded.size();
                    double sum = 0;
                    for (int index = 0; index + 1 < read; index += 2) {
                        short sample = (short) ((buffer[index] & 0xff) | (buffer[index + 1] << 8));
                        sum += (double) sample * sample;
                    }
                    level = Math.min(1, Math.sqrt(sum / Math.max(1, read / 2)) / 8000d);
                }
            } finally { microphone = null; }
            if (cancelled) throw new java.io.IOException("Đã hủy ghi âm.");
            byte[] samples = recorded.toByteArray();
            if (samples.length < SAMPLE_RATE / 2) throw new java.io.IOException("Bản ghi quá ngắn.");
            return save(samples);
        }

        private void tick() {
            duration.setText(AudioPlayer.time(capturedBytes / (SAMPLE_RATE * 2d)));
            if (recording) meter.push(level);
        }

        private void stopCapture() {
            stop.set(true);
            TargetDataLine line = microphone;
            if (line != null) java.util.concurrent.CompletableFuture.runAsync(() -> { line.stop(); line.close(); });
        }

        private void send() {
            if (recordingFile == null || busy) return;
            Path sent = recordingFile;
            recordingFile = null; // The upload flow now owns and deletes this file.
            AudioPlayer previous = player;
            player = null;
            dispose();
            if (previous != null) previous.close(() -> onSend.accept(sent));
            else onSend.accept(sent);
        }

        private void discardPreview() {
            Path previous = recordingFile;
            recordingFile = null;
            if (player != null) { player.close(() -> delete(previous)); player = null; }
            else delete(previous);
            preview.removeAll();
        }

        private void cleanup() {
            cancelled = true;
            timer.stop();
            stopCapture();
            discardPreview();
        }
    }

    private static final class Meter extends JComponent {
        private final double[] values = new double[40];
        void clear() { java.util.Arrays.fill(values, 0); repaint(); }
        void push(double value) {
            System.arraycopy(values, 1, values, 0, values.length - 1);
            values[values.length - 1] = value;
            repaint();
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D drawing = (Graphics2D) graphics.create();
            drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double step = (double) getWidth() / values.length;
            for (int index = 0; index < values.length; index++) {
                int height = Math.max(4, (int) (values[index] * (getHeight() - 8)));
                drawing.setColor(values[index] > .02 ? ACCENT : BORDER);
                drawing.fillRoundRect((int) (index * step), (getHeight() - height) / 2,
                    Math.max(2, (int) step - 4), height, 4, 4);
            }
            drawing.dispose();
        }
    }

    private static void delete(Path file) {
        if (file == null) return;
        try { Files.deleteIfExists(file); }
        catch (java.io.IOException error) { file.toFile().deleteOnExit(); }
    }

    private static Path save(byte[] samples) throws Exception {
        Path file = Files.createTempFile("shrimple-voice-", ".wav");
        try (var audio = new AudioInputStream(new ByteArrayInputStream(samples), FORMAT, samples.length / FORMAT.getFrameSize())) {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, file.toFile());
            return file;
        } catch (Exception error) { delete(file); throw error; }
    }
}
