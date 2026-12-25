package com.iimenu.questreborn;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Floating 2D mod menu. Shows the runtime mods from {@link ModEngine}, themed
 * like the ii Reborn menu. Works on top of any VR app.
 */
public class OverlayService extends Service {
    private static final String TAG = "iiRebornOverlay";
    private static final String CHANNEL_ID = "ii_reborn_menu";
    private static final String PREFS = "reborn";

    public static final String[] THEME_NAMES = {"Cyan", "Green", "Lime", "Amber", "Orange", "Red", "Blood"};
    public static final int[] THEME_COLORS = {
            0xFF00E5FF, 0xFF00FF66, 0xFFB6FF00, 0xFFFFC400, 0xFFFF7A00, 0xFFFF2D2D, 0xFF8B0000
    };

    private WindowManager windowManager;
    private WindowManager.LayoutParams params;
    private LinearLayout panel;
    private LinearLayout body;
    private TextView titleView;
    private TextView statusView;
    private LinearLayout tabRow;
    private LinearLayout content;
    private ScrollView contentScroll;
    private GradientDrawable panelBackground;
    private int themeIndex;
    private int accent;
    private int currentTab;
    private boolean minimized;
    private DragTouch dragTouch;
    private final ModEngine engine = ModEngine.get();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            handler.postDelayed(this, 450);
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotice();
        engine.start(this);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        themeIndex = Math.max(0, Math.min(THEME_NAMES.length - 1, prefs.getInt("theme", 0)));
        accent = THEME_COLORS[themeIndex];
        buildPanel();

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        params = new WindowManager.LayoutParams(
                dp(390),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = dp(50);
        params.y = dp(70);
        try {
            windowManager.addView(panel, params);
        } catch (Exception e) {
            Log.e(TAG, "Unable to add overlay", e);
            stopSelf();
            return;
        }
        handler.post(statusTick);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(statusTick);
        engine.shutdown();
        if (windowManager != null && panel != null) {
            try {
                windowManager.removeView(panel);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    private void startForegroundNotice() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "ii Reborn overlay", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Keeps the ii Reborn menu panel on top of other apps.");
        nm.createNotificationChannel(channel);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("ii Reborn Quest")
                .setContentText("Mod menu overlay is active")
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .build();
        startForeground(1, notification);
    }

    // ---------- panel ----------

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutParams(new ViewGroup.LayoutParams(dp(390), ViewGroup.LayoutParams.WRAP_CONTENT));
        panelBackground = new GradientDrawable();
        panelBackground.setColor(0xF00E141C);
        panelBackground.setCornerRadius(dp(14));
        panelBackground.setStroke(dp(2), accent);
        panel.setBackground(panelBackground);
        panel.setPadding(dp(12), dp(10), dp(12), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        titleView = new TextView(this);
        titleView.setText("ii REBORN");
        titleView.setTextSize(19);
        titleView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        titleView.setTextColor(accent);
        header.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView version = new TextView(this);
        version.setText("v1.3.0 \u00b7 QUEST");
        version.setTextSize(10);
        version.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        version.setTextColor(0xFF9AA4B2);
        header.addView(version);
        header.addView(headerButton("\u2013", v -> toggleMinimized()));
        header.addView(headerButton("\u00d7", v -> stopSelf()));
        panel.addView(header);
        dragTouch = new DragTouch();
        header.setOnTouchListener(dragTouch);

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        panel.addView(body);

        statusView = new TextView(this);
        statusView.setTextSize(11);
        statusView.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        statusView.setPadding(0, dp(6), 0, dp(4));
        body.addView(statusView);

        tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(tabRow);

        contentScroll = new ScrollView(this);
        contentScroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(330)));
        contentScroll.setPadding(0, dp(6), 0, 0);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        contentScroll.addView(content);
        body.addView(contentScroll);

        // footer: theme swatches
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(0, dp(8), 0, 0);
        TextView themeLabel = new TextView(this);
        themeLabel.setText("THEME ");
        themeLabel.setTextSize(10);
        themeLabel.setTextColor(0xFF9AA4B2);
        themeLabel.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        footer.addView(themeLabel);
        for (int i = 0; i < THEME_NAMES.length; i++) {
            final int index = i;
            View swatch = new View(this);
            GradientDrawable swatchBg = new GradientDrawable();
            swatchBg.setColor(THEME_COLORS[i]);
            swatchBg.setCornerRadius(dp(4));
            swatch.setBackground(swatchBg);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(22), dp(22));
            slp.rightMargin = dp(6);
            swatch.setLayoutParams(slp);
            swatch.setOnClickListener(v -> applyTheme(index));
            footer.addView(swatch);
        }
        body.addView(footer);

