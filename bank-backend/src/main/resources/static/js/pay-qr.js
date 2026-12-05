const statusUrl = document.querySelector('[data-status-url]').dataset.statusUrl;
const expiry = document.querySelector('time');
expiry.textContent = new Date(expiry.dateTime).toLocaleTimeString('sr-Latn');

async function checkStatus() {
    try {
        const response = await fetch(statusUrl, {cache: 'no-store'});
        if (response.ok && (await response.json()).finished) {
            window.location.replace(document.querySelector('#return').href);
            return;
        }
    } catch {
        // Retry after a temporary connection failure.
    }
    window.setTimeout(checkStatus, 2500);
}
window.setTimeout(checkStatus, 2500);
