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
    public static final String ACTION_CONFIG = "CONFIG";
    public static final String EXTRA_BASE64 = "base64";
    public static final String EXTRA_SIZE_DP = "sizeDp";
    public static final String EXTRA_TAP_SQUISH = "tapSquish";
    public static final String EXTRA_VOLUME = "volume";

    private static final String CHANNEL_ID = "floating_pet";
    private static final float MIN_DP = 60f;
    private static final float MAX_DP = 320f;

    private WindowManager wm;
    private android.widget.FrameLayout rootView;
    private ImageView imgView;
    private WindowManager.LayoutParams params;
    private float widthDp = 140f;
    private float aspect = 1f;
    private int touchPadPx = 0;
    private boolean tapSquishOn = true;
    private float volume = 1f;
    private SoundPool soundPool;
    private int squeakId = 0;
    private int squeak2Id = 0;
    private long squeakDurationMs = 240; // Ya1 时长，用于排期 Ya2
    private android.os.Handler mainHandler;

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(1, buildNotification());
        mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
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
        if (ACTION_CONFIG.equals(action)) {
            applyConfig(intent);
            return START_NOT_STICKY;
        }
        applyConfig(intent); // SHOW 里也可能带配置
        String b64 = intent.getStringExtra(EXTRA_BASE64);
        if (b64 != null) showPet(decode(b64));
        return START_NOT_STICKY;
    }

    private void applyConfig(Intent intent) {
        if (intent.hasExtra(EXTRA_SIZE_DP)) {
            float dp = intent.getFloatExtra(EXTRA_SIZE_DP, widthDp);
            widthDp = Math.max(MIN_DP, Math.min(MAX_DP, dp));
            if (rootView != null) applySize();
        }
        if (intent.hasExtra(EXTRA_TAP_SQUISH)) {
            tapSquishOn = intent.getBooleanExtra(EXTRA_TAP_SQUISH, true);
        }
        if (intent.hasExtra(EXTRA_VOLUME)) {
            volume = intent.getFloatExtra(EXTRA_VOLUME, 1f);
        }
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

        // 触摸软垫：图片外围多一圈透明可触摸区，减少手指落在图外时穿透到桌面
        float density = getResources().getDisplayMetrics().density;
        touchPadPx = (int) (28 * density);
        rootView = new android.widget.FrameLayout(this);
        imgView = new ImageView(this);
        imgView.setImageBitmap(bmp);
        rootView.addView(imgView, new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        rootView.setPadding(touchPadPx, touchPadPx, touchPadPx, touchPadPx);

        params = new WindowManager.LayoutParams(
                (int) (widthDp * density) + touchPadPx * 2,
                (int) (widthDp * aspect * density) + touchPadPx * 2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 60 - touchPadPx;
        params.y = 400 - touchPadPx;

        rootView.setOnTouchListener(buildTouchListener());
        wm.addView(rootView, params);
    }

    /** 手势模式：0=空闲 1=拖拽 2=缩放。一旦进入缩放就锁定，避免缩放间隙被误判为拖拽（防抖） */
    private static final int MODE_IDLE = 0, MODE_DRAG = 1, MODE_SCALE = 2;

    private View.OnTouchListener buildTouchListener() {
        final ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector d) {
                        return true;
                    }
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        widthDp = Math.max(MIN_DP, Math.min(MAX_DP, widthDp * d.getScaleFactor()));
                        applySize();
                        return true;
                    }
                });
        final float[] lastRaw = new float[2];  // 拖拽基线：上次事件时手指的屏幕坐标
        final int[] lastXY = new int[2];       // 拖拽基线：上次事件时窗口位置
        final boolean[] moved = {false};
        final long[] downAt = {0};
        final int[] mode = {MODE_IDLE};
        return (v, event) -> {
            scaleDetector.onTouchEvent(event);
            if (scaleDetector.isInProgress()) return true;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastRaw[0] = event.getRawX();
                    lastRaw[1] = event.getRawY();
                    lastXY[0] = params.x;
                    lastXY[1] = params.y;
                    moved[0] = false;
                    downAt[0] = System.currentTimeMillis();
                    mode[0] = MODE_DRAG;
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    // 第二根手指按下 → 明确进入缩放模式，期间绝不拖拽
                    mode[0] = MODE_SCALE;
                    moved[0] = true; // 缩放手势结束后不触发单击/长按
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    // 一根手指抬起、还剩一根 → 把拖拽基线重新锚定到剩余手指，
                    // 否则残余位移会把图片"瞬移"到旧基线上（妹妹反馈的抽搐根因）
                    if (event.getPointerCount() - 1 == 1) {
                        int upIdx = event.getActionIndex();
                        int remainIdx = (upIdx == 0) ? 1 : 0;
                        lastRaw[0] = event.getRawX(remainIdx);
                        lastRaw[1] = event.getRawY(remainIdx);
                        lastXY[0] = params.x;
                        lastXY[1] = params.y;
                        mode[0] = MODE_DRAG;
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (mode[0] == MODE_DRAG && event.getPointerCount() == 1) {
                        float dx = event.getRawX() - lastRaw[0];
                        float dy = event.getRawY() - lastRaw[1];
                        if (Math.abs(dx) > 8 || Math.abs(dy) > 8) moved[0] = true;
                        params.x = lastXY[0] + (int) dx;
                        params.y = lastXY[1] + (int) dy;
                        wm.updateViewLayout(rootView, params);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    long held = System.currentTimeMillis() - downAt[0];
                    if (!moved[0] && held < 500) {
                        playTap();
                    } else if (!moved[0] && held >= 600) {
                        // 长按关闭悬浮窗
                        hideNow();
                    }
                    mode[0] = MODE_IDLE;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    mode[0] = MODE_IDLE;
                    return true;
            }
            return true;
        };
    }

    private void applySize() {
        if (rootView == null || params == null) return;
        float density = getResources().getDisplayMetrics().density;
        params.width = (int) (widthDp * density) + touchPadPx * 2;
        params.height = (int) (widthDp * aspect * density) + touchPadPx * 2;
        wm.updateViewLayout(rootView, params);
    }

    /** 轻点：挤压回弹 + 按压音 Ya1、松手音 Ya2 排期衔接（与 App 内交互一致） */
    private void playTap() {
        if (!tapSquishOn && (soundPool == null || squeakId == 0)) return;
        if (tapSquishOn && imgView != null) {
            imgView.setPivotX(imgView.getWidth() / 2f);
            imgView.setPivotY(imgView.getHeight());
            imgView.animate()
                    .scaleX(1.06f).scaleY(0.85f).setDuration(90)
                    .withEndAction(() -> {
                        if (imgView != null) {
                            imgView.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                        }
                    }).start();
        }
        if (soundPool != null && squeakId != 0) {
            soundPool.play(squeakId, volume, volume, 1, 0, 1f);
            // Ya1 结束前 40ms 接 Ya2（对齐 App 内的松手音衔接）
            if (squeak2Id != 0) {
                long delay = Math.max(0, squeakDurationMs - 40);
                mainHandler.postDelayed(() -> {
                    if (soundPool != null) soundPool.play(squeak2Id, volume, volume, 1, 0, 1f);
                }, delay);
            }
        }
    }

    private void initSound() {
        try {
            soundPool = new SoundPool.Builder()
                    .setMaxStreams(2)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA).build())
                    .build();
            squeakId = loadAssetSound("public/assets/Ya1.mp3");
            squeak2Id = loadAssetSound("public/assets/Ya2.mp3");
            squeakDurationMs = assetDurationMs("public/assets/Ya1.mp3");
        } catch (Exception e) {
            squeakId = 0; // 无声兜底
        }
    }

    /** SoundPool 不支持 byte[]/流，先落到缓存文件再加载 */
    private int loadAssetSound(String assetPath) {
        try (InputStream is = getAssets().open(assetPath)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            String name = assetPath.replace('/', '_');
            java.io.File tmp = new java.io.File(getCacheDir(), name);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                fos.write(bos.toByteArray());
            }
            return soundPool.load(tmp.getAbsolutePath(), 1);
        } catch (Exception e) {
            return 0;
        }
    }

    private long assetDurationMs(String assetPath) {
        try (InputStream is = getAssets().open(assetPath)) {
            String name = assetPath.replace('/', '_');
            java.io.File tmp = new java.io.File(getCacheDir(), "dur_" + name);
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
            }
            android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
            mmr.setDataSource(tmp.getAbsolutePath());
            String d = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            mmr.release();
            if (d != null) return Long.parseLong(d);
        } catch (Exception ignored) {
        }
        return 240;
    }

    private void hideNow() {
        removeView();
        stopForeground(true);
        stopSelf();
    }

    private void removeView() {
        if (rootView != null) {
            try {
                wm.removeView(rootView);
            } catch (Exception ignored) {
            }
            rootView = null;
            imgView = null;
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
