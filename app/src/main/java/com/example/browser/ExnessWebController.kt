package com.example.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.http.SslError
import android.os.Build
import android.util.Log
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private const val TAG = "ExnessWebController"

data class DomElement(
    val index: Int,
    val tag: String,
    val label: String,
    val role: String,
    val top: Int,
    val left: Int,
    val isSensitive: Boolean,
)

data class PageSnapshot(
    val url: String,
    val title: String,
    val visibleTextSnippet: String,
    val elements: List<DomElement>,
    val screenshot: Bitmap?,
)

data class LiveTerminalSnapshot(
    val symbol: String = "",
    val accountMode: String = "Unknown", // "Demo", "Real", or "Unknown"
    val balanceText: String = "",
    val sellPrice: Double? = null,
    val buyPrice: Double? = null,
    val hasSellButton: Boolean = false,
    val hasBuyButton: Boolean = false,
    val hasConfirmButton: Boolean = false,
    val isOrderPanelOpen: Boolean = false,
    val closeButtonCount: Int = 0,
    val lastReadAt: Long = 0L,
)

data class OrderExecutionResult(
    val ok: Boolean,
    val message: String,
    val executedPrice: Double? = null,
    val symbol: String = "",
)

data class BrowserUiState(
    val currentUrl: String = ExnessDomainPolicy.DEFAULT_URL,
    val pageTitle: String = "Exness Personal Area",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val desktopMode: Boolean = false,
    val zoomLevel: Int = 100,
    val blockedDomainAlert: String? = null,
    val pageError: String? = null,
    val lastElements: List<DomElement> = emptyList(),
    val lastActionStatus: String? = null,
)

