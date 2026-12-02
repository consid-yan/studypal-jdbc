document.addEventListener("DOMContentLoaded", function () {
    document.querySelectorAll("[data-confirm]").forEach(function (element) {
        element.addEventListener("click", function (event) {
            var message = element.getAttribute("data-confirm");
            if (message && !window.confirm(message)) {
                event.preventDefault();
            }
        });
    });

    document.querySelectorAll("form[data-loading-message]").forEach(function (form) {
        var button = form.querySelector("button[type='submit']");
        var status = form.querySelector("[data-loading-status]");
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
