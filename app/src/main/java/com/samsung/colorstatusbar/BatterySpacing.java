package com.samsung.colorstatusbar;

/** Common signal-to-battery margin, in dp, for every battery artwork. */
final class BatterySpacing {
    private BatterySpacing() {}

    // Preserve the small optical corrections from the existing compact artwork.
    static int opticalPaddingDp(int style) {
        switch (style) {
            case 6: return 6;
            case 16: case 20: case 21: case 22: case 23:
            case 30: case 31: case 32: case 39: case 48: case 49:
                return 2;
            default: return 0;
        }
    }

    static int marginDp(int style, int spacingDp, int horizontalPosition) {
        int gap = Math.max(0, Math.min(30, spacingDp));
        int offset = Math.max(0, Math.min(200, horizontalPosition)) - 100;
        // Clamp only the optical/position correction, never the user's gap.
        // Every style responds to every gap step, even with a negative offset.
        return gap + Math.max(0, opticalPaddingDp(style) + offset);
    }
}
