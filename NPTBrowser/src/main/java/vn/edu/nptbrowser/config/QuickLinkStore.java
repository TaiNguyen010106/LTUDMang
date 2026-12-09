package vn.edu.nptbrowser.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

/** Persistent quick links and browsing history shown in NPT Browser. */
public final class QuickLinkStore {
    public record QuickLink(String title, String url, String glyph, String color) {
        public QuickLink {
            title = Objects.requireNonNull(title).trim();
            url = Objects.requireNonNull(url).trim();
            glyph = glyph == null || glyph.isBlank() ? "LINK" : glyph.trim();
            color = color == null || color.isBlank() ? "6F48FF" : color.replace("#", "").trim();
            if (title.isBlank()) throw new IllegalArgumentException("Tên lối tắt không được để trống.");
            if (url.isBlank()) throw new IllegalArgumentException("Địa chỉ lối tắt không được để trống.");
            if (!color.matches("[0-9a-fA-F]{6}")) color = "6F48FF";
        }
    }

    /** Persistent browsing and search history store saved in UTF-8 at config/history.properties. */
    public static final class HistoryStore {
        private static final int MAX_ENTRIES = 100;
        private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        public record HistoryEntry(String title, String url, String visitedAt) {
            public HistoryEntry {
                title = Objects.requireNonNull(title).trim();
                url = Objects.requireNonNull(url).trim();
                visitedAt = visitedAt == null || visitedAt.isBlank()
                        ? LocalDateTime.now().format(TIME_FMT)
                        : visitedAt.trim();
            }
        }

        private final Path path;
        private final List<HistoryEntry> entries = new ArrayList<>();

        private HistoryStore(Path path) {
            this.path = path.toAbsolutePath().normalize();
        }

        public static HistoryStore load(Path path) throws IOException {
            HistoryStore store = new HistoryStore(path);
            if (Files.exists(store.path)) {
                Properties props = new Properties();
                try (Reader reader = Files.newBufferedReader(store.path, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
                int count;
                try {
                    count = Integer.parseInt(props.getProperty("count", "0"));
                } catch (NumberFormatException ex) {
                    count = 0;
                }
                for (int i = 0; i < Math.min(Math.max(count, 0), MAX_ENTRIES); i++) {
                    String prefix = "item." + i + ".";
                    String title = props.getProperty(prefix + "title", "").trim();
                    String url = props.getProperty(prefix + "url", "").trim();
                    String time = props.getProperty(prefix + "time", "").trim();
                    if (url.isBlank()) continue;
                    store.entries.add(new HistoryEntry(title.isBlank() ? url : title, url, time));
                }
            }
            return store;
        }

        public synchronized List<HistoryEntry> list() {
            return List.copyOf(entries);
        }

        public synchronized void record(String title, String url) {
            if (url == null || url.isBlank() || url.startsWith("npt:") || url.equals("about:blank")) {
                return;
            }
            String cleanUrl = url.trim();
            String cleanTitle = (title == null || title.isBlank()) ? cleanUrl : title.trim();
            entries.removeIf(item -> item.url().equalsIgnoreCase(cleanUrl));
            entries.add(0, new HistoryEntry(cleanTitle, cleanUrl, LocalDateTime.now().format(TIME_FMT)));
            while (entries.size() > MAX_ENTRIES) {
                entries.remove(entries.size() - 1);
            }
            try {
                save();
            } catch (IOException ignored) {
            }
        }

        public synchronized void updateTitle(String url, String newTitle) {
            if (url == null || url.isBlank() || newTitle == null || newTitle.isBlank()) return;
            for (int i = 0; i < entries.size(); i++) {
                HistoryEntry item = entries.get(i);
                if (item.url().equalsIgnoreCase(url.trim())) {
                    entries.set(i, new HistoryEntry(newTitle.trim(), item.url(), item.visitedAt()));
                    try {
                        save();
                    } catch (IOException ignored) {
                    }
                    return;
                }
            }
        }

        public synchronized void clear() throws IOException {
            entries.clear();
            save();
        }

        private synchronized void save() throws IOException {
            Properties props = new Properties();
            props.setProperty("count", Integer.toString(entries.size()));
            for (int i = 0; i < entries.size(); i++) {
                HistoryEntry item = entries.get(i);
                String prefix = "item." + i + ".";
                props.setProperty(prefix + "title", item.title());
                props.setProperty(prefix + "url", item.url());
                props.setProperty(prefix + "time", item.visitedAt());
            }
            Path parent = path.getParent();
            if (parent != null) Files.createDirectories(parent);
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                props.store(writer, "NPT Browser - browsing history (UTF-8)");
            }
        }
    }

