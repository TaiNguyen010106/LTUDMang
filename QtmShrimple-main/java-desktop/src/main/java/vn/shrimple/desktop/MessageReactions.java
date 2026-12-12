package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class MessageReactions {
    record Summary(String emoji, int count, boolean mine, String actionValue, String people) { }
    private MessageReactions() { }

    static List<Summary> summarize(JsonNode reactions, String ownId) {
        var groups = new LinkedHashMap<String, List<JsonNode>>();
        for (JsonNode reaction : reactions) {
            String raw = reaction.path("reaction").asText("");
            if (!raw.isBlank()) groups.computeIfAbsent(ChatEmoji.normalize(raw), ignored -> new ArrayList<>()).add(reaction);
        }
        var summaries = new ArrayList<Summary>();
        groups.forEach((emoji, values) -> {
            String mine = values.stream().filter(value -> id(value.path("userId")).equals(ownId))
                .map(value -> value.path("reaction").asText()).findFirst().orElse(null);
            String people = values.stream().map(value -> {
                JsonNode person = value.path("userId");
                return id(person).equals(ownId) ? "Bạn" : person.isObject() ? name(person) : "Người dùng";
            }).collect(java.util.stream.Collectors.joining(", "));
            summaries.add(new Summary(emoji, values.size(), mine != null, mine == null ? emoji : mine, people));
        });
        return summaries;
    }

    static JComponent render(JsonNode reactions, String ownId, boolean ownMessage, boolean pending, int width) {
        var summaries = summarize(reactions, ownId);
        int columns = Math.max(1, Math.min(summaries.size(), Math.min(6, Math.max(1, width - 36) / 64)));
        var badges = panel(new GridLayout(0, columns, 5, 4), BACKGROUND);
        for (var summary : summaries) {
            var chip = new JButton(Integer.toString(summary.count()), ChatEmoji.icon(summary.emoji(), 18)) {
                @Override protected void paintComponent(Graphics graphics) {
                    var drawing = (Graphics2D) graphics.create();
                    drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    drawing.setColor(getBackground());
                    int height = getHeight();
                    drawing.fillRoundRect(0, 0, getWidth(), height, height, height);
                    drawing.dispose();
                    super.paintComponent(graphics);
                }
            };
            chip.setFont(new Font("SansSerif", Font.BOLD, 11));
            chip.setIconTextGap(4);
            chip.setContentAreaFilled(false);
            chip.setOpaque(false);
            chip.setBackground(summary.mine() ? new Color(72, 42, 26) : new Color(26, 30, 34));
            chip.setForeground(TEXT);
            chip.setBorder(new EmptyBorder(4, 7, 4, 7));
            chip.setToolTipText(summary.people());
            chip.getAccessibleContext().setAccessibleName(summary.emoji() + " · " + summary.count() + " · " + summary.people());
            chip.putClientProperty("chat-action", "react:" + summary.actionValue());
            chip.setEnabled(!pending);
            badges.add(chip);
        }
        var aligned = panel(new FlowLayout(ownMessage ? FlowLayout.RIGHT : FlowLayout.LEFT, 20, 0), BACKGROUND);
        aligned.setBorder(new EmptyBorder(0, 0, 5, 0));
        aligned.add(badges);
        return aligned;
    }
}
