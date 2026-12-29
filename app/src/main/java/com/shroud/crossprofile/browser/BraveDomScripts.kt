package com.shroud.crossprofile.browser

import com.shroud.crossprofile.core.model.SearchEngine

/**
 * JavaScript probes executed inside the embedded search WebView (Brave Search OR Google Search) to:
 * 1. Accurately distinguish a bot-detection/CAPTCHA/consent/interstitial page from real results.
 * 2. Scrape the ENTIRE rendered search results webpage in place WITHOUT scrolling down,
 *    including deep Shadow DOM traversal, redirect unwrapping, breadcrumb `<cite>` recovery,
 *    and inline `<script>` hydration blob URL decoding for Google Search.
 */
object BraveDomScripts {

    /**
     * Returns full current DOM HTML (JSON-encoded string via evaluateJavascript).
     */
    const val CAPTURE_HTML_JS = "(function(){ return document.documentElement ? document.documentElement.outerHTML : ''; })();"

    /**
     * Fast lightweight state probe executed BEFORE full scraping and during verification waits.
     * Supports BOTH Brave Search and Google Search:
     * - a bot-detection / CAPTCHA / Google `/sorry/` / cookie consent page (`hasCaptcha = true`),
     * - still loading / redirecting (`isResultsUrl = false` or `genuineResultCount == 0`), or
     * - a genuinely loaded search results page ready to scrape!
     */
    fun buildPageStateProbeJs(): String = """
        (function() {
            try {
                var url = String(window.location.href || '');
                var title = String(document.title || '').trim();
                var body = document.body;
                // Read ONLY visible rendered text (never textContent, which pulls <noscript> enablejs stubs!)
                var bodyText = body ? String(body.innerText || '').trim() : '';
                var lowerUrl = url.toLowerCase();
                var lowerTitle = title.toLowerCase();
                var lowerText = bodyText.toLowerCase().slice(0, 3500);
                var isGoogle = lowerUrl.indexOf('google.') !== -1;

                var captchaReason = '';
                var isUrlCaptcha = false;
                var urlMarkers = [
                    '/captcha', '/challenge', '/verify', '/bot-check', '/botcheck',
                    '/security-check', '/pow', 'captcha_id=', 'sliderchallenge',
                    '/sorry/', '/sorry?', 'consent.google.', '/httpservice/retry/enablejs'
                ];
                for (var u = 0; u < urlMarkers.length; u++) {
                    if (lowerUrl.indexOf(urlMarkers[u]) !== -1) {
                        captchaReason = 'Verification/consent URL (' + urlMarkers[u] + ')';
                        isUrlCaptcha = true;
                        break;
                    }
                }

                function unwrapGoogle(href) {
                    if (!href) return '';
                    var s = String(href).trim();
                    if (s.indexOf('/url?') === 0) s = 'https://www.google.com' + s;
                    if (s.toLowerCase().indexOf('google.') !== -1 && s.indexOf('/url?') !== -1) {
                        try {
                            var pu = new URL(s);
                            var target = pu.searchParams.get('q') || pu.searchParams.get('url') || pu.searchParams.get('adurl');
                            if (target && /^https?:\/\//i.test(target)) return target;
                        } catch (e) {}
                    }
                    return s;
                }

                function isGoogleOrganicGoto(rawHref) {
                    if (!rawHref) return false;
                    var s = String(rawHref).trim().toLowerCase();
                    return s.indexOf('/goto?url=') === 0 ||
                        (s.indexOf('google.') !== -1 && s.indexOf('/goto?url=') !== -1);
                }

                function isRealExternalResultLink(rawHref) {
                    var href = isGoogle ? unwrapGoogle(rawHref) : rawHref;
                    if (!href) return false;
                    try {
                        var parsed = new URL(href, window.location.origin);
                        if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
                        var h = parsed.hostname.toLowerCase();
                        if (h === 'search.brave.com' || h === 'brave.com' || h.endsWith('.brave.com') ||
                            h.endsWith('.brave.software') || h.endsWith('.bravesoftware.com')) return false;
                        if (h === 'google.com' || h === 'www.google.com' || h === 'm.google.com' ||
                            h.indexOf('.google.') !== -1 || h.endsWith('.gstatic.com') ||
                            h.endsWith('.googleapis.com') || h.endsWith('.googleusercontent.com')) return false;
                        return true;
                    } catch (e) {
                        return false;
                    }
                }

                var resultsContainer = isGoogle
                    ? document.querySelector('#rso, #search, #center_col, #main, main')
                    : document.querySelector('#results, section#results, main #results, [data-type="web"]');
                var containerText = resultsContainer ? String(resultsContainer.innerText || '').trim() : '';

                // Safe cross-WebView result link counter (avoids :has() which throws on older WebViews!)
                var genuineResultCount = 0;
                var seen = {};
                var anchors = document.querySelectorAll('a[href], a[data-surl], a[data-href], a[data-rw]');
                for (var a = 0; a < anchors.length; a++) {
                    var el = anchors[a];
                    var rawAttr = el.getAttribute('href') || '';
                    var candidate = el.getAttribute('data-surl') || el.getAttribute('data-href') || el.getAttribute('data-rw') || rawAttr || el.href || '';
                    if (isRealExternalResultLink(candidate)) {
                        var clean = (isGoogle ? unwrapGoogle(candidate) : candidate).toLowerCase().split('#')[0].replace(/\/+$/, '');
                        if (!seen[clean]) {
                            seen[clean] = true;
                            genuineResultCount++;
                        }
                    } else if (isGoogle && (isGoogleOrganicGoto(rawAttr) || isGoogleOrganicGoto(candidate))) {
                        var gotoKey = (rawAttr || candidate).split('&')[0];
                        if (!seen[gotoKey]) {
                            seen[gotoKey] = true;
                            genuineResultCount++;
                        }
                    }
                }
                if (isGoogle && genuineResultCount === 0) {
                    var googleHeadings = document.querySelectorAll('#rso [role="heading"], #rso h3, [data-snf="GuLy6c"]');
                    genuineResultCount = googleHeadings.length;
                }

                // Detect Google's ~94 KB SearchGuard JS bootstrap stub before flagging any CAPTCHA
                var isSearchGuardLoading = isGoogle && !isUrlCaptcha && genuineResultCount === 0 &&
                    (lowerTitle === 'google search' || bodyText.length < 220);

                // Only flag widget/text CAPTCHA markers when NOT already displaying real search results
                // and NOT in the transient SearchGuard JS bootstrap state
                if (!captchaReason && genuineResultCount === 0 && !isSearchGuardLoading) {
                    if (
                        lowerTitle.indexOf('captcha') !== -1 ||
                        lowerTitle.indexOf('just a moment') !== -1 ||
                        lowerTitle.indexOf('security check') !== -1 ||
                        lowerTitle.indexOf('attention required') !== -1 ||
                        lowerTitle.indexOf('before you continue') !== -1 ||
                        (lowerTitle.indexOf('verify') !== -1 && lowerTitle.indexOf('human') !== -1)
                    ) {
                        captchaReason = 'Verification title: ' + title;
                    }
                }
                if (!captchaReason && genuineResultCount === 0 && !isSearchGuardLoading) {
                    var widgets = document.querySelectorAll(
                        'form#captcha-form, form[action*="/sorry/"], iframe[src*="recaptcha/api2/anchor"], ' +
                        'iframe[src*="turnstile"], iframe[src*="hcaptcha"], ' +
                        '.cf-turnstile, div.h-captcha, div.g-recaptcha, ' +
                        '[class*="slider-challenge" i], #challenge-running, #challenge-stage'
                    );
                    for (var w = 0; w < widgets.length; w++) {
                        var wn = widgets[w];
                        var tag = (wn.tagName || '').toLowerCase();
                        if (tag === 'form') {
                            captchaReason = 'Verification form detected in DOM';
                            break;
                        }
                        var rect = wn.getBoundingClientRect ? wn.getBoundingClientRect() : null;
                        if (rect && rect.width > 0 && rect.height > 0) {
                            captchaReason = 'Visible verification widget detected in DOM';
                            break;
                        }
                    }
                }
                if (!captchaReason && genuineResultCount === 0 && !isSearchGuardLoading) {
                    var textMarkers = [
                        'verify you are human', 'human verification', 'slide to verify', 'slider challenge',
                        'drag the slider', 'fit the puzzle', 'complete the security check', 'checking your browser',
                        'please wait while we verify', 'unusual traffic', 'our systems have detected unusual traffic',
                        'automated requests', 'are you a robot', 'bot protection', 'bot detection',
                        'proof of work', 'just a moment', 'attention required', 'one more step',
                        'access denied', 'request blocked', 'confirm you are human',
                        'verify you\'re not a robot', 'robot check', 'security check',
                        'before you continue to google', 'having trouble accessing google search'
                    ];
                    for (var t = 0; t < textMarkers.length; t++) {
                        if (lowerText.indexOf(textMarkers[t]) !== -1) {
                            captchaReason = 'Verification text: ' + textMarkers[t];
                            break;
                        }
                    }
                }

                var isBraveResultsUrl = lowerUrl.indexOf('search.brave.com/search') !== -1 &&
                    (lowerUrl.indexOf('?q=') !== -1 || lowerUrl.indexOf('&q=') !== -1) &&
                    !isUrlCaptcha && !captchaReason;
                var isGoogleResultsUrl = isGoogle && lowerUrl.indexOf('/search') !== -1 &&
                    (lowerUrl.indexOf('?q=') !== -1 || lowerUrl.indexOf('&q=') !== -1) &&
                    !isUrlCaptcha && !captchaReason;
                var isResultsUrl = isBraveResultsUrl || isGoogleResultsUrl;

                return JSON.stringify({
                    url: url,
                    pageTitle: title,
                    readyState: String(document.readyState || ''),
                    hasCaptcha: captchaReason.length > 0,
                    captchaReason: captchaReason,
                    isSearchGuardLoading: isSearchGuardLoading,
                    isResultsUrl: isResultsUrl,
                    hasResultsContainer: !!resultsContainer && containerText.length >= 120,
                    genuineResultCount: genuineResultCount,
                    resultsContainerTextLength: containerText.length,
                    visibleTextLength: bodyText.length
                });
            } catch (err) {
                return JSON.stringify({
                    url: String(window.location.href || ''),
                    pageTitle: String(document.title || ''),
                    readyState: 'error',
                    hasCaptcha: false,
                    captchaReason: '',
                    isSearchGuardLoading: false,
                    isResultsUrl: false,
                    hasResultsContainer: false,
                    genuineResultCount: 0,
                    resultsContainerTextLength: 0,
                    visibleTextLength: 0
                });
            }
        })();
    """.trimIndent()

