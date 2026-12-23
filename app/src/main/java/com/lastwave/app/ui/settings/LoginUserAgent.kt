package com.lastwave.app.ui.settings

/** Google refuses sign-in ("may not be secure") from embedded browsers, which it spots by these WebView markers. */
internal fun browserUserAgent(webViewDefault: String?): String =
    webViewDefault.orEmpty()
        .replace("; wv", "")
        .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
        .ifBlank { "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36" }
