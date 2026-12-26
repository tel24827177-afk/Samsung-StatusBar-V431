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
    private RainbowGradient gradient;private boolean separatePhase;
    void setGradient(RainbowGradient s,boolean separate){if(gradient==s&&separatePhase==separate&&(s==null||!s.animated()))return;gradient=s;separatePhase=separate;invalidate();}
    private void paintColor(int index,float x,float y){if(gradient!=null)gradient.paint(paint,colors[index],x-size/2,y-size/2,size,size,separatePhase?index/3f:0);else{paint.setShader(null);paint.setColor(colors[index]);}}
    private float size, spread, vertical;
    // TEST104: retain TEST103 stroke widths; move home and back 2 physical pixels left/up.
    private float referenceScale = 1f;
    private boolean reverse;
    private final float[] dx = new float[3], dy = new float[3];
    // Fine offsets are physical view pixels, not density-independent units.
    private final int[][] fine = new int[3][5];
    private int homeCorner;
    // Inner display: independent absolute local anchors from native node bounds or manual percentages.
    private float[] innerX, innerY;
    private int pixelDx, pixelDy;
    private int[] independentPixel297;
    private int pixelX(int k){return independentPixel297!=null&&(independentPixel297[8]&(1<<k))!=0?independentPixel297[2+2*k]:pixelDx;}
    private int pixelY(int k){return independentPixel297!=null&&(independentPixel297[8]&(1<<k))!=0?independentPixel297[3+2*k]:pixelDy;}
    void setIndependentPixelCorrection(int[] value){
        if(value==null||value.length!=9)return;
        if(java.util.Arrays.equals(independentPixel297,value)&&pixelDx==value[0]&&pixelDy==value[1])return;
        independentPixel297=value.clone();pixelDx=value[0];pixelDy=value[1];invalidate();
    }
    // TEST153: transient native node centers for a confirmed floating-window scene.
    // Absolute display positions; never persisted or mixed with manual calibration.
    private float[] popupNativeCenters;
    private boolean shadeTransitionHidden,linePending353;
    void setLinePending353(boolean hidden){if(linePending353!=hidden){linePending353=hidden;invalidate();}}
    void setShadeTransitionHidden(boolean hidden){if(shadeTransitionHidden!=hidden){shadeTransitionHidden=hidden;invalidate();}}
    boolean setPopupNativeCenters(android.graphics.Rect[] buttons) {
        float[] next=null;
        if(buttons!=null) {
            next=new float[6];
            for(int i=0;i<3;i++) {
                next[i*2]=buttons[i].exactCenterX();
                next[i*2+1]=buttons[i].exactCenterY();
            }
        }
        boolean had=popupNativeCenters!=null;
        if(!java.util.Arrays.equals(popupNativeCenters,next)) {
            popupNativeCenters=next;
            invalidate();
        }
        return had;
    }
    void setPixelCorrection(int x,int y) {
        if(pixelDx==x && pixelDy==y && independentPixel297==null) return;
        independentPixel297=null;pixelDx=x; pixelDy=y; invalidate();
    }
    float[] baseCentersOnScreen() {
        updateInnerOrigin();
        int[] loc=new int[2]; getLocationOnScreen(loc);
        return new float[]{loc[0]+recentCenterX()-pixelX(0),loc[1]+recentCenterY()-pixelY(0),
            loc[0]+homeCenterX()-pixelX(1),loc[1]+homeCenterY()-pixelY(1),
            loc[0]+backCenterX()-pixelX(2),loc[1]+backCenterY()-pixelY(2)};
    }
    // TEST115: translate the calibrated logical origin to the actual overlay origin.
    private boolean hasInnerExpectedOrigin;
    private int expectedX, expectedY, correctionX, correctionY;
    private final int[] actualOrigin = new int[2];
    void setInnerExpectedOrigin(int x, int y) {
        hasInnerExpectedOrigin = true;
        expectedX = x; expectedY = y;
        updateInnerOrigin();
    }
    void clearExpectedOrigin() {
        if (!hasInnerExpectedOrigin && correctionX==0 && correctionY==0) return;
        hasInnerExpectedOrigin=false;
        correctionX=0; correctionY=0;
        invalidate();
    }
    private void updateInnerOrigin() {
        if (!isLaidOut() || (!hasInnerExpectedOrigin && popupNativeCenters==null)) return;
        getLocationOnScreen(actualOrigin);
        if (!hasInnerExpectedOrigin) return;
        int x = expectedX - actualOrigin[0], y = expectedY - actualOrigin[1];
        if (x != correctionX || y != correctionY) {
            correctionX = x; correctionY = y;
            invalidate();
        }
    }
    void setInnerAnchors(float[] x, float[] y) {
        if (java.util.Arrays.equals(innerX,x) && java.util.Arrays.equals(innerY,y)) return;
        innerX=x==null?null:x.clone(); innerY=y==null?null:y.clone(); invalidate();
    }
    private float innerCenterX(int i) { return Math.max(size/2f,Math.min(getWidth()-size/2f,innerX[i]+dx[i]+fine[i][0])) + correctionX + pixelX(i); }
    private float innerCenterY(int i) { return clampY(innerY[i]+vertical+dy[i]+fine[i][1]) + correctionY + pixelY(i); }
    // TEST106: small, independent coverage margin for the native Home outline.
    private int homeCoverage;
    private int recentGapAdjust, recentCoverage;
    void configureRecentFine(int gap, int coverage) {
        recentGapAdjust = Math.max(-8, Math.min(8, gap));
        recentCoverage = Math.max(0, Math.min(6, coverage));
        invalidate();
    }
    private float recentStroke() {
        return Math.max(1f, size*.105f - 3f*referenceScale + fine[0][4] + 1f) + recentCoverage;
    }
    private float recentGap() {
        return Math.max(2f, size*.30f + fine[0][2]/2f + recentGapAdjust);
    }
    private float recentCenterX() {
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[0]-actualOrigin[0];
        if (innerX != null && innerY != null) return innerCenterX(0);
        float side = getWidth()*spread;
        return getWidth()/2f + 3f*referenceScale + (reverse ? side : -side) + dx[0] + fine[0][0] + correctionX + pixelDx;
    }
    private float recentCenterY() {
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[1]-actualOrigin[1];
        if (innerX != null && innerY != null) return innerCenterY(0);
        return clampY(getHeight()/2f + vertical - 3f*referenceScale + dy[0] + fine[0][1]) + correctionY + pixelDy;
    }
    private float backCenterX() {
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[4]-actualOrigin[0];
        if (innerX != null && innerY != null) return innerCenterX(2);
        float side = getWidth()*spread;
        return getWidth()/2f + 3f*referenceScale + (reverse ? -side : side) + dx[2] + fine[2][0] - 2f + correctionX + pixelDx;
    }
    private float backCenterY() {
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[5]-actualOrigin[1];
        if (innerX != null && innerY != null) return innerCenterY(2);
        return clampY(getHeight()/2f + vertical - 3f*referenceScale + dy[2] + fine[2][1] - 2f) + correctionY + pixelDy;
    }
    String allCentersDiagnostic(int x, int y) {
        updateInnerOrigin();
        return "左鍵中心 " + (x+recentCenterX()) + "," + (y+recentCenterY())
            + "｜左鍵線距 " + recentGap() + " px｜左鍵筆畫 " + recentStroke() + " px"
            + "｜主鍵中心 " + homeCenterDiagnostic(x,y)
            + "｜返回鍵中心 " + (x+backCenterX()) + "," + (y+backCenterY())
            + (independentPixel297==null?"":"｜TEST297 獨立鍵位 "+java.util.Arrays.toString(independentPixel297));
    }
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
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[2]-actualOrigin[0];
        if (innerX != null && innerY != null) return innerCenterX(1);
        return getWidth()/2f + 3f*referenceScale + dx[1] + fine[1][0] - 2f + correctionX + pixelDx;
    }
    private float homeCenterY() {
        if (popupNativeCenters!=null && isLaidOut()) return popupNativeCenters[3]-actualOrigin[1];
        if (innerX != null && innerY != null) return innerCenterY(1);
        return clampY(getHeight()/2f + vertical - 3f*referenceScale + dy[1] + fine[1][1] - 2f) + correctionY + pixelDy;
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
        if(shadeTransitionHidden||linePending353)return;
        updateInnerOrigin();
        float y = recentCenterY();
        float recentX = recentCenterX();
        float backX = backCenterX();
        float homeX = homeCenterX();
        paint.setStrokeWidth(recentStroke());
        paintColor(0,recentX,y);
        float gap = recentGap();
        float recentHalfHeight = Math.max(2f,size*.44f - 2f * referenceScale + fine[0][3]/2f);
        for (int i=-1; i<=1; i++) {
            float x = recentX + i * gap;
            canvas.drawLine(x, y-recentHalfHeight, x, y+recentHalfHeight, paint);
        }
        paintColor(1,homeX,homeCenterY());
        paint.setStrokeWidth(homeStroke());
        float r = Math.max(2f, size*.43f - 2f * referenceScale);
        float hw = Math.max(2f,r + fine[1][2]/2f), hh = Math.max(2f,r + fine[1][3]/2f);
        float corner = Math.max(0f,Math.min(Math.min(hw,hh),r*.65f+homeCorner));
        y = homeCenterY();
        canvas.drawRoundRect(homeX-hw,y-hh,homeX+hw,y+hh,corner,corner,paint);
        paintColor(2,backX,backCenterY());
        paint.setStrokeWidth(Math.max(1f,size*.105f - 3f * referenceScale + fine[2][4] + 1f));
        y = backCenterY();
        float bw = Math.max(2f,size*.22f - 2f * referenceScale + fine[2][2]/2f);
        float bh = Math.max(2f,size*.44f - 2f * referenceScale + fine[2][3]/2f);
        back.reset();
        back.moveTo(backX+bw,y-bh);
        back.lineTo(backX-bw,y);
        back.lineTo(backX+bw,y+bh);
        canvas.drawPath(back,paint);paint.setShader(null);
    }
}
