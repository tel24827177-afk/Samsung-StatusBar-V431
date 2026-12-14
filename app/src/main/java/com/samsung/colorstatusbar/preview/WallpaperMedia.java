package com.samsung.colorstatusbar.preview;
import android.content.SharedPreferences;
import org.json.*;
import java.util.ArrayList;

final class WallpaperMedia {
    static final String LIST="media_library", KIND="media_kind";
    static final class Item {
        final String uri,name,kind;
        Item(String u,String n,String k){uri=u;name=n;kind=k;}
        String label(){return "gif".equals(kind)?"GIF":"image".equals(kind)?"照片":"template".equals(kind)?"模板":"影片";}
    }
    static Item active(SharedPreferences p){
        String u=p.getString(VideoWallpaperActivity.URI,"");
        return u.isEmpty()?null:new Item(u,p.getString(VideoWallpaperActivity.NAME,"素材"),p.getString(KIND,"video"));
    }
    static ArrayList<Item> items(SharedPreferences p){
        ArrayList<Item> list=new ArrayList<>();
        try{JSONArray array=new JSONArray(p.getString(LIST,"[]"));for(int i=0;i<array.length();i++){JSONObject o=array.getJSONObject(i);String u=o.getString("uri");if(!u.isEmpty()&&index(list,u)<0)list.add(new Item(u,o.getString("name"),o.optString("kind","video")));}}catch(JSONException ignored){}
        Item active=active(p);if(active!=null&&index(list,active.uri)<0)list.add(active);
        return list;
    }
    static int index(ArrayList<Item> list,String uri){for(int i=0;i<list.size();i++)if(list.get(i).uri.equals(uri))return i;return -1;}
    static void save(SharedPreferences p,ArrayList<Item> list,Item active){
        JSONArray array=new JSONArray();
        for(Item item:list)try{JSONObject o=new JSONObject();o.put("uri",item.uri);o.put("name",item.name);o.put("kind",item.kind);array.put(o);}catch(JSONException ignored){}
        p.edit().putString(LIST,array.toString()).putString(VideoWallpaperActivity.URI,active==null?"":active.uri).putString(VideoWallpaperActivity.NAME,active==null?"尚未選取":active.name).putString(KIND,active==null?"video":active.kind).apply();
    }
}
