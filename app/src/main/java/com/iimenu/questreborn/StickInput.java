package com.iimenu.questreborn;

import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reads Quest controller input from "getevent -lt" through the ADB shell.
 * Button names follow the Linux evdev codes used by the Quest Touch controllers.
 */
public final class StickInput {
    public interface Listener {
        void onInputChanged();
    }

    private static final StickInput INSTANCE = new StickInput();
    private static final float DEADZONE = 0.16f;
    private static final float TRIG_ON = 0.55f;
    private static final float TRIG_OFF = 0.35f;

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private volatile boolean started;
    private volatile String nodeRight;
    private volatile String nodeLeft;
    private volatile float lx;
    private volatile float ly;
    private volatile float rx;
    private volatile float ry;
    private volatile boolean rTrig;
    private volatile boolean lTrig;
    private volatile boolean rGrip;
    private volatile boolean lGrip;
    private volatile boolean aBtn;
    private volatile boolean bBtn;
    private volatile boolean xBtn;
    private volatile boolean yBtn;

    private boolean rTrigAnalog;
    private boolean lTrigAnalog;
    private long axMax = 255;
    private boolean rangeLearned;

    private StickInput() {}

    public static StickInput get() {
        return INSTANCE;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public boolean isStarted() {
        return started;
    }

    public synchronized void start() {
        if (started || !AdbBridge.get().isConnected()) return;
        started = true;
        AdbBridge.get().setOnLineStreamClosed(() -> {
            started = false;
            resetState();
            changed();
        });
        AdbBridge.get().startLineStream("getevent -lt", this::parse);
    }

    public synchronized void restart() {
        started = false;
        nodeLeft = null;
        nodeRight = null;
        AdbBridge.get().stopLineStream();
        resetState();
        start();
    }

    public void stop() {
        started = false;
        AdbBridge.get().stopLineStream();
        resetState();
    }

    private void resetState() {
        lx = ly = rx = ry = 0f;
        rTrig = lTrig = rGrip = lGrip = false;
        aBtn = bBtn = xBtn = yBtn = false;
        rTrigAnalog = false;
        lTrigAnalog = false;
        rangeLearned = false;
        axMax = 255;
    }

    public boolean inputActive(int input) {
        switch (input) {
            case ModEngine.IN_RT:
                return rTrig;
            case ModEngine.IN_LT:
                return lTrig;
            case ModEngine.IN_RG:
                return rGrip;
            case ModEngine.IN_LG:
                return lGrip;
            case ModEngine.IN_A:
                return aBtn;
            case ModEngine.IN_B:
                return bBtn;
            case ModEngine.IN_X:
                return xBtn;
            case ModEngine.IN_Y:
                return yBtn;
            case ModEngine.IN_RSTICK:
                return Math.abs(rx) + Math.abs(ry) > 0f;
            case ModEngine.IN_LSTICK:
                return Math.abs(lx) + Math.abs(ly) > 0f;
            case ModEngine.IN_BOTH_TRIG:
                return rTrig && lTrig;
            default:
                return false;
        }
    }

    public static String inputLabel(int input) {
        switch (input) {
            case ModEngine.IN_RT:
                return "RT";
            case ModEngine.IN_LT:
                return "LT";
            case ModEngine.IN_RG:
                return "RG";
            case ModEngine.IN_LG:
                return "LG";
            case ModEngine.IN_A:
                return "A";
            case ModEngine.IN_B:
                return "B";
            case ModEngine.IN_X:
                return "X";
            case ModEngine.IN_Y:
                return "Y";
            case ModEngine.IN_RSTICK:
                return "R stick";
            case ModEngine.IN_LSTICK:
                return "L stick";
            case ModEngine.IN_BOTH_TRIG:
                return "RT+LT";
            default:
                return "";
        }
    }

    public float getLx() {
        return lx;
    }

    public float getLy() {
        return ly;
    }

    public float getRx() {
        return rx;
    }

    public float getRy() {
        return ry;
    }

    // ---------- getevent parsing ----------

    private void parse(String line) {
        String node = null;
        int at = line.indexOf("/dev/input/");
        if (at >= 0) {
            int colon = line.indexOf(':', at);
            if (colon > at) node = line.substring(at, colon);
        }
        String[] tok = line.trim().split("\\s+");
        String type = null;
        String code = null;
        String value = null;
        for (int i = 0; i < tok.length; i++) {
            if (tok[i].startsWith("EV_")) {
                type = tok[i];
                if (i + 1 < tok.length) code = tok[i + 1];
                if (i + 2 < tok.length) value = tok[i + 2];
                break;
            }
        }
        if (type == null || code == null) return;

        if ("EV_KEY".equals(type)) {
            boolean down = "DOWN".equals(value);
            if (!down && !"UP".equals(value)) return;
            learnNode(node, code);
            String key = mapKey(code, node);
            if (key == null) return;
            setButton(key, down);
        } else if ("EV_ABS".equals(type) && value != null) {
            try {
                long raw = Long.parseLong(value.trim(), 16);
                if (!rangeLearned) {
                    axMax = raw > 4096 ? 65535 : (raw > 255 ? 4095 : 255);
                    rangeLearned = true;
                }
                if (raw > axMax) axMax = raw;
                if ("ABS_RZ".equals(code) || "ABS_GAS".equals(code)) {
                    float f = (float) raw / axMax;
                    boolean z = rTrigAnalog ? f > TRIG_OFF : f > TRIG_ON;
                    if (z != rTrigAnalog) {
                        rTrigAnalog = z;
                        rTrig = z;
                        changed();
                    }
                    return;
                }
                if ("ABS_Z".equals(code) || "ABS_BRAKE".equals(code)) {
                    float f = (float) raw / axMax;
                    boolean z = lTrigAnalog ? f > TRIG_OFF : f > TRIG_ON;
                    if (z != lTrigAnalog) {
                        lTrigAnalog = z;
                        lTrig = z;
                        changed();
                    }
                    return;
                }
                float norm = norm(raw);
                boolean right = node != null && node.equals(nodeRight);
                switch (code) {
                    case "ABS_X":
                        if (right) rx = norm; else lx = norm;
                        break;
                    case "ABS_Y":
                        if (right) ry = norm; else ly = norm;
                        break;
                    case "ABS_RX":
                        rx = norm;
                        break;
                    case "ABS_RY":
                        ry = norm;
                        break;
                    case "ABS_HAT0X":
                        lx = norm;
                        break;
                    case "ABS_HAT0Y":
                        ly = norm;
                        break;
                    default:
                        return;
                }
                changed();
            } catch (Exception ignored) {
            }
        }
    }

    private void setButton(String key, boolean down) {
        boolean c = false;
        switch (key) {
            case "right_trigger":
                if (rTrig != down) { rTrig = down; c = true; }
                break;
            case "left_trigger":
                if (lTrig != down) { lTrig = down; c = true; }
                break;
            case "right_grip":
                if (rGrip != down) { rGrip = down; c = true; }
                break;
            case "left_grip":
                if (lGrip != down) { lGrip = down; c = true; }
                break;
            case "a_button":
                if (aBtn != down) { aBtn = down; c = true; }
                break;
            case "b_button":
                if (bBtn != down) { bBtn = down; c = true; }
                break;
            case "x_button":
                if (xBtn != down) { xBtn = down; c = true; }
                break;
            case "y_button":
                if (yBtn != down) { yBtn = down; c = true; }
                break;
            default:
                return;
        }
        if (c) changed();
    }

    private void learnNode(String node, String code) {
        if (node == null) return;
        if (nodeRight == null && ("BTN_SOUTH".equals(code) || "BTN_EAST".equals(code)
                || "BTN_A".equals(code) || "BTN_B".equals(code))) {
            nodeRight = node;
        }
        if (nodeLeft == null && ("BTN_NORTH".equals(code) || "BTN_WEST".equals(code)
                || "BTN_X".equals(code) || "BTN_Y".equals(code))) {
            nodeLeft = node;
        }
    }

    private String mapKey(String code, String node) {
        switch (code) {
            case "BTN_TR2":
                return "right_grip";
            case "BTN_TL2":
                return "left_grip";
            case "BTN_SOUTH":
            case "BTN_A":
            case "KEY_A":
                return "a_button";
            case "BTN_EAST":
            case "BTN_B":
            case "KEY_B":
                return "b_button";
            case "BTN_NORTH":
            case "BTN_X":
            case "KEY_X":
                return "x_button";
            case "BTN_WEST":
            case "BTN_Y":
            case "KEY_Y":
                return "y_button";
            case "BTN_THUMBL":
                return "x_button";
            case "BTN_THUMBR":
                return "a_button";
            case "BTN_TR":
                return (node != null && node.equals(nodeLeft)) ? "left_trigger" : "right_trigger";
            case "BTN_TL":
                return (node != null && node.equals(nodeRight)) ? "right_trigger" : "left_trigger";
            case "BTN_TRIGGER_HAPPY1":
                return "right_trigger";
            case "BTN_TRIGGER_HAPPY2":
                return "left_trigger";
            default:
                return null;
        }
    }

    private float norm(long raw) {
        float half = axMax / 2.0f;
        if (half <= 0f) return 0f;
        float v = Math.max(-1f, Math.min(1f, (raw - half) / half));
        return Math.abs(v) < DEADZONE ? 0f : v;
    }

    private void changed() {
        for (Listener listener : listeners) {
            try {
                listener.onInputChanged();
            } catch (Exception ignored) {
            }
        }
    }

    public String describeForLog() {
        return String.format(Locale.US, "L=%.2f,%.2f R=%.2f,%.2f RT=%s LT=%s RG=%s LG=%s",
                lx, ly, rx, ry, rTrig, lTrig, rGrip, lGrip);
    }
}
