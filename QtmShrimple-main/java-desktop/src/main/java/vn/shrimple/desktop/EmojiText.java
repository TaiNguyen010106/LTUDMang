package vn.shrimple.desktop;

import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.*;
import static vn.shrimple.desktop.DesktopUi.*;

/** Unicode stays in the document; bundled icons decorate its emoji spans without replacing text. */
final class EmojiText extends JTextPane {
    private final String hint;
    private final boolean singleLine;
    private boolean formatting, queued;
    private final int iconSize;

    EmojiText(String hint, boolean singleLine) {
        this.hint = hint;
        this.singleLine = singleLine;
        iconSize = 20;
        setContentType("text/plain");
        setEditorKit(new StyledEditorKit() {
            private final ViewFactory defaults = super.getViewFactory();
            @Override public ViewFactory getViewFactory() {
                return element -> switch (element.getName()) {
                    case AbstractDocument.ParagraphElementName -> new ParagraphView(element) {
                        { strategy = new FlowView.FlowStrategy(); }
                        @Override public float getMinimumSpan(int axis) { return axis == View.X_AXIS ? 0 : super.getMinimumSpan(axis); }
                    };
                    case AbstractDocument.ContentElementName, StyleConstants.IconElementName -> new EmojiLeafView(element);
                    default -> defaults.create(element);
                };
            }
        });
        setFont(ChatEmoji.font(14));
        setForeground(TEXT); setCaretColor(TEXT); setBackground(PANEL);
        setMargin(new Insets(0, 0, 0, 0));
        if (singleLine) {
            ((AbstractDocument) getDocument()).setDocumentFilter(new DocumentFilter() {
                @Override public void insertString(FilterBypass bypass, int offset, String text, AttributeSet attributes) throws BadLocationException {
                    super.insertString(bypass, offset, singleLine(text), attributes);
                }
                @Override public void replace(FilterBypass bypass, int offset, int length, String text, AttributeSet attributes) throws BadLocationException {
                    super.replace(bypass, offset, length, singleLine(text), attributes);
                }
            });
            getInputMap().put(KeyStroke.getKeyStroke("shift ENTER"), "none");
        }
        getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { queueFormatting(); }
            public void removeUpdate(DocumentEvent event) { queueFormatting(); }
            public void changedUpdate(DocumentEvent event) { }
        });
    }

    private static String singleLine(String text) { return text == null ? null : text.replaceAll("[\\r\\n]+", " "); }

    @Override public Dimension getPreferredSize() {
        if (!singleLine) return super.getPreferredSize();
        Insets insets = getInsets();
        int width = ChatEmoji.textWidth(getText(), getFontMetrics(getFont()), iconSize) + insets.left + insets.right + 4;
        return new Dimension(Math.max(100, width), 36);
    }

    @Override public boolean getScrollableTracksViewportWidth() {
        return !singleLine || getParent() == null || getPreferredSize().width <= getParent().getWidth();
    }

    private void queueFormatting() {
        if (formatting || queued || !isEditable()) return;
        queued = true;
        SwingUtilities.invokeLater(() -> { queued = false; formatEmoji(); });
    }

    void formatEmoji() {
        if (formatting) return;
        formatting = true;
        try {
            StyledDocument document = getStyledDocument();
            String text = getText();
            var base = new SimpleAttributeSet();
            StyleConstants.setFontFamily(base, getFont().getFamily());
            StyleConstants.setFontSize(base, getFont().getSize());
            StyleConstants.setForeground(base, getForeground());
            document.setCharacterAttributes(0, document.getLength(), base, true);
            for (ChatEmoji.Span span : ChatEmoji.spans(text)) {
                var attributes = new SimpleAttributeSet(base);
                StyleConstants.setIcon(attributes, ChatEmoji.icon(span.emoji(), iconSize));
                // Keep adjacent equal emoji in separate IconViews, including surrogate pairs.
                attributes.addAttribute("shrimple-emoji-start", span.start());
                document.setCharacterAttributes(span.start(), span.end() - span.start(), attributes, true);
            }
        } finally { formatting = false; }
        revalidate(); repaint();
    }

    @Override public void replaceSelection(String text) {
        // Do not let typed/pasted text inherit the icon attribute at the current caret.
        setCharacterAttributes(new SimpleAttributeSet(), true);
        super.replaceSelection(text);
    }

    @Override public void paste() {
        try {
            Object value = getToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (value instanceof String text) replaceSelection(text);
        } catch (Exception error) { getToolkit().beep(); }
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (hint.isBlank() || getDocument().getLength() != 0) return;
        graphics.setFont(getFont()); graphics.setColor(isEnabled() ? MUTED : BORDER);
        var metrics = graphics.getFontMetrics();
        graphics.drawString(hint, getInsets().left, (getHeight() + metrics.getAscent() - metrics.getDescent()) / 2);
    }

    static EmojiText message(String text) {
        var view = new EmojiText("", false);
        view.setOpaque(false); view.setBorder(null); view.setEditable(false);
        view.setText(text); view.formatEmoji();
        return view;
    }

    /** Existing styled leaves can change from text to icon without a structural document event. */
    private static final class EmojiLeafView extends View {
        private Icon cachedIcon;
        private View delegate;
        EmojiLeafView(Element element) { super(element); }
        private View delegate() {
            Icon icon = StyleConstants.getIcon(getAttributes());
            if (icon != cachedIcon || delegate == null) {
                cachedIcon = icon;
                delegate = icon == null ? new LabelView(getElement()) : new IconView(getElement());
                delegate.setParent(this);
            }
            return delegate;
        }
        @Override public float getPreferredSpan(int axis) { return delegate().getPreferredSpan(axis); }
        @Override public float getMinimumSpan(int axis) { return delegate().getMinimumSpan(axis); }
        @Override public float getMaximumSpan(int axis) { return delegate().getMaximumSpan(axis); }
        @Override public float getAlignment(int axis) { return delegate().getAlignment(axis); }
        @Override public int getBreakWeight(int axis, float position, float length) {
            return delegate() instanceof IconView ? (length >= getPreferredSpan(axis) ? GoodBreakWeight : BadBreakWeight)
                : delegate().getBreakWeight(axis, position, length);
        }
        @Override public View breakView(int axis, int offset, float position, float length) {
            return delegate() instanceof IconView ? this : delegate().breakView(axis, offset, position, length);
        }
        @Override public void paint(Graphics graphics, Shape allocation) { delegate().paint(graphics, allocation); }
        @Override public Shape modelToView(int position, Shape allocation, Position.Bias bias) throws BadLocationException {
            return delegate().modelToView(position, allocation, bias);
        }
        @Override public int viewToModel(float x, float y, Shape allocation, Position.Bias[] bias) {
            return delegate().viewToModel(x, y, allocation, bias);
        }
        @Override public int getNextVisualPositionFrom(int position, Position.Bias bias, Shape allocation, int direction,
                                                       Position.Bias[] returnedBias) throws BadLocationException {
            if (!(delegate() instanceof IconView))
                return delegate().getNextVisualPositionFrom(position, bias, allocation, direction, returnedBias);
            returnedBias[0] = Position.Bias.Forward;
            return switch (direction) {
                case SwingConstants.EAST -> position < 0 ? getStartOffset() : position < getEndOffset() ? getEndOffset() : -1;
                case SwingConstants.WEST -> position < 0 ? getStartOffset() : position > getStartOffset() ? getStartOffset() : -1;
                default -> -1;
            };
        }
        @Override public void changedUpdate(DocumentEvent event, Shape allocation, ViewFactory factory) {
            delegate().changedUpdate(event, allocation, factory);
            preferenceChanged(null, true, true);
        }
    }
}
