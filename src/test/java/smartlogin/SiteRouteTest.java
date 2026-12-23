package smartlogin;

import org.junit.jupiter.api.Test;
import java.util.*;
import javax.net.ssl.SSLHandshakeException;
import static org.junit.jupiter.api.Assertions.*;

class SiteRouteTest {
    private final Site site = new Site(null, "Example", "https://main.test/", "https://spare.test/", false, true, null);

    @Test void blockedPingStillAllowsHealthyWebsite() throws Exception {
        List<String> events = new ArrayList<>();
        String result = SiteRoute.run(site, false, s -> {}, url -> {
            events.add("ping " + url);
            return false;
        }, (url, backup) -> {
            events.add("open " + url);
            return null;
        });
        assertNull(result);
        assertEquals(Arrays.asList("ping " + site.primary, "open " + site.primary), events);
    }

    @Test void pingAndTrySpareEvenWhenHostAnswersPingButWebServiceIsDown() throws Exception {
        List<String> events = new ArrayList<>();
        String result = SiteRoute.run(site, false, s -> {}, url -> {
            events.add("ping " + url);
            return true;
        }, (url, backup) -> {
            events.add("open " + url);
            return backup ? null : "HTTP 503";
        });
        assertNull(result);
        assertEquals(Arrays.asList("ping " + site.primary, "open " + site.primary,
                "ping " + site.backup, "open " + site.backup), events);
    }

    @Test void showBothFailuresAndHandleMissingSpare() throws Exception {
        String error = SiteRoute.run(site, false, s -> {}, url -> false,
                (url, backup) -> backup ? "unavailable" : "timeout");
        assertTrue(error.contains("เข้าเว็บไม่ได้"));
        assertTrue(error.contains("main.test") && error.contains("timeout"));
        assertTrue(error.contains("spare.test") && error.contains("unavailable"));
        Site single = new Site(null, "Single", site.primary, "", false, false, null);
        String singleError = SiteRoute.run(single, false, s -> {}, url -> true, (url, backup) -> "offline");
        assertTrue(singleError.contains("ยังไม่ได้ตั้ง URL สำรอง"));
    }

    @Test void doNotSwitchOnCertificateFailureOrManualBackup() throws Exception {
        List<String> contacts = new ArrayList<>();
        assertThrows(SSLHandshakeException.class, () -> SiteRoute.run(site, false, s -> {}, url -> true,
                (url, backup) -> {
                    contacts.add(url);
                    throw new SSLHandshakeException("mismatch");
                }));
        assertEquals(Collections.singletonList(site.primary), contacts);
        contacts.clear();
        SiteRoute.run(site, true, s -> {}, url -> true, (url, backup) -> {
            contacts.add(url);
            return null;
        });
        assertEquals(Collections.singletonList(site.backup), contacts);
    }
}
