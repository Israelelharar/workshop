package il.elharar.keyboard

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerController
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/**
 * The walls around the code of a small app. It may draw, calculate, play sounds and keep its own data, and nothing else:
 * no network (three times: the content policy, blocked loads, and an empty answer to every request), no files, no other pages,
 * no way into this app. Each one has an address of its own, so they can't read each other's data.
 */
object SafeWeb {
    /** ".invalid" is reserved: no such site can ever exist. */
    fun origin(id: String) = "https://app-$id.invalid/"

    const val POLICY = "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval'; style-src 'unsafe-inline'; img-src data: blob:; media-src data: blob:; " +
        "font-src data:; connect-src 'none'; frame-src 'none'; child-src 'none'; worker-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'"

    /**
     * Runs before the app's own code. The policy knows nothing of WebRTC, so that is taken away here, and frames and windows, which would bring it back.
     * Sound that is already scheduled goes on when the page's clock stops, so the sound engines are kept to be silenced (__rest / __wake).
     */
    private const val GUARD = "(function(){var w=window,d=function(o,n,v){try{Object.defineProperty(o,n,v)}catch(e){}};" +
        "['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel','WebTransport','WebSocketStream'].forEach(function(n){d(w,n,{value:undefined,writable:false,configurable:false})});" +
        "['HTMLIFrameElement','HTMLFrameElement','HTMLObjectElement','HTMLEmbedElement'].forEach(function(n){var c=w[n];if(c)['contentWindow','contentDocument'].forEach(function(k){d(c.prototype,k,{get:function(){return null},configurable:false})})});" +
        // Also inside shadow trees, which the document's own observer doesn't see; and rules by which the browser itself would fetch pages ahead.
        "var Q='iframe,frame,object,embed,script[type=\"speculationrules\" i]',O;try{O=new MutationObserver(function(l){l.forEach(function(m){m.addedNodes.forEach(function(e){if(e.querySelectorAll){if(e.matches(Q))e.remove();else e.querySelectorAll(Q).forEach(function(x){x.remove()})}})})});O.observe(document,{childList:true,subtree:true})}catch(e){}" +
        "var H=Element.prototype.attachShadow;if(H)d(Element.prototype,'attachShadow',{value:function(o){var s=H.call(this,o);O.observe(s,{childList:true,subtree:true});return s},writable:false,configurable:false});" +
        "d(w,'open',{value:function(u){if(u&&!/^\\s*about:/i.test(u))location.href=u;return null},writable:true,configurable:true});" + // configurable: an app may have a variable "open" of its own
        "var A=w.AudioContext||w.webkitAudioContext,L=[];if(A){var B=function(o){var c=new A(o);L.push(c);return c};B.prototype=A.prototype;w.AudioContext=w.webkitAudioContext=B}" +
        "d(w,'__rest',{value:function(){L.forEach(function(c){if(c.state=='running'){c.__r=1;c.suspend()}});document.querySelectorAll('audio,video').forEach(function(m){m.pause()})}});" +
        "d(w,'__wake',{value:function(){L.forEach(function(c){if(c.__r){c.__r=0;c.resume()}})}})})();"

    /** Everything that is ours stands before the first character of the app, and on one line, so line numbers in errors stay true. */
    fun wrap(html: String) = "<!DOCTYPE html><meta charset=\"utf-8\"><meta http-equiv=\"Content-Security-Policy\" content=\"$POLICY\">" +
        "<meta http-equiv=\"x-dns-prefetch-control\" content=\"off\"><meta name=\"referrer\" content=\"no-referrer\"><script>$GUARD</script>" + html

