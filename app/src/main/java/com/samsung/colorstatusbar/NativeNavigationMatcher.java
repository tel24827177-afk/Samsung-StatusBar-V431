package com.samsung.colorstatusbar;

/** TEST120: local three-glyph contrast matcher. Input is only three small bottom crops. */
final class NativeNavigationMatcher {
    private static final float[][][] POINTS = makePoints();
    private static float[][][] makePoints() {
        float[][][] p = {new float[9][4], new float[12][4], new float[6][4]};
        int n=0;
        for(float x:new float[]{-6.2f,0,6.2f}) for(float y:new float[]{-4,0,4})
            p[0][n++]=new float[]{x,y,1,0};
        n=0;
        for(float t:new float[]{-3,0,3}) for(int sign:new int[]{-1,1}) {
            p[1][n++]=new float[]{sign*7.4f,t,1,0};
            p[1][n++]=new float[]{t,sign*7.4f,0,1};
        }
        n=0;
        for(int sign:new int[]{-1,1}) for(float t:new float[]{.25f,.5f,.75f})
            p[2][n++]=new float[]{-4.5f+9*t,sign*7.2f*t,.625f,-sign*.781f};
        return p;
    }
    private static int luminance(int p) {
        return (((p>>>16)&255)*77+((p>>>8)&255)*150+(p&255)*29)>>8;
    }
    private static int at(int[] a,int side,float x,float y) {
        return a[Math.round(y)*side+Math.round(x)];
    }
    private static float score(int[] a,int side,int key,float x,float y,float d,float scale) {
        float total=0;
        for(float[] p:POINTS[key]) {
            float xx=x+p[0]*d*scale, yy=y+p[1]*d*scale;
            float nx=p[2]*d*2, ny=p[3]*d*2;
            total += at(a,side,xx,yy) - .5f*(at(a,side,xx+nx,yy+ny)+at(a,side,xx-nx,yy-ny));
        }
        return total/POINTS[key].length;
    }
    static int radius(float density) { return (int)Math.ceil(35*density)+3; }
    // Shared translation only: all three recognizable glyphs must agree.
    static int[] match(int[][] argb,int side,float density) {
        int radius=radius(density);
        if(side!=2*radius+1 || argb.length!=3 || density<=0) return null;
        int[][] gray=new int[3][side*side];
        for(int k=0;k<3;k++) {
            if(argb[k].length!=side*side) return null;
            for(int i=0;i<gray[k].length;i++) gray[k][i]=luminance(argb[k][i]);
        }
        int rx=Math.round(20*density), ry=Math.round(12*density);
        float[][] scores=new float[2*ry+1][2*rx+1];
        float best=-1; int bx=0,by=0;
        for(int y=-ry;y<=ry;y++) for(int x=-rx;x<=rx;x++) {
            float peak=-1;
            for(float scale:new float[]{.85f,1f,1.15f}) {
                float a=score(gray[0],side,0,radius+x,radius+y,density,scale);
                float b=score(gray[1],side,1,radius+x,radius+y,density,scale);
                float c=score(gray[2],side,2,radius+x,radius+y,density,scale);
                for(int sign:new int[]{1,-1}) {
                    float min=Math.min(sign*a,Math.min(sign*b,sign*c));
                    float avg=sign*(a+b+c)/3;
                    if(min>=24 && avg>=40) peak=Math.max(peak,min+.5f*avg);
                }
            }
            scores[y+ry][x+rx]=peak;
            if(peak>best) {best=peak;bx=x;by=y;}
        }
        if(best<60 || Math.abs(bx)>=rx-1 || Math.abs(by)>=ry-1) return null;
        float competing=-1;
        for(int y=-ry;y<=ry;y++) for(int x=-rx;x<=rx;x++)
            if(Math.abs(x-bx)+Math.abs(y-by)>4*density)
                competing=Math.max(competing,scores[y+ry][x+rx]);
        if(competing>best*.78f) return null;
        return new int[]{bx,by,Math.round(best)};
    }
}
