package com.iimenu.questreborn;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.OutputStream;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;

import io.github.muntashirakon.adb.AdbStream;

/**
 * One long-lived "shell:" stream over the paired ADB connection.
 * Commands are batched. sendFast() keeps only the newest per-frame movement
 * command so the shell never lags behind the render loop.
 */
public final class FastShell {
    private static final String TAG = "RebornFastShell";
    private static final FastShell INSTANCE = new FastShell();

    private final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(256);
    private final AtomicReference<String> fast = new AtomicReference<>();
    private final Object signal = new Object();
    private final Handler main = new Handler(Looper.getMainLooper());

    private volatile AdbStream stream;
    private volatile OutputStream out;
    private volatile boolean running;
    private volatile Runnable onLost;

    private FastShell() {}

    public static FastShell get() {
        return INSTANCE;
    }

    public void setOnLost(Runnable callback) {
        onLost = callback;
    }

    public boolean isRunning() {
        return running && out != null;
    }

    public synchronized void start(Context context) {
        if (isRunning()) return;
        try {
            AdbStream s = RebornAdb.getInstance(context).openStream("shell:");
            stream = s;
            out = s.openOutputStream();
            running = true;
            Thread thread = new Thread(this::loop, "reborn-fastshell");
            thread.setDaemon(true);
            thread.start();
        } catch (Throwable e) {
            Log.e(TAG, "open shell failed", e);
            running = false;
            stream = null;
            out = null;
        }
    }

    public synchronized void stop() {
        running = false;
        out = null;
        fast.set(null);
        queue.clear();
        AdbStream s = stream;
        stream = null;
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
        wake();
    }

    /** Queue a command. */
    public void send(String command) {
        if (!running || command == null) return;
        if (!queue.offer(command)) {
            queue.poll();
            queue.offer(command);
        }
        wake();
    }

    /** Keep only the newest command (used for headlock position updates). */
    public void sendFast(String command) {
        if (!running || command == null) return;
        fast.set(command);
        wake();
    }

    private void wake() {
        synchronized (signal) {
            signal.notifyAll();
        }
    }

    private void loop() {
        while (running) {
            try {
                String payload = null;
                String first = queue.poll();
                if (first != null) {
                    StringBuilder sb = new StringBuilder(first);
                    for (int i = 0; i < 8; i++) {
                        String next = queue.poll();
                        if (next == null) break;
                        sb.append('\n').append(next);
                    }
                    payload = sb.toString();
                } else {
                    payload = fast.getAndSet(null);
                }
                if (payload == null) {
                    synchronized (signal) {
                        signal.wait(20L);
                    }
                    continue;
                }
                OutputStream o = out;
                if (o != null) {
                    o.write((payload + "\n").getBytes());
                    o.flush();
                }
            } catch (InterruptedException e) {
                break;
            } catch (Throwable e) {
                running = false;
                out = null;
                Runnable lost = onLost;
                if (lost != null) main.post(lost);
                break;
            }
        }
    }
}
