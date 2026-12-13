package com.walkman.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.CircularProgressIndicator
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.walkman.tv.data.model.Quality
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.ui.theme.AppColors
import coil.compose.AsyncImage

/** A focusable surface with green border + scale on focus — base for cards and rows.
 *  Pass [onLongClick] to wire long-press (touch or long-press OK).
 *
 *  车机触控版：同 TvPill，原 tv-material3 Surface 只认遥控器确认键，换成 Box +
 *  combinedClickable 后触摸点按 / 长按与确认键统一，焦点视觉自己驱动。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvFocusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    container: Color = AppColors.Card,
    focusedContainer: Color = AppColors.CardElevated,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val active = focused || pressed
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "focusableScale")
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (active) focusedContainer else container, shape)
            .border(
                width = if (active) 2.dp else 0.dp,
                color = if (active) AppColors.AccentGreen else Color.Transparent,
                shape = shape,
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides AppColors.TextPrimary) {
            content()
        }
    }
}

/** Album/cover artwork via Coil with a music-note placeholder. */
@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    Box(modifier = modifier.clip(shape).background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) {
        if (url.isNullOrEmpty()) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = AppColors.TextMuted, modifier = Modifier.size(28.dp))
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun SourceChip(source: SourceID, modifier: Modifier = Modifier) {
    val tint = source.tint()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.16f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(source.displayName, color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun QualityBadge(qualities: List<Quality>, modifier: Modifier = Modifier) {
    val (label, tint) = when {
        qualities.contains(Quality.FLAC24) -> "Hi-Res" to AppColors.QualityHires
        qualities.contains(Quality.FLAC) -> "SQ" to AppColors.QualityLossless
        qualities.contains(Quality.K320) -> "HQ" to AppColors.QualityHq
        else -> return
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(tint.copy(alpha = 0.18f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = AppColors.AccentGreen)
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = AppColors.TextSecondary, fontSize = 17.sp)
    }
}

fun SourceID.tint(): Color = when (this) {
    SourceID.KW -> AppColors.SourceKw
    SourceID.KG -> AppColors.SourceKg
    SourceID.TX -> AppColors.SourceTx
    SourceID.WY -> AppColors.SourceWy
    SourceID.MG -> AppColors.SourceMg
    SourceID.LOCAL -> AppColors.SourceLocal
}

/**
 * Lazy-list keys must be unique, or Compose crashes ("Key … was already used") the moment the
 * duplicate scrolls into view — and platform search/list APIs (酷狗 especially) do return the same
 * song twice. Keeps the natural key for the first occurrence and suffixes repeats, so lists whose
 * click handlers depend on the index (play queue = list order) can keep every row.
 */
fun uniqueKeys(keys: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return keys.map { k ->
        val n = (seen[k] ?: 0) + 1
        seen[k] = n
        if (n == 1) k else "$k#$n"
    }
}
