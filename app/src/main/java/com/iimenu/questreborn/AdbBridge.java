package com.iimenu.questreborn;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import io.github.muntashirakon.adb.AdbStream;

/**
 * Runs every ADB call off the UI thread and posts results back to the main thread.
 */
public final class AdbBridge {
    public interface Cb {
        void done(boolean ok, String message);
    }

    public interface LineCb {
        void onLine(String line);
    }

    private static final String TAG = "RebornAdbBridge";
    private static final AdbBridge INSTANCE = new AdbBridge();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Context app;
    private volatile AdbStream lineStream;
    private volatile Runnable onLineStreamClosed;

    private AdbBridge() {}

    public static AdbBridge get() {
        return INSTANCE;
    }

    public void init(@NonNull Context context) {
        app = context.getApplicationContext();
    }

    private void post(final Cb cb, final boolean ok, final String message) {
        main.post(() -> cb.done(ok, message));
    }

    private static String err(Throwable t) {
        String m = t.getMessage();
        return (m == null || m.isEmpty()) ? t.toString() : m;
    }

    private AbsAdbConnectionManager manager() throws Exception {
        return RebornAdb.getInstance(app);
    }

    public boolean isConnected() {
        try {
            return manager().isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Pair with the headset's Wireless Debugging pairing port using the 6-digit code. */
    public void pair(final String host, final int port, final String code, final Cb cb) {
        executor.execute(() -> {
            try {
                boolean ok = manager().pair(host, port, code);
                post(cb, ok, ok ? "Pairing accepted." : "Pairing was refused.");
            } catch (Throwable t) {
                post(cb, false, "Pairing failed: " + err(t));
            }
        });
    }

    /** Connect to the Wireless Debugging TLS port (the "IP address & Port" on the main screen). */
    public void connect(final String host, final int port, final Cb cb) {
        executor.execute(() -> {
            try {
                boolean ok = manager().connect(host, port);
                if (ok) onTransportReady();
                post(cb, ok, ok ? "Connected to ADB shell." : "Connection refused.");
            } catch (AdbPairingRequiredException e) {
                post(cb, false, "Not paired yet. Complete the pairing step first.");
            } catch (Throwable t) {
                post(cb, false, "Connect failed: " + err(t));
            }
        });
    }

    /** Discover the wireless debugging port with mDNS and connect. */
    public void autoConnect(final Cb cb) {
        executor.execute(() -> {
            try {
                boolean ok = manager().autoConnect(app, 8000);
                if (ok) onTransportReady();
                post(cb, ok, ok ? "Connected to ADB shell." : "No Wireless Debugging port found. Enter the port by hand.");
            } catch (AdbPairingRequiredException e) {
                post(cb, false, "Not paired yet. Complete the pairing step first.");
            } catch (Throwable t) {
                post(cb, false, "Auto-connect failed: " + err(t));
            }
        });
    }

    public void disconnect(final Cb cb) {
        executor.execute(() -> {
            try {
                stopLineStream();
                FastShell.get().stop();
                manager().disconnect();
                post(cb, true, "Disconnected.");
            } catch (Throwable t) {
                post(cb, false, "Disconnect failed: " + err(t));
            }
        });
    }

    private void onTransportReady() {
        main.post(() -> {
            try {
                FastShell.get().start(app);
            } catch (Throwable t) {
                Log.e(TAG, "fast shell start failed", t);
            }
        });
    }

    /** Run one shell command as the ADB shell user and return its output. */
    public void shell(final String command, final Cb cb) {
        executor.execute(() -> {
            try {
                StringBuilder out = new StringBuilder();
                try (AdbStream stream = manager().openStream("shell:" + command);
                     InputStream in = stream.openInputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    int total = 0;
                    while ((count = in.read(buffer)) != -1 && total < 65536) {
                        out.append(new String(buffer, 0, count, StandardCharsets.UTF_8));
                        total += count;
                    }
                }
                post(cb, true, out.toString().trim());
            } catch (Throwable t) {
                post(cb, false, "Shell failed: " + err(t));
            }
        });
    }

    /**
     * Open a long-running shell command (for example "getevent -lt") and hand
     * each line of output to the callback. Runs on its own thread so the
     * command executor stays free.
     */
    public void startLineStream(final String command, final LineCb cb) {
        stopLineStream();
        Thread thread = new Thread(() -> {
            try {
                AdbStream s = manager().openStream("shell:" + command);
                lineStream = s;
                InputStream in = s.openInputStream();
                StringBuilder sb = new StringBuilder();
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    int nl;
                    while ((nl = sb.indexOf("\n")) >= 0) {
                        String line = sb.substring(0, nl);
                        sb.delete(0, nl + 1);
                        try {
                            cb.onLine(line);
                        } catch (Exception ignored) {
                        }
                    }
                    if (sb.length() > 8192) sb.setLength(0);
                }
            } catch (Throwable ignored) {
            } finally {
                lineStream = null;
                Runnable closed = onLineStreamClosed;
                if (closed != null) closed.run();
            }
        }, "reborn-line-stream");
        thread.setDaemon(true);
        thread.start();
    }

    public void setOnLineStreamClosed(Runnable callback) {
        onLineStreamClosed = callback;
    }

    public void stopLineStream() {
        AdbStream s = lineStream;
        lineStream = null;
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
