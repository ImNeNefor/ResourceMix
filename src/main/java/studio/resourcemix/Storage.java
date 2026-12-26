package studio.resourcemix;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class Storage {
    static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    static final class State{
        LinkedHashMap<String,String> selected=new LinkedHashMap<>();
        LinkedHashSet<String> stars=new LinkedHashSet<>();
        LinkedHashMap<String,LinkedHashMap<String,String>> presets=new LinkedHashMap<>();
        boolean hideSamples,baseChosen;
        String base="";
        int sort,scale=1;
        LinkedHashMap<String,Integer> used=new LinkedHashMap<>();
        String current="assets/minecraft/textures/item/diamond_sword.png";
        boolean valid(){return base!=null&&used!=null&&sort>=0&&sort<3&&scale>=0&&scale<=2&&selected!=null&&stars!=null&&presets!=null&&!selected.containsValue(null)&&!stars.contains(null)&&presets.values().stream().allMatch(m->m!=null&&!m.containsValue(null));}
    }
    final Path dir,library,packs,save;
    Storage(Path dir,Path packs){
        this.dir=dir;this.packs=packs;library=dir.resolve("library");save=dir.resolve("studio.json");
    }
    State load()throws IOException{
        Files.createDirectories(dir);
        Path old=dir.resolveSibling("neformix").resolve("studio.json");
        if(!Files.exists(save)&&dir.endsWith("resourcemix")&&Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS))Files.copy(old,save);
        if(!Files.exists(save))return new State();
        try{
            State s=JSON.fromJson(Files.readString(save),State.class);
            if(s!=null&&s.valid())return s;
        }catch(JsonParseException|NullPointerException ignored){}
        Files.move(save,dir.resolve("studio-damaged-"+System.currentTimeMillis()+".json"));
        throw new IOException("Повреждённые настройки сохранены отдельно");
    }
    void save(String data)throws IOException{
        Files.createDirectories(dir);
        Path tmp=Files.createTempFile(dir,"save",".tmp");
        try{
            Files.writeString(tmp,data);
            try{Files.move(tmp,save,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,save,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    static String code(Map<String,String> picks)throws IOException{
        var buf=new ByteArrayOutputStream();
        try(var stream=new GZIPOutputStream(buf)){stream.write(JSON.toJson(picks).getBytes(StandardCharsets.UTF_8));}
        return "RM2."+Base64.getUrlEncoder().withoutPadding().encodeToString(buf.toByteArray());
    }
    static LinkedHashMap<String,String> parse(String text,Catalog cat)throws IOException{
        if((!text.startsWith("RM2.")&&!text.startsWith("NM1."))||text.length()>1500000)throw new IOException("Скопируйте код сборки в буфер");
        var data=Catalog.read(new GZIPInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(text.substring(4)))),4<<20);
        JsonObject obj=new JsonParser().parse(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
        var out=new LinkedHashMap<String,String>();
        int missing=0;
        for(var e:obj.entrySet()){
            String path=e.getKey(),id=e.getValue().getAsString();
            if(path.equals("@base")){
                id=cat.equivalent(id);
                if(!cat.bases.containsKey(id))throw new IOException("Добавьте пак основы в библиотеку");
                out.put(path,id);continue;
            }
            var found=cat.resolve(path,id);
            if(found==null){
                if(!path.equals(Catalog.canonical(path))||id.length()>320||
                   !(id.startsWith("lib/")||id.startsWith("pack/")||id.startsWith("demo/")))
                    throw new IOException("Некорректная замена в коде");
                missing++;
            }else id=found.id();
            out.put(path,id);
        }
        if(missing>0&&missing==out.size())throw new IOException("Нет доступных замен. Добавьте исходные паки");
        if(out.isEmpty())throw new IOException("Пустая сборка");
        return out;
    }
    static void entry(ZipOutputStream zip,String key,byte[] bytes)throws IOException{
        zip.putNextEntry(new ZipEntry(key));zip.write(bytes);zip.closeEntry();
    }
    Path export(Catalog cat,Map<String,String> picks,boolean live)throws IOException{
        return export(cat,picks,live,Compatibility.HERE);
    }
    final List<String> outputs=new ArrayList<>(),delta=new ArrayList<>();
    volatile int written,omitted,broken,unavailable;
    int accepted,requested;
    String selectionResult(){
        return "Применено замен "+accepted+" из "+requested+"    •    Недоступно "+unavailable;
    }
    boolean unchanged;
    int updated,deleted,decoded;
    List<String> liveReport=List.of();
    Path export(Catalog cat,Map<String,String> picks,boolean live,int targetVersion)throws IOException{
        if(live&&targetVersion!=Compatibility.HERE)throw new IOException("Выберите версию текущей игры");
        unavailable=0;
        if(live)return LivePack.apply(this,cat,picks);
        outputs.clear();written=omitted=broken=0;
        var report=new ArrayList<String>();
        report.add("Resource Mix  •  Minecraft "+Compatibility.VERSIONS.get(targetVersion));
        if(picks.isEmpty())throw new IOException("Сначала выберите текстуру");
        Files.createDirectories(packs);
        MixPlan plan=new MixPlan(cat,this,report,targetVersion);
        Path tmp=Files.createTempFile(packs,".resourcemix-",".part");
        String label="Resource Mix • "+Compatibility.VERSIONS.get(targetVersion);
        try{
            try(ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))){
                out.setLevel(1);
                String mcmeta=Compatibility.metadata(targetVersion,label);
                entry(out,"pack.mcmeta",mcmeta.getBytes(StandardCharsets.UTF_8));
                entry(out,Catalog.MARK,"export".getBytes(StandardCharsets.UTF_8));
                entry(out,"pack.png",Catalog.read(Storage.class.getResourceAsStream("/assets/resourcemix/icon.png"),262144));
                plan.write(picks,new MixPlan.Sink(){
                    long bytes;
                    public void companions(String base,Map<String,String> accepted)throws IOException{
                        bytes=Visuals.copy(cat,base,accepted,out,bytes);
                    }
                    public void texture(Catalog.Skin skin,ZipFile zip,String to,boolean donor)throws IOException{
                        boolean hasMeta;
                        try{hasMeta=skin.src().file()==null?skin.meta():!LivePack.source(skin.src(),zip,skin.key()+".mcmeta").equals("-");}
                        catch(IOException|RuntimeException bad){throw new MixPlan.BadInput(bad);}
                        var pixels=MixPlan.Pixels.read(skin,zip,hasMeta);
                        byte[] b=pixels.png(),meta=pixels.meta();
                        if((bytes+=b.length+(meta==null?0:meta.length))>1024L*1024*1024)throw new IOException("Сборка больше 1 ГБ");
                        entry(out,to,b);
                        if(meta!=null)entry(out,to+".mcmeta",meta);
                        if(donor)bytes=ItemModel.write(cat,skin,zip,out,bytes,report);
                        report.add((Compatibility.known(skin.path(),targetVersion)?"PNG OK":"Свой путь")+" • "+skin.label()+" • "+to);
                    }
                });
            }
            Files.createDirectories(dir);
            report.add("Записано "+written+" • пропущено "+omitted+" • повреждено "+broken);
            plan.requireResult();
            String stem="ResourceMix-"+Compatibility.VERSIONS.get(targetVersion)+"-"+System.currentTimeMillis();
            Path target;
            for(int i=0;;i++){
                target=packs.resolve(stem+(i==0?"":"-"+i)+".zip");
                try{Files.move(tmp,target);break;}catch(FileAlreadyExistsException collision){if(i>=1000)throw collision;}
            }
            report.set(0,report.get(0)+"   •   "+target.getFileName());
            Files.write(dir.resolve("export.txt"),report);
            return target;
        }finally{Files.deleteIfExists(tmp);}
    }
    void copyPacks(List<Path> files)throws IOException{
        Files.createDirectories(library);
        int n=0;
        for(Path p:files){
            if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||!p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))continue;
            Path dest=library.resolve(p.getFileName());
            if(!Files.exists(dest)){
                try(var z=Catalog.open(p)){if(z.size()==0)continue;}
                Path partial=Files.createTempFile(library,".import",".part");
                try{
                    Files.copy(p,partial,StandardCopyOption.REPLACE_EXISTING);
                    Files.move(partial,dest);n++;
                }finally{Files.deleteIfExists(partial);}
            }
        }
        if(n==0)throw new IOException("Новых ZIP нет. Проверьте имена файлов");
    }
}
