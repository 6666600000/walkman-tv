package com.walkman.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.walkman.tv.playback.LyricParser
import com.walkman.tv.ui.appContainer
import com.walkman.tv.ui.theme.AppColors
import kotlinx.coroutines.launch

/**
 * 底部常驻播放条（v2，参考 QQ音乐车机版）：除全屏播放页外所有页面底部常驻，
 * 任何页面都能切歌。顶边一条进度线（点按定位 / 横拖预览松手 seek，逻辑同播放页
 * ProgressBar 的触控部分）；左封面 + 歌名 + 歌手·当前歌词行（点按进全屏播放页）；
 * 右收藏 / 上一首 / 播放暂停（绿色大圆）/ 下一首 / 队列。
 * 自己订阅 controller.state（1Hz 位置 ticker 只重组这一条，不牵连 Root）。
 * 播放控制全部走现有 PlaybackController，不改播放核心。
 */
@Composable
fun PlaybackBar(
    onOpenPlayer: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val controller = appContainer.playbackController
    val state by controller.state.collectAsState()
    val lyrics by controller.lyrics.collectAsState()
    val love by appContainer.libraryStore.love.collectAsState()
    val scope = rememberCoroutineScope()
    val track = state.currentTrack

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
            .background(AppColors.BgPanel),
    ) {
        ThinProgressLine(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onSeek = { controller.seekTo(it) },
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左：封面 + 歌名 / 歌手·歌词，整块点按进全屏播放页
            TvFocusable(
                onClick = onOpenPlayer,
                shape = RoundedCornerShape(12.dp),
                container = Color.Transparent,
                focusedContainer = AppColors.CardElevated,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        track?.picURL,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(8.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = track?.name ?: "暂无播放",
                            color = AppColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val lyricLine = if (track != null) {
                            val active = LyricParser.activeIndex(state.positionMs / 1000.0, lyrics)
                            lyrics.getOrNull(active)?.text?.takeIf { it.isNotBlank() }
                        } else {
                            null
                        }
                        val subtitle = when {
                            track == null -> "去推荐里点歌开始吧"
                            state.resolving -> "${track.singer} · 解析中…"
                            lyricLine != null -> "${track.singer} · $lyricLine"
                            else -> track.singer
                        }
                        Text(
                            text = subtitle,
                            color = AppColors.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (track != null) {
                Spacer(Modifier.width(16.dp))
                val faved = love.tracks.any { it.id == track.id }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarCircleButton(
                        icon = if (faved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        tint = if (faved) AppColors.Danger else AppColors.TextPrimary,
                        contentDescription = "收藏",
                    ) {
                        scope.launch { appContainer.libraryStore.toggleFavorite(track) }
                    }
                    BarCircleButton(Icons.Filled.SkipPrevious, contentDescription = "上一首") {
                        controller.prev()
                    }
                    // 播放 / 暂停：绿色大圆（containerColor 直接给品牌绿，图标深色）
                    TvPill(
                        onClick = { controller.togglePlay() },
                        shape = CircleShape,
                        containerColor = AppColors.AccentGreen,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Icon(
                            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            tint = AppColors.BgDeep,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    BarCircleButton(Icons.Filled.SkipNext, contentDescription = "下一首") {
                        controller.next()
                    }
                    BarCircleButton(
                        Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "播放队列",
                    ) { onOpenQueue() }
                }
            }
        }
    }
}

@Composable
private fun BarCircleButton(
    icon: ImageVector,
    tint: Color = AppColors.TextPrimary,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    TvPill(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(13.dp),
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 播放条顶边的细进度线：触控区 16dp 高，线 3dp 贴顶边，带圆点 thumb。 */
@Composable
private fun ThinProgressLine(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val shownMs = dragMs ?: positionMs
    val fraction = if (durationMs > 0) (shownMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectTapGestures { offset ->
                    val f = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek((f * durationMs).toLong())
                }
            }
            .pointerInput(durationMs) {
                if (durationMs <= 0) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        dragMs = (f * durationMs).toLong()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragMs = (f * durationMs).toLong()
                    },
                    onDragEnd = {
                        dragMs?.let { onSeek(it) }
                        dragMs = null
                    },
                    onDragCancel = { dragMs = null },
                )
            },
    ) {
        // 轨道
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .align(Alignment.TopStart)
                .background(AppColors.Card),
        )
        // 已播部分
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(3.dp)
                .align(Alignment.TopStart)
                .background(AppColors.AccentGreen),
        )
        // thumb（拖动时放大）
        if (durationMs > 0) {
            val thumbSize = if (dragMs != null) 14.dp else 11.dp
            Box(
                modifier = Modifier
                    .offset(x = maxWidth * fraction - thumbSize / 2, y = 0.dp)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}
