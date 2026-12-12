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
})();

/*
 * "My gifts" manager: the list the panel uses to put a gift on resale or take
 * it off. It is plain DOM on purpose — the page is a built bundle, so the gift
 * manager is its own sheet that talks to the same native bridge.
 */
(function () {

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

    function render(rows, list) {
        if (!list) {
            return;
        }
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

    /* ── one sheet for every detail and confirmation ─────────────────── */

    var activeSheet = null;

    function nativeSheet(open) {
        if (window.CatNative && window.CatNative.sheet) {
            try { window.CatNative.sheet(open); } catch (ignore) {}
        }
    }

    function closeAny() {
        if (activeSheet && activeSheet.parentNode) {
            activeSheet.parentNode.removeChild(activeSheet);
        }
        activeSheet = null;
        nativeSheet(false);
    }

    /**
     * catSheet renders the one dialog component the page uses: a bottom sheet
     * above everything, with the native floating bar stepped aside while it is
     * open. Every detail and every confirmation goes through it so they cannot
     * drift apart.
     */
    window.catSheet = function (options) {
        closeAny();
        var opts = options || {};
        activeSheet = el('div', 'position:fixed;inset:0;z-index:99999;background:rgba(0,0,0,.55);display:flex;align-items:flex-end');
        var panel = el('div', 'width:100%;max-height:82vh;overflow:auto;background:#15181d;color:#eef;border-radius:20px 20px 0 0;padding:16px 14px calc(20px + var(--san,0px));font-family:inherit');
        var head = el('div', 'display:flex;justify-content:space-between;align-items:center;margin-bottom:12px');
        head.appendChild(el('b', 'font-size:15px', opts.title || ''));
        var closeButton = el('button', 'border:0;background:transparent;color:#8a8f98;font-size:13px', 'بستن');
        closeButton.onclick = function () {
            closeAny();
            if (typeof opts.onClose === 'function') {
                opts.onClose();
            }
        };
        head.appendChild(closeButton);
        panel.appendChild(head);
        var body = el('div', '');
        panel.appendChild(body);
        if (typeof opts.render === 'function') {
            opts.render(body);
        }
        activeSheet.appendChild(panel);
        activeSheet.onclick = function (event) {
            if (event.target === activeSheet) {
                closeAny();
            }
        };
        document.body.appendChild(activeSheet);
        nativeSheet(true);
        return body;
    };

    /** detailLine is one label/value row of a detail sheet. */
    function detailLine(parent, label, value) {
        if (value == null || value === '') {
            return;
        }
        var row = el('div', 'display:flex;justify-content:space-between;gap:10px;padding:7px 0;border-bottom:1px solid rgba(127,127,127,.14)');
        row.appendChild(el('span', 'color:#8a8f98;font-size:12px', label));
        var val = el('b', 'font-size:12.5px;direction:ltr;text-align:start;max-width:62%;overflow-wrap:anywhere', String(value));
        row.appendChild(val);
        parent.appendChild(row);
    }

    function rowUnit(id) {
        var value = String(id || '');
        if (value.indexOf('stars:') === 0) {
            return { unit: '⭐', amount: function (n) { return String(n); } };
        }
        if (value.indexOf('gift:') === 0) {
            return { unit: '', amount: function () { return ''; } };
        }
        return { unit: 'تومو', amount: function (n) { return String(Math.trunc(n / 1e9)) + (n % 1e9 ? '.' + String(Math.round((n % 1e9) / 1e6)).padStart(3, '0').replace(/0+$/, '') : ''); } };
    }

    /**
     * catOpenTx is the wallet row's detail sheet. It is the same component as a
     * confirmation: a header, label/value lines, and one action row.
     */
    window.catOpenTx = function (row) {
        if (!row) {
            return;
        }
        var id = String(row.id || '');
        var unit = rowUnit(id);
        var amount = unit.amount(Math.abs(Number(row.amount) || 0));
        var signed = (row.incoming ? '+' : '−') + amount;
        var body = window.catSheet({ title: 'جزئیات تراکنش' });
        var hero = el('div', 'display:flex;flex-direction:column;align-items:center;gap:4px;padding:6px 0 14px;text-align:center');
        hero.appendChild(el('b', 'font-size:22px;color:' + (row.incoming ? '#6ee7a8' : '#f28b82'), signed + (unit.unit ? ' ' + unit.unit : '')));
        hero.appendChild(el('span', 'font-size:11.5px;color:#8a8f98', row.incoming ? 'ورودی' : 'خروجی'));
        body.appendChild(hero);
        detailLine(body, 'تاریخ', row.date ? new Intl.DateTimeFormat('fa-IR', {dateStyle: 'short', timeStyle: 'short'}).format(new Date(Number(row.date) * 1000)) : '');
        var peer = row.peerUsername ? '@' + row.peerUsername : (row.peerName || row.address || '—');
        detailLine(body, 'طرف حساب', peer);
        detailLine(body, 'یادداشت', row.comment);
        detailLine(body, 'شناسهٔ داخلی', id);
        detailLine(body, 'هش تراکنش', row.txHash);

        if (id.indexOf('gift:') === 0) {
            var giftBox = el('div', 'margin-top:12px');
            giftBox.appendChild(el('div', 'padding:10px;text-align:center;color:#8a8f98;font-size:12px', 'در حال بارگذاری هدیه…'));
            body.appendChild(giftBox);
            window.__catGift(id).then(function (card) {
                giftBox.innerHTML = card && card.html ? card.html : '';
                var act = el('div', 'display:flex;gap:8px;margin-top:12px');
                var sell = el('button', 'flex:1;padding:10px;border:0;border-radius:12px;background:#3a7bfd;color:#fff', 'فروش هدیه');
                sell.onclick = function () {
                    closeAny();
                    if (window.catOpenGifts) {
                        window.catOpenGifts();
                    }
                };
                act.appendChild(sell);
                giftBox.appendChild(act);
            }).catch(function () {
                giftBox.innerHTML = '';
            });
        }
    };

    window.catOpenGifts = function () {
        var body = window.catSheet({ title: 'هدیه‌های من' });
        var list = el('div', '');
        list.appendChild(el('div', 'padding:18px;text-align:center;color:#8a8f98', 'در حال بارگذاری…'));
        body.appendChild(list);
        bridgeCall('myGifts', { limit: 50 }).then(function (page) {
            render((page && page.items) || [], list);
        }).catch(function () {
            render([], list);
        });
    };

    /* ── Tomo: transfer and receive, one state machine each ──────────── */

    function asText(value) {
        return value == null ? '' : String(value);
    }

    function asNumber(value) {
        var n = Number(value);
        return isFinite(n) ? n : 0;
    }

    function errorMessage(error, fallback) {
        if (error && typeof error === 'object') {
            if (error.message) {
                return String(error.message);
            }
            if (error.code) {
                return String(error.code);
            }
        }
        return fallback;
    }

    function tomoToNano(text) {
        var clean = asText(text).replace(/[۰-۹]/g, function (d) {
            return String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d));
        }).replace(/[,\s٬]/g, '');
        if (!/^\d+(\.\d{1,9})?$/.test(clean)) {
            return 0;
        }
        var parts = clean.split('.');
        var fraction = (parts[1] || '') + '000000000';
        return Number(parts[0]) * 1e9 + Number(fraction.slice(0, 9));
    }

    function field(parent, label, input) {
        var wrap = el('div', 'margin-bottom:12px');
        wrap.appendChild(el('div', 'font-size:12px;color:#8a8f98;margin-bottom:6px', label));
        wrap.appendChild(input);
        parent.appendChild(wrap);
        return wrap;
    }

    function inputBox(placeholder, type) {
        var input = el('input', 'width:100%;box-sizing:border-box;padding:10px;border-radius:12px;border:1px solid rgba(127,127,127,.35);background:transparent;color:inherit;font-size:14px');
        input.type = type || 'text';
        input.placeholder = placeholder;
        return input;
    }

    window.catTransfer = function () {
        var body = window.catSheet({ title: 'انتقال تومو' });
        var to = inputBox('گیرنده: @username یا شناسهٔ عددی');
        var amount = inputBox('مبلغ به تومو', 'text');
        var note = inputBox('یادداشت (اختیاری)');
        field(body, 'گیرنده', to);
        var preview = el('div', 'margin:-6px 0 12px;font-size:12px;color:#8a8f98;min-height:18px', '');
        body.appendChild(preview);
        var lookupTimer = 0;
        var resolved = null;
        to.addEventListener('input', function () {
            resolved = null;
            preview.textContent = '';
            preview.style.color = '#8a8f98';
            window.clearTimeout(lookupTimer);
            var value = asText(to.value).trim();
            if (value.length < 2) {
                return;
            }
            lookupTimer = window.setTimeout(function () {
                if (/^\d+$/.test(value)) {
                    bridgeCall('resolveUser', { userId: Number(value) }).then(function (user) {
                        if (!user || !user.id) {
                            preview.textContent = 'کاربری با این شناسه پیدا نشد';
                            preview.style.color = '#f28b82';
                            return;
                        }
                        resolved = '@' + asText(user.username);
                        preview.style.color = '#6ee7a8';
                        preview.textContent = 'می‌رود به: ' + asText(user.name) + (user.username ? ' (@' + asText(user.username) + ')' : '');
                        to.value = asText(user.username) ? '@' + asText(user.username) : asText(user.id);
                    }).catch(function () {
                        preview.textContent = 'کاربری با این شناسه پیدا نشد';
                        preview.style.color = '#f28b82';
                    });
                    return;
                }
                bridgeCall('searchPeers', { q: value.replace(/^@/, ''), limit: 5 }).then(function (page) {
                    var items = (page && page.items) || [];
                    if (!items.length) {
                        preview.textContent = 'کاربری پیدا نشد';
                        preview.style.color = '#f28b82';
                        return;
                    }
                    preview.style.color = '#8a8f98';
                    preview.innerHTML = '';
                    items.slice(0, 4).forEach(function (user) {
                        var pick = el('button', 'display:flex;align-items:center;gap:8px;width:100%;text-align:start;border:0;background:transparent;color:inherit;padding:6px 0;font-size:12.5px', '');
                        var avatar = el('img', 'width:26px;height:26px;border-radius:50%;background:rgba(127,127,127,.2);flex:0 0 auto');
                        avatar.alt = '';
                        if (user.photo) {
                            bridgeCall('avatar', { userId: asNumber(user.id) }).then(function (data) {
                                if (data && data.dataUrl) {
                                    avatar.src = data.dataUrl;
                                }
                            }).catch(function () {
                            });
                        }
                        pick.appendChild(avatar);
                        pick.appendChild(el('span', '', asText(user.name) + (user.username ? ' (@' + asText(user.username) + ')' : '')));
                        pick.onclick = function () {
                            to.value = asText(user.username) ? '@' + asText(user.username) : asText(user.id);
                            resolved = to.value;
                            preview.style.color = '#6ee7a8';
                            preview.textContent = 'می‌رود به: ' + asText(user.name) + (user.username ? ' (@' + asText(user.username) + ')' : '');
                        };
                        preview.appendChild(pick);
                    });
                }).catch(function () {
                    preview.textContent = 'جست‌وجو انجام نشد';
                    preview.style.color = '#f28b82';
                });
            }, 350);
        });
        field(body, 'مبلغ', amount);
        field(body, 'یادداشت', note);
        var status = el('div', 'min-height:18px;font-size:12px;color:#f28b82;margin-bottom:10px', '');
        body.appendChild(status);
        var submit = el('button', 'width:100%;padding:12px;border:0;border-radius:14px;background:#3a7bfd;color:#fff;font-size:14px', 'ادامه');
        body.appendChild(submit);
        var busy = false;
        submit.onclick = function () {
            if (busy) {
                return;
            }
            status.textContent = '';
            var recipient = asText(to.value).trim();
            var nano = tomoToNano(amount.value);
            if (!recipient) {
                status.textContent = 'گیرنده را وارد کن';
                return;
            }
            if (nano < 1000000) {
                status.textContent = 'حداقل ۰٫۰۰۱ تومو';
                return;
            }
            if (asText(note.value).length > 128) {
                status.textContent = 'یادداشت حداکثر ۱۲۸ کاراکتر';
                return;
            }
            busy = true;
            submit.textContent = 'در حال ارسال…';
            var payload = { amount: nano, comment: asText(note.value).trim() };
            if (/^\d+$/.test(recipient)) {
                payload.toUserId = Number(recipient);
            } else {
                payload.toUsername = recipient.replace(/^@/, '');
            }
            bridgeCall('transfer', payload).then(function () {
                busy = false;
                submit.textContent = 'ارسال شد';
                status.style.color = '#6ee7a8';
                status.textContent = 'انتقال انجام شد.';
            }).catch(function (error) {
                busy = false;
                submit.textContent = 'ادامه';
                status.style.color = '#f28b82';
                status.textContent = errorMessage(error, 'انتقال انجام نشد');
            });
        };
    };

    window.catReceive = function () {
        var body = window.catSheet({ title: 'دریافت تومو' });
        var box = el('div', 'padding:10px;text-align:center;color:#8a8f98;font-size:12px', 'در حال بارگذاری…');
        body.appendChild(box);
        bridgeCall('wallet', {}).then(function (wallet) {
            box.innerHTML = '';
            var address = asText(wallet && wallet.address);
            if (!address) {
                box.textContent = 'کیف پولت هنوز ساخته نشده';
                return;
            }
            var code = el('div', 'direction:ltr;word-break:break-all;padding:12px;border-radius:12px;background:rgba(127,127,127,.12);font-size:12px;margin-bottom:12px;text-align:center', address);
            body.appendChild(code);
            var copy = el('button', 'width:100%;padding:12px;border:0;border-radius:14px;background:#3a7bfd;color:#fff', 'کپی آدرس');
            copy.onclick = function () {
                try {
                    var area = document.createElement('textarea');
                    area.value = address;
                    document.body.appendChild(area);
                    area.select();
                    document.execCommand('copy');
                    document.body.removeChild(area);
                    copy.textContent = 'کپی شد';
                } catch (error) {
                    copy.textContent = 'کپی نشد';
                }
            };
            body.appendChild(copy);
        }).catch(function (error) {
            box.textContent = errorMessage(error, 'آدرس کیف پول در دسترس نیست');
        });
    };

})();

