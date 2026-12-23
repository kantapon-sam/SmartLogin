package smartlogin;

import com.microsoft.playwright.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TuarTest {
    @Test void httpCheckDoesNotSendTlsOrAccountData(@TempDir Path dir) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(3000);
            SiteTls tls = new SiteTls(dir, (origin, pin) -> fail("HTTP must not ask for a certificate"));
            assertNull(tls.verify("http://127.0.0.1:" + server.getLocalPort() + "/"));
            try (Socket client = server.accept()) {
                client.setSoTimeout(1500);
                assertEquals(-1, client.getInputStream().read());
            }
        }
    }

    @Test void selectOneButtonAndBlockUnexpectedTargets() {
        String form = "<form id=formLogin method=post action='/tuar/checkauthorize' onsubmit='return false'>"
                + "<input type=text name=username id=username><input type=password name=password id=password>"
                + "<input type=submit id=btnHR value=HR><input type=submit id=btnCLLS value=CLLS>"
                + "</form><script>window.clicked=[];document.addEventListener('click',e=>clicked.push(e.target.id))</script>";
        String address = "http://tuar.test/";
        try (Playwright driver = Athena.driver();
             Browser browser = WebLogin.launch(driver, null, true, true);
             BrowserContext context = browser.newContext(new Browser.NewContextOptions().setOffline(true));
             AccountStore.Account account = new AccountStore.Account("demo", "sample".toCharArray())) {
            context.route("**/*", r -> r.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(form)));
            Page page = context.newPage();
            for (Site.LoginMode mode : new Site.LoginMode[]{Site.LoginMode.HR, Site.LoginMode.CLLS}) {
                assertEquals(200, WebLogin.navigate(page, address + "tuar/login"));
                WebLogin.waitForForm(page, address);
                assertEquals(Athena.Result.NEEDS_INPUT, WebLogin.submit(page, address, account, () -> Site.LoginMode.AUTO));
                assertEquals(Athena.Result.UNEXPECTED_PAGE, WebLogin.submit(page, "https://tuar.test/", account, () -> mode));
                assertEquals("", page.inputValue("#password"));
                assertEquals(Athena.Result.SUBMITTED, WebLogin.submit(page, address, account, () -> mode));
                assertEquals("btn" + mode.name(), page.evaluate("clicked.join(',')"));
                assertEquals("sample", page.inputValue("#password"));
            }
            page.navigate(address + "tuar/login");
            page.evaluate("document.querySelector('#btnCLLS').remove()");
            assertEquals(Athena.Result.SUBMITTED, WebLogin.submit(page, address, account,
                    () -> fail("A single login option must not prompt for a method")));
            assertEquals("btnHR", page.evaluate("clicked.join(',')"));
            page.navigate(address + "tuar/login");
            page.evaluate("document.forms[0].action='http://other.test/tuar/checkauthorize'");
            assertEquals(Athena.Result.UNEXPECTED_PAGE, WebLogin.submit(page, address, account, () -> Site.LoginMode.HR));
            assertEquals("", page.inputValue("#password"));
            assertEquals(0, page.evaluate("clicked.length"));
        }
    }
}
