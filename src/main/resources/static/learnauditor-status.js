(() => {
    'use strict';

    const link = document.querySelector('[data-learnauditor-url]');
    const linkDescription = link.querySelector('.app-switch-copy small');
    const originalDescription = linkDescription.textContent;
    let checking = false;

    async function refreshAvailability() {
        if (document.hidden || checking) return;
        checking = true;
        let status;
        try {
            const response = await fetch('/api/messages/learnauditor-status', { cache: 'no-store' });
            if (response.ok) status = await response.json();
        } catch {
            // Brak statusu oznacza, że nie można potwierdzić dostępności LearnAuditora.
        } finally {
            checking = false;
        }

        const available = status?.available === true;
        const message = available ? '' : (status?.message || 'Nie udało się sprawdzić dostępności LearnAuditora.');
        if (available) {
            link.href = link.dataset.learnauditorUrl;
            link.removeAttribute('aria-disabled');
        } else {
            link.removeAttribute('href');
            link.setAttribute('aria-disabled', 'true');
        }
        const description = message || originalDescription;
        if (linkDescription.textContent !== description) linkDescription.textContent = description;
        document.dispatchEvent(new CustomEvent('learnauditor-availability', { detail: { available, message } }));
    }

    void refreshAvailability();
    setInterval(refreshAvailability, 10_000);
    document.addEventListener('visibilitychange', refreshAvailability);
})();