    /** Loads nothing but data the page itself holds. */
    fun mayLoad(uri: Uri?) = uri?.scheme?.lowercase() in setOf("data", "blob", "about")
    fun nothing() = WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    @SuppressLint("SetJavaScriptEnabled")
    @Suppress("DEPRECATION")
    fun setup(w: WebView, fontScale: Float) {
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = false
            blockNetworkLoads = true; cacheMode = WebSettings.LOAD_CACHE_ONLY
            allowFileAccess = false; allowContentAccess = false; allowFileAccessFromFileURLs = false; allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false)
            setGeolocationEnabled(false); mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true; saveFormData = false; safeBrowsingEnabled = false // it would ask a server about the address
            useWideViewPort = true; loadWithOverviewMode = true; setSupportZoom(false)
            textZoom = (fontScale * 100).toInt().coerceIn(100, 130)
        }
        w.removeJavascriptInterface("searchBoxJavaBridge_"); w.removeJavascriptInterface("accessibility"); w.removeJavascriptInterface("accessibilityTraversal")
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.isLongClickable = true
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        // Workers ask for their files past the page's own client.
        try { ServiceWorkerController.getInstance().serviceWorkerWebSettings.apply { blockNetworkLoads = true; allowFileAccess = false; allowContentAccess = false } } catch (_: Throwable) { }
    }

    /** What the screen around the app has to know. */
    interface Host {
        fun loaded()
        /** An error in the browser's log; [uncaught] = the app's code stopped there. */
        fun problem(text: String, uncaught: Boolean)
        fun gone()
        fun alert(text: String, r: JsResult)
        fun confirm(text: String, r: JsResult)
        fun prompt(text: String, start: String, r: JsPromptResult)
        /** Something apps here can't do, in words for the user. */
        fun refused(what: String)
        fun reload()
    }

    /** [page]: the wrapped app, given again if the page loads itself anew (location.reload). */
    class Client(private val id: String, private val page: String, private val h: Host) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, r: WebResourceRequest): WebResourceResponse? = when {
            mayLoad(r.url) -> null
            r.isForMainFrame && r.method == "GET" && r.url.toString() == origin(id) ->
                WebResourceResponse("text/html", "utf-8", 200, "OK", mapOf("Content-Security-Policy" to POLICY, "Cache-Control" to "no-store"), ByteArrayInputStream(page.toByteArray()))
            else -> nothing()
        }
        override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
            // A tap that goes to the app's own address means "start again"; without a tap it could go on for ever.
            if (r.url?.toString()?.substringBefore('#')?.trimEnd('/') == origin(id).trimEnd('/')) { if (r.hasGesture()) view.post { h.reload() } }
            else if (r.hasGesture()) h.refused("האפליקציות כאן עובדות בלי אינטרנט, ולכן אי אפשר לפתוח קישורים")
            return true
        }
        @Deprecated("before Android 7") override fun shouldOverrideUrlLoading(view: WebView, url: String?) = true
        override fun onPageFinished(view: WebView, url: String?) = h.loaded()
        override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { h.gone(); return true }
        override fun onReceivedHttpAuthRequest(view: WebView, a: android.webkit.HttpAuthHandler, host: String?, realm: String?) = a.cancel()
        override fun onReceivedSslError(view: WebView, a: android.webkit.SslErrorHandler, e: android.net.http.SslError?) = a.cancel()
    }

    class Chrome(private val h: Host) : WebChromeClient() {
        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
            if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) { val s = m.message().orEmpty(); h.problem(s.take(400) + if (m.lineNumber() > 0) " (line ${m.lineNumber()})" else "", s.startsWith("Uncaught")) }
            return true
        }
        override fun onJsAlert(v: WebView, url: String?, message: String?, r: JsResult): Boolean { h.alert(message.orEmpty(), r); return true }
        override fun onJsConfirm(v: WebView, url: String?, message: String?, r: JsResult): Boolean { h.confirm(message.orEmpty(), r); return true }
        override fun onJsPrompt(v: WebView, url: String?, message: String?, start: String?, r: JsPromptResult): Boolean { h.prompt(message.orEmpty(), start.orEmpty(), r); return true }
        override fun onJsBeforeUnload(v: WebView, url: String?, message: String?, r: JsResult): Boolean { r.confirm(); return true }
        override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, m: Message?) = false
        override fun onPermissionRequest(r: PermissionRequest) = r.deny()
        override fun onGeolocationPermissionsShowPrompt(origin: String?, c: GeolocationPermissions.Callback) = c.invoke(origin, false, false)
        override fun onShowFileChooser(v: WebView, c: ValueCallback<Array<Uri>>, p: FileChooserParams?): Boolean { c.onReceiveValue(null); h.refused("האפליקציות כאן לא יכולות לפתוח קבצים מהטלפון"); return true }
        override fun getDefaultVideoPoster(): android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
    }

    /** A process of the apps has its own folder, apart from any other use of WebView. Before the first WebView. */
    fun ownFolder() { if (Build.VERSION.SDK_INT >= 28) try { WebView.setDataDirectorySuffix("apps") } catch (_: Throwable) { } }
}
