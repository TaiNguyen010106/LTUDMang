package vn.shrimple.desktop;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class ChatEmoji {
    static final String[] REACTIONS = {"👍", "❤️", "😂", "😮", "😢", "😡"};
    static final String[] EMOJIS = {"😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "🙂", "😉", "😍",
        "🥰", "😘", "😎", "🤔", "😮", "😢", "😭", "😡", "😴", "🥳", "😇", "🤗", "👍", "👎", "👏", "🙌", "🙏", "🤝",
        "💪", "👌", "❤️", "🧡", "💛", "💚", "💙", "💜", "💔", "💕", "🔥", "✨", "🎉", "🎂", "🎁", "🌟", "✅", "💯"};
    private static final Map<String, String> ALIASES = Map.of("like", "👍", "love", "❤️", "haha", "😂", "wow", "😮", "sad", "😢", "angry", "😡");
    private static final Map<String, BufferedImage> IMAGES = loadImages();
    private static final List<String> TOKENS = java.util.stream.Stream.concat(Arrays.stream(EMOJIS), java.util.stream.Stream.of("❤"))
        .sorted(Comparator.comparingInt(String::length).reversed()).toList();
    private static final Map<IconKey, Icon> ICONS = new ConcurrentHashMap<>();
    private record IconKey(String emoji, int size) { }
    record Span(int start, int end, String emoji) { }

    private ChatEmoji() { }
    static String normalize(String value) {
        if ("❤".equals(value)) return "❤️";
        return ALIASES.getOrDefault(value, value);
    }
    static Font font(int size) { return new Font("Dialog", Font.PLAIN, size); }

    static List<Span> spans(String text) {
        var found = new ArrayList<Span>();
        for (int offset = 0; offset < text.length();) {
            String matched = null;
            for (String token : TOKENS) if (text.startsWith(token, offset)) { matched = token; break; }
            if (matched == null) offset += Character.charCount(text.codePointAt(offset));
            else { found.add(new Span(offset, offset + matched.length(), matched)); offset += matched.length(); }
        }
        return found;
    }

    static int textWidth(String text, FontMetrics metrics, int iconSize) {
        int max = 0;
        for (String line : text.split("\\R", -1)) {
            int width = 0, offset = 0;
            for (Span span : spans(line)) {
                width += metrics.stringWidth(line.substring(offset, span.start())) + iconSize;
                offset = span.end();
            }
            max = Math.max(max, width + metrics.stringWidth(line.substring(offset)));
        }
        return max;
    }

    static void show(Component anchor, Consumer<String> choose) {
        var popup = new JPopupMenu();
        popup.setBackground(PANEL);
        popup.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(12, 12, 12, 12)));
        var heading = label("Chọn biểu tượng");
        heading.setFont(new Font("SansSerif", Font.BOLD, 13));
        heading.setBorder(new EmptyBorder(0, 0, 10, 0));
        popup.setLayout(new BorderLayout());
        popup.add(heading, BorderLayout.NORTH);
        var grid = panel(new GridLayout(0, 8, 3, 3), PANEL);
        for (String emoji : EMOJIS) {
            var button = new JButton(icon(emoji, 24));
            button.setPreferredSize(new Dimension(34, 34));
            button.setBackground(PANEL);
            button.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
            button.setToolTipText(emoji);
            button.getAccessibleContext().setAccessibleName("Chọn " + emoji);
            button.addActionListener(event -> { popup.setVisible(false); choose.accept(emoji); });
            grid.add(button);
        }
        popup.add(grid, BorderLayout.CENTER);
        popup.pack();
        popup.show(anchor, 0, -popup.getPreferredSize().height - 6);
    }

    static Icon icon(String value, int size) {
        String emoji = normalize(value);
        BufferedImage image = IMAGES.get(emoji);
        if (image != null) return ICONS.computeIfAbsent(new IconKey(emoji, size), key -> {
            var scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D drawing = scaled.createGraphics();
            drawing.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            drawing.drawImage(image, 0, 0, size, size, null);
            drawing.dispose();
            return new ImageIcon(scaled);
        });
        // Emoji outside the bundled picker retain the system's font fallback.
        return new Icon() {
            public int getIconWidth() { return size; }
            public int getIconHeight() { return size; }
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setFont(font(size)); drawing.setColor(TEXT);
                drawing.drawString(emoji, x, y + size - 2); drawing.dispose();
            }
        };
    }

    static String resourceName(String emoji) {
        return "/emoji/" + emoji.codePoints().filter(point -> point != 0xFE0F)
            .mapToObj(Integer::toHexString).collect(java.util.stream.Collectors.joining("-")) + ".png";
    }

    private static Map<String, BufferedImage> loadImages() {
        var images = new LinkedHashMap<String, BufferedImage>();
        for (String emoji : EMOJIS) {
            try (var stream = ChatEmoji.class.getResourceAsStream(resourceName(emoji))) {
                if (stream == null) throw new IOException("Missing bundled emoji " + resourceName(emoji));
                BufferedImage image = ImageIO.read(stream);
                if (image == null) throw new IOException("Invalid bundled emoji " + resourceName(emoji));
                images.put(emoji, image);
            } catch (IOException error) { throw new IllegalStateException("Không tải được bộ emoji đi kèm ứng dụng.", error); }
        }
        return Map.copyOf(images);
    }
}
