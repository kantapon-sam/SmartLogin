package smartlogin;

import com.microsoft.playwright.*;
import java.util.HashMap;
import java.util.Scanner;
import java.util.Map;

final class Athena {
    static final String DASHBOARD = "/portal-athena/framework/default.html";
    static final String AUTHORIZE = "/api/oauth2/v1/authorize";

    enum Result { SUBMITTED, SIGNED_IN, NEEDS_INPUT, REJECTED, CHECK_BROWSER, UNEXPECTED_PAGE }

    private static String script(String resource) {
        try (Scanner reader = new Scanner(Athena.class.getResourceAsStream(resource), "UTF-8")) {
            return reader.useDelimiter("\\A").next();
        }
    }

    private static Map<String, String> site(String origin) {
        Map<String, String> site = new HashMap<>();
        site.put("origin", origin);
        site.put("authorize", AUTHORIZE);
        site.put("dashboard", DASHBOARD);
        return site;
    }

    static Playwright driver() {
        Map<String, String> env = new HashMap<>();
        env.put("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1");
        env.put("DEBUG", "");
        env.put("PWDEBUG", "0");
        return Playwright.create(new Playwright.CreateOptions().setEnv(env));
    }

    // The button is visible during parsing, before Athena registers its click handler.
    static void waitForLogin(Page page) {
        page.waitForFunction(script("login-ready.js"), null, new Page.WaitForFunctionOptions().setTimeout(15000));
    }

    // Bind the fields to one document. Redirects must never retarget a password fill or a click.
    static Result submitOnce(Page page, AccountStore.Account account, String origin) {
        if (!page.url().startsWith(origin + AUTHORIZE + "?")) return Result.UNEXPECTED_PAGE;
        ElementHandle user = page.querySelector("input#inputUserName[name=username]:visible");
        ElementHandle password = page.querySelector("input#inputCiphercode[type=password]:visible");
        ElementHandle submit = page.querySelector("button#loginBut:visible");
        if (!page.url().startsWith(origin + AUTHORIZE + "?")
                || user == null || password == null || submit == null || !Boolean.TRUE.equals(
                password.evaluate(script("login-page.js"), site(origin)))) {
            return Result.UNEXPECTED_PAGE;
        }
        if (needsInput(page)) return Result.NEEDS_INPUT;
        user.fill(account.username());
        if (needsInput(page)) return Result.NEEDS_INPUT;
        password.fill(new String(account.password()));
        if (needsInput(page)) return Result.NEEDS_INPUT;
        submit.click();
        return Result.SUBMITTED;
    }

    private static boolean needsInput(Page page) {
        return page.locator("#inputVerifyCode:visible, #inputSMS:visible, "
                + "#com_zte_ums_aos_sm_user_password:visible").count() != 0;
    }

    static Result awaitResult(Page page, String origin) {
        try {
            JSHandle result = page.waitForFunction(script("login-result.js"), site(origin),
                    new Page.WaitForFunctionOptions().setTimeout(25000).setPollingInterval(300));
            return Result.valueOf((String) result.jsonValue());
        } catch (TimeoutError timeout) {
            return Result.CHECK_BROWSER;
        }
    }
}
