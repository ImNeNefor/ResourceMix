package studio.resourcemix;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Copy visual dependencies of the chosen base. No scripts or executable files. */
final class Visuals {
    static final Pattern PATH=Pattern.compile("assets/([a-z0-9_.-]+)/(?:items|models|equipment|blockstates|particles|atlases|font|lang|textures|optifine|mcpatcher|cit)/(?:[a-z0-9_./-]+)\\.(?:json|properties|ttf|hex|bin|png|png\\.mcmeta)");
    static boolean accept(String p){
        if(!Catalog.safe(p)||!PATH.matcher(p).matches())return false;
        if(p.endsWith(".png")||p.endsWith(".png.mcmeta"))return !p.contains("/textures/");
        return true;
    }
    static void collect(Catalog c,Catalog.Source src,String key){
        if(!Catalog.safe(key))return;
        int pos=key.startsWith("assets/")?0:key.indexOf("/assets/")+1;
        if(pos==0&&!key.startsWith("assets/"))return;
        String path=key.substring(pos);
        if(accept(path))c.companions.computeIfAbsent(src.id(),s->new LinkedHashMap<>()).putIfAbsent(path,key);
    }
    static Set<String> excluded(Map<String,String> picks){
        Set<String> out=new HashSet<>();
        for(String t:picks.keySet()){
            int i=t.indexOf("/textures/item/");
            if(i<=0||!t.endsWith(".png"))continue;
            String prefix=t.substring(0,i),id=t.substring(i+15,t.length()-4);
            out.add(prefix+"/items/"+id+".json");
            out.add(prefix+"/models/item/"+id+".json");
        }
        return out;
    }
    static long copy(Catalog c,String base,Map<String,String> picks,ZipOutputStream out,long bytes)throws IOException{
        if(base.isEmpty()||!c.companions.containsKey(base))return bytes;
        Set<String> skip=excluded(picks);
        var src=c.bases.get(base).source;
        try(var z=src.zip()){
            for(var e:c.companions.get(base).entrySet()){
                if(skip.contains(e.getKey())||!accept(e.getKey()))continue;
                byte[] b=src.bytes(z,e.getValue(),Catalog.PNG_LIMIT);
                bytes+=b.length;
                if(bytes>1L<<30)throw new IOException("Сборка больше 1 ГБ");
                Storage.entry(out,e.getKey(),b);
            }
        }
        return bytes;
    }
}
