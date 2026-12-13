package com.walkman.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.walkman.tv.ui.theme.AppColors

/**
 * A focusable rounded "pill" surface — the base interactive element across the UI.
 *
 *   - default: dim card background, light text
 *   - selected (but not focused): accent-tinted bg + accent text + thin accent outline
 *   - focused / pressed: full-accent bg + dark text + scale + accent glow (wins over selected)
 *
 *  Pass [accent] to repurpose the same pill for non-brand semantics — most importantly
 *  `accent = AppColors.Danger` for destructive actions (exit, delete, clear) so the
 *  selected/focused state reads as a warning instead of "OK, proceed".
 *
 *  车机触控版：原先用 tv-material3 Surface(onClick)，它只响应遥控器焦点 + 确认键，车机触摸
 *  点按不触发（上游 issue #25 / #28）。改成 Box + combinedClickable：触摸点按 / 长按和遥控器
 *  确认键（combinedClickable 内部处理 Enter）走同一条路，焦点视觉（背景 / 边框 / 缩放 / 光晕）
 *  用 onFocusChanged + pressed 态自己驱动，颜色逻辑与原 Surface 版保持一致。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = AppColors.NavInactiveBg,
    accent: Color = AppColors.BrandPrimary,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
    focusRequester: FocusRequester? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val active = focused || pressed
    val selectedBg = accent.copy(alpha = 0.30f)
    val selectedOutline = accent.copy(alpha = 0.55f)
    // Focus border colour: use the brighter Focus token when the pill is on the brand path,
    // otherwise stay on the accent itself so danger / warning pills don't drift back to green.
    val focusBorder = if (accent == AppColors.BrandPrimary) AppColors.Focus else accent
    val bg = when {
        active -> accent
        selected -> selectedBg
        else -> containerColor
    }
    val contentColor = when {
        active -> AppColors.BgDeep
        selected -> accent
        else -> AppColors.TextPrimary
    }
    // 1.08 — a touch more lift for the far viewing distance (TV remote focus).
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "pillScale")
    Box(
        modifier = modifier
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(
                elevation = if (focused) 10.dp else 0.dp,
                shape = shape,
                ambientColor = accent,
                spotColor = accent,
            )
            .clip(shape)
            .background(bg, shape)
            .border(
                width = when {
                    active -> 2.dp
                    selected -> 1.dp
                    else -> 0.dp
                },
                color = when {
                    active -> focusBorder
                    selected -> selectedOutline
                    else -> Color.Transparent
                },
                shape = shape,
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        // tv Text / Icon 读的是 tv-material 的 LocalContentColor，和原 Surface 提供的保持一致，
        // 这样调用方不写颜色的文字在聚焦时仍会变深色。
        CompositionLocalProvider(androidx.tv.material3.LocalContentColor provides contentColor) {
            content()
        }
    }
}
