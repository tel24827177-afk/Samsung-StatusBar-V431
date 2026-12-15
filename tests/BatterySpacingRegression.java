package com.samsung.colorstatusbar;

public final class BatterySpacingRegression {
    public static void main(String[] args) {
        int checks = 0;
        for (int style = 0; style < 50; style++) {
            for (int x = 0; x <= 200; x++) {
                int previous = BatterySpacing.marginDp(style, 0, x);
                if (previous < 0) throw new AssertionError("negative margin");
                for (int gap = 1; gap <= 30; gap++) {
                    int next = BatterySpacing.marginDp(style, gap, x);
                    if (next - previous != 1)
                        throw new AssertionError("style="+(style+1)+" x="+x+" gap="+gap);
                    previous = next;
                    checks++;
                }
            }
        }
        if (BatterySpacing.marginDp(6, 4, 100) != 10 ||
            BatterySpacing.marginDp(37, 4, 100) != 4 ||
            BatterySpacing.marginDp(49, 4, 100) != 6)
            throw new AssertionError("optical correction changed");
        System.out.println("PASS: all 50 styles, "+checks+" slider increments");
    }
}
