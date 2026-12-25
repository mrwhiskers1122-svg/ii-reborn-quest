package com.iimenu.questreborn;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime mod engine for Quest headsets.
 *
 * The mods act on the headset VR runtime through system properties that the
 * ADB shell user is allowed to set:
 *   debug.oculus.headlock + headlock.translation/rotation  -> camera and player view offsets
 *   debug.oculus.ipd, vertOffsetMeters, horizOffsetMeters  -> world scale and body height
 *   debug.oculus.refreshRate, textureWidth, textureHeight, foveation.level, ...
 *
 * Because these are headset-wide runtime properties they apply in every VR app
 * (Gilla, Gorilla Tag, and any other title), not only one package.
 * Controller input comes from "getevent -lt" over the same ADB shell.
 */
public final class ModEngine {
    private static final String TAG = "RebornMods";
    private static final String PREFS = "reborn_mods";

    // kinds
    public static final int TOGGLE = 0;        // prop on/off, stays on (world scale, settings)
    public static final int CHOICE_PROP = 1;   // prop with fixed values
    public static final int HOLD = 2;          // armed; fires while its controller input is held
    public static final int ACTION = 3;        // one-shot command
    public static final int CHOICE_LOCAL = 4;  // tuning value for the loop
    public static final int INFO = 5;

    // inputs
    public static final int IN_RT = 1;
    public static final int IN_LT = 2;
    public static final int IN_RG = 3;
    public static final int IN_LG = 4;
    public static final int IN_A = 5;
    public static final int IN_B = 6;
    public static final int IN_X = 7;
    public static final int IN_Y = 8;
    public static final int IN_RSTICK = 9;
    public static final int IN_LSTICK = 10;
    public static final int IN_BOTH_TRIG = 11;

    // ids
    private static final String FLY = "fly";
    private static final String VELFLY = "velfly";
    private static final String HOVER = "hover";
    private static final String GLIDE = "glide";
    private static final String STICKFLY = "stickfly";
    private static final String STRAFE = "strafe";
    private static final String AUTOFWD = "autofwd";
    private static final String SLOWFALL = "slowfall";
    private static final String AIRBRAKE = "airbrake";
    private static final String BUNNYHOP = "bunnyhop";
    private static final String SWIM = "swim";
    private static final String ZIGZAG = "zigzag";
    private static final String DASH = "dash";
    private static final String BLINK = "blink";
    private static final String LAUNCH = "launch";
    private static final String MOONJUMP = "moonjump";
    private static final String C_SPEED = "c_speed";
    private static final String C_ACCEL = "c_accel";
    private static final String C_SMOOTH = "c_smooth";
    private static final String C_DASH = "c_dash";
    private static final String C_BLINK = "c_blink";
    private static final String C_ARM = "c_arm";
    private static final String C_HEIGHT = "c_height";
    private static final String C_THIRD = "c_third";
    private static final String LONGARMS = "longarms";
    private static final String TINYMONKE = "tinymonke";
    private static final String GIANTMONKE = "giantmonke";
    private static final String TALL = "tall";
    private static final String SHORT = "short";
    private static final String SIDESHIFT = "sideshift";
    private static final String THIRD = "third";
    private static final String SHOULDER = "shoulder";
    private static final String TOPDOWN = "topdown";
    private static final String LOWANGLE = "lowangle";
    private static final String ST_REFRESH = "st_refresh";
    private static final String ST_TEXW = "st_texw";
    private static final String ST_TEXH = "st_texh";
    private static final String ST_FOVEA = "st_fovea";
    private static final String ST_LATE = "st_late";
    private static final String ST_GPU5 = "st_gpu5";
    private static final String LAUNCH_GT = "launch_gt";
    private static final String STOP_GT = "stop_gt";
    private static final String RESET_POS = "reset_pos";
    private static final String RESET_ALL = "reset_all";
    private static final String RECONNECT = "reconnect";

    private static final String GT_PACKAGE = "com.AnotherAxiom.GorillaTag";

    /**
     * Fully clears the headlock view offset. debug.oculus.* properties stay set until a
     * reboot, so a headlock left on locks the headset view (and the Quest menu) to the
     * head. Every exit path must send this reset.
     */
    private static final String HEADLOCK_RESET =
            "setprop debug.oculus.headlock.translation.x 0"
            + ";setprop debug.oculus.headlock.translation.y 0"
            + ";setprop debug.oculus.headlock.translation.z 0"
            + ";setprop debug.oculus.headlock.rotation.x 0"
            + ";setprop debug.oculus.headlock.rotation.y 0"
            + ";setprop debug.oculus.headlock.rotation.z 0"
            + ";setprop debug.oculus.headlock 0";
    private static final String SCALE_RESET =
            "setprop debug.oculus.ipd 0.0640"
            + ";setprop debug.oculus.vertOffsetMeters 0.0000"
            + ";setprop debug.oculus.horizOffsetMeters 0.0000";

