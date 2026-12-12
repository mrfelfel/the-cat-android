/*
 * Gift cards for the wallet's transaction sheet.
 *
 * The page reaches the backend through the native bridge, so it can render a
 * transaction row but cannot turn a gift row into artwork and traits. This
 * helper asks the public gift-card route (/_public/gift/<row>.json) for one
 * rendered card and hands it back to the sheet. No bridge method and no new TL
 * constructor are involved: the gift row id in `gift:<row>:<side>` is the key.
 */
(function () {
    var cache = {};

    function webBase() {
        try {
            var raw = window.CatNative && window.CatNative.state ? window.CatNative.state() : '{}';
            var state = JSON.parse(raw || '{}');
            if (state && typeof state.webBase === 'string' && state.webBase) {
                return state.webBase.replace(/\/+$/, '');
            }
        } catch (ignore) {
        }
        return 'https://cr0.ir';
    }

    function giftRowId(id) {
        var parts = String(id || '').split(':');
        if (parts.length < 2 || parts[0] !== 'gift') {
            return '';
        }
        return parts[1];
    }

    window.__catGift = function (id) {
        var row = giftRowId(id);
        if (!row) {
            return Promise.reject(new Error('not a gift'));
        }
        if (cache[row]) {
            return Promise.resolve(cache[row]);
        }
        var url = webBase() + '/_public/gift/' + encodeURIComponent(row) + '.json';
        return fetch(url, {cache: 'force-cache'}).then(function (response) {
            if (!response.ok) {
                throw new Error('gift card HTTP ' + response.status);
            }
            return response.json();
        }).then(function (card) {
            cache[row] = card;
            return card;
        });
    };

    window.__catRowOpen = function (event, select) {
        if (!event || String(event.id || '').indexOf('gift:') !== 0) {
            select(event);
            return;
        }
        var placeholder = Object.assign({}, event, {
            gift: {html: '<div style="padding:8px;color:#8a8f98;text-align:center">در حال بارگذاری هدیه…</div>'}
        });
        select(placeholder);
        window.__catGift(event.id).then(function (card) {
            select(Object.assign({}, event, {gift: card}));
        }).catch(function () {
            select(event);
        });
    };
})();

/*
 * "My gifts" manager: the list the panel uses to put a gift on resale or take
 * it off. It is plain DOM on purpose — the page is a built bundle, so the gift
 * manager is its own sheet that talks to the same native bridge.
 */
