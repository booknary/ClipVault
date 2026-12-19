package io.clipvault.app.capture

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.clipvault.app.MainActivity
import io.clipvault.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.abs

/**
 * Foreground Service powering:
 * 1. Persistent Quick Notification ("抓取剪贴板" + "速查历史")
 * 2. Optional Draggable Floating Edge Bubble (requires SYSTEM_ALERT_WINDOW)
 * 3. Optional ADB READ_LOGS clipboard copy event watcher (when user explicitly granted READ_LOGS)
 */
class ClipboardMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var bubbleView: View? = null
    private var logcatJob: Job? = null
    private var logcatProcess: Process? = null
    private var lastAutoTriggerMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val showBubble = intent?.getBooleanExtra(EXTRA_FLOATING_BUBBLE, false) ?: false
        val watchLogcat = intent?.getBooleanExtra(EXTRA_ADB_LOGCAT, false) ?: false
        val keepNotification = intent?.getBooleanExtra(EXTRA_PERSISTENT_NOTIFICATION, false) ?: false

        if (!showBubble && !watchLogcat && !keepNotification) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification(showBubble, watchLogcat)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (showBubble && Settings.canDrawOverlays(this)) {
            showFloatingBubble()
        } else {
            removeFloatingBubble()
        }

        if (watchLogcat && hasReadLogsPermission()) {
            startLogcatWatcher()
        } else {
            stopLogcatWatcher()
        }

        return START_STICKY
    }

    override fun onDestroy() {
        removeFloatingBubble()
        stopLogcatWatcher()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun hasReadLogsPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "ClipVault 快捷入口与监控",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "提供通知栏一键抓取剪贴板与速查历史面板"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(showBubble: Boolean, watchLogcat: Boolean): Notification {
        val openMainPi = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val capturePi = PendingIntent.getActivity(
            this,
            101,
            QuickCaptureActivity.buildIntent(this, showOverlay = false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val overlayPi = PendingIntent.getActivity(
            this,
            102,
            QuickCaptureActivity.buildIntent(this, showOverlay = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = buildList {
            add("通知栏速查")
            if (showBubble) add("悬浮球")
            if (watchLogcat) add("ADB 自动监听")
        }.joinToString(" · ")

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clipvault_tile)
            .setContentTitle("ClipVault 剪藏服务运行中")
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openMainPi)
            .addAction(R.drawable.ic_clipvault_tile, "抓取剪贴板", capturePi)
            .addAction(R.drawable.ic_clipvault_tile, "速查历史", overlayPi)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubble() {
        if (bubbleView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        val sizePx = (46 * density).toInt()

        val iconView = ImageView(this).apply {
            setImageResource(R.drawable.ic_clipvault_tile)
            val pad = (11 * density).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC3F51B5"))
                setStroke((1.5f * density).toInt(), Color.parseColor("#88FFFFFF"))
            }
            elevation = 6 * density
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10 * density).toInt()
            y = (280 * density).toInt()
        }

        var downX = 0f
        var downY = 0f
        var initX = 0
        var initY = 0
        var moved = false

        iconView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    initX = params.x
                    initY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downX - event.rawX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (initX + dx).coerceAtLeast(0)
                    params.y = (initY + dy).coerceAtLeast(60)
                    try {
                        wm.updateViewLayout(iconView, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        startActivity(QuickCaptureActivity.buildIntent(this, showOverlay = true))
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(iconView, params)
            bubbleView = iconView
        } catch (_: Exception) {
            bubbleView = null
        }
    }

    private fun removeFloatingBubble() {
        val view = bubbleView ?: return
        bubbleView = null
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun startLogcatWatcher() {
        if (logcatJob?.isActive == true) return
        logcatJob = serviceScope.launch {
            try {
                // Clear old log buffer timestamp & stream only new clipboard-related lines
                val proc = ProcessBuilder("logcat", "-T", "1", "-v", "brief", "ClipboardService:V", "*:S")
                    .redirectErrorStream(true)
                    .start()
                logcatProcess = proc
                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.contains("setPrimaryClip", ignoreCase = true) ||
                            line.contains("Clipboard", ignoreCase = true) && !line.contains(packageName)
                        ) {
                            val now = System.currentTimeMillis()
                            if (now - lastAutoTriggerMs > 1_500L) {
                                lastAutoTriggerMs = now
                                if (Settings.canDrawOverlays(this@ClipboardMonitorService)) {
                                    startActivity(QuickCaptureActivity.buildIntent(this@ClipboardMonitorService, showOverlay = false))
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Clean exit when permission revoked or process terminated
            }
        }
    }

    private fun stopLogcatWatcher() {
        logcatJob?.cancel()
        logcatJob = null
        try {
            logcatProcess?.destroy()
        } catch (_: Exception) {
        }
        logcatProcess = null
    }

    companion object {
        private const val CHANNEL_ID = "clipvault_monitor_channel"
        private const val NOTIFICATION_ID = 4201
        private const val EXTRA_PERSISTENT_NOTIFICATION = "extra_persistent_notification"
        private const val EXTRA_FLOATING_BUBBLE = "extra_floating_bubble"
        private const val EXTRA_ADB_LOGCAT = "extra_adb_logcat"

        fun syncState(
            context: Context,
            persistentNotification: Boolean,
            floatingBubble: Boolean,
            adbLogcatWatcher: Boolean
        ) {
            val anyEnabled = persistentNotification || floatingBubble || adbLogcatWatcher
            val intent = Intent(context, ClipboardMonitorService::class.java).apply {
                putExtra(EXTRA_PERSISTENT_NOTIFICATION, persistentNotification)
                putExtra(EXTRA_FLOATING_BUBBLE, floatingBubble)
                putExtra(EXTRA_ADB_LOGCAT, adbLogcatWatcher)
            }
            if (!anyEnabled) {
                context.stopService(intent)
                return
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Avoid crash if system restricts background FGS start
            }
        }
    }
}
