package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.util.QrCodeEncoder

@Composable
fun ScannableQrCode(
    content: String,
    size: Dp = 188.dp,
    modifier: Modifier = Modifier
) {
    val matrix = remember(content) { QrCodeEncoder.encode(content) }
    val cornerColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .size(size + 28.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .padding(14.dp)
            .semantics { contentDescription = "Kode QR untuk $content" },
        contentAlignment = Alignment.Center
    ) {
        if (matrix == null) {
            Text(
                text = "URL terlalu panjang",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF0F172A)
            )
        } else {
            Canvas(modifier = Modifier.size(size)) {
                val quietModules = 2
                val totalModules = matrix.size + quietModules * 2
                val cell = minOf(this.size.width, this.size.height) / totalModules
                val offsetX = (this.size.width - cell * totalModules) / 2f
                val offsetY = (this.size.height - cell * totalModules) / 2f

                val darkInk = Color(0xFF0B1221)
                for (r in 0 until matrix.size) {
                    for (c in 0 until matrix.size) {
                        if (matrix.get(r, c)) {
                            drawRect(
                                color = darkInk,
                                topLeft = Offset(
                                    offsetX + (c + quietModules) * cell,
                                    offsetY + (r + quietModules) * cell
                                ),
                                // Slight overlap avoids sub-pixel hairline gaps on high-DPI displays
                                size = Size(cell + 0.45f, cell + 0.45f)
                            )
                        }
                    }
                }

                // Precision subtle corner frame brackets outside quiet zone
                val bracket = cell * 2.2f
                val stroke = 2.6.dp.toPx()
                val pad = 1.dp.toPx()
                val w = this.size.width
                val h = this.size.height
                // Top-left
                drawLine(cornerColor, Offset(pad, pad), Offset(pad + bracket, pad), stroke, StrokeCap.Round)
                drawLine(cornerColor, Offset(pad, pad), Offset(pad, pad + bracket), stroke, StrokeCap.Round)
                // Top-right
                drawLine(cornerColor, Offset(w - pad - bracket, pad), Offset(w - pad, pad), stroke, StrokeCap.Round)
                drawLine(cornerColor, Offset(w - pad, pad), Offset(w - pad, pad + bracket), stroke, StrokeCap.Round)
                // Bottom-left
                drawLine(cornerColor, Offset(pad, h - pad), Offset(pad + bracket, h - pad), stroke, StrokeCap.Round)
                drawLine(cornerColor, Offset(pad, h - pad - bracket), Offset(pad, h - pad), stroke, StrokeCap.Round)
                // Bottom-right
                drawLine(cornerColor, Offset(w - pad - bracket, h - pad), Offset(w - pad, h - pad), stroke, StrokeCap.Round)
                drawLine(cornerColor, Offset(w - pad, h - pad - bracket), Offset(w - pad, h - pad), stroke, StrokeCap.Round)
            }
        }
    }
}