/*
 * Layout guard for every sheet.
 *
 * The page's own sheet reserves `--sab`, which the client makes smaller while
 * a sheet is open (the floating bar slides away), and the WebView's own
 * `env(safe-area-inset-bottom)` is not reliable. The rules below win on
 * specificity and count the navigation inset once, so a sheet's buttons sit
 * above the gesture bar instead of under it.
 */
(function () {
    function inject() {
        if (document.getElementById('cat-layout-fix')) {
            return;
        }
        var style = document.createElement('style');
        style.id = 'cat-layout-fix';
        style.textContent = [
            'html body{padding-bottom:calc(96px + var(--san,0px)) !important}',
            'html body #ov{padding-bottom:var(--san,0px) !important}',
            'html body #sheet{margin-bottom:0 !important;padding-bottom:calc(30px + var(--san,0px)) !important}',
            'html body .sheet{padding-bottom:calc(30px + var(--san,0px)) !important}',
            'html body #sheet .acts{margin-bottom:0 !important}'
        ].join('');
        document.head.appendChild(style);
    }
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', function () { setTimeout(inject, 0); });
    } else {
        setTimeout(inject, 0);
    }
})();

/*
 * Last-good cache for the page's boot data.
 *
 * The profile and the home document arrive whenever the app gets around to
 * pushing them, so a page that opens first sat on its spinner and sometimes
 * never painted. Every good answer is kept in the WebView's own storage and
 * replayed on the next open; a live push always overwrites it.
 */
