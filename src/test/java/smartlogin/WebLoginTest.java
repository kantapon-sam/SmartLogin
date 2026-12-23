package smartlogin;

import com.google.gson.JsonPrimitive;
import com.microsoft.playwright.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WebLoginTest {
    private static boolean isMuted(Browser browser) {
        return browser.newBrowserCDPSession().send("Browser.getBrowserCommandLine")
                .getAsJsonArray("arguments").contains(new JsonPrimitive("--mute-audio"));
    }

    @Test void isolatedSoundAndOfflineForms() {
        try (Playwright driver = Athena.driver();
             Browser silent = WebLogin.launch(driver, null, true, true);
             Browser audible = WebLogin.launch(driver, null, false, true);
             BrowserContext context = silent.newContext(new Browser.NewContextOptions().setOffline(true));
             AccountStore.Account account = new AccountStore.Account("demo", "demo password".toCharArray())) {
            assertTrue(isMuted(silent));
            assertFalse(isMuted(audible));
            String nce = "<input id=username name='ssoCredentials.username'>"
                    + "<input type=password id=value name='ssoCredentials.value'>"
                    + "<div id=btn_outerverify onclick='window.clicks++'>Log In</div>"
                    + "<script>window.clicks=0</script>";
            context.route("**/*", r -> r.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(nce)));
            Page page = context.newPage();
            String host = "https://nce.example:31943";
            assertEquals(200, WebLogin.navigate(page, host + WebLogin.NCE_LOGIN));
            WebLogin.waitForForm(page, host);
            assertEquals(Athena.Result.UNEXPECTED_PAGE, WebLogin.submit(page, "https://other.example", account));
            assertEquals("", page.inputValue("#value"));
            page.evaluate("document.body.insertAdjacentHTML('beforeend','<input id=twoFactorCode>')");
            assertEquals(Athena.Result.NEEDS_INPUT, WebLogin.submit(page, host, account));
            assertEquals(0, page.evaluate("clicks"));
            page.evaluate("document.querySelector('#twoFactorCode').remove()");
            assertEquals(Athena.Result.SUBMITTED, WebLogin.submit(page, host, account,
                    () -> fail("NCE must not ask for a login method")));
            assertEquals(1, page.evaluate("clicks"));
            assertEquals("demo", page.inputValue("#username"));
            assertEquals("demo password", page.inputValue("#value"));

            page.navigate(host + "/login");
            page.setContent("<form method=post action='https://other.example/' onsubmit='return false'>"
                    + "<input type=email><input type=password><button type=submit>Sign in</button></form>");
            assertEquals(Athena.Result.NEEDS_INPUT, WebLogin.submit(page, host, account));
            assertEquals("", page.inputValue("[type=password]"));
            page.evaluate("document.forms[0].action='/login'");
            assertEquals(Athena.Result.SUBMITTED, WebLogin.submit(page, host, account,
                    () -> fail("A single sign-in button must not ask for HR or CLLS")));
            assertEquals("demo password", page.inputValue("[type=password]"));

            page.setContent("<form id=loginform method=post action='/login' onsubmit='return false'>"
                    + "<input name=username type=text><input name=password type=password>"
                    + "<input type=checkbox name=remember-me><button type=submit>Log In</button></form>");
            assertEquals(Athena.Result.SUBMITTED, WebLogin.submit(page, host, account,
                    () -> fail("PMS only has a single submit button")));
            assertEquals("demo", page.inputValue("[name=username]"));
        }
    }
}
