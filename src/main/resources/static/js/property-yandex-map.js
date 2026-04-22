/**
 * Карта объекта: метка с подсказкой и балуном.
 * div#yandex-map: data-lat, data-lon (WGS84), data-map-label (адрес одной строкой).
 * JS API 2.1: [широта, долгота].
 */
(function () {
    'use strict';

    function parseCoord(raw) {
        if (raw == null || raw === '') {
            return NaN;
        }
        var s = String(raw).trim().replace(',', '.');
        return parseFloat(s);
    }

    function init() {
        var el = document.getElementById('yandex-map');
        if (!el || typeof ymaps === 'undefined') {
            return;
        }
        var lat = parseCoord(el.getAttribute('data-lat'));
        var lon = parseCoord(el.getAttribute('data-lon'));
        if (isNaN(lat) || isNaN(lon)) {
            return;
        }
        var center = [lat, lon];
        var label = el.getAttribute('data-map-label');
        if (label) {
            label = label.trim();
        }
        if (!label) {
            label = 'Объект';
        }

        ymaps.ready(function () {
            var map = new ymaps.Map('yandex-map', {
                center: center,
                zoom: 17,
                controls: ['zoomControl', 'fullscreenControl']
            });

            map.geoObjects.add(
                new ymaps.Placemark(
                    center,
                    {
                        hintContent: label,
                        balloonContentHeader: 'Адрес',
                        balloonContentBody:
                            '<div style="max-width:280px;line-height:1.45">' +
                            escapeHtml(label) +
                            '</div>'
                    },
                    {preset: 'islands#blueDotIcon'}
                )
            );
        });
    }

    function escapeHtml(s) {
        return String(s)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;');
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
