package smartlogin;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import javax.swing.JOptionPane;
import static java.nio.file.StandardCopyOption.*;

/** Use the current version as a separate Java process so Windows can release the running JAR. */
public final class UpdateInstaller {
    static Path runningJar() throws IOException {
        try {
            Path file = Paths.get(SmartLogin.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (!Files.isRegularFile(file) || !file.toString().endsWith(".jar") || Files.isSymbolicLink(file))
                throw new IOException("Not running from a JAR");
            return file.toAbsolutePath();
        } catch (URISyntaxException e) { throw new IOException(e); }
    }

    static Path directory() {
        return Paths.get(System.getenv("LOCALAPPDATA"), "SmartLogin", "updates");
    }

    private static String java() {
        return Paths.get(System.getProperty("java.home"), "bin", "javaw.exe").toString();
    }

    static void prepare(Releases.Release next) throws IOException {
        Path target = runningJar();
        if (Releases.number(next.version) <= Releases.number(Releases.CURRENT)
                || !Files.isWritable(target) || !Files.isWritable(target.getParent()))
            throw new IOException("Update not allowed");
        Path dir = Files.createDirectories(directory());
        Path download = Files.createTempFile(dir, "download-", ".tmp");
        try {
            try (java.io.OutputStream out = Files.newOutputStream(download)) {
                Releases.download(next, out);
            }
            Releases.verify(download, next);
            Files.move(download, dir.resolve("next.jar"), REPLACE_EXISTING);
            Files.copy(target, dir.resolve("worker.jar"), REPLACE_EXISTING);
        } finally { Files.deleteIfExists(download); }
    }

    static void start(Releases.Release next) throws IOException {
        new ProcessBuilder(java(), "-cp", directory().resolve("worker.jar").toString(),
                UpdateInstaller.class.getName(), runningJar().toString(), next.version, next.sha256,
                Long.toString(next.size)).start();
    }

    private static void replace(Path source, Path target, String expected) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), ".smartlogin-", ".tmp");
        try {
            Files.copy(source, temp, REPLACE_EXISTING);
            if (!Releases.digest(temp).equals(expected)) throw new IOException("Copy failed verification");
            for (int i = 0; ; i++) {
                try {
                    Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
                    return;
                } catch (AccessDeniedException busy) {
                    if (i == 39) throw busy;
                    try { Thread.sleep(250); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
                }
            }
        } finally { Files.deleteIfExists(temp); }
    }

    interface Launcher { void launch(Path target) throws IOException; }

    static void install(Path target, Path worker, Path staged, Releases.Release next, Launcher restart)
            throws IOException {
        Releases.verify(staged, next);
        String original = Releases.digest(worker);
        if (!original.equals(Releases.digest(target))) throw new IOException("Original version changed");
        replace(staged, target, next.sha256);
        try {
            restart.launch(target);
        } catch (IOException failed) {
            replace(worker, target, original);
            restart.launch(target);
            throw failed;
        }
    }

    private static void restart(Path target) throws IOException {
        Process app = new ProcessBuilder(java(), "-jar", target.toString()).start();
        try {
            if (app.waitFor(4, TimeUnit.SECONDS)) throw new IOException("Application exited during startup");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static void waitForExit() throws Exception {
        try (FileChannel file = FileChannel.open(directory().getParent().resolve("running.lock"),
                StandardOpenOption.WRITE)) {
            for (int i = 0; i < 100; i++) {
                try (FileLock lock = file.tryLock()) { if (lock != null) return; }
                Thread.sleep(200);
            }
        }
        throw new IOException("Previous process still running");
    }

    public static void main(String[] args) {
        if (args.length != 4) return;
        try {
            Path target = Paths.get(args[0]);
            Path worker = directory().resolve("worker.jar");
            if (!Files.isSameFile(runningJar(), worker) || Files.isSymbolicLink(target)
                    || !target.toString().endsWith(".jar") || Files.isSameFile(target, worker)
                    || Releases.number(args[1]) <= Releases.number(Releases.CURRENT)) return;
            Releases.Release next = new Releases.Release(args[1], args[2], Long.parseLong(args[3]));
            waitForExit();
            install(target, worker, directory().resolve("next.jar"), next, UpdateInstaller::restart);
            Files.deleteIfExists(directory().resolve("next.jar"));
        } catch (Exception failure) {
            JOptionPane.showMessageDialog(null, "อัปเดตไม่สำเร็จ กรุณาเปิด SmartLogin อีกครั้ง",
                    "SmartLogin", JOptionPane.WARNING_MESSAGE);
        }
    }
}
