site => {
    const visible = sel => Array.from(document.querySelectorAll(sel))
        .some(e => e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden');
    if (location.origin !== site.origin) return 'UNEXPECTED_PAGE';
    if (location.pathname === site.dashboard &&
        (document.querySelector('#currentUser')?.textContent.trim()
         || visible('app-root [class*=logout i], app-root [class*=user-name i]')))
        return 'SIGNED_IN';
    if (visible('#inputVerifyCode, #inputSMS, #com_zte_ums_aos_sm_user_password'))
        return 'NEEDS_INPUT';
    if (visible('#nameOrpwdError, #loginConnError, #com_zte_ums_ict_portal_login_serv_error'))
        return 'REJECTED';
    return false;
}
