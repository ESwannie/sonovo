package com.lastwave.app.ui.feed

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.lastwave.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Welcome card at the top of Home. Its colour comes from the artwork of the last song played, so it changes with what you listened to. */
@Composable
internal fun GreetingHero(
    title: String,
    subtitle: String,
    resumeTitle: String?,
    artworkUrl: String?,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = rememberArtworkTint(artworkUrl) ?: MaterialTheme.colorScheme.primaryContainer
    val base by animateColorAsState(tint, tween(600), label = "greetingTint")
    // White text needs a darker card than the raw swatch, whatever the cover looks like.
    val gradient = Brush.linearGradient(listOf(lerp(base, Color.Black, 0.25f), lerp(base, Color.Black, 0.62f)))
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(gradient)
            .padding(24.dp)
            .heightIn(min = 200.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.padding(top = 8.dp),
        )
        if (resumeTitle != null) {
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier.padding(top = 18.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.feed_greeting_resume, resumeTitle), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun rememberArtworkTint(url: String?): Color? {
    val context = LocalContext.current.applicationContext
    val tint = remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val rgb = withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context).data(url)
                    .size(64, 64).precision(Precision.EXACT).allowHardware(false).build()
                val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                    ?: return@withContext null
                val palette = Palette.from(bitmap).maximumColorCount(12).generate()
                (palette.vibrantSwatch ?: palette.dominantSwatch)?.rgb
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        if (rgb != null) tint.value = Color(rgb)
    }
    return tint.value
}
