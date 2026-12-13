package com.walkman.tv.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.walkman.tv.App
import com.walkman.tv.MainActivity
import com.walkman.tv.playback.mediacenter.CarMediaCenterBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Publishes the shared ExoPlayer as a MediaSession so the TV remote / system media controls
 * (play/pause/next/prev) and background audio work. The player itself is owned by
 * [PlaybackController]; this service only wraps it in a session.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        runCatching {
            val player = App.container.playbackController.player
            val sessionActivity = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            session = MediaSession.Builder(
                this,
                QueueAwarePlayer(player, App.container.playbackController),
            )
                .setSessionActivity(sessionActivity)
                .build()
                .also { addSession(it) }
        }.onFailure {
            android.util.Log.e("PlaybackService", "MediaSession init failed", it)
        }
        initCarMediaCenter()
    }

    /**
     * Flyme Auto（ECARX）媒体中心接线（移植自 OneMusic）：方向盘按键经其私有
     * EAS 媒体中心下发，标准 MediaSession/KeyEvent 路径收不到。非 ECARX 设备上
     * EAS 连接失败即整体休眠，零副作用。设置开关关时不上行、不抢焦点。
     */
    private fun initCarMediaCenter() {
        val controller = App.container.playbackController
        // 开关同步 + 开启时初始化（init 内部只真正启动一次）。
        serviceScope.launch {
            App.container.settingsStore.settings
                .map { it.carMediaCenterEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    CarMediaCenterBridge.enabled = enabled
                    if (enabled) {
                        CarMediaCenterBridge.init(this@PlaybackService)
                        pushCarMediaCenterState()
                    }
                }
        }
        // 曲目/播放态变化即上行；真实开播才抢方控焦点，暂停后补焦。
        serviceScope.launch {
            var wasPlaying = false
            combine(controller.state, controller.lyrics) { state, _ -> state }
                .distinctUntilChanged { a, b ->
                    a.index == b.index && a.isPlaying == b.isPlaying &&
                        a.currentTrack?.id == b.currentTrack?.id && a.durationMs == b.durationMs
                }
                .collect { state ->
                    if (state.isPlaying && !wasPlaying) CarMediaCenterBridge.notifyPlayStarted()
                    if (!state.isPlaying && wasPlaying) CarMediaCenterBridge.notifyPaused()
                    wasPlaying = state.isPlaying
                    pushCarMediaCenterState()
                }
        }
        // 1s 心跳：纠偏进度锚点并补推当前歌词行（HUD 歌词靠它滚动）。
        serviceScope.launch {
            while (isActive) {
                delay(1000)
                if (CarMediaCenterBridge.isReady()) pushCarMediaCenterState()
            }
        }
    }

    // 整篇 LRC 只在歌词列表变化时重组，心跳路径不重复拼。
    private var carMediaLyricSource: List<LyricLine>? = null
    private var carMediaLyricLrc: String? = null

    /** 把播放状态上行给 Flyme Auto 媒体中心（HUD 卡片/歌词与方控焦点的数据源）。 */
    private fun pushCarMediaCenterState() {
        if (!CarMediaCenterBridge.isReady()) return
        val controller = App.container.playbackController
        val state = controller.state.value
        val track = state.currentTrack ?: return
        val lines = controller.lyrics.value
        if (lines !== carMediaLyricSource) {
            carMediaLyricSource = lines
            carMediaLyricLrc = lines.takeIf { it.isNotEmpty() }?.joinToString("\n") { line ->
                val m = (line.time / 60).toInt()
                val s = line.time - m * 60
                "[%02d:%05.2f]%s".format(m, s, line.text)
            }
        }
        val active = LyricParser.activeIndex(state.positionMs / 1000.0, lines)
        CarMediaCenterBridge.updateNowPlaying(
            title = track.name,
            artist = track.singer,
            album = track.albumName ?: "",
            artwork = track.picURL,
            durationMs = state.durationMs,
            positionMs = state.positionMs,
            playing = state.isPlaying,
            speed = controller.player.playbackParameters.speed,
            lyric = carMediaLyricLrc ?: "",
            lyricLine = lines.getOrNull(active)?.text ?: "",
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        // Do not release the player here — it is app-owned by PlaybackController.
        session?.release()
        session = null
        serviceScope.cancel()
        super.onDestroy()
    }
}

/**
 * ExoPlayer only ever holds the current track (URLs are resolved lazily per track), so its
 * timeline has a single item and the session never advertises skip-to-next. System UIs then grey
 * out the "next" button even though [PlaybackController] has a full queue. Report the real queue
 * capabilities and route the commands to the controller.
 */
private class QueueAwarePlayer(
    player: Player,
    private val controller: PlaybackController,
) : ForwardingPlayer(player) {

    private fun hasNext(): Boolean {
        val s = controller.state.value
        if (s.queue.isEmpty()) return false
        return (s.shuffle && s.queue.size > 1) ||
            s.index + 1 < s.queue.size ||
            s.repeatMode != RepeatMode.OFF
    }

    private fun hasPrevious(): Boolean {
        val s = controller.state.value
        if (s.queue.isEmpty()) return false
        return (s.shuffle && s.queue.size > 1) ||
            s.index > 0 ||
            s.repeatMode != RepeatMode.OFF
    }

    override fun getAvailableCommands(): Player.Commands {
        val builder = Player.Commands.Builder().addAll(super.getAvailableCommands())
        if (hasNext()) {
            builder.add(Player.COMMAND_SEEK_TO_NEXT)
            builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (hasPrevious()) {
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        return builder.build()
    }

    override fun hasNextMediaItem(): Boolean = hasNext()

    override fun hasPreviousMediaItem(): Boolean = hasPrevious()

    override fun seekToNext(): Unit = controller.next()

    override fun seekToNextMediaItem(): Unit = controller.next()

    override fun seekToPrevious(): Unit {
        if (hasPrevious()) controller.prev() else super.seekToPrevious()
    }

    override fun seekToPreviousMediaItem(): Unit {
        if (hasPrevious()) controller.prev()
    }
}
