package smartlogin;

import com.google.gson.*;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import javax.net.ssl.HttpsURLConnection;

/** Public releases only. The updater never opens the site book or uses site certificate exceptions. */
final class Releases {
    static final String REPO = "kantapon-sam/SmartLogin";
    static final String ASSET = "SmartLogin.jar";
    static final String CURRENT = SmartLogin.class.getPackage().getImplementationVersion();
    static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    static final long MAX_SIZE = 128L << 20;

    static final class Release {
        final String version, sha256, url;
        final long size;
        Release(String version, String sha256, long size) {
            this.version = version;
            this.sha256 = sha256;
            this.size = size;
            this.url = "https://github.com/" + REPO + "/releases/download/v" + version + "/" + ASSET;
        }
    }

    static long number(String version) throws IOException {
        if (version == null || !version.matches("(0|[1-9][0-9]{0,5})([.](0|[1-9][0-9]{0,5})){2}"))
            throw new IOException("Invalid release version");
        long n = 0;
        for (String part : version.split("[.]")) n = n * 1000000L + Long.parseLong(part);
        return n;
    }

    static Release parse(String json, String current) throws IOException {
        try {
            JsonObject obj = JsonParser.parseString(json).getAsJsonObject();
            if (obj.get("draft").getAsBoolean() || obj.get("prerelease").getAsBoolean()) return null;
            String tag = obj.get("tag_name").getAsString();
            if (!tag.startsWith("v")) throw new IOException("Unexpected tag");
            String version = tag.substring(1);
            if (number(version) <= number(current)) return null;
            for (JsonElement entry : obj.getAsJsonArray("assets")) {
                JsonObject asset = entry.getAsJsonObject();
                if (!ASSET.equals(asset.get("name").getAsString())) continue;
                String digest = asset.get("digest").getAsString();
                long size = asset.get("size").getAsLong();
                if (!digest.matches("sha256:[a-f0-9]{64}") || size < 1 || size > MAX_SIZE)
                    throw new IOException("Missing SHA-256 or invalid size");
                Release release = new Release(version, digest.substring(7), size);
                if (!release.url.equals(asset.get("browser_download_url").getAsString()))
                    throw new IOException("Unexpected release location");
                return release;
            }
            throw new IOException("Missing release file");
        } catch (RuntimeException e) {
            throw new IOException("Invalid release data", e);
        }
    }

    static Release latest(String current) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        fetch(API, data, 1024 * 1024, false);
        return parse(data.toString("UTF-8"), current);
    }

    static boolean assetHost(URL url) {
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null && url.getPort() == -1
                && ("release-assets.githubusercontent.com".equals(url.getHost())
                    || "objects.githubusercontent.com".equals(url.getHost()));
    }

    private static void fetch(String address, OutputStream output, long max, boolean binary) throws IOException {
        URL url = new URL(address);
        for (int hop = 0; hop < 4; hop++) {
            HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "SmartLogin-Updater");
            c.setRequestProperty("Accept", binary ? "application/octet-stream" : "application/vnd.github+json");
            c.setConnectTimeout(8000);
            c.setReadTimeout(binary ? 30000 : 10000);
            try {
                int status = c.getResponseCode();
                if (binary && (status == 301 || status == 302 || status == 307 || status == 308)) {
                    url = new URL(url, c.getHeaderField("Location"));
                    if (!assetHost(url)) throw new IOException("Unexpected redirect");
                    continue;
                }
                if (status != 200 || c.getContentLengthLong() > max) throw new IOException("Download unavailable");
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[65536];
                    long total = 0;
                    for (int n; (n = in.read(buf)) != -1; ) {
                        if ((total += n) > max) throw new IOException("Oversize download");
                        output.write(buf, 0, n);
                    }
                }
                return;
            } finally { c.disconnect(); }
        }
        throw new IOException("Redirect limit reached");
    }

    static String digest(Path file) throws IOException {
        MessageDigest hash;
        try { hash = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1; ) hash.update(buffer, 0, n);
        }
        return String.format(Locale.ROOT, "%064x", new BigInteger(1, hash.digest()));
    }

    static void verify(Path file, Release release) throws IOException {
        if (Files.size(file) != release.size || !digest(file).equals(release.sha256))
            throw new IOException("Checksum mismatch");
        try (JarFile jar = new JarFile(file.toFile())) {
            Manifest manifest = jar.getManifest();
            if (manifest == null || !release.version.equals(manifest.getMainAttributes().getValue("Implementation-Version"))
                    || !"smartlogin.SmartLogin".equals(manifest.getMainAttributes().getValue("Main-Class"))
                    || jar.getEntry("smartlogin/SmartLogin.class") == null
                    || jar.getEntry("smartlogin/UpdateInstaller.class") == null)
                throw new IOException("Unexpected application");
        }
    }

    static void download(Release release, OutputStream out) throws IOException {
        fetch(release.url, out, release.size, true);
    }
}
