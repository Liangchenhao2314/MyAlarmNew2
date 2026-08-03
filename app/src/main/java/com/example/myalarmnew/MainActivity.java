package com.example.myalarmnew;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import java.util.Calendar;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS_NAME = "alarm_settings";
    private static final String KEY_CUSTOM_RING_URI = "custom_ring_uri";
    private WebView webView;
    private static final int FILE_CHOOSER_REQUEST_CODE = 1;
    private ValueCallback<Uri[]> filePathCallback;
    // 标记是否为首次加载，用于区分首次加载与横竖屏切换重载
    private boolean isFirstLoad = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // 【修复问题二】确保不进入全屏/沉浸模式，正常显示状态栏
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

        webView = findViewById(R.id.webView);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        // 【修复问题四】横屏字体/按钮过小的核心修复：
        // setLoadWithOverviewMode(false) 禁止 WebView 自动缩小页面以适应屏幕宽度
        // 这样横屏时 CSS 像素不会被压缩，字体和按钮保持正常大小
        settings.setLoadWithOverviewMode(false);
        settings.setUseWideViewPort(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                view.loadUrl(url);
                return true;
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                restoreDataFromPreferences();
            }
        });

        // 支持文件上传（自定义铃声）
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                                             FileChooserParams fileChooserParams) {
                if (MainActivity.this.filePathCallback != null) {
                    MainActivity.this.filePathCallback.onReceiveValue(null);
                }
                MainActivity.this.filePathCallback = filePathCallback;
                Intent intent = fileChooserParams.createIntent();
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQUEST_CODE);
                } catch (Exception e) {
                    MainActivity.this.filePathCallback = null;
                    Toast.makeText(MainActivity.this, "无法打开文件选择器", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });

        webView.loadUrl("file:///android_asset/index.html");
        webView.addJavascriptInterface(new WebAppInterface(), "AndroidAlarm");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST_CODE) {
            if (filePathCallback == null) return;
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                String dataString = data.getDataString();
                if (dataString != null) {
                    results = new Uri[]{Uri.parse(dataString)};
                }
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    protected void onDestroy() {
        // 释放 WebView 资源，避免内存泄漏
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.clearHistory();
            webView.removeAllViews();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    // 【修复问题三/四】横竖屏切换时重载 WebView，确保 CSS 媒体查询和布局重新生效
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (webView != null) {
            // 在主线程重载 WebView，数据已存储在 localStorage 中不会丢失
            webView.post(new Runnable() {
                @Override
                public void run() {
                    webView.reload();
                }
            });
        }
    }

    private void restoreDataFromPreferences() {
        // 横竖屏切换触发的重载跳过恢复，避免用旧备份数据覆盖 localStorage 最新状态
        if (!isFirstLoad) return;
        isFirstLoad = false;
        SharedPreferences prefs = getSharedPreferences("app_data", MODE_PRIVATE);
        String data = prefs.getString("backup_data", "");
        if (!data.isEmpty()) {
            webView.loadUrl("javascript:restoreDataFromAndroid('" + data.replace("'", "\\'") + "')");
        }
    }

    public class WebAppInterface {
        @JavascriptInterface
        public void playAlarm(String text) {
            Intent intent = new Intent(MainActivity.this, AlarmService.class);
            intent.putExtra("text", text);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent);
            } else {
                startService(intent);
            }
        }

        @JavascriptInterface
        public void setSystemAlarm(String timeStr, String taskText) {
            try {
                String[] parts = timeStr.split(":");
                int hour = Integer.parseInt(parts[0]);
                int minute = Integer.parseInt(parts[1]);
                AlarmManager alarmManager = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
                Intent intent = new Intent(MainActivity.this, AlarmReceiver.class);
                intent.putExtra("text", taskText);
                PendingIntent pendingIntent = PendingIntent.getBroadcast(
                        MainActivity.this, 0, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                Calendar calendar = Calendar.getInstance();
                calendar.set(Calendar.HOUR_OF_DAY, hour);
                calendar.set(Calendar.MINUTE, minute);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                if (calendar.getTimeInMillis() < System.currentTimeMillis()) {
                    calendar.add(Calendar.DAY_OF_YEAR, 1);
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAlarmClock(new AlarmManager.AlarmClockInfo(calendar.getTimeInMillis(), pendingIntent), pendingIntent);
                } else {
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, calendar.getTimeInMillis(), pendingIntent);
                }
                showToast("⏰ 闹钟已设置：" + timeStr);
            } catch (Exception e) {
                e.printStackTrace();
                showToast("❌ 闹钟设置失败");
            }
        }

        @JavascriptInterface
        public void stopAlarm() {
            // 停止铃声
            if (AlarmService.ringtone != null) {
                try {
                    if (AlarmService.ringtone.isPlaying()) {
                        AlarmService.ringtone.stop();
                    }
                } catch (Exception ignored) {}
                AlarmService.ringtone = null;
            }
            // 释放唤醒锁
            if (AlarmService.wakeLock != null && AlarmService.wakeLock.isHeld()) {
                AlarmService.wakeLock.release();
                AlarmService.wakeLock = null;
            }
            // 停止服务
            Intent intent = new Intent(MainActivity.this, AlarmService.class);
            stopService(intent);
        }

        @JavascriptInterface
        public void saveCustomRing(String ringUri) {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_CUSTOM_RING_URI, ringUri);
            editor.apply();
            showToast("🔔 自定义铃声已保存");
        }

        @JavascriptInterface
        public String getCustomRing() {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
            return prefs.getString(KEY_CUSTOM_RING_URI, "");
        }

        @JavascriptInterface
        public void copyToClipboard(String text) {
            try {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("考研闹钟数据", text);
                clipboard.setPrimaryClip(clip);
                showToast("✅ 数据已复制到剪贴板，可粘贴到 WPS");
            } catch (Exception e) {
                e.printStackTrace();
                showToast("❌ 复制失败");
            }
        }

        @JavascriptInterface
        public String pasteFromClipboard() {
            try {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard.hasPrimaryClip()) {
                    ClipData clip = clipboard.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0) {
                        return clip.getItemAt(0).getText().toString();
                    }
                }
                return "";
            } catch (Exception e) {
                e.printStackTrace();
                return "";
            }
        }

        @JavascriptInterface
        public void saveDataToSharedPreferences(String jsonData) {
            try {
                SharedPreferences prefs = getSharedPreferences("app_data", MODE_PRIVATE);
                SharedPreferences.Editor editor = prefs.edit();
                editor.putString("backup_data", jsonData);
                editor.apply();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        // 【修复】showToast 必须在主线程执行，JS桥接方法在子线程调用，
        // 使用 runOnUiThread 包裹，防止崩溃和内存泄漏
        @JavascriptInterface
        public void showToast(final String message) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
        }
    }
}