    // values
    private static final float NEUTRAL_IPD = 0.064f;
    private static final float TICK = 0.013888889f;
    private static final float MAX_V = 40f;
    private static final float[] ARM_IPD = {NEUTRAL_IPD, 0.08f, 0.098f, 0.12f, 0.15f, 0.19f};
    private static final String[] ARM_LABELS = {"Off", "Slight", "Long", "Very Long", "Gibbon", "Insane"};
    private static final float[] HEIGHT_VALUES = {0.25f, 0.5f, 1f, 2f};
    private static final String[] HEIGHT_LABELS = {"0.25 m", "0.5 m", "1 m", "2 m"};
    private static final float[] SPEED_VALUES = {1.5f, 3.5f, 6f, 10f, 16f, 26f};
    private static final String[] SPEED_LABELS = {"Slow", "Medium", "Fast", "Extreme", "Max", "Ludicrous"};
    private static final float[] ACCEL_VALUES = {4f, 9f, 16f, 28f};
    private static final String[] ACCEL_LABELS = {"Gentle", "Normal", "Snappy", "Violent"};
    private static final float[] SMOOTH_VALUES = {1f, 0.55f, 0.3f, 0.16f};
    private static final String[] SMOOTH_LABELS = {"Instant", "Light", "Normal", "Heavy"};
    private static final float[] DASH_VALUES = {5f, 10f, 20f, 40f, 75f, 150f};
    private static final String[] DASH_LABELS = {"5 m", "10 m", "20 m", "40 m", "75 m", "150 m"};
    private static final float[] BLINK_VALUES = {3f, 6f, 12f, 25f, 50f};
    private static final String[] BLINK_LABELS = {"3 m", "6 m", "12 m", "25 m", "50 m"};
    private static final float[] THIRD_VALUES = {1f, 2f, 3f, 5f};
    private static final String[] THIRD_LABELS = {"1 m", "2 m", "3 m", "5 m"};
    private static final String[] RATE_LABELS = {"60", "72", "80", "90", "120"};
    private static final String[] RATE_VALUES = {"60", "72", "80", "90", "120"};
    private static final String[] WIDTH_LABELS = {"1024", "1440", "1832", "2064"};
    private static final String[] WIDTH_VALUES = {"1024", "1440", "1832", "2064"};
    private static final String[] HEIGHT_PX_LABELS = {"1024", "1440", "1920", "2096"};
    private static final String[] HEIGHT_PX_VALUES = {"1024", "1440", "1920", "2096"};
    private static final String[] FOVEA_LABELS = {"Off", "Low", "Med", "High"};
    private static final String[] FOVEA_VALUES = {"0", "1", "2", "3"};

    // ---------- model ----------

    public static final class Mod {
        public final int kind;
        public final String id;
        public final String name;
        public final String desc;
        public String prop;
        public String onVal;
        public String offVal;
        public String cmd;
        public String[] labels;
        public String[] values;
        public float[] nums;
        public int def;
        public int input;

        private Mod(int kind, String id, String name, String desc) {
            this.kind = kind;
            this.id = id;
            this.name = name;
            this.desc = desc;
        }

        public String valueLabel(int index) {
            if (labels == null) return "";
            return labels[clampI(index, labels.length)];
        }

        public int valueCount() {
            if (kind == CHOICE_PROP) return values == null ? 0 : values.length;
            if (kind == CHOICE_LOCAL) return nums == null ? 0 : nums.length;
            return 0;
        }
    }

    public static final class Section {
        public final String title;
        public final List<Mod> mods = new ArrayList<>();

        Section(String title) {
            this.title = title;
        }
    }

    public static final class Tab {
        public final String name;
        public final List<Section> sections = new ArrayList<>();

        Tab(String name) {
            this.name = name;
        }

        Section section(String title) {
            Section s = new Section(title);
            sections.add(s);
            return s;
        }
    }

    private static final List<Tab> TABS = new ArrayList<>();
    private static final List<Mod> ALL = new ArrayList<>();
    private static final Map<String, Mod> BY_ID = new HashMap<>();

    static {
        build();
    }

    private static Mod info(String id, String text) {
        return new Mod(INFO, id, "", text);
    }