class ExnessWebController(
    private val onBlockedExternalUrl: (String) -> Unit = {},
    private val onUrlPersisted: (String) -> Unit = {},
) {
    private var webView: WebView? = null

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    fun setInitialUrl(url: String) {
        if (ExnessDomainPolicy.isAllowedUrl(url)) {
            _state.value = _state.value.copy(currentUrl = url)
        }
    }

    fun flushCookies() {
        runCatching {
            CookieManager.getInstance().flush()
        }
    }

    private val _liveTerminal = MutableStateFlow(LiveTerminalSnapshot())
    val liveTerminal: StateFlow<LiveTerminalSnapshot> = _liveTerminal.asStateFlow()

    private val mobileUserAgent: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    private val desktopUserAgent: String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(view: WebView) {
        if (webView === view) return
        webView = view

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)

        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            userAgentString = if (_state.value.desktopMode) desktopUserAgent else mobileUserAgent
        }

        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView?, newProgress: Int) {
                _state.value = _state.value.copy(
                    progress = newProgress,
                    isLoading = newProgress in 1..99,
                )
            }

            override fun onReceivedTitle(v: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    _state.value = _state.value.copy(pageTitle = title)
                }
            }
        }

        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                v: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val targetUrl = request?.url?.toString() ?: return true
                val isMainFrame = request.isForMainFrame
                val allowed = if (isMainFrame) {
                    ExnessDomainPolicy.isAllowedUrl(targetUrl)
                } else {
                    ExnessDomainPolicy.isAllowedSubframeUrl(targetUrl)
                }
                return if (allowed) {
                    false
                } else {
                    val host = ExnessDomainPolicy.extractHost(targetUrl)
                    Log.w(TAG, "Blocked external navigation (mainFrame=$isMainFrame) to host=$host")
                    if (isMainFrame) {
                        _state.value = _state.value.copy(blockedDomainAlert = host)
                        onBlockedExternalUrl(host)
                    }
                    true
                }
            }

            override fun shouldInterceptRequest(
                v: WebView?,
                request: WebResourceRequest?,
            ): WebResourceResponse? {
                val host = request?.url?.host?.lowercase(Locale.US).orEmpty()
                if (host.contains("turn.fpjs.io") || host == "fpjs.io" || host.endsWith(".fpjs.io")) {
                    // Return an empty OK response to avoid unresolvable TURN/telemetry DNS loops in restricted containers.
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        200,
                        "OK",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0)),
                    )
                }
                return super.shouldInterceptRequest(v, request)
            }

            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                _state.value = _state.value.copy(pageError = null)
                v?.evaluateJavascript(WEBRTC_TURN_FILTER_JS, null)
            }

            override fun onPageFinished(v: WebView?, url: String?) {
                v?.evaluateJavascript(WEBRTC_TURN_FILTER_JS, null)
                val safeUrl = url ?: _state.value.currentUrl
                _state.value = _state.value.copy(
                    currentUrl = safeUrl,
                    pageTitle = v?.title?.takeIf { it.isNotBlank() } ?: _state.value.pageTitle,
                    isLoading = false,
                    progress = 100,
                    canGoBack = v?.canGoBack() == true,
                    canGoForward = v?.canGoForward() == true,
                )
                if (ExnessDomainPolicy.isAllowedUrl(safeUrl) && !safeUrl.startsWith("blob:")) {
                    onUrlPersisted(safeUrl)
                }
                flushCookies()
            }

            override fun onReceivedError(
                v: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    val desc = error?.description?.toString().orEmpty().ifBlank { "Unable to load Exness page." }
                    Log.w(TAG, "Main frame load error: $desc")
                    _state.value = _state.value.copy(
                        isLoading = false,
                        pageError = desc,
                    )
                }
            }

            override fun onReceivedSslError(
                v: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                handler?.cancel()
                _state.value = _state.value.copy(
                    isLoading = false,
                    pageError = "Secure SSL connection check failed. Navigation cancelled for safety.",
                )
            }

            override fun onRenderProcessGone(
                v: WebView?,
                detail: RenderProcessGoneDetail?,
            ): Boolean {
                Log.w(TAG, "WebView render process gone (didCrash=${detail?.didCrash() == true})")
                _state.value = _state.value.copy(
                    isLoading = false,
                    pageError = "Browser renderer restarted. Tap Reload to reconnect to Exness.",
                )
                return true
            }
        }

        if (view.url.isNullOrBlank()) {
            view.loadUrl(_state.value.currentUrl)
        }
    }

    fun detach() {
        flushCookies()
        webView = null
    }

    fun clearBlockedAlert() {
        _state.value = _state.value.copy(blockedDomainAlert = null)
    }

    fun clearActionStatus() {
        _state.value = _state.value.copy(lastActionStatus = null)
    }

    fun clearPageError() {
        _state.value = _state.value.copy(pageError = null)
    }

    fun navigateTo(rawUrl: String): Boolean {
        val normalized = ExnessDomainPolicy.normalizeUserInput(rawUrl)
        if (!ExnessDomainPolicy.isAllowedUrl(normalized)) {
            val host = ExnessDomainPolicy.extractHost(normalized)
            _state.value = _state.value.copy(blockedDomainAlert = host)
            onBlockedExternalUrl(host)
            return false
        }
        _state.value = _state.value.copy(
            currentUrl = normalized,
            blockedDomainAlert = null,
            lastActionStatus = "Loading ${ExnessDomainPolicy.extractHost(normalized)}",
        )
        onUrlPersisted(normalized)
        webView?.loadUrl(normalized)
        flushCookies()
        return true
    }

    fun goBack() {
        webView?.let { if (it.canGoBack()) it.goBack() }
    }

    fun goForward() {
        webView?.let { if (it.canGoForward()) it.goForward() }
    }

    fun reload() {
        webView?.reload()
    }

    fun goHome() {
        navigateTo(ExnessDomainPolicy.DEFAULT_URL)
    }

    fun toggleDesktopMode() {
        val next = !_state.value.desktopMode
        _state.value = _state.value.copy(
            desktopMode = next,
            lastActionStatus = if (next) "Desktop terminal view enabled" else "Mobile view enabled",
        )
        webView?.let { v ->
            v.settings.userAgentString = if (next) desktopUserAgent else mobileUserAgent
            v.reload()
        }
    }

    fun zoomIn() {
        val nextZoom = (_state.value.zoomLevel + 15).coerceAtMost(200)
        applyZoom(nextZoom)
    }

    fun zoomOut() {
        val nextZoom = (_state.value.zoomLevel - 15).coerceAtLeast(60)
        applyZoom(nextZoom)
    }

    fun resetZoom() {
        applyZoom(100)
    }

    private fun applyZoom(zoomPercent: Int) {
        _state.value = _state.value.copy(
            zoomLevel = zoomPercent,
            lastActionStatus = "Zoom set to $zoomPercent%",
        )
        webView?.settings?.textZoom = zoomPercent
        val scale = zoomPercent / 100.0
        webView?.evaluateJavascript("document.body.style.zoom = '$scale';", null)
    }

    fun scrollBy(deltaY: Int, label: String = "Scrolled page") {
        webView?.evaluateJavascript(
            "window.scrollBy({top: $deltaY, left: 0, behavior: 'smooth'});",
            null,
        )
        _state.value = _state.value.copy(lastActionStatus = label)
    }

    fun scrollToTop() {
        webView?.evaluateJavascript("window.scrollTo({top: 0, behavior: 'smooth'});", null)
        _state.value = _state.value.copy(lastActionStatus = "Scrolled to top")
    }

    fun scrollToBottom() {
        webView?.evaluateJavascript(
            "window.scrollTo({top: document.body.scrollHeight, behavior: 'smooth'});",
            null,
        )
        _state.value = _state.value.copy(lastActionStatus = "Scrolled to bottom")
    }

    suspend fun clickElement(index: Int): String = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext "Browser is not active."
        val js = """
            (function() {
              var el = document.querySelector('[data-tron-idx="$index"]');
              if (!el) return JSON.stringify({ok:false, msg:"Element #$index not found. Rescan page."});
              el.scrollIntoView({behavior:'smooth', block:'center'});
              try {
                el.dispatchEvent(new MouseEvent('mouseover', {bubbles:true}));
                el.dispatchEvent(new MouseEvent('mousedown', {bubbles:true}));
                el.dispatchEvent(new MouseEvent('mouseup', {bubbles:true}));
                el.click();
                var text = (el.innerText || el.getAttribute('aria-label') || el.value || el.tagName).trim().slice(0, 60);
                return JSON.stringify({ok:true, msg:"Clicked: " + text});
              } catch(e) {
                return JSON.stringify({ok:false, msg:"Click failed: " + e.message});
              }
            })();
        """.trimIndent()
        val raw = evaluateJsSuspend(view, js)
        val parsed = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull()
        val status = parsed?.optString("msg") ?: "Click dispatched for #$index"
        _state.value = _state.value.copy(lastActionStatus = status)
        status
    }

    suspend fun capturePageSnapshot(): PageSnapshot = withContext(Dispatchers.Main) {
        val view = webView
        if (view == null) {
            return@withContext PageSnapshot(
                url = _state.value.currentUrl,
                title = _state.value.pageTitle,
                visibleTextSnippet = "",
                elements = emptyList(),
                screenshot = null,
            )
        }

        val bitmap = captureScaledBitmap(view)
        val scanJs = """
            (function() {
              try {
                var nodes = document.querySelectorAll('button, a[href], [role="button"], [role="tab"], input[type="submit"], input[type="button"], select');
                var items = [];
                var idx = 0;
                for (var i = 0; i < nodes.length && idx < 45; i++) {
                  var el = nodes[i];
                  var rect = el.getBoundingClientRect();
                  if (rect.width < 12 || rect.height < 12) continue;
                  var rawLabel = (el.innerText || el.getAttribute('aria-label') || el.getAttribute('title') || el.value || el.placeholder || '').replace(/\s+/g, ' ').trim();
                  if (!rawLabel) continue;
                  el.setAttribute('data-tron-idx', String(idx));
                  items.push({
                    index: idx,
                    tag: el.tagName.toLowerCase(),
                    label: rawLabel.slice(0, 64),
                    role: (el.getAttribute('role') || el.type || 'clickable').slice(0, 20),
                    top: Math.round(rect.top),
                    left: Math.round(rect.left)
                  });
                  idx++;
                }
                var bodyText = (document.body && document.body.innerText ? document.body.innerText : '')
                  .replace(/\s+/g, ' ').trim().slice(0, 2200);
                return JSON.stringify({
                  url: location.href,
                  title: document.title || '',
                  text: bodyText,
                  elements: items
                });
              } catch(e) {
                return JSON.stringify({url: location.href, title: '', text: '', elements: [], err: String(e)});
              }
            })();
        """.trimIndent()

        val raw = evaluateJsSuspend(view, scanJs)
        val json = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull()
        val elementsList = mutableListOf<DomElement>()
        val arr = json?.optJSONArray("elements")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val label = obj.optString("label").trim()
                if (label.isBlank()) continue
                elementsList.add(
                    DomElement(
                        index = obj.optInt("index", i),
                        tag = obj.optString("tag", "button"),
                        label = label,
                        role = obj.optString("role", "clickable"),
                        top = obj.optInt("top", 0),
                        left = obj.optInt("left", 0),
                        isSensitive = ExnessDomainPolicy.isSensitiveTradingAction(label),
                    ),
                )
            }
        }

        val url = json?.optString("url")?.takeIf { it.isNotBlank() } ?: view.url ?: _state.value.currentUrl
        val title = json?.optString("title")?.takeIf { it.isNotBlank() } ?: view.title ?: _state.value.pageTitle
        val snippet = json?.optString("text").orEmpty()

        _state.value = _state.value.copy(
            currentUrl = url,
            pageTitle = title,
            lastElements = elementsList,
            lastActionStatus = "Scanned ${elementsList.size} clickable elements",
        )

        PageSnapshot(
            url = url,
            title = title,
            visibleTextSnippet = snippet,
            elements = elementsList,
            screenshot = bitmap,
        )
    }

    private fun captureScaledBitmap(view: WebView): Bitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        return runCatching {
            val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(full)
            view.draw(canvas)
            val maxWidth = 960
            if (full.width > maxWidth) {
                val ratio = maxWidth.toFloat() / full.width.toFloat()
                val scaledHeight = (full.height * ratio).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(full, maxWidth, scaledHeight, true)
                full.recycle()
                scaled
            } else {
                full
            }
        }.onFailure {
            Log.w(TAG, "Screenshot capture skipped: ${it.message}")
        }.getOrNull()
    }

    /**
     * Reads live symbol, Demo/Real mode, balance, Sell/Buy prices, and ticket/close button presence
     * directly from the Exness Web Terminal DOM.
     */
    suspend fun readLiveTerminalState(): LiveTerminalSnapshot = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext _liveTerminal.value
        val js = """
            (function() {
              try {
                function numFrom(txt) {
                  if (!txt) return null;
                  var cleaned = txt.replace(/,/g, '').replace(/\s+/g, '');
                  var m = cleaned.match(/\d+(?:\.\d+)?/);
                  return m ? parseFloat(m[0]) : null;
                }
                function visible(el) {
                  if (!el) return false;
                  var r = el.getBoundingClientRect();
                  return r.width > 8 && r.height > 8;
                }
                var bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
                var accountMode = /\bDemo\b/i.test(bodyText) ? 'Demo' : (/\bReal\b/i.test(bodyText) ? 'Real' : 'Unknown');

                var balMatch = bodyText.match(/\d{1,3}(?:,\d{3})*(?:\.\d{2})\s*(?:USD|EUR|GBP|USC|ZAR|NGN|KES|JPY)/i);
                var balanceText = balMatch ? balMatch[0].replace(/\s+/g, ' ').trim() : '';

                var symMatch = bodyText.match(/\b([A-Z]{3}\/[A-Z]{3}|XAU\/USD|XAG\/USD|BTC\/USD|ETH\/USD|US30|NAS100|USTEC|UKOIL|USOIL|XAUUSDm?|EURUSDm?|GBPUSDm?|USDJPYm?|BTCUSDm?)\b/);
                var symbol = symMatch ? symMatch[1].replace('/', '') : '';

                var buttons = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"]')).filter(visible);
                var hasSell = false, hasBuy = false, hasConfirm = false;
                var sellPrice = null, buyPrice = null;
                var closeCount = 0;

                for (var i = 0; i < buttons.length; i++) {
                  var b = buttons[i];
                  var txt = (b.innerText || b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                  var lower = txt.toLowerCase();
                  if (/^confirm\b/.test(lower) && (lower.indexOf('buy') !== -1 || lower.indexOf('sell') !== -1 || lower.indexOf('order') !== -1)) {
                    hasConfirm = true;
                  } else if (/^sell\b/.test(lower) && txt.length < 48) {
                    hasSell = true;
                    if (sellPrice === null) sellPrice = numFrom(txt);
                  } else if (/^buy\b/.test(lower) && txt.length < 48) {
                    hasBuy = true;
                    if (buyPrice === null) buyPrice = numFrom(txt);
                  }
                  if ((lower.indexOf('close') !== -1 || lower === 'x' || lower.indexOf('close position') !== -1) && lower.indexOf('cancel') === -1) {
                    if (lower.indexOf('close') !== -1) closeCount++;
                  }
                }

                var isOrderOpen = hasConfirm || !!document.querySelector('input[placeholder*="Volume" i], input[aria-label*="Volume" i], input[aria-label*="Lot" i], input[name*="volume" i]');

                return JSON.stringify({
                  symbol: symbol,
                  accountMode: accountMode,
                  balanceText: balanceText,
                  sellPrice: sellPrice,
                  buyPrice: buyPrice,
                  hasSellButton: hasSell,
                  hasBuyButton: hasBuy,
                  hasConfirmButton: hasConfirm,
                  isOrderPanelOpen: isOrderOpen,
                  closeButtonCount: closeCount
                });
              } catch(e) {
                return JSON.stringify({err: String(e)});
              }
            })();
        """.trimIndent()
        val raw = evaluateJsSuspend(view, js)
        val json = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull()
        val snapshot = LiveTerminalSnapshot(
            symbol = json?.optString("symbol").orEmpty(),
            accountMode = json?.optString("accountMode", "Unknown").orEmpty(),
            balanceText = json?.optString("balanceText").orEmpty(),
            sellPrice = if (json != null && json.has("sellPrice") && !json.isNull("sellPrice")) json.optDouble("sellPrice") else null,
            buyPrice = if (json != null && json.has("buyPrice") && !json.isNull("buyPrice")) json.optDouble("buyPrice") else null,
            hasSellButton = json?.optBoolean("hasSellButton") == true,
            hasBuyButton = json?.optBoolean("hasBuyButton") == true,
            hasConfirmButton = json?.optBoolean("hasConfirmButton") == true,
            isOrderPanelOpen = json?.optBoolean("isOrderPanelOpen") == true,
            closeButtonCount = json?.optInt("closeButtonCount", 0) ?: 0,
            lastReadAt = System.currentTimeMillis(),
        )
        _liveTerminal.value = snapshot
        snapshot
    }

    /**
     * Readies an order inside Exness Web Terminal: clicks the Buy/Sell ticket button if needed
     * and fills Volume (lots), optional Stop Loss, and optional Take Profit using React-safe setters.
     */
    suspend fun prepareLiveOrder(
        side: String,
        lots: Double,
        stopLoss: Double?,
        takeProfit: Double?,
    ): OrderExecutionResult = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext OrderExecutionResult(false, "Browser is not active.")
        val targetSide = if (side.equals("SELL", ignoreCase = true)) "sell" else "buy"
        val current = readLiveTerminalState()

        // Step 1: Click initial Buy/Sell button to reveal order panel if not already open.
        if (!current.hasConfirmButton) {
            val openJs = """
                (function() {
                  var target = '$targetSide';
                  var btns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"]'));
                  for (var i = 0; i < btns.length; i++) {
                    var b = btns[i];
                    var r = b.getBoundingClientRect();
                    if (r.width < 20 || r.height < 16) continue;
                    var t = (b.innerText || b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (t.indexOf(target) === 0 && t.indexOf('confirm') === -1 && t.length < 48) {
                      b.scrollIntoView({block:'center'});
                      b.dispatchEvent(new MouseEvent('mousedown', {bubbles:true}));
                      b.dispatchEvent(new MouseEvent('mouseup', {bubbles:true}));
                      b.click();
                      return JSON.stringify({ok:true, label:t});
                    }
                  }
                  return JSON.stringify({ok:false, msg:"Could not find live '" + target.toUpperCase() + "' button. Open Exness Web Terminal first."});
                })();
            """.trimIndent()
            val openRaw = evaluateJsSuspend(view, openJs)
            val openJson = runCatching { JSONObject(decodeJsString(openRaw)) }.getOrNull()
            if (openJson?.optBoolean("ok") != true) {
                val msg = openJson?.optString("msg") ?: "Order button not found on page."
                _state.value = _state.value.copy(lastActionStatus = msg)
                return@withContext OrderExecutionResult(false, msg, symbol = current.symbol)
            }
            delay(500L)
        }

        // Step 2: Fill volume (lots), SL, and TP fields via React native value setter.
        val lotsStr = String.format(Locale.US, "%.2f", lots.coerceAtLeast(0.01))
        val slStr = stopLoss?.let { String.format(Locale.US, "%.5f", it).trimEnd('0').trimEnd('.') }.orEmpty()
        val tpStr = takeProfit?.let { String.format(Locale.US, "%.5f", it).trimEnd('0').trimEnd('.') }.orEmpty()

        val fillJs = """
            (function() {
              function setNative(input, val) {
                if (!input || !val) return false;
                var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                if (setter) setter.call(input, val);
                else input.value = val;
                input.dispatchEvent(new Event('input', {bubbles:true}));
                input.dispatchEvent(new Event('change', {bubbles:true}));
                input.dispatchEvent(new Event('blur', {bubbles:true}));
                return true;
              }
              function labelOf(el) {
                var p = el.closest('label, [class*="field" i], [class*="row" i], [class*="group" i], [class*="control" i]') || el.parentElement;
                return ((el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('placeholder') || '') + ' ' + (el.name || '') + ' ' + (el.getAttribute('data-test') || '') + ' ' + (p ? p.innerText : '')).toLowerCase();
              }
              var inputs = Array.prototype.slice.call(document.querySelectorAll('input')).filter(function(inp) {
                var r = inp.getBoundingClientRect();
                var t = (inp.type || 'text').toLowerCase();
                return r.width > 18 && r.height > 14 && (t === 'text' || t === 'number' || t === '');
              });
              var filled = [];
              for (var i = 0; i < inputs.length; i++) {
                var inp = inputs[i];
                var meta = labelOf(inp);
                if (filled.indexOf('volume') === -1 && /volume|lot/.test(meta)) {
                  if (setNative(inp, '$lotsStr')) filled.push('volume');
                } else if ('$slStr' && filled.indexOf('sl') === -1 && /stop\s*loss|\bsl\b/.test(meta)) {
                  if (setNative(inp, '$slStr')) filled.push('sl');
                } else if ('$tpStr' && filled.indexOf('tp') === -1 && /take\s*profit|\btp\b/.test(meta)) {
                  if (setNative(inp, '$tpStr')) filled.push('tp');
                }
              }
              return JSON.stringify({ok:true, filled:filled, count:inputs.length});
            })();
        """.trimIndent()
        val fillRaw = evaluateJsSuspend(view, fillJs)
        val fillJson = runCatching { JSONObject(decodeJsString(fillRaw)) }.getOrNull()
        val filledArr = fillJson?.optJSONArray("filled")
        val filledList = buildList {
            if (filledArr != null) {
                for (i in 0 until filledArr.length()) add(filledArr.optString(i))
            }
        }
        val refreshed = readLiveTerminalState()
        val livePrice = if (targetSide == "sell") refreshed.sellPrice else refreshed.buyPrice
        val summary = if (filledList.isNotEmpty()) {
            "Readied ${targetSide.uppercase()} $lotsStr (${filledList.joinToString(", ")})"
        } else {
            "Opened ${targetSide.uppercase()} ticket — verify Volume/SL/TP before Confirm."
        }
        _state.value = _state.value.copy(lastActionStatus = summary)
        OrderExecutionResult(
            ok = true,
            message = summary,
            executedPrice = livePrice,
            symbol = refreshed.symbol.ifBlank { current.symbol },
        )
    }

    /**
     * Readies the ticket and clicks the live Confirm Buy / Confirm Sell submit button inside Exness.
     */
    suspend fun placeLiveOrder(
        side: String,
        lots: Double,
        stopLoss: Double?,
        takeProfit: Double?,
    ): OrderExecutionResult = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext OrderExecutionResult(false, "Browser is not active.")
        val targetSide = if (side.equals("SELL", ignoreCase = true)) "sell" else "buy"
        val prep = prepareLiveOrder(side, lots, stopLoss, takeProfit)
        if (!prep.ok) return@withContext prep

        delay(350L)
        val confirmJs = """
            (function() {
              var target = '$targetSide';
              var btns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"]'));
              var candidates = [];
              for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                var r = b.getBoundingClientRect();
                if (r.width < 24 || r.height < 20 || b.disabled) continue;
                var t = (b.innerText || b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                var lower = t.toLowerCase();
                if ((lower.indexOf('confirm') !== -1 && (lower.indexOf(target) !== -1 || lower.indexOf('order') !== -1)) ||
                    (lower.indexOf('place') !== -1 && lower.indexOf('order') !== -1)) {
                  candidates.push({el:b, label:t, priority:1});
                } else if (lower === ('confirm ' + target) || lower === target) {
                  candidates.push({el:b, label:t, priority:2});
                }
              }
              candidates.sort(function(a, b) { return a.priority - b.priority; });
              if (candidates.length === 0) {
                return JSON.stringify({ok:false, msg:"Order ticket readied, but no Confirm button detected. Tap Confirm on Exness if one-click trading is off."});
              }
              var pick = candidates[0];
              pick.el.scrollIntoView({block:'center'});
              pick.el.dispatchEvent(new MouseEvent('mousedown', {bubbles:true}));
              pick.el.dispatchEvent(new MouseEvent('mouseup', {bubbles:true}));
              pick.el.click();
              return JSON.stringify({ok:true, msg:"Executed live: " + pick.label});
            })();
        """.trimIndent()
        val raw = evaluateJsSuspend(view, confirmJs)
        val json = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull()
        val ok = json?.optBoolean("ok") == true
        val msg = json?.optString("msg") ?: "Order confirmation dispatched."
        _state.value = _state.value.copy(lastActionStatus = msg)
        readLiveTerminalState()
        OrderExecutionResult(
            ok = ok,
            message = msg,
            executedPrice = prep.executedPrice,
            symbol = prep.symbol,
        )
    }

    /**
     * Closes an open live position (or all open positions when closeAll = true) inside Exness Web Terminal.
     */
    suspend fun closeLivePositions(
        symbolFilter: String? = null,
        closeAll: Boolean = false,
    ): OrderExecutionResult = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext OrderExecutionResult(false, "Browser is not active.")

        // First try to reveal the Portfolio / Open Positions tab if no Close buttons are visible.
        val initial = readLiveTerminalState()
        if (initial.closeButtonCount == 0) {
            val openPortfolioJs = """
                (function() {
                  var nodes = Array.prototype.slice.call(document.querySelectorAll('button, [role="tab"], [role="button"], a'));
                  for (var i = 0; i < nodes.length; i++) {
                    var n = nodes[i];
                    var r = n.getBoundingClientRect();
                    if (r.width < 12 || r.height < 12) continue;
                    var t = (n.innerText || n.getAttribute('aria-label') || n.getAttribute('title') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (/^(open|positions|portfolio|orders)$/.test(t) || t.indexOf('portfolio') !== -1 || t.indexOf('open position') !== -1) {
                      n.click();
                      return 'opened:' + t;
                    }
                  }
                  return 'none';
                })();
            """.trimIndent()
            evaluateJsSuspend(view, openPortfolioJs)
            delay(500L)
        }

        val sym = symbolFilter.orEmpty().uppercase(Locale.US).replace("/", "")
        val closeJs = """
            (function() {
              var wantAll = $closeAll;
              var sym = '$sym';
              var btns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"]')).filter(function(b) {
                var r = b.getBoundingClientRect();
                return r.width > 12 && r.height > 12 && !b.disabled;
              });
              if (wantAll) {
                for (var i = 0; i < btns.length; i++) {
                  var t = (btns[i].innerText || btns[i].getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                  if (t.indexOf('close all') !== -1) {
                    btns[i].click();
                    return JSON.stringify({ok:true, count:1, msg:"Clicked Close all positions"});
                  }
                }
              }
              var clicked = 0;
              for (var j = 0; j < btns.length; j++) {
                var b = btns[j];
                var label = (b.innerText || b.getAttribute('aria-label') || b.getAttribute('title') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                if (label.indexOf('close') === -1 || label.indexOf('cancel') !== -1 || label.indexOf('dialog') !== -1) continue;
                if (sym) {
                  var row = b.closest('tr, [role="row"], [class*="position" i], [class*="order" i], li');
                  var rowTxt = row ? (row.innerText || '').replace(/[\/\s]/g, '').toUpperCase() : '';
                  if (rowTxt && rowTxt.indexOf(sym) === -1) continue;
                }
                b.scrollIntoView({block:'center'});
                b.click();
                clicked++;
                if (!wantAll) break;
              }
              if (clicked === 0) {
                return JSON.stringify({ok:false, count:0, msg:"No matching live Close button found. Open Exness Portfolio/Open Orders first."});
              }
              return JSON.stringify({ok:true, count:clicked, msg:"Dispatched close on " + clicked + " position(s)."});
            })();
        """.trimIndent()
        val raw = evaluateJsSuspend(view, closeJs)
        val json = runCatching { JSONObject(decodeJsString(raw)) }.getOrNull()
        val ok = json?.optBoolean("ok") == true
        var msg = json?.optString("msg") ?: "Close request sent."

        // Handle optional second-step confirmation popup inside Exness.
        if (ok) {
            delay(350L)
            val confirmCloseJs = """
                (function() {
                  var btns = Array.prototype.slice.call(document.querySelectorAll('button, [role="button"]'));
                  for (var i = 0; i < btns.length; i++) {
                    var t = (btns[i].innerText || btns[i].getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
                    if (/^(confirm close|close position|confirm|yes, close|close all)$/.test(t)) {
                      btns[i].click();
                      return t;
                    }
                  }
                  return '';
                })();
            """.trimIndent()
            val confirmRaw = decodeJsString(evaluateJsSuspend(view, confirmCloseJs))
            if (confirmRaw.isNotBlank() && confirmRaw != "{}") {
                msg = "$msg Confirmed ($confirmRaw)."
            }
        }

        _state.value = _state.value.copy(lastActionStatus = msg)
        readLiveTerminalState()
        OrderExecutionResult(ok = ok, message = msg, symbol = sym)
    }

    private suspend fun evaluateJsSuspend(view: WebView, script: String): String =
        suspendCancellableCoroutine { cont ->
            view.evaluateJavascript(script) { result ->
                if (cont.isActive) {
                    cont.resume(result ?: "null")
                }
            }
        }

    private fun decodeJsString(raw: String): String {
        if (raw == "null" || raw.isBlank()) return "{}"
        return runCatching {
            // evaluateJavascript returns a JSON-quoted string literal
            JSONObject("{\"v\":$raw}").optString("v", "{}")
        }.getOrDefault(raw)
    }

    companion object {
        // Strips unresolvable fpjs.io TURN/STUN entries so Chromium stops spamming DNS socket errors (-105).
        private val WEBRTC_TURN_FILTER_JS = """
            (function() {
              if (window.__tronTurnFiltered) return;
              window.__tronTurnFiltered = true;
              function stripFpjs(cfg) {
                if (!cfg || !Array.isArray(cfg.iceServers)) return cfg;
                var next = Object.assign({}, cfg);
                next.iceServers = cfg.iceServers.filter(function(s) {
                  var u = Array.isArray(s && s.urls) ? s.urls.join(',') : String((s && s.urls) || '');
                  return u.indexOf('fpjs.io') === -1;
                });
                return next;
              }
              ['RTCPeerConnection', 'webkitRTCPeerConnection'].forEach(function(name) {
                var Orig = window[name];
                if (typeof Orig !== 'function') return;
                var Wrapped = function(cfg, constraints) {
                  return new Orig(stripFpjs(cfg), constraints);
                };
                Wrapped.prototype = Orig.prototype;
                try { Object.setPrototypeOf(Wrapped, Orig); } catch(e) {}
                window[name] = Wrapped;
              });
            })();
        """.trimIndent()
    }
}
