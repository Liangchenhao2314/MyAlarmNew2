package com.example.myalarmnew;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.Vibrator;
import androidx.core.app.NotificationCompat;

public class AlarmService extends Service {

    public static Ringtone ringtone = null;
    public static PowerManager.WakeLock wakeLock = null;

    private static final String PREFS_NAME = "alarm_settings";
    private static final String KEY_CUSTOM_RING_URI = "custom_ring_uri";

    @Override
    public void onCreate() {
        super.onCreate();

        // 获取唤醒锁，防止CPU休眠导致铃声中断
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyAlarm:WakeLock");
        wakeLock.acquire(10 * 60 * 1000L);

        // 创建通知渠道（Android 8.0+）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    "alarm_channel", "闹钟提醒", NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }

        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new NotificationCompat.Builder(this, "alarm_channel")
                .setContentTitle("⏰ 考研闹钟运行中")
                .setContentText("锁屏后也会准时提醒")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(pendingIntent)
                .build();
        startForeground(1, notification);

        // 【修复】不在 onCreate 播放，移到 onStartCommand 确保每次启动都触发
    }

    // 【修复问题一】将播放逻辑移到 onStartCommand，确保服务已存在时再次启动也能播放铃声
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 每次启动服务都播放铃声（解决服务已存在时 onCreate 不再调用的问题）
        playRingtone();
        return START_STICKY;
    }

    private void playRingtone() {
        // 【修复】先停止已有的铃声，避免重复播放
        if (ringtone != null) {
            try {
                if (ringtone.isPlaying()) ringtone.stop();
            } catch (Exception ignored) {}
            ringtone = null;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String customRingUri = prefs.getString(KEY_CUSTOM_RING_URI, "");

        Uri alarmUri;
        if (!customRingUri.isEmpty()) {
            alarmUri = Uri.parse(customRingUri);
        } else {
            alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alarmUri == null) {
                alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
        }

        try {
            ringtone = RingtoneManager.getRingtone(this, alarmUri);
            if (ringtone != null) {
                ringtone.setLooping(true);
                ringtone.play();
            }
        } catch (Exception e) {
            // 自定义铃声播放失败时回退到系统默认闹钟铃声
            alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alarmUri == null) {
                alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            }
            try {
                ringtone = RingtoneManager.getRingtone(this, alarmUri);
                if (ringtone != null) {
                    ringtone.setLooping(true);
                    ringtone.play();
                }
            } catch (Exception e2) {
                e2.printStackTrace();
            }
        }

        // 触发震动
        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator != null) {
            vibrator.vibrate(new long[]{0, 500, 200, 500, 200, 500}, 0);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (ringtone != null) {
            try {
                if (ringtone.isPlaying()) ringtone.stop();
            } catch (Exception ignored) {}
            ringtone = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
            wakeLock = null;
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}