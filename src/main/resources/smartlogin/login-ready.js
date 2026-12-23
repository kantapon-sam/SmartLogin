() => {
    const button = document.querySelector('button#loginBut');
    return document.readyState === 'complete' && !!button?.innerText.trim()
        && !button.disabled && button.getClientRects().length > 0
        && (!window.jQuery?._data || !!jQuery._data(button, 'events')?.click?.length);
}