    private static Mod toggle(String id, String name, String desc, String prop, String onVal, String offVal) {
        Mod m = new Mod(TOGGLE, id, name, desc);
        m.prop = prop;
        m.onVal = onVal;
        m.offVal = offVal;
        return m;
    }

    private static Mod toggleFlag(String id, String name, String desc, String prop) {
        return toggle(id, name, desc, prop, "1", "0");
    }

    private static Mod localToggle(String id, String name, String desc) {
        return new Mod(TOGGLE, id, name, desc);
    }

    private static Mod choiceProp(String id, String name, String desc, String prop, String[] labels, String[] values, int def) {
        Mod m = new Mod(CHOICE_PROP, id, name, desc);
        m.prop = prop;
        m.labels = labels;
        m.values = values;
        m.def = def;
        return m;
    }

    private static Mod choiceLocal(String id, String name, String desc, String[] labels, float[] nums, int def) {
        Mod m = new Mod(CHOICE_LOCAL, id, name, desc);
        m.labels = labels;
        m.nums = nums;
        m.def = def;
        return m;
    }

    private static Mod hold(String id, String name, String desc, int input) {
        Mod m = new Mod(HOLD, id, name, desc);
        m.input = input;
        return m;
    }

    private static Mod action(String id, String name, String desc, String cmd) {
        Mod m = new Mod(ACTION, id, name, desc);
        m.cmd = cmd;
        return m;
    }