    private final Path path;
    private final List<QuickLink> links = new ArrayList<>();

    private QuickLinkStore(Path path) { this.path = path.toAbsolutePath().normalize(); }

    public static QuickLinkStore load(Path path, String homeUrl) throws IOException {
        QuickLinkStore store = new QuickLinkStore(path);
        boolean storeExists = Files.exists(store.path);
        if (storeExists) {
            Properties properties = new Properties();
            try (Reader reader = Files.newBufferedReader(store.path, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            int count;
            try { count = Integer.parseInt(properties.getProperty("count", "0")); }
            catch (NumberFormatException ex) { count = 0; }
            for (int i = 0; i < Math.min(Math.max(count, 0), 200); i++) {
                String prefix = "link." + i + ".";
                String title = properties.getProperty(prefix + "title", "").trim();
                String url = properties.getProperty(prefix + "url", "").trim();
                if (title.isBlank() || url.isBlank()) continue;
                store.links.add(new QuickLink(title, url,
                        properties.getProperty(prefix + "glyph", "LINK"),
                        properties.getProperty(prefix + "color", "6F48FF")));
            }
        }
        if (!storeExists) {
            store.links.addAll(defaults(homeUrl));
            store.save();
        }
        return store;
    }

    public static List<QuickLink> defaults(String homeUrl) {
        return List.of(
                new QuickLink("Shrimple", homeUrl, "SHRIMPLE", "7246FF"),
                new QuickLink("GitHub", "https://github.com", "GITHUB", "6883FF"),
                new QuickLink("Java Docs", "https://docs.oracle.com/en/java/", "JAVA", "FF7A4E"),
                new QuickLink("YouTube", "https://www.youtube.com", "YOUTUBE", "FF405F")
        );
    }

    public synchronized List<QuickLink> list() { return List.copyOf(links); }
    public Path path() { return path; }

    public synchronized void add(QuickLink link) throws IOException {
        Objects.requireNonNull(link);
        String candidateKey = canonicalUrlKey(link.url());
        boolean duplicate = links.stream()
                .anyMatch(existing -> canonicalUrlKey(existing.url()).equals(candidateKey));
        if (duplicate) throw new IllegalArgumentException("Trang web này đã có trong lối tắt.");
        links.add(link);
        try { save(); }
        catch (IOException ex) { links.remove(link); throw ex; }
    }

    public synchronized void remove(QuickLink link) throws IOException {
        int index = links.indexOf(link);
        if (index < 0) return;
        QuickLink removed = links.remove(index);
        try { save(); }
        catch (IOException ex) { links.add(Math.min(index, links.size()), removed); throw ex; }
    }

    /** Updates the default Shrimple shortcut URL when the user changes home.url in Settings. */
    public synchronized void syncHomeUrl(String newHomeUrl) throws IOException {
        if (newHomeUrl == null || newHomeUrl.isBlank()) return;
        boolean changed = false;
        for (int i = 0; i < links.size(); i++) {
            QuickLink current = links.get(i);
            if (current.title().equalsIgnoreCase("Shrimple") && !current.url().equals(newHomeUrl.trim())) {
                links.set(i, new QuickLink(current.title(), newHomeUrl.trim(), current.glyph(), current.color()));
                changed = true;
            }
        }
        if (changed) {
            save();
        }
    }

    private static String canonicalUrlKey(String rawUrl) {
        if (rawUrl == null) return "";
        String trimmed = rawUrl.trim();
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme() == null ? "http" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
                port = -1;
            }
            String path = uri.getRawPath();
            if (path == null || path.isEmpty() || path.equals("/")) {
                path = "";
            }
            String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
            String fragment = uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment();
            if (!host.isEmpty()) {
                return scheme + "://" + host + (port > 0 ? ":" + port : "") + path + query + fragment;
            }
        } catch (Exception ignored) {
            // Fall through to case-insensitive string comparison.
        }
        return trimmed.replaceAll("/+$", "").toLowerCase(Locale.ROOT);
    }

    private synchronized void save() throws IOException {
        Properties properties = new Properties();
        properties.setProperty("count", Integer.toString(links.size()));
        for (int i = 0; i < links.size(); i++) {
            QuickLink link = links.get(i);
            String prefix = "link." + i + ".";
            properties.setProperty(prefix + "title", link.title());
            properties.setProperty(prefix + "url", link.url());
            properties.setProperty(prefix + "glyph", link.glyph());
            properties.setProperty(prefix + "color", link.color());
        }
        Path parent = path.getParent();
        if (parent != null) Files.createDirectories(parent);
        try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            properties.store(writer, "NPT Browser - quick links (UTF-8)");
        }
    }
}
