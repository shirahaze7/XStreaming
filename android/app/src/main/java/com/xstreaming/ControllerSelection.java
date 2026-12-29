package com.xstreaming;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets the user pick which connected controller actually sends input.
 *
 * Every input path (Android InputDevice events, the SDL kernel, and the
 * USB override driver) checks {@link #isAllowed} before forwarding input
 * to JS. An empty selection means "automatic": every controller is
 * allowed, which is the historical behaviour.
 *
 * Controllers are identified by a stable-ish key:
 *   input:<InputDevice descriptor>  for Android/SDL devices
 *   usb:<vid>:<pid>:<product name>  for USB override devices
 * Two identical USB pads share a key and are treated as one.
 */
public final class ControllerSelection {
    private static final String PREFS = "controller_selection";
    private static final String KEY_SELECTED = "selected_key";

    // USB override controllers currently claimed by UsbDriverService,
    // key -> display label. InputDevice controllers are enumerated
    // directly from InputManager instead.
    private static final ConcurrentHashMap<String, String> USB_CONTROLLERS =
            new ConcurrentHashMap<>();

    private ControllerSelection() {}

    public static String getSelectedKey(Context context) {
        if (context == null) {
            return "";
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = prefs.getString(KEY_SELECTED, "");
        return key == null ? "" : key;
    }

    public static void setSelectedKey(Context context, String key) {
        if (context == null) {
            return;
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SELECTED, key == null ? "" : key)
                .apply();
    }

    public static boolean isAllowed(Context context, String deviceKey) {
        String selected = getSelectedKey(context);
        return selected.isEmpty() || selected.equals(deviceKey);
    }

    public static boolean isInputDeviceAllowed(Context context, InputDevice device) {
        if (device == null) {
            return getSelectedKey(context).isEmpty();
        }
        return isAllowed(context, inputDeviceKey(device));
    }

    public static String inputDeviceKey(InputDevice device) {
        String descriptor = device.getDescriptor();
        if (descriptor != null && !descriptor.isEmpty()) {
            return "input:" + descriptor;
        }
        return String.format("input:%04x:%04x:%s",
                device.getVendorId(), device.getProductId(), device.getName());
    }

    public static String usbKey(int vendorId, int productId, String productName) {
        return String.format("usb:%04x:%04x:%s",
                vendorId, productId, productName == null ? "" : productName);
    }

    public static void registerUsbController(String key, String label) {
        if (key != null) {
            USB_CONTROLLERS.put(key, label == null ? key : label);
        }
    }

    public static void unregisterUsbController(String key) {
        if (key != null) {
            USB_CONTROLLERS.remove(key);
        }
    }

    public static List<Map.Entry<String, String>> usbControllers() {
        return new ArrayList<>(USB_CONTROLLERS.entrySet());
    }
}
