package com.lastwave.app.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun TvNoticeDialog(message: String, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(0.75f),
            shape = RoundedCornerShape(24.dp),
            color = TvColors.DrawerBg,
            contentColor = TvColors.Cream,
            border = BorderStroke(1.dp, TvColors.Hairline),
            shadowElevation = 20.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(message, style = MaterialTheme.typography.titleMedium, color = TvColors.Cream)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TvPillButton("OK", onDismiss, Modifier.focusRequester(close), style = TvPillStyle.Primary)
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    }
}
