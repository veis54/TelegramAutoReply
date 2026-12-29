package com.example.autoreply

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import android.graphics.Color

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.rgb(17, 19, 26))
        }
        fun label(text: String, size: Float = 16f) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(Color.WHITE)
        }
        layout.addView(label("Telegram AutoReply", 26f))
        layout.addView(label("Android 15 • фоновый мониторинг", 14f))
        layout.addView(Space(this).apply { minimumHeight = pad })
        layout.addView(label("Статус: демонстрационный режим"))
        layout.addView(label("Правила и подключение Telegram пока не настроены."))
        layout.addView(Button(this).apply {
            text = "Запустить фоновую службу"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
                }
                val i = Intent(this@MainActivity, MonitorService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            }
        })
        layout.addView(Button(this).apply {
            text = "Остановить"
            setOnClickListener { stopService(Intent(this@MainActivity, MonitorService::class.java)) }
        })
        layout.addView(Space(this).apply { minimumHeight = pad })
        layout.addView(label("Следующий этап: подключить TDLib, добавить авторизацию Telegram и экран правил."))
        setContentView(ScrollView(this).apply { addView(layout) })
    }
}
