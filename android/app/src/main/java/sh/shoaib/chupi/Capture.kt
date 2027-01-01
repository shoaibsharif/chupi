package sh.shoaib.chupi

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.view.WindowManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

// Start the microphone from a resumed activity, then give the editor focus again.
class MicGate : Activity() {
    private val scope = MainScope()
    private var requested = false
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }
    override fun onResume() {
        super.onResume()
        if (requested) return
        requested = true
        if (chupi.session.status.value.phase != Phase.Starting) return finish()
        runCatching { startForegroundService(Intent(this, CaptureService::class.java)) }
            .onFailure { chupi.session.fail("Can't start microphone. Open Chupi and try again.") }
        scope.launch {
            chupi.session.status.first { it.phase != Phase.Starting }
            finish()
        }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

class CaptureService : Service() {
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = chupi.session
        when (intent?.action) {
            "finish" -> session.finish()
            "cancel" -> session.cancel()
            else -> {
                if (session.status.value.phase != Phase.Starting) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val channel = "microphone"
                getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(channel,"Microphone",NotificationManager.IMPORTANCE_LOW))
                fun action(id: String, label: String) = Notification.Action.Builder(null,label,
                    PendingIntent.getService(this,0,Intent(this,CaptureService::class.java).setAction(id),
                        PendingIntent.FLAG_IMMUTABLE)).build()
                val notice = Notification.Builder(this,channel).setSmallIcon(R.drawable.voice)
                    .setContentTitle(getString(R.string.listening)).setOngoing(true)
                    .addAction(action("cancel","Cancel")).addAction(action("finish","Finish")).build()
                runCatching {
                    startForeground(1,notice,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                    session.beginCapture()
                }.onFailure { session.fail("Microphone unavailable. Open Chupi and check permissions.") }
            }
        }
        return START_NOT_STICKY
    }
}
