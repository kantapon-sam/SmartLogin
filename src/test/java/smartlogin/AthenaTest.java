package smartlogin;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static smartlogin.Athena.*;

class AthenaTest {
    static final String HOST = "athena.example", PORT = "28001", ORIGIN = "https://" + HOST + ":" + PORT;
    // Local DOM fixtures only. A network request must never escape the test context.
    @Test void loginFlow() {
        String form = "<input id='inputUserName' name='username'>"
                + "<input type='password' id='inputCiphercode'>"
                + "<input hidden id='inputVerifyCode'><input hidden id='inputSMS'>"
                + "<button id='loginBut' onclick='window.clicks++'>Login</button>"
                + "<script>window.clicks=0</script>";
        String path = AUTHORIZE + "?redirect_uri=" + DASHBOARD;
        try (Playwright pw = driver();
             Browser chrome = pw.chromium().launch(new BrowserType.LaunchOptions()
                     .setChannel("chrome").setChromiumSandbox(true));
             BrowserContext context = chrome.newContext(new Browser.NewContextOptions().setOffline(true));
             AccountStore.Account account = new AccountStore.Account("sample", "test *".toCharArray())) {
            context.route("**/*", route -> route.fulfill(new Route.FulfillOptions()
                    .setContentType("text/html").setBody(form)));
            Page page = context.newPage();
            for (String bad : new String[]{"http://" + HOST + ":" + PORT + path, "https://example.invalid" + path,
                    ORIGIN + "/other", ORIGIN + path + "&redirect_uri=/other", ORIGIN + AUTHORIZE + "?redirect_uri=//example.invalid"}) {
                page.navigate(bad);
                assertEquals(Result.UNEXPECTED_PAGE, submitOnce(page, account, ORIGIN));
                assertEquals("", page.inputValue("#inputCiphercode"));
                assertEquals(0, page.evaluate("clicks"));
            }
            page.navigate(ORIGIN + path);
            page.evaluate("() => { window.jQuery = { _data: () => ({}) };"
                    + "setTimeout(() => window.jQuery._data = () => ({click: [() => {}]}), 350); }");
            waitForLogin(page);
            assertEquals(1, page.evaluate("jQuery._data().click.length"));
            page.evaluate("document.querySelector('#inputSMS').hidden = false");
            assertEquals(Result.NEEDS_INPUT, submitOnce(page, account, ORIGIN));
            assertEquals(0, page.evaluate("clicks"));
            assertEquals("", page.inputValue("#inputCiphercode"));
            page.evaluate("document.querySelector('#inputSMS').hidden = true");
            assertEquals(Result.SUBMITTED, submitOnce(page, account, ORIGIN));
            assertEquals("sample", page.inputValue("#inputUserName"));
            assertEquals("test *", page.inputValue("#inputCiphercode"));
            assertEquals(1, page.evaluate("clicks"));
            page.setContent("<div id='nameOrpwdError'>Error</div>");
            assertEquals(Result.REJECTED, awaitResult(page, ORIGIN));
            page.setContent("<input id='inputVerifyCode'>");
            assertEquals(Result.NEEDS_INPUT, awaitResult(page, ORIGIN));
            page.navigate(ORIGIN + DASHBOARD);
            page.setContent("<div hidden id='currentUser'>sample</div>");
            assertEquals(Result.SIGNED_IN, awaitResult(page, ORIGIN));
        }
    }
}
