package com.xstreaming.input;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Persistent log for the USB controller path, so connection problems can
 * be diagnosed from inside the app instead of needing adb/logcat.
 * Stored in the app-specific external files directory (no permission
 * needed) and capped so it cannot grow without bound.
 */
public final class UsbLog {

    private static final String TAG = "UsbLog";
    private static final String FILE_NAME = "usb-controller.log";
    private static final long MAX_BYTES = 256 * 1024;

    private static Context appContext;

    private UsbLog() {
    }

    public static synchronized void init(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
        }
    }

    private static File logFile() {
        if (appContext == null) {
            return null;
        }
        File dir = appContext.getExternalFilesDir(null);
        if (dir == null) {
            dir = appContext.getFilesDir();
        }
        return new File(dir, FILE_NAME);
    }

    public static synchronized void log(String message) {
        Log.d(TAG, message);
        File file = logFile();
        if (file == null) {
            return;
        }
        try {
            if (file.exists() && file.length() > MAX_BYTES) {
                // Keep only the newest half.
                String content = readAll(file);
                int cut = content.length() / 2;
                int newline = content.indexOf('\n', cut);
                String kept = newline >= 0 ? content.substring(newline + 1) : "";
                try (FileWriter writer = new FileWriter(file, false)) {
                    writer.write(kept);
                }
            }
            String timestamp = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(new Date());
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(timestamp + " " + message + "\n");
            }
        } catch (Exception e) {
            Log.d(TAG, "Failed to write log: " + e);
        }
    }

    private static String readAll(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) Math.min(file.length(), MAX_BYTES * 2)];
            int read = in.read(buffer);
            if (read <= 0) {
                return "";
            }
            return new String(buffer, 0, read, StandardCharsets.UTF_8);
        }
    }

    public static synchronized String read(Context context) {
        init(context);
        File file = logFile();
        if (file == null || !file.exists()) {
            return "";
        }
        try {
            return readAll(file);
        } catch (Exception e) {
            return "Failed to read log: " + e;
        }
    }

    public static synchronized void clear(Context context) {
        init(context);
        File file = logFile();
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }
}
