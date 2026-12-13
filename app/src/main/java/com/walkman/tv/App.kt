package com.walkman.tv

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.walkman.tv.di.AppContainer
import com.walkman.tv.playback.ACTION_MUSIC_SERVICE_COMMAND
import com.walkman.tv.playback.CarMediaBroadcastReceiver
import com.whl.quickjs.android.QuickJSLoader

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Load the QuickJS native lib once for the whole process (custom-source engine).
        QuickJSLoader.init()
        container = AppContainer(this)
        // ExoPlayer must be created on the main thread.
        container.initPlayback()
        registerCarMediaBroadcastReceiver()
        container.bootstrap()
    }

    /**
     * 车机私有媒体广播兜底（方向盘切歌，移植自 OneMusic）：进程级运行时注册，
     * App 存活期间前台/后台都能收到。两类广播都来自车机系统/其他应用，必须
     * RECEIVER_EXPORTED；Manifest 静态注册在 targetSdk 26+ 收不到这些隐式广播，
     * 运行时注册是唯一途径。手机上零开销；设置开关在分发层统一拦截。
     */
    private fun registerCarMediaBroadcastReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_MUSIC_SERVICE_COMMAND)
            // 带动作后缀的变体：部分固件按整条 action 下发而不是用 extra。
            addAction("$ACTION_MUSIC_SERVICE_COMMAND.next")
            addAction("$ACTION_MUSIC_SERVICE_COMMAND.previous")
            addAction("$ACTION_MUSIC_SERVICE_COMMAND.togglepause")
            addAction("$ACTION_MUSIC_SERVICE_COMMAND.pause")
            addAction("$ACTION_MUSIC_SERVICE_COMMAND.play")
            addAction(Intent.ACTION_MEDIA_BUTTON)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                CarMediaBroadcastReceiver(),
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
    }

    companion object {
        lateinit var instance: App
            private set
        lateinit var container: AppContainer
            private set
    }
}
