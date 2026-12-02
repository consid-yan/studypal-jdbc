document.addEventListener("DOMContentLoaded", function () {
    document.querySelectorAll("[data-confirm]").forEach(function (element) {
        element.addEventListener("click", function (event) {
            const message = element.getAttribute("data-confirm");
            if (message && !window.confirm(message)) {
                event.preventDefault();
            }
        });
    });

    document.querySelectorAll("form[data-loading-message]").forEach(function (form) {
        const button = form.querySelector("button[type='submit']");
        const status = form.querySelector("[data-loading-status]");
        form.addEventListener("submit", function (event) {
            if (button.disabled) {
                event.preventDefault();
                return;
            }
            button.disabled = true;
            status.textContent = form.dataset.loadingMessage;
        });
        window.addEventListener("pageshow", function () {
            button.disabled = false;
            status.textContent = "";
        });
    });
});
