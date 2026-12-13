package com.walkman.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.walkman.tv.ui.NavSection
import com.walkman.tv.ui.theme.AppColors

/**
 * 左侧竖导航（v2，参考 QQ音乐车机版）——替代原顶部 TopNav：离驾驶员近、常驻。
 * 宽 128dp（效果图 212/1600 × 设计宽 960），顶部品牌，导航项整行可点高 56dp，
 * 选中 = 绿色半透明圆角底 + 绿字（TvPill 的 selected 态），底部「设置」。
 * 搜索不在这里：入口移到推荐页顶部大搜索框；正在播放入口由底部播放条承担。
 * 路由仍是 RootScreen 的 section 状态，这里只发 onSelect。
 */
@Composable
fun SideNav(
    active: NavSection,
    onSelect: (NavSection) -> Unit,
    modifier: Modifier = Modifier,
    recommendFocusRequester: FocusRequester? = null,
) {
    Row(modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(128.dp)
                .fillMaxHeight()
                .background(AppColors.BgPanel)
                .padding(horizontal = 12.dp, vertical = 16.dp),
        ) {
            // 品牌
            Row(
                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = AppColors.AccentGreen,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "OneBeat",
                    color = AppColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SideNavItem(
                    label = "推荐",
                    icon = Icons.Filled.Home,
                    selected = active == NavSection.Recommend,
                    focusRequester = recommendFocusRequester,
                ) { onSelect(NavSection.Recommend) }
                SideNavItem(
                    label = "排行榜",
                    icon = Icons.Filled.Leaderboard,
                    selected = active == NavSection.Leaderboard,
                ) { onSelect(NavSection.Leaderboard) }
                SideNavItem(
                    label = "歌单",
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    selected = active == NavSection.Songlist,
                ) { onSelect(NavSection.Songlist) }
                SideNavItem(
                    label = "我的列表",
                    icon = Icons.Filled.LibraryMusic,
                    selected = active == NavSection.Library,
                ) { onSelect(NavSection.Library) }
            }
            Spacer(Modifier.weight(1f))
            SideNavItem(
                label = "设置",
                icon = Icons.Filled.Settings,
                selected = active == NavSection.Settings,
            ) { onSelect(NavSection.Settings) }
        }
        // 右侧分隔线
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.08f)),
        )
    }
}

@Composable
private fun SideNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    TvPill(
        onClick = onClick,
        selected = selected,
        shape = RoundedCornerShape(14.dp),
        containerColor = Color.Transparent,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        focusRequester = focusRequester,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
