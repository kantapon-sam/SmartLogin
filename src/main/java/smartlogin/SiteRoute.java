package smartlogin;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.function.Consumer;
import java.util.function.Function;

/** Try each configured address at most once, and only switch before any sign-in attempt. */
final class SiteRoute {
    interface Target {
        // A non-null result means the web service was unavailable before entering credentials.
        String open(String url, boolean backup) throws IOException, GeneralSecurityException;
    }

    static boolean ping(String address) {
        try {
            InetAddress host = InetAddress.getByName(URI.create(address).getHost());
            return host.isReachable(1200);
        } catch (IOException | SecurityException ignored) {
            return false;
        }
    }

    static String run(Site site, boolean backupOnly, Consumer<String> status,
                      Function<String, Boolean> ping, Target target) throws IOException, GeneralSecurityException {
        StringBuilder report = new StringBuilder("เข้าเว็บไม่ได้");
        for (int i = backupOnly ? 1 : 0; i < 2; i++) {
            boolean backup = i == 1;
            String url = backup ? site.backup : site.primary;
            if (url.isEmpty()) {
                report.append("\nยังไม่ได้ตั้ง URL สำรอง กดรูปเฟืองเพื่อเพิ่มได้");
                break;
            }
            String label = backup ? "เว็บสำรอง" : "เว็บหลัก";
            status.accept("Ping " + label);
            boolean reachable = ping.apply(url);
            // ICMP can be blocked even when the web service works.
            status.accept(backup ? "ตรวจเว็บสำรอง" : "ตรวจเว็บหลัก");
            String problem = target.open(url, backup);
            if (problem == null) return null;
            report.append("\n").append(label).append("  ").append(URI.create(url).getAuthority())
                    .append(reachable ? "  •  Ping ผ่าน" : "  •  Ping ไม่ตอบ")
                    .append("\n").append(problem);
        }
        return report.append("\n\nกรุณาตรวจสอบเครือข่ายหรือ VPN แล้วลองอีกครั้ง").toString();
    }
}
