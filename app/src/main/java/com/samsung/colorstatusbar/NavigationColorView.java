package com.samsung.colorstatusbar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Visual-only, transparent decoration. Native navigation handles all input. */
final class NavigationColorView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path back = new Path();
    private final int[] colors = new int[3];
    private float size, spread, vertical;
    private boolean reverse;

    NavigationColorView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void configure(int sizeDp, int spreadPercent, int verticalDp, boolean reversed) {
        float density = getResources().getDisplayMetrics().density;
        size = sizeDp * density;
        spread = spreadPercent / 100f;
        vertical = verticalDp * density;
        reverse = reversed;
        invalidate();
    }

    void setColors(int recent, int home, int backColor) {
        if (colors[0] == recent && colors[1] == home && colors[2] == backColor) return;
        colors[0] = recent; colors[1] = home; colors[2] = backColor;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float half = getWidth() / 2f;
        float y = Math.max(size/2f, Math.min(getHeight()-size/2f, getHeight()/2f + vertical));
        float side = getWidth() * spread;
        float recentX = half + (reverse ? side : -side);
        float backX = half + (reverse ? -side : side);
        paint.setStrokeWidth(Math.max(1f, size * .105f));
        paint.setColor(colors[0]);
        for (int i=-1; i<=1; i++) {
            float x = recentX + i * size * .30f;
            canvas.drawLine(x, y-size*.44f, x, y+size*.44f, paint);
        }
        paint.setColor(colors[1]);
        float r = size*.43f;
        canvas.drawRoundRect(half-r,y-r,half+r,y+r,r*.65f,r*.65f,paint);
        paint.setColor(colors[2]);
        back.reset();
        back.moveTo(backX+size*.22f,y-size*.44f);
        back.lineTo(backX-size*.22f,y);
        back.lineTo(backX+size*.22f,y+size*.44f);
        canvas.drawPath(back,paint);
    }
}
