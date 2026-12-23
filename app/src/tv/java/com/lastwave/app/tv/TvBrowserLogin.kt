package com.lastwave.app.tv

import android.annotation.SuppressLint
import android.net.Uri
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lastwave.app.data.spotify.SpotifyLoginUrls
import com.lastwave.app.ui.settings.LoginPopupClient
import com.lastwave.app.ui.settings.browserUserAgent
import kotlinx.coroutines.delay

internal enum class TvLoginProvider(val title: String, val loginUrl: String) {
    YOUTUBE("YouTube Music", "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26hl%3Den%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F&hl=en"),
    SPOTIFY("Spotify", SpotifyLoginUrls.LOGIN_URL),
    /** Phone only: its swipe check can't be done with a remote. */
    SOUNDCLOUD("SoundCloud", ""),
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TvBrowserLoginDialog(
    provider: TvLoginProvider,
    busy: Boolean,
    status: String?,
    onCookie: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var popups by remember { mutableStateOf<LoginPopupClient?>(null) }
    var popup by remember { mutableStateOf<WebView?>(null) }
    // Whatever is on top: a "Continue with Google" window covers the page that opened it.
    fun page() = popup ?: browser
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attemptedCookie by remember { mutableStateOf<String?>(null) }
    val busyNow by rememberUpdatedState(busy)
    val connect by rememberUpdatedState(onCookie)
    val controls = remember { FocusRequester() }

    fun capture() {
        if (busyNow) return
        val cookie = runCatching { provider.readSession(browser?.url) }.getOrNull()
        if (cookie != null && cookie != attemptedCookie) {
            attemptedCookie = cookie
            error = null
            connect(cookie)
        }
    }

    LaunchedEffect(browser, busy) {
        while (browser != null && !busyNow) { capture(); delay(1_200L) }
    }
    DisposableEffect(Unit) {
        onDispose {
            popups?.closePopup()
            val view = browser
            browser = null
            view?.releaseLoginBrowser()
        }
    }
    Dialog(
        onDismissRequest = {
            if (page()?.hasFocus() == true) controls.requestFocus() else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        // Shrink the page above the keyboard; panning left the field being typed in hidden behind it.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        Surface(Modifier.fillMaxSize().padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical), shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // One row, so the page below gets the height.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(provider.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (browser != null) {
                        TvButton("Use page", { page()?.requestFocus() })
                        TvButton("Previous", { page()?.traverseLoginField(true) })
                        TvButton("Next", { page()?.traverseLoginField(false) })
                        TvButton("Go back", {
                            val page = page()
                            if (page?.canGoBack() == true) page.goBack() else popups?.closePopup()
                        })
                        TvButton("Reload", { error = null; page()?.reload() })
                    }
                    TvButton("Close", onDismiss, Modifier.focusRequester(controls))
                }
                Text("Press Back on the remote to reach these buttons.", style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            val holder = FrameLayout(context)
                            var created: WebView? = null
                            try {
                                val view = WebView(context).also { created = it; browser = it }
                                view.settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    setSupportMultipleWindows(true)
                                    if (provider != TvLoginProvider.SPOTIFY) userAgentString = browserUserAgent(userAgentString)
                                }
                                view.webChromeClient = LoginPopupClient(holder, onPopup = { popup = it; it?.reconnectKeyboardOnOk() }) { loading = it < 100 }
                                    .also { popups = it }
                                // The remote should work on the page straight away, without choosing "Use page" first.
                                var opened = false
                                view.webViewClient = object : WebViewClient() {
                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) { capture() }
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        loading = false
                                        if (!opened) { opened = true; view?.requestFocus() }
                                        capture()
                                    }
                                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, failure: WebResourceError?) {
                                        if (request?.isForMainFrame == true) {
                                            loading = false
                                            error = "Could not load sign-in. Reload the page, or sign in from your phone instead."
                                        }
                                    }
                                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                        val active = view != null && browser === view
                                        if (active) browser = null
                                        view?.releaseLoginBrowser(rendererGone = true)
                                        if (active) {
                                            loading = false
                                            error = "The sign-in browser stopped. Close this window and retry, or sign in from your phone."
                                            controls.requestFocus()
                                        }
                                        return true
                                    }
                                }
                                view.reconnectKeyboardOnOk()
                                holder.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                val cookies = CookieManager.getInstance()
                                cookies.setAcceptCookie(true)
                                cookies.setAcceptThirdPartyCookies(view, true)
                                // Spotify's post-auth predicate assumes every cookie came from this sign-in.
                                cookies.removeAllCookies {
                                    if (browser === view) {
                                        runCatching {
                                            cookies.flush()
                                            WebStorage.getInstance().deleteAllData()
                                            view.loadUrl(provider.loginUrl)
                                        }.onFailure {
                                            browser = null
                                            view.releaseLoginBrowser()
                                            loading = false
                                            error = "Could not start sign-in. Close this window and sign in from your phone instead."
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                                browser = null
                                created?.releaseLoginBrowser()
                                loading = false
                                error = "Android System WebView is unavailable. Close this window and sign in from your phone instead."
                            } catch (_: LinkageError) {
                                browser = null
                                created?.releaseLoginBrowser()
                                loading = false
                                error = "This TV's WebView is incompatible. Close this window and sign in from your phone instead."
                            }
                            holder
                        },
                    )
                    if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val message = if (busy) "Connecting…" else error ?: status
                if (message != null) Text(message, style = MaterialTheme.typography.bodyLarge)
            }
        }
        LaunchedEffect(Unit) { controls.requestFocus() }
    }
}

