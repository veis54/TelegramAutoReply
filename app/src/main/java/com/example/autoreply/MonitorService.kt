package com.example.autoreply

import android.app.*
import android.content.Intent
import android.os.IBinder

class MonitorService : Service() {
    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("autoreply_monitor","Автоответчик",NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        startForeground(1001, Notification.Builder(this,"autoreply_monitor")
            .setContentTitle("Telegram AutoReply").setContentText("Служба подключена. Настройки — в приложении.")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(open).setOngoing(true).build())
        Telegram.start(applicationContext)
    }
    override fun onStartCommand(intent: Intent?, flags:Int, startId:Int):Int = START_STICKY
    override fun onDestroy() {
        Telegram.pause()
        super.onDestroy()
    }
    override fun onBind(intent:Intent?):IBinder? = null
}