    private static void build() {
        // ================= Movement =================
        Tab movement = new Tab("Movement");
        Section flight = movement.section("FLIGHT (arm, then hold the key)");
        flight.mods.add(hold(FLY, "Fly", "Hold RT to fly forward. Hold LT to climb.", IN_RT));
        flight.mods.add(hold(VELFLY, "Velocity Fly", "Hold RT to build speed. Hold LT to climb.", IN_RT));
        flight.mods.add(hold(HOVER, "Hover Fly", "Hold RT to float forward. Hold LT to rise.", IN_RT));
        flight.mods.add(hold(GLIDE, "Glide", "Hold RT. Momentum keeps carrying you.", IN_RT));
        flight.mods.add(hold(STICKFLY, "Joystick Fly", "Move with the R stick. L stick climbs.", IN_RSTICK));
        flight.mods.add(hold(STRAFE, "Stick Strafe", "Push the L stick sideways to slide.", IN_LSTICK));
        flight.mods.add(hold(AUTOFWD, "Auto Forward", "Hold RG for a constant forward drift.", IN_RG));
        flight.mods.add(hold(SLOWFALL, "Slow Fall", "Hold LG to sink gently.", IN_LG));
        flight.mods.add(hold(AIRBRAKE, "Air Brake", "Hold LG to kill all momentum.", IN_LG));
        flight.mods.add(hold(BUNNYHOP, "Bunny Hop", "Hold RT to auto hop forward.", IN_RT));
        flight.mods.add(hold(SWIM, "Swim Mode", "Hold RT for wavy strokes.", IN_RT));
        flight.mods.add(hold(ZIGZAG, "Zig Zag Run", "Hold RT to weave forward.", IN_RT));

        Section tuning = movement.section("TUNING");
        tuning.mods.add(choiceLocal(C_SPEED, "Speed", "Applies to every flight mod.", SPEED_LABELS, SPEED_VALUES, 1));
        tuning.mods.add(choiceLocal(C_ACCEL, "Acceleration", "How fast velocity builds.", ACCEL_LABELS, ACCEL_VALUES, 1));
        tuning.mods.add(choiceLocal(C_SMOOTH, "Smoothing", "Lower is snappier.", SMOOTH_LABELS, SMOOTH_VALUES, 2));

        Section burst = movement.section("ONE-SHOT");
        burst.mods.add(action(DASH, "Dash", "One long shove forward.", null));
        burst.mods.add(choiceLocal(C_DASH, "Dash distance", "How far a dash throws you.", DASH_LABELS, DASH_VALUES, 2));
        burst.mods.add(action(BLINK, "Blink TP", "Instant hop forward.", null));
        burst.mods.add(choiceLocal(C_BLINK, "Blink distance", "How far a blink goes.", BLINK_LABELS, BLINK_VALUES, 1));
        burst.mods.add(action(LAUNCH, "Rocket Launch", "Fires you straight up.", null));
        burst.mods.add(action(MOONJUMP, "Moon Jump", "Floaty jump forward.", null));
        TABS.add(movement);

        // ================= Player =================
        Tab player = new Tab("Player");
        Section scale = player.section("WORLD SCALE (instant, every app)");
        scale.mods.add(info("pl_how", "These change the Quest runtime properties debug.oculus.ipd, vertOffsetMeters and horizOffsetMeters. They apply to every VR app on the headset."));
        scale.mods.add(localToggle(LONGARMS, "Long Arms", "Shrinks the world so your hands reach further."));
        scale.mods.add(choiceLocal(C_ARM, "Arm reach", "How much longer your arms get.", ARM_LABELS, ARM_IPD, 2));
        scale.mods.add(localToggle(TINYMONKE, "Tiny Monke", "Huge arms, tiny body."));
        scale.mods.add(localToggle(GIANTMONKE, "Giant Monke", "Big body, short reach."));
        scale.mods.add(localToggle(TALL, "Taller", "Raises how high you stand."));
        scale.mods.add(localToggle(SHORT, "Shorter", "Lowers how high you stand."));
        scale.mods.add(choiceLocal(C_HEIGHT, "Height amount", "Metres up or down.", HEIGHT_LABELS, HEIGHT_VALUES, 1));
        scale.mods.add(localToggle(SIDESHIFT, "Side Shift", "Offsets your body sideways."));
        TABS.add(player);

        // ================= Camera =================
        Tab camera = new Tab("Camera");
        Section cam = camera.section("CAMERA (arm, then hold the key)");
        cam.mods.add(info("cm_how", "Headlock moves the view away from your real head position while you hold the key. It works in every VR app."));
        cam.mods.add(hold(THIRD, "Third Person", "Hold RG to pull the camera behind you.", IN_RG));
        cam.mods.add(hold(SHOULDER, "Over Shoulder", "Hold RG for an offset third person view.", IN_RG));
        cam.mods.add(hold(TOPDOWN, "Top Down", "Hold LG to look down on the map.", IN_LG));
        cam.mods.add(hold(LOWANGLE, "Low Angle", "Hold LG for a floor level view.", IN_LG));
        cam.mods.add(choiceLocal(C_THIRD, "Camera distance", "How far back.", THIRD_LABELS, THIRD_VALUES, 1));
        TABS.add(camera);

        // ================= Settings =================
        Tab settings = new Tab("Settings");
        Section perf = settings.section("PERFORMANCE (instant)");
        perf.mods.add(choiceProp(ST_REFRESH, "Refresh rate", "Display refresh rate in Hz.", "debug.oculus.refreshRate", RATE_LABELS, RATE_VALUES, 3));
        perf.mods.add(choiceProp(ST_TEXW, "Render width", "Per eye texture width.", "debug.oculus.textureWidth", WIDTH_LABELS, WIDTH_VALUES, 2));
        perf.mods.add(choiceProp(ST_TEXH, "Render height", "Per eye texture height.", "debug.oculus.textureHeight", HEIGHT_PX_LABELS, HEIGHT_PX_VALUES, 2));
        perf.mods.add(choiceProp(ST_FOVEA, "Foveation", "Blurs edges to save GPU.", "debug.oculus.foveation.level", FOVEA_LABELS, FOVEA_VALUES, 0));
        perf.mods.add(toggleFlag(ST_LATE, "Late Latch Pose", "Lowest input lag.", "debug.oculus.twPoseLateLatch"));
        perf.mods.add(toggleFlag(ST_GPU5, "Allow GPU Level 5", "Unlocks the top GPU step.", "debug.oculus.allowGPU5"));

        Section game = settings.section("GAME");
        game.mods.add(info("st_gt_note", "Mods act on the headset VR runtime, so they apply in Gilla, Gorilla Tag and any other VR app. The buttons below start or stop Gorilla Tag by package name."));
        game.mods.add(action(LAUNCH_GT, "Launch Gorilla Tag", "Starts com.AnotherAxiom.GorillaTag.", "monkey -p " + GT_PACKAGE + " -c android.intent.category.LAUNCHER 1"));
        game.mods.add(action(STOP_GT, "Force Stop Gorilla Tag", "Closes com.AnotherAxiom.GorillaTag.", "am force-stop " + GT_PACKAGE));

        Section reset = settings.section("RESET");
        reset.mods.add(action(RESET_POS, "Reset Position", "Clears the movement offset.", null));
        reset.mods.add(action(RESET_ALL, "Reset Everything", "Turns every mod off and restores all properties.", null));
        reset.mods.add(action(RECONNECT, "Reconnect Shell", "Re-opens the local ADB shell.", null));
        TABS.add(settings);

        for (Tab tab : TABS) {
            for (Section section : tab.sections) {
                for (Mod mod : section.mods) {
                    if (!BY_ID.containsKey(mod.id)) {
                        BY_ID.put(mod.id, mod);
                        ALL.add(mod);
                    }
                }
            }
        }
    }

