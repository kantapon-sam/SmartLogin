package smartlogin;

import java.net.URI;
import java.util.Locale;
import java.util.UUID;

final class Site {
    enum LoginMode {
        AUTO("อัตโนมัติ"), HR("HR"), CLLS("CLLS");

        private final String label;
        LoginMode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    final String id;
    final String name;
    final String primary;
    final String backup;
    final boolean backupLogin;
    final boolean muted;
    final byte[] credentials;
    final LoginMode loginMode;

    Site(String id, String name, String primary, String backup, boolean backupLogin,
         boolean muted, byte[] credentials) {
        this(id, name, primary, backup, backupLogin, muted, credentials, LoginMode.AUTO);
    }

    Site(String id, String name, String primary, String backup, boolean backupLogin,
         boolean muted, byte[] credentials, LoginMode loginMode) {
        this.id = id == null ? UUID.randomUUID().toString() : id;
        this.name = name.trim();
        if (this.name.isEmpty() || this.name.length() > 48) {
            throw new IllegalArgumentException("กรอกชื่อปุ่ม 1–48 ตัวอักษร");
        }
        this.primary = address(primary);
        this.backup = backup.trim().isEmpty() ? "" : address(backup);
        if (this.backup.equals(this.primary)) throw new IllegalArgumentException("URL สำรองซ้ำกับเว็บหลัก");
        this.backupLogin = !this.backup.isEmpty() && backupLogin;
        this.muted = muted;
        this.credentials = credentials;
        this.loginMode = loginMode == null ? LoginMode.AUTO : loginMode;
    }

    private static boolean webScheme(URI uri) {
        return "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
    }

    static String address(String text) {
        try {
            URI uri = URI.create(text.trim()).normalize();
            if (!webScheme(uri) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getRawAuthority().endsWith(":")) throw new IllegalArgumentException();
            String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            return origin(uri) + path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                    + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("กรอก http:// หรือ https:// โดยไม่ใส่บัญชีใน URL");
        }
    }

    static String origin(URI uri) {
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        int standard = "http".equals(scheme) ? 80 : 443;
        return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT)
                + (port == -1 || port == standard ? "" : ":" + port);
    }

    static boolean sameOrigin(String address, String candidate) {
        try {
            URI uri = URI.create(candidate);
            return webScheme(uri) && uri.getRawUserInfo() == null && uri.getHost() != null
                    && origin(URI.create(address)).equals(origin(uri));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    boolean autoLogin(boolean useBackup) {
        return credentials != null && (!useBackup || backupLogin);
    }

    static boolean isTuar(String text) {
        String value = text.trim().toLowerCase(Locale.ROOT);
        return value.contains("tuar");
    }

    boolean usesTuar() {
        return loginMode != LoginMode.AUTO || isTuar(primary) || isTuar(backup) || isTuar(name);
    }

    Site withLoginMode(LoginMode mode) {
        return new Site(id, name, primary, backup, backupLogin, muted, credentials, mode);
    }

    Site mute(boolean mute) {
        return new Site(id, name, primary, backup, backupLogin, mute, credentials, loginMode);
    }
}
