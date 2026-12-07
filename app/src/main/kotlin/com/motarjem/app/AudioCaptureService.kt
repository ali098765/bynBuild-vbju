package com.motarjem.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.content.pm.ServiceInfo
import kotlin.concurrent.thread
import kotlin.math.sqrt

class AudioCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: AudioRecord? = null
    @Volatile private var capturing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("مترجم")
            .setContentText("يلتقط صوت الجهاز المسموح به")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode == 0 || data == null) {
            sendStatus("بيانات إذن التقاط الصوت غير صالحة")
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            beginCapture()
        } catch (e: Exception) {
            sendStatus("تعذر بدء التقاط الصوت: ${e.message ?: "خطأ"}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun beginCapture() {
        val mp = projection ?: return
        val rate = 16000
        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
            .addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) throw IllegalStateException("صيغة التقاط الصوت غير مدعومة")
        val size = min.coerceAtLeast(4096) * 2
        val audio = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(size)
            .setAudioPlaybackCaptureConfig(config).build()
        if (audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            throw IllegalStateException("فشل تهيئة التقاط صوت الجهاز")
        }
        recorder = audio
        capturing = true
        audio.startRecording()
        sendStatus("يلتقط صوت التطبيقات التي تسمح بالمشاركة الآن")
        thread(name = "SystemAudioCapture") {
            val buffer = ShortArray(size / 2)
            while (capturing) {
                val count = try { audio.read(buffer, 0, buffer.size) } catch (_: Exception) { -1 }
                if (count > 0) {
                    var sum = 0.0
                    for (i in 0 until count) { val v = buffer[i].toDouble(); sum += v * v }
                    val rms = sqrt(sum / count).toInt()
                    sendStatus(if (rms > 80) "وصل صوت من الجهاز • مستوى $rms" else "التقاط يعمل — بانتظار صوت")
                } else if (count < 0) {
                    sendStatus("توقف التقاط الصوت (رمز $count)")
                    break
                }
            }
            stopSelf()
        }
    }

    private fun sendStatus(message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "التقاط صوت الجهاز", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        capturing = false
        try { recorder?.stop() } catch (_: Exception) {}
        recorder?.release(); recorder = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STATUS = "com.motarjem.app.CAPTURE_STATUS"
        const val EXTRA_STATUS = "status"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        private const val CHANNEL_ID = "audio_capture"
        private const val NOTIFICATION_ID = 72
    }
}