        TextView note = new TextView(this);
        note.setText("Mods act on the headset VR runtime and apply in every VR app, including Gilla and Gorilla Tag.");
        note.setTextSize(10);
        note.setTextColor(0xFF9AA4B2);
        note.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        note.setPadding(0, dp(6), 0, 0);
        body.addView(note);

        renderTabs();
        renderContent();
        refreshStatus();
    }

    private TextView headerButton(String label, View.OnClickListener listener) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(18);
        b.setTextColor(0xFFE6EDF3);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(2), dp(10), dp(2));
        b.setOnClickListener(listener);
        return b;
    }

    private class DragTouch implements View.OnTouchListener {
        private int startX;
        private int startY;
        private float downX;
        private float downY;
        private boolean moved;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = params.x;
                    startY = params.y;
                    downX = event.getRawX();
                    downY = event.getRawY();
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    params.x = startX + (int) (event.getRawX() - downX);
                    params.y = startY + (int) (event.getRawY() - downY);
                    moved = true;
                    try {
                        windowManager.updateViewLayout(panel, params);
                    } catch (Exception ignored) {
                    }
                    return true;
                default:
                    return moved;
            }
        }
    }

    private void toggleMinimized() {
        minimized = !minimized;
        body.setVisibility(minimized ? View.GONE : View.VISIBLE);
        titleView.setText(minimized ? "ii REBORN \u25b8" : "ii REBORN");
    }

    private void applyTheme(int index) {
        themeIndex = index;
        accent = THEME_COLORS[index];
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("theme", index).apply();
        panelBackground.setStroke(dp(2), accent);
        titleView.setTextColor(accent);
        renderTabs();
        renderContent();
    }

    private void refreshStatus() {
        boolean connected = AdbBridge.get().isConnected();
        int armed = 0;
        for (ModEngine.Tab tab : ModEngine.tabs()) {
            for (ModEngine.Section section : tab.sections) {
                for (ModEngine.Mod mod : section.mods) {
                    if (mod.kind != ModEngine.INFO && mod.kind != ModEngine.ACTION && engine.armed(mod.id)) {
                        armed++;
                    }
                }
            }
        }
        String state = connected ? "\u25cf ADB connected" : "\u25cb ADB not connected \u2014 pair in the app";
        statusView.setText(state + "  \u00b7  " + armed + " on  \u00b7  " + engine.scaleStatus());
        statusView.setTextColor(connected ? 0xFF00FF66 : 0xFFFFB74D);
    }

    // ---------- tabs and controls ----------

    private void renderTabs() {
        tabRow.removeAllViews();
        int index = 0;
        for (ModEngine.Tab tab : ModEngine.tabs()) {
            final int i = index++;
            TextView b = new TextView(this);
            b.setText(tab.name);
            b.setTextSize(12);
            b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(8), dp(6), dp(8), dp(6));
            GradientDrawable bg = new GradientDrawable();
            if (i == currentTab) {
                bg.setColor(accent);
                b.setTextColor(0xFF04121A);
            } else {
                bg.setColor(0xFF18222E);
                bg.setStroke(dp(1), 0xFF2A3A4A);
                b.setTextColor(0xFFE6EDF3);
            }
            bg.setCornerRadius(dp(7));
            b.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = (i < ModEngine.tabs().size() - 1) ? dp(4) : 0;
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                currentTab = i;
                renderTabs();
                renderContent();
            });
            tabRow.addView(b);
        }
    }

    private void renderContent() {
        content.removeAllViews();
        if (currentTab < 0 || currentTab >= ModEngine.tabs().size()) return;
        ModEngine.Tab tab = ModEngine.tabs().get(currentTab);
        for (ModEngine.Section section : tab.sections) {
            TextView title = new TextView(this);
            title.setText(section.title);
            title.setTextSize(10);
            title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            title.setTextColor(accent);
            title.setPadding(0, dp(8), 0, dp(4));
            content.addView(title);

            for (ModEngine.Mod mod : section.mods) {
                content.addView(buildRow(mod));
            }
        }
        contentScroll.scrollTo(0, 0);
    }

    private View buildRow(ModEngine.Mod mod) {
        if (mod.kind == ModEngine.INFO) {
            TextView tv = new TextView(this);
            tv.setText(mod.desc);
            tv.setTextSize(11);
            tv.setTextColor(0xFF9AA4B2);
            tv.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
            tv.setPadding(dp(4), 0, dp(4), dp(6));
            return tv;
        }
        if (mod.kind == ModEngine.ACTION) {
            Button b = new Button(this);
            b.setText(mod.name);
            b.setAllCaps(false);
            b.setTextSize(13);
            b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            b.setTextColor(accent);
            GradientDrawable bg = rounded(0xFF101821, accent, dp(8));
            b.setBackground(bg);
            b.setPadding(dp(10), dp(7), dp(10), dp(7));
            b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(4);
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                engine.action(mod);
                Toast.makeText(this, mod.name, Toast.LENGTH_SHORT).show();
                refreshStatus();
            });
            return b;
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = rounded(0xFF101821, 0xFF22303F, dp(8));
        row.setBackground(bg);
        int p = dp(8);
        row.setPadding(p, dp(6), p, dp(6));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(4);
        row.setLayoutParams(rlp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this);
        name.setTextSize(13);
        name.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        name.setTextColor(0xFFFFFFFF);
        if (mod.kind == ModEngine.HOLD) {
            name.setText(mod.name + "  [" + StickInput.inputLabel(mod.input) + "]");
        } else {
            name.setText(mod.name);
        }
        textCol.addView(name);
        TextView desc = new TextView(this);
        desc.setText(mod.desc);
        desc.setTextSize(10);
        desc.setTextColor(0xFF9AA4B2);
        desc.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        textCol.addView(desc);
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (mod.kind == ModEngine.TOGGLE || mod.kind == ModEngine.HOLD) {
            boolean on = engine.armed(mod.id);
            String label = on ? (mod.kind == ModEngine.HOLD ? "ARMED" : "ON") : "OFF";
            Button toggle = pill(label, on);
            toggle.setOnClickListener(v -> {
                engine.setOn(mod, !engine.armed(mod.id));
                renderContent();
                refreshStatus();
            });
            row.addView(toggle);
        } else if (mod.kind == ModEngine.CHOICE_PROP || mod.kind == ModEngine.CHOICE_LOCAL) {
            int count = mod.valueCount();
            int cur = Math.max(0, Math.min(count - 1, engine.choiceOfInt(mod.id, mod.def)));
            Button prev = arrow("\u25c0", () -> {
                engine.setChoice(mod, (cur - 1 + count) % count);
                renderContent();
            });
            TextView value = new TextView(this);
            value.setText(mod.valueLabel(cur));
            value.setTextSize(12);
            value.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            value.setTextColor(accent);
            value.setGravity(Gravity.CENTER);
            value.setPadding(dp(4), 0, dp(4), 0);
            value.setMinWidth(dp(58));
            Button next = arrow("\u25b6", () -> {
                engine.setChoice(mod, (cur + 1) % count);
                renderContent();
            });
            row.addView(prev);
            row.addView(value);
            row.addView(next);
        }
        return row;
    }

    private Button pill(String label, boolean active) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        if (active) {
            b.setTextColor(0xFF04121A);
            b.setBackground(rounded(accent, accent, dp(7)));
        } else {
            b.setTextColor(0xFFE6EDF3);
            b.setBackground(rounded(0xFF18222E, 0xFF2A3A4A, dp(7)));
        }
        b.setPadding(dp(10), dp(5), dp(10), dp(5));
        b.setMinimumWidth(dp(62));
        b.setMinimumHeight(dp(34));
        return b;
    }

    private Button arrow(String label, Runnable onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextColor(0xFFE6EDF3);
        b.setBackground(rounded(0xFF18222E, 0xFF2A3A4A, dp(7)));
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setMinimumWidth(dp(34));
        b.setMinimumHeight(dp(34));
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        g.setStroke(dp(1), stroke);
        return g;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