/** Sign-in pages focus their first field themselves, sometimes before the keyboard is attached to it. */
private fun WebView.reconnectKeyboardOnOk() = setOnKeyListener { view, code, event ->
    if (code == KeyEvent.KEYCODE_DPAD_CENTER && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
        val keyboard = view.context.getSystemService(InputMethodManager::class.java)
        if (keyboard?.isAcceptingText == false) keyboard.restartInput(view)
    }
    false
}

private fun WebView.traverseLoginField(previous: Boolean) {
    requestFocus()
    val meta = if (previous) KeyEvent.META_SHIFT_ON else 0
    dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, 0, meta))
    dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, 0, meta))
}

private fun WebView.releaseLoginBrowser(rendererGone: Boolean = false) {
    runCatching { (parent as? ViewGroup)?.removeView(this) }
    if (!rendererGone) runCatching { stopLoading() }
    runCatching { destroy() }
}

private fun TvLoginProvider.readSession(url: String?): String? {
    if (url == null) return null
    val cookies = CookieManager.getInstance()
    cookies.flush()
    if (this == TvLoginProvider.SPOTIFY) {
        if (!SpotifyLoginUrls.isPostAuth(url)) return null
        return listOf(url, "https://accounts.spotify.com", "https://open.spotify.com")
            .flatMap { cookies.getCookie(it).orEmpty().split(';') }
            .firstNotNullOfOrNull { part ->
                val pair = part.trim().split('=', limit = 2)
                pair.getOrNull(1)?.trim()?.takeIf { pair[0].equals("sp_dc", true) && it.isNotBlank() }
            }
    }
    val uri = Uri.parse(url)
    if (uri.scheme != "https" || uri.host !in setOf("music.youtube.com", "www.youtube.com", "youtube.com")) return null
    val merged = linkedMapOf<String, String>()
    for (domain in listOf("https://music.youtube.com", "https://www.youtube.com", "https://accounts.google.com", "https://youtube.com")) {
        for (part in cookies.getCookie(domain).orEmpty().split(';')) {
            val pair = part.trim().split('=', limit = 2)
            if (pair.size == 2 && pair[0].isNotBlank() && pair[1].isNotBlank()) merged[pair[0]] = pair[1]
        }
    }
    if (merged.keys.none { it in setOf("SAPISID", "__Secure-3PAPISID") } ||
        merged.keys.none { it in setOf("SID", "__Secure-3PSID") }) return null
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
}
