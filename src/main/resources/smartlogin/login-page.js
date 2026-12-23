(field, site) => {
    const url = new URL(field.ownerDocument.URL);
    const targets = url.searchParams.getAll('redirect_uri');
    return url.origin === site.origin && !url.username && !url.password
      && url.pathname === site.authorize && targets.length === 1
      && targets[0].split(/[?#]/)[0] === site.dashboard;
}
