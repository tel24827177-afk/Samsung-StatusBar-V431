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
    // TEST104: retain TEST103 stroke widths; move home and back 2 physical pixels left/up.
    private float referenceScale = 1f;
    private boolean reverse;
    private final float[] dx = new float[3], dy = new float[3];
    // Fine offsets are physical view pixels, not density-independent units.
    private final int[][] fine = new int[3][5];
    private int homeCorner;
    // TEST106: small, independent coverage margin for the native Home outline.
    private int homeCoverage;
    void configureHomeCoverage(int pixels) {
        homeCoverage = Math.max(0, Math.min(6, pixels));
        invalidate();
    }
    private float homeStroke() {
        return Math.max(1f,size*.105f - 3f * referenceScale + fine[1][4] + 1f) + homeCoverage;
    }
    void configureFine(int[][] values, int corner) {
        for (int i=0;i<3;i++) System.arraycopy(values[i],0,fine[i],0,5);
        homeCorner = corner;
        invalidate();
    }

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
        referenceScale = density / 3f;
        spread = spreadPercent / 100f;
        vertical = verticalDp * density;
        reverse = reversed;
        invalidate();
    }

    void configureOffsets(int recentX, int recentY, int homeX, int homeY, int backX, int backY) {
        float d = getResources().getDisplayMetrics().density;
        dx[0]=recentX*d; dy[0]=recentY*d;
        dx[1]=homeX*d; dy[1]=homeY*d;
        dx[2]=backX*d; dy[2]=backY*d;
        invalidate();
    }

    private float clampY(float y) {
        return Math.max(size/2f, Math.min(getHeight()-size/2f, y));
    }

    void setColors(int recent, int home, int backColor) {
        if (colors[0] == recent && colors[1] == home && colors[2] == backColor) return;
        colors[0] = recent; colors[1] = home; colors[2] = backColor;
        invalidate();
    }

    // Use one formula for diagnostics and actual drawing; no new alignment offsets.
    private float homeCenterX() {
        return getWidth()/2f + 3f*referenceScale + dx[1] + fine[1][0] - 2f;
    }
    private float homeCenterY() {
        return clampY(getHeight()/2f + vertical - 3f*referenceScale + dy[1] + fine[1][1] - 2f);
    }
    String homeCenterDiagnostic(int x, int y) {
        float r = Math.max(2f, size*.43f - 2f * referenceScale);
        float hw = Math.max(2f,r + fine[1][2]/2f), hh = Math.max(2f,r + fine[1][3]/2f);
        return (x + homeCenterX()) + "," + (y + homeCenterY())
            + "｜主鍵外徑 " + (2f*hw+homeStroke()) + "x" + (2f*hh+homeStroke())
            + "｜主鍵筆畫 " + homeStroke() + " px｜補償 " + homeCoverage + " px";
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float half = getWidth() / 2f + 3f * referenceScale;
        float centerY = getHeight()/2f + vertical - 3f * referenceScale;
        float y = clampY(centerY + dy[0] + fine[0][1]);
        float side = getWidth() * spread;
        float recentX = half + (reverse ? side : -side) + dx[0] + fine[0][0];
        float backX = half + (reverse ? -side : side) + dx[2] + fine[2][0] - 2f;
        float homeX = homeCenterX();
        paint.setStrokeWidth(Math.max(1f, size * .105f - 3f * referenceScale + fine[0][4] + 1f));
        paint.setColor(colors[0]);
        float gap = Math.max(2f,size*.30f + fine[0][2]/2f);
        float recentHalfHeight = Math.max(2f,size*.44f - 2f * referenceScale + fine[0][3]/2f);
        for (int i=-1; i<=1; i++) {
            float x = recentX + i * gap;
            canvas.drawLine(x, y-recentHalfHeight, x, y+recentHalfHeight, paint);
        }
        paint.setColor(colors[1]);
        paint.setStrokeWidth(homeStroke());
        float r = Math.max(2f, size*.43f - 2f * referenceScale);
        float hw = Math.max(2f,r + fine[1][2]/2f), hh = Math.max(2f,r + fine[1][3]/2f);
        float corner = Math.max(0f,Math.min(Math.min(hw,hh),r*.65f+homeCorner));
        y = homeCenterY();
        canvas.drawRoundRect(homeX-hw,y-hh,homeX+hw,y+hh,corner,corner,paint);
        paint.setColor(colors[2]);
        paint.setStrokeWidth(Math.max(1f,size*.105f - 3f * referenceScale + fine[2][4] + 1f));
        y = clampY(centerY + dy[2] + fine[2][1] - 2f);
        float bw = Math.max(2f,size*.22f - 2f * referenceScale + fine[2][2]/2f);
        float bh = Math.max(2f,size*.44f - 2f * referenceScale + fine[2][3]/2f);
        back.reset();
        back.moveTo(backX+bw,y-bh);
        back.lineTo(backX-bw,y);
        back.lineTo(backX+bw,y+bh);
        canvas.drawPath(back,paint);
    }
}
