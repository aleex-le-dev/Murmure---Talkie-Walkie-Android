package com.alex.murmure.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.alex.murmure.ui.theme.AvatarTints
import com.alex.murmure.ui.theme.LocalSignals
import kotlin.math.PI
import kotlin.math.sin

private val MarkHeights = listOf(20f, 36f, 16f, 36f, 20f)

/** Logo : cinq barres de voix, deux crêtes. [animated] les fait onduler. */
@Composable
fun VoiceMark(color: Color, modifier: Modifier = Modifier, animated: Boolean = false) {
    val phase = if (animated) {
        rememberInfiniteTransition(label = "voix").animateFloat(
            0f, (2 * PI).toFloat(),
            infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "phase"
        )
    } else null
    Canvas(modifier) {
        val unit = minOf(size.width / 45.6f, size.height / 36f)
        val bar = 5.6f * unit
        MarkHeights.forEachIndexed { i, h ->
            val factor = if (phase == null) 1f else 0.7f + 0.3f * sin(phase.value + i * 1.3f)
            val height = h * unit * factor
            drawRoundRect(
                color,
                topLeft = Offset(center.x + (i - 2) * 10f * unit - bar / 2, center.y - height / 2),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2)
            )
        }
    }
}

/** Photo du proche, ou son initiale sur une teinte qui lui est propre. */
@Composable
fun Avatar(
    pseudo: String,
    modifier: Modifier = Modifier,
    photoUrl: String = "",
    size: Dp = 48.dp,
    online: Boolean = false,
) {
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape)
                .background(AvatarTints[pseudo.lowercase().hashCode().mod(AvatarTints.size)]),
            contentAlignment = Alignment.Center
        ) {
            Text(
                pseudo.take(1).uppercase(), color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontSize = (size.value * 0.4f).sp, lineHeight = (size.value * 0.5f).sp
            )
            if (photoUrl.isNotBlank()) {
                AsyncImage(photoUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        if (online) {
            Box(
                Modifier.size(size * 0.3f).align(Alignment.BottomEnd)
                    .background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp)
                    .background(LocalSignals.current.online, CircleShape)
            )
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    icon: (@Composable () -> Unit)? = null,
) {
    Button(
        onClick = onClick, enabled = enabled && !busy, colors = colors,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(22.dp), strokeWidth = 2.dp, color = LocalContentColor.current
            )
        } else {
            icon?.let { it(); Spacer(Modifier.width(12.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        VoiceMark(MaterialTheme.colorScheme.outline, Modifier.size(64.dp, 50.dp))
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SectionTitle(text: String) = Text(
    text, Modifier.padding(start = 4.dp, top = 20.dp, bottom = 10.dp),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** Contenu centré qui défile quand même : sans ça, « tirer pour actualiser » ne réagit pas. */
@Composable
fun CenteredScroll(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.lazy.LazyColumn(modifier) {
        item { Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) { content() } }
    }
}
