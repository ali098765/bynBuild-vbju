package com.motarjem.app

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val captureRequest = 501
    private lateinit var status: TextView
    private lateinit var meter: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private var receiverRegistered = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(AudioCaptureService.EXTRA_STATUS) ?: return
            runOnUiThread {
                status.text = message
                meter.text = if (message.contains("وصل صوت")) "تم استلام صوت الجهاز" else "بانتظار صوت النظام"
                if (message.startsWith("توقف") || message.startsWith("تعذر")) {
                    start.isEnabled = true
                    stop.isEnabled = false
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.keepScreenOn = true
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 38, 28, 24)
            setBackgroundColor(0xFF101827.toInt())
        }
        fun text(value: String, size: Float, color: Int = 0xFFFFFFFF.toInt()) = TextView(this).apply {
            this.text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            setPadding(8, 14, 8, 14)
        }
        layout.addView(text("مترجم", 30f))
        layout.addView(text("التقاط صوت الجهاز", 19f, 0xFFB8C5D9.toInt()))
        status = text("جاهز لالتقاط صوت الجهاز", 15f, 0xFF69D6B0.toInt())
        layout.addView(status)
        meter = text("بانتظار صوت النظام", 18f)
        layout.addView(meter)
        start = Button(this).apply { this.text = "ابدأ التقاط صوت الجهاز"; setOnClickListener { requestCapture() } }
        stop = Button(this).apply { this.text = "إيقاف"; isEnabled = false; setOnClickListener { stopCapture() } }
        layout.addView(start, LinearLayout.LayoutParams(-1, 56))
        layout.addView(stop, LinearLayout.LayoutParams(-1, 56))
        layout.addView(text("ملاحظة: أندرويد يسمح بالتقاط صوت التطبيقات التي تتيح المشاركة فقط. قد تمنع بعض التطبيقات أو الفيديوهات المحمية الالتقاط.", 13f, 0xFFFFC66D.toInt()))
        layout.addView(text("هذه النسخة تختبر التقاط صوت النظام فقط؛ محرك تحويل الصوت إلى كلام وترجمته والدبلجة النسائية لم يكتمل بعد.", 13f, 0xFFB8C5D9.toInt()))
        setContentView(ScrollView(this).apply { addView(layout) })
        val filter = IntentFilter(AudioCaptureService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(statusReceiver, filter)
        receiverRegistered = true
    }

    private fun requestCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
    }

    @Deprecated("Deprecated API retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != captureRequest) return
        if (resultCode != RESULT_OK || data == null) {
            status.text = "لم تسمح بالتقاط صوت الجهاز"
            return
        }
        val serviceIntent = Intent(this, AudioCaptureService::class.java).apply {
            putExtra(AudioCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(AudioCaptureService.EXTRA_DATA, data)
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
            start.isEnabled = false
            stop.isEnabled = true
            status.text = "جارٍ تشغيل خدمة التقاط صوت الجهاز"
        } catch (e: Exception) {
            status.text = "تعذر تشغيل الخدمة: ${e.message ?: "خطأ"}"
        }
    }

    private fun stopCapture() {
        stopService(Intent(this, AudioCaptureService::class.java))
        start.isEnabled = true
        stop.isEnabled = false
        status.text = "متوقف"
        meter.text = "بانتظار صوت النظام"
    }

    override fun onDestroy() {
        if (receiverRegistered) try { unregisterReceiver(statusReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
