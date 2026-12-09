package vn.edu.nptbrowser.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class QuickLinkStoreTest {
    @TempDir Path tempDir;

    @Test
    void seedsDefaultsWhenNoStoreExists() throws Exception {
        QuickLinkStore store = QuickLinkStore.load(tempDir.resolve("quick-links.properties"), "http://192.168.1.2/");
        assertEquals(4, store.list().size());
        assertEquals("Shrimple", store.list().get(0).title());
    }

    @Test
    void persistsUnicodeAndSpecialCharactersAcrossReload() throws Exception {
        Path path = tempDir.resolve("quick-links.properties");
        QuickLinkStore store = QuickLinkStore.load(path, "http://192.168.1.2/");
        QuickLinkStore.QuickLink link = new QuickLinkStore.QuickLink(
                "Tài liệu C++ & Java #1", "https://example.com/?q=C%2B%2B%26Java", "◈", "68AAFF");
        store.add(link);
        QuickLinkStore reloaded = QuickLinkStore.load(path, "http://192.168.1.2/");
        assertTrue(reloaded.list().contains(link));
    }

    @Test
    void rejectsDuplicateUrlIncludingTrailingSlashVariation() throws Exception {
        QuickLinkStore store = QuickLinkStore.load(tempDir.resolve("quick-links.properties"), "http://192.168.1.2/");
        QuickLinkStore.QuickLink link = store.list().get(0);
        assertThrows(IllegalArgumentException.class, () -> store.add(link));
        assertThrows(IllegalArgumentException.class,
                () -> store.add(new QuickLinkStore.QuickLink("Shrimple Copy", "http://192.168.1.2", "⬡", "7246FF")));
    }

    @Test
    void syncsShrimpleHomeUrlAndReadsRawUtf8Properties() throws Exception {
        Path path = tempDir.resolve("quick-links.properties");
        QuickLinkStore store = QuickLinkStore.load(path, "http://192.168.1.2/");
        store.syncHomeUrl("http://192.168.1.50/");
        QuickLinkStore reloaded = QuickLinkStore.load(path, "http://192.168.1.50/");
        assertEquals("http://192.168.1.50/", reloaded.list().get(0).url());

        Path rawUtf8 = tempDir.resolve("raw-utf8.properties");
        Files.writeString(rawUtf8,
                "count=1\nlink.0.title=Tiếng Việt UTF-8\nlink.0.url=https://example.com\nlink.0.glyph=◈\nlink.0.color=7246FF\n",
                StandardCharsets.UTF_8);
        QuickLinkStore rawLoaded = QuickLinkStore.load(rawUtf8, "http://192.168.1.2/");
        assertEquals("Tiếng Việt UTF-8", rawLoaded.list().get(0).title());
    }

    @Test
    void canPersistEmptyListAfterDeletingAllLinks() throws Exception {
        Path path = tempDir.resolve("quick-links.properties");
        QuickLinkStore store = QuickLinkStore.load(path, "http://192.168.1.2/");
        for (QuickLinkStore.QuickLink link : store.list()) store.remove(link);
        assertTrue(QuickLinkStore.load(path, "http://192.168.1.2/").list().isEmpty());
    }
}
