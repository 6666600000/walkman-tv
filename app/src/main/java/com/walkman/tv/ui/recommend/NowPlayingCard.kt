package com.walkman.tv.ui.recommend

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
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.walkman.tv.ui.components.Artwork
import com.walkman.tv.ui.components.TvFocusable
import com.walkman.tv.ui.components.TvPill
import com.walkman.tv.ui.theme.AppColors
import kotlinx.coroutines.launch

/**
 * 首页左侧大播放卡（v3，参考酷我音乐车机版）：大封面（点按进全屏播放页）+
 * 歌名 / 歌手 / 当前歌词行（绿字）+ 可拖进度条（两端时间）+ 控制行
 * （收藏 / 上一首 / 绿色大圆播放暂停 / 下一首 / 队列）。
 * 自己订阅 controller.state，1Hz 位置 ticker 只重组这张卡。
 * 宽 280dp：效果图约 264，但五键控制行要塞下 ≥44dp 触控目标，略放宽。
 */
@Composable
fun NowPlayingCard(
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
            .width(280.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.BgPanel)
            .padding(16.dp),
    ) {
        // 封面占剩余高度并自适应缩小：窗口比设计高矮（状态栏/手势条占位、
        // 系统字体放大）时先缩封面，保证下方歌名/进度/控制行不被挤出卡片。
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            val coverSize = minOf(maxWidth, maxHeight)
            TvFocusable(
                onClick = onOpenPlayer,
                shape = RoundedCornerShape(16.dp),
                container = Color.Transparent,
                focusedContainer = Color.Transparent,
                modifier = Modifier.size(coverSize),
            ) {
                Artwork(
                    track?.picURL,
                    modifier = Modifier.size(coverSize),
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = track?.name ?: "暂无播放",
            color = AppColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                track == null -> "去右侧点歌开始吧"
                state.resolving -> "${track.singer} · 解析中…"
                else -> track.singer
            },
            color = AppColors.TextSecondary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        val lyricLine = if (track != null) {
            val active = LyricParser.activeIndex(state.positionMs / 1000.0, lyrics)
            lyrics.getOrNull(active)?.text?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        // 固定高度占位，歌词行出现/消失时下方不跳动
        Box(modifier = Modifier.fillMaxWidth().height(22.dp)) {
            if (lyricLine != null) {
                Text(
                    text = lyricLine,
                    color = AppColors.AccentGreen,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        CardProgressLine(
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onSeek = { controller.seekTo(it) },
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(formatMs(state.positionMs), color = AppColors.TextMuted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(formatMs(state.durationMs), color = AppColors.TextMuted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        if (track != null) {
            val faved = love.tracks.any { it.id == track.id }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardCircleButton(
                    icon = if (faved) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    tint = if (faved) AppColors.Danger else AppColors.TextPrimary,
                    contentDescription = "收藏",
                    buttonSize = 44.dp,
                    iconSize = 22.dp,
                ) {
                    scope.launch { appContainer.libraryStore.toggleFavorite(track) }
                }
                CardCircleButton(
                    Icons.Filled.SkipPrevious,
                    contentDescription = "上一首",
                    buttonSize = 48.dp,
                    iconSize = 24.dp,
                ) { controller.prev() }
                // 播放 / 暂停：绿色大圆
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
                        modifier = Modifier.size(28.dp),
                    )
                }
                CardCircleButton(
                    Icons.Filled.SkipNext,
                    contentDescription = "下一首",
                    buttonSize = 48.dp,
                    iconSize = 24.dp,
                ) { controller.next() }
                CardCircleButton(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "播放队列",
                    buttonSize = 44.dp,
                    iconSize = 22.dp,
                ) { onOpenQueue() }
            }
        }
    }
}

@Composable
private fun CardCircleButton(
    icon: ImageVector,
    tint: Color = AppColors.TextPrimary,
    contentDescription: String? = null,
    buttonSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val pad = (buttonSize - iconSize) / 2
    TvPill(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(pad),
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 播放卡进度条：触控区 28dp 高，线 4dp 居中，点按定位 / 横拖预览松手 seek。 */
@Composable
private fun CardProgressLine(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val shownMs = dragMs ?: positionMs
    val fraction = if (durationMs > 0) (shownMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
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
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(AppColors.Card),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(AppColors.AccentGreen),
        )
        if (durationMs > 0) {
            val thumbSize = if (dragMs != null) 16.dp else 12.dp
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

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}
