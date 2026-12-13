package com.walkman.tv.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.walkman.tv.ui.components.TvPill
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.walkman.tv.ui.components.PlaybackBar
import com.walkman.tv.ui.components.SideNav
import com.walkman.tv.ui.leaderboard.LeaderboardScreen
import com.walkman.tv.ui.library.LibraryScreen
import com.walkman.tv.ui.player.PlayerScreen
import com.walkman.tv.ui.recommend.RecommendScreen
import com.walkman.tv.ui.search.SearchScreen
import com.walkman.tv.ui.settings.SettingsScreen
import com.walkman.tv.ui.songlist.SonglistScreen
import com.walkman.tv.ui.theme.AppColors
import com.walkman.tv.playback.update.UpdateState

@Composable
fun RootScreen(modifier: Modifier = Modifier) {
    var section by remember { mutableStateOf(NavSection.Recommend) }
    var showPlayer by remember { mutableStateOf(false) }
    // 底部播放条的队列按钮：进全屏播放页并直接打开队列抽屉
    var playerOpenQueue by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    val recommendFocus = remember { FocusRequester() }
    val context = LocalContext.current

    LaunchedEffect(Unit) { runCatching { recommendFocus.requestFocus() } }

    // In-app update: the moment a background download finishes — on ANY tab — hand the APK to
    // the system installer. Lives at the root so it fires regardless of which screen shows.
    // Map to just the downloaded File + distinctUntilChanged so the per-tick Downloading progress
    // updates don't recompose the whole root. Keyed install runs
    // once per file.
    val downloadedApk by remember {
        appContainer.updateManager.state
            .map { (it as? UpdateState.Downloaded)?.file }
            .distinctUntilChanged()
    }.collectAsState(initial = null)
    LaunchedEffect(downloadedApk) {
        downloadedApk?.let { appContainer.updateManager.install(context, it) }
    }

    // Top-level back handler: non-Recommend sections jump back to Recommend; Recommend asks to exit.
    // Inner overlays (PlayerScreen / songlist-detail) register their own BackHandlers which take
    // precedence over this one.
    BackHandler(enabled = !showPlayer && !showExitDialog) {
        if (section != NavSection.Recommend) {
            section = NavSection.Recommend
        } else {
            showExitDialog = true
        }
    }

    Box(modifier = modifier) {
        // v2 全局布局（参考 QQ音乐车机版）：左侧竖导航 + 内容区，底部常驻播放条通栏。
        // weight(1f) — NOT fillMaxSize（同原 TopNav 布局的教训：fillMaxSize 会按父容器
        // 总高请求、把底部顶出屏幕）。内容区在侧边栏右侧、播放条上方，各页不被遮挡。
        Column(Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                SideNav(
                    active = section,
                    onSelect = { section = it },
                    recommendFocusRequester = recommendFocus,
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 18.dp)) {
                    val openPlayer = { playerOpenQueue = false; showPlayer = true }
                    when (section) {
                        NavSection.Recommend -> RecommendScreen(onNavigate = { section = it }, onOpenPlayer = openPlayer)
                        NavSection.Search -> SearchScreen(onOpenPlayer = openPlayer)
                        NavSection.Leaderboard -> LeaderboardScreen(onOpenPlayer = openPlayer)
                        NavSection.Songlist -> SonglistScreen(onOpenPlayer = openPlayer)
                        NavSection.Library -> LibraryScreen(onOpenPlayer = openPlayer)
                        NavSection.Settings -> SettingsScreen()
                    }
                }
            }
            PlaybackBar(
                onOpenPlayer = { playerOpenQueue = false; showPlayer = true },
                onOpenQueue = { playerOpenQueue = true; showPlayer = true },
            )
        }

        if (showPlayer) {
            PlayerScreen(
                onClose = { showPlayer = false },
                openQueueInitially = playerOpenQueue,
                modifier = Modifier.fillMaxSize().background(AppColors.BgDeep),
            )
        }
        // Broadcast 'player overlay closed' so the underlying TrackList can restore focus
        // on the row that opened it. DisposableEffect runs onDispose when PlayerScreen leaves
        // the composition (showPlayer flipping false), which is exactly the moment we want.
        if (showPlayer) {
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose { appContainer.events.postPlayerClosed() }
            }
        }

        if (showExitDialog) {
            ExitConfirmDialog(
                onCancel = { showExitDialog = false },
                onConfirm = {
                    // Cleanly shut down before the process dies, otherwise ExoPlayer keeps
                    // the audio focus / surfaces and we hear playback after Activity.finish.
                    // Snapshot the playback state to disk *before* killing the process so the
                    // next launch can pick up where we left off.
                    runCatching { appContainer.saveSnapshotNow() }
                    runCatching { appContainer.playbackController.stop() }
                    runCatching { appContainer.playbackController.release() }
                    (context as? Activity)?.finishAndRemoveTask()
                    android.os.Process.killProcess(android.os.Process.myPid())
                },
            )
        }
    }
}

@Composable
private fun ExitConfirmDialog(onCancel: () -> Unit, onConfirm: () -> Unit) {
    // Initial focus goes to '取消' so an accidental OK doesn't quit the app.
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.BgPanel)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            // Title + subtitle left-aligned (the default Start) so they sit flush with the
            // dialog padding edge. Pairing centred text with right-aligned actions felt
            // unbalanced; this matches the standard "body left, actions right" dialog pattern.
        ) {
            Text(
                text = "退出应用",
                color = AppColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "确定要退出OneBeat吗？",
                color = AppColors.TextSecondary,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(22.dp))
            // Both buttons right-aligned, 取消 immediately to the left of 确定 with a small gap.
            // Standard TV dialog footer pattern: actions hug the trailing edge so D-pad Right
            // from anywhere in the dialog body lands on the action row predictably.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                TvPill(
                    onClick = onCancel,
                    focusRequester = cancelFocus,
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 13.dp),
                ) {
                    Text("取消", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                TvPill(
                    onClick = onConfirm,
                    selected = true,
                    accent = AppColors.Danger,  // 红色基调 — 让破坏性动作从「OK 绿」里拽出来
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 13.dp),
                ) {
                    Text("确定", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