    public static List<Tab> tabs() {
        return TABS;
    }

    // ---------- singleton state ----------

    private static final ModEngine INSTANCE = new ModEngine();

    public static ModEngine get() {
        return INSTANCE;
    }

    private Context app;
    private SharedPreferences prefs;
    private final Map<String, Boolean> on = new ConcurrentHashMap<>();
    private final Map<String, Integer> choice = new ConcurrentHashMap<>();
    private final StickInput.Listener inputListener = this::onInputChanged;

    private volatile boolean loopRunning;
    private volatile boolean headlockOn;
    private volatile boolean watchdogRunning;
    private volatile float posX;
    private volatile float posY;
    private volatile float posZ;
    private volatile float tgtX;
    private volatile float tgtY;
    private volatile float tgtZ;
    private volatile float velX;
    private volatile float velY;
    private volatile float velZ;
    private float phase;
    private float swimPhase;
    private volatile float curIpd = NEUTRAL_IPD;
    private volatile float curVert;
    private volatile float curHoriz;
    private volatile String lastScaleCmd = "";
    private volatile String lastMoveCmd = "";

    private ModEngine() {}

    public synchronized void start(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        loadPrefs();
        FastShell.get().setOnLost(this::onShellLost);
        StickInput.get().addListener(inputListener);
        if (AdbBridge.get().isConnected()) {
            FastShell.get().start(app);
            StickInput.get().start();
        }
        reapplyAll();
        startWatchdog();
    }

    public synchronized void shutdown() {
        watchdogRunning = false;
        StickInput.get().removeListener(inputListener);
        StickInput.get().stop();
        forceRelease();
        curIpd = NEUTRAL_IPD;
        curVert = 0f;
        curHoriz = 0f;
        lastScaleCmd = "";
        sendScaleRaw(NEUTRAL_IPD, 0f, 0f, true);
        FastShell.get().setOnLost(null);
        // FastShell.stop() drops queued commands, so clear the headset props on a fresh stream too.
        sendCleanupDirect();
        FastShell.get().stop();
    }

    private void onShellLost() {
        headlockOn = false;
        lastMoveCmd = "";
        posX = posY = posZ = 0f;
        tgtX = tgtY = tgtZ = 0f;
        velX = velY = velZ = 0f;
        // The shell can drop while headlock is on. Clear it directly, or the view stays locked until a reboot.
        sendCleanupDirect();
    }

    /** Clear headlock and world scale on a separate shell stream (FastShell may be down or stopping). */
    private void sendCleanupDirect() {
        if (AdbBridge.get().isConnected()) {
            AdbBridge.get().shell(HEADLOCK_RESET + ";" + SCALE_RESET, (ok, message) -> { });
        }
    }

    /** Clear a headlock left on the headset by an earlier run (app crash or lost shell). */
    public void clearStuckHeadlock() {
        sendCleanupDirect();
    }

    // ---------- persistence ----------

    private void loadPrefs() {
        for (Mod m : ALL) {
            if (m.kind == TOGGLE || m.kind == HOLD) {
                on.put(m.id, prefs.getBoolean("on:" + m.id, false));
            } else if (m.kind == CHOICE_PROP || m.kind == CHOICE_LOCAL) {
                choice.put(m.id, prefs.getInt("ch:" + m.id, m.def));
            }
        }
    }

    private void saveOn(String id, boolean value) {
        if (prefs != null) prefs.edit().putBoolean("on:" + id, value).apply();
    }

    private void saveChoice(String id, int value) {
        if (prefs != null) prefs.edit().putInt("ch:" + id, value).apply();
    }

    public boolean isOn(String id) {
        return Boolean.TRUE.equals(on.get(id));
    }

    public int choiceOfInt(String id, int fallback) {
        Integer c = choice.get(id);
        return c == null ? fallback : c;
    }

    public boolean armed(String id) {
        return isOn(id);
    }

    private float numChoice(String id, float[] values, int fallback) {
        return values[clampI(choiceOfInt(id, fallback), values.length)];
    }

    // ---------- user actions from the menu ----------

    public void setOn(Mod mod, boolean value) {
        on.put(mod.id, value);
        saveOn(mod.id, value);
        if (mod.kind == TOGGLE) {
            if (isScaleMod(mod.id)) {
                applyWorldScale();
            } else if (mod.prop != null) {
                FastShell.get().send("setprop " + mod.prop + " " + (value ? mod.onVal : mod.offVal));
            }
        } else if (mod.kind == HOLD) {
            if (value) {
                StickInput.get().start();
            } else {
                releaseIfIdle();
            }
        }
    }

