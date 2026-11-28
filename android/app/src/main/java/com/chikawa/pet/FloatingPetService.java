package com.chikawa.pet;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.IBinder;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 悬浮桌宠前台服务：
 *  - 用 WindowManager 的 TYPE_APPLICATION_OVERLAY 窗口把当前图片挂到所有应用上层
 *  - 单指拖拽移动；双指捏合缩放（60dp~320dp）；轻点一下挤压发声；长按关闭
 */
public class FloatingPetService extends Service {

    public static final String ACTION_SHOW = "SHOW";
    public static final String ACTION_HIDE = "HIDE";
    public static final String EXTRA_BASE64 = "base64";

    private static final String CHANNEL_ID = "floating_pet";
    private static final float MIN_DP = 60f;
    private static final float MAX_DP = 320f;

    private WindowManager wm;
    private ImageView petView;
    private WindowManager.LayoutParams params;
    private float widthDp = 140f;
    private float aspect = 1f;
    private SoundPool soundPool;
    private int squeakId = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(1, buildNotification());
        initSound();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_HIDE.equals(action)) {
            hideNow();
            return START_NOT_STICKY;
        }
        String b64 = intent.getStringExtra(EXTRA_BASE64);
        if (b64 != null) showPet(decode(b64));
        return START_NOT_STICKY;
    }

    private Bitmap decode(String b64) {
        try {
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (Exception e) {
            return null;
        }
    }

    private void showPet(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() <= 0) return;
        removeView();
        aspect = (float) bmp.getHeight() / bmp.getWidth();
        petView = new ImageView(this);
        petView.setImageBitmap(bmp);

        float density = getResources().getDisplayMetrics().density;
        params = new WindowManager.LayoutParams(
                (int) (widthDp * density), (int) (widthDp * aspect * density),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 60;
        params.y = 400;

        petView.setOnTouchListener(buildTouchListener());
        wm.addView(petView, params);
    }

    private View.OnTouchListener buildTouchListener() {
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        widthDp = Math.max(MIN_DP, Math.min(MAX_DP, widthDp * d.getScaleFactor()));
                        applySize();
                        return true;
                    }
                });
        final float[] startRaw = new float[2];
        final int[] startXY = new int[2];
        final boolean[] moved = {false};
        final long[] downAt = {0};
        return (v, event) -> {
            scaleDetector.onTouchEvent(event);
            if (scaleDetector.isInProgress()) return true;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startRaw[0] = event.getRawX();
                    startRaw[1] = event.getRawY();
                    startXY[0] = params.x;
                    startXY[1] = params.y;
                    moved[0] = false;
                    downAt[0] = System.currentTimeMillis();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - startRaw[0];
                    float dy = event.getRawY() - startRaw[1];
                    if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved[0] = true;
                    params.x = startXY[0] + (int) dx;
                    params.y = startXY[1] + (int) dy;
                    wm.updateViewLayout(petView, params);
                    return true;
                case MotionEvent.ACTION_UP:
                    long held = System.currentTimeMillis() - downAt[0];
                    if (!moved[0] && held < 500) {
                        playTap();
                    } else if (!moved[0] && held >= 600) {
                        // 长按关闭悬浮窗
                        hideNow();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return true;
        };
    }

    private void applySize() {
        if (petView == null || params == null) return;
        float density = getResources().getDisplayMetrics().density;
        params.width = (int) (widthDp * density);
        params.height = (int) (widthDp * aspect * density);
        wm.updateViewLayout(petView, params);
    }

    /** 轻点：挤压回弹 + 吱吱声 */
    private void playTap() {
        if (petView == null) return;
        petView.setPivotX(petView.getWidth() / 2f);
        petView.setPivotY(petView.getHeight());
        petView.animate()
                .scaleX(1.06f).scaleY(0.85f).setDuration(90)
                .withEndAction(() -> {
                    if (petView != null) {
                        petView.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    }
                }).start();
        if (soundPool != null && squeakId != 0) {
            soundPool.play(squeakId, 1f, 1f, 1, 0, 1f);
        }
    }

    private void initSound() {
        try {
            soundPool = new SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA).build())
                    .build();
            InputStream is = getAssets().open("public/assets/Ya1.mp3");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            // SoundPool 不支持 byte[]，落到临时文件再加载
            java.io.File tmp = new java.io.File(getCacheDir(), "pet_squeak.mp3");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp);
            fos.write(bos.toByteArray());
            fos.close();
            squeakId = soundPool.load(tmp.getAbsolutePath(), 1);
        } catch (Exception e) {
            squeakId = 0; // 无声兜底
        }
    }

    private void hideNow() {
        removeView();
        stopForeground(true);
        stopSelf();
    }

    private void removeView() {
        if (petView != null) {
            try {
                wm.removeView(petView);
            } catch (Exception ignored) {
            }
            petView = null;
        }
    }

    private Notification buildNotification() {
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "悬浮桌宠", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(ch);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("吉伊卡哇桌宠")
                .setContentText("悬浮桌宠运行中 · 单击挤压 / 长按关闭")
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        removeView();
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