    fun buildExtractorJsForEngine(engine: SearchEngine, targetHostKeyword: String): String =
        when (engine) {
            SearchEngine.GOOGLE -> buildGoogleRenderedDomExtractorJs(targetHostKeyword)
            SearchEngine.BRAVE -> buildRenderedDomExtractorJs(targetHostKeyword)
        }

    /**
     * Deep multi-layer Google Search extractor (no scrolling!):
     * 1. Recursively traverses both regular DOM and open Shadow DOM trees.
     * 2. Unwraps Google `/url?q=...`, `/url?url=...`, `data-surl`, `data-href`, and `ping` redirects.
     * 3. Uses semantic `a` + `h3` / `[role="heading"]` detection (resilient to obfuscated class renames)
     *    plus Knowledge Graph (`#rhs`) and structured result cards (`#rso > div`, `div.MjjYud`, `div.g`).
     * 4. Reconstructs Instagram/Facebook URLs from `<cite>` breadcrumb trails when anchors are obfuscated.
     * 5. Decodes plain, JSON-escaped (`\/`, `\u002f`, `\u003d`), and URL-encoded (`%3A%2F%2F`)
     *    social profile URLs hidden inside inline `<script>` hydration payloads (`AF_initDataCallback`,
     *    `google.pmc`, `WIZ_global_data`, etc.).
     * 6. Collects complete visible text, meta tags, and JSON-LD.
     */
    fun buildGoogleRenderedDomExtractorJs(targetHostKeyword: String): String = """
        (function() {
            try {
                var url = String(window.location.href || '');
                var title = String(document.title || '').trim();
                var searchRoot = document.querySelector('#search, #rso, #center_col');
                var body = document.body;
                var rawInnerText = body ? String(body.innerText || '') : '';
                var rawSearchText = searchRoot ? String(searchRoot.innerText || '') : '';
                var bodyText = (rawSearchText.trim().length >= 200 ? rawSearchText + '\n\n' + rawInnerText : rawInnerText)
                    .replace(/[ \t]+\n/g, '\n')
                    .replace(/\n{3,}/g, '\n\n')
                    .trim();

                var isGlobalMode = '$targetHostKeyword' === '*' || '$targetHostKeyword' === '';
                var platformLabel = isGlobalMode ? '' : ('$targetHostKeyword'.indexOf('instagram') !== -1 ? 'instagram' : 'facebook');
                var globalSocialHosts = [
                    'instagram.com', 'facebook.com', 'youtube.com', 'tiktok.com', 'x.com', 'twitter.com',
                    'threads.net', 'threads.com', 'snapchat.com', 'linkedin.com', 'reddit.com', 'twitch.tv',
                    't.me', 'bsky.app', 'github.com', 'pinterest.com', 'open.spotify.com', 'imdb.com',
                    'linktr.ee', 'beacons.ai', 'carrd.co', 'bento.me', 'wikipedia.org'
                ];
                function isSocialTargetUrl(u) {
                    var lu = String(u || '').toLowerCase();
                    if (!isGlobalMode) return lu.indexOf('$targetHostKeyword') !== -1;
                    for (var gs = 0; gs < globalSocialHosts.length; gs++) {
                        if (lu.indexOf(globalSocialHosts[gs]) !== -1) return true;
                    }
                    return false;
                }
                var reservedHandles = {
                    'p': 1, 'reel': 1, 'reels': 1, 'explore': 1, 'login': 1, 'signup': 1,
                    'pages': 1, 'page': 1, 'groups': 1, 'group': 1, 'watch': 1, 'share': 1,
                    'photos': 1, 'photo': 1, 'videos': 1, 'video': 1, 'posts': 1, 'post': 1,
                    'stories': 1, 'story': 1, 'home': 1, 'official': 1, 'profile': 1,
                    'facebook': 1, 'instagram': 1, 'embed': 1, 'about': 1, 'help': 1
                };

                var lowerUrl = url.toLowerCase();
                var lowerTitle = title.toLowerCase();
                var lowerText = bodyText.toLowerCase().slice(0, 3500);

                var captchaReason = '';
                var isUrlCaptcha = lowerUrl.indexOf('/sorry/') !== -1 ||
                    lowerUrl.indexOf('/sorry?') !== -1 ||
                    lowerUrl.indexOf('consent.google.') !== -1 ||
                    lowerUrl.indexOf('/httpservice/retry/enablejs') !== -1;
                if (isUrlCaptcha) {
                    captchaReason = 'Google verification/consent redirect detected';
                }

                function unwrapUrl(raw) {
                    if (!raw) return '';
                    var s = String(raw).trim();
                    if (s.indexOf('/url?') === 0) s = 'https://www.google.com' + s;
                    if (s.toLowerCase().indexOf('google.') !== -1 && s.indexOf('/url?') !== -1) {
                        try {
                            var u = new URL(s);
                            var target = u.searchParams.get('q') || u.searchParams.get('url') || u.searchParams.get('adurl');
                            if (target && /^https?:\/\//i.test(target)) return target;
                        } catch (e) {}
                    }
                    return s;
                }

                function isOutbound(rawHref) {
                    var href = unwrapUrl(rawHref);
                    if (!href) return false;
                    try {
                        var u = new URL(href, window.location.origin);
                        if (u.protocol !== 'http:' && u.protocol !== 'https:') return false;
                        var h = u.hostname.toLowerCase();
                        if (h === 'google.com' || h === 'www.google.com' || h === 'm.google.com' ||
                            h.indexOf('.google.') !== -1 || h.endsWith('.gstatic.com') ||
                            h.endsWith('.googleapis.com') || h.endsWith('.googleusercontent.com') ||
                            h === 'schema.org') return false;
                        return true;
                    } catch (e) {
                        return false;
                    }
                }

                function getBestHref(el) {
                    if (!el) return '';
                    var ping = el.getAttribute('ping') || '';
                    var candidates = [
                        el.getAttribute('data-surl'),
                        el.getAttribute('data-href'),
                        el.getAttribute('data-rw'),
                        el.getAttribute('href'),
                        el.href,
                        ping
                    ];
                    for (var i = 0; i < candidates.length; i++) {
                        var unwrapped = unwrapUrl(candidates[i]);
                        if (isOutbound(unwrapped)) return unwrapped;
                    }
                    return '';
                }

                function isGoogleGoto(raw) {
                    if (!raw) return false;
                    var s = String(raw).trim().toLowerCase();
                    return s.indexOf('/goto?url=') === 0 ||
                        (s.indexOf('google.') !== -1 && s.indexOf('/goto?url=') !== -1);
                }

                function synthesizeHandleUrl(sourceHeader, cardTitle, cardSnippet) {
                    var sh = String(sourceHeader || '').replace(/\u00a0/g, ' ').trim();
                    var ct = String(cardTitle || '').replace(/\u00a0/g, ' ').trim();
                    var cs = String(cardSnippet || '').replace(/\u00a0/g, ' ').trim();
                    var combined = (sh + ' ' + ct + ' ' + cs).toLowerCase();
                    if (!isGlobalMode && combined.indexOf(platformLabel) === -1) return '';
                    var activeLabel = platformLabel;
                    var activeHost = '$targetHostKeyword';
                    if (isGlobalMode) {
                        var gm = [
                            ['instagram', 'instagram.com'], ['facebook', 'facebook.com'],
                            ['youtube', 'youtube.com'], ['tiktok', 'tiktok.com'],
                            ['threads', 'threads.net'], ['twitch', 'twitch.tv'],
                            ['github', 'github.com'], ['pinterest', 'pinterest.com']
                        ];
                        for (var gi = 0; gi < gm.length; gi++) {
                            if (combined.indexOf(gm[gi][0]) !== -1) {
                                activeLabel = gm[gi][0];
                                activeHost = gm[gi][1];
                                break;
                            }
                        }
                        if (!activeLabel) return '';
                    }

                    function validHandle(rawH) {
                        var h = String(rawH || '').trim().replace(/[.,;:)\]>]+$/g, '');
                        if (!h || h.length < 2 || h.length > 50) return '';
                        if (h.indexOf('..') !== -1 || h.charAt(h.length - 1) === '.') return '';
                        if (!/^[A-Za-z0-9._-]+$/.test(h)) return '';
                        if (activeLabel === 'facebook' && h.indexOf('_') !== -1) return '';
                        if (reservedHandles[h.toLowerCase()]) return '';
                        var prefix = (activeLabel === 'youtube' || activeLabel === 'tiktok' || activeLabel === 'threads') ? '@' : '';
                        return 'https://www.' + activeHost + '/' + prefix + h + (prefix ? '' : '/');
                    }

                    // 1. @handle in title, header, or snippet
                    var atSources = [ct, sh, cs];
                    for (var i = 0; i < atSources.length; i++) {
                        var m = atSources[i].match(/@([A-Za-z0-9._-]{2,50})/);
                        if (m && m[1]) {
                            var u1 = validHandle(m[1]);
                            if (u1) return u1;
                        }
                    }

                    // 2. "Instagram · <singleToken>" or "Facebook · <singleToken>"
                    var hdrRe = new RegExp(activeLabel + '\\s*[·•\\-–|:›>]\\s*([A-Za-z0-9._-]{2,50})(.*)$', 'i');
                    var hdrSources = [sh, ct];
                    for (var j = 0; j < hdrSources.length; j++) {
                        var hm = hdrSources[j].match(hdrRe);
                        if (hm && hm[1]) {
                            var tail = String(hm[2] || '').trim();
                            if (tail && /^[A-Za-z0-9]/.test(tail) && !/^(embed|photos|videos|reels|posts|official)\b/i.test(tail)) {
                                continue;
                            }
                            var u2 = validHandle(hm[1]);
                            if (u2) return u2;
                        }
                    }

                    // 3. Breadcrumb "instagram.com › handle" / "facebook.com › handle"
                    var crumbRe = new RegExp(activeHost.replace('.', '\\.') + '\\s*[›>»/]\\s*@?([A-Za-z0-9._-]{2,50})', 'i');
                    for (var k = 0; k < atSources.length; k++) {
                        var cm = atSources[k].match(crumbRe);
                        if (cm && cm[1]) {
                            var u3 = validHandle(cm[1]);
                            if (u3) return u3;
                        }
                    }
                    return '';
                }

                // Deep recursive DOM + open Shadow DOM element collector
                function collectElements(root, selector) {
                    var out = [];
                    if (!root || !root.querySelectorAll) return out;
                    var direct = root.querySelectorAll(selector);
                    for (var i = 0; i < direct.length; i++) out.push(direct[i]);
                    var all = root.querySelectorAll('*');
                    for (var j = 0; j < all.length; j++) {
                        if (all[j].shadowRoot) {
                            var inner = collectElements(all[j].shadowRoot, selector);
                            for (var k = 0; k < inner.length; k++) out.push(inner[k]);
                        }
                    }
                    return out;
                }

                var seen = {};
                var results = [];
                var outboundLinks = [];
                var seenLinks = {};

                function pushResult(rawTitle, rawUrl, rawSnippet, section, allowGoogleGoto, forceSocialMatch) {
                    var cleanUrl = unwrapUrl(rawUrl);
                    var isGoto = allowGoogleGoto && isGoogleGoto(cleanUrl);
                    if (isGoto && cleanUrl.indexOf('/goto?url=') === 0) {
                        cleanUrl = window.location.origin + cleanUrl;
                    }
                    if (!isOutbound(cleanUrl) && !isGoto) return;
                    var key = (isGoto ? cleanUrl.split('&')[0] : cleanUrl).toLowerCase().split('#')[0].replace(/\/+$/, '');
                    var cleanTitle = String(rawTitle || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
                    var cleanSnippet = String(rawSnippet || '').replace(/\u00a0/g, ' ').replace(/\s+/g, ' ').trim();
                    if (!seenLinks[key] && !isGoto) {
                        seenLinks[key] = true;
                        outboundLinks.push((cleanTitle ? cleanTitle.slice(0, 120) + ' -> ' : '') + cleanUrl);
                    }
                    if (seen[key]) return;
                    if (cleanTitle.length < 1) cleanTitle = cleanUrl;
                    seen[key] = true;
                    results.push({
                        title: cleanTitle.slice(0, 300),
                        url: cleanUrl,
                        snippet: cleanSnippet.slice(0, 800),
                        section: section || 'web',
                        isSocialMatch: !!forceSocialMatch || isSocialTargetUrl(cleanUrl)
                    });
                }

                // Layer 0: Modern Google Mobile & Desktop Organic Cards (handles encrypted /goto?url= links!)
                var modernCards = collectElements(document, '#rso > div, div.MjjYud, div.tF2Cxc, div.g, div.mnr-c, div.Ww4FFb, div.xpd, div.ezO2md, [data-sokoban-container], [data-hveid], #rhs');
                for (var mc = 0; mc < modernCards.length; mc++) {
                    var cardEl = modernCards[mc];
                    var gotoAnchor = cardEl.querySelector('a[href^="/goto?url="], a[href*="/goto?url="]');
                    var extAnchor = null;
                    var cLinks = cardEl.querySelectorAll('a[href], a[data-surl], a[data-href], a[data-rw], a[ping]');
                    for (var cl = 0; cl < cLinks.length; cl++) {
                        var candidateExt = getBestHref(cLinks[cl]);
                        if (candidateExt) {
                            extAnchor = candidateExt;
                            break;
                        }
                    }
                    var headEl = cardEl.querySelector('h3, [role="heading"], [data-snf="GuLy6c"], .MBeuO, h2');
                    var headingTxt = headEl ? String(headEl.innerText || headEl.textContent || '').replace(/\u00a0/g, ' ').trim() : '';
                    if (!extAnchor && !gotoAnchor && !headingTxt) continue;

                    var srcEl = cardEl.querySelector('[data-snf="dqs64d"], .VuuXrf, .GkAmnd, cite, a.PMDqCb[aria-label]');
                    var sourceHeader = srcEl
                        ? String(srcEl.getAttribute('aria-label') || srcEl.innerText || srcEl.textContent || '').replace(/\u00a0/g, ' ').trim()
                        : '';
                    var metaEl = cardEl.querySelector('[data-snf="X87mVe"], .nC62wb');
                    var metaLine = metaEl ? String(metaEl.innerText || metaEl.textContent || '').replace(/\u00a0/g, ' ').trim() : '';
                    var snEl = cardEl.querySelector('[data-snf="nke7rc"], .VwiC3b, .yXK7lf, [data-sncf], .IsZvec, p');
                    var snTxt = snEl
                        ? String(snEl.innerText || snEl.textContent || '').replace(/\u00a0/g, ' ').trim()
                        : String(cardEl.innerText || '').replace(headingTxt, '').trim();
                    var combinedSnip = [sourceHeader, metaLine, snTxt].filter(Boolean).join(' • ').slice(0, 800);

                    var resolvedUrl = extAnchor || synthesizeHandleUrl(sourceHeader, headingTxt, snTxt);
                    if (resolvedUrl) {
                        var isSoc = isSocialTargetUrl(resolvedUrl);
                        pushResult(headingTxt || sourceHeader || resolvedUrl, resolvedUrl, combinedSnip, isSoc ? 'google_social_card' : 'web', false, isSoc);
                    } else if (gotoAnchor && headingTxt) {
                        var rawGoto = gotoAnchor.getAttribute('href') || '';
                        var mentionsTarget = isGlobalMode ? isSocialTargetUrl(sourceHeader + ' ' + headingTxt) : ((sourceHeader + ' ' + headingTxt).toLowerCase().indexOf(platformLabel) !== -1);
                        pushResult(headingTxt, rawGoto, combinedSnip, mentionsTarget ? 'google_social_goto' : 'google_goto', true, mentionsTarget);
                    }
                }

                // Layer 0B: AI Overview / citation pill links (`a[href^="/goto?url="][aria-label]`)
                var pillAnchors = collectElements(document, 'a[href^="/goto?url="][aria-label], a[href*="/goto?url="][aria-label]');
                for (var pa = 0; pa < pillAnchors.length; pa++) {
                    var pAnc = pillAnchors[pa];
                    var aria = String(pAnc.getAttribute('aria-label') || '').replace(/\u00a0/g, ' ').trim();
                    var synth = synthesizeHandleUrl(aria, aria, '');
                    if (synth) {
                        pushResult(aria, synth, 'Google citation link', 'google_citation_pill', false, true);
                    }
                }

                // Layer 0C: Individual modern Google organic <a href="/goto?url=..."> cards
                // (prevents outer #rso > div wrappers from masking subsequent social cards!)
                var gotoAnchors = collectElements(document, 'a[href^="/goto?url="], a[href*="/goto?url="]');
                for (var ga = 0; ga < gotoAnchors.length; ga++) {
                    var gAnc = gotoAnchors[ga];
                    var gSrcEl = gAnc.querySelector('[data-snf="dqs64d"], .VuuXrf, .GkAmnd, cite');
                    var gSrc = String(gAnc.getAttribute('aria-label') || (gSrcEl ? (gSrcEl.innerText || gSrcEl.textContent) : '') || '').replace(/\u00a0/g, ' ').trim();
                    var gHeadEl = gAnc.querySelector('h3, [role="heading"], [data-snf="GuLy6c"], .MBeuO, h2');
                    var gHead = gHeadEl ? String(gHeadEl.innerText || gHeadEl.textContent || '').replace(/\u00a0/g, ' ').trim() : String(gAnc.innerText || '').replace(/\u00a0/g, ' ').trim();
                    var gMetaEl = gAnc.querySelector('[data-snf="X87mVe"], .nC62wb');
                    var gMeta = gMetaEl ? String(gMetaEl.innerText || gMetaEl.textContent || '').replace(/\u00a0/g, ' ').trim() : '';
                    var gSnipEl = gAnc.querySelector('[data-snf="nke7rc"], .VwiC3b, .yXK7lf, [data-sncf], p');
                    var gSnip = gSnipEl ? String(gSnipEl.innerText || gSnipEl.textContent || '').replace(/\u00a0/g, ' ').trim() : '';
                    var gSynth = synthesizeHandleUrl(gSrc, gHead, gSnip);
                    var gFullSnip = [gSrc, gMeta, gSnip].filter(Boolean).join(' • ').slice(0, 800);
                    if (gSynth) {
                        pushResult(gHead || gSrc || gSynth, gSynth, gFullSnip, 'google_goto_card', false, true);
                    } else if (gHead && gHead.length >= 3) {
                        var gRaw = gAnc.getAttribute('href') || '';
                        var gMentions = isGlobalMode ? isSocialTargetUrl(gSrc + ' ' + gHead) : ((gSrc + ' ' + gHead).toLowerCase().indexOf(platformLabel) !== -1);
                        pushResult(gHead, gRaw, gFullSnip, gMentions ? 'google_social_goto' : 'google_goto', true, gMentions);
                    }
                }

                // Layer 1: Semantic anchor + heading extraction (survives Google CSS class renames!)
                var allAnchors = collectElements(document, 'a[href], a[data-surl], a[data-href], a[data-rw], a[ping]');
                for (var a = 0; a < allAnchors.length; a++) {
                    var anchor = allAnchors[a];
                    var dest = getBestHref(anchor);
                    if (!dest) continue;
                    var heading = anchor.querySelector('h1, h2, h3, h4, [role="heading"]');
                    var card = anchor.closest('div.MjjYud, div.tF2Cxc, div.g, [data-hveid], #rhs, article, section, li, div');
                    var isSocial = isSocialTargetUrl(dest);
                    if (heading || isSocial) {
                        var t = heading ? (heading.innerText || heading.textContent) : (anchor.getAttribute('aria-label') || anchor.innerText || anchor.textContent || dest);
                        var snipEl = card ? card.querySelector('.VwiC3b, .yXK7lf, [data-sncf], .IsZvec, .st, p, span') : null;
                        var snip = snipEl ? (snipEl.innerText || snipEl.textContent) : (card ? (card.innerText || card.textContent) : '');
                        snip = String(snip || '').replace(t, '').trim();
                        pushResult(t, dest, snip, isSocial ? 'social_link' : 'web');
                    }
                }

                // Layer 2: Structured Google containers + mobile cards + Knowledge Panel (#rhs)
                var containers = collectElements(document, 'div.MjjYud, div.tF2Cxc, div.g, div.mnr-c, div.Ww4FFb, div.xpd, div.ezO2md, [data-sokoban-container], #rso > div, #rhs');
                for (var c = 0; c < containers.length; c++) {
                    var el = containers[c];
                    var links = el.querySelectorAll('a[href], a[data-surl], a[data-href], a[data-rw]');
                    for (var l = 0; l < links.length; l++) {
                        var href = getBestHref(links[l]);
                        if (!href) continue;
                        var tEl = el.querySelector('h3, h2, [role="heading"]');
                        var t2 = tEl ? (tEl.innerText || tEl.textContent) : (links[l].innerText || links[l].textContent || href);
                        var sEl = el.querySelector('.VwiC3b, .yXK7lf, [data-sncf], .IsZvec, p');
                        var s2 = sEl ? (sEl.innerText || sEl.textContent) : String(el.innerText || '').replace(t2, '');
                        pushResult(t2, href, s2, el.id === 'rhs' ? 'knowledge_panel' : 'web');
                    }
                }

                // Layer 3: Breadcrumb <cite> reconstruction (handles obfuscated anchor hrefs!)
                var cites = collectElements(document, 'cite');
                for (var ci = 0; ci < cites.length; ci++) {
                    var ct = String(cites[ci].innerText || cites[ci].textContent || '').trim();
                    if (isSocialTargetUrl(ct)) {
                        var cleaned = ct.replace(/\s*[›>»]\s*/g, '/').replace(/\s+/g, '');
                        if (!/^https?:\/\//i.test(cleaned)) cleaned = 'https://' + cleaned;
                        var parentCard = cites[ci].closest('div.MjjYud, div.g, [data-hveid], div');
                        var pTitle = parentCard ? (parentCard.querySelector('h3, [role="heading"]') || parentCard).innerText : cleaned;
                        pushResult(pTitle, cleaned, parentCard ? String(parentCard.innerText || '').slice(0, 500) : '', 'cite_social');
                    }
                }

                // Layer 4: All remaining outbound anchors across DOM + Shadow DOM
                for (var a2 = 0; a2 < allAnchors.length; a2++) {
                    var anc = allAnchors[a2];
                    var d2 = getBestHref(anc);
                    if (!d2) continue;
                    var lbl = String(anc.getAttribute('aria-label') || anc.getAttribute('title') || anc.innerText || anc.textContent || '').replace(/\s+/g, ' ').trim();
                    pushResult(lbl || d2, d2, '', isSocialTargetUrl(d2) ? 'social_link' : 'anchor');
                }

                // Layer 5: Deep inline <script> hydration blob harvester (decodes \/, \u002f, %3A%2F%2F!)
                var scripts = document.querySelectorAll('script:not([src])');
                var socialRe = isGlobalMode
                    ? new RegExp('https?://(?:www\\.|m\\.|mobile\\.|old\\.|open\\.|en\\.)?(?:instagram\\.com|facebook\\.com|youtube\\.com|tiktok\\.com|x\\.com|twitter\\.com|threads\\.net|threads\\.com|snapchat\\.com|linkedin\\.com|reddit\\.com|twitch\\.tv|t\\.me|bsky\\.app|github\\.com|pinterest\\.com|spotify\\.com|imdb\\.com|linktr\\.ee|beacons\\.ai|wikipedia\\.org)/[A-Za-z0-9._\\-/%?=&@]+', 'gi')
                    : new RegExp('https?://(?:www\\.|m\\.)?' + '$targetHostKeyword'.replace('.', '\\.') + '/[A-Za-z0-9._\\-/%?=&]+', 'gi');
                for (var sc = 0; sc < scripts.length; sc++) {
                    var rawScript = String(scripts[sc].textContent || '');
                    if (!isGlobalMode && rawScript.toLowerCase().indexOf('$targetHostKeyword'.split('.')[0]) === -1) continue;
                    var decoded = rawScript
                        .replace(/\\\//g, '/')
                        .replace(/\\u002f/gi, '/')
                        .replace(/\\u003a/gi, ':')
                        .replace(/\\u003d/gi, '=')
                        .replace(/\\u0026/gi, '&')
                        .replace(/\\x2f/gi, '/')
                        .replace(/\\x3a/gi, ':')
                        .replace(/\\x3d/gi, '=')
                        .replace(/\\x26/gi, '&')
                        .replace(/%3a%2f%2f/gi, '://')
                        .replace(/%2f/gi, '/')
                        .replace(/%3d/gi, '=')
                        .replace(/%26/gi, '&');
                    var matches = decoded.match(socialRe);
                    if (matches) {
                        for (var mi = 0; mi < matches.length && mi < 40; mi++) {
                            var found = matches[mi].replace(/[\\"'),;>]+$/, '');
                            var fKey = found.toLowerCase().split('#')[0].replace(/\/+$/, '');
                            if (!seenLinks[fKey]) {
                                seenLinks[fKey] = true;
                                outboundLinks.push('[hydration_script] -> ' + found);
                            }
                            if (!seen[fKey]) {
                                seen[fKey] = true;
                                results.push({
                                    title: found,
                                    url: found,
                                    snippet: 'Extracted from Google dynamic hydration script',
                                    section: 'script_social',
                                    isSocialMatch: true
                                });
                            }
                        }
                    }
                }

                // Layer 6: Meta tags & JSON-LD structured data
                var metaLines = [];
                var metas = document.querySelectorAll('meta[name], meta[property]');
                for (var m = 0; m < metas.length; m++) {
                    var mk = metas[m].getAttribute('name') || metas[m].getAttribute('property') || '';
                    var mv = metas[m].getAttribute('content') || '';
                    if (mk && mv) metaLines.push(mk + ': ' + mv.slice(0, 300));
                }
                var jsonLdScripts = document.querySelectorAll('script[type="application/ld+json"]');
                for (var j = 0; j < jsonLdScripts.length; j++) {
                    var jt = String(jsonLdScripts[j].textContent || '').trim();
                    if (jt) metaLines.push('JSON-LD: ' + jt.slice(0, 3000));
                }

                // Only flag widget/text CAPTCHA if ZERO real results were extracted AND no populated search container exists
                if (!captchaReason && results.length === 0 && !(searchRoot && bodyText.length >= 300)) {
                    if (lowerTitle.indexOf('before you continue') !== -1 || lowerTitle.indexOf('captcha') !== -1 || lowerTitle.indexOf('security check') !== -1) {
                        captchaReason = 'Google verification/consent title detected';
                    } else if (document.querySelector('form#captcha-form, form[action*="/sorry/"], iframe[src*="recaptcha/api2/anchor"], div.g-recaptcha')) {
                        captchaReason = 'Google reCAPTCHA widget detected';
                    } else if (lowerText.indexOf('our systems have detected unusual traffic') !== -1 || lowerText.indexOf('before you continue to google') !== -1 || lowerText.indexOf('having trouble accessing google search') !== -1) {
                        captchaReason = 'Google bot/consent prompt detected';
                    }
                }

                return JSON.stringify({
                    pageTitle: title,
                    url: url,
                    scrollHeight: Math.max(document.documentElement.scrollHeight || 0, body ? body.scrollHeight || 0 : 0),
                    viewportHeight: window.innerHeight || 0,
                    hasCaptcha: captchaReason.length > 0,
                    captchaReason: captchaReason,
                    results: results,
                    outboundLinks: outboundLinks.join('\n').slice(0, 18000),
                    metadata: metaLines.join('\n').slice(0, 10000),
                    visibleText: bodyText.slice(0, 120000),
                    visibleTextLength: bodyText.length
                });
            } catch (err) {
                return JSON.stringify({
                    pageTitle: String(document.title || ''),
                    url: String(window.location.href || ''),
                    error: String(err && err.message ? err.message : err),
                    hasCaptcha: false,
                    results: [],
                    outboundLinks: '',
                    metadata: '',
                    visibleText: '',
                    visibleTextLength: 0,
                    scrollHeight: 0,
                    viewportHeight: window.innerHeight || 0
                });
            }
        })();
    """.trimIndent()