    public void setChoice(Mod mod, int index) {
        int count = mod.valueCount();
        if (count <= 0) return;
        index = clampI(index, count);
        choice.put(mod.id, index);
        saveChoice(mod.id, index);
        if (mod.kind == CHOICE_PROP && mod.prop != null) {
            FastShell.get().send("setprop " + mod.prop + " " + mod.values[index]);
        } else if (mod.kind == CHOICE_LOCAL) {
            applyWorldScale();
        }
    }

    public void action(Mod mod) {
        String id = mod.id;
        if (DASH.equals(id)) {
            burst(0f, 0f, -numChoice(C_DASH, DASH_VALUES, 2));
        } else if (BLINK.equals(id)) {
            burst(0f, 0f, -numChoice(C_BLINK, BLINK_VALUES, 1));
        } else if (LAUNCH.equals(id)) {
            burst(0f, 0.8f * numChoice(C_SPEED, SPEED_VALUES, 1), 0f);
        } else if (MOONJUMP.equals(id)) {
            velY = 9f;
            velZ = -2.5f;
            engage();
            startLoop();
        } else if (RESET_POS.equals(id)) {
            resetPosition();
        } else if (RESET_ALL.equals(id)) {
            resetAll();
        } else if (RECONNECT.equals(id)) {
            reconnect();
        } else if (mod.cmd != null) {
            FastShell.get().send(mod.cmd);
        }
    }

    private void burst(float x, float y, float z) {
        tgtX += x;
        tgtY += y;
        tgtZ += z;
        engage();
        startLoop();
    }

    private void reconnect() {
        FastShell.get().stop();
        StickInput.get().restart();
        if (AdbBridge.get().isConnected()) {
            FastShell.get().start(app);
            reapplyAll();
        }
    }

    private void resetPosition() {
        tgtX = tgtY = tgtZ = 0f;
        velX = velY = velZ = 0f;
        forceRelease();
    }

    public void resetAll() {
        for (Mod m : ALL) {
            if (m.kind == TOGGLE || m.kind == HOLD) {
                on.put(m.id, false);
                saveOn(m.id, false);
            } else if (m.kind == CHOICE_PROP || m.kind == CHOICE_LOCAL) {
                choice.put(m.id, m.def);
                saveChoice(m.id, m.def);
            }
        }
        if (FastShell.get().isRunning()) {
            for (Mod m : ALL) {
                if (m.kind == TOGGLE && m.prop != null) {
                    FastShell.get().send("setprop " + m.prop + " " + m.offVal);
                } else if (m.kind == CHOICE_PROP && m.prop != null) {
                    FastShell.get().send("setprop " + m.prop + " " + m.values[clampI(m.def, m.values.length)]);
                }
            }
        }
        curIpd = NEUTRAL_IPD;
        curVert = 0f;
        curHoriz = 0f;
        lastScaleCmd = "";
        sendScaleRaw(NEUTRAL_IPD, 0f, 0f, true);
        forceRelease();
    }

    // ---------- properties ----------

    private boolean isScaleMod(String id) {
        return LONGARMS.equals(id) || TINYMONKE.equals(id) || GIANTMONKE.equals(id)
                || TALL.equals(id) || SHORT.equals(id) || SIDESHIFT.equals(id);
    }

    /** True when the mod is on and, for HOLD mods, its input is held right now. */
    private boolean firing(String id) {
        Mod m = BY_ID.get(id);
        if (m == null) return false;
        if (m.kind == HOLD) {
            return isOn(id) && StickInput.get().inputActive(m.input);
        }
        return isOn(id);
    }

    private void applyWorldScale() {
        float ipd = NEUTRAL_IPD;
        if (firing(LONGARMS)) ipd = ARM_IPD[clampI(choiceOfInt(C_ARM, 2), ARM_IPD.length)];
        if (firing(TINYMONKE)) ipd = 0.03f;
        if (firing(GIANTMONKE)) ipd = 0.13f;

        int hi = clampI(choiceOfInt(C_HEIGHT, 1), HEIGHT_VALUES.length);
        float vert = 0f;
        if (firing(TALL)) vert += HEIGHT_VALUES[hi];
        if (firing(SHORT)) vert -= HEIGHT_VALUES[hi];
        if (firing(LONGARMS)) vert += (ipd - NEUTRAL_IPD) * 4.0f;
        float horiz = firing(SIDESHIFT) ? 0.5f : 0f;

        curIpd = ipd;
        curVert = vert;
        curHoriz = horiz;
        sendScaleRaw(ipd, vert, horiz, false);
    }

