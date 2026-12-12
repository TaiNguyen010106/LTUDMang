package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Path2D;
import java.nio.file.Path;

public final class ShrimpleDesktop {
    private static final Color BACKGROUND = Color.BLACK;
    private static final Color PANEL = new Color(14, 16, 20);
    private static final Color ACCENT = new Color(229, 109, 50);
    private final DesktopConfig config;
    private ShrimpleApi api;
    private JFrame frame;
    private JsonNode user;
    private ChatPanel chat;
    private Realtime realtime;
    private DirectCalls calls;
    private GroupCalls groupCalls;
    private JPanel views;
    private CardLayout layout;
    private AccountPanel account;
    private FeedPanel feed;
    private final java.util.Map<String, JButton> navigation = new java.util.LinkedHashMap<>();
    private boolean authenticating;

    private ShrimpleDesktop(DesktopConfig config) {
        this.config = config;
        this.api = new ShrimpleApi(config.apiUrl());
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                new ShrimpleDesktop(DesktopConfig.load(Path.of("desktop.properties"))).showLogin();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "Không khởi động được Shrimple: " + e.getMessage(), "Shrimple", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private void showLogin() {
        if (frame == null) {
            frame = new JFrame("Shrimple");
            frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
            frame.setMinimumSize(new Dimension(800, 650));
            frame.setSize(1120, 760);
            frame.setLocationRelativeTo(null);
            frame.addWindowFocusListener(new WindowAdapter() {
                @Override public void windowGainedFocus(WindowEvent event) {
                    if (chat != null) chat.windowFocused();
                }
            });
        }
        frame.setTitle("Shrimple");
        JPanel root = new JPanel(new BorderLayout()); root.setBackground(Color.BLACK);
        JPanel main = new JPanel(new GridLayout(1, 2, 16, 0)); main.setOpaque(false);
        main.setBorder(new EmptyBorder(24, 36, 16, 36));
        JPanel brandStage = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new RadialGradientPaint(getWidth() * .05f, getHeight() * .08f, Math.max(getWidth(), getHeight()) * .76f,
                    new float[]{0f, .45f, 1f}, new Color[]{new Color(249, 115, 22, 28), new Color(249, 115, 22, 7), new Color(0, 0, 0, 0)}));
                g.fillRect(0, 0, getWidth(), getHeight());
                for (int i = 0; i < 6; i++) {
                    int start = -getHeight() / 2 + i * 75;
                    Path2D ray = new Path2D.Float();
                    ray.moveTo(0, start); ray.lineTo(0, start + 10); ray.lineTo(getWidth(), start + getWidth() * .38 + 10);
                    ray.lineTo(getWidth(), start + getWidth() * .38); ray.closePath();
                    g.setPaint(new GradientPaint(0, start, new Color(249, 115, 22, 15), getWidth(), start + getWidth() * .38f, new Color(249, 115, 22, 0)));
                    g.fill(ray);
                }
                g.dispose();
            }
        };
        brandStage.setOpaque(false); brandStage.setLayout(new BoxLayout(brandStage, BoxLayout.Y_AXIS));
        JLabel logo = new JLabel(); logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        var logoUrl = ShrimpleDesktop.class.getResource("/assets/logo_remove_bg.png");
        if (logoUrl != null) {
            Image source = new ImageIcon(logoUrl).getImage();
            int logoWidth = 330;
            int logoHeight = Math.max(1, source.getHeight(null) * logoWidth / source.getWidth(null));
            ImageIcon icon = new ImageIcon(source.getScaledInstance(logoWidth, logoHeight, Image.SCALE_SMOOTH));
            logo.setIcon(icon);
        } else logo.setText("S");
        brandStage.add(Box.createVerticalGlue()); brandStage.add(logo); brandStage.add(Box.createVerticalGlue());

        JPanel right = new JPanel(new GridBagLayout()); right.setOpaque(false);
        JPanel card = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0, 0, 0, 110)); g.fillRoundRect(4, 8, getWidth() - 8, getHeight() - 12, 28, 28);
                g.setColor(new Color(14, 16, 20, 242)); g.fillRoundRect(0, 0, getWidth() - 8, getHeight() - 12, 24, 24);
                g.setColor(new Color(255, 255, 255, 20)); g.drawRoundRect(0, 0, getWidth() - 9, getHeight() - 13, 24, 24);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(37, 38, 34, 46));
        card.setPreferredSize(new Dimension(490, 540));
        card.setMinimumSize(new Dimension(320, 510));
        card.setMaximumSize(new Dimension(490, 560));
        JLabel title = label("Đăng nhập vào Shrimple", 22, new Color(231, 233, 234), true);
        JButton google = button("G   Tiếp tục với Google", new Color(22, 24, 28));
        google.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(47, 51, 54)), new EmptyBorder(12, 14, 12, 14)));
        google.setFont(new Font("SansSerif", Font.BOLD, 14)); google.setBorderPainted(false);
        google.setToolTipText("Mở trình duyệt mặc định để xác thực Google an toàn");
        JPanel divider = new JPanel(new BorderLayout(12, 0)); divider.setOpaque(false);
        JPanel leftRule = new JPanel(new GridBagLayout()); leftRule.setOpaque(false);
        JPanel rightRule = new JPanel(new GridBagLayout()); rightRule.setOpaque(false);
        for (JPanel rule : new JPanel[]{leftRule, rightRule}) {
            var line = new JPanel();
            line.setBackground(DesktopUi.BORDER);
            line.setPreferredSize(new Dimension(1, 1));
            var position = new GridBagConstraints();
            position.fill = GridBagConstraints.HORIZONTAL;
            position.weightx = 1;
            rule.add(line, position);
            rule.setPreferredSize(new Dimension(105, 17));
        }
        JLabel separator = label("hoặc", 13, DesktopUi.MUTED, false);
        separator.setHorizontalAlignment(SwingConstants.CENTER);
        divider.add(leftRule, BorderLayout.WEST); divider.add(separator, BorderLayout.CENTER); divider.add(rightRule, BorderLayout.EAST);
        divider.setMaximumSize(new Dimension(Integer.MAX_VALUE, 17));
        JTextField email = new JTextField();
        JPasswordField password = new JPasswordField();
        JPanel emailField = floatingInput("Email hoặc tên người dùng", email);
        JPanel passwordField = floatingInput("Mật khẩu", password);
        JButton forgot = linkButton("Quên mật khẩu?");
        JPanel formOptions = new JPanel(new BorderLayout()); formOptions.setOpaque(false); formOptions.add(forgot, BorderLayout.EAST);
        JButton signIn = button("Đăng nhập", ACCENT);
        JLabel status = label("", 13, new Color(255, 125, 125), false);
        google.addActionListener(e -> authenticate(google, status, () -> {
            SwingUtilities.invokeLater(() -> { status.setForeground(new Color(174, 179, 184)); status.setText("Đang chờ đăng nhập trong trình duyệt..."); });
            NativeAuthFlow.Grant grant = NativeAuthFlow.awaitSystemBrowser(config.webUrl());
            return api.exchangeDesktopCode(grant.code(), grant.verifier());
        }));
        signIn.setFont(new Font("SansSerif", Font.BOLD, 15)); signIn.setPreferredSize(new Dimension(300, 48));
        JButton signup = linkButton("Đăng ký tài khoản");
        JLabel join = label("Chưa có tài khoản?", 14, new Color(174, 179, 184), false);
        JPanel signupRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0)); signupRow.setOpaque(false); signupRow.add(join); signupRow.add(signup);
        card.add(title); card.add(Box.createVerticalStrut(28));
        card.add(google); card.add(Box.createVerticalStrut(23)); card.add(divider); card.add(Box.createVerticalStrut(23));
        card.add(emailField); card.add(Box.createVerticalStrut(14));
        card.add(passwordField); card.add(Box.createVerticalStrut(13));
        card.add(formOptions); card.add(Box.createVerticalStrut(21)); card.add(signIn); card.add(Box.createVerticalStrut(8)); card.add(status);
        card.add(Box.createVerticalStrut(13)); card.add(signupRow);
        for (Component component : card.getComponents()) {
            if (component instanceof JComponent swing) swing.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        title.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        emailField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58)); passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
        signIn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48)); google.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        forgot.addActionListener(e -> { if (!authenticating) showPasswordRecovery(); });
        signup.addActionListener(e -> { if (!authenticating) showSignupDialog(); });
        signIn.addActionListener(e -> {
            String username = email.getText().strip();
            String secret = new String(password.getPassword());
            authenticate(signIn, status, () -> api.signIn(username, secret));
        });
        var cardConstraints = new GridBagConstraints();
        cardConstraints.fill = GridBagConstraints.HORIZONTAL;
        cardConstraints.weightx = 1;
        cardConstraints.anchor = GridBagConstraints.CENTER;
        right.add(card, cardConstraints);
        main.add(brandStage); main.add(right);
        JPanel footerPanel = new JPanel(); footerPanel.setOpaque(false); footerPanel.setLayout(new BoxLayout(footerPanel, BoxLayout.Y_AXIS));
        JLabel footer = label("© 2026 Shrimple Corp.", 12, new Color(83, 100, 113), false); footer.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel endpoint = label("Backend: " + config.apiUrl(), 11, new Color(68, 76, 83), false); endpoint.setAlignmentX(Component.CENTER_ALIGNMENT);
        footerPanel.add(footer); footerPanel.add(Box.createVerticalStrut(3)); footerPanel.add(endpoint);
        root.add(main, BorderLayout.CENTER); root.add(footerPanel, BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.getRootPane().setDefaultButton(signIn);
        frame.revalidate();
        frame.repaint();
        frame.setVisible(true);
    }

    private void authenticate(JButton button, JLabel status, java.util.concurrent.Callable<JsonNode> request) {
        if (authenticating) return;
        authenticating = true;
        button.setEnabled(false);
        status.setText("");
        DesktopUi.async(request, response -> {
            authenticating = false;
            user = response.path("user");
            showWorkspace();
        }, error -> {
            authenticating = false;
            button.setEnabled(true);
            status.setForeground(new Color(255, 125, 125));
            status.setText(error.getMessage());
        });
    }

    private void showPasswordRecovery() {
        var dialog = new JDialog(frame, "Khôi phục mật khẩu", true);
        showRecoveryEmail(dialog, "");
        dialog.setVisible(true);
    }

    private void showRecoveryEmail(JDialog dialog, String initialEmail) {
        var form = authForm("Quên mật khẩu?", "Nhập email tài khoản Shrimple để nhận mã xác minh.");
        var email = new JTextField(initialEmail);
        var status = authStatus();
        var send = button("Gửi mã qua email", ACCENT);
        var cancel = linkButton("Quay lại đăng nhập");
        cancel.addActionListener(event -> dialog.dispose());
        addAuth(form, floatingInput("Email tài khoản", email), 12);
        addAuth(form, status, 8);
        addAuth(form, send, 8);
        addAuth(form, cancel, 0);
        send.addActionListener(event -> {
            String address = email.getText().strip();
            if (!validEmail(address)) { showAuthStatus(status, "Nhập địa chỉ email hợp lệ.", true); return; }
            requestInDialog(dialog, status, "Đang gửi mã…",
                () -> api.passwordRecovery("forgot-password", ShrimpleApi.object().put("email", address)),
                result -> showRecoveryCode(dialog, address), email, send, cancel);
        });
        displayAuthForm(dialog, form, send, email);
    }

    private void showRecoveryCode(JDialog dialog, String address) {
        var form = authForm("Đặt lại mật khẩu", "Nhập mã 6 số đã gửi tới " + address + " và chọn mật khẩu mới.");
        var otp = new JTextField();
        var password = new JPasswordField();
        var confirmation = new JPasswordField();
        var status = authStatus();
        var reset = button("Đặt lại mật khẩu", ACCENT);
        var resend = linkButton("Gửi lại mã");
        var back = linkButton("Đổi email");
        addAuth(form, floatingInput("Mã OTP 6 số", otp), 10);
        addAuth(form, floatingInput("Mật khẩu mới (ít nhất 6 ký tự)", password), 10);
        addAuth(form, floatingInput("Xác nhận mật khẩu mới", confirmation), 12);
        addAuth(form, status, 8);
        addAuth(form, reset, 8);
        addAuth(form, authLinks(back, resend), 0);
        back.addActionListener(event -> showRecoveryEmail(dialog, address));
        resend.addActionListener(event -> requestInDialog(dialog, status, "Đang gửi lại mã…",
            () -> api.passwordRecovery("forgot-password", ShrimpleApi.object().put("email", address)),
            result -> { otp.setText(""); otp.requestFocusInWindow(); showAuthStatus(status, "Đã gửi mã mới. Kiểm tra hộp thư của bạn.", false); },
            otp, password, confirmation, reset, resend, back));
        reset.addActionListener(event -> {
            String code = otp.getText().strip();
            String secret = new String(password.getPassword());
            if (!code.matches("[0-9]{6}")) { showAuthStatus(status, "Mã OTP gồm đúng 6 chữ số.", true); return; }
            if (secret.length() < 6) { showAuthStatus(status, "Mật khẩu phải có ít nhất 6 ký tự.", true); return; }
            if (!secret.equals(new String(confirmation.getPassword()))) {
                showAuthStatus(status, "Mật khẩu xác nhận không khớp.", true);
                return;
            }
            var body = ShrimpleApi.object().put("email", address).put("otp", code).put("newPassword", secret);
            requestInDialog(dialog, status, "Đang đặt lại mật khẩu…", () -> api.passwordRecovery("reset-password", body), result -> {
                dialog.dispose();
                JOptionPane.showMessageDialog(frame, "Đã đổi mật khẩu. Bạn có thể đăng nhập lại.");
            }, otp, password, confirmation, reset, resend, back);
        });
        displayAuthForm(dialog, form, reset, otp);
    }

    private void showSignupDialog() {
        var dialog = new JDialog(frame, "Tạo tài khoản Shrimple", true);
        showSignupForm(dialog, "", "");
        dialog.setVisible(true);
    }

    private void showSignupForm(JDialog dialog, String initialName, String initialEmail) {
        var form = authForm("Tham gia Shrimple", "Tạo tài khoản bằng email để kết nối với bạn bè.");
        var fullName = new JTextField(initialName);
        var email = new JTextField(initialEmail);
        var password = new JPasswordField();
        var confirm = new JPasswordField();
        var status = authStatus();
        var submit = button("Tạo tài khoản", ACCENT);
        var cancel = linkButton("Quay lại đăng nhập");
        cancel.addActionListener(event -> dialog.dispose());
        addAuth(form, floatingInput("Họ và tên", fullName), 10);
        addAuth(form, floatingInput("Email", email), 10);
        addAuth(form, floatingInput("Mật khẩu (ít nhất 6 ký tự)", password), 10);
        addAuth(form, floatingInput("Xác nhận mật khẩu", confirm), 12);
        addAuth(form, status, 8);
        addAuth(form, submit, 8);
        addAuth(form, cancel, 0);
        submit.addActionListener(event -> {
            String name = fullName.getText().strip(), address = email.getText().strip();
            String secret = new String(password.getPassword());
            if (name.isEmpty()) { showAuthStatus(status, "Nhập họ và tên của bạn.", true); return; }
            if (!validEmail(address)) { showAuthStatus(status, "Nhập địa chỉ email hợp lệ.", true); return; }
            if (secret.length() < 6) { showAuthStatus(status, "Mật khẩu phải có ít nhất 6 ký tự.", true); return; }
            if (!secret.equals(new String(confirm.getPassword()))) {
                showAuthStatus(status, "Mật khẩu xác nhận không khớp.", true);
                return;
            }
            requestInDialog(dialog, status, "Đang tạo yêu cầu đăng ký…", () -> api.signUp(name, address, secret), result -> {
                if (result.path("requiresOtp").asBoolean()) {
                    showSignupOtp(dialog, result.path("pendingToken").asText(), result.path("email").asText(address), name);
                } else finishSignup(dialog, result);
            }, fullName, email, password, confirm, submit, cancel);
        });
        displayAuthForm(dialog, form, submit, fullName);
    }

    private void showSignupOtp(JDialog dialog, String pendingToken, String address, String fullName) {
        var form = authForm("Xác minh email", "Nhập mã 6 số đã gửi tới " + address + ".");
        var otp = new JTextField();
        var status = authStatus();
        var verify = button("Xác minh", ACCENT);
        var resend = linkButton("Gửi lại mã");
        var back = linkButton("Đổi email");
        addAuth(form, floatingInput("Mã OTP 6 số", otp), 12);
        addAuth(form, status, 8);
        addAuth(form, verify, 8);
        addAuth(form, authLinks(back, resend), 0);
        back.addActionListener(event -> showSignupForm(dialog, fullName, address));
        resend.addActionListener(event -> requestInDialog(dialog, status, "Đang gửi lại mã…", () -> api.resendSignupOtp(pendingToken),
            result -> { otp.setText(""); otp.requestFocusInWindow(); showAuthStatus(status, "Đã gửi mã mới. Kiểm tra hộp thư của bạn.", false); },
            otp, verify, resend, back));
        verify.addActionListener(event -> {
            String code = otp.getText().strip();
            if (!code.matches("[0-9]{6}")) { showAuthStatus(status, "Mã OTP gồm đúng 6 chữ số.", true); return; }
            requestInDialog(dialog, status, "Đang xác minh…", () -> api.verifySignupOtp(pendingToken, code),
                result -> finishSignup(dialog, result), otp, verify, resend, back);
        });
        displayAuthForm(dialog, form, verify, otp);
    }

    private void finishSignup(JDialog dialog, JsonNode result) {
        user = result.path("user");
        dialog.dispose();
        showWorkspace();
    }

    private static boolean validEmail(String email) {
        return email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }

    private static JPanel authForm(String title, String subtitle) {
        var form = DesktopUi.panel(null, PANEL);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(24, 28, 16, 28));
        addAuth(form, label(title, 25, DesktopUi.TEXT, true), 6);
        addAuth(form, authText(subtitle, DesktopUi.MUTED, 2), 16);
        return form;
    }

    private static void addAuth(JPanel form, JComponent row, int spacing) {
        Dimension preferred = row.getPreferredSize();
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setPreferredSize(new Dimension(372, preferred.height));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, preferred.height));
        form.add(row);
        if (spacing > 0) form.add(Box.createVerticalStrut(spacing));
    }

    private static JPanel authLinks(JButton first, JButton second) {
        var links = DesktopUi.panel(new BorderLayout(), PANEL);
        links.add(first, BorderLayout.WEST);
        links.add(second, BorderLayout.EAST);
        return links;
    }

    private static JTextArea authText(String text, Color color, int rows) {
        var area = new JTextArea(text, rows, 32);
        area.setFont(new Font("SansSerif", Font.PLAIN, 13));
        area.setForeground(color);
        area.setOpaque(false);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setSize(372, Short.MAX_VALUE);
        return area;
    }

    private static JTextArea authStatus() {
        var status = authText("", DesktopUi.MUTED, 2);
        status.getAccessibleContext().setAccessibleName("Trạng thái");
        return status;
    }

    private static void showAuthStatus(JTextArea status, String text, boolean error) {
        status.setForeground(error ? new Color(255, 145, 145) : DesktopUi.MUTED);
        status.setText(text);
    }

    private static void displayAuthForm(JDialog dialog, JPanel form, JButton primary, JTextField focus) {
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);
        dialog.setContentPane(form);
        dialog.getRootPane().setDefaultButton(primary);
        dialog.pack();
        dialog.setLocationRelativeTo(dialog.getOwner());
        SwingUtilities.invokeLater(focus::requestFocusInWindow);
    }

    private static void requestInDialog(JDialog dialog, JTextArea status, String pending,
                                        java.util.concurrent.Callable<JsonNode> request,
                                        java.util.function.Consumer<JsonNode> success, JComponent... controls) {
        for (JComponent control : controls) control.setEnabled(false);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        showAuthStatus(status, pending, false);
        Runnable ready = () -> {
            for (JComponent control : controls) control.setEnabled(true);
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        };
        DesktopUi.async(request, result -> { ready.run(); success.accept(result); }, error -> {
            ready.run();
            String message = error instanceof java.io.IOException ? "Không kết nối được máy chủ Shrimple. Hãy kiểm tra backend."
                : java.util.Objects.toString(error.getMessage(), "Không thể hoàn tất thao tác.");
            showAuthStatus(status, message, true);
        });
    }

    private void showWorkspace() {
        if (!user.path("isProfileComplete").asBoolean(true)) {
            AccountPanel.completeProfile(frame, api, user, updated -> {
                user = updated;
                showWorkspace();
            }, this::signOut);
            return;
        }
        frame.setTitle("Shrimple | Tin nhắn");
        frame.getRootPane().setDefaultButton(null);
        layout = new CardLayout();
        views = DesktopUi.panel(layout, BACKGROUND);
        chat = new ChatPanel(api, config, user);
        feed = new FeedPanel(api, user);
        account = new AccountPanel(api, config.webUrl(), user, conversation -> {
            showView("chat", "Tin nhắn");
            chat.openConversation(conversation);
        }, userId -> {
            chat.hidden();
            layout.show(views, "feed");
            frame.setTitle("Shrimple | Bài viết");
            feed.showProfilePosts(userId);
        }, visible -> { if (realtime != null) realtime.visibility(visible); }, this::signOut);
        views.add(chat, "chat");
        views.add(feed, "feed");
        views.add(account, "account");
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BACKGROUND);
        var rail = DesktopUi.panel(new BorderLayout(), BACKGROUND);
        rail.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, DesktopUi.BORDER));
        rail.setPreferredSize(new Dimension(200, 0));
        navigation.clear();
        var links = DesktopUi.panel(null, BACKGROUND);
        links.setLayout(new BoxLayout(links, BoxLayout.Y_AXIS));
        links.setBorder(new EmptyBorder(14, 10, 12, 10));
        var logo = new JLabel();
        logo.setBorder(new EmptyBorder(2, 8, 15, 0));
        var logoUrl = ShrimpleDesktop.class.getResource("/assets/logo_remove_bg.png");
        if (logoUrl != null) {
            Image image = new ImageIcon(logoUrl).getImage().getScaledInstance(132, -1, Image.SCALE_SMOOTH);
            logo.setIcon(new ImageIcon(image));
        } else {
            logo.setText("Shrimple");
            logo.setForeground(ACCENT);
            logo.setFont(logo.getFont().deriveFont(Font.BOLD, 20f));
        }
        links.add(logo);
        links.add(nav("feed", "feed", "Bảng tin", () -> {
            chat.hidden();
            layout.show(views, "feed");
            frame.setTitle("Shrimple | Bảng tin");
            feed.showFeed();
            activateNavigation("feed");
        }));
        JButton messages = nav("chat", "chat", "Tin nhắn", () -> showView("chat", "Tin nhắn"));
        chat.setUnreadCountListener(count -> DesktopUi.setNavigationUnread(messages, count));
        links.add(messages);
        links.add(nav("video", "video", "Video", () -> {
            chat.hidden();
            layout.show(views, "feed");
            frame.setTitle("Shrimple | Video");
            feed.showVideos();
            activateNavigation("video");
        }));
        links.add(nav("friends", "friends", "Bạn bè", () -> showAccount("friends", "Bạn bè", account::showFriends)));
        links.add(nav("notifications", "bell", "Thông báo",
            () -> showAccount("notifications", "Thông báo", account::showNotifications)));
        links.add(nav("profile", "profile", "Hồ sơ", () -> showAccount("profile", "Hồ sơ", account::showProfile)));
        links.add(nav("settings", "settings", "Cài đặt", () -> showAccount("settings", "Cài đặt", account::showSettings)));
        rail.add(links, BorderLayout.NORTH);

        var userPanel = DesktopUi.panel(new BorderLayout(8, 0), BACKGROUND);
        userPanel.setBorder(new EmptyBorder(10, 12, 14, 12));
        userPanel.add(DesktopUi.avatar(DesktopUi.name(user), 38), BorderLayout.WEST);
        var userDetails = DesktopUi.panel(new GridLayout(0, 1, 0, 2), BACKGROUND);
        userDetails.add(label(DesktopUi.name(user), 13, DesktopUi.TEXT, true));
        userDetails.add(label("@" + user.path("username").asText("user"), 11, DesktopUi.MUTED, false));
        userPanel.add(userDetails, BorderLayout.CENTER);
        userPanel.add(DesktopUi.iconButton("logout", "Đăng xuất", this::signOut), BorderLayout.EAST);
        rail.add(userPanel, BorderLayout.SOUTH);
        JButton notifications = navigation.get("notifications");
        root.add(rail, BorderLayout.WEST);
        root.add(views, BorderLayout.CENTER);
        frame.setContentPane(root);
        frame.revalidate();
        frame.repaint();
        activateNavigation("chat");
        ChatPanel sessionChat = chat;
        var sessionApi = api;
        String ownId = DesktopUi.id(user);
        DesktopUi.async(() -> sessionApi.request("GET", "/api/users/" + ownId, null).path("privacy").path("showOnlineStatus").asBoolean(true),
            visible -> connect(sessionChat, notifications, visible), error -> connect(sessionChat, notifications, false));
        chat.shown();
    }

    private void connect(ChatPanel sessionChat, JButton notifications, boolean showOnline) {
        if (chat != sessionChat) return;
        realtime = new Realtime(api, showOnline, (name, data) -> SwingUtilities.invokeLater(() -> {
            if (chat != sessionChat) return;
            sessionChat.event(name, data);
            if (name.equals("newNotification")) {
                notifications.setToolTipText("Có thông báo mới");
                if (!Boolean.TRUE.equals(notifications.getClientProperty("nav-active"))) {
                    notifications.setIcon(DesktopUi.colorIcon("bell", 22));
                }
            }
            account.event(name);
            groupCalls.event(name, data);
            if (!(name.equals("callUser") && groupCalls.joiningOrActive())) calls.handle(name, data);
        }));
        calls = new DirectCalls(frame, user, realtime);
        groupCalls = new GroupCalls(frame, realtime);
        chat.setCall((peer, video) -> {
            if (groupCalls.joiningOrActive()) JOptionPane.showMessageDialog(frame, "Hãy rời phòng thoại nhóm để gọi riêng.");
            else calls.start(peer, video);
        });
        chat.setGroupCall(conversation -> {
            if (calls.active()) JOptionPane.showMessageDialog(frame, "Hãy kết thúc cuộc gọi riêng để vào phòng thoại nhóm.");
            else groupCalls.start(conversation);
        });
        realtime.connect();
    }

    private void showView(String key, String title) {
        if (!"chat".equals(key)) chat.hidden();
        layout.show(views, key);
        frame.setTitle("Shrimple | " + title);
        activateNavigation(key);
        if ("chat".equals(key)) chat.shown();
        if ("feed".equals(key)) feed.showFeed();
    }

    private JButton nav(String key, String icon, String title, Runnable action) {
        JButton button = DesktopUi.navigationButton(icon, title, action);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        navigation.put(key, button);
        return button;
    }

    private void activateNavigation(String key) {
        navigation.forEach((name, button) -> DesktopUi.setNavigationActive(button, name.equals(key)));
    }

    private void showAccount(String section, String title, Runnable show) {
        chat.hidden();
        layout.show(views, "account");
        frame.setTitle("Shrimple | " + title);
        show.run();
        activateNavigation(section);
    }

    private void signOut() {
        if (authenticating) return;
        authenticating = true;
        if (calls != null) calls.close();
        if (groupCalls != null) groupCalls.stop(true);
        if (realtime != null) realtime.close();
        if (chat != null) chat.close();
        if (account != null) account.close();
        if (feed != null) feed.close();
        realtime = null;
        calls = null;
        groupCalls = null;
        chat = null;
        account = null;
        feed = null;
        user = null;
        var oldSession = api;
        api = new ShrimpleApi(config.apiUrl());
        showLogin();
        DesktopUi.async(() -> { oldSession.signOut(); return null; }, ignored -> authenticating = false, error -> {
            authenticating = false;
            DesktopUi.error(frame, error);
        });
    }

    private static JLabel label(String text, int size, Color color, boolean bold) {
        JLabel label = DesktopUi.label(text); label.setForeground(color); label.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, size)); return label;
    }
    private static JButton button(String text, Color color) {
        JButton b = new JButton(text) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = !isEnabled() ? DesktopUi.BORDER
                    : getModel().isPressed() ? color.darker() : getModel().isRollover() ? color.brighter() : color;
                g.setColor(fill);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                if (hasFocus()) {
                    g.setColor(DesktopUi.TEXT);
                    g.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, getHeight(), getHeight());
                }
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        b.setBackground(color); b.setForeground(Color.WHITE); b.setOpaque(false); b.setContentAreaFilled(false); b.setBorderPainted(false); b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(11, 16, 11, 16)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); return b;
    }
    private static JButton linkButton(String text) {
        JButton b = new JButton(text); b.setForeground(ACCENT); b.setBackground(new Color(12, 13, 16)); b.setBorderPainted(false); b.setContentAreaFilled(false); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); return b;
    }
    private static JPanel floatingInput(String caption, JTextField field) {
        JPanel input = new JPanel(null) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0, 0, 0, 105)); g.fillRoundRect(0, 0, getWidth(), getHeight(), 9, 9);
                boolean focused = field.hasFocus();
                g.setColor(focused ? new Color(229, 109, 50) : new Color(51, 54, 57));
                g.setStroke(new BasicStroke(focused ? 1.5f : 1f)); g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
                boolean floating = focused || field.getDocument().getLength() > 0;
                g.setFont(new Font("SansSerif", Font.PLAIN, floating ? 11 : 14));
                g.setColor(focused ? ACCENT : DesktopUi.MUTED);
                g.drawString(caption, 14, floating ? 16 : 34);
                g.dispose();
            }
            @Override public void doLayout() { field.setBounds(14, 21, Math.max(0, getWidth() - 28), 29); }
            { setOpaque(false); setPreferredSize(new Dimension(330, 58)); setMinimumSize(new Dimension(220, 58)); }
        };
        field.setOpaque(false); field.setBorder(new EmptyBorder(0, 0, 0, 0)); field.setForeground(new Color(231, 233, 234));
        field.setCaretColor(ACCENT); field.setFont(new Font("SansSerif", Font.PLAIN, 15));
        field.setDisabledTextColor(DesktopUi.MUTED);
        field.getAccessibleContext().setAccessibleName(caption);
        input.add(field);
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void changed() { input.repaint(); }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
        });
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { input.repaint(); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { input.repaint(); }
        });
        return input;
    }
}
