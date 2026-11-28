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
}
