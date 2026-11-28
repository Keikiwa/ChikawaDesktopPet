package com.chikawa.pet;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * 悬浮桌宠插件：
 *  - checkOverlay / requestOverlay：管理"显示在其他应用上层"权限
 *  - show / hide：开关悬浮窗服务（图片以 base64 传入）
 */
@CapacitorPlugin(name = "FloatingPet")
public class FloatingPetPlugin extends Plugin {

    @PluginMethod
    public void checkOverlay(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("granted", Settings.canDrawOverlays(getContext()));
        call.resolve(ret);
    }

    @PluginMethod
    public void requestOverlay(PluginCall call) {
        if (!Settings.canDrawOverlays(getContext())) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getContext().getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (getActivity() != null) {
                getActivity().startActivity(intent);
            } else {
                getContext().startActivity(intent);
            }
        }
        call.resolve();
    }

    @PluginMethod
    public void show(PluginCall call) {
        String base64 = call.getString("base64", "");
        if (base64 == null || base64.isEmpty()) {
            call.reject("base64 required");
            return;
        }
        Intent intent = new Intent(getContext(), FloatingPetService.class);
        intent.setAction(FloatingPetService.ACTION_SHOW);
        intent.putExtra(FloatingPetService.EXTRA_BASE64, base64);
        putConfig(intent, call);
        ContextCompat.startForegroundService(getContext(), intent);
        call.resolve();
    }

    @PluginMethod
    public void hide(PluginCall call) {
        Intent intent = new Intent(getContext(), FloatingPetService.class);
        intent.setAction(FloatingPetService.ACTION_HIDE);
        getContext().startService(intent);
        call.resolve();
    }

    /** 悬浮窗运行中的配置热更新（大小/单击挤压/音量） */
    @PluginMethod
    public void setConfig(PluginCall call) {
        Intent intent = new Intent(getContext(), FloatingPetService.class);
        intent.setAction(FloatingPetService.ACTION_CONFIG);
        putConfig(intent, call);
        getContext().startService(intent);
        call.resolve();
    }

    private void putConfig(Intent intent, PluginCall call) {
        Double sizeDp = call.getDouble("sizeDp");
        Boolean tapSquish = call.getBoolean("tapSquish");
        Double volume = call.getDouble("volume");
        if (sizeDp != null) intent.putExtra(FloatingPetService.EXTRA_SIZE_DP, sizeDp.floatValue());
        if (tapSquish != null) intent.putExtra(FloatingPetService.EXTRA_TAP_SQUISH, tapSquish.booleanValue());
        if (volume != null) intent.putExtra(FloatingPetService.EXTRA_VOLUME, volume.floatValue());
    }
}