    private void sendScaleRaw(float ipd, float vert, float horiz, boolean force) {
        if (!FastShell.get().isRunning()) return;
        String cmd = "setprop debug.oculus.ipd " + fmt(ipd)
                + ";setprop debug.oculus.vertOffsetMeters " + fmt(vert)
                + ";setprop debug.oculus.horizOffsetMeters " + fmt(horiz);
        if (force || !cmd.equals(lastScaleCmd)) {
            FastShell.get().send(cmd);
            lastScaleCmd = cmd;
        }
    }

    public String scaleStatus() {
        return String.format(Locale.US, "ipd %.3f  world %.0f%%", curIpd, (NEUTRAL_IPD / curIpd) * 100f);
    }

    public String positionStatus() {
        return String.format(Locale.US, "x %.2f  y %.2f  z %.2f", posX, posY, posZ);
    }

    /** Push the saved mod state to the headset again (after a reconnect). */
    public void reapplyAll() {
        if (!FastShell.get().isRunning()) return;
        // Clear any headlock left over from an earlier run before re-applying the saved mods.
        FastShell.get().send(HEADLOCK_RESET);
        for (Mod m : ALL) {
            if (m.kind == TOGGLE && m.prop != null) {
                FastShell.get().send("setprop " + m.prop + " " + (isOn(m.id) ? m.onVal : m.offVal));
            } else if (m.kind == CHOICE_PROP && m.prop != null) {
                int i = clampI(choiceOfInt(m.id, m.def), m.values.length);
                FastShell.get().send("setprop " + m.prop + " " + m.values[i]);
            }
        }
        lastScaleCmd = "";
        applyWorldScale();
    }

    // ---------- frame loop ----------

    private void onInputChanged() {
        if (watchdogRunning && !loopRunning && needsFrame()) startLoop();
    }

    private boolean needsFrame() {
        for (Mod m : ALL) {
            if (m.kind == HOLD && firing(m.id)) return true;
        }
        if (Math.abs(tgtX - posX) > 5e-4f || Math.abs(tgtY - posY) > 5e-4f || Math.abs(tgtZ - posZ) > 5e-4f) {
            return true;
        }
        return Math.abs(velX) + Math.abs(velY) + Math.abs(velZ) > 0.02f;
    }

    private void engage() {
        if (!headlockOn && FastShell.get().isRunning()) {
            headlockOn = true;
            FastShell.get().send("setprop debug.oculus.headlock 1");
        }
    }

    private synchronized void releaseIfIdle() {
        if (needsFrame()) return;
        forceRelease();
    }

    public synchronized void forceRelease() {
        if (FastShell.get().isRunning()) {
            FastShell.get().send(HEADLOCK_RESET);
        }
        headlockOn = false;
        lastMoveCmd = "";
        posX = posY = posZ = 0f;
        tgtX = tgtY = tgtZ = 0f;
        velX = velY = velZ = 0f;
    }

