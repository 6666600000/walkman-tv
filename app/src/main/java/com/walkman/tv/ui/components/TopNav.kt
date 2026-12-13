package com.walkman.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.walkman.tv.ui.NavSection
import com.walkman.tv.ui.theme.AppColors

/**
 * 顶部横排导航（v3，参考酷我音乐车机版）：左品牌，中间 tab 胶囊
 * （推荐 / 排行榜 / 歌单 / 我的列表，选中 = 绿半透明底 + 绿字），
 * 右侧大搜索框（点按进搜索页）+ 设置齿轮。路由仍是 RootScreen 的
 * section 状态，这里只发 onSelect。
 */
@Composable
fun TopNav(
    active: NavSection,
    onSelect: (NavSection) -> Unit,
    modifier: Modifier = Modifier,
    recommendFocusRequester: FocusRequester? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 品牌
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = AppColors.AccentGreen,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "OneBeat",
            color = AppColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TopNavTab("推荐", active == NavSection.Recommend, recommendFocusRequester) {
                onSelect(NavSection.Recommend)
            }
            TopNavTab("排行榜", active == NavSection.Leaderboard) {
                onSelect(NavSection.Leaderboard)
            }
            TopNavTab("歌单", active == NavSection.Songlist) {
                onSelect(NavSection.Songlist)
            }
            TopNavTab("我的列表", active == NavSection.Library) {
                onSelect(NavSection.Library)
            }
        }
        Spacer(Modifier.weight(1f))
        // 搜索框（点按进搜索页）
        TvFocusable(
            onClick = { onSelect(NavSection.Search) },
            shape = RoundedCornerShape(50),
            container = Color.White.copy(alpha = 0.08f),
            focusedContainer = AppColors.CardElevated,
            modifier = Modifier.width(250.dp).height(48.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = AppColors.TextMuted,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "搜索歌曲、歌手",
                    color = if (active == NavSection.Search) AppColors.AccentGreen else AppColors.TextMuted,
                    fontSize = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        TvPill(
            onClick = { onSelect(NavSection.Settings) },
            selected = active == NavSection.Settings,
            shape = CircleShape,
            containerColor = Color.White.copy(alpha = 0.08f),
            contentPadding = PaddingValues(12.dp),
        ) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = "设置",
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun TopNavTab(
    label: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    TvPill(
        onClick = onClick,
        selected = selected,
        shape = RoundedCornerShape(50),
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 0.dp),
        focusRequester = focusRequester,
        modifier = Modifier.height(48.dp),
    ) {
        Text(
            text = label,
            fontSize = 18.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
