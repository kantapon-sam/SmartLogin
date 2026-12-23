package smartlogin;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.WaitUntilState;
import java.net.URI;
import java.util.*;
import java.util.function.Supplier;
import static smartlogin.Athena.Result;

final class WebLogin {
    static final String NCE_LOGIN = "/unisso/login.action";

    static Browser launch(Playwright driver, String key, boolean mute, boolean headless) {
        List<String> args = new ArrayList<>();
        args.add("--start-maximized");
        if (key != null) args.add("--ignore-certificate-errors-spki-list=" + key);
        if (mute && !headless) args.add("--mute-audio");
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions()
                .setChannel("chrome").setHeadless(headless).setChromiumSandbox(true).setArgs(args);
        // Playwright mutes headless Chrome by default. Match the same setting in tests and on desktop.
        if (!mute) options.setIgnoreDefaultArgs(Collections.singletonList("--mute-audio"));
        return driver.chromium().launch(options);
    }

    static int navigate(Page page, String url) {
        page.setDefaultTimeout(8000);
        Response response = page.navigate(url, new Page.NavigateOptions()
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED).setTimeout(18000));
        return response == null ? 0 : response.status();
    }

    static void waitForForm(Page page, String address) {
        if (URI.create(address).getPath().startsWith("/portal-athena/")) {
            Athena.waitForLogin(page);
        } else {
            page.waitForFunction("() => document.readyState === 'complete' && "
                    + "(location.pathname === '/unisso/login.action' ? "
                    + "document.querySelector('#btn_outerverify')?.offsetWidth > 0 : "
                    + "Array.from(document.querySelectorAll('input[type=password]')).some(e => e.offsetWidth > 0))",
                    null, new Page.WaitForFunctionOptions().setTimeout(15000));
        }
    }

    static Result submit(Page page, String address, AccountStore.Account account) {
        return submit(page, address, account, () -> Site.LoginMode.AUTO);
    }

    static Result submit(Page page, String address, AccountStore.Account account, Supplier<Site.LoginMode> choice) {
        if (!Site.sameOrigin(address, page.url())) return Result.UNEXPECTED_PAGE;
        String origin = Site.origin(URI.create(address));
        String ldap = origin + CyberArk.LDAP_PATH;
        if (origin.startsWith("https://") && (ldap.equals(page.url()) || ldap.equals(address))) {
            return CyberArk.submit(page, account, origin);
        }
        String path = URI.create(page.url()).getPath();
        if (URI.create(address).getPath().startsWith("/portal-athena/") || path.equals(Athena.AUTHORIZE)) {
            Result result = Athena.submitOnce(page, account, origin);
            return result == Result.SUBMITTED ? Athena.awaitResult(page, origin) : result;
        }

        boolean nce = NCE_LOGIN.equals(path);
        ElementHandle user, password, button;
        boolean tuar = path.equals("/tuar/login") || path.equals("/tuar/login/");
        if (nce) {
            user = page.querySelector("input#username[name='ssoCredentials.username']:visible");
            password = page.querySelector("input#value[type=password][name='ssoCredentials.value']:visible");
            button = page.querySelector("#btn_outerverify:visible");
        } else {
            // Only one identifiable sign-in form. Never guess between reset, signup and login forms.
            List<ElementHandle> forms = page.querySelectorAll("form:has(input[type=password]:visible)");
            if (forms.size() != 1) return Result.NEEDS_INPUT;
            ElementHandle form = forms.get(0);
            user = unique(form, "input:is([type=email],[type=text],:not([type]),[autocomplete=username]):visible");
            password = unique(form, "input[type=password]:visible");
            if (user == null || password == null) return Result.NEEDS_INPUT;
            List<ElementHandle> submits = form.querySelectorAll(
                    "button:not([type]):visible,button[type=submit]:visible,input[type=submit]:visible");
            if (submits.size() == 1) {
                button = submits.get(0);
            } else if (submits.size() == 2) {
                // Prompt only for an actual HR/CLLS pair. Never guess based on the site's name.
                ElementHandle hr = null, clls = null;
                for (ElementHandle candidate : submits) {
                    String label = (String) candidate.evaluate(
                            "b => (b.tagName === 'INPUT' ? b.value : b.innerText).trim().toUpperCase()");
                    if ("HR".equals(label)) hr = candidate;
                    if ("CLLS".equals(label)) clls = candidate;
                }
                if (hr == null || clls == null) return Result.NEEDS_INPUT;
                Site.LoginMode mode = choice.get();
                if (mode == Site.LoginMode.AUTO) return Result.NEEDS_INPUT;
                button = mode == Site.LoginMode.HR ? hr : clls;
            } else return Result.NEEDS_INPUT;

            if (!safeAction(button, origin, tuar)) {
                return tuar ? Result.UNEXPECTED_PAGE : Result.NEEDS_INPUT;
            }
        }
        if (user == null || password == null || button == null || !Site.sameOrigin(address, page.url())
                || !Boolean.TRUE.equals(password.evaluate("(e, origin) => e.ownerDocument.location.origin === origin", origin))) {
            return Result.UNEXPECTED_PAGE;
        }
        if (needsInput(page)) return Result.NEEDS_INPUT;
        user.fill(account.username());
        if (needsInput(page)) return Result.NEEDS_INPUT;
        password.fill(new String(account.password()));
        if (needsInput(page)) return Result.NEEDS_INPUT;
        if (!nce && !safeAction(button, origin, tuar)) return Result.UNEXPECTED_PAGE;
        button.click();
        return Result.SUBMITTED;
    }

    private static boolean safeAction(ElementHandle button, String origin, boolean tuar) {
        return Boolean.TRUE.equals(button.evaluate(
                "(b,[origin,tuar]) => {const f=b.form; if(!f) return false;"
                + "const url=new URL(b.getAttribute('formaction') || f.action, document.baseURI);"
                + "const method=b.getAttribute('formmethod') || f.method;"
                + "if (url.origin!==origin || method.toLowerCase()!=='post' || "
                + "f.querySelector('[autocomplete=new-password]')) return false;"
                + "if (tuar) return f.id==='formLogin' && url.pathname==='/tuar/checkauthorize';"
                + "return !!f.querySelector('[autocomplete=current-password]') || "
                + "/log[ -]?in|sign[ -]?in|เข้าสู่ระบบ/i.test(b.textContent+' '+b.value+' '+f.id);}",
                Arrays.asList(origin, tuar)));
    }

    private static ElementHandle unique(ElementHandle form, String selector) {
        List<ElementHandle> fields = form.querySelectorAll(selector);
        return fields.size() == 1 ? fields.get(0) : null;
    }

    static boolean needsInput(Page page) {
        return page.locator("#twoFactorCode:visible,#message:visible,#verifyCodeArea:visible,"
                + "#twoFactorVerifyDiv:visible,input[autocomplete=one-time-code]:visible,"
                + "input[name*=captcha i]:visible,input[name*=otp i]:visible,iframe[src*=captcha i]:visible").count() > 0;
    }
}
