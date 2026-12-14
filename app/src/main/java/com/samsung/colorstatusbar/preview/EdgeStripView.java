package com.samsung.colorstatusbar.preview;
import android.graphics.LinearGradient;import android.graphics.Matrix;import android.graphics.Shader;import android.content.Context;import android.graphics.Canvas;import android.graphics.Color;import android.graphics.Paint;import android.view.View;import android.os.SystemClock;import android.content.SharedPreferences;
public final class EdgeStripView extends View {
 private static final int[] COLORS={0xffe00025,0xffe66b00,0xffffcc00,0xff00b52b,0xff00b9c9,0xff1246ed,0xff8200bd,0xffffffff};
 private static final int[] DEFAULT_MULTI={0xff00e5e5,0xffe100ce,0xfffd3209,0xff00d86c,0xff4a00ec};
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int side;private static final long SHARED_START=SystemClock.uptimeMillis();private float speed=.13f;private int selected=-1;
 // TEST55: use one cached repeating gradient per direction, not hundreds
 // of individually interpolated rectangles per strip per frame.
 private final SharedPreferences edgePrefs, powerPrefs;
 private boolean stage3;
 private int flowDirection;
 private LinearGradient gradient, reverseGradient;
 private final Matrix gradientMatrix=new Matrix();
 private final Matrix reverseMatrix=new Matrix();
 private final SharedPreferences.OnSharedPreferenceChangeListener edgeListener=(p,key)->{
  if(key==null||key.equals("multi_count")||key.startsWith("multi_color_")||key.equals("flow_direction")||key.equals("palette_refresh_token")||key.equals("mode")){
   rebuildGradient();invalidate();
  }
 };
 private final SharedPreferences.OnSharedPreferenceChangeListener powerListener=(p,key)->{
  if(key==null||key.equals("smart_power_stage3")){stage3=p.getBoolean("smart_power_stage3",true);rebuildGradient();invalidate();}
 };
 public EdgeStripView(Context c,int side){
  super(c);this.side=side;setWillNotDraw(false);
  edgePrefs=c.getSharedPreferences("edge",0);
  powerPrefs=c.getSharedPreferences("com.samsung.colorstatusbar.StatusBarSettingsActivity",0);
  stage3=powerPrefs.getBoolean("smart_power_stage3",true);
 }
 public void setSpeed(float v){speed=v;invalidate();}
 public void setSelected(int v){if(selected!=v||gradient==null){selected=v;rebuildGradient();}invalidate();}
 private boolean horizontal(){return side%2==0||side>=4;}
 @Override protected void onAttachedToWindow(){
  super.onAttachedToWindow();
  edgePrefs.registerOnSharedPreferenceChangeListener(edgeListener);
  powerPrefs.registerOnSharedPreferenceChangeListener(powerListener);
  stage3=powerPrefs.getBoolean("smart_power_stage3",true);
  rebuildGradient();invalidate();
 }
 @Override protected void onDetachedFromWindow(){
  edgePrefs.unregisterOnSharedPreferenceChangeListener(edgeListener);
  powerPrefs.unregisterOnSharedPreferenceChangeListener(powerListener);
  super.onDetachedFromWindow();
 }
 @Override protected void onWindowVisibilityChanged(int visibility){
  super.onWindowVisibilityChanged(visibility);if(visibility==View.VISIBLE)invalidate();
 }
 @Override protected void onVisibilityChanged(View changedView,int visibility){
  super.onVisibilityChanged(changedView,visibility);if(visibility==View.VISIBLE)invalidate();
 }
 private void rebuildGradient(){
  flowDirection=edgePrefs.getInt("flow_direction",0);
  gradient=null;reverseGradient=null;
  if(!stage3||(selected>=0&&selected<8))return;
  int[] palette=COLORS;
  if(selected==-2){
   int count=Math.max(2,Math.min(5,edgePrefs.getInt("multi_count",3)));
   palette=new int[count];for(int j=0;j<count;j++)palette[j]=edgePrefs.getInt("multi_color_"+j,DEFAULT_MULTI[j]);
  }
  int[] closed=new int[palette.length+1];
  System.arraycopy(palette,0,closed,0,palette.length);closed[palette.length]=palette[0];
  float dx=horizontal()?1f:0f,dy=horizontal()?0f:1f;
  gradient=new LinearGradient(0f,0f,dx,dy,closed,null,Shader.TileMode.REPEAT);
  reverseGradient=new LinearGradient(0f,0f,dx,dy,closed,null,Shader.TileMode.REPEAT);
 }
 private void drawGradient(Canvas c,LinearGradient shader,Matrix matrix,float scale,float shift,float from,float to,float width){
  if(horizontal()){matrix.setScale(scale,1f);matrix.postTranslate(shift,0f);}
  else{matrix.setScale(1f,scale);matrix.postTranslate(0f,shift);}
  shader.setLocalMatrix(matrix);paint.setColor(Color.WHITE);paint.setShader(shader);
  if(horizontal())c.drawRect(from,0f,to,width,paint);
  else c.drawRect(0f,from,width,to,paint);
  paint.setShader(null);
 }
 private void drawOptimized(Canvas c,int l,int w){
  if(selected>=0&&selected<8){
   paint.setShader(null);paint.setColor(COLORS[selected]);
   if(horizontal())c.drawRect(0,0,l,w,paint);else c.drawRect(0,0,w,l,paint);
   return; // Solid colors have no animation.
  }
  if(gradient==null)rebuildGradient();
  if(gradient==null)return;
  float phase=((SystemClock.uptimeMillis()-SHARED_START)*speed/1000f)%1f;
  if(flowDirection==2){
   float half=l/2f;
   drawGradient(c,gradient,gradientMatrix,half,phase*half,0f,half,w);
   drawGradient(c,reverseGradient,reverseMatrix,-half,l-phase*half,half,l,w);
  }else{
   boolean forward=(side==0||side==3||side>=4);
   if(flowDirection==1)forward=!forward;
   float scale=forward?l:-l;
   drawGradient(c,gradient,gradientMatrix,scale,phase*scale,0f,l,w);
  }
  if(speed!=0f&&isAttachedToWindow()&&isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(40);
 }
 @Override protected void onDraw(Canvas c){int l=(side>=4?getWidth():(side%2==0?getWidth():getHeight()));int w=(side>=4?getHeight():(side%2==0?getHeight():getWidth()));if(l<=0||w<=0)return;
 if(stage3){drawOptimized(c,l,w);return;}
 paint.setShader(null);
 int[] palette=COLORS;if(selected==-2){SharedPreferences p=getContext().getSharedPreferences("edge",0);int count=Math.max(2,Math.min(5,p.getInt("multi_count",3)));palette=new int[count];for(int j=0;j<count;j++)palette[j]=p.getInt("multi_color_"+j,DEFAULT_MULTI[j]);}
 int parts=Math.max(80,l/3);float phase=((SystemClock.uptimeMillis()-SHARED_START)*speed/1000f)%1f;
 int direction=getContext().getSharedPreferences("edge",0).getInt("flow_direction",0);
 for(int i=0;i<parts;i++){if(selected>=0&&selected<8){paint.setColor(COLORS[selected]);}else{
 float pos=((float)i/parts);
 // Sides are top=0, left=1, bottom=2, right=3. Preserve window positioning.
 // Clockwise is top L->R, right T->B, bottom R->L, left B->T.
 boolean forward=(side==0||side==3||side>=4);
 float clockwisePosition=forward?pos:1f-pos;
 float travel;
 if(direction==1){travel=(1f-clockwisePosition)-phase;}
 else if(direction==2){travel=(2f*Math.min(pos,1f-pos))-phase;}
 else{travel=clockwisePosition-phase;}
 travel=travel-(float)Math.floor(travel);
 float a=travel*palette.length;int j=((int)a)%palette.length;float t=a-j;int x=palette[j],y=palette[(j+1)%palette.length];paint.setColor(Color.rgb((int)(Color.red(x)*(1-t)+Color.red(y)*t),(int)(Color.green(x)*(1-t)+Color.green(y)*t),(int)(Color.blue(x)*(1-t)+Color.blue(y)*t)));}
 float p=(float)i*l/parts,q=(float)(i+1)*l/parts+1;if(side%2==0||side>=4)c.drawRect(p,0,q,w,paint);else c.drawRect(0,p,w,q,paint);}
 postInvalidateDelayed(40);
 }
}
