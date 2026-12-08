package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class ChatPanel extends JPanel {
    private static final String CONVERSATIONS = "/api/conversations";
    private static final String MESSAGES = "/api/messages";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ShrimpleApi api;
    private final DesktopConfig config;
    private final String userId;
    private java.util.function.BiConsumer<JsonNode, Boolean> call;
    private java.util.function.Consumer<JsonNode> groupCall;
    private java.util.function.Consumer<JsonNode> draw;
    private final DefaultListModel<JsonNode> conversations = new DefaultListModel<>();
    private final DefaultListModel<JsonNode> messages = new DefaultListModel<>();
    private final JList<JsonNode> conversationList = new JList<>(conversations);
    private final JList<JsonNode> messageList = new JList<>(messages);
    private final JTextField filter = new PromptField("Tìm cuộc trò chuyện");
    private final JTextField input = new PromptField("Nhập tin nhắn");
    private final JLabel heading = label("Chọn cuộc trò chuyện");
    private final JLabel connection = label("Đang kết nối…");
    private final JLabel status = label("");
    private final JButton more = button("Tin nhắn trước đó", this::loadMore);
    private final JButton send = button("Gửi", this::sendText);
    private final JButton attach = button("Đính kèm", this::attachmentMenu);
    private final JButton details = button("Thông tin", this::details);
    private final JButton actions = button("Thao tác với tin nhắn", this::messageActions);
    private final Timer update = new Timer(140, event -> refresh());
    private List<JsonNode> all = List.of();
    private JsonNode active;
    private int pages = 1;
    private int generation;
    private boolean replacingList, loadingList, listDirty, loadingHistory, historyDirty, dirtyHistory, sending, closed;

    ChatPanel(ShrimpleApi api, DesktopConfig config, JsonNode user) {
        super(new BorderLayout());
        this.api = api;
        this.config = config;
        userId = id(user);
        setBackground(BACKGROUND);
        update.setRepeats(false);

        var sidebar = panel(new BorderLayout(0, 10), BACKGROUND);
        sidebar.setPreferredSize(new Dimension(310, 0));
        sidebar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER),
            new EmptyBorder(14, 12, 12, 12)));
        var sidebarHead = panel(new BorderLayout(0, 10), BACKGROUND);
        JLabel title = label("Tin nhắn");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 23f));
        sidebarHead.add(title, BorderLayout.NORTH);
        filter.getAccessibleContext().setAccessibleName("Tìm cuộc trò chuyện");
        styleInput(filter);
        sidebarHead.add(filter, BorderLayout.CENTER);
        sidebarHead.add(row(button("Tạo nhóm", this::createGroup), button("Lời mời / QR", this::joinGroup)), BorderLayout.SOUTH);
        sidebar.add(sidebarHead, BorderLayout.NORTH);
        styleList(conversationList);
        conversationList.setCellRenderer((list, item, index, selected, focus) -> {
            int unread = item.path("unreadCounts").path(userId).asInt();
            String preview = item.path("lastMessage").path("content").asText("");
            int maxPreview = Math.min(preview.codePointCount(0, preview.length()), 38);
            int end = preview.offsetByCodePoints(0, maxPreview);
            String titleText = conversationName(item);
            var row = cell(titleText + (unread > 0 ? "  (" + unread + ")" : ""),
                (end == preview.length() ? preview : preview.substring(0, end) + "…").replace('\n', ' '), selected, focus);
            var wrap = panel(new BorderLayout(5, 0), row.getBackground());
            wrap.setBorder(new EmptyBorder(0, 6, 0, 0));
            wrap.add(avatar(titleText, 38), BorderLayout.WEST);
            wrap.add(row, BorderLayout.CENTER);
            return wrap;
        });
        var chatListScroll = scroll(conversationList);
        chatListScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sidebar.add(chatListScroll, BorderLayout.CENTER);
        sidebar.add(connection, BorderLayout.SOUTH);
        add(sidebar, BorderLayout.WEST);

        var body = panel(new BorderLayout(0, 8), BACKGROUND);
        var top = panel(new BorderLayout(5, 8), PANEL);
        top.setBorder(new EmptyBorder(10, 14, 10, 14));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 17f));
        top.add(heading, BorderLayout.CENTER);
        top.add(row(details, actions), BorderLayout.EAST);
        var timeline = panel(new BorderLayout(), BACKGROUND);
        timeline.add(more, BorderLayout.NORTH);
        styleList(messageList);
        messageList.setCellRenderer((list, item, index, selected, focus) -> {
            String sender = id(item.path("senderId"));
            boolean own = sender.equals(userId);
            String author = own ? "Bạn" : participantName(sender);
            return bubble(author + "  ·  " + time(item) + (item.path("isPinned").asBoolean() ? "  ·  Đã ghim" : ""),
                messageText(item), own, selected, focus, list.getWidth());
        });
        var messageScroll = scroll(messageList);
        messageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        timeline.add(messageScroll, BorderLayout.CENTER);
        var composer = panel(new BorderLayout(8, 5), PANEL);
        composer.setBorder(new EmptyBorder(8, 12, 8, 12));
        styleInput(input);
        input.getAccessibleContext().setAccessibleName("Nhập tin nhắn");
        composer.add(attach, BorderLayout.WEST);
        composer.add(input, BorderLayout.CENTER);
        send.setBackground(ACCENT);
        composer.add(send, BorderLayout.EAST);
        composer.add(status, BorderLayout.SOUTH);
        body.add(top, BorderLayout.NORTH);
        body.add(timeline, BorderLayout.CENTER);
        body.add(composer, BorderLayout.SOUTH);
        add(body, BorderLayout.CENTER);

        input.addActionListener(event -> sendText());
        filter.getDocument().addDocumentListener((DocumentChanges) this::renderConversations);
        conversationList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !replacingList) select(conversationList.getSelectedValue());
        });
        messageList.addListSelectionListener(event -> enableActions());
        more.setVisible(false);
        enableActions();
    }

    void shown() { dirtyHistory = true; refresh(); }
    void close() { closed = true; update.stop(); }
    void setCall(java.util.function.BiConsumer<JsonNode, Boolean> call) { this.call = call; }
    void setGroupCall(java.util.function.Consumer<JsonNode> groupCall) { this.groupCall = groupCall; }
    void setDrawing(java.util.function.Consumer<JsonNode> draw) { this.draw = draw; }

    void event(String name, JsonNode data) {
        if (closed) return;
        switch (name) {
            case "connect" -> { connection.setText("Đã kết nối"); dirtyHistory = true; }
            case "disconnect" -> { connection.setText("Đang kết nối lại…"); return; }
            case "sessionError" -> { connection.setText("Phiên hết hạn. Hãy đăng nhập lại."); return; }
            case "conversationRemoved" -> {
                String removed = data.path("conversationId").asText();
                if (loadingList) listDirty = true;
                all = all.stream().filter(item -> !id(item).equals(removed)).toList();
                if (activeId().equals(removed)) select(null);
                renderConversations();
            }
            case "newMessage", "messageUpdated", "messageReaction", "messageRecalled", "messagePinStatus" ->
                dirtyHistory |= active != null && activeId().equals(data.path("conversationId").asText());
            case "newConversation", "conversationUpdated", "friendRequestAccepted" -> { }
            default -> { return; }
        }
        update.restart();
    }

    private void refresh() {
        if (closed) return;
        if (dirtyHistory && active != null && isShowing()) {
            dirtyHistory = false;
            loadHistory();
        }
        loadConversations();
    }

    private void loadConversations() {
        if (loadingList) { listDirty = true; return; }
        loadingList = true;
        async(() -> api.request("GET", CONVERSATIONS, null), result -> {
            if (closed) return;
            loadingList = false;
            if (listDirty) { listDirty = false; loadConversations(); return; }
            var received = new ArrayList<JsonNode>();
            result.path("conversations").forEach(received::add);
            all = received;
            if (active != null) {
                var fresh = all.stream().filter(item -> id(item).equals(activeId())).findFirst();
                if (fresh.isEmpty()) select(null);
                else { active = fresh.get(); heading.setText(conversationName(active)); }
            }
            renderConversations();
        }, error -> {
            loadingList = false;
            if (closed) return;
            status.setText(error.getMessage());
            if (listDirty) { listDirty = false; loadConversations(); }
        });
    }

    private void renderConversations() {
        replacingList = true;
        try {
            String search = filter.getText().strip().toLowerCase(java.util.Locale.ROOT);
            conversations.clear();
            for (JsonNode item : all) {
                if (!conversationName(item).toLowerCase(java.util.Locale.ROOT).contains(search)) continue;
                conversations.addElement(item);
                if (id(item).equals(activeId())) conversationList.setSelectedIndex(conversations.size() - 1);
            }
        } finally { replacingList = false; }
    }

    private void select(JsonNode conversation) {
        if (idOrEmpty(conversation).equals(activeId())) return;
        active = conversation;
        generation++;
        loadingHistory = false;
        historyDirty = false;
        pages = 1;
        messages.clear();
        input.setText("");
        more.setVisible(false);
        status.setText("");
        heading.setText(active == null ? "Chọn cuộc trò chuyện" : conversationName(active));
        enableActions();
        if (active != null) loadHistory();
    }

    private record History(List<JsonNode> messages, boolean hasMore, String readError) { }

    private void loadMore() { pages++; loadHistory(); }

    private void loadHistory() {
        if (closed || active == null) return;
        if (loadingHistory) { historyDirty = true; return; }
        loadingHistory = true;
        more.setEnabled(false);
        int selected = generation, total = pages;
        String path = CONVERSATIONS + "/" + activeId();
        boolean markRead = isShowing();
        async(() -> {
            var history = new ArrayList<JsonNode>();
            String cursor = "";
            for (int page = 0; page < total; page++) {
                var response = api.request("GET", path + "/messages?limit=30" +
                    (cursor.isEmpty() ? "" : "&cursor=" + ShrimpleApi.encode(cursor)), null);
                var batch = new ArrayList<JsonNode>();
                response.path("messages").forEach(batch::add);
                history.addAll(0, batch);
                cursor = response.path("nextCursor").asText("");
                if (cursor.isEmpty()) break;
            }
            String readError = null;
            if (markRead) {
                try { api.request("PATCH", path + "/read", null); }
                catch (Exception error) { readError = error.getMessage(); }
            }
            return new History(history, !cursor.isEmpty(), readError);
        }, history -> {
            if (closed || selected != generation) return;
            loadingHistory = false;
            if (historyDirty) { historyDirty = false; loadHistory(); return; }
            String chosen = idOrEmpty(messageList.getSelectedValue());
            int firstVisible = messageList.getFirstVisibleIndex();
            String anchor = firstVisible >= 0 && firstVisible < messages.size() ? id(messages.get(firstVisible)) : "";
            boolean atBottom = messageList.getLastVisibleIndex() >= messages.size() - 1;
            int oldSize = messages.size();
            messages.clear();
            history.messages().forEach(messages::addElement);
            int anchorIndex = -1;
            for (int index = 0; index < messages.size(); index++) {
                String messageId = id(messages.get(index));
                if (messageId.equals(chosen)) messageList.setSelectedIndex(index);
                if (messageId.equals(anchor)) anchorIndex = index;
            }
            if (oldSize == 0 || (atBottom && (total == 1 || anchorIndex <= firstVisible))) {
                messageList.ensureIndexIsVisible(messages.size() - 1);
            } else if (anchorIndex >= 0) {
                messageList.scrollRectToVisible(messageList.getCellBounds(anchorIndex, anchorIndex));
            }
            more.setVisible(history.hasMore());
            more.setEnabled(true);
            if (history.readError() != null) status.setText(history.readError());
            else if (markRead) loadConversations();
        }, error -> {
            if (closed || selected != generation) return;
            loadingHistory = false;
            more.setEnabled(true);
            if (error instanceof ShrimpleApi.ApiError rejected && (rejected.status == 403 || rejected.status == 404)) {
                select(null);
                loadConversations();
            }
            status.setText(error.getMessage());
            if (historyDirty) { historyDirty = false; loadHistory(); }
        });
    }

    private void enableActions() {
        boolean available = active != null;
        input.setEnabled(available);
        send.setEnabled(available && !sending);
        attach.setEnabled(available && !sending);
        details.setEnabled(available);
        actions.setEnabled(available && messageList.getSelectedValue() != null);
    }

    private void sendText() {
        String text = input.getText().strip();
        if (active != null && !sending && !text.isEmpty()) send(active, text, "text", null, false);
    }

    private void attachmentMenu() {
        JsonNode conversation = active;
        if (conversation == null || sending) return;
        var menu = new JPopupMenu();
        item(menu, "Ảnh hoặc tệp", this::attach);
        item(menu, "Ghi âm", () -> VoiceNote.record(this, temporary -> {
            if (closed || sending || !activeId().equals(id(conversation))) {
                try { java.nio.file.Files.deleteIfExists(temporary); } catch (java.io.IOException ignored) { }
            } else send(conversation, "", "audio", temporary, true);
        }));
        item(menu, "Chia sẻ tọa độ", () -> location(conversation));
        menu.show(attach, 0, attach.getHeight());
    }

    private void attach() {
        var chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION || active == null || sending) return;
        var file = chooser.getSelectedFile().toPath();
        String filename = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        String type = filename.matches(".*\\.(png|jpe?g|webp|gif)$") ? "image"
            : filename.matches(".*\\.(wav|mp3|ogg|m4a)$") ? "audio" : "file";
        send(active, "", type, file, false);
    }

    private void send(JsonNode conversation, String text, String type, java.nio.file.Path file, boolean removeFile) {
        sending = true;
        enableActions();
        status.setText("Đang gửi…");
        int selected = generation;
        async(() -> {
            ObjectNode message = ShrimpleApi.object().put("conversationId", id(conversation)).put("content", text).put("type", type);
            try {
                if (file != null) {
                    JsonNode uploaded = api.upload(MESSAGES + "/upload", "file", file, java.util.Map.of());
                    message.put(type.equals("image") ? "image" : "file", uploaded.path("url").asText())
                        .put("content", removeFile ? "Tin nhắn thoại" : uploaded.path("originalName").asText(file.getFileName().toString()));
                }
                boolean group = conversation.path("isGroup").asBoolean();
                if (!group) {
                    JsonNode peer = otherParticipant(conversation);
                    if (peer == null) throw new IllegalStateException("Không tìm thấy người nhận.");
                    message.put("recipientId", id(peer));
                }
                return api.request("POST", MESSAGES + (group ? "/group" : "/direct"), message);
            } finally {
                if (removeFile) try { java.nio.file.Files.deleteIfExists(file); } catch (java.io.IOException ignored) { }
            }
        }, result -> {
            sending = false;
            if (closed) return;
            enableActions();
            status.setText("");
            if (selected == generation && type.equals("text") && input.getText().strip().equals(text)) input.setText("");
            dirtyHistory = true;
            refresh();
        }, error -> {
            sending = false;
            if (closed) return;
            enableActions();
            status.setText(error.getMessage());
        });
    }

    private void act(String method, String path, JsonNode body, Consumer<JsonNode> then) {
        async(() -> api.request(method, path, body), result -> {
            if (!closed) then.accept(result);
        }, error -> { if (!closed) DesktopUi.error(this, error); });
    }

    private void changed(JsonNode ignored) { dirtyHistory = true; refresh(); }

    private void messageActions() {
        JsonNode message = messageList.getSelectedValue();
        if (message == null || active == null) return;
        String path = MESSAGES + "/" + id(message);
        String url = message.path("imgUrl").asText(message.path("fileUrl").asText(""));
        var menu = new JPopupMenu();
        if (!message.path("isRecalled").asBoolean()) {
            if (!url.isBlank()) item(menu, "Mở tệp hoặc ảnh", () -> openLink(this, url));
            if ("location".equals(message.path("messageType").asText())) item(menu, "Mở bản đồ", () -> openLocation(message));
            item(menu, "Bày tỏ cảm xúc", () -> {
                Object reaction = JOptionPane.showInputDialog(this, "Chọn cảm xúc", "Cảm xúc", JOptionPane.PLAIN_MESSAGE,
                    null, new String[]{"👍", "❤️", "😂", "😮", "😢", "😡"}, "👍");
                if (reaction != null) act("POST", MESSAGES + "/reaction",
                    ShrimpleApi.object().put("messageId", id(message)).put("reaction", reaction.toString()), this::changed);
            });
            item(menu, message.path("isPinned").asBoolean() ? "Bỏ ghim" : "Ghim", () -> act("PUT", path + "/pin", null, this::changed));
            item(menu, "Chuyển tiếp", () -> {
                var select = choose(all, "Chuyển tiếp đến", this::conversationName);
                if (!select.isEmpty()) {
                    var body = ShrimpleApi.object();
                    select.forEach(value -> body.withArray("targetConversationIds").add(id(value)));
                    act("POST", path + "/forward", body, this::changed);
                }
            });
            var poll = message.path("poll");
            if ("poll".equals(message.path("messageType").asText()) && !poll.path("closed").asBoolean()) {
                item(menu, "Bình chọn", () -> vote(message));
                if (id(poll.path("createdBy")).equals(userId) || !"member".equals(role(active, userId))) {
                    item(menu, "Kết thúc bình chọn", () -> {
                        if (DesktopUi.confirm(this, "Kết thúc bình chọn này?")) act("PUT", path + "/poll/close", null, this::changed);
                    });
                }
            }
            if (id(message.path("senderId")).equals(userId)) item(menu, "Thu hồi", () -> {
                if (DesktopUi.confirm(this, "Thu hồi tin nhắn này cho mọi người?")) act("PUT", path + "/recall", null, this::changed);
            });
        }
        item(menu, "Xóa với tôi", () -> {
            if (DesktopUi.confirm(this, "Xóa tin nhắn khỏi lịch sử của bạn?")) act("PUT", path + "/delete-for-me", null, this::changed);
        });
        menu.show(actions, 0, actions.getHeight());
    }

    private void details() {
        JsonNode conversation = active;
        if (conversation == null) return;
        String path = CONVERSATIONS + "/" + id(conversation);
        var menu = new JPopupMenu();
        if (call != null && !conversation.path("isGroup").asBoolean()) {
            JsonNode peer = otherParticipant(conversation);
            if (peer != null) {
                item(menu, "Gọi thoại", () -> call.accept(peer, false));
                item(menu, "Gọi video", () -> call.accept(peer, true));
            }
        }
        item(menu, "Tin nhắn đã ghim", () -> act("GET", path + "/pins", null,
            result -> showList("Tin nhắn đã ghim", result.path("pinnedMessages"), this::messageText)));
        item(menu, "Nội dung đã chia sẻ", () -> act("GET", path + "/media", null, this::media));
        if (draw != null) item(menu, "Vẽ trong cuộc trò chuyện", () -> draw.accept(conversation));
        if (conversation.path("isGroup").asBoolean()) {
            if (groupCall != null) item(menu, "Vào phòng thoại nhóm", () -> groupCall.accept(conversation));
            item(menu, "Thành viên", () -> members(conversation));
            item(menu, "Tạo bình chọn", () -> createPoll(conversation));
            item(menu, "Liên kết mời", () -> act("GET", path + "/invite", null, this::showInvite));
            if (!"member".equals(role(conversation, userId))) item(menu, "Thêm thành viên", () -> addMembers(conversation));
            if ("leader".equals(role(conversation, userId))) {
                item(menu, "Sửa thông tin nhóm", () -> editGroup(conversation));
                item(menu, "Đổi liên kết mời", () -> {
                    if (DesktopUi.confirm(this, "Thu hồi liên kết cũ và tạo liên kết mới?")) act("POST", path + "/invite", null, this::showInvite);
                });
                item(menu, "Xóa nhóm", () -> {
                    if (DesktopUi.confirm(this, "Xóa nhóm này cho mọi thành viên?")) act("DELETE", path + "/group", null, this::changed);
                });
            }
            item(menu, "Rời nhóm", () -> {
                if (DesktopUi.confirm(this, "Rời nhóm này?")) act("POST", path + "/leave", null, this::changed);
            });
        }
        menu.show(details, 0, details.getHeight());
    }

    private void vote(JsonNode message) {
        var options = asList(message.path("poll").path("options"));
        var chosen = choose(options, "Bình chọn", option -> option.path("text").asText());
        if (chosen.size() == 1) act("POST", MESSAGES + "/" + id(message) + "/vote",
            ShrimpleApi.object().put("optionId", chosen.get(0).path("id").asText()), this::changed);
        else if (chosen.size() > 1) status.setText("Chọn từng phương án để bình chọn.");
    }

    private void createPoll(JsonNode conversation) {
        var question = new JTextField(26);
        var choices = new JTextArea(5, 26);
        var multiple = new JCheckBox("Cho phép chọn nhiều phương án");
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Câu hỏi", question, "Mỗi dòng là một phương án", new JScrollPane(choices), multiple},
            "Tạo bình chọn", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        var body = ShrimpleApi.object().put("conversationId", id(conversation)).put("question", question.getText().strip())
            .put("allowMultiple", multiple.isSelected());
        choices.getText().lines().map(String::strip).filter(value -> !value.isEmpty()).forEach(body.withArray("options")::add);
        act("POST", MESSAGES + "/poll", body, this::changed);
    }

    private void createGroup() {
        act("GET", "/api/friends", null, result -> {
            String name = JOptionPane.showInputDialog(this, "Tên nhóm");
            if (name == null || name.isBlank()) return;
            var chosen = choose(asList(result.path("friends")), "Chọn ít nhất hai người bạn", DesktopUi::name);
            if (chosen.isEmpty()) return;
            if (chosen.size() < 2) { status.setText("Hãy chọn ít nhất hai người bạn."); return; }
            var body = ShrimpleApi.object().put("isGroup", true).put("name", name.strip());
            chosen.forEach(friend -> body.withArray("memberIds").add(id(friend)));
            act("POST", CONVERSATIONS, body, response -> openConversation(response.path("conversation")));
        });
    }

    private void addMembers(JsonNode conversation) {
        act("GET", "/api/friends", null, result -> {
            var candidates = asList(result.path("friends")).stream()
                .filter(friend -> asList(conversation.path("participants")).stream().noneMatch(member -> id(member).equals(id(friend)))).toList();
            var chosen = choose(candidates, "Thêm thành viên", DesktopUi::name);
            if (chosen.isEmpty()) return;
            var body = ShrimpleApi.object();
            chosen.forEach(friend -> body.withArray("memberIds").add(id(friend)));
            act("POST", CONVERSATIONS + "/" + id(conversation) + "/members", body, this::changed);
        });
    }

    private void members(JsonNode conversation) {
        var chosen = choose(asList(conversation.path("participants")), "Thành viên", user -> name(user) + "  ·  " + switch (user.path("role").asText()) {
            case "leader" -> "Trưởng nhóm";
            case "admin" -> "Quản trị viên";
            default -> "Thành viên";
        });
        if (chosen.size() != 1) return;
        var member = chosen.get(0);
        String ownRole = role(conversation, userId), targetRole = role(conversation, id(member));
        if (id(member).equals(userId) || "leader".equals(targetRole) || "member".equals(ownRole) ||
            ("admin".equals(ownRole) && "admin".equals(targetRole))) return;
        var options = "leader".equals(ownRole) ? new String[]{"Xóa thành viên",
            "admin".equals(targetRole) ? "Chuyển thành thành viên" : "Đặt làm quản trị viên", "Hủy"} : new String[]{"Xóa thành viên", "Hủy"};
        int choice = JOptionPane.showOptionDialog(this, label(name(member)), "Quản lý thành viên", JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE, null, options, "Hủy");
        String path = CONVERSATIONS + "/" + id(conversation) + "/members/" + id(member);
        if (choice == 0 && DesktopUi.confirm(this, "Xóa " + name(member) + " khỏi nhóm?")) act("DELETE", path, null, this::changed);
        if (choice == 1 && options.length == 3) act("PATCH", path + "/role",
            ShrimpleApi.object().put("role", "admin".equals(targetRole) ? "member" : "admin"), this::changed);
    }

    private void editGroup(JsonNode conversation) {
        var group = conversation.path("group");
        var name = new JTextField(group.path("name").asText(), 26);
        var description = new JTextArea(group.path("descriptionGroup").asText(""), 4, 26);
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Tên nhóm", name, "Mô tả", new JScrollPane(description)},
            "Sửa nhóm", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        act("PATCH", CONVERSATIONS + "/" + id(conversation) + "/group",
            ShrimpleApi.object().put("name", name.getText().strip()).put("descriptionGroup", description.getText().strip()), this::changed);
    }

    private void showInvite(JsonNode result) {
        String url = config.webUrl() + "/groups/join/" + result.path("token").asText();
        var field = new JTextField(url, 40);
        field.setEditable(false);
        field.selectAll();
        async(() -> InviteQr.render(url), image -> {
            if (closed) return;
            var qr = new JLabel(new ImageIcon(image), SwingConstants.CENTER);
            if (JOptionPane.showOptionDialog(this, new Object[]{qr, field}, "Liên kết mời", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, new String[]{"Sao chép", "Đóng"}, "Đóng") == 0) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
            }
        }, error -> DesktopUi.error(this, error));
    }

    private void joinGroup() {
        var field = new JTextField(38);
        int action = JOptionPane.showOptionDialog(this, new Object[]{"Dán liên kết hoặc mã mời nhóm", field},
            "Lời mời tham gia nhóm", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null,
            new String[]{"Xem trước", "Đọc ảnh QR", "Hủy"}, "Xem trước");
        if (action == 0) previewInvite(field.getText());
        else if (action == 1) {
            var chooser = new JFileChooser();
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                var file = chooser.getSelectedFile().toPath();
                async(() -> InviteQr.read(file), this::previewInvite, error -> DesktopUi.error(this, error));
            }
        }
    }

    private void previewInvite(String entered) {
        if (closed) return;
        var match = java.util.regex.Pattern.compile("(?:^|/)([a-fA-F0-9]{64}|[a-fA-F0-9]{24})/?(?:[?#].*)?$").matcher(entered.strip());
        if (!match.find()) { status.setText("Liên kết mời không hợp lệ."); return; }
        String path = CONVERSATIONS + "/invites/" + match.group(1).toLowerCase(java.util.Locale.ROOT);
        act("GET", path, null, result -> {
            var group = result.path("group");
            if (DesktopUi.confirm(this, "Mở nhóm “" + group.path("name").asText() + "” (" + group.path("memberCount").asInt() + " thành viên)?"))
                act("POST", path + "/join", null, response -> openConversation(response.path("conversation")));
        });
    }

    void openConversation(JsonNode conversation) {
        select(conversation);
        loadConversations();
    }

    private void location(JsonNode conversation) {
        var lat = new JTextField(14);
        var lng = new JTextField(14);
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Vĩ độ", lat, "Kinh độ", lng}, "Chia sẻ tọa độ",
            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION || sending) return;
        try {
            double latitude = Double.parseDouble(lat.getText()), longitude = Double.parseDouble(lng.getText());
            if (!(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180)) throw new NumberFormatException();
            var coordinates = ShrimpleApi.object().put("lat", latitude).put("lng", longitude).put("address", "Vị trí đã chia sẻ");
            send(conversation, coordinates.toString(), "location", null, false);
        } catch (NumberFormatException error) { status.setText("Tọa độ không hợp lệ."); }
    }

    private void openLocation(JsonNode message) {
        try {
            var coords = JSON.readTree(message.path("content").asText());
            double lat = coords.path("lat").asDouble(Double.NaN), lng = coords.path("lng").asDouble(Double.NaN);
            if (!(Math.abs(lat) <= 90 && Math.abs(lng) <= 180)) throw new IllegalArgumentException();
            openLink(this, "https://www.google.com/maps/search/?api=1&query=" + lat + "%2C" + lng);
        } catch (Exception error) { status.setText("Tin nhắn không chứa tọa độ hợp lệ."); }
    }

    private void media(JsonNode result) {
        var files = new ArrayList<JsonNode>();
        result.elements().forEachRemaining(values -> values.forEach(files::add));
        var chosen = choose(files, "Nội dung đã chia sẻ", file -> file.path("fileName").asText("Ảnh"));
        if (chosen.size() == 1) {
            var file = chosen.get(0);
            openLink(this, file.path("url").asText(file.path("imgUrl").asText(file.path("fileUrl").asText())));
        }
    }

    private void showList(String title, JsonNode items, java.util.function.Function<JsonNode, String> formatter) {
        choose(asList(items), title, formatter);
    }

    private List<JsonNode> choose(List<JsonNode> items, String title, java.util.function.Function<JsonNode, String> formatter) {
        if (items.isEmpty()) { JOptionPane.showMessageDialog(this, "Danh sách trống.", title, JOptionPane.INFORMATION_MESSAGE); return List.of(); }
        var model = new DefaultListModel<JsonNode>();
        items.forEach(model::addElement);
        var list = new JList<>(model);
        styleList(list);
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setCellRenderer((view, item, index, selected, focus) -> cell(formatter.apply(item), "", selected, focus));
        var scroll = scroll(list);
        scroll.setPreferredSize(new Dimension(370, Math.min(290, items.size() * 42 + 10)));
        int result = JOptionPane.showConfirmDialog(this, scroll, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return result == JOptionPane.OK_OPTION ? list.getSelectedValuesList() : List.of();
    }

    private String conversationName(JsonNode conversation) {
        if (conversation.path("isGroup").asBoolean()) return conversation.path("group").path("name").asText("Nhóm");
        JsonNode other = otherParticipant(conversation);
        return other == null ? "Cuộc trò chuyện" : name(other);
    }

    private JsonNode otherParticipant(JsonNode conversation) {
        for (JsonNode member : conversation.path("participants")) if (!id(member).equals(userId)) return member;
        return null;
    }

    private String participantName(String sender) {
        if (active != null) for (JsonNode member : active.path("participants")) if (id(member).equals(sender)) return name(member);
        return "Người dùng";
    }

    private static String role(JsonNode conversation, String user) {
        for (JsonNode member : conversation.path("participants")) if (id(member).equals(user)) return member.path("role").asText("member");
        return "member";
    }

    private String activeId() { return idOrEmpty(active); }
    private static String idOrEmpty(JsonNode node) { return node == null ? "" : id(node); }

    static List<JsonNode> asList(JsonNode items) {
        var values = new ArrayList<JsonNode>();
        if (items.isArray()) items.forEach(values::add);
        return values;
    }

    private String messageText(JsonNode message) {
        if (message.path("isRecalled").asBoolean()) return "Tin nhắn đã được thu hồi";
        String content = message.path("content").asText("");
        String text = switch (message.path("messageType").asText("text")) {
            case "poll" -> {
                var poll = message.path("poll");
                var summary = new StringBuilder(poll.path("question").asText()).append(poll.path("closed").asBoolean() ? " (đã kết thúc)" : "");
                for (JsonNode option : poll.path("options")) summary.append("\n").append(option.path("text").asText())
                    .append("  ·  ").append(option.path("votes").size()).append(" phiếu");
                yield summary.toString();
            }
            case "location" -> "Vị trí đã chia sẻ";
            case "image" -> content.isBlank() ? "Ảnh" : content;
            case "video" -> content.isBlank() ? "Video" : content;
            case "audio" -> "Tin nhắn thoại";
            case "file" -> content.isBlank() ? "Tệp đính kèm" : content;
            case "group_call" -> message.path("callStatus").asText().equals("active") ? "Cuộc gọi nhóm đang diễn ra" : "Cuộc gọi nhóm đã kết thúc";
            default -> content;
        };
        var reactions = new java.util.LinkedHashMap<String, Integer>();
        for (JsonNode reaction : message.path("reactions")) reactions.merge(reaction.path("reaction").asText(), 1, Integer::sum);
        if (!reactions.isEmpty()) text += "\n" + reactions.entrySet().stream()
            .map(entry -> entry.getKey() + " " + entry.getValue()).collect(java.util.stream.Collectors.joining("  "));
        return text;
    }

    private static String time(JsonNode message) {
        try { return DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(message.path("createdAt").asText())); }
        catch (java.time.DateTimeException ignored) { return ""; }
    }

    private static void styleInput(JTextField field) {
        field.setBackground(PANEL);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(7, 10, 7, 10)));
    }

    private static final class PromptField extends JTextField {
        private final String hint;
        PromptField(String hint) { this.hint = hint; }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (getDocument().getLength() != 0) return;
            graphics.setColor(isEnabled() ? MUTED : BORDER);
            var metrics = graphics.getFontMetrics(getFont());
            graphics.drawString(hint, getInsets().left, (getHeight() + metrics.getAscent() - metrics.getDescent()) / 2);
        }
    }

    static void styleList(JList<?> list) {
        list.setBackground(BACKGROUND);
        list.setForeground(TEXT);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    }

    static JPanel cell(String title, String subtitle, boolean selected, boolean focus) {
        var panel = panel(new BorderLayout(0, 4), selected ? new Color(43, 34, 30) : BACKGROUND);
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(focus ? ACCENT : panel.getBackground()),
            new EmptyBorder(7, 10, 7, 10)));
        var name = label(title);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        panel.add(name, BorderLayout.NORTH);
        if (!subtitle.isBlank()) {
            JTextArea text = new JTextArea(subtitle);
            text.setForeground(MUTED);
            text.setOpaque(false);
            text.setLineWrap(true);
            text.setWrapStyleWord(true);
            text.setColumns(34);
            panel.add(text, BorderLayout.CENTER);
        }
        return panel;
    }

    private static JPanel bubble(String title, String body, boolean own, boolean selected, boolean focus, int viewWidth) {
        var wrap = panel(new BorderLayout(), BACKGROUND);
        wrap.setBorder(new EmptyBorder(3, 14, 3, 14));
        Color fill = own ? new Color(125, 53, 18) : new Color(47, 51, 54);
        var bubble = new JPanel(new BorderLayout(0, 4)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(selected ? fill.brighter() : fill);
                drawing.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                if (focus) { drawing.setColor(ACCENT); drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18); }
                drawing.dispose();
            }
        };
        bubble.setOpaque(false);
        bubble.setBorder(new EmptyBorder(7, 11, 8, 11));
        var heading = label(title);
        heading.setForeground(new Color(227, 213, 207));
        heading.setFont(heading.getFont().deriveFont(11f));
        var text = new JTextArea(body);
        text.setForeground(TEXT);
        text.setOpaque(false);
        text.setWrapStyleWord(true);
        text.setLineWrap(true);
        int max = Math.max(160, Math.min(500, viewWidth * 2 / 3));
        int min = Math.max(110, Math.min(max, heading.getPreferredSize().width + 22));
        int width = Math.min(max, Math.max(min, text.getFontMetrics(text.getFont()).stringWidth(body) + 26));
        text.setSize(width - 22, Short.MAX_VALUE);
        bubble.setPreferredSize(new Dimension(width, heading.getPreferredSize().height + text.getPreferredSize().height + 19));
        bubble.add(heading, BorderLayout.NORTH);
        bubble.add(text, BorderLayout.CENTER);
        wrap.add(bubble, own ? BorderLayout.EAST : BorderLayout.WEST);
        return wrap;
    }

    static JPanel row(JButton... buttons) {
        var row = panel(new FlowLayout(FlowLayout.LEFT, 5, 0), BACKGROUND);
        for (JButton button : buttons) row.add(button);
        return row;
    }

    private static void item(JPopupMenu menu, String caption, Runnable action) {
        var item = new JMenuItem(caption);
        item.addActionListener(event -> action.run());
        menu.add(item);
    }

    @FunctionalInterface
    private interface DocumentChanges extends javax.swing.event.DocumentListener {
        void changed();
        @Override default void insertUpdate(javax.swing.event.DocumentEvent event) { changed(); }
        @Override default void removeUpdate(javax.swing.event.DocumentEvent event) { changed(); }
        @Override default void changedUpdate(javax.swing.event.DocumentEvent event) { changed(); }
    }
}
