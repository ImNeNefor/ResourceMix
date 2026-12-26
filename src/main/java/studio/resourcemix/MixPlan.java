package studio.resourcemix;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import static studio.resourcemix.Catalog.*;

/**
 * Resolve manual choices before excluding their base textures and models.
 * A failed input is local to one choice. Failures writing the destination
 * always escape, so the previous working pack can be rolled back.
 */
final class MixPlan {
    static final class BadInput extends IOException {
        BadInput(Exception cause){super(cause.getMessage(),cause);}
    }
    record Pixels(byte[] png,byte[] meta){
        static Pixels read(Skin skin,ZipFile zip,boolean hasMeta)throws BadInput{
            try{
                byte[] png=skin.png(zip);
                byte[] meta=hasMeta?skin.src().bytes(zip,skin.key()+".mcmeta",META_LIMIT):null;
                Compatibility.check(png,meta);
                return new Pixels(png,meta);
            }catch(IOException|RuntimeException e){throw new BadInput(e);}
        }
    }
    interface Sink {
        void texture(Skin s,ZipFile z,String to,boolean donor)throws IOException;
        void companions(String base,Map<String,String> accepted)throws IOException;
    }
    final Catalog c;
    final Storage store;
    final List<String> report;
    final int target;
    final Set<String> emitted=new HashSet<>();
    final Map<String,String> accepted=new LinkedHashMap<>();

    MixPlan(Catalog c,Storage store,List<String> report,int target){
        this.c=c;this.store=store;this.report=report;this.target=target;
    }

    static void checkSaved(Catalog c,Map<String,String> manual){
        // On scan check just the saved choices, not every image in all the packs.
        for(var group:groups(c,manual).entrySet()){
            try(ZipFile zip=group.getKey().zip()){
                for(Skin s:group.getValue()){
                    try{Pixels.read(s,zip,s.meta());}
                    catch(BadInput bad){c.unreadable.add(s);}
                }
            }catch(IOException|RuntimeException bad){c.unreadable.addAll(group.getValue());}
        }
    }
    static Map<Source,List<Skin>> groups(Catalog c,Map<String,String> manual){
        Map<Source,List<Skin>> groups=new LinkedHashMap<>();
        for(var e:manual.entrySet()){
            Skin s=c.resolve(e.getKey(),e.getValue());
            if(s!=null)groups.computeIfAbsent(s.src(),k->new ArrayList<>()).add(s);
        }
        return groups;
    }
    void missing(String path,String id,String reason){
        store.omitted++;
        store.unavailable++;
        report.add("Пропущена замена • "+path+" • "+id+" • "+reason);
    }
    void write(Map<String,String> picks,Sink sink)throws IOException{
        Map<String,String> manual=new LinkedHashMap<>(picks);
        String base=c.equivalent(manual.remove("@base"));
        if(!base.isEmpty()&&!c.bases.containsKey(base))throw new IOException("Основа недоступна. Выберите другой пак");
        for(var e:manual.entrySet())if(c.resolve(e.getKey(),e.getValue())==null)
            missing(e.getKey(),e.getValue(),"Нет источника или текстуры в каталоге");
        for(var group:groups(c,manual).entrySet()){
            ZipFile zip;
            try{zip=group.getKey().zip();}
            catch(IOException|RuntimeException bad){
                for(Skin s:group.getValue()){
                    c.unreadable.add(s);
                    missing(s.path(),s.id(),"Не удалось открыть пак");
                }
                continue;
            }
            try(zip){
                for(Skin s:group.getValue())writeOne(s,zip,true,true,sink);
            }
        }
        store.requested=manual.size();
        store.accepted=accepted.size();
        if(store.unavailable>0)report.add("Доступных замен для сборки "+store.accepted+" из "+store.requested+" • недоступно "+store.unavailable);
        if(base.isEmpty())return;
        boolean nativeBase=!Compatibility.portable(c,base,target);
        if(nativeBase)sink.companions(base,accepted);
        var pack=c.bases.get(base);
        try(ZipFile zip=pack.source.zip()){
            for(Skin skin:pack.members)if(!accepted.containsKey(skin.path()))
                writeOne(skin,zip,false,!nativeBase,sink);
        }
    }
    void writeOne(Skin s,ZipFile zip,boolean manual,boolean donor,Sink sink)throws IOException{
        if(Compatibility.skip(c,s,target)){
            // A valid texture for another version should never be offered for deletion.
            store.omitted++;report.add("Пропуск • "+Compatibility.status(c,s,target)+" • "+s.label()+" • "+s.path());
            return;
        }
        String to=Compatibility.path(s.path(),target);
        if(emitted.contains(to)){store.omitted++;report.add("Повтор • "+to);return;}
        try{sink.texture(s,zip,to,donor);}
        catch(BadInput bad){
            if(manual){
                c.unreadable.add(s);
                missing(s.path(),s.id(),"Ошибка чтения • "+bad.getMessage());
            }else{
                store.broken++;report.add("Ошибка • "+s.label()+" • "+s.path()+" • "+bad.getMessage());
            }
            return;
        }
        c.unreadable.remove(s);
        if(manual)accepted.put(s.path(),s.id());
        emitted.add(to);store.written++;store.outputs.add(to);
    }
    void requireResult()throws IOException{
        if(store.written>0)return;
        java.nio.file.Files.createDirectories(store.dir);
        java.nio.file.Files.write(store.dir.resolve("export.txt"),report);
        throw new IOException(store.unavailable>0?"Нет доступных текстур. Сборка не изменена":
            "Нет подходящих PNG для "+Compatibility.VERSIONS.get(target)+" • см. export.txt");
    }
}
