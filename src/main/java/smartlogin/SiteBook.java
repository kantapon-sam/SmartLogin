package smartlogin;

import com.google.gson.Gson;
import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** An atomic DPAPI-protected snapshot. Per-site passwords stay sealed until needed. */
final class SiteBook {
    private static final Gson JSON = new Gson();
    private final Path file;
    private final Path legacy;
    private List<Site> sites;
    private byte[] imported;

    SiteBook(Path directory) throws IOException {
        file = directory.resolve("sites.dat");
        legacy = directory.resolve("athena.dat");
        if (Files.exists(file)) {
            byte[] data = Crypt32Util.cryptUnprotectData(Files.readAllBytes(file));
            Site[] records = JSON.fromJson(new String(data, StandardCharsets.UTF_8), Site[].class);
            sites = new ArrayList<>();
            for (Site s : records) {
                sites.add(new Site(s.id, s.name, s.primary, s.backup, s.backupLogin, s.muted, s.credentials, s.loginMode));
            }
        } else {
            sites = new ArrayList<>();
            // Older installations may supply their own original list. Never ship a company directory.
            Path presets = directory.resolve("presets.dat");
            if (!Files.isRegularFile(presets)) return;
            byte[] data = Crypt32Util.cryptUnprotectData(Files.readAllBytes(presets));
            for (String[] entry : JSON.fromJson(new String(data, StandardCharsets.UTF_8), String[][].class)) {
                boolean first = sites.isEmpty() && "Athena".equals(entry[0])
                        && entry[1].startsWith("https://") && entry[1].endsWith("/portal-athena/");
                if (first && Files.isRegularFile(legacy)) imported = Files.readAllBytes(legacy);
                sites.add(new Site(null, entry[0], entry[1], "", false, true, first ? imported : null));
            }
        }
    }

    List<Site> all() { return Collections.unmodifiableList(sites); }

    void save(Site site) throws IOException {
        List<Site> changed = new ArrayList<>(sites);
        int index = changed.size();
        for (int i = 0; i < changed.size(); i++) {
            Site current = changed.get(i);
            if (current.id.equals(site.id)) index = i;
            else if (current.name.equalsIgnoreCase(site.name)) {
                throw new IllegalArgumentException("มีปุ่มชื่อนี้แล้ว กรุณาใช้ชื่ออื่น");
            }
        }
        if (index == changed.size()) changed.add(site);
        else changed.set(index, site);
        commit(changed);
    }

    void remove(Site site) throws IOException {
        List<Site> changed = new ArrayList<>(sites);
        changed.removeIf(s -> s.id.equals(site.id));
        commit(changed);
    }

    private void commit(List<Site> changed) throws IOException {
        byte[] data = JSON.toJson(changed).getBytes(StandardCharsets.UTF_8);
        AccountStore.write(file, Crypt32Util.cryptProtectData(data));
        sites = changed;
        // Remove only the exact v1 blob we imported, after verifying the new snapshot.
        if (imported != null && Files.exists(legacy)
                && Arrays.equals(imported, Files.readAllBytes(legacy))
                && Arrays.equals(data, Crypt32Util.cryptUnprotectData(Files.readAllBytes(file)))) {
            Files.deleteIfExists(legacy);
            imported = null;
        }
    }
}
