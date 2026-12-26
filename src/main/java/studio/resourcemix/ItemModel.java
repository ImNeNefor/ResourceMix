package studio.resourcemix;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.zip.*;
import static studio.resourcemix.Catalog.*;

/** A standalone, single-sheet item model can be moved with its texture. No other
 * paths are imported from the donor, so it cannot change unrelated items. */
final class ItemModel {
    private static final int MODEL_LIMIT=2<<20;
    private static final String PREFIX="assets/minecraft/textures/item/";
    private static final Set<String> FACES=Set.of("north","south","west","east","up","down");
    private static final Set<String> PARENTS=Set.of("minecraft:item/generated","minecraft:item/handheld","minecraft:item/handheld_rod");
    static final ItemModel PLAIN=new ItemModel(null,null,false);
    static final ItemModel CUSTOM=new ItemModel(null,null,true);
    final String key;
    final JsonObject json;
    final boolean complex;
    private ItemModel(String key,JsonObject model,boolean complex){this.key=key;this.json=model;this.complex=complex;}
    boolean geometry(){return json!=null&&json.has("elements");}
    static String qualify(String id){return id.contains(":")?id:"minecraft:"+id;}
    static String id(Skin s){
        String p=s.path();
        if(!p.startsWith(PREFIX)||p.indexOf('/',PREFIX.length())>=0)return null;
        return base(p);
    }
    static JsonObject readModel(Source src,ZipFile z,String key,MessageDigest digest)throws IOException{
        byte[] data=src.bytes(z,key,MODEL_LIMIT);
        if(digest!=null){
            digest.update((byte)0);digest.update(Integer.toString(data.length).getBytes(StandardCharsets.US_ASCII));
            digest.update((byte)0);digest.update(data);
        }
        return new JsonParser().parse(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
    }
    static ItemModel get(Catalog c,Skin s,ZipFile zip,MessageDigest digest){
        if(s.sample())return PLAIN;
        String name=id(s);
        if(name==null)return PLAIN;
        Map<String,String> files=c.companions.get(s.id());
        if(files==null)return PLAIN;
        String path="assets/minecraft/models/item/"+name+".json";
        String actual=path;
        try{
            String definition=files.get("assets/minecraft/items/"+name+".json");
            if(definition!=null){
                var entry=readModel(s.src(),zip,definition,digest);
                if(entry.has("model")){
                    var node=entry.getAsJsonObject("model");
                    if(!qualify(node.get("type").getAsString()).equals("minecraft:model")||node.has("tints"))return CUSTOM;
                    String model=qualify(node.get("model").getAsString());
                    if(!model.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||!safe(model.replace(':','/')))return CUSTOM;
                    actual="assets/"+model.replace(":","/models/")+".json";
                }
            }
            String key=files.get(actual);
            if(key==null)return actual.equals(path)?PLAIN:CUSTOM;
            var m=readModel(s.src(),zip,key,digest);
            if(m.has("overrides")||m.has("loader")||m.has("parent")&&!PARENTS.contains(qualify(m.get("parent").getAsString())))return CUSTOM;
            if(!m.has("elements")&&!m.has("display"))return PLAIN;
            if(!m.has("elements")&&!m.has("parent"))return CUSTOM;
            var tx=m.getAsJsonObject("textures");
            if(tx==null||tx.entrySet().isEmpty()||tx.entrySet().size()>128)return CUSTOM;
            String texture="minecraft:item/"+name;
            for(var e:tx.entrySet()){
                String ref=resolve(tx,e.getValue().getAsString());
                if(ref==null||!qualify(ref).replace(":items/",":item/").equals(texture))return CUSTOM;
            }
            for(var e:tx.entrySet())e.setValue(new JsonPrimitive(texture));
            if(m.has("elements")){
                var parts=m.getAsJsonArray("elements");
                if(parts.size()<1||parts.size()>512)return CUSTOM;
                for(var el:parts){
                    var part=el.getAsJsonObject();
                    if(!coords(part.getAsJsonArray("from"),3,-16,32)||!coords(part.getAsJsonArray("to"),3,-16,32))return CUSTOM;
                    if(part.has("rotation")){
                        var r=part.getAsJsonObject("rotation");
                        if(!Set.of("x","y","z").contains(r.get("axis").getAsString())||
                           !coords(r.getAsJsonArray("origin"),3,-32,48)||
                           !Set.of(0d,22.5d,45d).contains(Math.abs(r.get("angle").getAsDouble())))return CUSTOM;
                    }
                    var faces=part.getAsJsonObject("faces");
                    if(faces==null||faces.entrySet().isEmpty())return CUSTOM;
                    for(var f:faces.entrySet()){
                        if(!FACES.contains(f.getKey()))return CUSTOM;
                        var face=f.getValue().getAsJsonObject();
                        var t=face.get("texture").getAsString();
                        if(!t.startsWith("#")||!tx.has(t.substring(1)))return CUSTOM;
                        if(face.has("uv")&&!coords(face.getAsJsonArray("uv"),4,-128,128))return CUSTOM;
                        if(face.has("rotation")&&!Set.of(0,90,180,270).contains(face.get("rotation").getAsInt()))return CUSTOM;
                    }
                }
                if(!tx.has("particle"))tx.addProperty("particle",texture);
            }
            if(m.has("display"))for(var e:m.getAsJsonObject("display").entrySet()){
                var pose=e.getValue().getAsJsonObject();
                for(String field:List.of("scale","rotation","translation"))if(pose.has(field)&&!coords(pose.getAsJsonArray(field),3,-720,720))return CUSTOM;
            }
            return new ItemModel(path,m,false);
        }catch(IOException|RuntimeException|StackOverflowError ex){return CUSTOM;}
    }
    static String resolve(JsonObject tx,String id){
        for(int n=0;id.startsWith("#");n++){
            if(n>24||!tx.has(id.substring(1)))return null;
            id=tx.get(id.substring(1)).getAsString();
        }
        return id;
    }
    static boolean coords(JsonArray a,int count,int min,int max){
        if(a==null||a.size()!=count)return false;
        for(var e:a){double n=e.getAsDouble();if(!Double.isFinite(n)||n<min||n>max)return false;}
        return true;
    }
    static long write(Catalog c,Skin s,ZipFile z,ZipOutputStream out,long bytes,List<String> report)throws IOException{
        var model=get(c,s,z,null);
        if(model.complex)report.add("Только PNG • модель с зависимостями или нестандартный формат • "+s.label()+" • "+s.path());
        if(model.json==null)return bytes;
        byte[] data=model.json.toString().getBytes(StandardCharsets.UTF_8);
        if((bytes+=data.length)>1L<<30)throw new IOException("Сборка больше 1 ГБ");
        Storage.entry(out,model.key,data);
        report.add("Модель • "+s.label()+" • "+model.key);
        return bytes;
    }
}
