package smartlogin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class SiteBookTest {
    static void seed(Path dir) throws java.io.IOException {
        String[][] defaults = {{"Athena", "https://athena.example:28001/portal-athena/"},
                {"Example 2", "https://second.example/"}, {"Example 3", "https://third.example/"}};
        byte[] json = new com.google.gson.Gson().toJson(defaults).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(dir.resolve("presets.dat"), com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(json));
    }
    @Test void httpAndHttpsWithUnambiguousOrigin() {
        for (String invalid : new String[]{"", "ftp://example.test/", "file:///sample", "https://invalid@example.test",
                "http://invalid@example.test", "http://example.test:0", "http://example.test:/", "http://",
                "https://:443", "https://demo:0", "https://example.test:99999"}) {
            assertThrows(IllegalArgumentException.class, () -> Site.address(invalid));
        }
        assertEquals("https://example.test/", Site.address("  https://EXAMPLE.test:443  "));
        assertEquals("http://example.test/", Site.address("HTTP://Example.test:80"));
        assertEquals("http://example.test:443/a", Site.address("http://Example.test:443/a"));
        assertEquals("https://example.test:80/", Site.address("https://Example.test:80"));
        assertTrue(Site.sameOrigin("http://example.test/", "http://EXAMPLE.test:80/login"));
        assertFalse(Site.sameOrigin("http://example.test/", "http://example.test:8080/login"));
        assertFalse(Site.sameOrigin("http://example.test/", "https://example.test/login"));
        assertFalse(Site.sameOrigin("https://example.test/", "http://example.test/login"));
        assertFalse(Site.sameOrigin("https://athena.example:28001/portal-athena/", "https://athena.example.evil.test:28001/path"));
        assertFalse(Site.sameOrigin("https://athena.example:28001/portal-athena/", "https://athena.example/path"));
        assertFalse(Site.sameOrigin("https://athena.example:28001/portal-athena/", "http://athena.example:28001/path"));
    }

    @Test @EnabledOnOs(OS.WINDOWS) void migrateAndKeepPasswordsSeparate(@TempDir Path dir) throws Exception {
        assertTrue(new SiteBook(dir).all().isEmpty());
        seed(dir);
        AccountStore legacy = new AccountStore(dir);
        legacy.save(new AccountStore.Account("olduser", "old pwd".toCharArray()));
        SiteBook book = new SiteBook(dir);
        assertEquals(3, book.all().size());
        Site first = book.all().get(0), second = book.all().get(1);
        assertTrue(first.autoLogin(false));
        assertFalse(second.autoLogin(false));
        assertFalse(book.all().get(2).autoLogin(false));
        assertTrue(legacy.exists());
        book.save(first.mute(false));
        assertFalse(legacy.exists());
        byte[] secret = AccountStore.seal(new AccountStore.Account("newuser", "new pwd".toCharArray()));
        Site change = new Site(second.id, "other", second.primary, "https://spare.example", false, true, secret);
        book.save(change);
        assertFalse(change.autoLogin(true));
        SiteBook loaded = new SiteBook(dir);
        try (AccountStore.Account a = AccountStore.open(loaded.all().get(0).credentials);
             AccountStore.Account b = AccountStore.open(loaded.all().get(1).credentials)) {
            assertEquals("olduser", a.username());
            assertArrayEquals("old pwd".toCharArray(), a.password());
            assertEquals("newuser", b.username());
        }
        Site optIn = new Site(change.id, change.name, change.primary, change.backup, true, true, secret);
        loaded.save(optIn);
        assertTrue(new SiteBook(dir).all().get(1).autoLogin(true));
        loaded.remove(first);
        assertEquals(2, new SiteBook(dir).all().size());
        assertFalse(Files.exists(dir.resolve("athena.dat")));
    }
}
