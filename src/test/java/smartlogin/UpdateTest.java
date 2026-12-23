package smartlogin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.net.URL;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import static org.junit.jupiter.api.Assertions.*;

class UpdateTest {
    private static final String VERSION = "2.10.1";

    @Test void onlyStableNewerVersionsFromThisRepository() throws Exception {
        String hash = String.join("", Collections.nCopies(64, "a"));
        String json = "{'draft':false,'prerelease':false,'tag_name':'v2.10.1','assets':["
                + "{'name':'SmartLogin.jar','size':30,'digest':'sha256:" + hash + "',"
                + "'browser_download_url':'https://github.com/kantapon-sam/SmartLogin/releases/download/v2.10.1/SmartLogin.jar'}]}";
        assertEquals(VERSION, Releases.parse(json, "2.9.9").version);
        assertNull(Releases.parse(json, VERSION));
        assertNull(Releases.parse(json, "3.0.0"));
        assertNull(Releases.parse(json.replace("false", "true"), "1.0.0"));
        for (String invalid : new String[]{json.replace(hash, "broken"), json.replace("github.com", "other.example"),
                json.replace("v2.10.1", "v../2"), json.replace("30,", "999999999,"),
                json.replace("digest", "other"), json.replace("SmartLogin.jar", "other.jar"), "{}"})
            assertThrows(IOException.class, () -> Releases.parse(invalid, "1.0.0"));
        assertTrue(Releases.assetHost(new URL("https://release-assets.githubusercontent.com/file")));
        assertFalse(Releases.assetHost(new URL("http://release-assets.githubusercontent.com/file")));
        assertFalse(Releases.assetHost(new URL("https://release-assets.githubusercontent.com.other.example/file")));
    }

    private static Releases.Release fixture(Path staged) throws IOException {
        Manifest manifest = new Manifest();
        Attributes attr = manifest.getMainAttributes();
        attr.putValue("Manifest-Version", "1.0");
        attr.putValue("Implementation-Version", VERSION);
        attr.putValue("Main-Class", "smartlogin.SmartLogin");
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(staged), manifest)) {
            jar.putNextEntry(new JarEntry("smartlogin/SmartLogin.class"));
            jar.closeEntry();
            jar.putNextEntry(new JarEntry("smartlogin/UpdateInstaller.class"));
        }
        return new Releases.Release(VERSION, Releases.digest(staged), Files.size(staged));
    }

    @Test void verifyBeforeReplacingAndRollBackIfRestartFails(@TempDir Path dir) throws IOException {
        Path target = dir.resolve("โปรแกรม รุ่นทดสอบ.jar");
        Path worker = dir.resolve("worker.jar");
        Path staged = dir.resolve("next.jar");
        Path settings = dir.resolve("sites.dat");
        Files.write(settings, new byte[]{7, 8, 9});
        Files.write(target, new byte[]{1, 2, 3});
        Files.copy(target, worker);
        Releases.Release plan = fixture(staged);
        String original = Releases.digest(worker);
        Releases.Release other = new Releases.Release("1.0.1", plan.sha256, plan.size);
        assertThrows(IOException.class, () -> Releases.verify(staged, other));
        List<String> launches = new ArrayList<>();
        assertThrows(IOException.class, () -> UpdateInstaller.install(target, worker, staged, plan, path -> {
            launches.add(Releases.digest(path));
            if (launches.size() == 1) throw new IOException("Simulated launch failure");
        }));
        assertEquals(Arrays.asList(plan.sha256, original), launches);
        assertEquals(original, Releases.digest(target));
        UpdateInstaller.install(target, worker, staged, plan, path -> assertEquals(plan.sha256, Releases.digest(path)));
        assertEquals(plan.sha256, Releases.digest(target));
        assertArrayEquals(new byte[]{7, 8, 9}, Files.readAllBytes(settings));
    }

    @Test void alteredFilesCannotBeInstalled(@TempDir Path dir) throws IOException {
        Path worker = dir.resolve("worker.jar"), target = dir.resolve("SmartLogin.jar"), staged = dir.resolve("next.jar");
        Releases.Release plan = fixture(staged);
        Files.write(worker, new byte[]{1});
        Files.write(target, new byte[]{2});
        assertThrows(IOException.class, () -> UpdateInstaller.install(target, worker, staged, plan, f -> fail()));
        Files.copy(worker, target, StandardCopyOption.REPLACE_EXISTING);
        byte[] bytes = Files.readAllBytes(staged);
        bytes[0] ^= 1;
        Files.write(staged, bytes);
        assertThrows(IOException.class, () -> UpdateInstaller.install(target, worker, staged, plan, f -> fail()));
        assertEquals(Releases.digest(worker), Releases.digest(target));
    }
}
