package vn.shrimple.desktop;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import javax.swing.*;
import javax.swing.text.StyleConstants;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EmojiRenderingTest {
    private static <T> T edt(Callable<T> action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return action.call();
        var task = new FutureTask<>(action); SwingUtilities.invokeAndWait(task); return task.get();
    }

    @Test void everyPickerEmojiHasBundledColorPixelsWithoutFontFallback() {
        assertEquals(48, ChatEmoji.EMOJIS.length);
        for (String emoji : ChatEmoji.EMOJIS) {
            var icon = ChatEmoji.icon(emoji, 24);
            assertInstanceOf(ImageIcon.class, icon, emoji);
            assertSame(icon, ChatEmoji.icon(emoji, 24));
            var image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics(); icon.paintIcon(null, graphics, 0, 0); graphics.dispose();
            int colored = 0;
            for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
                int pixel = image.getRGB(x, y), alpha = (pixel >>> 24) & 255;
                int r = (pixel >>> 16) & 255, g = (pixel >>> 8) & 255, b = pixel & 255;
                if (alpha > 50 && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 20) colored++;
            }
            assertTrue(colored > 0, "No color pixels for " + emoji);
        }
    }

    @Test void composeAndMessagePreserveUnicodeAndUseIconsForTheWholePalette() throws Exception {
        edt(() -> {
            String text = "Tiếng Việt: " + String.join("", ChatEmoji.EMOJIS) + " xong!";
            for (boolean compose : new boolean[]{true, false}) {
                EmojiText view = compose ? new EmojiText("Nhập tin nhắn", true) : EmojiText.message(text);
                view.setText(text); view.formatEmoji();
                assertEquals(text, view.getText());
                assertEquals(text.length(), view.getDocument().getLength());
                assertFalse(view.getText().contains("\uFFFC"));
                int count = 0;
                for (var span : ChatEmoji.spans(text)) {
                    var element = view.getStyledDocument().getCharacterElement(span.start());
                    assertEquals(span.start(), element.getStartOffset());
                    assertEquals(span.end(), element.getEndOffset());
                    assertInstanceOf(ImageIcon.class, StyleConstants.getIcon(element.getAttributes())); count++;
                }
                assertEquals(48, count);
                view.select(0, text.length()); assertEquals(text, view.getSelectedText());
            }
            return null;
        });
    }

    @Test void repeatedEmojiDoNotMergeAndEditingDoesNotInheritIcons() throws Exception {
        edt(() -> {
            var input = new EmojiText("", true); input.setText("😀😀❤️❤️"); input.formatEmoji();
            assertEquals(4, ChatEmoji.spans(input.getText()).size());
            for (var span : ChatEmoji.spans(input.getText())) {
                var element = input.getStyledDocument().getCharacterElement(span.start());
                assertEquals(span.end(), element.getEndOffset());
            }
            input.setCaretPosition(2); input.replaceSelection("chào"); input.formatEmoji();
            assertEquals("😀chào😀❤️❤️", input.getText());
            assertNull(StyleConstants.getIcon(input.getStyledDocument().getCharacterElement(2).getAttributes()));
            input.select(0, 2); input.replaceSelection(""); input.formatEmoji();
            assertEquals("chào😀❤️❤️", input.getText());
            input.selectAll(); input.replaceSelection("A\r\n🥳 B"); input.formatEmoji();
            assertEquals("A 🥳 B", input.getText());
            return null;
        });
    }

    @Test void spansUseUtf16OffsetsAndVariationSelectorsRemainIntact() {
        String text = "á😀❤️❤🥳";
        var spans = ChatEmoji.spans(text);
        assertEquals(Arrays.asList("😀", "❤️", "❤", "🥳"), spans.stream().map(ChatEmoji.Span::emoji).toList());
        for (var span : spans) assertEquals(span.emoji(), text.substring(span.start(), span.end()));
        assertSame(ChatEmoji.icon("❤️", 20), ChatEmoji.icon("❤", 20));
    }

    @Test void longEmojiOnlyMessagesWrapAndDoNotLoseTheFinalIcon() throws Exception {
        edt(() -> {
            var message = EmojiText.message(String.join("", ChatEmoji.EMOJIS));
            message.setSize(200, Short.MAX_VALUE);
            assertTrue(message.getPreferredSize().height >= 90, "48 emoji must wrap to multiple lines at 200 px");
            assertTrue(message.getPreferredSize().height <= 180, "Emoji should fill rows instead of placing one per line");
            for (boolean compose : new boolean[]{true, false}) {
                var view = compose ? new EmojiText("", true) : EmojiText.message("🥰");
                view.setText("🥰"); view.formatEmoji(); view.setSize(100, 40);
                var image = new BufferedImage(100, 40, BufferedImage.TYPE_INT_ARGB);
                var graphics = image.createGraphics(); view.printAll(graphics); graphics.dispose();
                int colors = 0;
                for (int y = 0; y < 40; y++) for (int x = 0; x < 100; x++) {
                    int pixel = image.getRGB(x, y), r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
                    if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 50) colors++;
                }
                assertTrue(colors > 10, "Final emoji must paint as a color icon, compose=" + compose);
            }
            return null;
        });
    }

    @Test void caretMovesAcrossTheWholeEmojiInsteadOfSplittingSurrogatePairs() throws Exception {
        edt(() -> {
            var input = new EmojiText("", true); input.setText("A🥳B"); input.formatEmoji(); input.setSize(250, 40);
            var image = new BufferedImage(250, 40, BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics(); input.printAll(graphics); graphics.dispose();
            var bias = new javax.swing.text.Position.Bias[]{javax.swing.text.Position.Bias.Forward};
            int right = input.getUI().getNextVisualPositionFrom(input, 1, bias[0], SwingConstants.EAST, bias);
            assertEquals(3, right);
            int left = input.getUI().getNextVisualPositionFrom(input, 3, bias[0], SwingConstants.WEST, bias);
            assertEquals(1, left);
            return null;
        });
    }
}
