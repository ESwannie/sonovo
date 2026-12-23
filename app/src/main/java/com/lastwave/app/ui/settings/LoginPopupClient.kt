package com.lastwave.app.ui.settings

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Shows "Continue with Google" and Apple pop-ups on top of the sign-in page, inside [host].
 * SoundCloud opens them as a blank window first; without pop-up support that blank page
 * replaced the sign-in page itself and left a white screen.
 *
 * The page needs `setSupportMultipleWindows(true)` for this to be called.
 */
internal class LoginPopupClient(
    private val host: ViewGroup,
    private val onPopup: (WebView?) -> Unit = {},
    private val onProgress: (Int) -> Unit,
) : WebChromeClient() {
    private var popup: WebView? = null

    override fun onProgressChanged(view: WebView?, newProgress: Int) = onProgress(newProgress)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val transport = resultMsg.obj as? WebView.WebViewTransport
        if (transport == null || !isUserGesture) return false
        closePopup()
        val window = WebView(view.context)
        popup = window
        window.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            userAgentString = view.settings.userAgentString
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(window, true)
        window.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                closePopup()
                return true
            }
        }
        window.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) = onProgress(newProgress)
            override fun onCloseWindow(window: WebView?) { closePopup() }
        }
        host.addView(window, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        transport.webView = window
        resultMsg.sendToTarget()
        // Posted so it runs after sendToTarget has put the real page in: focusing the empty view
        // tied the keyboard to a page that was then replaced, and it never opened.
        window.post { window.requestFocus() }
        onPopup(window)
        return true
    }

    /** Returns false when no pop-up was open. */
    fun closePopup(): Boolean {
        val window = popup ?: return false
        popup = null
        host.removeView(window)
        window.destroy()
        onPopup(null)
        return true
    }
}
