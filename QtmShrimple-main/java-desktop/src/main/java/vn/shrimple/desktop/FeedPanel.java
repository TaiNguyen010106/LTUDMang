package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class FeedPanel extends JPanel {
    private static final String POSTS = "/api/posts";
    private final ShrimpleApi api;
    private final String ownId;
    private final JPanel cards = panel(new GridBagLayout(), BACKGROUND);
    private final JLabel status = label("");
    private final JTextField search = new JTextField(17);
    private final JButton nextPage = button("Tải thêm", () -> load(true));
    private final JScrollPane viewport;
    private String route = POSTS + "?limit=20";
    private String cursor = "";
    private int epoch;
    private boolean closed;

    FeedPanel(ShrimpleApi api, JsonNode user) {
        super(new BorderLayout(0, 10));
        this.api = api;
        ownId = id(user);
        setBackground(BACKGROUND);
        setBorder(new EmptyBorder(13, 14, 12, 14));
        var tools = ChatPanel.row(
            button("Bảng tin", () -> showRoute(POSTS + "?limit=20")),
            button("Video", () -> showRoute(POSTS + "/videos?limit=12")),
            button("Đã lưu", () -> showRoute("/api/users/saved-posts")),
            button("Xu hướng", this::trends),
            button("Đăng bài", this::compose));
        tools.add(search);
        var find = button("Tìm", () -> search(search.getText().strip()));
        tools.add(find);
        search.addActionListener(event -> find.doClick());
        var container = panel(new BorderLayout(), BACKGROUND);
        container.add(cards, BorderLayout.NORTH);
        viewport = scroll(container);
        add(tools, BorderLayout.NORTH);
        add(viewport, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(), BACKGROUND);
        footer.add(status, BorderLayout.CENTER);
        footer.add(nextPage, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
        nextPage.setVisible(false);
    }

    void shown() { load(false); }
    void close() { closed = true; }
    void showProfilePosts(String user) { showRoute(POSTS + "/user/" + user); }

    private void search(String term) {
        if (term.isEmpty()) return;
        // The backend passes this field into Mongo regex, so escape regex operators for ordinary searches.
        String literal = term.replaceAll("([\\\\.\\[\\]{}()*+?^$|])", "\\\\$1");
        if (term.startsWith("#") && !term.matches("#[\\p{L}\\p{N}_]+")) {
            status.setText("Hashtag không hợp lệ.");
            return;
        }
        showRoute(POSTS + "/search?q=" + ShrimpleApi.encode(literal));
    }

    private void showRoute(String path) {
        route = path;
        load(false);
    }

    private void load(boolean append) {
        if (closed) return;
        int current = ++epoch;
        String path = route;
        if (append && !cursor.isEmpty()) path += "&cursor=" + ShrimpleApi.encode(cursor);
        String requestPath = path;
        if (!append) { cards.removeAll(); cards.revalidate(); cards.repaint(); cursor = ""; }
        nextPage.setVisible(false);
        status.setText("Đang tải…");
        async(() -> api.request("GET", requestPath, null), response -> {
            if (closed || current != epoch) return;
            JsonNode posts = response.isArray() ? response : response.path("posts");
            posts.forEach(post -> addCard(card(post)));
            cursor = response.path("nextCursor").asText("");
            status.setText(cards.getComponentCount() == 0 ? "Chưa có bài viết." : "");
            nextPage.setVisible(!cursor.isBlank());
            cards.revalidate();
            cards.repaint();
            if (!append) viewport.getVerticalScrollBar().setValue(0);
        }, error -> {
            if (closed || current != epoch) return;
            status.setText(error.getMessage());
            nextPage.setVisible(append && !cursor.isBlank());
        });
    }

    private void addCard(JPanel card) {
        var position = new GridBagConstraints();
        position.gridy = cards.getComponentCount();
        position.weightx = 1;
        position.fill = GridBagConstraints.HORIZONTAL;
        position.insets = new Insets(0, 0, 9, 0);
        cards.add(card, position);
    }

    private JPanel card(JsonNode post) {
        var card = panel(new BorderLayout(0, 9), PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(12, 14, 12, 14)));
        var author = label(name(post.path("author")));
        author.setFont(author.getFont().deriveFont(Font.BOLD, 16f));
        card.add(author, BorderLayout.NORTH);
        var center = panel(new BorderLayout(0, 7), PANEL);
        var text = new JTextArea(post.path("content").asText(""));
        text.setOpaque(false);
        text.setForeground(TEXT);
        text.setEditable(false);
        text.setWrapStyleWord(true);
        text.setLineWrap(true);
        text.setColumns(44);
        center.add(text, BorderLayout.CENTER);
        var media = panel(new FlowLayout(FlowLayout.LEFT, 4, 1), PANEL);
        int index = 0;
        for (JsonNode image : post.path("images")) {
            String url = image.asText();
            media.add(button("Ảnh " + (++index), () -> openLink(this, url)));
        }
        if (index == 0 && !post.path("image").asText("").isBlank()) media.add(button("Ảnh", () -> openLink(this, post.path("image").asText())));
        if (!post.path("video").asText("").isBlank()) media.add(button("Mở video", () -> openLink(this, post.path("video").asText())));
        for (JsonNode tag : post.path("hashtags")) {
            String hashtag = "#" + tag.asText();
            media.add(button(hashtag, () -> search(hashtag)));
        }
        if (media.getComponentCount() > 0) center.add(media, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);
        String postId = id(post);
        boolean liked = ChatPanel.asList(post.path("likes")).stream().anyMatch(item -> ownId.equals(id(item)));
        var controls = ChatPanel.row(
            button((liked ? "Đã thích" : "Thích") + " · " + post.path("likes").size(), () -> change("PUT", POSTS + "/like/" + postId, null)),
            button("Bình luận · " + post.path("comments").size(), () -> comments(post)),
            button("Lưu / Bỏ lưu", () -> change("POST", "/api/users/toggle-save", ShrimpleApi.object().put("postId", postId))),
            button("Đăng lại · " + post.path("reposts").size(), () -> change("PUT", POSTS + "/" + postId + "/repost", null)));
        if (ownId.equals(id(post.path("author")))) {
            if (!post.path("isEdited").asBoolean()) controls.add(button("Chỉnh sửa", () -> {
                String value = JOptionPane.showInputDialog(this, "Nội dung mới", post.path("content").asText(""));
                if (value != null) change("PUT", POSTS + "/" + postId + "/edit", ShrimpleApi.object().put("content", value));
            }));
            controls.add(button("Quyền xem", () -> {
                String privacy = privacy(post.path("privacy").asText("public"));
                if (privacy != null) change("PUT", POSTS + "/" + postId + "/privacy", ShrimpleApi.object().put("privacy", privacy));
            }));
            controls.add(button("Xóa", () -> {
                if (DesktopUi.confirm(this, "Xóa bài viết này?")) change("DELETE", POSTS + "/" + postId, null);
            }));
        }
        card.add(controls, BorderLayout.SOUTH);
        return card;
    }

    private void compose() {
        var input = new JTextArea(6, 35);
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        var privacy = new JComboBox<>(new String[]{"Công khai", "Bạn bè", "Chỉ mình tôi"});
        var attachmentLabel = new JLabel("Chưa đính kèm tệp");
        var chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Ảnh và video", "jpg", "jpeg", "png", "gif", "webp", "mp4", "mov", "webm"));
        chooser.setAcceptAllFileFilterUsed(false);
        var choose = button("Chọn ảnh hoặc video", () -> {
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                attachmentLabel.setText(chooser.getSelectedFiles().length + " tệp");
        });
        var dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Đăng bài", Dialog.ModalityType.APPLICATION_MODAL);
        var form = panel(new BorderLayout(7, 7), PANEL);
        form.setBorder(new EmptyBorder(12, 14, 12, 14));
        form.add(privacy, BorderLayout.NORTH);
        form.add(new JScrollPane(input), BorderLayout.CENTER);
        var actions = panel(new FlowLayout(FlowLayout.LEFT), PANEL);
        actions.add(choose);
        actions.add(attachmentLabel);
        attachmentLabel.setForeground(TEXT);
        var publish = button("Đăng", () -> {});
        actions.add(publish);
        var info = label("");
        var footer = panel(new BorderLayout(), PANEL);
        footer.add(actions, BorderLayout.NORTH);
        footer.add(info, BorderLayout.SOUTH);
        form.add(footer, BorderLayout.SOUTH);
        publish.addActionListener(event -> {
            String content = input.getText().strip();
            List<java.nio.file.Path> files = Arrays.stream(chooser.getSelectedFiles()).map(java.io.File::toPath).toList();
            if (content.isEmpty() && files.isEmpty()) {
                info.setText("Hãy nhập nội dung hoặc chọn tệp.");
                return;
            }
            String audience = privacyValue(privacy.getSelectedIndex());
            publish.setEnabled(false);
            choose.setEnabled(false);
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            info.setText("Đang đăng…");
            async(() -> files.isEmpty()
                ? api.request("POST", POSTS + "/create", ShrimpleApi.object().put("content", content).put("privacy", audience))
                : api.multipart("POST", POSTS + "/create", "media", files, Map.of("content", content, "privacy", audience)),
                result -> { dialog.dispose(); showRoute(POSTS + "?limit=20"); }, error -> {
                    publish.setEnabled(true);
                    choose.setEnabled(true);
                    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                    info.setText(error.getMessage());
                });
        });
        dialog.setContentPane(form);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        dialog.dispose();
    }

    private String privacy(String current) {
        String[] labels = {"Công khai", "Bạn bè", "Chỉ mình tôi"};
        int index = switch (current) { case "friends" -> 1; case "private" -> 2; default -> 0; };
        int selected = JOptionPane.showOptionDialog(this, "Ai có thể xem bài viết này?", "Quyền xem", JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE, null, labels, labels[index]);
        return selected < 0 ? null : privacyValue(selected);
    }

    private static String privacyValue(int index) {
        return switch (index) { case 1 -> "friends"; case 2 -> "private"; default -> "public"; };
    }

    private record Comment(JsonNode data, String commentId, boolean reply) {
        @Override public String toString() { return (reply ? "    ↳ " : "") + name(data.path("postedBy")) + " · " + data.path("text").asText(); }
    }

    private void comments(JsonNode post) {
        var list = new DefaultListModel<Comment>();
        for (JsonNode comment : post.path("comments")) {
            list.addElement(new Comment(comment, id(comment), false));
            for (JsonNode reply : comment.path("replies")) list.addElement(new Comment(reply, id(comment), true));
        }
        var choices = new JList<>(list);
        choices.setCellRenderer((view, item, index, selected, focus) -> ChatPanel.cell(item.toString(), "", selected, focus));
        choices.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        var scroll = new JScrollPane(choices);
        scroll.setPreferredSize(new Dimension(520, 240));
        var input = new JTextArea(3, 30);
        input.setLineWrap(true);
        var replyInput = new JScrollPane(input);
        int selected = JOptionPane.showOptionDialog(this, new Object[]{scroll, "Nhập bình luận", replyInput}, "Bình luận",
            JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
            new String[]{"Bình luận mới", "Trả lời mục đã chọn", "Bày tỏ cảm xúc", "Đóng"}, "Đóng");
        String postId = id(post);
        String text = input.getText().strip();
        Comment target = choices.getSelectedValue();
        if (selected == 0 && !text.isEmpty()) change("PUT", POSTS + "/comment/" + postId, ShrimpleApi.object().put("text", text));
        if (selected == 1 && target != null && !text.isEmpty()) {
            var body = ShrimpleApi.object().put("text", text);
            if (target.reply()) body.put("replyToReplyId", id(target.data())).put("replyToUserId", id(target.data().path("postedBy")));
            change("POST", POSTS + "/" + postId + "/comment/" + target.commentId() + "/reply", body);
        }
        if (selected == 2 && target != null) {
            String path = POSTS + "/" + postId + "/comment/" + target.commentId();
            if (target.reply()) path += "/reply/" + id(target.data());
            Object reaction = JOptionPane.showInputDialog(this, "Chọn cảm xúc", "Cảm xúc", JOptionPane.PLAIN_MESSAGE,
                null, new String[]{"like", "love", "haha", "wow", "sad", "angry"}, "like");
            if (reaction != null) change("PUT", path + "/like", ShrimpleApi.object().put("reaction", reaction.toString()));
        }
    }

    private void trends() {
        action(() -> api.request("GET", POSTS + "/trends", null), list -> {
            String[] tags = ChatPanel.asList(list).stream().map(tag -> "#" + tag.path("name").asText()).toArray(String[]::new);
            if (tags.length == 0) { status.setText("Chưa có hashtag thịnh hành."); return; }
            Object selected = JOptionPane.showInputDialog(this, "Chọn hashtag", "Xu hướng", JOptionPane.PLAIN_MESSAGE, null, tags, tags[0]);
            if (selected != null) search(selected.toString());
        });
    }

    private void change(String method, String path, JsonNode body) {
        action(() -> api.request(method, path, body), result -> load(false));
    }

    private void action(Callable<JsonNode> task, Consumer<JsonNode> success) {
        int requested = epoch;
        async(task, result -> {
            if (!closed && requested == epoch) success.accept(result);
        }, error -> {
            if (!closed) DesktopUi.error(this, error);
        });
    }
}
