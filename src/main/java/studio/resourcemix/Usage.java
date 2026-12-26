package studio.resourcemix;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Aggregate, capped counters only. No timestamps, servers, chat or player IDs. */
final class Usage {
    static final Map<String,Integer> held=new HashMap<>();
    static Path path;
    static boolean dirty;
    private static final String[] previous={"",""};
    private static final int[] consecutive={0,0};
    static void load(Path dir){
        if(path!=null)return;
        path=dir.resolve("frequency.json");
        try{
            if(Files.isRegularFile(path)&&Files.size(path)<2_000_000){
                var json=new com.google.gson.JsonParser().parse(Files.readString(path)).getAsJsonObject();
                for(var entry:json.entrySet())held.put(entry.getKey(),Catalog.limit(entry.getValue().getAsInt(),0,5000));
            }
        }catch(Exception ignored){}
    }
    static void sample(int slot,String key,boolean action){
        if(!key.equals(previous[slot])){previous[slot]=key;consecutive[slot]=0;}
        if(key.isBlank())return;
        int tick=consecutive[slot]++;
        if(tick>=10&&!action)return;
        int delta=tick==0?4:action?3:1;
        if(held.getOrDefault(key,0)>=5000)held.replaceAll((k,v)->v/2);
        held.merge(key,delta,Integer::sum);dirty=true;
    }
    static void flush(){
        if(!dirty||path==null)return;
        dirty=false;
        String content=Storage.JSON.toJson(held);
        Studio.IO.submit(()->{
            try{
                Files.createDirectories(path.getParent());
                Path tmp=Files.createTempFile(path.getParent(),"frequency-",".tmp");
                Files.writeString(tmp,content);
                Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
            }catch(Exception ignored){}
        });
    }
    static double weight(Catalog.Item item,Storage.State state){
        String key=item.path.substring(7,item.path.indexOf("/textures/"))+":"+item.id;
        int time=item.group==2||item.group==3?held.getOrDefault(key,0):0;
        int chosen=Math.max(0,state.used.getOrDefault(item.path,0));
        double initial=item.rank<100?4.0/(1+item.rank*.14):item.group==2?0.35:0.0;
        return 2.5*Math.log1p(time)+3.4*Math.log1p(chosen)+2.2*Math.log1p(item.coverage)+initial;
    }
}
