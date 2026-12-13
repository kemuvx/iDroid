// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.util.DisplayMetrics;
import android.view.Display;

/** Phone display geometry shared by the guest framebuffer and the GPU host. */
final class PanelConfig {
    static final String DEFAULT = "default", NATIVE = "native", CUSTOM = "custom";
    private static final String PREFS = "ui", MODE = "res_mode", WIDTH = "res_custom_w", HEIGHT = "res_custom_h";

    final int width, height, ppi;

    private PanelConfig(int width, int height, int ppi) {
        this.width = width;
        this.height = height;
        this.ppi = ppi;
    }

    String size() { return width + "x" + height; }
    String spec() { return size() + "@" + ppi; }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String mode(Context c) { return prefs(c).getString(MODE, DEFAULT); }

    static PanelConfig selected(Context c) {
        if (Device.current(c) != Device.PHONE) return null;
        switch (mode(c)) {
            case NATIVE: return nativePanel(c);
            case CUSTOM: return customPanel(c, prefs(c).getInt(WIDTH, 0), prefs(c).getInt(HEIGHT, 0));
            default: return null;
        }
    }

    static void select(Context c, String mode, PanelConfig panel) {
        SharedPreferences.Editor change = prefs(c).edit().putString(MODE, mode);
        if (CUSTOM.equals(mode)) change.putInt(WIDTH, panel.width).putInt(HEIGHT, panel.height);
        change.apply();
    }

    @SuppressWarnings("deprecation")
    static PanelConfig nativePanel(Context c) {
        DisplayManager manager = c.getSystemService(DisplayManager.class);
        Display display = manager == null ? null : manager.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return null;
        Display.Mode mode = display.getMode();
        int w = Math.min(mode.getPhysicalWidth(), mode.getPhysicalHeight());
        int h = Math.max(mode.getPhysicalWidth(), mode.getPhysicalHeight());
        DisplayMetrics m = new DisplayMetrics();
        display.getRealMetrics(m);
        int ppi = Math.round((m.xdpi + m.ydpi) * 0.5f);
        if (ppi < 120 || ppi > 1000) ppi = 460;
        return checked(w, h, ppi);
    }

    static PanelConfig customPanel(Context c, int width, int height) {
        if (width > height) return null;
        PanelConfig nativePanel = nativePanel(c);
        int ppi = 460;
        if (nativePanel != null) {
            float scale = Math.max((float) width / nativePanel.width, (float) height / nativePanel.height);
            ppi = Math.round(nativePanel.ppi * scale);
        }
        return checked(width, height, Math.max(120, Math.min(1000, ppi)));
    }

    static PanelConfig parse(String spec) {
        String[] parts = spec.split("[x@]", -1);
        if (!spec.matches("[0-9]+x[0-9]+(@[0-9]+)?")) return null;
        try {
            return checked(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    parts.length == 3 ? Integer.parseInt(parts[2]) : 460);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static PanelConfig checked(int width, int height, int ppi) {
        if (width < 320 || width > 4096 || height < 320 || height > 4096 || ((width | height) & 1) != 0
                || ppi < 120 || ppi > 1000) return null;
        // The CPU path holds an RGBA byte array and a bitmap. Leave half the heap for the
        // app and a resolution change, and always allow the existing iPhone pixel count.
        long pixels = Math.max(1170L * 2532, Runtime.getRuntime().maxMemory() / 16);
        return (long) width * height <= pixels ? new PanelConfig(width, height, ppi) : null;
    }
}
