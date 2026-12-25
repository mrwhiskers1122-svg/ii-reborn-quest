package com.iimenu.questreborn;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Onboarding screen. It follows the same steps as the Delta ADB tutorial:
 * developer mode -> wireless debugging -> pair with code -> connect ->
 * grant overlay permission -> start the menu overlay.
 */
public class MainActivity extends Activity {
    private static final int ACCENT = 0xFF00E5FF;
    private static final int TEXT = 0xFFE6EDF3;
    private static final int MUTED = 0xFF9AA4B2;
    private static final int BG = 0xFF0B0F14;
    private static final int CARD = 0xFF111821;
    private static final int STROKE = 0xFF22303F;
    private static final int OK = 0xFF00FF66;

    private final AdbBridge bridge = AdbBridge.get();

    private EditText hostInput;
    private EditText pairPortInput;
    private EditText pairCodeInput;
    private EditText connectPortInput;
    private TextView adbStatus;
    private TextView overlayStatus;
    private TextView shellResult;
    private TextView logView;
    private Button pairButton;
    private Button connectButton;
    private Button autoButton;
    private Button shellButton;
    private Button menuButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(18), dp(24), dp(28));
        scroll.addView(root);
        setContentView(scroll);

        root.addView(text("ii REBORN", 30, ACCENT, Typeface.BOLD));
        root.addView(text("Quest 2 host  \u00b7  v1.3.0-quest.3  \u00b7  ported from iimenu/project 1.3.0", 12, MUTED, Typeface.NORMAL));
        root.addView(space(14));

        // ---------- status ----------
        LinearLayout statusCard = card();
        adbStatus = text("ADB: not connected", 15, TEXT, Typeface.BOLD);
        statusCard.addView(adbStatus);
        statusCard.addView(text("This app pairs with the headset's own Wireless Debugging, like the Delta ADB flow. No PC is needed.", 12, MUTED, Typeface.NORMAL));
        root.addView(statusCard);

        // ---------- step 1 ----------
        LinearLayout s1 = card();
        s1.addView(heading("1 \u00b7 Developer Mode and Wireless Debugging"));
        s1.addView(text("Turn on Developer Mode in the Meta Horizon app (Menu \u2192 Devices \u2192 your headset \u2192 Developer Mode). In the headset open Settings \u2192 System \u2192 Developer, turn on Wireless Debugging, then tap \"Pair device with pairing code\".", 13, TEXT, Typeface.NORMAL));
        s1.addView(space(8));
        s1.addView(button("Open Developer Options", v -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        root.addView(s1);

        // ---------- step 2: pair ----------
        LinearLayout s2 = card();
        s2.addView(heading("2 \u00b7 Pair with the pairing code"));
        s2.addView(text("Type the address, port and 6-digit code from the \"Pair device with pairing code\" popup. Keep the popup open until pairing finishes.", 13, TEXT, Typeface.NORMAL));
        s2.addView(space(8));
        hostInput = edit("IP address (default 127.0.0.1)", InputType.TYPE_CLASS_TEXT);
        hostInput.setText("127.0.0.1");
        s2.addView(hostInput);
        pairPortInput = edit("Pairing port", InputType.TYPE_CLASS_NUMBER);
        s2.addView(pairPortInput);
        pairCodeInput = edit("6-digit pairing code", InputType.TYPE_CLASS_NUMBER);
        s2.addView(pairCodeInput);
        s2.addView(space(4));
        pairButton = button("Pair headset", v -> doPair());
        s2.addView(pairButton);
        root.addView(s2);

        // ---------- step 3: connect ----------
        LinearLayout s3 = card();
        s3.addView(heading("3 \u00b7 Connect to the ADB shell"));
        s3.addView(text("After pairing, open the Wireless Debugging screen again and read the \"IP address & Port\" at the top (the port is different from the pairing port). Enter that port, or let the app find it with mDNS. Approve the \"Allow USB debugging\" prompt in the headset if it appears.", 13, TEXT, Typeface.NORMAL));
        s3.addView(space(8));
        connectPortInput = edit("Connect port (from Wireless Debugging screen)", InputType.TYPE_CLASS_NUMBER);
        s3.addView(connectPortInput);
        s3.addView(space(4));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        connectButton = button("Connect", v -> doConnect());
        autoButton = button("Find port and connect", v -> doAutoConnect());
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(8);
        row.addView(connectButton, lp1);
        row.addView(autoButton, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        s3.addView(row);
        root.addView(s3);

        // ---------- step 4: shell check ----------
        LinearLayout s4 = card();
        s4.addView(heading("4 \u00b7 Check ADB shell access"));
        s4.addView(text("Runs one test command through the paired ADB shell.", 13, TEXT, Typeface.NORMAL));
        s4.addView(space(8));
        shellButton = button("Check ADB shell", v -> doShellCheck());
        s4.addView(shellButton);
        shellResult = text("", 12, MUTED, Typeface.NORMAL);
        s4.addView(shellResult);
        root.addView(s4);

        // ---------- step 5: overlay ----------
        LinearLayout s5 = card();
        s5.addView(heading("5 \u00b7 Start the menu overlay"));
        overlayStatus = text("Overlay permission: not granted", 13, TEXT, Typeface.NORMAL);
        s5.addView(overlayStatus);
        s5.addView(space(8));
        s5.addView(button("Allow display over other apps", v -> openOverlaySettings()));
        s5.addView(space(6));
        menuButton = button("Start menu overlay", v -> startOverlay());
        s5.addView(menuButton);
        s5.addView(space(6));
        s5.addView(text("The overlay is a 2D panel with real runtime mods: flight, world scale (long arms, tiny/giant monke), camera and render settings. They are sent as Quest system properties through the paired ADB shell, so they apply in Gilla, Gorilla Tag and any other VR app.", 12, MUTED, Typeface.NORMAL));
        root.addView(s5);

        // ---------- log ----------
        LinearLayout logCard = card();
        logCard.addView(heading("Log"));
        logView = text("Ready.", 12, MUTED, Typeface.NORMAL);
        logCard.addView(logView);
        root.addView(logCard);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        boolean can = Settings.canDrawOverlays(this);
        overlayStatus.setText("Overlay permission: " + (can ? "granted" : "not granted"));
        overlayStatus.setTextColor(can ? OK : TEXT);
        if (bridge.isConnected()) {
            ModEngine.get().clearStuckHeadlock();
        }
    }

    private void refreshStatus() {
        boolean connected = bridge.isConnected();
        adbStatus.setText(connected ? "ADB: connected" : "ADB: not connected");
        adbStatus.setTextColor(connected ? OK : TEXT);
    }

    private void doPair() {
        final String host = valueOf(hostInput, "127.0.0.1");
        final int port = intOf(pairPortInput);
        final String code = pairCodeInput.getText().toString().trim();
        if (port <= 0 || port > 65535) {
            log("Enter the pairing port shown on the headset.");
            return;
        }
        if (code.length() < 6) {
            log("Enter the 6-digit pairing code.");
            return;
        }
        pairButton.setEnabled(false);
        log("Pairing " + host + ":" + port + " ...");
        bridge.pair(host, port, code, (ok, message) -> {
            log(message);
            if (!ok) {
                pairButton.setEnabled(true);
                return;
            }
            log("Looking for the Wireless Debugging port ...");
            bridge.autoConnect((ok2, message2) -> {
                log(message2);
                if (!ok2) {
                    log("Enter the connect port from the Wireless Debugging screen and press Connect.");
                }
                pairButton.setEnabled(true);
                refreshStatus();
                if (ok2) ModEngine.get().clearStuckHeadlock();
            });
        });
    }

    private void doConnect() {
        final String host = valueOf(hostInput, "127.0.0.1");
        final int port = intOf(connectPortInput);
        if (port <= 0 || port > 65535) {
            log("Enter the connect port from the Wireless Debugging screen.");
            return;
        }
        log("Connecting to " + host + ":" + port + " ...");
        bridge.connect(host, port, (ok, message) -> {
            log(message);
            refreshStatus();
            if (ok) ModEngine.get().clearStuckHeadlock();
        });
    }

    private void doAutoConnect() {
        log("Searching for the Wireless Debugging port ...");
        bridge.autoConnect((ok, message) -> {
            log(message);
            refreshStatus();
            if (ok) ModEngine.get().clearStuckHeadlock();
        });
    }

    private void doShellCheck() {
        shellResult.setText("Running ...");
        bridge.shell("getprop ro.product.model; getprop ro.build.version.release; id", (ok, message) -> {
            shellResult.setText(message);
            if (!ok) {
                log(message);
            } else {
                log("Shell check finished.");
                refreshStatus();
            }
        });
    }

    private void startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            log("Grant the overlay permission first.");
            openOverlaySettings();
            return;
        }
        startForegroundService(new Intent(this, OverlayService.class));
        log("Menu overlay started. Open Gilla, Gorilla Tag or another VR app and look for the ii REBORN panel.");
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (ActivityNotFoundException e2) {
                log("Overlay settings are not available on this device.");
            }
        }
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException e) {
            log("This settings page is not available on this device.");
        }
    }

    private void log(String line) {
        String current = logView.getText().toString();
        if (current.equals("Ready.") || current.length() > 3000) {
            current = "";
        }
        logView.setText(current.isEmpty() ? line : current + "\n" + line);
    }

    // ---------- small view helpers ----------

    private String valueOf(EditText edit, String fallback) {
        String s = edit.getText().toString().trim();
        return s.isEmpty() ? fallback : s;
    }

    private int intOf(EditText edit) {
        try {
            return Integer.parseInt(edit.getText().toString().trim());
        } catch (Exception e) {
            return -1;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private View space(int heightDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return v;
    }

    private TextView text(String s, float sp, int color, int style) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.MONOSPACE, style);
        tv.setLineSpacing(0f, 1.15f);
        return tv;
    }

    private TextView heading(String s) {
        TextView tv = text(s, 15, ACCENT, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), STROKE);
        layout.setBackground(bg);
        int p = dp(14);
        layout.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        layout.setLayoutParams(lp);
        return layout;
    }

    private EditText edit(String hint, int inputType) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setHintTextColor(0xFF6B7785);
        edit.setTextColor(TEXT);
        edit.setTextSize(14);
        edit.setInputType(inputType);
        edit.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF0B0F14);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), STROKE);
        edit.setBackground(bg);
        int p = dp(10);
        edit.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        edit.setLayoutParams(lp);
        return edit;
    }

    private Button button(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        b.setTextColor(0xFF04121A);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ACCENT);
        bg.setCornerRadius(dp(8));
        b.setBackground(bg);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }
}
