package vn.shrimple.desktop;

import java.awt.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import static vn.shrimple.desktop.DesktopUi.*;

/** A Swing file picker with local preview and explicit confirmation before uploading. */
final class AttachmentPicker extends JDialog {
    private final JFileChooser chooser = new JFileChooser(new File(System.getProperty("user.home")));
    private final JLabel preview = label("Chọn một tệp để xem trước");
    private final JLabel filename = label("Chưa chọn tệp");
    private final JLabel details = label("Tệp chỉ được gửi khi bạn nhấn Gửi");
    private final JButton approve = button("Gửi tệp", this::approve);
    private final boolean imagesOnly;
    private Path result;
    private SwingWorker<ImageIcon, Void> previewWorker;

    static Path choose(Component parent, boolean imagesOnly) {
        var dialog = new AttachmentPicker(parent, imagesOnly);
        dialog.setVisible(true);
        return dialog.result;
    }

    private AttachmentPicker(Component parent, boolean imagesOnly) {
        super(SwingUtilities.getWindowAncestor(parent), imagesOnly ? "Gửi hình ảnh" : "Gửi tệp đính kèm",
            Dialog.ModalityType.APPLICATION_MODAL);
        this.imagesOnly = imagesOnly;
        var content = panel(new BorderLayout(16, 16), PANEL);
        content.setBorder(new EmptyBorder(20, 20, 18, 20));
        var title = label(imagesOnly ? "Chọn ảnh để gửi" : "Chọn tệp để gửi");
        title.setIcon(colorIcon(imagesOnly ? "image" : "file", 30));
        title.setIconTextGap(12);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        content.add(title, BorderLayout.NORTH);
        chooser.setControlButtonsAreShown(false);
        chooser.setMultiSelectionEnabled(false);
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        var imageFilter = new FileNameExtensionFilter("Hình ảnh (PNG, JPG, GIF, WebP…)",
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "avif");
        chooser.addChoosableFileFilter(imageFilter);
        if (imagesOnly) {
            chooser.setAcceptAllFileFilterUsed(false);
            chooser.setFileFilter(imageFilter);
        } else {
            chooser.addChoosableFileFilter(new FileNameExtensionFilter("Âm thanh", "wav", "mp3", "m4a", "aac", "ogg", "flac", "opus"));
            chooser.setFileFilter(chooser.getAcceptAllFileFilter());
        }
        chooser.setBorder(BorderFactory.createEmptyBorder());
        chooser.addPropertyChangeListener(JFileChooser.SELECTED_FILE_CHANGED_PROPERTY, event -> selectionChanged());
        chooser.addActionListener(event -> {
            if (JFileChooser.APPROVE_SELECTION.equals(event.getActionCommand())) approve();
        });
        style(chooser);
        var locations = panel(new GridLayout(0, 1, 0, 8), PANEL);
        Path userDirectory = Path.of(System.getProperty("user.home"));
        locations.add(location("Thư mục cá nhân", userDirectory.toFile()));
        for (String[] entry : new String[][]{{"Documents", "Tài liệu"}, {"Downloads", "Tải xuống"}, {"Pictures", "Hình ảnh"}, {"Desktop", "Màn hình nền"}}) {
            File directory = userDirectory.resolve(entry[0]).toFile();
            if (directory.isDirectory()) locations.add(location(entry[1], directory));
        }
        var shortcuts = panel(new BorderLayout(), PANEL);
        shortcuts.add(locations, BorderLayout.NORTH);
        content.add(shortcuts, BorderLayout.WEST);
        var browser = panel(new BorderLayout(12, 0), PANEL);
        browser.add(chooser, BorderLayout.CENTER);
        preview.setHorizontalAlignment(SwingConstants.CENTER);
        preview.setVerticalAlignment(SwingConstants.CENTER);
        preview.setForeground(MUTED);
        preview.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(8, 8, 8, 8)));
        preview.setPreferredSize(new Dimension(210, 260));
        browser.add(preview, BorderLayout.EAST);
        content.add(browser, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(12, 0), PANEL);
        var info = panel(new GridLayout(0, 1, 0, 4), PANEL);
        filename.setFont(new Font("SansSerif", Font.BOLD, 13));
        details.setForeground(MUTED);
        details.setFont(new Font("SansSerif", Font.PLAIN, 11));
        info.add(filename);
        info.add(details);
        footer.add(info, BorderLayout.CENTER);
        var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
        actions.add(button("Hủy", this::dispose));
        approve.setText(imagesOnly ? "Gửi ảnh" : "Gửi tệp");
        approve.setBackground(ACCENT);
        approve.setForeground(Color.WHITE);
        approve.setFont(new Font("SansSerif", Font.BOLD, 13));
        approve.setEnabled(false);
        actions.add(approve);
        footer.add(actions, BorderLayout.EAST);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getRootPane().setDefaultButton(approve);
        getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(760, 480));
        setSize(940, 570);
        setLocationRelativeTo(parent);
    }

    private JButton location(String name, File directory) {
        var button = button(name, () -> chooser.setCurrentDirectory(directory));
        button.setFont(new Font("SansSerif", Font.PLAIN, 12));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setPreferredSize(new Dimension(130, 36));
        return button;
    }

    private void selectionChanged() {
        if (previewWorker != null) previewWorker.cancel(true);
        preview.setIcon(null);
        File selected = chooser.getSelectedFile();
        boolean readable = selected != null && selected.isFile() && selected.canRead();
        approve.setEnabled(readable);
        if (!readable) {
            filename.setText("Chưa chọn tệp");
            details.setText("Tệp chỉ được gửi khi bạn nhấn Gửi");
            preview.setText("Chọn một tệp để xem trước");
            return;
        }
        filename.setText(shortName(selected.getName()));
        filename.setToolTipText(selected.getName());
        details.setText(String.format(java.util.Locale.ROOT, "%.2f MB · %s", selected.length() / 1048576d,
            imagesOnly ? "Hình ảnh" : "Tệp đính kèm"));
        preview.setText("Đang xem trước…");
        previewWorker = new SwingWorker<>() {
            @Override protected ImageIcon doInBackground() throws Exception {
                try (var input = ImageIO.createImageInputStream(selected)) {
                    if (input == null) return null;
                    var readers = ImageIO.getImageReaders(input);
                    if (!readers.hasNext()) return null;
                    var reader = readers.next();
                    try {
                        reader.setInput(input, true, true);
                        int width = reader.getWidth(0), height = reader.getHeight(0);
                        var params = reader.getDefaultReadParam();
                        int step = Math.max(1, Math.max(width / 400, height / 600));
                        params.setSourceSubsampling(step, step, 0, 0);
                        var image = reader.read(0, params);
                        double scale = Math.min(1, Math.min(190d / image.getWidth(), 260d / image.getHeight()));
                        return new ImageIcon(image.getScaledInstance(Math.max(1, (int) (image.getWidth() * scale)),
                            Math.max(1, (int) (image.getHeight() * scale)), Image.SCALE_SMOOTH));
                    } finally { reader.dispose(); }
                }
            }
            @Override protected void done() {
                if (isCancelled() || !isDisplayable() || !selected.equals(chooser.getSelectedFile())) return;
                try {
                    ImageIcon icon = get();
                    preview.setIcon(icon == null ? colorIcon(imagesOnly ? "image" : "file", 48) : icon);
                    preview.setText(icon == null ? "Không có bản xem trước" : "");
                    preview.setHorizontalTextPosition(SwingConstants.CENTER);
                    preview.setVerticalTextPosition(SwingConstants.BOTTOM);
                } catch (Exception error) { preview.setText("Không xem trước được tệp này"); }
            }
        };
        previewWorker.execute();
    }

    private void approve() {
        File selected = chooser.getSelectedFile();
        if (selected == null || !Files.isRegularFile(selected.toPath()) || !Files.isReadable(selected.toPath())) {
            details.setText("Hãy chọn một tệp có thể đọc được.");
            return;
        }
        if (imagesOnly && !chooser.getFileFilter().accept(selected)) {
            details.setText("Hãy chọn một tệp hình ảnh.");
            return;
        }
        if (selected.length() > 50L * 1024 * 1024) {
            details.setText("Tệp vượt quá 50 MB. Hãy chọn tệp nhỏ hơn.");
            return;
        }
        result = selected.toPath();
        dispose();
    }

    @Override public void dispose() {
        if (previewWorker != null) previewWorker.cancel(true);
        super.dispose();
    }

    private static String shortName(String name) {
        return name.length() > 45 ? name.substring(0, 22) + "…" + name.substring(name.length() - 18) : name;
    }

    private static void style(Component component) {
        component.setBackground(PANEL);
        component.setForeground(TEXT);
        component.setFont(new Font("SansSerif", Font.PLAIN, 12));
        if (component instanceof JLabel label) {
            label.setText(switch (label.getText() == null ? "" : label.getText()) {
                case "Look In:", "Look in:" -> "Thư mục:";
                case "File Name:", "File name:" -> "Tên tệp:";
                case "Files of Type:", "Files of type:" -> "Loại tệp:";
                default -> label.getText();
            });
        }
        if (component instanceof JTextField field) field.setCaretColor(TEXT);
        if (component instanceof JList<?> list) { list.setSelectionBackground(new Color(86, 46, 27)); list.setSelectionForeground(TEXT); }
        if (component instanceof JTable table) { table.setSelectionBackground(new Color(86, 46, 27)); table.setSelectionForeground(TEXT); table.setRowHeight(27); }
        if (component instanceof JComponent view) view.putClientProperty("html.disable", true);
        if (component instanceof Container container) for (Component child : container.getComponents()) style(child);
    }
}
