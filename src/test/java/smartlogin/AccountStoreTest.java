package smartlogin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

@EnabledOnOs(OS.WINDOWS)
class AccountStoreTest {
    @Test void encryptReplaceAndDelete(@TempDir Path directory) throws Exception {
        AccountStore store = new AccountStore(directory);
        assertFalse(store.exists());
        char[] sample = " ทดสอบ * จบ ".toCharArray();
        try (AccountStore.Account account = new AccountStore.Account(" demo-user ", sample)) {
            store.save(account);
        }
        assertArrayEquals(new char[sample.length], sample);
        byte[] sealed = Files.readAllBytes(directory.resolve("athena.dat"));
        assertFalse(new String(sealed, StandardCharsets.UTF_8).contains("demo-user"));
        assertFalse(new String(sealed, StandardCharsets.UTF_16BE).contains("ทดสอบ"));
        try (AccountStore.Account account = store.load()) {
            assertEquals("demo-user", account.username());
            assertArrayEquals(" ทดสอบ * จบ ".toCharArray(), account.password());
            store.save(new AccountStore.Account("new-user", "new-password".toCharArray()));
        }
        try (AccountStore.Account updated = store.load()) {
            assertEquals("new-user", updated.username());
            assertArrayEquals("new-password".toCharArray(), updated.password());
        }
        Files.write(directory.resolve("athena.dat"), new byte[32]);
        assertThrows(RuntimeException.class, store::load);
        store.delete();
        assertFalse(store.exists());
    }
}
