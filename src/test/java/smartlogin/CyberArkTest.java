package smartlogin;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static smartlogin.Athena.Result;

class CyberArkTest {
    private static final String FORM =
            "<login-user-password-auth-form id='login-user-password-auth-form'><login-base-auth-form>"
            + "<form class='login-base-auth-form' onsubmit='event.preventDefault(); window.submits++'>"
            + "<input id='user_pass_form_username_field' type='text' autocomplete='off'>"
            + "<input id='user_pass_form_password_field' type='password' autocomplete='new-password'>"
            + "<button type='submit' id='login_button_submit' disabled>Sign In</button>"
            + "</form></login-base-auth-form></login-user-password-auth-form>"
            + "<button onclick='window.other++'>Change authentication method</button>"
            + "<script>window.submits=0; window.other=0; const f=document.forms[0];"
            + "f.oninput=()=>{if(f[0].value && f[1].value) setTimeout(()=>f[2].disabled=false,80)}</script>";

    @Test void ldapOnlyFillsTheExpectedFormAndClicksOnce() {
        try (Playwright driver = Athena.driver();
             Browser browser = WebLogin.launch(driver, null, true, true);
             BrowserContext context = browser.newContext(new Browser.NewContextOptions().setOffline(true));
             AccountStore.Account account = new AccountStore.Account("demo", "demo password".toCharArray())) {
            context.route("**/*", r -> r.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(FORM)));
            Page page = context.newPage();
            String origin = "https://vault.example"; String url = origin + CyberArk.LDAP_PATH;
            WebLogin.navigate(page, url);
            WebLogin.waitForForm(page, url);
            assertEquals(Result.UNEXPECTED_PAGE, WebLogin.submit(page, "https://other.example/", account));
            assertEquals("", page.inputValue("input[type=text]"));
            assertEquals(Result.SUBMITTED, WebLogin.submit(page, origin + "/PasswordVault/", account,
                    () -> fail("LDAP has only one sign-in method on this page")));
            assertEquals("demo", page.inputValue("input[type=text]"));
            assertEquals("demo password", page.inputValue("input[type=password]"));
            assertEquals(1, page.evaluate("submits"));
            assertEquals(0, page.evaluate("other"));

            for (String address : new String[]{url.replace("https:", "http:"),
                    url.replace("/v10/", "/v11/"),
                    url.replace("/ldap", "/reset"), url + "?next=other"}) {
                page.navigate(address);
                // Chrome can upgrade the HTTP test URL before the offline route sees it.
                boolean upgraded = address.startsWith("http:") && page.url().equals(url);
                assertEquals(upgraded ? Result.UNEXPECTED_PAGE : Result.NEEDS_INPUT,
                        WebLogin.submit(page, address, account), address + " -> " + page.url());
                assertEquals("", page.inputValue("input[type=text]"));
                assertEquals("", page.inputValue("input[type=password]"));
                assertEquals(0, page.evaluate("submits"));
            }
            for (String mutation : new String[]{
                    "f.action='https://other.example/'",
                    "f[2].formAction='https://other.example/'",
                    "f[1].name='password'",
                    "f[2].textContent='Change Password'",
                    "f.insertAdjacentHTML('afterend','<input autocomplete=one-time-code>')",
                    "f.insertAdjacentHTML('beforeend','<input type=password>')"}) {
                page.navigate(url);
                page.evaluate(mutation);
                assertEquals(Result.NEEDS_INPUT, WebLogin.submit(page, url, account), mutation);
                assertEquals("", page.inputValue("input[type=text]"));
                assertEquals("", page.inputValue("#user_pass_form_password_field"));
                assertEquals(0, page.evaluate("submits"));
            }
            page.navigate(url);
            page.evaluate("() => {f[0].oninput=()=>history.replaceState({},'', '/reset')}");
            assertEquals(Result.NEEDS_INPUT, WebLogin.submit(page, url, account));
            assertEquals("", page.inputValue("input[type=password]"));
            assertEquals(0, page.evaluate("submits"));
        }
    }
}
