package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.*;
import java.util.function.Consumer;
import java.util.concurrent.Callable;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class AccountPanel extends JPanel {
    private final ShrimpleApi api;
    private final String webUrl;
    private final String ownId;
    private final Consumer<JsonNode> openConversation;
    private final Consumer<String> openPosts;
    private final Consumer<Boolean> onlineVisibility;
    private final Runnable signedOut;
    private final JPanel rows = panel(new GridLayout(0, 1, 0, 5), BACKGROUND);
    private final JPanel header = panel(new BorderLayout(0, 8), BACKGROUND);
    private final JPanel items = panel(new BorderLayout(), BACKGROUND);
    private String screen = "";
    private int generation;
    private boolean closed;

    AccountPanel(ShrimpleApi api, String webUrl, JsonNode user, Consumer<JsonNode> openConversation, Consumer<String> openPosts,
                 Consumer<Boolean> onlineVisibility, Runnable signedOut) {
        super(new BorderLayout(0, 12));
        this.api = api;
        this.webUrl = webUrl;
        this.ownId = id(user);
        this.openConversation = openConversation;
        this.openPosts = openPosts;
        this.onlineVisibility = onlineVisibility;
        this.signedOut = signedOut;
        setBackground(BACKGROUND);
        setBorder(new EmptyBorder(18, 20, 14, 20));
        add(header, BorderLayout.NORTH);
        items.add(rows, BorderLayout.NORTH);
        add(scroll(items), BorderLayout.CENTER);
    }

    void close() { closed = true; }

    void event(String name) {
        if (!isShowing() || closed) return;
        if ("notifications".equals(screen) && name.equals("newNotification")) showNotifications();
        if ("friends".equals(screen) && (name.equals("newFriendRequest") || name.startsWith("friendRequest"))) showFriends();
    }

    void showFriends() {
        var query = new JTextField(20);
        var tools = panel(new FlowLayout(FlowLayout.LEFT), BACKGROUND);
        tools.add(query);
        var search = button("Tìm theo tên tài khoản", () -> {
            String term = query.getText().strip().replaceFirst("^@", "");
            if (term.isBlank()) return;
            if (!term.matches("[A-Za-z0-9_]+")) {
                error(this, new IllegalArgumentException("Tên tài khoản chỉ gồm chữ cái, chữ số và dấu gạch dưới."));
                return;
            }
            begin("search", "Kết quả tìm bạn", button("Quay lại bạn bè", this::showFriends));
            display(() -> api.request("GET", "/api/users/get-user-by-username?username=" + ShrimpleApi.encode(term), null),
                value -> value.forEach(person -> userRow(person, false)));
        });
        query.addActionListener(event -> search.doClick());
        tools.add(search);
        tools.add(button("Tải lại", this::showFriends));
        begin("friends", "Bạn bè", tools);
        record Friends(JsonNode friends, JsonNode requests, JsonNode suggestions) { }
        display(() -> new Friends(api.request("GET", "/api/friends", null), api.request("GET", "/api/friends/requests", null),
            api.request("GET", "/api/friends/suggestions", null)), data -> {
            section("Bạn bè");
            data.friends().path("friends").forEach(person -> userRow(person, true));
            section("Lời mời đã nhận");
            data.requests().path("received").forEach(request -> {
                String path = "/api/friends/request/" + id(request);
                addRow(name(request.path("from")), request.path("message").asText(""),
                    button("Chấp nhận", () -> change("POST", path + "/accept", null, this::showFriends)),
                    button("Từ chối", () -> change("POST", path + "/decline", null, this::showFriends)));
            });
            section("Lời mời đã gửi");
            data.requests().path("sent").forEach(request -> addRow(name(request.path("to")), "Đang chờ phản hồi"));
            section("Gợi ý kết bạn");
            data.suggestions().forEach(person -> userRow(person, false));
        });
    }

    private void userRow(JsonNode person, boolean friend) {
        String userId = id(person);
        if (userId.isBlank() || ownId.equals(userId)) return;
        var profile = button("Hồ sơ", () -> showOtherProfile(userId));
        if (friend) {
            addRow(name(person), person.path("username").asText(""), profile,
                button("Nhắn tin", () -> display(() -> api.request("POST", "/api/conversations",
                    ShrimpleApi.object().put("isGroup", false).put("recipientId", userId)),
                    result -> openConversation.accept(result.path("conversation")))),
                button("Hủy kết bạn", () -> {
                    if (DesktopUi.confirm(this, "Hủy kết bạn với " + name(person) + "?"))
                        change("POST", "/api/friends/unFriend/" + userId, null, this::showFriends);
                }));
        } else addRow(name(person), person.path("username").asText(""), profile, button("Kết bạn", () -> {
            String message = JOptionPane.showInputDialog(this, "Lời nhắn kèm theo");
            if (message != null) change("POST", "/api/friends/request", ShrimpleApi.object().put("to", userId)
                .put("message", message), this::showFriends);
        }));
    }

    void showNotifications() {
        String path = "/api/notifications";
        begin("notifications", "Thông báo", ChatPanel.row(
            button("Đánh dấu tất cả đã đọc", () -> change("PUT", path + "/read-all", null, this::showNotifications)),
            button("Xóa tất cả", () -> {
                if (DesktopUi.confirm(this, "Xóa tất cả thông báo?")) change("DELETE", path + "/all", null, this::showNotifications);
            })));
        display(() -> api.request("GET", path, null), result -> {
            if (result.isEmpty()) section("Chưa có thông báo");
            result.forEach(item -> {
                String title = name(item.path("sender")) + " · " + switch (item.path("type").asText()) {
                    case "like" -> "Thích bài viết";
                    case "comment" -> "Bình luận";
                    case "reply" -> "Trả lời bình luận";
                    case "friend_request" -> "Gửi lời mời kết bạn";
                    case "friend_accept" -> "Chấp nhận kết bạn";
                    case "mention" -> "Nhắc đến bạn";
                    default -> "Thông báo";
                };
                addRow((item.path("isRead").asBoolean() ? "" : "• ") + title, item.path("text").asText(""),
                    button("Đã đọc", () -> change("PUT", path + "/" + id(item) + "/read", null, this::showNotifications)),
                    button("Xóa", () -> {
                        if (DesktopUi.confirm(this, "Xóa thông báo này?")) change("DELETE", path + "/" + id(item), null, this::showNotifications);
                    }));
            });
        });
    }

    private void showOtherProfile(String userId) {
        begin("profile", "Hồ sơ", button("Quay lại bạn bè", this::showFriends));
        display(() -> api.request("GET", "/api/users/" + userId, null), person -> {
            // The public profile endpoint returns extra fields. Only display the public summary here.
            addRow(name(person), "@" + person.path("username").asText(""), button("Bài viết", () -> openPosts.accept(userId)),
                button("Chặn", () -> {
                    if (DesktopUi.confirm(this, "Chặn " + name(person) + "?"))
                        change("POST", "/api/users/block", ShrimpleApi.object().put("userId", userId), this::showBlocked);
                }));
        });
    }

    void showProfile() {
        begin("profile", "Hồ sơ của tôi", panel(new BorderLayout(), BACKGROUND));
        display(() -> api.request("GET", "/api/users/" + ownId, null), person -> {
            section("HỒ SƠ CỦA TÔI");
            addRow(name(person), "@" + person.path("username").asText(""), button("Bài viết", () -> openPosts.accept(ownId)),
                button("Mã QR kết bạn", () -> InviteQr.show(this, "Mã QR kết bạn của tôi",
                    webUrl + "/feed/profile/" + ownId + "?action=add_friend")),
                button("Sửa hồ sơ", () -> editProfile(person)), button("Đổi ảnh", this::editAvatar));
            section("THÔNG TIN CÁ NHÂN");
            addRow("Giới thiệu", person.path("bio").asText("Chưa cập nhật"));
            addRow("Trường học", person.path("school").asText("Chưa cập nhật"));
            addRow("Chuyên ngành", person.path("major").asText("Chưa cập nhật"));
            addRow("Công việc", person.path("workplace").asText("Chưa cập nhật"));
            String province = person.path("location").path("province").asText("");
            addRow("Vị trí hồ sơ", province.isBlank() ? "Chưa cập nhật" : province,
                button("Chỉnh sửa", () -> editLocation(person)));
        });
    }

    void showSettings() {
        begin("settings", "Cài đặt", panel(new BorderLayout(), BACKGROUND));
        display(() -> api.request("GET", "/api/users/" + ownId, null), person -> {
            section("THÔNG BÁO");
            var settings = person.path("settings");
            addRow("Tùy chọn thông báo",
                "Âm thanh: " + (settings.path("soundEnabled").asBoolean(true) ? "Bật" : "Tắt") +
                    " · Thông báo desktop: " + (settings.path("desktopNotifications").asBoolean() ? "Bật" : "Tắt"),
                button("Chỉnh sửa", () -> editNotificationSettings(person)));
            section("QUYỀN RIÊNG TƯ");
            addRow("Ai có thể nhắn tin", messageAudience(person.path("privacy").path("whoCanMessage").asText("Everyone")),
                button("Chỉnh sửa", () -> editPrivacy(person.path("privacy"))));
            section("BẢO MẬT TÀI KHOẢN");
            addRow("Mật khẩu", "Đổi mật khẩu tài khoản Shrimple", button("Đổi mật khẩu", this::changePassword));
            addRow("Danh sách chặn", "Quản lý các tài khoản bạn đã chặn", button("Mở danh sách", this::showBlocked));
            section("QUẢN LÝ TÀI KHOẢN");
            addRow("Xóa tài khoản", "Bài viết và tin nhắn đã gửi có thể vẫn còn trên máy chủ.",
                button("Xóa tài khoản", this::deleteAccount));
        });
    }

    private static String messageAudience(String value) {
        return switch (value) {
            case "Friends" -> "Chỉ bạn bè";
            case "Nobody" -> "Không ai";
            default -> "Mọi người";
        };
    }

    private void editPrivacy(JsonNode privacy) {
        var form = new JPanel(new GridLayout(0, 1, 0, 4));
        var toggles = new java.util.LinkedHashMap<String, JCheckBox>();
        for (String[] entry : new String[][]{{"showOnlineStatus", "Hiện trạng thái trực tuyến"}, {"showBirthday", "Hiện ngày sinh"},
            {"showBio", "Hiện giới thiệu"}, {"showWorkplace", "Hiện công việc"}, {"showSchool", "Hiện trường học"},
            {"showLocation", "Hiện vị trí"}}) {
            var toggle = new JCheckBox(entry[1], privacy.path(entry[0]).asBoolean(true));
            form.add(toggle);
            toggles.put(entry[0], toggle);
        }
        String[] values = {"full", "day_month", "friends", "private"};
        var birthday = new JComboBox<>(new String[]{"Đầy đủ", "Ngày và tháng", "Chỉ bạn bè", "Riêng tư"});
        birthday.setSelectedIndex(Math.max(0, java.util.Arrays.asList(values).indexOf(privacy.path("birthdayVisibility").asText())));
        form.add(new JLabel("Quyền nhìn thấy ngày sinh"));
        form.add(birthday);
        String[] audiences = {"Everyone", "Friends", "Nobody"};
        var message = new JComboBox<>(new String[]{"Mọi người", "Bạn bè", "Không ai"});
        message.setSelectedIndex(Math.max(0, java.util.Arrays.asList(audiences).indexOf(privacy.path("whoCanMessage").asText())));
        form.add(new JLabel("Ai có thể nhắn tin"));
        form.add(message);
        if (JOptionPane.showConfirmDialog(this, form, "Quyền riêng tư", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        var body = ShrimpleApi.object().put("birthdayVisibility", values[birthday.getSelectedIndex()])
            .put("whoCanMessage", audiences[message.getSelectedIndex()]);
        toggles.forEach((key, toggle) -> body.put(key, toggle.isSelected()));
        change("PUT", "/api/users/privacy", body, () -> {
            onlineVisibility.accept(body.path("showOnlineStatus").asBoolean());
            showSettings();
        });
    }

    private void editLocation(JsonNode profile) {
        var location = profile.path("location");
        var form = new JPanel(new GridLayout(0, 2, 8, 4));
        var fields = new java.util.LinkedHashMap<String, JTextField>();
        for (String[] entry : new String[][]{{"province", "Tỉnh"}, {"city", "Thành phố"}, {"ward", "Phường/xã"}, {"country", "Quốc gia"}}) {
            var field = new JTextField(location.path(entry[0]).asText(""), 18);
            fields.put(entry[0], field);
            form.add(new JLabel(entry[1]));
            form.add(field);
        }
        if (JOptionPane.showConfirmDialog(this, form, "Vị trí hồ sơ", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        var body = ShrimpleApi.object();
        var updated = body.putObject("location");
        fields.forEach((key, field) -> updated.put(key, field.getText().strip()));
        change("PUT", "/api/users/update-profile", body, this::showProfile);
    }

    private void deleteAccount() {
        if (!DesktopUi.confirm(this, "Xóa tài khoản Shrimple này? Bài viết và tin nhắn đã gửi có thể vẫn còn trên máy chủ.")) return;
        // Complete sign-out even if the settings panel changes while deletion is in flight.
        async(() -> api.request("DELETE", "/api/users/account", null), result -> { if (!closed) signedOut.run(); },
            failure -> { if (!closed) error(this, failure); });
    }

    private void showBlocked() {
        String returnScreen = screen;
        Runnable back = "settings".equals(returnScreen) ? this::showSettings
            : "friends".equals(returnScreen) ? this::showFriends : this::showProfile;
        begin("blocked", "Tài khoản đã chặn", button("Quay lại", back));
        display(() -> api.request("GET", "/api/users/blocked", null), values -> {
            if (values.isEmpty()) section("Danh sách trống");
            values.forEach(person -> addRow(name(person), person.path("username").asText(""), button("Bỏ chặn", () ->
                change("POST", "/api/users/unblock", ShrimpleApi.object().put("userId", id(person)), this::showBlocked))));
        });
    }

    private void editProfile(JsonNode person) {
        ObjectNode body = profileForm(this, person, false);
        if (body != null) change("PUT", "/api/users/update-profile", body, this::showProfile);
    }

    private void editAvatar() {
        var chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Ảnh", "jpg", "jpeg", "png", "gif", "webp"));
        chooser.setAcceptAllFileFilterUsed(false);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        var file = chooser.getSelectedFile().toPath();
        display(() -> api.multipart("PUT", "/api/users/update-profile", "avatar", java.util.List.of(file), java.util.Map.of()),
            result -> showProfile());
    }

    private void editNotificationSettings(JsonNode person) {
        var settings = person.path("settings");
        var sound = new JCheckBox("Âm thanh", settings.path("soundEnabled").asBoolean(true));
        var desktop = new JCheckBox("Thông báo trên máy tính", settings.path("desktopNotifications").asBoolean());
        if (JOptionPane.showConfirmDialog(this, new Object[]{sound, desktop}, "Cài đặt thông báo",
            JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) change("PUT", "/api/users/settings",
            ShrimpleApi.object().put("soundEnabled", sound.isSelected()).put("desktopNotifications", desktop.isSelected()), this::showSettings);
    }

    private void changePassword() {
        var current = new JPasswordField(22);
        var next = new JPasswordField(22);
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Mật khẩu hiện tại", current, "Mật khẩu mới", next},
            "Đổi mật khẩu", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        change("PUT", "/api/auth/change-password", ShrimpleApi.object().put("oldPassword", new String(current.getPassword()))
            .put("newPassword", new String(next.getPassword())), () -> JOptionPane.showMessageDialog(this, "Đã đổi mật khẩu."));
    }

    static void completeProfile(JFrame parent, ShrimpleApi api, JsonNode user, Consumer<JsonNode> success, Runnable cancel) {
        ObjectNode body = profileForm(parent, user, true);
        if (body == null) { cancel.run(); return; }
        async(() -> api.request("PATCH", "/api/users/complete-profile", body), result -> success.accept(result.path("user")),
            failure -> {
                error(parent, failure);
                completeProfile(parent, api, body, success, cancel);
            });
    }

    private static ObjectNode profileForm(Component parent, JsonNode person, boolean complete) {
        var form = new JPanel(new GridLayout(0, 2, 8, 6));
        var fields = new java.util.LinkedHashMap<String, JTextField>();
        String[][] entries = {{"displayName", "Tên hiển thị"}, {"username", "Tên tài khoản"}, {"birthday", "Ngày sinh (YYYY-MM-DD)"},
            {"bio", "Giới thiệu"}, {"school", "Trường học"}, {"major", "Chuyên ngành"}, {"workplace", "Công việc"}};
        for (String[] entry : entries) {
            String value = person.path(entry[0]).asText("");
            if (entry[0].equals("birthday") && value.length() > 10) value = value.substring(0, 10);
            var field = new JTextField(value, 22);
            fields.put(entry[0], field);
            form.add(new JLabel(entry[1]));
            form.add(field);
        }
        String[] genderValues = {"other", "female", "male"};
        var gender = new JComboBox<>(new String[]{"Khác", "Nữ", "Nam"});
        gender.setSelectedIndex(Math.max(0, java.util.Arrays.asList(genderValues).indexOf(person.path("gender").asText())));
        form.add(new JLabel("Giới tính"));
        form.add(gender);
        if (JOptionPane.showConfirmDialog(parent, form, complete ? "Hoàn tất hồ sơ" : "Sửa hồ sơ",
            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return null;
        var body = ShrimpleApi.object();
        fields.forEach((key, field) -> body.put(key, field.getText().strip()));
        return body.put("gender", genderValues[gender.getSelectedIndex()]);
    }

    private void begin(String screen, String title, Component controls) {
        this.screen = screen;
        generation++;
        header.removeAll();
        var heading = label(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 22f));
        header.add(heading, BorderLayout.NORTH);
        styleControls(controls);
        header.add(controls, BorderLayout.CENTER);
        rows.removeAll();
        revalidate();
        repaint();
    }

    private void section(String text) {
        var title = label(text);
        title.setForeground(ACCENT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 11f));
        title.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
            new EmptyBorder(12, 8, 6, 8)));
        rows.add(title);
    }

    private void addRow(String title, String description, JButton... commands) {
        var row = ChatPanel.cell(title, description, false, false);
        if (commands.length > 0) {
            for (JButton command : commands) styleActionButton(command);
            row.add(ChatPanel.row(commands), BorderLayout.EAST);
        }
        rows.add(row);
    }

    private static void styleActionButton(JButton button) {
        button.setFont(button.getFont().deriveFont(Font.BOLD, 11f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBackground(new Color(25, 28, 33));
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(DesktopUi.BORDER, 1, true), new EmptyBorder(6, 9, 6, 9)));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) { button.setBackground(new Color(42, 33, 28)); }
            @Override public void mouseExited(java.awt.event.MouseEvent event) { button.setBackground(new Color(25, 28, 33)); }
        });
    }

    private static void styleControls(Component component) {
        if (component instanceof JButton button) styleActionButton(button);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) styleControls(child);
        }
    }

    private <T> void display(Callable<T> request, Consumer<T> success) {
        int requested = generation;
        async(request, result -> {
            if (closed || requested != generation) return;
            success.accept(result);
            rows.revalidate();
            rows.repaint();
        }, failure -> {
            if (!closed && requested == generation) error(this, failure);
        });
    }

    private void change(String method, String path, JsonNode body, Runnable complete) {
        display(() -> api.request(method, path, body), result -> complete.run());
    }
}
