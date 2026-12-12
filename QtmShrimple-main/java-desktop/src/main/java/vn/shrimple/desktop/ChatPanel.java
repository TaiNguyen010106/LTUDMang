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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ListSelectionEvent;
import javax.swing.plaf.basic.BasicMenuItemUI;
import static javax.swing.SwingUtilities.isEventDispatchThread;
import static javax.swing.SwingUtilities.invokeLater;
import static vn.shrimple.desktop.DesktopUi.*;

final class ChatPanel extends JPanel {
    private static final String CONVERSATIONS = "/api/conversations";
    private static final String MESSAGES = "/api/messages";
    private static final long CONVERSATION_REFRESH_INTERVAL_MS = 1000;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final ShrimpleApi api;
    private final DesktopConfig config;
    private final String userId;
    private java.util.function.BiConsumer<JsonNode, Boolean> call;
    private java.util.function.Consumer<JsonNode> groupCall;
    private LongConsumer unreadCountListener = ignored -> {};
    private final DefaultListModel<JsonNode> conversations = new DefaultListModel<>();
    private final DefaultListModel<JsonNode> messages = new DefaultListModel<>();
    private final JList<JsonNode> conversationList = new JList<>(conversations) {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final JList<JsonNode> messageList = new JList<>(messages) {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final ListCellRenderer<JsonNode> messageRendererA = this::renderMessageCell;
    private final ListCellRenderer<JsonNode> messageRendererB = this::renderMessageCell;
    private final Map<MessageCellKey, Component> messageCellCache = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<MessageCellKey, Component> eldest) {
            return size() > 512;
        }
    };
    private final JPanel sidebar = panel(new BorderLayout(0, 10), BACKGROUND);
    private final JPanel messageViews = new JPanel(new CardLayout());
    private final JPanel messageHeader;
    private final JPanel composer;
    private final JPanel conversationInfo = panel(new BorderLayout(0, 8), PANEL);
    private final JPanel conversationInfoContent = panel(new GridLayout(0, 1, 0, 8), PANEL);
    private final JPanel quickReactionBar = panel(new FlowLayout(FlowLayout.LEFT, 5, 0), PANEL);
    private final JTextField filter = new PromptField("Tìm cuộc trò chuyện");
    private final EmojiText input = new EmojiText("Nhập tin nhắn", true);
    private final JLabel heading = label("Chọn cuộc trò chuyện");
    private final JLabel peerPresence = label("");
    private final JLabel connection = label("Đang kết nối…");
    private final JLabel status = label("");
    private final JButton more = button("Tin nhắn trước đó", this::loadMore);
    private final JButton send = button("Gửi", this::sendText);
    private final JButton attach = button("Đính kèm", this::attachmentMenu);
    private final JButton recordVoice = iconButton("microphone", "Ghi âm tin nhắn", this::recordVoice);
    private final JButton emoji = iconButton("smile", "Chèn biểu tượng vào tin nhắn", this::chooseEmoji);
    private final JButton pollButton = iconButton("poll", "Tạo bình chọn", () -> createPoll(this.active));
    private final Set<String> pendingInteractions = new java.util.HashSet<>();
    private final Set<String> markingRead = new HashSet<>();
    private final Map<String, String> interactionErrors = new java.util.HashMap<>();
    private final JButton details = iconButton("profile", "Thông tin cuộc trò chuyện", this::toggleConversationInfo);
    private final Timer update = new Timer(140, event -> refresh());
    private final Timer conversationRefresh = new Timer(0, event -> loadConversations());
    private final Map<String, ImageIcon> mediaPreviews = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ImageIcon> eldest) { return size() > 32; }
    });
    private final Set<String> loadingPreviews = ConcurrentHashMap.newKeySet();
    private final Map<String, String> failedPreviews = new ConcurrentHashMap<>();
    private final Timer recovery = new Timer(2500, event -> syncLatestMessage());
    private List<JsonNode> all = List.of();
    private Set<String> onlineUsers = Set.of();
    private JsonNode active;
    private JDialog audioDialog;
    private LocationDialog locationDialog;
    private long lastConversationLoadNanos;
    private int pages = 1;
    private int generation;
    private boolean replacingList, loadingList, listDirty, loadingHistory, loadingLatest, historyDirty, dirtyHistory,
        sending, locating, closed, socketConnected, sessionExpired, alternateMessageRenderer, readPending;
    private int hoveredMessageIndex = -1;

    private record MessageCellKey(String messageId, int width, boolean selected, boolean focus, boolean showActions) { }

    ChatPanel(ShrimpleApi api, DesktopConfig config, JsonNode user) {
        super(new BorderLayout());
        this.api = api;
        this.config = config;
        userId = id(user);
        setBackground(BACKGROUND);
        update.setRepeats(false);
        conversationRefresh.setRepeats(false);
        recovery.setRepeats(true);

        sidebar.setPreferredSize(new Dimension(320, 0));
        sidebar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER),
            new EmptyBorder(14, 12, 12, 12)));
        var sidebarHead = panel(new BorderLayout(0, 10), BACKGROUND);
        JLabel title = label("Tin nhắn");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 23f));
        var titleRow = panel(new BorderLayout(8, 0), BACKGROUND);
        titleRow.add(title, BorderLayout.CENTER);
        var shortcuts = panel(new FlowLayout(FlowLayout.RIGHT, 0, 0), BACKGROUND);
        shortcuts.add(iconButton("compose", "Tin nhắn mới", this::newMessage));
        shortcuts.add(iconButton("friends", "Tạo nhóm", this::createGroup));
        shortcuts.add(iconButton("qr", "Lời mời / QR", this::joinGroup));
        titleRow.add(shortcuts, BorderLayout.EAST);
        sidebarHead.add(titleRow, BorderLayout.NORTH);
        filter.getAccessibleContext().setAccessibleName("Tìm cuộc trò chuyện");
        styleInput(filter);
        sidebarHead.add(filter, BorderLayout.CENTER);
        sidebar.add(sidebarHead, BorderLayout.NORTH);
        styleList(conversationList);
        conversationList.setCellRenderer((list, item, index, selected, focus) -> {
            int unread = unreadCount(item);
            JsonNode lastMessage = item.path("lastMessage");
            String preview = conversationPreview(lastMessage);
            String titleText = conversationName(item);
            JsonNode peer = otherParticipant(item);
            String username = peer == null ? "" : peer.path("username").asText("");
            String topLine = titleText + (username.isBlank() ? "" : "  @" + username);
            int width = Math.max(120, list.getWidth() - 62);
            var row = conversationCell(topLine, preview.replace('\n', ' '), selected, focus, width, unread);
            var wrap = panel(new BorderLayout(6, 0), BACKGROUND);
            wrap.setBorder(new EmptyBorder(2, 4, 2, 4));
            boolean peerOnline = !item.path("isGroup").asBoolean() && peer != null && isOnline(id(peer));
            wrap.add(avatarWithPresence(titleText, 46, peerOnline), BorderLayout.WEST);
            wrap.add(row, BorderLayout.CENTER);
            wrap.setPreferredSize(new Dimension(Math.max(1, list.getWidth()), 68));
            if (unread > 0) wrap.getAccessibleContext().setAccessibleName(topLine + ", " + unreadDescription(unread));
            return wrap;
        });
        conversationList.setFixedCellHeight(68);
        var chatListScroll = scroll(conversationList);
        chatListScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sidebar.add(chatListScroll, BorderLayout.CENTER);
        sidebar.add(connection, BorderLayout.SOUTH);
        add(sidebar, BorderLayout.WEST);

        var body = panel(new BorderLayout(0, 8), BACKGROUND);
        var top = panel(new BorderLayout(5, 8), PANEL);
        top.setBorder(new EmptyBorder(10, 14, 10, 14));
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 17f));
        peerPresence.setFont(peerPresence.getFont().deriveFont(Font.PLAIN, 11f));
        var headingStack = panel(new BorderLayout(0, 2), PANEL);
        headingStack.add(heading, BorderLayout.NORTH);
        headingStack.add(peerPresence, BorderLayout.CENTER);
        peerPresence.setVisible(false);
        top.add(headingStack, BorderLayout.CENTER);
        top.add(details, BorderLayout.EAST);
        messageHeader = top;
        var timeline = panel(new BorderLayout(), BACKGROUND);
        timeline.add(more, BorderLayout.NORTH);
        styleList(messageList);
        messageList.setFixedCellHeight(-1);
        messageList.setCellRenderer(messageRendererA);
        var messageScroll = scroll(messageList);
        messageScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        timeline.add(messageScroll, BorderLayout.CENTER);
        var emptyState = emptyMessageState();
        messageViews.add(emptyState, "empty");
        messageViews.add(timeline, "messages");
        var messageLayout = (CardLayout) messageViews.getLayout();
        messageLayout.show(messageViews, "empty");
        composer = new JPanel(new BorderLayout(8, 5)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(PANEL);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                g.dispose();
            }
        };
        composer.setOpaque(false);
        composer.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 20, new Insets(1, 1, 1, 1)),
            new EmptyBorder(8, 12, 8, 12)));
        styleInput(input);
        input.setFont(ChatEmoji.font(14));
        input.getAccessibleContext().setAccessibleName("Nhập tin nhắn");
        attach.setText("");
        attach.setIcon(outlineIcon("file", 19, TEXT));
        attach.setToolTipText("Đính kèm ảnh hoặc tệp");
        attach.getAccessibleContext().setAccessibleName("Đính kèm ảnh hoặc tệp");
        var attachmentActions = row(attach, recordVoice, emoji, pollButton);
        attachmentActions.setOpaque(false);
        composer.add(attachmentActions, BorderLayout.WEST);
        var inputScroll = new JScrollPane(input, ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.getViewport().setBackground(PANEL);
        composer.add(inputScroll, BorderLayout.CENTER);
        send.setBackground(ACCENT);
        send.setBorder(BorderFactory.createCompoundBorder(roundedBorder(ACCENT, 18, new Insets(1, 1, 1, 1)),
            new EmptyBorder(6, 12, 6, 12)));
        attach.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 18, new Insets(1, 1, 1, 1)),
            new EmptyBorder(6, 10, 6, 10)));
        composer.add(send, BorderLayout.EAST);
        composer.add(status, BorderLayout.SOUTH);
        configureQuickReactions();
        composer.add(quickReactionBar, BorderLayout.NORTH);
        body.add(messageHeader, BorderLayout.NORTH);
        body.add(messageViews, BorderLayout.CENTER);
        body.add(composer, BorderLayout.SOUTH);
        buildConversationInfo();
        body.add(conversationInfo, BorderLayout.EAST);
        add(body, BorderLayout.CENTER);
        messageHeader.setVisible(false);
        composer.setVisible(false);
        conversationInfo.setVisible(false);

        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                updateResponsiveWidths();
            }
        });
        updateResponsiveWidths();

        input.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "send-message");
        input.getActionMap().put("send-message", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { sendText(); }
        });
        filter.getDocument().addDocumentListener((DocumentChanges) this::renderConversations);
        conversationList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !replacingList) select(conversationList.getSelectedValue());
        });
        messageList.addListSelectionListener(this::messageSelectionChanged);
        messageList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                int index = messageList.locationToIndex(event.getPoint());
                Rectangle cellBounds = index < 0 ? null : messageList.getCellBounds(index, index);
                if (cellBounds == null || !cellBounds.contains(event.getPoint())) return;
                JsonNode message = messages.get(index);
                Component rendered = renderMessageCell(messageList, message, index, true, messageList.hasFocus());
                String action = ChatCellActions.at(rendered, cellBounds.getSize(),
                    new Point(event.getX() - cellBounds.x, event.getY() - cellBounds.y));
                if (SwingUtilities.isRightMouseButton(event) || (SwingUtilities.isLeftMouseButton(event) && "more".equals(action))) {
                    messageList.setSelectedIndex(index);
                    showMessageActions(message, messageList, event.getX(), event.getY());
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(event) && action != null) {
                    if (event.getClickCount() == 1) handleCellAction(message, action);
                    return;
                }
                boolean audio = "audio".equals(message.path("messageType").asText()) &&
                    !message.path("isRecalled").asBoolean();
                if (!SwingUtilities.isLeftMouseButton(event) ||
                    (audio ? event.getClickCount() != 1 : event.getClickCount() != 2)) return;
                String url = messageMediaUrl(message);
                if (!url.isBlank()) openMedia(message, url);
            }
        });
        messageList.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "message-menu");
        messageList.getActionMap().put("message-menu", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                int index = messageList.getSelectedIndex();
                if (index < 0) return;
                Rectangle bounds = messageList.getCellBounds(index, index);
                showMessageActions(messages.get(index), messageList, 20, bounds.y + bounds.height);
            }
        });
        messageList.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override public void mouseMoved(java.awt.event.MouseEvent event) {
                int index = messageList.locationToIndex(event.getPoint());
                if (index >= 0 && !messageList.getCellBounds(index, index).contains(event.getPoint())) index = -1;
                if (hoveredMessageIndex == index) return;
                int previous = hoveredMessageIndex;
                hoveredMessageIndex = index;
                if (previous >= 0) messageList.repaint(messageList.getCellBounds(previous, previous));
                if (index >= 0) messageList.repaint(messageList.getCellBounds(index, index));
            }
        });
        messageList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                if (hoveredMessageIndex >= 0) {
                    int previous = hoveredMessageIndex;
                    hoveredMessageIndex = -1;
                    messageList.repaint(messageList.getCellBounds(previous, previous));
                }
            }
        });
        more.setVisible(false);
        enableActions();
    }

    void shown() { dirtyHistory = true; refresh(); updateRecovery(); }
    void hidden() { recovery.stop(); closeAudio(); closeLocation(); }
    void windowFocused() { if (readPending) markActiveConversationRead(); }
    void close() {
        closed = true;
        closeAudio();
        closeLocation();
        update.stop();
        conversationRefresh.stop();
        recovery.stop();
    }
    void setCall(java.util.function.BiConsumer<JsonNode, Boolean> call) { this.call = call; }
    void setGroupCall(java.util.function.Consumer<JsonNode> groupCall) { this.groupCall = groupCall; }
    void setUnreadCountListener(LongConsumer listener) {
        unreadCountListener = listener;
        reportUnreadCount();
    }

    private void buildConversationInfo() {
        conversationInfo.setPreferredSize(new Dimension(310, 0));
        conversationInfo.setBackground(PANEL);
        conversationInfo.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER),
            new EmptyBorder(12, 14, 12, 14)));
        var title = label("Thông tin cuộc trò chuyện");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        var header = panel(new BorderLayout(6, 0), PANEL);
        header.add(title, BorderLayout.CENTER);
        var close = iconButton("close", "Đóng thông tin cuộc trò chuyện", () -> conversationInfo.setVisible(false));
        header.add(close, BorderLayout.EAST);
        conversationInfo.add(header, BorderLayout.NORTH);
        conversationInfoContent.setLayout(new BoxLayout(conversationInfoContent, BoxLayout.Y_AXIS));
        var contentScroll = scroll(conversationInfoContent);
        contentScroll.getViewport().setBackground(PANEL);
        contentScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        conversationInfo.add(contentScroll, BorderLayout.CENTER);
    }

    private void refreshConversationInfo() {
        conversationInfoContent.removeAll();
        if (active == null) return;
        boolean group = active.path("isGroup").asBoolean();
        String title = conversationName(active);
        JsonNode peer = group ? null : otherParticipant(active);
        String username = peer == null ? "" : peer.path("username").asText("");

        var hero = panel(new BorderLayout(12, 0), PANEL);
        hero.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 18, new Insets(1, 1, 1, 1)),
            new EmptyBorder(13, 12, 13, 12)));
        var heroContent = panel(new GridLayout(0, 1, 0, 5), PANEL);
        boolean peerOnline = peer != null && isOnline(id(peer));
        var heroAvatar = avatarWithPresence(title, 52, !group && peerOnline);
        var displayName = styledLabel(title, 15, TEXT, true);
        displayName.setToolTipText(title);
        heroContent.add(displayName);
        String groupDescription = active.path("group").path("descriptionGroup").asText("");
        if (groupDescription.isBlank()) groupDescription = active.path("participants").size() + " thành viên";
        if (group) {
            heroContent.add(styledLabel(groupDescription, 12, MUTED, false));
        } else {
            if (!username.isBlank()) heroContent.add(styledLabel("@" + username, 12, MUTED, false));
            heroContent.add(presenceStatus(peer == null ? "" : id(peer)));
        }
        hero.add(heroAvatar, BorderLayout.WEST);
        hero.add(heroContent, BorderLayout.CENTER);
        hero.setAlignmentX(Component.LEFT_ALIGNMENT);
        hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, hero.getPreferredSize().height));
        conversationInfoContent.add(hero);

        addInfoSection("Thao tác", actions -> {
            if (!group && peer != null) {
                addInfoAction(actions, "QR kết bạn", () -> showUserQr(peer));
                if (call != null) {
                    addInfoAction(actions, "Gọi thoại", () -> call.accept(peer, false));
                    addInfoAction(actions, "Gọi video", () -> call.accept(peer, true));
                }
            } else {
                addInfoAction(actions, "QR / lời mời", () -> act("GET",
                    CONVERSATIONS + "/" + activeId() + "/invite",
                    null, result -> showInvite(result)));
                if (!"member".equals(role(active, userId))) addInfoAction(actions, "Thêm thành viên", () -> addMembers(active));
                if (groupCall != null) addInfoAction(actions, "Phòng thoại", () -> groupCall.accept(active));
            }
            addInfoAction(actions, "Tùy chọn khác", this::detailsMenu);
        });
        addInfoSection("Nội dung chia sẻ", actions -> {
            addInfoAction(actions, "Ảnh và tệp", () -> act("GET", CONVERSATIONS + "/" + activeId() + "/media", null, this::media));
            addInfoAction(actions, "Tin nhắn đã ghim", () -> act("GET", CONVERSATIONS + "/" + activeId() + "/pins", null,
                result -> showList("Tin nhắn đã ghim", result.path("pinnedMessages"), this::messageText)));
        });
        if (group) addInfoSection("Thành viên", actions ->
            addInfoAction(actions, active.path("participants").size() + " thành viên · Quản lý", () -> members(active)));
        conversationInfoContent.add(Box.createVerticalGlue());
        conversationInfoContent.revalidate();
        conversationInfoContent.repaint();
    }

    private boolean isOnline(String participantId) {
        return participantId != null && !participantId.isBlank() && onlineUsers.contains(participantId);
    }

    private void updateConversationPresence() {
        if (active == null) {
            peerPresence.setVisible(false);
            return;
        }
        if (active.path("isGroup").asBoolean()) {
            peerPresence.setText(active.path("participants").size() + " thành viên");
            peerPresence.setIcon(null);
            peerPresence.setForeground(MUTED);
        } else {
            JsonNode peer = otherParticipant(active);
            boolean online = peer != null && isOnline(id(peer));
            peerPresence.setText(online ? "Đang hoạt động" : "Ngoại tuyến");
            peerPresence.setIcon(presenceIcon(online));
            peerPresence.setForeground(online ? new Color(62, 195, 127) : MUTED);
        }
        peerPresence.setVisible(true);
        messageHeader.revalidate();
        messageHeader.repaint();
    }

    private JLabel presenceStatus(String participantId) {
        boolean online = isOnline(participantId);
        var state = styledLabel(online ? "Đang hoạt động" : "Ngoại tuyến", 12,
            online ? new Color(62, 195, 127) : MUTED, false);
        state.setIcon(presenceIcon(online));
        state.setIconTextGap(6);
        return state;
    }

    private void refreshPresenceViews() {
        renderConversations();
        updateConversationPresence();
        if (conversationInfo.isVisible()) refreshConversationInfo();
    }

    private static JComponent avatarWithPresence(String text, int size, boolean online) {
        var container = new JPanel(null);
        container.setOpaque(false);
        container.setPreferredSize(new Dimension(size, size));
        var portrait = avatar(text, size);
        portrait.setBounds(0, 0, size, size);
        container.add(portrait);
        if (online) {
            var dot = new JComponent() {
                @Override protected void paintComponent(Graphics graphics) {
                    Graphics2D drawing = (Graphics2D) graphics.create();
                    drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    drawing.setColor(BACKGROUND);
                    drawing.fillOval(0, 0, 13, 13);
                    drawing.setColor(new Color(62, 195, 127));
                    drawing.fillOval(2, 2, 9, 9);
                    drawing.dispose();
                }
            };
            dot.setBounds(size - 13, size - 13, 13, 13);
            container.add(dot);
        }
        return container;
    }

    private static Icon presenceIcon(boolean online) {
        return new Icon() {
            @Override public int getIconWidth() { return 9; }
            @Override public int getIconHeight() { return 9; }
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(online ? new Color(62, 195, 127) : MUTED);
                drawing.fillOval(x, y, 8, 8);
                drawing.dispose();
            }
        };
    }

    private void addInfoSection(String title, java.util.function.Consumer<JPanel> content) {
        var section = panel(new BorderLayout(0, 6), PANEL);
        section.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER),
            new EmptyBorder(10, 4, 8, 4)));
        var heading = styledLabel(title, 12, ACCENT, true);
        section.add(heading, BorderLayout.NORTH);
        var actions = panel(new GridLayout(0, 1, 7, 7), PANEL);
        content.accept(actions);
        section.add(actions, BorderLayout.CENTER);
        section.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.setMaximumSize(new Dimension(Integer.MAX_VALUE, section.getPreferredSize().height));
        conversationInfoContent.add(section);
    }

    private void addInfoAction(JPanel target, String text, Runnable action) {
        var command = button(text, action);
        command.setHorizontalAlignment(SwingConstants.CENTER);
        command.setFont(command.getFont().deriveFont(Font.BOLD, 11f));
        command.setBackground(new Color(25, 28, 33));
        command.setFocusPainted(false);
        command.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        command.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 15, new Insets(1, 1, 1, 1)),
            new EmptyBorder(8, 7, 8, 7)));
        command.setToolTipText(text);
        command.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) { command.setBackground(new Color(42, 33, 28)); }
            @Override public void mouseExited(java.awt.event.MouseEvent event) { command.setBackground(new Color(25, 28, 33)); }
        });
        target.add(command);
    }

    private void toggleConversationInfo() {
        if (active == null) return;
        conversationInfo.setVisible(!conversationInfo.isVisible());
        if (conversationInfo.isVisible()) refreshConversationInfo();
        revalidate();
        repaint();
    }

    private void updateResponsiveWidths() {
        int width = getWidth();
        if (width <= 0) return;
        int sidebarWidth = Math.max(190, Math.min(320, (int) Math.round(width * .34)));
        if (sidebar.getPreferredSize().width != sidebarWidth) {
            sidebar.setPreferredSize(new Dimension(sidebarWidth, 0));
        }
        int bodyWidth = Math.max(0, width - sidebarWidth);
        int infoWidth = Math.max(160, Math.min(310, (int) Math.round(bodyWidth * .34)));
        if (conversationInfo.getPreferredSize().width != infoWidth) {
            conversationInfo.setPreferredSize(new Dimension(infoWidth, 0));
        }
        conversationInfo.setMinimumSize(new Dimension(0, 0));
        revalidate();
        conversationList.revalidate();
        refreshMessageCellLayout();
    }

    private void refreshMessageCellLayout() {
        messageCellCache.clear();
        alternateMessageRenderer = !alternateMessageRenderer;
        messageList.setCellRenderer(alternateMessageRenderer ? messageRendererB : messageRendererA);
        messageList.revalidate();
        messageList.repaint();
    }

    private void invalidateMessageCells(String messageId) {
        if (messageId == null || messageId.isBlank()) return;
        messageCellCache.keySet().removeIf(key -> key.messageId().equals(messageId));
    }

    private void refreshMessageRowLayout(String messageId) {
        invalidateMessageCells(messageId);
        for (int index = 0; index < messages.size(); index++) {
            if (!id(messages.get(index)).equals(messageId)) continue;
            // Notify the variable-height list that this row's preferred size may have changed.
            messages.set(index, messages.get(index));
            messageList.revalidate();
            messageList.repaint();
            return;
        }
    }

    private void showUserQr(JsonNode person) {
        String profileId = id(person);
        if (profileId.isBlank()) {
            error(this, new IllegalArgumentException("Không tìm thấy tài khoản trong cuộc trò chuyện."));
            return;
        }
        InviteQr.show(this, "Mã QR kết bạn · " + name(person),
            config.webUrl() + "/feed/profile/" + profileId + "?action=add_friend");
    }

    private void configureQuickReactions() {
        quickReactionBar.setBorder(new EmptyBorder(0, 0, 3, 0));
        quickReactionBar.add(styledLabel("Thả cảm xúc", 11, MUTED, false));
        for (String emoji : new String[]{"👍", "❤️", "😂", "😮", "😢", "😡"}) {
            var reaction = new JButton(ChatEmoji.icon(emoji, 21));
            reaction.setToolTipText("Thả " + emoji);
            reaction.getAccessibleContext().setAccessibleName("Thả cảm xúc " + emoji);
            reaction.setFocusPainted(false);
            reaction.setBackground(PANEL);
            reaction.setForeground(TEXT);
            reaction.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 18, new Insets(1, 1, 1, 1)),
                new EmptyBorder(3, 7, 3, 7)));
            reaction.addActionListener(event -> reactToSelectedMessage(emoji));
            quickReactionBar.add(reaction);
        }
        quickReactionBar.add(button("Thêm…", () -> {
            JsonNode selected = messageList.getSelectedValue();
            if (selected != null) ChatEmoji.show(quickReactionBar, value -> react(selected, value));
        }));
        quickReactionBar.setVisible(false);
    }

    private void updateQuickReactionBar() {
        JsonNode selected = messageList.getSelectedValue();
        quickReactionBar.setVisible(active != null && selected != null && !selected.path("isRecalled").asBoolean());
        quickReactionBar.revalidate();
        quickReactionBar.repaint();
    }

    private void reactToSelectedMessage(String reaction) {
        JsonNode selected = messageList.getSelectedValue();
        if (selected == null || active == null || selected.path("isRecalled").asBoolean()) return;
        react(selected, reaction);
    }

    private void chooseEmoji() {
        int start = input.getSelectionStart(), end = input.getSelectionEnd();
        String conversation = activeId();
        ChatEmoji.show(emoji, value -> {
            if (active == null || !activeId().equals(conversation) || !input.isEnabled()) return;
            int length = input.getDocument().getLength();
            input.select(Math.min(start, length), Math.min(end, length));
            input.replaceSelection(value);
            input.requestFocusInWindow();
        });
    }

    private JsonNode messageById(String messageId) {
        for (int index = 0; index < messages.size(); index++) if (id(messages.get(index)).equals(messageId)) return messages.get(index);
        return null;
    }

    private void updateReactions(String messageId, JsonNode reactions) {
        JsonNode current = messageById(messageId);
        if (current == null || !reactions.isArray()) return;
        ObjectNode fresh = current.deepCopy();
        fresh.set("reactions", reactions.deepCopy());
        upsertMessage(fresh);
    }

    private void react(JsonNode message, String reaction) {
        if (message.path("isRecalled").asBoolean()) return;
        interact(message, "POST", MESSAGES + "/reaction", ShrimpleApi.object().put("messageId", id(message)).put("reaction", reaction));
    }

    private void vote(JsonNode message, String optionId) {
        if (message.path("poll").path("closed").asBoolean() || optionId.isBlank()) return;
        interact(message, "POST", MESSAGES + "/" + id(message) + "/vote", ShrimpleApi.object().put("optionId", optionId));
    }

    private boolean canClosePoll(JsonNode message) {
        if (active == null || !active.path("isGroup").asBoolean()) return false;
        boolean member = false;
        for (JsonNode person : active.path("participants")) if (id(person).equals(userId)) member = true;
        return member && (id(message.path("poll").path("createdBy")).equals(userId) ||
            id(active.path("group").path("createdBy")).equals(userId) || Set.of("leader", "admin").contains(role(active, userId)));
    }

    private void closePoll(JsonNode message) {
        if (!canClosePoll(message) || message.path("poll").path("closed").asBoolean()) return;
        if (DesktopUi.confirm(this, "Kết thúc bình chọn này? Các thành viên sẽ không thể đổi phiếu."))
            interact(message, "PUT", MESSAGES + "/" + id(message) + "/poll/close", null);
    }

    private void handleCellAction(JsonNode message, String action) {
        if (message.path("isRecalled").asBoolean()) return;
        if (action.startsWith("react:")) react(message, action.substring(6));
        else if (action.startsWith("vote:")) vote(message, action.substring(5));
        else if (action.equals("close-poll")) closePoll(message);
    }

    private void interact(JsonNode message, String method, String path, ObjectNode body) {
        if (closed || active == null || !activeId().equals(id(message.path("conversationId")))) return;
        String messageId = id(message);
        if (!pendingInteractions.add(messageId)) return;
        interactionErrors.remove(messageId);
        refreshMessageRowLayout(messageId);
        int selected = generation;
        async(() -> api.request(method, path, body), response -> {
            if (closed || selected != generation) return;
            pendingInteractions.remove(messageId);
            if (response.path("message").isObject()) upsertMessage(response.path("message"));
            else updateReactions(messageId, response.path("reactions"));
            refreshMessageRowLayout(messageId);
        }, failure -> {
            if (closed || selected != generation) return;
            pendingInteractions.remove(messageId);
            interactionErrors.put(messageId, "Không cập nhật được. Nhấn lại để thử.");
            status.setText(failure.getMessage());
            refreshMessageRowLayout(messageId);
        });
    }

    void event(String name, JsonNode data) {
        if (!isEventDispatchThread()) {
            invokeLater(() -> event(name, data));
            return;
        }
        if (closed) return;
        switch (name) {
            case "connect" -> {
                socketConnected = true;
                sessionExpired = false;
                connection.setText("Đã kết nối");
                dirtyHistory = true;
                updateRecovery();
            }
            case "disconnect" -> {
                socketConnected = false;
                onlineUsers = Set.of();
                refreshPresenceViews();
                connection.setText("Đang kết nối lại…");
                updateRecovery();
                return;
            }
            case "sessionError" -> {
                socketConnected = false;
                sessionExpired = true;
                connection.setText("Phiên hết hạn. Hãy đăng nhập lại.");
                updateRecovery();
                return;
            }
            case "getOnlineUsers" -> {
                var visibleUsers = new java.util.HashSet<String>();
                if (data.isArray()) data.forEach(value -> {
                    if (value.isTextual() && !value.asText().isBlank()) visibleUsers.add(value.asText());
                });
                onlineUsers = Set.copyOf(visibleUsers);
                refreshPresenceViews();
                return;
            }
            case "conversationRemoved" -> {
                String removed = data.path("conversationId").asText();
                if (loadingList) listDirty = true;
                all = all.stream().filter(item -> !id(item).equals(removed)).toList();
                if (activeId().equals(removed)) select(null);
                renderConversations();
                reportUnreadCount();
            }
            case "newMessage" -> {
                if (active != null && activeId().equals(id(data.path("conversationId")))) {
                    upsertMessage(data);
                    if (!userId.equals(id(data.path("senderId")))) readPending = true;
                }
            }
            case "messageUpdated" -> {
                if (active != null && activeId().equals(id(data.path("conversationId")))) upsertMessage(data);
            }
            case "messageReaction" -> {
                if (activeId().equals(id(data.path("conversationId")))) updateReactions(data.path("messageId").asText(), data.path("reactions"));
                return;
            }
            case "messageRecalled", "messagePinStatus" ->
                dirtyHistory |= active != null && activeId().equals(id(data.path("conversationId")));
            case "newConversation", "conversationUpdated", "friendRequestAccepted" -> { }
            default -> { return; }
        }
        update.restart();
    }

    private void refresh() {
        if (closed) return;
        updateRecovery();
        if (dirtyHistory && active != null && isShowing()) {
            dirtyHistory = false;
            loadHistory();
        } else if (readPending) markActiveConversationRead();
        scheduleConversationRefresh();
    }

    private void scheduleConversationRefresh() {
        if (closed || conversationRefresh.isRunning()) return;
        long elapsed = lastConversationLoadNanos == 0 ? CONVERSATION_REFRESH_INTERVAL_MS
            : (System.nanoTime() - lastConversationLoadNanos) / 1_000_000;
        long delay = Math.max(0, CONVERSATION_REFRESH_INTERVAL_MS - elapsed);
        if (delay == 0) loadConversations();
        else {
            conversationRefresh.setInitialDelay((int) delay);
            conversationRefresh.restart();
        }
    }

    private void updateRecovery() {
        if (!closed && active != null && isShowing() && !socketConnected && !sessionExpired) recovery.start();
        else recovery.stop();
    }

    private void syncLatestMessage() {
        if (closed || socketConnected || sessionExpired || active == null || !isShowing() || loadingLatest || loadingHistory) return;
        loadingLatest = true;
        int selected = generation;
        String path = CONVERSATIONS + "/" + activeId() + "/messages?limit=1";
        async(() -> api.request("GET", path, null), result -> {
            loadingLatest = false;
            if (closed || selected != generation || socketConnected) return;
            result.path("messages").forEach(this::upsertMessage);
        }, error -> {
            loadingLatest = false;
            if (!closed && selected == generation && !socketConnected) status.setText(error.getMessage());
        });
    }

    private void loadConversations() {
        if (closed) return;
        conversationRefresh.stop();
        if (loadingList) { listDirty = true; return; }
        loadingList = true;
        lastConversationLoadNanos = System.nanoTime();
        async(() -> api.request("GET", CONVERSATIONS, null), result -> {
            if (closed) return;
            loadingList = false;
            if (listDirty) { listDirty = false; scheduleConversationRefresh(); return; }
            var received = new ArrayList<JsonNode>();
            result.path("conversations").forEach(received::add);
            all = received;
            if (active != null) {
                var fresh = all.stream().filter(item -> id(item).equals(activeId())).findFirst();
                if (fresh.isEmpty()) select(null);
                else {
                    boolean participantsChanged = !active.path("participants").equals(fresh.get().path("participants")) ||
                        !active.path("group").equals(fresh.get().path("group"));
                    active = fresh.get();
                    if (participantsChanged) refreshMessageCellLayout();
                    heading.setText(conversationName(active));
                    updateConversationPresence();
                    refreshConversationInfo();
                }
            }
            renderConversations();
            reportUnreadCount();
        }, error -> {
            loadingList = false;
            if (closed) return;
            status.setText(error.getMessage());
            if (listDirty) { listDirty = false; scheduleConversationRefresh(); }
        });
    }

    private int unreadCount(JsonNode conversation) {
        return Math.max(0, conversation.path("unreadCounts").path(userId).asInt());
    }

    private void reportUnreadCount() {
        unreadCountListener.accept(all.stream().mapToLong(this::unreadCount).sum());
    }

    private void renderConversations() {
        replacingList = true;
        try {
            String search = filter.getText().strip().toLowerCase(java.util.Locale.ROOT);
            conversations.clear();
            var ordered = all.stream().sorted(Comparator.comparingInt(item -> unreadCount(item) > 0 ? 0 : 1)).toList();
            for (JsonNode item : ordered) {
                if (!conversationName(item).toLowerCase(java.util.Locale.ROOT).contains(search)) continue;
                conversations.addElement(item);
                if (id(item).equals(activeId())) conversationList.setSelectedIndex(conversations.size() - 1);
            }
        } finally { replacingList = false; }
    }

    private void select(JsonNode conversation) {
        if (idOrEmpty(conversation).equals(activeId())) return;
        closeAudio();
        closeLocation();
        active = conversation;
        generation++;
        loadingHistory = false;
        historyDirty = false;
        readPending = false;
        pages = 1;
        messageCellCache.clear();
        pendingInteractions.clear();
        interactionErrors.clear();
        messages.clear();
        input.setText("");
        more.setVisible(false);
        status.setText("");
        heading.setText(active == null ? "Chọn cuộc trò chuyện" : conversationName(active));
        updateConversationPresence();
        messageHeader.setVisible(active != null);
        composer.setVisible(active != null);
        ((CardLayout) messageViews.getLayout()).show(messageViews, active == null ? "empty" : "messages");
        refreshConversationInfo();
        updateQuickReactionBar();
        enableActions();
        if (active != null) loadHistory();
        updateRecovery();
    }

    private void upsertMessage(JsonNode message) {
        String messageId = id(message);
        if (messageId.isBlank() || !activeId().equals(id(message.path("conversationId")))) return;
        if (loadingHistory) historyDirty = true;
        int index = -1;
        for (int current = 0; current < messages.size(); current++) {
            if (id(messages.get(current)).equals(messageId)) {
                index = current;
                break;
            }
        }
        if (index >= 0) {
            invalidateMessageCells(messageId);
            messages.set(index, message);
            return;
        }

        int insertion = messages.size();
        Instant createdAt = messageInstant(message);
        while (insertion > 0 && createdAt.isBefore(messageInstant(messages.get(insertion - 1)))) insertion--;
        boolean atBottom = messageList.getLastVisibleIndex() >= messages.size() - 1;
        messages.add(insertion, message);
        if (atBottom) messageList.ensureIndexIsVisible(insertion);
    }

    private static Instant messageInstant(JsonNode message) {
        try { return Instant.parse(message.path("createdAt").asText()); }
        catch (java.time.DateTimeException ignored) { return Instant.EPOCH; }
    }

    private void messageSelectionChanged(ListSelectionEvent event) {
        if (!event.getValueIsAdjusting()) {
            enableActions();
            updateQuickReactionBar();
        }
    }

    private record History(List<JsonNode> messages, boolean hasMore) { }

    private void loadMore() { pages++; loadHistory(); }

    private void markActiveConversationRead() {
        String conversationId = activeId();
        Window window = SwingUtilities.getWindowAncestor(this);
        if (closed || conversationId.isBlank() || !isShowing() || (window != null && !window.isFocused()) ||
            !markingRead.add(conversationId)) return;
        readPending = false;
        async(() -> api.request("PATCH", CONVERSATIONS + "/" + conversationId + "/read", null), ignored -> {
            finishMarkingRead(conversationId);
            scheduleConversationRefresh();
        }, error -> {
            if (!closed && conversationId.equals(activeId())) status.setText(error.getMessage());
            finishMarkingRead(conversationId);
        });
    }

    private void finishMarkingRead(String conversationId) {
        markingRead.remove(conversationId);
        if (readPending && conversationId.equals(activeId())) markActiveConversationRead();
    }

    private void loadHistory() {
        if (closed || active == null) return;
        if (loadingHistory) { historyDirty = true; return; }
        loadingHistory = true;
        more.setEnabled(false);
        int selected = generation, total = pages;
        String path = CONVERSATIONS + "/" + activeId();
        if (isShowing()) {
            readPending = true;
            markActiveConversationRead();
        }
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
            return new History(history, !cursor.isEmpty());
        }, history -> {
            if (closed || selected != generation) return;
            loadingHistory = false;
            if (historyDirty) { historyDirty = false; loadHistory(); return; }
            String chosen = idOrEmpty(messageList.getSelectedValue());
            int firstVisible = messageList.getFirstVisibleIndex();
            String anchor = firstVisible >= 0 && firstVisible < messages.size() ? id(messages.get(firstVisible)) : "";
            boolean atBottom = messageList.getLastVisibleIndex() >= messages.size() - 1;
            int oldSize = messages.size();
            messageCellCache.clear();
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
        recordVoice.setEnabled(available && !sending);
        emoji.setEnabled(available && !sending);
        pollButton.setVisible(available && active.path("isGroup").asBoolean());
        pollButton.setEnabled(available && !sending);
        details.setEnabled(available);
    }

    private void sendText() {
        String text = input.getText().strip();
        if (active != null && !sending && !text.isEmpty()) send(active, text, "text", null, false);
    }

    private void attachmentMenu() {
        JsonNode conversation = active;
        if (conversation == null || sending) return;
        var menu = darkPopupMenu("CHIA SẺ");
        popupItem(menu, "Hình ảnh", false, outlineIcon("image", 18, TEXT), () -> attach(true));
        popupItem(menu, "Tệp và âm thanh", false, outlineIcon("file", 18, TEXT), () -> attach(false));
        popupItem(menu, "Ghi âm", false, outlineIcon("microphone", 18, TEXT), this::recordVoice);
        popupItem(menu, "Chia sẻ vị trí hiện tại", false, outlineIcon("location", 18, TEXT),
            () -> location(conversation));
        menu.show(attach, 0, attach.getHeight());
    }

    private void recordVoice() {
        JsonNode conversation = active;
        if (conversation == null || sending || closed) return;
        closeAudio();
        VoiceNote.record(this, temporary -> {
            if (closed || sending || !activeId().equals(id(conversation))) {
                try { java.nio.file.Files.deleteIfExists(temporary); } catch (java.io.IOException ignored) { }
            } else send(conversation, "", "audio", temporary, true);
        });
    }

    private void attach(boolean imagesOnly) {
        JsonNode conversation = active;
        var file = AttachmentPicker.choose(this, imagesOnly);
        if (file == null || closed || conversation == null || sending || !activeId().equals(id(conversation))) return;
        String filename = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        String mime;
        try { mime = java.nio.file.Files.probeContentType(file); }
        catch (java.io.IOException error) {
            status.setText("Không đọc được loại tệp: " + error.getMessage());
            return;
        }
        String type = mime != null && mime.startsWith("image/") || filename.matches(".*\\.(png|jpe?g|webp|gif|bmp|avif)$") ? "image"
            : mime != null && mime.startsWith("video/") || filename.matches(".*\\.(mp4|mov|webm|m4v|avi|mkv)$") ? "video"
            : mime != null && mime.startsWith("audio/") || filename.matches(".*\\.(wav|mp3|ogg|m4a|aac|flac|opus)$") ? "audio" : "file";
        send(conversation, "", type, file, false);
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
                    if (type.equals("image")) {
                        String image;
                        try {
                            image = DesktopMedia.inlineImage(file, 7L * 1024 * 1024);
                        } catch (java.io.IOException inlineError) {
                            JsonNode uploaded = api.upload(MESSAGES + "/upload", "file", file, java.util.Map.of());
                            image = uploaded.path("url").asText("");
                            if (image.isBlank()) throw inlineError;
                        }
                        message.put("image", image).put("content", file.getFileName().toString());
                    } else {
                        JsonNode uploaded = api.upload(MESSAGES + "/upload", "file", file, java.util.Map.of());
                        message.put("file", uploaded.path("url").asText())
                            .put("content", removeFile ? "Tin nhắn thoại" : uploaded.path("originalName").asText(file.getFileName().toString()));
                    }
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
            upsertMessage(result.path("message"));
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

    private void showMessageActions(JsonNode message, Component invoker, int x, int y) {
        if (message == null || active == null) return;
        String path = MESSAGES + "/" + id(message);
        String url = messageMediaUrl(message);
        var menu = darkPopupMenu("TIN NHẮN");

        if (!message.path("isRecalled").asBoolean()) {
            if (!url.isBlank()) {
                messageActionItem(menu, "audio".equals(message.path("messageType").asText()) ? "Nghe âm thanh" : "Mở tệp hoặc ảnh",
                    false, () -> openMedia(message, url));
                messageActionItem(menu, "Tải tệp về…", false, () -> downloadMedia(message, url));
            }
            if ("location".equals(message.path("messageType").asText())) {
                messageActionItem(menu, "Mở bản đồ", false, () -> openLocation(message));
            }
            messageActionItem(menu, "Bày tỏ cảm xúc", false, () -> ChatEmoji.show(composer, value -> react(message, value)));
            messageActionItem(menu, message.path("isPinned").asBoolean() ? "Bỏ ghim" : "Ghim", false,
                () -> act("PUT", path + "/pin", null, this::changed));
            messageActionItem(menu, "Chuyển tiếp", false, () -> {
                var select = choose(all, "Chuyển tiếp đến", this::conversationName);
                if (!select.isEmpty()) {
                    var body = ShrimpleApi.object();
                    select.forEach(value -> body.withArray("targetConversationIds").add(id(value)));
                    act("POST", path + "/forward", body, this::changed);
                }
            });
            var poll = message.path("poll");
            if ("poll".equals(message.path("messageType").asText()) && !poll.path("closed").asBoolean()) {
                messageActionItem(menu, "Bình chọn", false, () -> vote(message));
                if (canClosePoll(message)) {
                    messageActionItem(menu, "Kết thúc bình chọn", true, () -> closePoll(message));
                }
            }
            if (id(message.path("senderId")).equals(userId)) messageActionItem(menu, "Thu hồi", true, () -> {
                if (DesktopUi.confirm(this, "Thu hồi tin nhắn này cho mọi người?")) act("PUT", path + "/recall", null, this::changed);
            });
        }
        if (menu.getComponentCount() > 1) {
            var separator = new JSeparator();
            separator.setForeground(BORDER);
            separator.setMaximumSize(new Dimension(220, 1));
            separator.setAlignmentX(Component.LEFT_ALIGNMENT);
            menu.add(Box.createVerticalStrut(4));
            menu.add(separator);
            menu.add(Box.createVerticalStrut(4));
        }
        messageActionItem(menu, "Xóa với tôi", true, () -> {
            if (DesktopUi.confirm(this, "Xóa tin nhắn khỏi lịch sử của bạn?")) act("PUT", path + "/delete-for-me", null, this::changed);
        });
        menu.show(invoker, x, y);
    }

    private JPopupMenu darkPopupMenu(String title) {
        var menu = new JPopupMenu() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(PANEL);
                drawing.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                drawing.setColor(BORDER);
                drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                drawing.dispose();
            }
        };
        menu.setOpaque(false);
        menu.setBorder(new EmptyBorder(9, 8, 9, 8));
        menu.setLayout(new BoxLayout(menu, BoxLayout.Y_AXIS));
        var heading = label(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 10f));
        heading.setForeground(MUTED);
        heading.setBorder(new EmptyBorder(1, 10, 7, 0));
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        menu.add(heading);
        return menu;
    }

    private void messageActionItem(JPopupMenu menu, String caption, boolean destructive, Runnable action) {
        popupItem(menu, caption, destructive, null, action);
    }

    private void popupItem(JPopupMenu menu, String caption, boolean destructive, Icon icon, Runnable action) {
        var item = new JMenuItem(caption);
        item.setFont(item.getFont().deriveFont(Font.PLAIN, 13f));
        item.setForeground(destructive ? new Color(255, 132, 132) : TEXT);
        item.setIcon(icon);
        item.setIconTextGap(11);
        item.setBorder(new EmptyBorder(8, 10, 8, 10));
        item.setPreferredSize(new Dimension(238, 38));
        item.setMaximumSize(new Dimension(238, 38));
        item.setAlignmentX(Component.LEFT_ALIGNMENT);
        item.setOpaque(false);
        item.setUI(new BasicMenuItemUI() {
            @Override protected void paintBackground(Graphics graphics, JMenuItem menuItem, Color background) {
                if (!menuItem.getModel().isArmed() && !menuItem.getModel().isSelected()) return;
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(destructive ? new Color(104, 39, 39) : new Color(43, 47, 53));
                drawing.fillRoundRect(2, 1, menuItem.getWidth() - 4, menuItem.getHeight() - 2, 9, 9);
                drawing.dispose();
            }
        });
        item.addActionListener(event -> action.run());
        menu.add(item);
    }

    private void detailsMenu() {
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
        if (chosen.size() == 1) vote(message, chosen.get(0).path("id").asText());
        else if (chosen.size() > 1) status.setText("Chọn từng phương án để bình chọn.");
    }

    private void createPoll(JsonNode conversation) {
        if (conversation == null || !conversation.path("isGroup").asBoolean() || closed) return;
        int selected = generation;
        var dialog = new PollComposer(this, api, id(conversation), message -> {
            if (closed || selected != generation) return;
            upsertMessage(message);
            scheduleConversationRefresh();
        });
        dialog.setVisible(true);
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

    private void newMessage() {
        act("GET", "/api/friends", null, result -> {
            JsonNode friend = chooseOne(asList(result.path("friends")), "Tin nhắn mới · Chọn bạn bè", DesktopUi::name);
            if (friend == null) return;
            act("POST", CONVERSATIONS, ShrimpleApi.object().put("isGroup", false).put("recipientId", id(friend)),
                response -> openConversation(response.path("conversation")));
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

    private JsonNode chooseOne(List<JsonNode> items, String title, java.util.function.Function<JsonNode, String> formatter) {
        if (items.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Bạn chưa có bạn bè để bắt đầu trò chuyện.", title, JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        var model = new DefaultListModel<JsonNode>();
        items.forEach(model::addElement);
        var list = new JList<>(model);
        styleList(list);
        list.setCellRenderer((view, item, index, selected, focus) -> cell(formatter.apply(item), "", selected, focus));
        list.setSelectedIndex(0);
        var scroll = scroll(list);
        scroll.setPreferredSize(new Dimension(360, Math.min(290, items.size() * 48 + 10)));
        int result = JOptionPane.showConfirmDialog(this, scroll, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return result == JOptionPane.OK_OPTION ? list.getSelectedValue() : null;
    }

    private void members(JsonNode conversation) {
        var chosen = choose(asList(conversation.path("participants")), "Thành viên", user -> name(user) + "  ·  " +
            (isOnline(id(user)) ? "Đang hoạt động" : "Ngoại tuyến") + "  ·  " + switch (user.path("role").asText()) {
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
        if (sending || locating || closed) return;
        locating = true;
        int selected = generation;
        var dialog = new LocationDialog(this);
        locationDialog = dialog;
        try {
            var coordinates = dialog.choose();
            if (coordinates == null || closed) return;
            if (selected != generation || !id(conversation).equals(activeId())) {
                status.setText("Đã hủy chia sẻ vì cuộc trò chuyện đã thay đổi.");
                return;
            }
            var content = ShrimpleApi.object().put("lat", coordinates.latitude())
                .put("lng", coordinates.longitude()).put("address", "Vị trí hiện tại");
            status.setText("");
            send(conversation, content.toString(), "location", null, false);
        } finally {
            dialog.dispose();
            if (locationDialog == dialog) locationDialog = null;
            locating = false;
        }
    }

    private void closeLocation() {
        if (locationDialog != null) { locationDialog.dispose(); locationDialog = null; }
    }

    private void openLocation(JsonNode message) {
        try {
            var coords = JSON.readTree(message.path("content").asText());
            double lat = coords.path("lat").asDouble(Double.NaN), lng = coords.path("lng").asDouble(Double.NaN);
            if (!Double.isFinite(lat) || !Double.isFinite(lng) ||
                !(Math.abs(lat) <= 90 && Math.abs(lng) <= 180)) throw new IllegalArgumentException();
            showLocationDialog(coords.path("address").asText("Vị trí đã chia sẻ"), lat, lng);
        } catch (Exception error) { status.setText("Tin nhắn không chứa tọa độ hợp lệ."); }
    }

    private void showLocationDialog(String address, double latitude, double longitude) {
        var dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Vị trí đã chia sẻ",
            java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        var content = panel(new BorderLayout(0, 16), PANEL);
        content.setBorder(new EmptyBorder(20, 22, 18, 22));

        var heading = panel(new BorderLayout(12, 0), PANEL);
        var pin = panel(new GridBagLayout(), new Color(51, 30, 22));
        pin.setPreferredSize(new Dimension(48, 48));
        pin.add(new JLabel(colorIcon("profile", 25)));
        heading.add(pin, BorderLayout.WEST);
        var titles = panel(new GridLayout(0, 1, 0, 5), PANEL);
        var title = label("Vị trí đã chia sẻ");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        var subtitle = styledLabel(address, 13, MUTED, false);
        titles.add(title);
        titles.add(subtitle);
        heading.add(titles, BorderLayout.CENTER);
        content.add(heading, BorderLayout.NORTH);

        String coordinateText = String.format(java.util.Locale.ROOT, "%.6f, %.6f", latitude, longitude);
        var coordinateCard = panel(new BorderLayout(0, 7), new Color(23, 26, 31));
        coordinateCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(13, 15, 13, 15)));
        coordinateCard.add(styledLabel("TỌA ĐỘ", 10, MUTED, true), BorderLayout.NORTH);
        var coordinate = label(coordinateText);
        coordinate.setFont(new Font("Monospaced", Font.BOLD, 16));
        coordinateCard.add(coordinate, BorderLayout.CENTER);
        content.add(coordinateCard, BorderLayout.CENTER);

        var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
        var copy = button("Sao chép tọa độ", () -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(coordinateText), null);
            status.setText("Đã sao chép tọa độ.");
        });
        var close = button("Đóng", dialog::dispose);
        actions.add(copy);
        actions.add(close);
        content.add(actions, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(390, dialog.getHeight()));
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void media(JsonNode result) {
        var files = new ArrayList<JsonNode>();
        result.elements().forEachRemaining(values -> values.forEach(files::add));
        var chosen = choose(files, "Nội dung đã chia sẻ", file -> file.path("fileName").asText("Ảnh"));
        if (chosen.size() == 1) {
            var file = chosen.get(0);
            openMedia(file, file.path("url").asText(file.path("imgUrl").asText(file.path("fileUrl").asText())));
        }
    }

    private void downloadMedia(JsonNode message, String url) {
        String filename = message.path("content").asText("");
        if (filename.isBlank()) filename = "shrimple-media";
        var chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File(filename));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.nio.file.Path destination = chooser.getSelectedFile().toPath();
        status.setText("Đang tải tệp…");
        async(() -> {
            DesktopMedia.download(api.baseUrl(), url, destination, 50L * 1024 * 1024);
            return destination;
        }, saved -> status.setText("Đã tải tệp: " + saved.getFileName()), error -> status.setText(error.getMessage()));
    }

    private void closeAudio() {
        if (audioDialog != null) { audioDialog.dispose(); audioDialog = null; }
    }

    private void openMedia(JsonNode message, String url) {
        String type = message.path("messageType").asText(message.path("type").asText(""));
        String filename = message.path("fileName").asText(message.path("content").asText("Âm thanh"));
        boolean audio = "audio".equals(type) || "Tin nhắn thoại".equals(filename) ||
            filename.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(wav|mp3|ogg|m4a|aac|flac|opus)$") ||
            url.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(wav|mp3|ogg|m4a|aac|flac|opus)(?:[?#].*)?$");
        if (!audio) { openMedia(url); return; }
        try {
            String source = DesktopMedia.audioPlaybackUri(api.baseUrl(), url).toString();
            closeAudio();
            var dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Nghe tin nhắn thoại",
                Dialog.ModalityType.MODELESS);
            audioDialog = dialog;
            var content = panel(new BorderLayout(0, 16), PANEL);
            content.setBorder(new EmptyBorder(20, 20, 18, 20));
            var title = styledLabel(ellipsize(filename.isBlank() ? "Tin nhắn thoại" : filename,
                new Font("SansSerif", Font.BOLD, 16), 430), 16, TEXT, true);
            title.setIcon(colorIcon("microphone", 30));
            title.setIconTextGap(10);
            title.setToolTipText(filename);
            content.add(title, BorderLayout.NORTH);
            var player = new AudioPlayer(source, true);
            content.add(player, BorderLayout.CENTER);
            var actions = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), PANEL);
            actions.add(button("Tải lại", () -> openMedia(message, url)));
            actions.add(button("Tải về", () -> downloadMedia(message, url)));
            actions.add(button("Đóng", dialog::dispose));
            content.add(actions, BorderLayout.SOUTH);
            dialog.setContentPane(content);
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowClosed(java.awt.event.WindowEvent event) {
                    player.close();
                    if (audioDialog == dialog) audioDialog = null;
                }
            });
            dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.setMinimumSize(new Dimension(480, 250));
            dialog.setSize(560, 270);
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
        } catch (java.io.IOException error) { status.setText(error.getMessage()); }
    }

    private void openMedia(String url) {
        if (DesktopMedia.isInlineImageUrl(url)) {
            try {
                var image = DesktopMedia.preview(api.baseUrl(), url, false, 8 * 1024 * 1024);
                var preview = new JLabel(scaleIcon(new ImageIcon(image), 900, 650), SwingConstants.CENTER);
                var content = new JScrollPane(preview);
                content.setPreferredSize(new Dimension(Math.min(920, image.getWidth() + 20), Math.min(680, image.getHeight() + 20)));
                JOptionPane.showMessageDialog(this, content, "Ảnh trong tin nhắn", JOptionPane.PLAIN_MESSAGE);
            } catch (java.io.IOException error) {
                status.setText(error.getMessage());
            }
            return;
        }
        try { openLink(this, DesktopMedia.resolve(api.baseUrl(), url).toString()); }
        catch (java.io.IOException error) { status.setText(error.getMessage()); }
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

    private static String conversationPreview(JsonNode message) {
        if (message.isMissingNode() || message.isNull()) return "Chưa có tin nhắn";
        if (message.path("isRecalled").asBoolean()) return "Tin nhắn đã bị thu hồi";
        return switch (message.path("messageType").asText("text")) {
            case "image" -> "Hình ảnh";
            case "video" -> "Video";
            case "audio" -> "Tin nhắn thoại";
            case "file" -> {
                String filename = message.path("content").asText("").strip();
                yield filename.isBlank() ? "Tệp đính kèm" : "Tệp · " + filename;
            }
            case "location" -> "Vị trí";
            case "poll" -> "Bình chọn";
            case "group_call" -> "Cuộc gọi nhóm";
            default -> message.path("content").asText("");
        };
    }

    private static JPanel emptyMessageState() {
        var empty = panel(new GridBagLayout(), BACKGROUND);
        var content = panel(null, BACKGROUND);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        JLabel title = styledLabel("Chọn một tin nhắn", 24, TEXT, true);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel description = styledLabel("Chọn một cuộc trò chuyện hiện có hoặc bắt đầu cuộc trò chuyện mới.", 13, MUTED, false);
        description.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(title);
        content.add(Box.createVerticalStrut(8));
        content.add(description);
        empty.add(content);
        return empty;
    }

    private static JLabel styledLabel(String text, int size, Color color, boolean bold) {
        JLabel label = DesktopUi.label(text);
        label.setForeground(color);
        label.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, size));
        return label;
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
        return text;
    }

    private Component messageCell(JsonNode message, boolean selected, boolean focus, int viewWidth, boolean showActions) {
        Component content = messageContentCell(message, selected, focus, viewWidth, showActions);
        if (message.path("isRecalled").asBoolean()) return content;
        var wrap = panel(new BorderLayout(0, 2), BACKGROUND);
        wrap.add(content, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(0, 3), BACKGROUND);
        boolean own = id(message.path("senderId")).equals(userId);
        if (!message.path("reactions").isEmpty()) footer.add(MessageReactions.render(message.path("reactions"), userId, own,
            pendingInteractions.contains(id(message)), viewWidth), BorderLayout.CENTER);
        String failure = interactionErrors.get(id(message));
        if (failure != null) {
            var error = styledLabel(failure, 11, new Color(245, 126, 110), false);
            error.setHorizontalAlignment(own ? SwingConstants.RIGHT : SwingConstants.LEFT);
            error.setBorder(new EmptyBorder(0, 20, 3, 20));
            footer.add(error, BorderLayout.SOUTH);
        }
        wrap.add(footer, BorderLayout.SOUTH);
        return wrap;
    }

    private Component messageContentCell(JsonNode message, boolean selected, boolean focus, int viewWidth, boolean showActions) {
        String sender = id(message.path("senderId"));
        boolean own = sender.equals(userId);
        String author = own ? "Bạn" : participantName(sender);
        String title = author + "  ·  " + time(message)
            + (message.path("isPinned").asBoolean() ? "  ·  Đã ghim" : "");
        String type = message.path("messageType").asText("text");
        if (message.path("isRecalled").asBoolean()) {
            return withMessageActions(bubble(title, "Tin nhắn đã bị thu hồi", own, selected, focus, viewWidth),
                own, showActions);
        }

        if ("poll".equals(type)) {
            int width = Math.max(190, Math.min(360, viewWidth - 90));
            var card = new PollCard(message.path("poll"), userId, canClosePoll(message), pendingInteractions.contains(id(message)), width,
                optionId -> vote(message, optionId), () -> closePoll(message));
            var stack = panel(new BorderLayout(0, 5), BACKGROUND);
            var metadata = styledLabel(title, 11, MUTED, false);
            stack.add(metadata, BorderLayout.NORTH); stack.add(card, BorderLayout.CENTER);
            return withMessageActions(stack, own, showActions);
        }

        String url = messageMediaUrl(message);
        if ("image".equals(type) && !url.isBlank()) {
            String previewKey = previewKey(message, url);
            ImageIcon preview = mediaPreview(previewKey);
            JComponent content;
            if (preview != null) {
                Image image = preview.getImage();
                int maxWidth = Math.max(80, Math.min(320, viewWidth - 100));
                int maxHeight = 480;
                double scale = Math.min((double) maxWidth / image.getWidth(null), (double) maxHeight / image.getHeight(null));
                int width = Math.max(1, (int) Math.round(image.getWidth(null) * scale));
                int height = Math.max(1, (int) Math.round(image.getHeight(null) * scale));
                var imageLabel = new JLabel(new ImageIcon(image.getScaledInstance(width, height, Image.SCALE_SMOOTH)));
                imageLabel.setHorizontalAlignment(SwingConstants.CENTER);
                content = imageLabel;
                content.setToolTipText("Nhấp đúp để mở ảnh");
            } else {
                boolean failed = failedPreviews.containsKey(previewKey);
                var placeholder = styledLabel(failed ? "Không xem trước được ảnh" : "Đang tải ảnh…", 12, MUTED, false);
                placeholder.setHorizontalAlignment(SwingConstants.CENTER);
                placeholder.setPreferredSize(new Dimension(Math.max(80, Math.min(164, viewWidth - 100)), 64));
                if (failed) placeholder.setToolTipText(failedPreviews.get(previewKey) + " · Nhấp đúp để mở ảnh.");
                content = placeholder;
                if (!failedPreviews.containsKey(previewKey)) requestMediaPreview(previewKey, url, false, id(message));
            }
            return withMessageActions(mediaBubble(title, message.path("content").asText(""), content, own, selected, focus,
                    preview == null, viewWidth),
                own, showActions);
        }

        if ("location".equals(type)) return withMessageActions(locationCell(message, title, own, selected, focus),
            own, showActions);

        if (Set.of("file", "audio", "video").contains(type)) {
            String filename = message.path("content").asText("");
            if (filename.isBlank()) filename = switch (type) {
                case "audio" -> "Tin nhắn thoại";
                case "video" -> "Video";
                default -> "Tệp đính kèm";
            };
            String fullFilename = filename;
            if (filename.codePointCount(0, filename.length()) > 44) {
                filename = filename.substring(0, filename.offsetByCodePoints(0, 41)) + "…";
            }
            var fileDetails = panel(new GridLayout(0, 1, 0, 3), new Color(0, 0, 0, 0));
            fileDetails.setOpaque(false);
            var fileName = styledLabel(filename, 13, TEXT, true);
            fileName.setToolTipText(fullFilename);
            fileDetails.add(fileName);
            if ("video".equals(type) && !url.isBlank()) {
                String previewKey = previewKey(message, url);
                ImageIcon poster = mediaPreview(previewKey);
                if (poster != null) {
                    fileDetails.add(new JLabel(scaleIcon(poster, 250, 150)));
                } else {
                    String previewMessage = failedPreviews.containsKey(previewKey)
                        ? "Không thể xem trước video: " + failedPreviews.get(previewKey)
                        : "Đang tải ảnh xem trước video…";
                    fileDetails.add(styledLabel(previewMessage, 11, MUTED, false));
                    if (!failedPreviews.containsKey(previewKey)) requestMediaPreview(previewKey, url, true, id(message));
                }
            }
            fileDetails.add(styledLabel(url.isBlank() ? "Không có liên kết tệp" : "audio".equals(type)
                ? "Nhấn để nghe trong Shrimple" : "Nhấp đúp hoặc mở thao tác để xem", 11, MUTED, false));
            var fileCard = panel(new BorderLayout(10, 0), new Color(0, 0, 0, 0));
            fileCard.setOpaque(false);
            String iconType = "video".equals(type) ? "video" : "audio".equals(type) ? "microphone" : "file";
            fileCard.add(new JLabel(colorIcon(iconType, 32)), BorderLayout.WEST);
            fileCard.add(fileDetails, BorderLayout.CENTER);
            if (!url.isBlank()) {
                String action = "video".equals(type) ? "Phát video" : "audio".equals(type) ? "Mở âm thanh" : "Mở tệp";
                var open = button("audio".equals(type) ? "Phát" : "Mở", () -> openMedia(message, url));
                open.setFont(open.getFont().deriveFont(Font.BOLD, 11f));
                open.setBorder(new EmptyBorder(7, 10, 7, 10));
                open.setToolTipText(action);
                fileCard.add(open, BorderLayout.EAST);
            }
            return withMessageActions(mediaBubble(title, "", fileCard, own, selected, focus, false, viewWidth), own, showActions);
        }

        return withMessageActions(bubble(title, messageText(message), own, selected, focus, viewWidth),
            own, showActions);
    }

    private Component renderMessageCell(JList<? extends JsonNode> list, JsonNode item, int index,
                                        boolean selected, boolean focus) {
        String messageId = id(item);
        if (messageId.isBlank()) messageId = "#" + index;
        boolean showActions = index == hoveredMessageIndex || selected;
        var key = new MessageCellKey(messageId, list.getWidth(), selected, focus, showActions);
        Component cached = messageCellCache.get(key);
        if (cached != null) return cached;
        Component rendered = messageCell(item, selected, focus, list.getWidth(), showActions);
        messageCellCache.put(key, rendered);
        return rendered;
    }

    private Component withMessageActions(Component content, boolean own, boolean visible) {
        var row = panel(new FlowLayout(own ? FlowLayout.RIGHT : FlowLayout.LEFT, 4, 0), BACKGROUND);
        row.setBorder(new EmptyBorder(1, 6, 1, 6));
        var more = new JComponent() {
            {
                setPreferredSize(new Dimension(30, 30));
                setName("message-action-button");
                putClientProperty("chat-action", "more");
                setToolTipText("Tùy chọn tin nhắn");
            }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(visible ? new Color(54, 59, 64) : new Color(36, 40, 45));
                drawing.fillOval(1, 1, getWidth() - 2, getHeight() - 2);
                drawing.setColor(TEXT);
                drawing.setFont(new Font("SansSerif", Font.BOLD, 18));
                FontMetrics metrics = drawing.getFontMetrics();
                String dots = "⋯";
                drawing.drawString(dots, (getWidth() - metrics.stringWidth(dots)) / 2,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
                drawing.dispose();
            }
        };
        if (own) {
            row.add(more);
            row.add(content);
        } else {
            row.add(content);
            row.add(more);
        }
        return row;
    }

    private JPanel mediaBubble(String title, String caption, JComponent content, boolean own,
                               boolean selected, boolean focus, boolean alignLeft, int viewWidth) {
        var wrap = panel(new BorderLayout(), BACKGROUND);
        wrap.setBorder(new EmptyBorder(3, 14, 3, 14));
        Color fill = own ? new Color(125, 53, 18) : new Color(47, 51, 54);
        var bubble = new JPanel(new BorderLayout(0, 7)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(selected ? fill.brighter() : fill);
                drawing.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
                if (focus) { drawing.setColor(ACCENT); drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24); }
                drawing.dispose();
            }
        };
        bubble.setOpaque(false);
        bubble.setBorder(new EmptyBorder(8, 11, 9, 11));
        var heading = styledLabel(title, 11, new Color(227, 213, 207), false);
        bubble.add(heading, BorderLayout.NORTH);
        var body = panel(new BorderLayout(0, 5), new Color(0, 0, 0, 0));
        body.setOpaque(false);
        body.add(content, BorderLayout.CENTER);
        if (!caption.isBlank()) {
            var captionLabel = styledLabel(ellipsize(caption, new Font("SansSerif", Font.PLAIN, 12),
                Math.max(60, Math.min(480, viewWidth - 100))), 12, TEXT, false);
            captionLabel.setToolTipText(caption);
            body.add(captionLabel, BorderLayout.SOUTH);
        }
        bubble.add(body, BorderLayout.CENTER);
        Dimension preferred = body.getPreferredSize();
        int maxWidth = Math.max(110, viewWidth - 58);
        int width = Math.min(maxWidth, Math.max(190, preferred.width + 22));
        bubble.setPreferredSize(new Dimension(width, heading.getPreferredSize().height + preferred.height + 26));
        wrap.add(bubble, !alignLeft && own ? BorderLayout.EAST : BorderLayout.WEST);
        return wrap;
    }

    private ImageIcon mediaPreview(String url) {
        synchronized (mediaPreviews) { return mediaPreviews.get(url); }
    }

    private static String previewKey(JsonNode message, String url) {
        String messageId = id(message);
        return DesktopMedia.isInlineImageUrl(url) && !messageId.isBlank() ? "inline:" + messageId : url;
    }

    private void requestMediaPreview(String cacheKey, String url, boolean video, String messageId) {
        if (!loadingPreviews.add(cacheKey)) return;
        DesktopUi.async(() -> new ImageIcon(DesktopMedia.preview(api.baseUrl(), url, video, 8 * 1024 * 1024)), image -> {
            loadingPreviews.remove(cacheKey);
            if (image != null) {
                synchronized (mediaPreviews) { mediaPreviews.put(cacheKey, image); }
            }
            if (!closed) refreshMessageRowLayout(messageId);
        }, error -> {
            loadingPreviews.remove(cacheKey);
            failedPreviews.put(cacheKey, error.getMessage() == null ? "lỗi mạng hoặc định dạng ảnh" : error.getMessage());
            if (!closed) refreshMessageRowLayout(messageId);
        });
    }

    private Component locationCell(JsonNode message, String title, boolean own, boolean selected, boolean focus) {
        try {
            JsonNode coordinates = JSON.readTree(message.path("content").asText(""));
            double latitude = coordinates.path("lat").asDouble(Double.NaN);
            double longitude = coordinates.path("lng").asDouble(Double.NaN);
            if (!Double.isFinite(latitude) || !Double.isFinite(longitude) ||
                Math.abs(latitude) > 90 || Math.abs(longitude) > 180) throw new IllegalArgumentException();
            var card = panel(new BorderLayout(8, 4), new Color(0, 0, 0, 0));
            card.setOpaque(false);
            card.add(new JLabel(colorIcon("profile", 28)), BorderLayout.WEST);
            var details = panel(new GridLayout(0, 1, 0, 3), new Color(0, 0, 0, 0));
            details.setOpaque(false);
            details.add(styledLabel(coordinates.path("address").asText("Vị trí đã chia sẻ"), 13, TEXT, true));
            details.add(styledLabel(String.format(java.util.Locale.ROOT, "%.5f, %.5f", latitude, longitude), 11, MUTED, false));
            details.add(button("Xem vị trí", () -> openLocation(message)));
            card.add(details, BorderLayout.CENTER);
            return mediaBubble(title, "", card, own, selected, focus, false, messageList.getWidth());
        } catch (com.fasterxml.jackson.core.JsonProcessingException | IllegalArgumentException error) {
            return bubble(title, "Không thể đọc tọa độ của tin nhắn này.", own, selected, focus, messageList.getWidth());
        }
    }

    private String messageMediaUrl(JsonNode message) {
        String raw = mediaField(message.path("imgUrl"));
        if (raw.isBlank()) raw = message.path("fileUrl").asText("");
        if (raw.isBlank()) raw = mediaField(message.path("image"));
        if (raw.isBlank()) raw = mediaField(message.path("file"));
        if (raw.isBlank()) return "";
        if (DesktopMedia.isInlineImageUrl(raw)) return raw;
        try { return DesktopMedia.resolve(api.baseUrl(), raw).toString(); }
        catch (java.io.IOException error) { return raw; }
    }

    private static String mediaField(JsonNode value) {
        return value.isTextual() ? value.asText() : value.path("url").asText(value.path("secure_url").asText(""));
    }

    private static ImageIcon scaleIcon(ImageIcon source, int maxWidth, int maxHeight) {
        Image image = source.getImage();
        double scale = Math.min(1d, Math.min((double) maxWidth / image.getWidth(null), (double) maxHeight / image.getHeight(null)));
        int width = Math.max(1, (int) Math.round(image.getWidth(null) * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight(null) * scale));
        return new ImageIcon(image.getScaledInstance(width, height, Image.SCALE_SMOOTH));
    }

    private static String time(JsonNode message) {
        try { return DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(message.path("createdAt").asText())); }
        catch (java.time.DateTimeException ignored) { return ""; }
    }

    private static void styleInput(javax.swing.text.JTextComponent field) {
        field.setBackground(PANEL);
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(roundedBorder(BORDER, 18, new Insets(1, 1, 1, 1)),
            new EmptyBorder(7, 10, 7, 10)));
    }

    private static javax.swing.border.Border roundedBorder(Color color, int radius, Insets padding) {
        return new javax.swing.border.AbstractBorder() {
            @Override public void paintBorder(Component component, Graphics graphics, int x, int y, int width, int height) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color);
                g.drawRoundRect(x, y, width - 1, height - 1, radius, radius);
                g.dispose();
            }

            @Override public Insets getBorderInsets(Component component) {
                return new Insets(padding.top, padding.left, padding.bottom, padding.right);
            }

            @Override public Insets getBorderInsets(Component component, Insets insets) {
                insets.set(padding.top, padding.left, padding.bottom, padding.right);
                return insets;
            }
        };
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
        Color fill = selected ? new Color(43, 34, 30) : BACKGROUND;
        var panel = new JPanel(new BorderLayout(0, 4)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(fill);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                g.setColor(focus ? ACCENT : BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(8, 11, 8, 11));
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

    private static JPanel conversationCell(String title, String subtitle, boolean selected, boolean focus, int width, int unread) {
        Color fill = selected ? new Color(43, 34, 30) : BACKGROUND;
        var card = new JPanel(new BorderLayout(0, 4)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D drawing = (Graphics2D) graphics.create();
                drawing.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                drawing.setColor(fill);
                drawing.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                drawing.setColor(focus ? ACCENT : BORDER);
                drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                drawing.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(7, 10, 7, 10));
        int textWidth = Math.max(70, width - 22);
        Font nameFont = new Font("SansSerif", Font.BOLD, 13);
        Font previewFont = new Font("SansSerif", unread > 0 ? Font.BOLD : Font.PLAIN, 12);
        Icon badge = unread > 0 ? unreadBadge(unread) : null;
        int nameWidth = badge == null ? textWidth : textWidth - badge.getIconWidth() - 7;
        var name = label(ellipsize(title, nameFont, nameWidth));
        name.setFont(nameFont);
        name.setToolTipText(title);
        var preview = label(ellipsize(subtitle, previewFont, textWidth));
        preview.setFont(previewFont);
        preview.setForeground(unread > 0 ? TEXT : MUTED);
        preview.setToolTipText(subtitle);
        if (badge == null) card.add(name, BorderLayout.NORTH);
        else {
            var titleRow = new JPanel(new BorderLayout(7, 0));
            titleRow.setOpaque(false);
            titleRow.add(name, BorderLayout.CENTER);
            var unreadLabel = new JLabel(badge);
            unreadLabel.getAccessibleContext().setAccessibleName(unreadDescription(unread));
            titleRow.add(unreadLabel, BorderLayout.EAST);
            card.add(titleRow, BorderLayout.NORTH);
        }
        card.add(preview, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(width, 64));
        return card;
    }

    private static String ellipsize(String value, Font font, int maxWidth) {
        FontMetrics metrics = new JLabel().getFontMetrics(font);
        if (metrics.stringWidth(value) <= maxWidth) return value;
        int codePoints = value.codePointCount(0, value.length());
        while (codePoints > 0) {
            String shortened = value.substring(0, value.offsetByCodePoints(0, codePoints)) + "…";
            if (metrics.stringWidth(shortened) <= maxWidth) return shortened;
            codePoints--;
        }
        return "…";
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
                drawing.fillRoundRect(0, 0, getWidth(), getHeight(), 24, 24);
                if (focus) { drawing.setColor(ACCENT); drawing.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 24, 24); }
                drawing.dispose();
            }
        };
        bubble.setOpaque(false);
        bubble.setBorder(new EmptyBorder(7, 11, 8, 11));
        var heading = label(title);
        heading.setForeground(new Color(227, 213, 207));
        heading.setFont(heading.getFont().deriveFont(11f));
        var text = EmojiText.message(body);
        int max = Math.max(160, Math.min(500, viewWidth * 2 / 3));
        int min = Math.max(110, Math.min(max, heading.getPreferredSize().width + 22));
        int width = Math.min(max, Math.max(min, ChatEmoji.textWidth(body, text.getFontMetrics(text.getFont()), 20) + 26));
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
