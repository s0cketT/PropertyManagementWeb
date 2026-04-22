/**
 * Показ формы с заметкой менеджера по клику «Завершить» / «Отменить»
 * (экран списка заявок и экран деталей). Область — [data-finish-scope].
 */
(function () {
    document.addEventListener('click', function (e) {
        var btn = e.target.closest('.js-toggle-finish');
        if (!btn) {
            return;
        }
        e.preventDefault();
        var targetId = btn.getAttribute('data-target-id');
        if (!targetId) {
            return;
        }
        var panel = document.getElementById(targetId);
        if (!panel || !panel.classList.contains('detail-finish-panel')) {
            return;
        }
        var scope = btn.closest('[data-finish-scope]');
        if (!scope) {
            return;
        }
        var opening = panel.hidden;
        scope.querySelectorAll('.detail-finish-panel').forEach(function (p) {
            p.hidden = true;
        });
        if (opening) {
            panel.hidden = false;
        }
    });
})();
