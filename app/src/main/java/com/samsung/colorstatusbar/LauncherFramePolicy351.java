package com.samsung.colorstatusbar;

/** Pure frame-transition policy, independently testable without Android. */
final class LauncherFramePolicy351 {
 static boolean retainSamePage(boolean sameFrame,boolean sameMode,boolean partial,int oldCount,int newCount,int common,boolean moving) {
  if(!sameFrame||!sameMode||partial||moving||oldCount<=0||newCount<=0||common<0||common>Math.min(oldCount,newCount))return false;
  return common*4>=Math.max(oldCount,newCount)*3;
 }
 static boolean retryUnknownFocus(boolean allowed,long elapsed,int count){
  return allowed&&elapsed>=0&&elapsed<650&&count<5;
 }
 static boolean knownScroll(String id){
  return id.equals("workspace_fast_recycler_view")||id.equals("workspace_pot_view")||id.equals("wscelllayoutcontainer")||id.equals("wscelllayout")||id.equals("applist_fast_recycler_view")||id.equals("applist_container")||id.equals("apps_paged_view")||id.equals("apps_fast_recycler_view")||id.equals("apps_recycler_view")||id.equals("cell_layout")||id.equals("workspace")||id.equals("apps_view_pager");
 }
}
