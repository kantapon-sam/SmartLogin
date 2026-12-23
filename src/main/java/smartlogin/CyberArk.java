package smartlogin;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.ElementState;
import java.util.Arrays;
import java.util.List;
import static smartlogin.Athena.Result;

/** The PVWA LDAP component uses Angular submit and marks its password as new-password. */
final class CyberArk {
    static final String LDAP_PATH = "/PasswordVault/v10/logon/ldap";
    private static final String FORM = "login-user-password-auth-form#login-user-password-auth-form "
            + "login-base-auth-form > form.login-base-auth-form";

    static Result submit(Page page, AccountStore.Account account, String origin) {
        String ldap = origin + LDAP_PATH;
        if (!origin.startsWith("https://") || !ldap.equals(page.url())) return Result.UNEXPECTED_PAGE;
        List<ElementHandle> forms = page.querySelectorAll("form:has(input[type=password]:visible)");
        if (forms.size() != 1) return Result.NEEDS_INPUT;
        ElementHandle form = forms.get(0);
        ElementHandle user = form.querySelector("input#user_pass_form_username_field:visible");
        ElementHandle password = form.querySelector("input#user_pass_form_password_field:visible");
        ElementHandle button = form.querySelector("button#login_button_submit:visible");
        if (user == null || password == null || button == null) return Result.NEEDS_INPUT;

        // Keep the original nodes across input events. A replaced form must never inherit a fill.
        List<Object> fields = Arrays.asList(user, password, button, ldap, FORM);
        if (!matches(page, form, fields)) return Result.NEEDS_INPUT;
        user.fill(account.username());
        if (!matches(page, form, fields)) return Result.NEEDS_INPUT;
        password.fill(new String(account.password()));
        if (!matches(page, form, fields)) return Result.NEEDS_INPUT;
        try {
            button.waitForElementState(ElementState.ENABLED,
                    new ElementHandle.WaitForElementStateOptions().setTimeout(3000));
        } catch (TimeoutError disabled) {
            return Result.NEEDS_INPUT;
        }
        if (!matches(page, form, fields)) return Result.NEEDS_INPUT;
        button.click();
        return Result.SUBMITTED;
    }

    private static boolean matches(Page page, ElementHandle form, List<Object> fields) {
        if (WebLogin.needsInput(page)) return false;
        // No named inputs or native form destination. Never put credentials in a GET URL.
        return Boolean.TRUE.equals(form.evaluate(
                "(f,[u,p,b,url,selector]) => f.isConnected && f.ownerDocument.URL === url"
                + " && f.matches(selector) && !f.matches('[action],[method],[target]')"
                + " && f.elements.length === 3 && [u,p,b].every(e => e.form === f && f.contains(e))"
                + " && u.type === 'text' && p.type === 'password' && !u.name && !p.name"
                + " && !u.readOnly && !p.readOnly && !u.disabled && !p.disabled"
                + " && b.type === 'submit' && !b.matches('[formaction],[formmethod],[formtarget]')"
                + " && b.innerText.trim() === 'Sign In'", fields));
    }
}