(function () {
    var sheet = null;

    function bridgeCall(method, args) {
        return new Promise(function (resolve, reject) {
            var native = window.CatNative;
            if (!native || typeof native.catCall !== 'function') {
                reject(new Error('no bridge'));
                return;
            }
            var id = (window.__catGiftCallId = (window.__catGiftCallId || 700000000) + 1);
            var previous = window.CatResult;
            window.CatResult = function (callId, ok, json) {
                if (callId === id) {
                    window.CatResult = previous;
                    var data = {};
                    try {
                        data = JSON.parse(json || '{}');
                    } catch (ignore) {
                    }
                    if (ok) {
                        resolve(data);
                    } else {
                        reject(data);
                    }
                    return;
                }
                if (typeof previous === 'function') {
                    previous(callId, ok, json);
                }
            };
            try {
                native.catCall(id, method, JSON.stringify(args || {}));
            } catch (error) {
                window.CatResult = previous;
                reject(error);
            }
        });
    }

    function el(tag, style, text) {
        var node = document.createElement(tag);
        if (style) {
            node.setAttribute('style', style);
        }
        if (text != null) {
            node.textContent = text;
        }
        return node;
    }

    function close() {
        if (sheet && sheet.parentNode) {
            sheet.parentNode.removeChild(sheet);
        }
        sheet = null;
        if (window.CatNative && window.CatNative.sheet) {
            try { window.CatNative.sheet(false); } catch (ignore) {}
        }
    }

    function render(rows) {
        var list = sheet.querySelector('#gift-list');
        list.innerHTML = '';
        if (!rows.length) {
            list.appendChild(el('div', 'padding:18px;text-align:center;color:#8a8f98', 'هدیه‌ای برای فروش نداری.'));
            return;
        }
        rows.forEach(function (gift) {
            var row = el('div', 'display:flex;flex-direction:column;gap:8px;padding:12px;border-radius:16px;background:rgba(127,127,127,.10);margin-bottom:10px');
            var head = el('div', 'display:flex;justify-content:space-between;align-items:center;gap:8px');
            head.appendChild(el('b', 'font-size:13.5px', gift.title || ('هدیه ' + (gift.giftId || ''))));
            if (gift.canResell > 0) {
                head.appendChild(el('span', 'font-size:11px;color:#8a8f98', 'قابل فروش'));
            }
            row.appendChild(head);
            row.appendChild(el('span', 'font-size:11px;color:#8a8f98;direction:ltr;text-align:start',
                (gift.stars ? gift.stars + ' ⭐' : '') + (gift.convertStars ? ' · ' + gift.convertStars + ' ⭐ تبدیل' : '')));

            if (gift.canResell > 0) {
                var controls = el('div', 'display:flex;gap:8px;align-items:center');
                var input = el('input', 'flex:1;direction:ltr;text-align:center;padding:8px;border-radius:10px;border:1px solid rgba(127,127,127,.35);background:transparent;color:inherit');
                input.type = 'number';
                input.min = '1';
                input.placeholder = 'قیمت به ستاره';
                input.setAttribute('inputmode', 'numeric');
                controls.appendChild(input);
                var submit = el('button', 'padding:8px 14px;border:0;border-radius:10px;background:#3a7bfd;color:#fff', 'فروش');
                submit.onclick = function () {
                    var price = Math.floor(Number(input.value) || 0);
                    if (price <= 0) {
                        alert('قیمت را وارد کن');
                        return;
                    }
                    submit.disabled = true;
                    bridgeCall('setGiftPrice', { msgId: gift.msgId, stars: price }).then(function () {
                        submit.textContent = 'ثبت شد';
                        input.value = '';
                    }).catch(function (error) {
                        submit.disabled = false;
                        alert((error && error.message) || 'ثبت نشد');
                    });
                };
                controls.appendChild(submit);
                row.appendChild(controls);
            } else {
                row.appendChild(el('span', 'font-size:11px;color:#8a8f98', 'هنوز برای فروش باز نشده'));
            }
            list.appendChild(row);
        });
    }

    function load() {
        bridgeCall('myGifts', { limit: 50 }).then(function (page) {
            render((page && page.items) || []);
        }).catch(function () {
            render([]);
        });
    }

    window.catOpenGifts = function () {
        if (sheet) {
            return;
        }
        sheet = el('div', 'position:fixed;inset:0;z-index:99999;background:rgba(0,0,0,.55);display:flex;align-items:flex-end');
        var panel = el('div', 'width:100%;max-height:80vh;overflow:auto;background:#15181d;color:#eef;border-radius:20px 20px 0 0;padding:16px 14px calc(20px + env(safe-area-inset-bottom));font-family:inherit');
        var head = el('div', 'display:flex;justify-content:space-between;align-items:center;margin-bottom:12px');
        head.appendChild(el('b', 'font-size:15px', 'هدیه‌های من'));
        var closeButton = el('button', 'border:0;background:transparent;color:#8a8f98;font-size:13px', 'بستن');
        closeButton.onclick = close;
        head.appendChild(closeButton);
        panel.appendChild(head);
        var list = el('div', '');
        list.id = 'gift-list';
        list.appendChild(el('div', 'padding:18px;text-align:center;color:#8a8f98', 'در حال بارگذاری…'));
        panel.appendChild(list);
        sheet.appendChild(panel);
        sheet.onclick = function (event) {
            if (event.target === sheet) {
                close();
            }
        };
        document.body.appendChild(sheet);
        if (window.CatNative && window.CatNative.sheet) {
            try { window.CatNative.sheet(true); } catch (ignore) {}
        }
        load();
    };
})();
