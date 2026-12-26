package studio.resourcemix;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static studio.resourcemix.Catalog.*;
import static studio.resourcemix.LiveFiles.*;

/** Persistent directory pack. Check source metadata first; only changed groups need PNGs. */
final class LivePack implements MixPlan.Sink {
    // Keep the 1.3.0 index format and fingerprints so upgrading does not rebuild the working pack.
    private static final String REV="1.3.0/"+Compatibility.version();
    static final class Unit {
        String tag;
        Map<String,String> files=new LinkedHashMap<>();
        Unit(String tag){this.tag=tag;}
    }
    static final class Index {
        Map<String,Unit> groups=new LinkedHashMap<>();
    }
    final Catalog c;
    final Storage store;
    final LiveFiles fs;
    final Index last,next=new Index();
    final Set<String> previous=new HashSet<>(),outputs=new HashSet<>();
    final List<String> report=new ArrayList<>();
    final int here=Compatibility.HERE;
    long bytes;
    int reused,decoded;
    LivePack(Catalog cat,Storage store,LiveFiles fs)throws IOException{
        this.c=cat;this.store=store;this.fs=fs;
        Path path=fs.path(INDEX);
        if(Files.exists(path,NOFOLLOW_LINKS)){
            attrs(path);
            try(var reader=Files.newBufferedReader(path)){
                last=Storage.JSON.fromJson(reader,Index.class);
                for(Unit u:last.groups.values())for(String key:u.files.keySet()){
                    LiveFiles.safe(key);
                    if(key.equals(INDEX)||!previous.add(key))throw new IOException("Повтор пути в индексе");
                }
            }catch(RuntimeException e){throw new IOException("Повреждён индекс "+NAME,e);}
        }else last=new Index();
    }
    static Path apply(Storage store,Catalog c,Map<String,String> picks)throws IOException{
        store.outputs.clear();store.delta.clear();store.written=store.broken=store.omitted=0;
        store.unchanged=false;store.updated=store.deleted=store.decoded=0;
        Files.createDirectories(store.dir);
        try(LiveFiles fs=new LiveFiles(store.packs)){
            return new LivePack(c,store,fs).build(picks);
        }
    }
    void count(long length)throws IOException{
        if((bytes+=length)>(1L<<30))throw new IOException("Сборка больше 1 ГБ");
    }
    boolean reuse(String key,String tag)throws IOException{
        Unit old=last.groups.get(key);
        if(old==null||!tag.equals(old.tag)||!old.files.containsKey(key))return false;
        long size=0;
        for(var e:old.files.entrySet()){
            var path=fs.path(e.getKey());
            java.nio.file.attribute.BasicFileAttributes a;
            try{a=attrs(path);}catch(NoSuchFileException missing){return false;}
            if(!stamp(a).equals(e.getValue()))return false;
            size+=a.size();
        }
        count(size);
        next.groups.put(key,old);outputs.addAll(old.files.keySet());return true;
    }
    void put(Unit u,String key,byte[] data)throws IOException{
        if(!outputs.add(key))throw new IOException("Повтор файла • "+key);
        count(data.length);
        Path p=fs.path(key);
        // Some edits change only the model or its metadata. Keep an identical sheet in place.
        if(!previous.contains(key)||!Files.isRegularFile(p,NOFOLLOW_LINKS)||Files.size(p)!=data.length||
                !Arrays.equals(data,Files.readAllBytes(p)))p=fs.stage(key,data);
        u.files.put(key,stamp(attrs(p)));
    }
    Unit create(String key,String tag,byte[] data)throws IOException{
        Unit u=new Unit(tag);
        next.groups.put(key,u);
        put(u,key,data);return u;
    }
    static String source(Source src,ZipFile zip,String key)throws IOException{
        if(src.file()==null)return "embedded:"+REV;
        if(zip!=null){
            var e=zip.getEntry(key);
            return e==null?"-":e.getSize()+"/"+e.getCrc();
        }
        Path file=src.file().resolve(key).normalize();
        if(!file.startsWith(src.file())||!Catalog.safe(key))throw new IOException("Недопустимый путь");
        if(!Files.exists(file,NOFOLLOW_LINKS))return "-";
        return stamp(attrs(file));
    }
    static String embedded(){
        try{
            var url=LivePack.class.getProtectionDomain().getCodeSource().getLocation();
            if("file".equals(url.getProtocol()))return stamp(attrs(Path.of(url.toURI())));
            return url.toString();
        }catch(Exception ignored){return REV;}
    }
    final String embeddedStamp=embedded();
    String tag(Source src,ZipFile zip,String key)throws IOException{
        return REV+"\0"+src.id()+"\0"+key+"\0"+(src.file()==null?embeddedStamp:source(src,zip,key));
    }
    @Override public void companions(String base,Map<String,String> manual)throws IOException{
        if(base.isEmpty()||!c.companions.containsKey(base))return;
        var skip=Visuals.excluded(manual);
        Source src=c.bases.get(base).source;
        try(ZipFile zip=src.zip()){
            for(var e:c.companions.get(base).entrySet()){
                String out=e.getKey();
                if(skip.contains(out)||!Visuals.accept(out))continue;
                String key=e.getValue(),tag=tag(src,zip,key);
                if(!reuse(out,tag))create(out,tag,src.bytes(zip,key,PNG_LIMIT));
            }
        }
    }
    final Map<Source,String> modelFolders=new HashMap<>();
    String modelStamp(Skin skin,ZipFile zip)throws IOException{
        String id=ItemModel.id(skin);
        Map<String,String> map=c.companions.get(skin.id());
        if(id==null||map==null||skin.src().file()==null)return "";
        String desc=map.get("assets/minecraft/items/"+id+".json");
        String model=map.get("assets/minecraft/models/item/"+id+".json");
        if(desc==null)return model==null?"":source(skin.src(),zip,model);
        // A definition may refer to a differently named model.
        if(zip!=null)return stamp(attrs(skin.src().file()));
        String revision=modelFolders.get(skin.src());
        if(revision==null){
            CRC32 digest=new CRC32();
            for(var e:map.entrySet())if(e.getKey().contains("/models/")){
                digest.update(e.getKey().getBytes(UTF_8));digest.update(0);
                digest.update(source(skin.src(),null,e.getValue()).getBytes(UTF_8));digest.update(0);
            }
            revision=Long.toString(digest.getValue());
            modelFolders.put(skin.src(),revision);
        }
        return source(skin.src(),null,desc)+"|"+revision;
    }
    @Override public void texture(Skin s,ZipFile zip,String to,boolean donor)throws IOException{
        String metaStamp,sign;
        try{
            metaStamp=s.src().file()==null?(s.meta()?"embedded":"-"):source(s.src(),zip,s.key()+".mcmeta");
            sign=tag(s.src(),zip,s.key())+"\0"+metaStamp+(donor?"\0model:"+modelStamp(s,zip):"\0base");
        }catch(IOException|RuntimeException bad){throw new MixPlan.BadInput(bad);}
        if(reuse(to,sign))reused++;
        else{
            var pixels=MixPlan.Pixels.read(s,zip,!metaStamp.equals("-"));
            byte[] png=pixels.png(),meta=pixels.meta();
            decoded++;
            store.delta.add(to);
            Unit unit=create(to,sign,png);
            if(meta!=null)put(unit,to+".mcmeta",meta);
            if(donor){
                var model=ItemModel.get(c,s,zip,null);
                if(model.complex)report.add("Только PNG • сложная модель • "+s.label()+" • "+s.path());
                if(model.json!=null){
                    put(unit,model.key,model.json.toString().getBytes(UTF_8));
                    report.add("Модель • "+s.label()+" • "+model.key);
                }
            }
            report.add("PNG OK • "+s.label()+" • "+to);
        }
    }
    Path build(Map<String,String> picks)throws IOException{
        report.add("Resource Mix  •  Minecraft "+Compatibility.version()+"   •   "+System.currentTimeMillis()+"   •   "+NAME);
        if(!reuse("pack.mcmeta",REV))create("pack.mcmeta",REV,Compatibility.metadata(here,"Resource Mix • Активная сборка").getBytes(UTF_8));
        if(!reuse("pack.png",REV))create("pack.png",REV,Catalog.read(Storage.class.getResourceAsStream("/assets/resourcemix/icon.png"),262144));
        MixPlan plan=new MixPlan(c,store,report,here);
        plan.write(picks,this);
        plan.requireResult();
        for(String key:previous)if(!outputs.contains(key))fs.removed.add(key);
        store.updated=fs.staged.size();store.deleted=fs.removed.size();store.decoded=decoded;
        store.unchanged=store.updated==0&&store.deleted==0;
        boolean indexChanged=!last.groups.keySet().equals(next.groups.keySet())||
            next.groups.entrySet().stream().anyMatch(e->last.groups.get(e.getKey())!=e.getValue());
        if(indexChanged||!store.unchanged){
            fs.stage(INDEX,Storage.JSON.toJson(next).getBytes(UTF_8));
            fs.commit(previous);
        }
        report.add("PNG без изменений "+reused+" • проверено заново "+decoded+" • пропущено "+store.omitted+" • повреждено "+store.broken);
        report.add("Файлов обновлено "+store.updated+" • удалено "+store.deleted);
        store.liveReport=List.copyOf(report);
        return fs.root;
    }
}
