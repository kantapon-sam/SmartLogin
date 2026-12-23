package smartlogin;

import com.microsoft.playwright.*;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URI;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.net.ssl.SSLException;
import javax.swing.SwingUtilities;

/** Each button owns one isolated Chrome process, including all tabs opened from it. */
final class BrowserSession implements Runnable {
    private final Site site;
    private final SiteTls tls;
    private final boolean backup;
    private final Consumer<String> status;
    private final Consumer<String> finished;
    private final Supplier<Site.LoginMode> chooseMode;
    private volatile boolean focus;
    private volatile boolean closing;

    BrowserSession(Site site, SiteTls tls, boolean backup, Supplier<Site.LoginMode> chooseMode, Consumer<String> status,
                   Consumer<String> finished) {
        this.site = site;
        this.tls = tls;
        this.backup = backup;
        this.chooseMode = chooseMode;
        this.status = status;
        this.finished = finished;
    }

    void bringToFront() { focus = true; }
    void close() { closing = true; }

    private void publish(String message) {
        SwingUtilities.invokeLater(() -> status.accept(message));
    }

    @Override public void run() {
        String failure = null;
        try {
            failure = SiteRoute.run(site, backup, this::publish, SiteRoute::ping, this::open);
        } catch (SSLException | GeneralSecurityException e) {
            failure = "ตรวจสอบใบรับรองไม่ได้หรือไม่ได้รับการยืนยัน จึงหยุดก่อนกรอกบัญชี";
        } catch (IOException | com.sun.jna.platform.win32.Win32Exception e) {
            failure = "อ่านการตั้งค่าไม่ได้ กรุณาตรวจสอบบัญชีและสิทธิ์ของ Windows";
        } catch (RuntimeException e) {
            failure = "เปิด Chrome ไม่ได้ กรุณาตรวจสอบการติดตั้ง Chrome และ SmartLogin";
        } finally {
            String message = failure;
            SwingUtilities.invokeLater(() -> finished.accept(message));
        }
    }

    private String open(String address, boolean useBackup) throws IOException, GeneralSecurityException {
        if (closing) return null;
        String key;
        try {
            key = tls.verify(address);
        } catch (SocketException | SocketTimeoutException | UnknownHostException e) {
            return address.startsWith("http://") ? "เชื่อมต่อ HTTP ไม่ได้" : "เชื่อมต่อ HTTPS ไม่ได้";
        }
        if (closing) return null;
        try (Playwright driver = Athena.driver();
             Browser browser = WebLogin.launch(driver, key, site.muted, false);
             BrowserContext context = browser.newContext(new Browser.NewContextOptions().setViewportSize(null))) {
            Page page = context.newPage();
            publish(useBackup ? "เปิดเว็บสำรอง…" : "กำลังเปิด…");
            if (closing) return null;
            try {
                int code = WebLogin.navigate(page, address);
                if (code == 401 || code == 403 || code == 429) {
                    publish("ตรวจสิทธิ์");
                    keepOpen(context, browser);
                    return null;
                }
                if (code < 200 || code >= 400) return "เว็บตอบกลับ HTTP " + code;
                if (site.autoLogin(useBackup) || URI.create(address).getPath().startsWith("/portal-athena/")
                        || URI.create(page.url()).getPath().equals(WebLogin.NCE_LOGIN)) {
                    WebLogin.waitForForm(page, address);
                }
            } catch (PlaywrightException e) {
                if (page.isClosed() || !browser.isConnected() || closing) return null;
                if (e.getMessage().contains("ERR_CERT")) throw new SSLException("Certificate error");
                if (e instanceof TimeoutError && page.isVisible("body") && !page.locator("body").innerText().trim().isEmpty()) {
                    // A non-standard sign-in step may already be active. Do not start another login.
                    publish("ดูที่ Chrome");
                    keepOpen(context, browser);
                    return null;
                }
                return "โหลดหน้าเว็บไม่ได้";
            }

            // From here on, no return value can trigger another attempt, even if navigation times out.
            if (closing) return null;
            String opened = useBackup ? "ใช้เว็บสำรอง" : "เปิดหน้าต่าง";
            if (site.autoLogin(useBackup)) {
                try (AccountStore.Account account = AccountStore.open(site.credentials)) {
                    switch (WebLogin.submit(page, address, account, () ->
                            site.loginMode == Site.LoginMode.AUTO ? chooseMode.get() : site.loginMode)) {
                        case SIGNED_IN: case SUBMITTED: publish(opened); break;
                        case NEEDS_INPUT: publish("รอยืนยัน"); break;
                        case REJECTED: publish("ตรวจบัญชี"); break;
                        case UNEXPECTED_PAGE: publish("ตรวจ URL"); break;
                        default: publish("ดูที่ Chrome");
                    }
                } catch (PlaywrightException e) {
                    publish("ดูที่ Chrome");
                }
            } else publish(opened);
            keepOpen(context, browser);
            return null;
        }
    }

    private void keepOpen(BrowserContext context, Browser browser) {
        while (!closing && browser.isConnected()) {
            List<Page> pages = context.pages();
            if (pages.isEmpty()) break;
            Page active = pages.get(0);
            try {
                if (focus) {
                    focus = false;
                    active.bringToFront();
                }
                active.waitForTimeout(300);
            } catch (PlaywrightException e) {
                if (!active.isClosed() && browser.isConnected()) break;
            }
        }
    }
}