(function () {
    function remember(key, value) {
        try {
            localStorage.setItem(key, JSON.stringify(value));
        } catch (ignore) {
        }
    }

    function recall(key) {
        try {
            var raw = localStorage.getItem(key);
            return raw ? JSON.parse(raw) : null;
        } catch (ignore) {
            return null;
        }
    }

    function wrap() {
        if (window.__catBootCache) {
            return;
        }
        window.__catBootCache = true;
        var applyConfig = window.CatApplyConfig;
        if (typeof applyConfig === 'function') {
            window.CatApplyConfig = function (config) {
                if (config && typeof config === 'object' && Object.keys(config).length) {
                    remember('cat.homeConfig', config);
                }
                return applyConfig.apply(this, arguments);
            };
        }
        var applyState = window.CatApplyState;
        if (typeof applyState === 'function') {
            window.CatApplyState = function (state) {
                if (state && typeof state === 'object' && state.authed) {
                    remember('cat.state', state);
                }
                return applyState.apply(this, arguments);
            };
        }
    }

    function replay() {
        var liveState = {};
        try {
            liveState = JSON.parse((window.CatNative && window.CatNative.state && window.CatNative.state()) || '{}');
        } catch (ignore) {
            liveState = {};
        }
        if (!liveState || !liveState.authed) {
            var cachedState = recall('cat.state');
            if (cachedState && typeof window.CatApplyState === 'function') {
                window.CatApplyState(cachedState);
            }
        }
        var cachedConfig = recall('cat.homeConfig');
        if (cachedConfig && typeof window.CatApplyConfig === 'function') {
            window.CatApplyConfig(cachedConfig);
        }
    }

    setTimeout(wrap, 0);
    setTimeout(replay, 60);
})();
