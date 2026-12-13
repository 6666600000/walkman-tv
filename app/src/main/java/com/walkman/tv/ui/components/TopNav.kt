package com.walkman.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.walkman.tv.ui.NavSection
import com.walkman.tv.ui.theme.AppColors

/**
 * Top navigation bar — brand on left, six nav items centered (4 sections + search + settings),
 * now-playing chip on right. 车机触控版：导航项统一走 TvPill（触摸可点），选中态是绿色
 * 半透明胶囊 + 绿字，焦点 / 按下态整块变绿。尺寸按车机触控放大（导航字 17sp、胶囊高约 48dp）。
 */
@Composable
fun TopNav(
    active: NavSection,
    onSelect: (NavSection) -> Unit,
    modifier: Modifier = Modifier,
    recommendFocusRequester: FocusRequester? = null,
    nowPlayingTitle: String? = null,
    nowPlayingPicURL: String? = null,
    nowPlayingIsPlaying: Boolean = false,
    onOpenPlayer: () -> Unit = {},
) {
    Box(modifier = modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp)) {
        // Left: brand
        Brand(modifier = Modifier.align(Alignment.CenterStart))

        // Center: 6 nav items
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavItem("推荐", active == NavSection.Recommend, focusRequester = recommendFocusRequester) {
                onSelect(NavSection.Recommend)
            }
            NavItem("排行榜", active == NavSection.Leaderboard) { onSelect(NavSection.Leaderboard) }
            NavItem("歌单", active == NavSection.Songlist) { onSelect(NavSection.Songlist) }
            NavItem("我的列表", active == NavSection.Library) { onSelect(NavSection.Library) }
            NavItem("搜索", active == NavSection.Search, icon = Icons.Filled.Search) { onSelect(NavSection.Search) }
            NavItemIconOnly(Icons.Filled.Settings, active == NavSection.Settings, contentDescription = "设置") {
                onSelect(NavSection.Settings)
            }
        }

        // Right: now-playing chip (only when a track is loaded)
        if (!nowPlayingTitle.isNullOrEmpty()) {
            NowPlayingChip(
                title = nowPlayingTitle,
                picURL = nowPlayingPicURL,
                isPlaying = nowPlayingIsPlaying,
                onClick = onOpenPlayer,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun Brand(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = AppColors.AccentGreen,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = "OneBeat",
            color = AppColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun NavItem(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    TvPill(
        onClick = onClick,
        selected = selected,
        shape = RoundedCornerShape(50),
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        focusRequester = focusRequester,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                fontSize = 17.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun NavItemIconOnly(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    TvPill(
        onClick = onClick,
        selected = selected,
        shape = CircleShape,
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(13.dp),
    ) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun NowPlayingChip(
    title: String,
    picURL: String?,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                rotation.animateTo(
                    rotation.value + 360f,
                    animationSpec = tween(durationMillis = 6000, easing = LinearEasing),
                )
            }
        }
    }
    // Underline-style chip: transparent background, green underline beneath the title.
    // 走 TvPill 所以触摸可点；聚焦 / 按下时整块变绿（原 tv Surface 的行为）。
    TvPill(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(AppColors.AccentGreen.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = rotation.value }
                            .clip(CircleShape),
                    ) {
                        Artwork(
                            picURL,
                            modifier = Modifier.size(20.dp),
                            shape = CircleShape,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Color.Black),
                    )
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    text = title,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(130.dp),
                )
            }
            // Thin green underline accent under the chip content.
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .width(168.dp)
                    .height(2.dp)
                    .background(AppColors.AccentGreen),
            )
        }
    }
}
