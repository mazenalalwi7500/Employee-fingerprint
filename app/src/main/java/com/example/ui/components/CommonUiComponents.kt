package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.School
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import coil.compose.AsyncImage

@Composable
fun SabaUniversityShieldLogo(
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.25f))
            .background(Color(0xFF0F2B1D))
            .border(1.5.dp, Color(0xFF10B981), RoundedCornerShape(size * 0.25f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.12f)) {
            val w = this.size.width
            val h = this.size.height

            // Shield outline path
            val shieldPath = Path().apply {
                moveTo(w * 0.15f, h * 0.1f)
                lineTo(w * 0.85f, h * 0.1f)
                lineTo(w * 0.85f, h * 0.55f)
                cubicTo(w * 0.85f, h * 0.82f, w * 0.5f, h * 0.98f, w * 0.5f, h * 0.98f)
                cubicTo(w * 0.5f, h * 0.98f, w * 0.15f, h * 0.82f, w * 0.15f, h * 0.55f)
                close()
            }

            // Draw shield background gradient
            drawPath(
                path = shieldPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF065F46), Color(0xFF064E3B), Color(0xFF022C22))
                )
            )
            drawPath(
                path = shieldPath,
                color = Color(0xFF34D399),
                style = Stroke(width = w * 0.04f)
            )

            // Golden Sun / Sunrise at top
            drawCircle(
                color = Color(0xFFFBBF24),
                radius = w * 0.14f,
                center = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.36f)
            )

            // Mountain / Dam outline
            val mountainPath = Path().apply {
                moveTo(w * 0.22f, h * 0.62f)
                lineTo(w * 0.42f, h * 0.42f)
                lineTo(w * 0.55f, h * 0.52f)
                lineTo(w * 0.65f, h * 0.38f)
                lineTo(w * 0.78f, h * 0.62f)
                close()
            }
            drawPath(path = mountainPath, color = Color(0xFF047857))

            // Open Book of Knowledge at bottom of shield
            val bookPath = Path().apply {
                moveTo(w * 0.5f, h * 0.66f)
                lineTo(w * 0.28f, h * 0.70f)
                lineTo(w * 0.28f, h * 0.80f)
                lineTo(w * 0.5f, h * 0.76f)
                lineTo(w * 0.72f, h * 0.80f)
                lineTo(w * 0.72f, h * 0.70f)
                close()
            }
            drawPath(path = bookPath, color = Color.White)
            drawLine(
                color = Color(0xFF047857),
                start = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.66f),
                end = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.76f),
                strokeWidth = w * 0.03f
            )
        }
    }
}

@Composable
fun OrgLogoAvatar(
    logoBase64: String?,
    fallbackIcon: ImageVector,
    accentColor: Color,
    size: Dp = 46.dp,
    cornerRadius: Dp = 12.dp,
    orgName: String? = null,
    orgCode: String? = null
) {
    val isSabaUniversity = remember(orgName, orgCode) {
        val n = (orgName ?: "").lowercase()
        val c = (orgCode ?: "").lowercase()
        n.contains("سبأ") || n.contains("saba") || c == "uni" || c == "saba"
    }

    val isWebUrl = remember(logoBase64) {
        val s = logoBase64?.trim() ?: ""
        s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true)
    }

    val decodedBitmap: ImageBitmap? = remember(logoBase64) {
        if (logoBase64.isNullOrBlank() || isWebUrl) {
            null
        } else {
            try {
                val cleanBase64 = if (logoBase64.contains(",")) {
                    logoBase64.substringAfter(",")
                } else {
                    logoBase64
                }.trim()
                val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    if (decodedBitmap != null) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(accentColor.copy(alpha = 0.15f))
                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = decodedBitmap,
                contentDescription = "شعار المؤسسة",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cornerRadius))
            )
        }
    } else if (isWebUrl && !logoBase64.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(accentColor.copy(alpha = 0.15f))
                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = logoBase64,
                contentDescription = "شعار المؤسسة",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cornerRadius))
            )
        }
    } else if (isSabaUniversity) {
        SabaUniversityShieldLogo(
            modifier = Modifier,
            size = size
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(accentColor.copy(alpha = 0.15f))
                .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center
        ) {
            val initials = remember(orgName) {
                val parts = (orgName ?: "").trim().split("\\s+".toRegex()).filter { it.isNotBlank() }
                if (parts.size >= 2) {
                    "${parts[0].firstOrNull() ?: ""}${parts[1].firstOrNull() ?: ""}"
                } else if (parts.size == 1 && parts[0].length >= 2) {
                    parts[0].take(2)
                } else {
                    ""
                }
            }

            if (initials.isNotBlank() && fallbackIcon == Icons.Default.Business) {
                Text(
                    text = initials,
                    color = accentColor,
                    fontSize = (size.value * 0.35f).sp,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = "أيقونة المؤسسة",
                    tint = accentColor,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
    }
}

@Composable
fun GlassmorphicCard(
    modifier: Modifier = Modifier,
    borderColor: Color = DarkSurfaceBorder,
    backgroundColor: Color = DarkCardBg,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .shadow(12.dp, RoundedCornerShape(16.dp), spotColor = NeonCyan),
        colors = CardDefaults.cardColors(containerColor = backgroundColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun StatusBadge(
    text: String,
    color: Color = EmeraldGreen,
    containerColor: Color = EmeraldGreenContainer
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun StatMetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accentColor: Color = NeonCyan
) {
    Card(
        modifier = modifier
            .border(1.dp, accentColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = DarkCardBg),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = title,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = value,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
