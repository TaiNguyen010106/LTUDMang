package vn.shrimple.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.swing.ImageIcon;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static vn.shrimple.desktop.DesktopUi.*;

final class FeedPanel extends JPanel {
    private static final String POSTS = "/api/posts";
    private final ShrimpleApi api;
    private final String ownId;
    private final JPanel cards = panel(new GridBagLayout(), BACKGROUND);
    private final JLabel status = label("");
    private final JLabel pageTitle = label("Bảng tin");
    private final JLabel pageSubtitle = label("Chia sẻ khoảnh khắc và cập nhật từ cộng đồng");
    private final JTextField search = new JTextField(17);
    private final JButton nextPage = button("Tải thêm", () -> load(true));
    private final JButton feedTab = button("Bảng tin", () -> showRoute(POSTS + "?limit=20"));
    private final JButton videoTab = button("Video", () -> showRoute(POSTS + "/videos?limit=12"));
    private final JButton savedTab = button("Đã lưu", () -> showRoute("/api/users/saved-posts"));
    private final JButton trendsTab = button("Xu hướng", this::trends);
    private final JScrollPane viewport;
    private final Map<String, ImageIcon> mediaPreviews = Collections.synchronizedMap(new LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ImageIcon> eldest) { return size() > 48; }
    });
    private final Set<String> loadingPreviews = ConcurrentHashMap.newKeySet();
    private final Map<String, String> failedPreviews = new ConcurrentHashMap<>();
    private final Map<String, List<PreviewWaiter>> previewWaiters = new ConcurrentHashMap<>();
    private final List<VideoCard> videoCards = new ArrayList<>();
    private String route = POSTS + "?limit=20";
    private String cursor = "";
    private int epoch;
    private int activeVideoIndex = -1;
    private int videoPageHeight = 620;
    private int restoreVideoIndex = -1;
    private boolean loadingMore;
    private boolean advanceAfterLoad;
    private boolean closed;

    FeedPanel(ShrimpleApi api, JsonNode user) {
        super(new BorderLayout(0, 10));
        this.api = api;
        ownId = id(user);
        setBackground(BACKGROUND);
        setBorder(new EmptyBorder(13, 14, 12, 14));
        var titleBlock = panel(new GridLayout(0, 1, 0, 4), BACKGROUND);
        pageTitle.setFont(pageTitle.getFont().deriveFont(Font.BOLD, 22f));
        pageSubtitle.setForeground(MUTED);
        titleBlock.add(pageTitle);
        titleBlock.add(pageSubtitle);
        var tabs = panel(new FlowLayout(FlowLayout.LEFT, 6, 0), PANEL);
        tabs.add(feedTab);
        tabs.add(videoTab);
        tabs.add(savedTab);
        tabs.add(trendsTab);
        var tools = panel(new BorderLayout(12, 0), PANEL);
        tools.setBorder(new EmptyBorder(9, 10, 9, 10));
        tools.add(tabs, BorderLayout.WEST);
        styleSearch(search);
        search.setPreferredSize(new Dimension(175, 36));
        var find = button("Tìm", () -> search(search.getText().strip()));
        styleToolButton(find, false);
        var publish = button("＋  Đăng bài", this::compose);
        styleToolButton(publish, true);
        var searchControls = panel(new FlowLayout(FlowLayout.RIGHT, 6, 0), PANEL);
        searchControls.add(search);
        searchControls.add(find);
        searchControls.add(publish);
        tools.add(searchControls, BorderLayout.EAST);
        search.addActionListener(event -> find.doClick());
        tools.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                int available = tools.getWidth() - tabs.getPreferredSize().width - 42;
                int fixed = find.getPreferredSize().width + publish.getPreferredSize().width + 24;
                int width = Math.max(80, Math.min(175, available - fixed));
                if (search.getPreferredSize().width != width) {
                    search.setPreferredSize(new Dimension(width, 36));
                    tools.revalidate();
                }
            }
        });
        var container = new FeedViewportContent(cards);
        viewport = scroll(container);
        viewport.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        viewport.setWheelScrollingEnabled(false);
        viewport.addMouseWheelListener(this::handleVideoWheel);
        viewport.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent event) {
                if (isVideoRoute() && !videoCards.isEmpty()) {
                    SwingUtilities.invokeLater(FeedPanel.this::resizeVideoCards);
                }
            }
        });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing()) {
                deactivateVideo();
            }
        });
        viewport.getVerticalScrollBar().addAdjustmentListener(event -> {
            if (!isVideoRoute() || event.getValueIsAdjusting() || videoCards.isEmpty()) return;
            int index = currentVideoIndex();
            int snappedValue = index * (videoPageHeight + 9);
            if (Math.abs(event.getValue() - snappedValue) > 4) {
                viewport.getVerticalScrollBar().setValue(snappedValue);
            }
            activateVideo(index);
        });
        bindVideoNavigation("UP", -1);
        bindVideoNavigation("DOWN", 1);
        bindVideoNavigation("PAGE_UP", -1);
        bindVideoNavigation("PAGE_DOWN", 1);
        var header = panel(new BorderLayout(0, 11), BACKGROUND);
        header.add(titleBlock, BorderLayout.NORTH);
        header.add(tools, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);
        add(viewport, BorderLayout.CENTER);
        var footer = panel(new BorderLayout(), BACKGROUND);
        footer.add(status, BorderLayout.CENTER);
        footer.add(nextPage, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
        nextPage.setVisible(false);
        updateActiveTab();
    }

    void shown() { load(false); }
    void close() {
        closed = true;
        deactivateVideo();
    }
    void showFeed() { showRoute(POSTS + "?limit=20"); }
    void showVideos() { showRoute(POSTS + "/videos?limit=12"); }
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
        restoreVideoIndex = -1;
        route = path;
        pageTitle.setText(isVideoRoute() ? "Video ngắn" : "Bảng tin");
        pageSubtitle.setText(isVideoRoute()
            ? "Lướt video bằng con lăn chuột hoặc phím ↑ / ↓"
            : "Chia sẻ khoảnh khắc và cập nhật từ cộng đồng");
        updateActiveTab();
        load(false);
    }

    private void updateActiveTab() {
        styleToolButton(feedTab, route.equals(POSTS + "?limit=20"));
        styleToolButton(videoTab, route.contains("/videos"));
        styleToolButton(savedTab, route.startsWith("/api/users/saved-posts"));
        styleToolButton(trendsTab, false);
    }

    private static void styleSearch(JTextField field) {
        field.setBackground(new Color(22, 24, 28));
        field.setForeground(TEXT);
        field.setCaretColor(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(7, 11, 7, 11)));
        field.setToolTipText("Tìm bài viết hoặc hashtag");
    }

    private static void styleToolButton(JButton button, boolean primary) {
        Color background = primary ? new Color(76, 39, 22) : new Color(22, 24, 28);
        Color foreground = primary ? ACCENT : TEXT;
        button.setForeground(foreground);
        button.setBackground(background);
        button.setFont(button.getFont().deriveFont(Font.BOLD, 12f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(primary ? new Color(112, 59, 34) : BORDER, 1, true),
            new EmptyBorder(7, 11, 7, 11)));
    }

    private static void stylePostAction(JButton button) {
        button.setFont(button.getFont().deriveFont(Font.BOLD, 11f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBackground(PANEL);
        button.setBorder(new EmptyBorder(7, 8, 7, 8));
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent event) {
                button.setForeground(ACCENT);
                button.setBackground(new Color(30, 25, 22));
            }
            @Override public void mouseExited(java.awt.event.MouseEvent event) {
                button.setForeground(TEXT);
                button.setBackground(PANEL);
            }
        });
    }

    private void load(boolean append) {
        if (closed) return;
        if (append && loadingMore) return;
        if (append && cursor.isBlank()) return;
        int current = ++epoch;
        int previousVideoCount = append && isVideoRoute() ? videoCards.size() : 0;
        String path = route;
        if (append && !cursor.isEmpty()) path += "&cursor=" + ShrimpleApi.encode(cursor);
        String requestPath = path;
        if (!append) {
            loadingMore = false;
            advanceAfterLoad = false;
            deactivateVideo();
            videoCards.clear();
            cards.removeAll();
            cards.revalidate();
            cards.repaint();
            cursor = "";
        } else {
            loadingMore = true;
        }
        nextPage.setVisible(false);
        status.setText("Đang tải…");
        async(() -> api.request("GET", requestPath, null), response -> {
            if (current != epoch) return;
            if (closed) return;
            if (append) loadingMore = false;
            JsonNode posts = response.isArray() ? response : response.path("posts");
            posts.forEach(post -> addCard(isVideoRoute() ? videoCard(post) : card(post)));
            cursor = response.path("nextCursor").asText("");
            status.setText(cards.getComponentCount() == 0 ? "Chưa có bài viết." : "");
            nextPage.setVisible(!cursor.isBlank());
            cards.revalidate();
            cards.repaint();
            if (!append) {
                int targetIndex = restoreVideoIndex < 0 ? 0 : restoreVideoIndex;
                restoreVideoIndex = -1;
                if (isVideoRoute() && !videoCards.isEmpty()) {
                    SwingUtilities.invokeLater(() -> scrollToVideo(Math.min(targetIndex, videoCards.size() - 1)));
                } else {
                    viewport.getVerticalScrollBar().setValue(0);
                }
            } else if (isVideoRoute() && advanceAfterLoad) {
                advanceAfterLoad = false;
                if (videoCards.size() > previousVideoCount) {
                    SwingUtilities.invokeLater(() -> scrollToVideo(previousVideoCount));
                }
            }
        }, error -> {
            if (closed || current != epoch) return;
            if (append) loadingMore = false;
            advanceAfterLoad = false;
            status.setText(error.getMessage());
            nextPage.setVisible(append && !cursor.isBlank());
        });
    }

    private void addCard(JPanel card) {
        var position = new GridBagConstraints();
        position.gridx = 0;
        position.gridy = cards.getComponentCount();
        position.weightx = 1;
        position.fill = GridBagConstraints.HORIZONTAL;
        position.anchor = GridBagConstraints.CENTER;
        position.insets = new Insets(0, 0, 9, 0);
        int maxWidth = isVideoRoute() ? 760 : 620;
        Dimension preferred = card.getPreferredSize();
        card.setPreferredSize(new Dimension(Math.min(maxWidth, preferred.width), preferred.height));
        card.setMinimumSize(new Dimension(0, card.getMinimumSize().height));
        card.setMaximumSize(new Dimension(maxWidth, Integer.MAX_VALUE));
        cards.add(card, position);
    }

    private boolean isVideoRoute() {
        return route.contains("/videos");
    }

    private void handleVideoWheel(java.awt.event.MouseWheelEvent event) {
        if (!isVideoRoute()) {
            int direction = event.getWheelRotation();
            if (direction != 0) {
                JScrollBar bar = viewport.getVerticalScrollBar();
                int increment = bar.getUnitIncrement(direction) * Math.max(1, event.getScrollAmount());
                bar.setValue(bar.getValue() + direction * increment);
                event.consume();
            }
            return;
        }
        if (videoCards.isEmpty()) return;
        event.consume();
        int direction = Integer.signum(event.getWheelRotation());
        if (direction == 0) return;
        if (direction < 0) advanceAfterLoad = false;
        int nextIndex = currentVideoIndex() + direction;
        if (nextIndex >= videoCards.size() && !cursor.isBlank()) {
            advanceAfterLoad = true;
            load(true);
            return;
        }
        scrollToVideo(nextIndex);
    }

    private void bindVideoNavigation(String key, int direction) {
        String action = "video-" + key.toLowerCase(java.util.Locale.ROOT);
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(key), action);
        getActionMap().put(action, new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if (isVideoRoute()) scrollToVideo(currentVideoIndex() + direction);
            }
        });
    }

    private int currentVideoIndex() {
        if (videoCards.isEmpty()) return 0;
        int pitch = Math.max(1, videoPageHeight + 9);
        return Math.max(0, Math.min(videoCards.size() - 1,
            Math.round(viewport.getVerticalScrollBar().getValue() / (float) pitch)));
    }

    private void scrollToVideo(int index) {
        if (videoCards.isEmpty()) return;
        int selected = Math.max(0, Math.min(videoCards.size() - 1, index));
        viewport.getVerticalScrollBar().setValue(selected * (videoPageHeight + 9));
        activateVideo(selected);
    }

    private void activateVideo(int index) {
        if (index < 0 || index >= videoCards.size() || index == activeVideoIndex) return;
        deactivateVideo();
        VideoCard selected = videoCards.get(index);
        activeVideoIndex = index;
        if (selected.url.isBlank()) {
            selected.poster.setText("Bài đăng không có liên kết video.");
            return;
        }
        selected.player = new InlineVideoPlayer(selected.url, () -> {
            if (activeVideoIndex == index && selected.player != null) {
                ((CardLayout) selected.videoHost.getLayout()).show(selected.videoHost, "player");
            }
        }, message -> {
            if (selected.player != null) selected.player.close();
            selected.player = null;
            selected.videoHost.removeAll();
            var failure = panel(new BorderLayout(0, 12), Color.BLACK);
            var text = label(message);
            text.setHorizontalAlignment(SwingConstants.CENTER);
            failure.add(text, BorderLayout.CENTER);
            var fallback = button("Mở bằng trình phát ngoài", () -> openMedia(selected.url));
            failure.add(fallback, BorderLayout.SOUTH);
            selected.videoHost.add(failure, "error");
            ((CardLayout) selected.videoHost.getLayout()).show(selected.videoHost, "error");
            selected.videoHost.revalidate();
            selected.videoHost.repaint();
            status.setText(message);
        });
        selected.player.setPreferredSize(new Dimension(selected.playerWidth, selected.playerHeight));
        selected.player.addMouseWheelListener(this::handleVideoWheel);
        selected.videoHost.add(selected.player, "player");
        ((CardLayout) selected.videoHost.getLayout()).show(selected.videoHost, "poster");
        selected.videoHost.revalidate();
        selected.videoHost.repaint();
        selected.player.setMuted(selected.muted);
        selected.player.setPlaying(selected.playing);
    }

    private void deactivateVideo() {
        if (activeVideoIndex < 0 || activeVideoIndex >= videoCards.size()) {
            activeVideoIndex = -1;
            return;
        }
        VideoCard previous = videoCards.get(activeVideoIndex);
        if (previous.player != null) {
            previous.player.close();
            previous.player = null;
        }
        previous.videoHost.removeAll();
        previous.videoHost.add(previous.poster, "poster");
        ((CardLayout) previous.videoHost.getLayout()).show(previous.videoHost, "poster");
        previous.videoHost.revalidate();
        previous.videoHost.repaint();
        activeVideoIndex = -1;
    }

    private JPanel videoCard(JsonNode post) {
        String rawUrl = post.path("video").asText("");
        String url = rawUrl.isBlank() ? "" : resolveMedia(rawUrl);
        int availableHeight = Math.max(360, viewport.getViewport().getExtentSize().height - 12);
        videoPageHeight = availableHeight;
        Dimension playerSize = videoSize(viewport.getViewport().getExtentSize(), availableHeight);
        int playerWidth = playerSize.width;
        int playerHeight = playerSize.height;

        var page = panel(new BorderLayout(12, 8), PANEL);
        page.setBorder(new EmptyBorder(15, 18, 12, 18));
        page.setPreferredSize(new Dimension(Math.max(0, Math.min(760,
            viewport.getViewport().getExtentSize().width - 18)), availableHeight));
        page.setMinimumSize(new Dimension(0, availableHeight));
        page.setMaximumSize(new Dimension(760, Integer.MAX_VALUE));
        page.addMouseWheelListener(this::handleVideoWheel);

        String authorName = name(post.path("author"));
        String username = post.path("author").path("username").asText("");
        var heading = panel(new BorderLayout(10, 0), PANEL);
        heading.add(avatar(authorName, 42), BorderLayout.WEST);
        var details = panel(new GridLayout(0, 1, 0, 3), PANEL);
        var nameLabel = label(authorName);
        nameLabel.setFont(nameLabel.getFont().deriveFont(Font.BOLD, 14f));
        details.add(nameLabel);
        var userLabel = label((username.isBlank() ? "" : "@" + username + "  ·  ") + postTime(post));
        userLabel.setForeground(MUTED);
        userLabel.setFont(userLabel.getFont().deriveFont(11f));
        details.add(userLabel);
        heading.add(details, BorderLayout.CENTER);
        page.add(heading, BorderLayout.NORTH);

        var poster = label(rawUrl.isBlank() ? "Bài đăng không có liên kết video."
            : url.isBlank() ? "Liên kết video không hợp lệ." : "Đang tải video…");
        poster.setHorizontalAlignment(SwingConstants.CENTER);
        poster.setPreferredSize(new Dimension(playerWidth, playerHeight));
        poster.setBackground(Color.BLACK);
        poster.setOpaque(true);
        var videoHost = panel(new CardLayout(), Color.BLACK);
        videoHost.setPreferredSize(new Dimension(playerWidth, playerHeight));
        videoHost.add(poster, "poster");
        if (!url.isBlank()) loadPreview(url, poster, true, playerWidth, playerHeight);
        poster.addMouseWheelListener(this::handleVideoWheel);
        poster.setToolTipText("Dùng con lăn chuột hoặc phím ↑ / ↓ để lướt video");

        String postId = id(post);
        boolean liked = ChatPanel.asList(post.path("likes")).stream().anyMatch(item -> ownId.equals(id(item)));
        var actions = panel(new GridLayout(0, 1, 0, 13), PANEL);
        actions.add(videoAction(liked ? "♥" : "♡", Integer.toString(post.path("likes").size()), liked ? "Bỏ thích" : "Thích",
            () -> change("PUT", POSTS + "/like/" + postId, null)));
        actions.add(videoAction("◉", Integer.toString(post.path("comments").size()), "Bình luận", () -> comments(post)));
        actions.add(videoAction("▣", "", "Lưu bài", () -> change("POST", "/api/users/toggle-save",
            ShrimpleApi.object().put("postId", postId))));
        actions.add(videoAction("↻", Integer.toString(post.path("reposts").size()), "Đăng lại",
            () -> change("PUT", POSTS + "/" + postId + "/repost", null)));
        JButton playback = button("Ⅱ", () -> {
            VideoCard item = findVideoCard(postId);
            if (item == null) return;
            item.playing = !item.playing;
            if (item.player != null) item.player.setPlaying(item.playing);
            playbackLabel(item);
        });
        playback.setToolTipText("Tạm dừng / tiếp tục");
        styleVideoButton(playback, 22f);
        VideoCard video = new VideoCard(post, url, videoHost, poster, page, playerWidth, playerHeight);
        video.playButton = playback;
        actions.add(playback);
        JButton mute = button("Tắt tiếng", () -> {
            video.muted = !video.muted;
            if (video.player != null) video.player.setMuted(video.muted);
            if (video.muteButton != null) {
                video.muteButton.setText(video.muted ? "Tắt tiếng" : "Bật tiếng");
                video.muteButton.setToolTipText(video.muted ? "Âm thanh đang tắt" : "Âm thanh đang bật");
            }
        });
        mute.setToolTipText("Âm thanh đang tắt");
        styleVideoButton(mute, 11f);
        video.muteButton = mute;
        actions.add(mute);
        var actionsWrap = panel(new BorderLayout(), PANEL);
        actionsWrap.add(actions, BorderLayout.NORTH);

        // Keep the action rail beside the video. A weighted GridBag column here
        // used to consume the whole screen and push the controls to the far edge.
        var reel = panel(new BorderLayout(12, 0), PANEL);
        reel.add(videoHost, BorderLayout.CENTER);
        reel.add(actionsWrap, BorderLayout.EAST);
        var center = panel(new GridBagLayout(), PANEL);
        var placement = new GridBagConstraints();
        placement.gridx = 0;
        placement.gridy = 0;
        placement.weightx = 1;
        placement.weighty = 1;
        placement.anchor = GridBagConstraints.CENTER;
        placement.fill = GridBagConstraints.NONE;
        center.add(reel, placement);
        page.add(center, BorderLayout.CENTER);

        var caption = new JTextArea(post.path("content").asText(""));
        caption.setRows(2);
        caption.setColumns(55);
        caption.setLineWrap(true);
        caption.setWrapStyleWord(true);
        caption.setEditable(false);
        caption.setOpaque(false);
        caption.setForeground(TEXT);
        caption.setFont(caption.getFont().deriveFont(13f));
        caption.setBorder(new EmptyBorder(3, 52, 4, 8));
        caption.setMaximumSize(new Dimension(700, 48));
        page.add(caption, BorderLayout.SOUTH);
        if (url.isBlank() && !rawUrl.isBlank()) status.setText("Không thể mở liên kết video này.");

        videoCards.add(video);
        return page;
    }

    private VideoCard findVideoCard(String postId) {
        return videoCards.stream().filter(item -> postId.equals(id(item.post))).findFirst().orElse(null);
    }

    private static Dimension videoSize(Dimension viewportSize, int pageHeight) {
        int availableHeight = Math.max(200, pageHeight - 160);
        int availableWidth = Math.max(120, viewportSize.width - 150);
        int width = Math.min(500, Math.min(availableWidth, (int) Math.round(availableHeight * 9d / 16d)));
        width = Math.max(Math.min(120, availableWidth), width);
        return new Dimension(width, (int) Math.round(width * 16d / 9d));
    }

    private void resizeVideoCards() {
        if (!isVideoRoute() || videoCards.isEmpty()) return;
        int currentIndex = activeVideoIndex >= 0 ? activeVideoIndex : currentVideoIndex();
        Dimension viewportSize = viewport.getViewport().getExtentSize();
        int pageHeight = Math.max(360, viewportSize.height - 12);
        videoPageHeight = pageHeight;
        for (VideoCard card : videoCards) {
            Dimension playerSize = videoSize(viewportSize, pageHeight);
            card.page.setPreferredSize(new Dimension(Math.max(0, Math.min(760, viewportSize.width - 18)), pageHeight));
            card.page.setMinimumSize(new Dimension(0, pageHeight));
            card.videoHost.setPreferredSize(playerSize);
            card.poster.setPreferredSize(playerSize);
            card.playerWidth = playerSize.width;
            card.playerHeight = playerSize.height;
            if (card.player != null) card.player.setPreferredSize(playerSize);
        }
        cards.revalidate();
        cards.repaint();
        if (currentIndex >= 0) viewport.getVerticalScrollBar().setValue(currentIndex * (pageHeight + 9));
    }

    private void playbackLabel(VideoCard video) {
        if (video.playButton != null) video.playButton.setText(video.playing ? "Ⅱ" : "▶");
        if (video.playButton != null) video.playButton.setToolTipText(video.playing ? "Tạm dừng video" : "Tiếp tục video");
    }

    private JPanel videoAction(String symbol, String count, String tooltip, Runnable action) {
        var item = panel(new BorderLayout(0, 3), PANEL);
        JButton control = button(symbol, action);
        control.setToolTipText(tooltip);
        styleVideoButton(control, 21f);
        item.add(control, BorderLayout.CENTER);
        if (!count.isBlank()) {
            var details = panel(new GridLayout(0, 1, 0, 1), PANEL);
            var countLabel = label(count);
            countLabel.setHorizontalAlignment(SwingConstants.CENTER);
            countLabel.setFont(countLabel.getFont().deriveFont(Font.BOLD, 11f));
            var caption = label(tooltip);
            caption.setHorizontalAlignment(SwingConstants.CENTER);
            caption.setFont(caption.getFont().deriveFont(10f));
            details.add(countLabel);
            details.add(caption);
            item.add(details, BorderLayout.SOUTH);
        } else {
            var value = label(tooltip);
            value.setHorizontalAlignment(SwingConstants.CENTER);
            value.setFont(value.getFont().deriveFont(10f));
            item.add(value, BorderLayout.SOUTH);
        }
        return item;
    }

    private static void styleVideoButton(JButton button, float size) {
        button.setFont(button.getFont().deriveFont(Font.BOLD, size));
        button.setForeground(TEXT);
        button.setBackground(new Color(25, 27, 31));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(7, 9, 7, 9)));
        button.setPreferredSize(new Dimension(76, 46));
    }

    private static final class VideoCard {
        private final JsonNode post;
        private final String url;
        private final JPanel videoHost;
        private final JLabel poster;
        private final JPanel page;
        private int playerWidth;
        private int playerHeight;
        private InlineVideoPlayer player;
        private JButton playButton;
        private JButton muteButton;
        private boolean playing = true;
        private boolean muted = true;

        private VideoCard(JsonNode post, String url, JPanel videoHost, JLabel poster, JPanel page, int playerWidth, int playerHeight) {
            this.post = post;
            this.url = url;
            this.videoHost = videoHost;
            this.poster = poster;
            this.page = page;
            this.playerWidth = playerWidth;
            this.playerHeight = playerHeight;
        }
    }

    private static final class FeedViewportContent extends JPanel implements Scrollable {
        private FeedViewportContent(JComponent content) {
            super(new BorderLayout());
            setBackground(BACKGROUND);
            add(content, BorderLayout.NORTH);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(18, visibleRect.height - 18);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private record PreviewWaiter(JLabel target, boolean video, int maxWidth, int maxHeight) { }

    private JPanel card(JsonNode post) {
        var card = new JPanel(new BorderLayout(0, 10)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(PANEL);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                g.setColor(BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(14, 15, 11, 15));
        String authorName = name(post.path("author"));
        var authorRow = panel(new BorderLayout(10, 0), PANEL);
        authorRow.add(avatar(authorName, 42), BorderLayout.WEST);
        var author = panel(new GridLayout(0, 1, 0, 3), PANEL);
        var authorNameLabel = label(authorName);
        authorNameLabel.setFont(authorNameLabel.getFont().deriveFont(Font.BOLD, 14f));
        String username = post.path("author").path("username").asText("");
        var metadata = label((username.isBlank() ? "" : "@" + username + "  ·  ") + postTime(post));
        metadata.setForeground(MUTED);
        metadata.setFont(metadata.getFont().deriveFont(11f));
        author.add(authorNameLabel);
        author.add(metadata);
        authorRow.add(author, BorderLayout.CENTER);
        if (ownId.equals(id(post.path("author")))) {
            var more = new JButton("⋯");
            more.setToolTipText("Tùy chọn bài viết");
            stylePostAction(more);
            more.setFont(more.getFont().deriveFont(Font.BOLD, 20f));
            more.addActionListener(event -> showPostMenu(more, post));
            authorRow.add(more, BorderLayout.EAST);
        }
        card.add(authorRow, BorderLayout.NORTH);
        var center = panel(new BorderLayout(0, 7), PANEL);
        var text = new JTextArea(post.path("content").asText(""));
        text.setOpaque(false);
        text.setForeground(TEXT);
        text.setEditable(false);
        text.setWrapStyleWord(true);
        text.setLineWrap(true);
        text.setColumns(44);
        text.setFont(text.getFont().deriveFont(14f));
        text.setBorder(new EmptyBorder(3, 0, 2, 0));
        center.add(text, BorderLayout.CENTER);
        var attachments = panel(new BorderLayout(0, 7), PANEL);
        JComponent mediaGrid = postMedia(post);
        if (mediaGrid != null) attachments.add(mediaGrid, BorderLayout.NORTH);
        var hashtags = panel(new FlowLayout(FlowLayout.LEFT, 4, 1), PANEL);
        for (JsonNode tag : post.path("hashtags")) {
            String hashtag = "#" + tag.asText();
            hashtags.add(button(hashtag, () -> search(hashtag)));
        }
        if (hashtags.getComponentCount() > 0) attachments.add(hashtags, BorderLayout.SOUTH);
        if (mediaGrid != null || hashtags.getComponentCount() > 0) center.add(attachments, BorderLayout.SOUTH);
        card.add(center, BorderLayout.CENTER);
        String postId = id(post);
        boolean liked = ChatPanel.asList(post.path("likes")).stream().anyMatch(item -> ownId.equals(id(item)));
        var controls = ChatPanel.row(
            button((liked ? "♥ Đã thích" : "♡ Thích") + " · " + post.path("likes").size(),
                () -> change("PUT", POSTS + "/like/" + postId, null)),
            button("Bình luận · " + post.path("comments").size(), () -> comments(post)),
            button("Lưu / Bỏ lưu", () -> change("POST", "/api/users/toggle-save",
                ShrimpleApi.object().put("postId", postId))),
            button("↻ Đăng lại · " + post.path("reposts").size(), () -> change("PUT", POSTS + "/" + postId + "/repost", null)));
        controls.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER), new EmptyBorder(7, 0, 0, 0)));
        for (Component component : controls.getComponents()) if (component instanceof JButton action) stylePostAction(action);
        card.add(controls, BorderLayout.SOUTH);
        return card;
    }

    private String postTime(JsonNode post) {
        try {
            Instant createdAt = Instant.parse(post.path("createdAt").asText());
            long seconds = Math.max(0, java.time.Duration.between(createdAt, Instant.now()).toSeconds());
            if (seconds < 60) return "vừa xong";
            if (seconds < 3600) return (seconds / 60) + " phút trước";
            if (seconds < 86_400) return (seconds / 3600) + " giờ trước";
            return DateTimeFormatter.ofPattern("d MMM · HH:mm").withZone(ZoneId.systemDefault()).format(createdAt);
        } catch (java.time.DateTimeException error) {
            return "";
        }
    }

    private void showPostMenu(JButton anchor, JsonNode post) {
        String postId = id(post);
        var menu = new JPopupMenu();
        menu.setBackground(PANEL);
        menu.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER),
            new EmptyBorder(4, 4, 4, 4)));
        if (!post.path("isEdited").asBoolean()) addPostMenuItem(menu, "Chỉnh sửa bài viết", () -> {
            String value = JOptionPane.showInputDialog(this, "Nội dung mới", post.path("content").asText(""));
            if (value != null) change("PUT", POSTS + "/" + postId + "/edit", ShrimpleApi.object().put("content", value));
        });
        addPostMenuItem(menu, "Chỉnh sửa quyền riêng tư", () -> {
            String value = privacy(post.path("privacy").asText("public"));
            if (value != null) change("PUT", POSTS + "/" + postId + "/privacy", ShrimpleApi.object().put("privacy", value));
        });
        addPostMenuItem(menu, "Xóa bài viết", () -> {
            if (DesktopUi.confirm(this, "Xóa bài viết này?")) change("DELETE", POSTS + "/" + postId, null);
        });
        menu.show(anchor, 0, anchor.getHeight());
    }

    private static void addPostMenuItem(JPopupMenu menu, String text, Runnable action) {
        var item = new JMenuItem(text);
        item.setForeground(TEXT);
        item.setBackground(PANEL);
        item.setBorder(new EmptyBorder(8, 12, 8, 12));
        item.addActionListener(event -> action.run());
        menu.add(item);
    }

    private JComponent postMedia(JsonNode post) {
        var items = new java.util.ArrayList<PostMedia>();
        String video = post.path("video").asText("");
        if (!video.isBlank()) items.add(new PostMedia(true, video));
        for (JsonNode image : post.path("images")) {
            String url = mediaUrl(image);
            if (!url.isBlank()) items.add(new PostMedia(false, url));
        }
        if (items.isEmpty()) {
            String image = post.path("image").asText("");
            if (!image.isBlank()) items.add(new PostMedia(false, image));
        }
        if (items.isEmpty()) return null;

        int visible = Math.min(items.size(), 4);
        int contentWidth = Math.max(280, Math.min(580, viewport.getViewport().getExtentSize().width - 80));
        int tileWidth = visible == 1 ? contentWidth : (contentWidth - 8) / 2;
        int tileHeight = visible == 1 ? Math.min(480, Math.max(220, tileWidth * 3 / 4))
            : visible == 2 ? 240 : 155;
        JPanel grid;
        if (visible == 3) {
            grid = panel(new GridBagLayout(), PANEL);
            for (int index = 0; index < visible; index++) {
                var placement = new GridBagConstraints();
                placement.gridx = index == 0 ? 0 : 1;
                placement.gridy = index == 0 ? 0 : index - 1;
                placement.gridheight = index == 0 ? 2 : 1;
                placement.weightx = 1;
                placement.weighty = 1;
                placement.fill = GridBagConstraints.BOTH;
                placement.insets = new Insets(4, 4, 4, 4);
                int itemHeight = index == 0 ? tileHeight * 2 + 8 : tileHeight;
                grid.add(mediaTile(items.get(index), tileWidth, itemHeight), placement);
            }
        } else {
            grid = panel(new GridLayout(visible == 1 ? 1 : (visible + 1) / 2, Math.min(2, visible), 8, 8), PANEL);
            for (PostMedia item : items.subList(0, visible)) grid.add(mediaTile(item, tileWidth, tileHeight));
        }
        if (items.size() <= visible) return grid;
        var wrapper = panel(new BorderLayout(0, 5), PANEL);
        wrapper.add(grid, BorderLayout.CENTER);
        if (items.size() > visible) {
            JLabel remaining = label("+" + (items.size() - visible) + " tệp khác");
            remaining.setForeground(MUTED);
            wrapper.add(remaining, BorderLayout.SOUTH);
        }
        return wrapper;
    }

    private JPanel mediaTile(PostMedia item, int maxWidth, int maxHeight) {
        var tile = panel(new BorderLayout(0, 5), BACKGROUND);
        tile.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), new EmptyBorder(5, 5, 5, 5)));
        var preview = label(item.video() ? "Đang tải ảnh xem trước video…" : "Đang tải ảnh…");
        preview.setHorizontalAlignment(SwingConstants.CENTER);
        preview.setPreferredSize(new Dimension(maxWidth, maxHeight));
        preview.setToolTipText("Chọn để mở media");
        tile.add(preview, BorderLayout.CENTER);

        String resolved = resolveMedia(item.url());
        if (resolved.isBlank()) {
            preview.setText("Liên kết media không hợp lệ.");
        } else if (!failedPreviews.containsKey(resolved)) {
            loadPreview(resolved, preview, item.video(), maxWidth, maxHeight);
        } else {
            preview.setText(item.video() ? "Không có ảnh xem trước video." : "Không thể tải ảnh xem trước.");
        }
        preview.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        preview.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() == 1) openMedia(item.url());
            }
        });
        if (item.video()) {
            var play = button("▶  Phát video", () -> openMedia(item.url()));
            tile.add(play, BorderLayout.SOUTH);
        }
        return tile;
    }

    private void loadPreview(String url, JLabel target, boolean video) {
        loadPreview(url, target, video, video ? 440 : 340, 250);
    }

    private void loadPreview(String url, JLabel target, boolean video, int maxWidth, int maxHeight) {
        if (!Boolean.TRUE.equals(target.getClientProperty("preview-resize-listener"))) {
            target.putClientProperty("preview-resize-listener", true);
            target.addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent event) {
                    Object cached = target.getClientProperty("preview-source");
                    if (cached instanceof ImageIcon icon) setPreview(target, icon, video, maxWidth, maxHeight);
                }
            });
        }
        ImageIcon cached;
        synchronized (mediaPreviews) { cached = mediaPreviews.get(url); }
        if (cached != null) {
            setPreview(target, cached, video, maxWidth, maxHeight);
            return;
        }
        if (failedPreviews.containsKey(url)) {
            target.setText(video ? "Không có ảnh xem trước video." : "Không thể tải ảnh xem trước.");
            target.setToolTipText(failedPreviews.get(url));
            return;
        }
        List<PreviewWaiter> targets = previewWaiters.computeIfAbsent(url, ignored -> Collections.synchronizedList(new ArrayList<>()));
        targets.add(new PreviewWaiter(target, video, maxWidth, maxHeight));
        if (!loadingPreviews.add(url)) return;
        DesktopUi.async(() -> DesktopMedia.preview(api.baseUrl(), url, video, 8 * 1024 * 1024), image -> {
            loadingPreviews.remove(url);
            ImageIcon icon = new ImageIcon(image);
            synchronized (mediaPreviews) { mediaPreviews.put(url, icon); }
            List<PreviewWaiter> waiting = previewWaiters.remove(url);
            if (waiting != null) synchronized (waiting) {
                for (PreviewWaiter waiter : waiting) {
                    JLabel preview = waiter.target();
                    setPreview(preview, icon, waiter.video(), waiter.maxWidth(), waiter.maxHeight());
                    if (preview.getParent() != null) {
                        preview.getParent().revalidate();
                        preview.getParent().repaint();
                    }
                }
            }
        }, error -> {
            loadingPreviews.remove(url);
            failedPreviews.put(url, error.getMessage() == null ? "Không thể tải media." : error.getMessage());
            List<PreviewWaiter> waiting = previewWaiters.remove(url);
            if (waiting != null) synchronized (waiting) {
                for (PreviewWaiter waiter : waiting) {
                    JLabel preview = waiter.target();
                    preview.setText(waiter.video() ? "Không có ảnh xem trước video." : "Không thể tải ảnh xem trước.");
                    preview.setToolTipText(failedPreviews.get(url));
                    if (preview.getParent() != null) {
                        preview.getParent().revalidate();
                        preview.getParent().repaint();
                    }
                }
            }
        });
    }

    private static void setPreview(JLabel target, ImageIcon source, boolean video) {
        setPreview(target, source, video, video ? 440 : 340, 250);
    }

    private static void setPreview(JLabel target, ImageIcon source, boolean video, int maxWidth, int maxHeight) {
        target.putClientProperty("preview-source", source);
        Image image = source.getImage();
        int availableWidth = target.getWidth() > 0 ? Math.min(maxWidth, target.getWidth()) : maxWidth;
        int availableHeight = target.getHeight() > 0 ? Math.min(maxHeight, target.getHeight()) : maxHeight;
        double scale = Math.min(1d, Math.min((double) availableWidth / image.getWidth(null), (double) availableHeight / image.getHeight(null)));
        int width = Math.max(1, (int) Math.round(image.getWidth(null) * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight(null) * scale));
        target.setText(video ? "▶ Video" : "");
        target.setIcon(new ImageIcon(image.getScaledInstance(width, height, Image.SCALE_SMOOTH)));
        target.setHorizontalTextPosition(SwingConstants.CENTER);
        target.setVerticalTextPosition(SwingConstants.CENTER);
    }

    private String resolveMedia(String url) {
        try { return DesktopMedia.resolve(api.baseUrl(), url).toString(); }
        catch (java.io.IOException error) { return ""; }
    }

    private void openMedia(String url) {
        String resolved = resolveMedia(url);
        if (resolved.isBlank()) {
            DesktopUi.error(this, new IllegalArgumentException("Liên kết media không hợp lệ."));
            return;
        }
        openLink(this, resolved);
    }

    private static String mediaUrl(JsonNode media) {
        if (media.isTextual()) return media.asText();
        return media.path("url").asText(media.path("secure_url").asText(media.path("imgUrl").asText("")));
    }

    private record PostMedia(boolean video, String url) { }

    private void compose() {
        var input = new JTextArea(6, 35);
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        var privacy = new JComboBox<>(new String[]{"Công khai", "Bạn bè", "Chỉ mình tôi"});
        var attachmentLabel = new JLabel("Chưa đính kèm tệp");
        attachmentLabel.setForeground(TEXT);
        var chooser = new JFileChooser();
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Ảnh và video", "jpg", "jpeg", "png", "gif", "webp", "mp4", "mov", "webm"));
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
        int selectedVideo = isVideoRoute() ? currentVideoIndex() : -1;
        action(() -> api.request(method, path, body), result -> {
            restoreVideoIndex = selectedVideo;
            load(false);
        });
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