    private void startLoop() {
        if (loopRunning || !FastShell.get().isRunning()) return;
        loopRunning = true;
        Thread thread = new Thread(() -> {
            try {
                while (watchdogRunning && needsFrame()) {
                    step();
                    Thread.sleep(14L);
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable e) {
                Log.e(TAG, "mod loop", e);
            } finally {
                loopRunning = false;
                releaseIfIdle();
            }
        }, "reborn-mod-loop");
        thread.setDaemon(true);
        thread.start();
    }

    private void step() {
        float speed = numChoice(C_SPEED, SPEED_VALUES, 1);
        float accel = numChoice(C_ACCEL, ACCEL_VALUES, 1);
        float smooth = numChoice(C_SMOOTH, SMOOTH_VALUES, 2);
        StickInput in = StickInput.get();
        float rx = in.getRx();
        float ry = in.getRy();
        float lx = in.getLx();
        float ly = in.getLy();
        boolean lt = in.inputActive(IN_LT);

        phase += TICK;

        if (firing(FLY)) {
            tgtZ -= 1.7f * speed * TICK;
            if (lt) tgtY += speed * TICK;
        }
        if (firing(HOVER)) {
            tgtZ -= speed * TICK;
            if (lt) tgtY += speed * TICK;
        }
        if (firing(VELFLY)) {
            velZ -= accel * TICK;
            if (lt) velY += accel * TICK;
            capVelocity();
            tgtX += velX * TICK;
            tgtY += velY * TICK;
            tgtZ += velZ * TICK;
        }
        if (firing(GLIDE)) {
            velZ -= accel * 0.7f * TICK;
            velX *= 0.993f;
            velY *= 0.989f;
            velZ *= 0.993f;
            capVelocity();
            tgtX += velX * TICK;
            tgtY += velY * TICK;
            tgtZ += velZ * TICK;
        }
        if (firing(STICKFLY)) {
            tgtX += rx * speed * TICK;
            tgtZ += ry * speed * TICK;
            tgtY -= ly * speed * TICK;
        }
        if (firing(STRAFE)) {
            tgtX += lx * speed * TICK;
        }
        if (firing(AUTOFWD)) {
            tgtZ -= 0.55f * speed * TICK;
        }
        if (firing(SLOWFALL)) {
            tgtY -= 0.18f * speed * TICK;
        }
        if (firing(AIRBRAKE)) {
            velX *= 0.8f;
            velY *= 0.8f;
            velZ *= 0.8f;
        }
        if (firing(BUNNYHOP)) {
            if (tgtY < 0.05f) velY = 6f;
            velY -= 0.055555556f;
            tgtY += velY * TICK;
            if (tgtY < 0f) tgtY = 0f;
            tgtZ -= 1.2f * speed * TICK;
        }
        if (firing(SWIM)) {
            swimPhase += 0.044444446f;
            tgtZ -= Math.abs((float) Math.sin(swimPhase)) * speed * 0.6f * TICK;
            tgtY += (float) Math.sin(swimPhase * 2f) * speed * 0.12f * TICK;
        }
        if (firing(ZIGZAG)) {
            tgtX += (float) Math.sin(phase * 5.5f) * speed * 0.9f * TICK;
            tgtZ -= speed * TICK;
        }

        posX += (tgtX - posX) * smooth;
        posY += (tgtY - posY) * smooth;
        posZ += (tgtZ - posZ) * smooth;
        if (Math.abs(tgtX - posX) < 5e-4f) posX = tgtX;
        if (Math.abs(tgtY - posY) < 5e-4f) posY = tgtY;
        if (Math.abs(tgtZ - posZ) < 5e-4f) posZ = tgtZ;

        float dist = numChoice(C_THIRD, THIRD_VALUES, 1);
        float camY = 0f;
        float camZ = 0f;
        if (firing(THIRD)) camZ += dist;
        if (firing(SHOULDER)) {
            camZ += dist * 0.8f;
            camY += 0.35f;
        }
        if (firing(TOPDOWN)) camY += dist * 1.6f;
        if (firing(LOWANGLE)) camY -= 0.7f;

        engage();
        String cmd = "setprop debug.oculus.headlock.translation.x " + fmt(posX)
                + ";setprop debug.oculus.headlock.translation.y " + fmt(posY + camY)
                + ";setprop debug.oculus.headlock.translation.z " + fmt(posZ + camZ);
        if (!cmd.equals(lastMoveCmd)) {
            FastShell.get().sendFast(cmd);
            lastMoveCmd = cmd;
        }
        velX = velX * 0.85f + ((tgtX - posX) / TICK) * 0.15f;
        velZ = velZ * 0.85f + ((tgtZ - posZ) / TICK) * 0.15f;
    }

    private void capVelocity() {
        velX = cap(velX);
        velY = cap(velY);
        velZ = cap(velZ);
    }

    private static float cap(float f) {
        if (f > MAX_V) return MAX_V;
        if (f < -MAX_V) return -MAX_V;
        return f;
    }

    private void startWatchdog() {
        if (watchdogRunning) return;
        watchdogRunning = true;
        Thread thread = new Thread(() -> {
            while (watchdogRunning) {
                try {
                    Thread.sleep(350L);
                    if (!watchdogRunning) return;
                    if (AdbBridge.get().isConnected()) {
                        if (!FastShell.get().isRunning()) {
                            FastShell.get().start(app);
                            reapplyAll();
                        }
                        if (!StickInput.get().isStarted()) {
                            StickInput.get().start();
                        }
                    }
                    if (headlockOn && !loopRunning && !needsFrame()) {
                        forceRelease();
                    }
                    if (needsFrame() && !loopRunning && FastShell.get().isRunning()) {
                        startLoop();
                    }
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable e) {
                    Log.e(TAG, "watchdog", e);
                }
            }
        }, "reborn-watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    private static int clampI(int i, int length) {
        if (length <= 0) return 0;
        if (i < 0) return 0;
        return i >= length ? length - 1 : i;
    }

    private static String fmt(float f) {
        if (Float.isNaN(f) || Float.isInfinite(f)) f = 0f;
        if (f > 1000000f) f = 1000000f;
        if (f < -1000000f) f = -1000000f;
        return String.format(Locale.US, "%.4f", f);
    }
}
