package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.DeviceType
import com.example.data.model.LanPeer
import com.example.data.model.LocalNetworkInfo
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.RadarBgDeep
import com.example.ui.theme.RadarBgMid
import com.example.ui.theme.RadarBorder
import com.example.ui.theme.RadarRingCyan
import com.example.ui.theme.RadarSignalAmber
import com.example.ui.theme.RadarSignalGreen
import com.example.ui.theme.RadarTextMuted
import com.example.ui.theme.RadarTextPrimary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

fun deviceTypeIcon(type: DeviceType): ImageVector = when (type) {
    DeviceType.PHONE -> Icons.Rounded.Smartphone
    DeviceType.TABLET -> Icons.Rounded.TabletMac
    DeviceType.LAPTOP -> Icons.Rounded.LaptopMac
    DeviceType.DESKTOP -> Icons.Rounded.Computer
    DeviceType.WEB -> Icons.Rounded.Language
}

@Composable
fun LocalRadarHeroCard(
    deviceAlias: String,
    deviceType: DeviceType,
    networkInfo: LocalNetworkInfo,
    serverRunning: Boolean,
    serverPort: Int,
    tlsActive: Boolean,
    pinEnabled: Boolean,
    peers: List<LanPeer>,
    onEditAlias: () -> Unit,
    onShowQr: () -> Unit,
    onCopyAddress: () -> Unit,
    onPeerClick: (LanPeer) -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "radar_anim")
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )

    val statusColor = when {
        serverRunning && networkInfo.isConnectedToLan -> RadarSignalGreen
        serverRunning -> RadarSignalAmber
        else -> Color(0xFFF87171)
    }
    val statusText = when {
        serverRunning && networkInfo.isConnectedToLan -> "Siap Menerima"
        serverRunning -> "Offline / Non-Wi-Fi"
        else -> "Server Berhenti"
    }
    val scheme = if (tlsActive) "https" else "http"
    val addressText = networkInfo.primaryIp?.let { "$it:$serverPort" } ?: "Port $serverPort"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = RadarBgDeep,
        border = BorderStroke(1.dp, RadarBorder),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(
                        colors = listOf(RadarBgMid, RadarBgDeep),
                        center = Offset(500f, 320f),
                        radius = 780f
                    )
                )
                .padding(18.dp)
        ) {
            // Top telemetry strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .border(1.dp, statusColor.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (tlsActive) {
                        TelemetryBadge(label = "TLS", color = RadarSignalGreen)
                    }
                    if (pinEnabled) {
                        TelemetryBadge(label = "PIN", color = RadarSignalAmber)
                    }
                    Surface(
                        onClick = onShowQr,
                        modifier = Modifier.testTag("radar_qr_button"),
                        shape = CircleShape,
                        color = RadarRingCyan.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, RadarRingCyan.copy(alpha = 0.35f))
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = "Tampilkan Kode QR perangkat",
                                tint = RadarRingCyan,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Animated Sonar Canvas with orbiting live peer nodes
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(214.dp),
                contentAlignment = Alignment.Center
            ) {
                val maxW = constraints.maxWidth.toFloat()
                val maxH = constraints.maxHeight.toFloat()
                val baseRadius = min(maxW, maxH) * 0.44f

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = min(size.width, size.height) * 0.46f

                    // Subtle crosshair grid
                    drawLine(
                        color = RadarRingCyan.copy(alpha = 0.08f),
                        start = Offset(center.x - maxR, center.y),
                        end = Offset(center.x + maxR, center.y),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawLine(
                        color = RadarRingCyan.copy(alpha = 0.08f),
                        start = Offset(center.x, center.y - maxR),
                        end = Offset(center.x, center.y + maxR),
                        strokeWidth = 1.dp.toPx()
                    )

                    // 3 static concentric rings
                    listOf(0.36f, 0.68f, 1.0f).forEachIndexed { idx, frac ->
                        drawCircle(
                            color = RadarRingCyan.copy(alpha = if (idx == 2) 0.24f else 0.14f),
                            radius = maxR * frac,
                            center = center,
                            style = Stroke(width = 1.2.dp.toPx())
                        )
                    }

                    // Dual expanding ping waves when online
                    if (serverRunning) {
                        val p1 = pulse
                        val p2 = (pulse + 0.5f) % 1f
                        listOf(p1, p2).forEach { p ->
                            drawCircle(
                                color = RadarRingCyan.copy(alpha = (1f - p) * 0.34f),
                                radius = maxR * (0.20f + 0.80f * p),
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }

                        // Sweeping sonar sector
                        rotate(degrees = sweepAngle, pivot = center) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    0.0f to Color.Transparent,
                                    0.78f to Color.Transparent,
                                    0.97f to RadarRingCyan.copy(alpha = 0.28f),
                                    1.0f to RadarRingCyan.copy(alpha = 0.55f),
                                    center = center
                                ),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = true,
                                topLeft = Offset(center.x - maxR, center.y - maxR),
                                size = androidx.compose.ui.geometry.Size(maxR * 2, maxR * 2)
                            )
                            drawLine(
                                color = RadarRingCyan.copy(alpha = 0.72f),
                                start = center,
                                end = Offset(center.x + maxR, center.y),
                                strokeWidth = 1.8.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }

                // Center Self Node
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF06B6D4), Color(0xFF0284C7))
                            )
                        )
                        .border(3.dp, Color(0xFF67E8F9).copy(alpha = 0.7f), CircleShape)
                        .clickable(onClick = onEditAlias),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = deviceTypeIcon(deviceType),
                        contentDescription = "Perangkat ini: $deviceAlias",
                        tint = Color(0xFF041421),
                        modifier = Modifier.size(32.dp)
                    )
                }

                // Real discovered peers placed cleanly around the outer orbit (up to 6 visible nodes)
                val visibleOrbitPeers = peers.take(6)
                visibleOrbitPeers.forEachIndexed { idx, peer ->
                    val angleRad = (-60.0 + idx * (360.0 / visibleOrbitPeers.size.coerceAtLeast(1))) * PI / 180.0
                    val ringFactor = if (idx % 2 == 0) 0.80f else 0.62f
                    val dx = (cos(angleRad) * baseRadius * ringFactor).roundToInt()
                    val dy = (sin(angleRad) * baseRadius * ringFactor).roundToInt()
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .offset { IntOffset(dx, dy) }
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onPeerClick(peer) }
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (peer.isTrusted) RadarSignalGreen else Color(0xFF1E293B))
                                .border(2.dp, RadarRingCyan, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = deviceTypeIcon(peer.deviceType),
                                contentDescription = peer.alias,
                                tint = if (peer.isTrusted) Color(0xFF041F15) else RadarTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = peer.alias.substringAfter(" - ").take(12),
                            fontSize = 10.sp,
                            color = RadarTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .background(RadarBgDeep.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Device Identity & IP Footer inside the hero radar
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF102036).copy(alpha = 0.9f),
                border = BorderStroke(1.dp, RadarBorder.copy(alpha = 0.9f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = deviceAlias,
                                style = MaterialTheme.typography.titleMedium,
                                color = RadarTextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(4.dp))
                            IconButton(
                                onClick = onEditAlias,
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("edit_alias_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Ubah nama panggilan perangkat",
                                    tint = RadarRingCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = networkInfo.interfaceLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = RadarTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Surface(
                        onClick = onCopyAddress,
                        modifier = Modifier.testTag("copy_local_ip_button"),
                        shape = RoundedCornerShape(12.dp),
                        color = RadarRingCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RadarRingCyan.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = addressText,
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = RadarRingCyan
                            )
                            Text(
                                text = "${scheme.uppercase()} • Salin",
                                fontFamily = MonoFontFamily,
                                fontSize = 9.5.sp,
                                color = RadarTextMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryBadge(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = if (label == "TLS") Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(12.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