    /**
     * Scrapes the FULL rendered webpage without scrolling down.
     * Should ONLY be called after [buildPageStateProbeJs] confirms the actual results page is open!
     */
    fun buildRenderedDomExtractorJs(targetHostKeyword: String): String = """
        (function() {
            try {
                var url = String(window.location.href || '');
                var title = String(document.title || '').trim();
                var body = document.body;
                var rawInnerText = body ? String(body.innerText || '') : '';
                var rawTextContent = body ? String(body.textContent || '') : '';
                var bodyText = (rawInnerText.trim().length >= 80 ? rawInnerText : rawTextContent)
                    .replace(/[ \t]+\n/g, '\n')
                    .replace(/\n{3,}/g, '\n\n')
                    .trim();

                var lowerUrl = url.toLowerCase();
                var lowerTitle = title.toLowerCase();
                var lowerText = bodyText.toLowerCase().slice(0, 3500);

                var captchaReason = '';
                if (lowerUrl.indexOf('/captcha') !== -1 || lowerUrl.indexOf('/challenge') !== -1 || lowerUrl.indexOf('sliderchallenge') !== -1) captchaReason = 'Brave redirected to CAPTCHA page';
                else if (lowerTitle.indexOf('captcha') !== -1 || lowerTitle.indexOf('just a moment') !== -1 || lowerTitle.indexOf('security check') !== -1) captchaReason = 'Verification page title detected';
                else if (document.querySelector('iframe[src*="captcha"], iframe[src*="turnstile"], iframe[src*="hcaptcha"], iframe[src*="recaptcha"], .cf-turnstile, .h-captcha, .g-recaptcha, [data-sitekey], [id*="captcha" i], [class*="captcha" i], [class*="slider-challenge" i], #challenge-running')) captchaReason = 'Embedded CAPTCHA widget detected';
                else if (lowerText.indexOf('verify you are human') !== -1 || lowerText.indexOf('slide to verify') !== -1 || lowerText.indexOf('are you a robot') !== -1 || lowerText.indexOf('checking your browser') !== -1 || lowerText.indexOf('complete the security check') !== -1 || lowerText.indexOf('unusual traffic') !== -1 || lowerText.indexOf('bot protection') !== -1) captchaReason = 'Human verification prompt detected';

                function isOutbound(href) {
                    if (!href) return false;
                    try {
                        var u = new URL(href, window.location.origin);
                        if (u.protocol !== 'http:' && u.protocol !== 'https:') return false;
                        var h = u.hostname.toLowerCase();
                        if (h === 'search.brave.com' || h === 'brave.com' || h.endsWith('.brave.com') ||
                            h.endsWith('.brave.software') || h.endsWith('.bravesoftware.com')) return false;
                        return true;
                    } catch (e) {
                        return false;
                    }
                }

                var seen = {};
                var results = [];

                var isGlobalBrave = '$targetHostKeyword' === '*' || '$targetHostKeyword' === '';
                var braveSocialHosts = [
                    'instagram.com', 'facebook.com', 'youtube.com', 'tiktok.com', 'x.com', 'twitter.com',
                    'threads.net', 'threads.com', 'snapchat.com', 'linkedin.com', 'reddit.com', 'twitch.tv',
                    't.me', 'bsky.app', 'github.com', 'pinterest.com', 'open.spotify.com', 'imdb.com',
                    'linktr.ee', 'beacons.ai', 'carrd.co', 'bento.me', 'wikipedia.org'
                ];
                function isBraveSocialUrl(u) {
                    var lu = String(u || '').toLowerCase();
                    if (!isGlobalBrave) return lu.indexOf('$targetHostKeyword') !== -1;
                    for (var bi = 0; bi < braveSocialHosts.length; bi++) {
                        if (lu.indexOf(braveSocialHosts[bi]) !== -1) return true;
                    }
                    return false;
                }

                function pushResult(rawTitle, rawUrl, rawSnippet, section) {
                    if (!isOutbound(rawUrl)) return;
                    var cleanUrl = String(rawUrl).trim();
                    var key = cleanUrl.toLowerCase().split('#')[0].replace(/\/+$/, '');
                    if (seen[key]) return;
                    var cleanTitle = String(rawTitle || '').replace(/\s+/g, ' ').trim();
                    var cleanSnippet = String(rawSnippet || '').replace(/\s+/g, ' ').trim();
                    if (cleanTitle.length < 1) return;
                    seen[key] = true;
                    results.push({
                        title: cleanTitle.slice(0, 300),
                        url: cleanUrl,
                        snippet: cleanSnippet.slice(0, 800),
                        section: section || 'web',
                        isSocialMatch: isBraveSocialUrl(cleanUrl)
                    });
                }

                // Pass 1: Extract ALL structured result cards, infoboxes, and sections from the entire DOM
                var selectors = [
                    'div.snippet[data-type="web"]',
                    '[data-type="web"]',
                    'aside .infobox, #infobox, .infobox',
                    '[data-type]',
                    'div.result',
                    'main article',
                    '#results .snippet',
                    'section article'
                ];

                for (var s = 0; s < selectors.length; s++) {
                    var nodes = document.querySelectorAll(selectors[s]);
                    for (var i = 0; i < nodes.length; i++) {
                        var el = nodes[i];
                        var links = el.querySelectorAll('a[href]');
                        var chosenLink = null;
                        for (var l = 0; l < links.length; l++) {
                            if (isOutbound(links[l].href)) {
                                chosenLink = links[l];
                                break;
                            }
                        }
                        if (!chosenLink) continue;

                        var titleEl = el.querySelector('.title, .snippet-title, h1, h2, h3, h4, [role="heading"]');
                        var t = titleEl ? (titleEl.innerText || titleEl.textContent) : (chosenLink.innerText || chosenLink.textContent || chosenLink.href);
                        var descEl = el.querySelector('.snippet-description, .generic-snippet, .snippet-content, .description, p');
                        var d = descEl ? (descEl.innerText || descEl.textContent) : '';
                        if (!d) {
                            var full = String(el.innerText || el.textContent || '').trim();
                            d = full.replace(t, '').trim();
                        }
                        var sec = el.getAttribute('data-type') || (s === 2 ? 'infobox' : 'web');
                        pushResult(t, chosenLink.href, d, sec);
                    }
                }

                // Pass 2: Extract EVERY outbound link across the entire webpage (social + general)
                var allAnchors = document.querySelectorAll('a[href]');
                var outboundLinks = [];
                var seenLinks = {};
                for (var a = 0; a < allAnchors.length; a++) {
                    var anchor = allAnchors[a];
                    var href = anchor.href || '';
                    if (!isOutbound(href)) continue;
                    var norm = href.toLowerCase().split('#')[0].replace(/\/+$/, '');
                    if (!seenLinks[norm]) {
                        seenLinks[norm] = true;
                        var anchorLabel = String(anchor.getAttribute('aria-label') || anchor.getAttribute('title') || anchor.innerText || anchor.textContent || '').replace(/\s+/g, ' ').trim();
                        outboundLinks.push((anchorLabel ? anchorLabel.slice(0, 120) + ' -> ' : '') + href);
                    }
                    var isTarget = isBraveSocialUrl(href);
                    var card = anchor.closest('div.snippet, article, li, section, div');
                    var snippet = card ? String(card.innerText || card.textContent || '').replace(String(anchor.innerText || ''), '').trim() : '';
                    var label = String(anchor.getAttribute('aria-label') || anchor.innerText || anchor.textContent || href).trim();
                    pushResult(label, href, snippet.slice(0, 600), isTarget ? 'social_link' : 'anchor');
                }

                // Pass 3: Collect meta tags & JSON-LD structured data from the full page
                var metaLines = [];
                var metas = document.querySelectorAll('meta[name], meta[property]');
                for (var m = 0; m < metas.length; m++) {
                    var mk = metas[m].getAttribute('name') || metas[m].getAttribute('property') || '';
                    var mv = metas[m].getAttribute('content') || '';
                    if (mk && mv) metaLines.push(mk + ': ' + mv.slice(0, 300));
                }
                var jsonLdScripts = document.querySelectorAll('script[type="application/ld+json"]');
                for (var j = 0; j < jsonLdScripts.length; j++) {
                    var jt = String(jsonLdScripts[j].textContent || '').trim();
                    if (jt) metaLines.push('JSON-LD: ' + jt.slice(0, 3000));
                }

                return JSON.stringify({
                    pageTitle: title,
                    url: url,
                    scrollHeight: Math.max(document.documentElement.scrollHeight || 0, body ? body.scrollHeight || 0 : 0),
                    viewportHeight: window.innerHeight || 0,
                    hasCaptcha: captchaReason.length > 0,
                    captchaReason: captchaReason,
                    results: results,
                    outboundLinks: outboundLinks.join('\n').slice(0, 18000),
                    metadata: metaLines.join('\n').slice(0, 10000),
                    visibleText: bodyText.slice(0, 120000),
                    visibleTextLength: bodyText.length
                });
            } catch (err) {
                return JSON.stringify({
                    pageTitle: String(document.title || ''),
                    url: String(window.location.href || ''),
                    error: String(err && err.message ? err.message : err),
                    hasCaptcha: false,
                    results: [],
                    outboundLinks: '',
                    metadata: '',
                    visibleText: '',
                    visibleTextLength: 0,
                    scrollHeight: 0,
                    viewportHeight: window.innerHeight || 0
                });
            }
        })();
    """.trimIndent()
}
