package com.lastwave.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import java.util.concurrent.atomic.AtomicBoolean

/** Full-screen QR scanner with a clean square viewfinder box and corner brackets (no barcode laser). */
class QrScannerActivity : ComponentActivity() {

    private val delivered = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Scan QR Code"
        val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: "Center the QR code inside the frame"

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                QrScannerScreen(
                    title = title,
                    subtitle = subtitle,
                    onClose = {
                        setResult(RESULT_CANCELED)
                        finish()
                    },
                    onScanned = { text ->
                        if (delivered.compareAndSet(false, true)) {
                            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, text))
                            finish()
                        }
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "qr_title"
        const val EXTRA_SUBTITLE = "qr_subtitle"
        const val EXTRA_RESULT = "qr_result"

        fun createIntent(
            context: Context,
            title: String = "Scan TV QR Code",
            subtitle: String = "Point your camera at the QR code on your TV",
        ): Intent = Intent(context, QrScannerActivity::class.java)
            .putExtra(EXTRA_TITLE, title)
            .putExtra(EXTRA_SUBTITLE, subtitle)
    }
}

@Composable
private fun QrScannerScreen(
    title: String,
    subtitle: String,
    onClose: () -> Unit,
    onScanned: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var requestedOnce by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var barcodeView by remember { mutableStateOf<BarcodeView?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(hasPermission) {
        if (!hasPermission && !requestedOnce) {
            requestedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner, barcodeView, hasPermission) {
        val view = barcodeView
        if (view != null && hasPermission) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> view.resume()
                    Lifecycle.Event.ON_PAUSE -> view.pause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                view.resume()
            }
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                view.setTorch(false)
                view.pause()
            }
        } else {
            onDispose { }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF09090B)),
    ) {
        if (hasPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    BarcodeView(ctx).apply {
                        decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
                        decodeContinuous(
                            object : BarcodeCallback {
                                override fun barcodeResult(result: BarcodeResult?) {
                                    val text = result?.text
                                    if (!text.isNullOrBlank()) {
                                        pause()
                                        onScanned(text)
                                    }
                                }
                            },
                        )
                        barcodeView = this
                    }
                },
            )

            // Dimmed backdrop with a centered square rounded cutout and four clean corner brackets.
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
            ) {
                val framePx = (minOf(size.width, size.height) * 0.68f).coerceAtMost(276.dp.toPx())
                val left = (size.width - framePx) / 2f
                val top = (size.height - framePx) / 2f - 20.dp.toPx()
                val corner = 24.dp.toPx()

                drawRect(Color.Black.copy(alpha = 0.64f))
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(framePx, framePx),
                    cornerRadius = CornerRadius(corner, corner),
                    blendMode = BlendMode.Clear,
                )

                // Subtle hairline outline around the square window
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    topLeft = Offset(left, top),
                    size = Size(framePx, framePx),
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = 1.dp.toPx()),
                )

                // Four crisp corner brackets
                val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val arm = 34.dp.toPx()
                val r = corner
                val right = left + framePx
                val bottom = top + framePx
                val bracketColor = Color(0xFFF4EFE8)

                // Top-left
                drawPath(
                    Path().apply {
                        moveTo(left, top + arm)
                        lineTo(left, top + r)
                        quadraticTo(left, top, left + r, top)
                        lineTo(left + arm, top)
                    },
                    color = bracketColor,
                    style = stroke,
                )
                // Top-right
                drawPath(
                    Path().apply {
                        moveTo(right - arm, top)
                        lineTo(right - r, top)
                        quadraticTo(right, top, right, top + r)
                        lineTo(right, top + arm)
                    },
                    color = bracketColor,
                    style = stroke,
                )
                // Bottom-left
                drawPath(
                    Path().apply {
                        moveTo(left, bottom - arm)
                        lineTo(left, bottom - r)
                        quadraticTo(left, bottom, left + r, bottom)
                        lineTo(left + arm, bottom)
                    },
                    color = bracketColor,
                    style = stroke,
                )
                // Bottom-right
                drawPath(
                    Path().apply {
                        moveTo(right - arm, bottom)
                        lineTo(right - r, bottom)
                        quadraticTo(right, bottom, right, bottom - r)
                        lineTo(right, bottom - arm)
                    },
                    color = bracketColor,
                    style = stroke,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = Color(0xFFF4EFE8),
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Camera access needed",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF4EFE8),
                )
                Text(
                    text = "Allow camera permission to scan the QR code shown on your TV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8B2AB),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Allow camera")
                }
            }
        }

        // Top overlay controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.52f)) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close scanner", tint = Color(0xFFF4EFE8))
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF4EFE8),
            )
            if (hasPermission) {
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.52f)) {
                    IconButton(
                        onClick = {
                            torchOn = !torchOn
                            barcodeView?.setTorch(torchOn)
                        },
                    ) {
                        Icon(
                            imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                            contentDescription = if (torchOn) "Turn off flashlight" else "Turn on flashlight",
                            tint = if (torchOn) Color(0xFFF6C2CE) else Color(0xFFF4EFE8),
                        )
                    }
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }
        }

        // Bottom guidance pill
        if (hasPermission) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 34.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color(0xCC121216),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFF4EFE8),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }
}
