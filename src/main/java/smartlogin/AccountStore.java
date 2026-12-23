package smartlogin;

import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/** Only the encrypted DPAPI blob is ever written to disk. */
final class AccountStore {
    static final class Account implements AutoCloseable {
        private final String username;
        private final char[] password;

        Account(String username, char[] password) {
            this.username = username.trim();
            this.password = password;
            if (this.username.isEmpty() || password.length == 0) {
                throw new IllegalArgumentException("Missing credentials");
            }
        }

        String username() { return username; }
        char[] password() { return password; }
        @Override public void close() { Arrays.fill(password, '\0'); }
        @Override public String toString() { return "Account[redacted]"; }
    }

    private final Path file;

    AccountStore(Path directory) {
        file = directory.resolve("athena.dat");
    }

    boolean exists() { return Files.isRegularFile(file); }
    void delete() throws IOException { Files.deleteIfExists(file); }

    static byte[] seal(Account account) {
        byte[] name = account.username().getBytes(StandardCharsets.UTF_8);
        ByteBuffer plain = ByteBuffer.allocate(4 + name.length + 2 * account.password().length);
        byte[] sealed;
        try {
            plain.putInt(name.length).put(name).asCharBuffer().put(account.password());
            sealed = Crypt32Util.cryptProtectData(plain.array());
        } finally {
            Arrays.fill(plain.array(), (byte) 0);
        }
        return sealed;
    }

    void save(Account account) throws IOException { write(file, seal(account)); }

    static void write(Path file, byte[] sealed) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "smartlogin-", ".tmp");
        try {
            Files.write(temp, sealed);
            // Windows may briefly hold the destination after a read. Keep the previous file intact.
            for (int attempt = 0; ; attempt++) {
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    break;
                } catch (AccessDeniedException busy) {
                    if (attempt == 5) throw busy;
                    try { Thread.sleep(25L << attempt); }
                    catch (InterruptedException cancelled) {
                        Thread.currentThread().interrupt();
                        throw new IOException(cancelled);
                    }
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    Account load() throws IOException { return open(Files.readAllBytes(file)); }

    static Account open(byte[] sealed) throws IOException {
        byte[] plain = Crypt32Util.cryptUnprotectData(sealed);
        try {
            ByteBuffer buffer = ByteBuffer.wrap(plain);
            int nameLength = buffer.getInt();
            int remaining = buffer.remaining() - nameLength;
            if (nameLength <= 0 || remaining < 2 || remaining % 2 != 0) {
                throw new IOException("Invalid account format");
            }
            String username = new String(plain, 4, nameLength, StandardCharsets.UTF_8);
            char[] password = new char[remaining / 2];
            buffer.position(4 + nameLength);
            buffer.asCharBuffer().get(password);
            return new Account(username, password);
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }
}
