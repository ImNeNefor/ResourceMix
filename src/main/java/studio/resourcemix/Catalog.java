package studio.resourcemix;


import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.regex.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** No Minecraft calls here. A catalog only contains pointers to data, not decoded images. */
final class Catalog {
    static final int PNG_LIMIT=16<<20, META_LIMIT=256<<10, MAX_ENTRIES=650000;
    static final String OLD_MARK="neformix/generated-v1";
    static final String MARK="resourcemix/generated-v1";
    static final Pattern PATH=Pattern.compile("assets/([a-z0-9._-]+)/textures/([a-z0-9._/-]+)\\.png");
    static final List<String> GROUPS=List.of("Все категории","PvP","Предметы","Блоки","Экипировка","Частицы","Интерфейс","Остальное");
    static final List<String> TOP=List.of("diamond_sword","netherite_sword","ender_pearl","totem_of_undying","golden_apple","enchanted_golden_apple","diamond_axe","mace","end_crystal","bow","crossbow","shield","diamond_pickaxe","iron_sword","golden_sword","stone_sword","wooden_sword","trident","elytra","firework_rocket","wind_charge","experience_bottle","potion","splash_potion","arrow");
    static final Map<String,String> WORDS=new HashMap<>();
    static {
        String[] common={"Алмазный меч","Незеритовый меч","Эндер-жемчуг перл","Тотем бессмертия","Золотое яблоко гэпл гапл","Зачарованное золотое яблоко чарка","Алмазный топор","Булава","Кристалл Энда","Лук","Арбалет","Щит","Алмазная кирка","Железный меч","Золотой меч","Каменный меч","Деревянный меч","Трезубец","Элитры","Фейерверк ракета","Заряд ветра","Пузырёк опыта","Зелье","Взрывное зелье","Стрела"};
        for(int i=0;i<common.length;i++)WORDS.put(TOP.get(i),common[i]);
        WORDS.put("diamond","Алмаз");WORDS.put("emerald","Изумруд");WORDS.put("ender_eye","Око Эндера");
        WORDS.put("netherite_ingot","Незеритовый слиток");WORDS.put("iron_ingot","Железный слиток");
        WORDS.put("gold_ingot","Золотой слиток");WORDS.put("snowball","Снежок");
        WORDS.put("chorus_fruit","Плод хоруса");WORDS.put("cobweb","Паутина");WORDS.put("obsidian","Обсидиан");
        WORDS.put("water_bucket","Ведро воды");WORDS.put("lava_bucket","Ведро лавы");
        WORDS.put("fishing_rod","Удочка");WORDS.put("cooked_beef","Стейк");WORDS.put("bread","Хлеб");
        WORDS.put("enchanted_book","Чародейская книга");WORDS.put("gunpowder","Порох");WORDS.put("tnt","Динамит");
    }
    static int limit(int value,int lo,int hi){return Math.max(lo,Math.min(hi,value));}
    static <K,V> List<Map.Entry<K,V>> reverseEntries(Map<K,V> m){
        var result=new ArrayList<>(m.entrySet()); Collections.reverse(result);return result;
    }
    static String norm(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е').replace('_',' ').replace('-',' ').trim();}
    static String base(String path){return path.substring(path.lastIndexOf('/')+1,path.length()-4);}
    static String name(String id){
        if(WORDS.containsKey(id))return switch(id){case "ender_pearl"->"Эндер-жемчуг";case "golden_apple"->"Золотое яблоко";case "enchanted_golden_apple"->"Зачарованное яблоко";case "firework_rocket"->"Фейерверк";default->WORDS.get(id);};
        return Character.toUpperCase(id.charAt(0))+id.substring(1).replace('_',' ');
    }
    static boolean safe(String s){return !s.startsWith("/") && !s.contains("//") && !s.contains("\\") && !s.contains("/../") && !s.contains("/./") && !s.startsWith("../") && !s.startsWith("./") && !s.contains(":") && s.length()<500;}
    static String canonical(String s){
        int i=s.startsWith("assets/")?0:s.indexOf("/assets/")+1;
        if(!safe(s)||i==0&&!s.startsWith("assets/"))return null;
        String t=s.substring(i).toLowerCase(Locale.ROOT).replace("/textures/items/","/textures/item/").replace("/textures/blocks/","/textures/block/");
        if(t.length()>450||!PATH.matcher(t).matches()||t.endsWith("/.png")||!safe(t))return null;
        if(t.matches("assets/minecraft/textures/models/armor/[a-z_]+_layer_[12](_overlay)?\\.png")){
            t=t.replace("models/armor/",t.contains("_layer_1")?"entity/equipment/humanoid/":"entity/equipment/humanoid_leggings/").replaceFirst("_layer_[12]","").replace("/golden.","/gold.");
        }
        if(t.equals("assets/minecraft/textures/entity/elytra.png"))t="assets/minecraft/textures/entity/equipment/wings/elytra.png";
        return t;
    }
    static byte[] read(InputStream is,int limit)throws IOException{
        if(is==null)throw new IOException("Файл не найден");
        try(is){byte[] data=is.readNBytes(limit+1);if(data.length>limit)throw new IOException("Превышен размер файла");return data;}
    }
    record Source(String id,String label,Path file,Charset charset) {
        ZipFile zip()throws IOException{return charset==null?null:new ZipFile(file.toFile(),charset);}
        byte[] bytes(ZipFile zip,String key,int limit)throws IOException{
            if(file==null)return read(Catalog.class.getResourceAsStream("/"+key),limit);
            if(zip!=null){
                ZipEntry entry=zip.getEntry(key);
                if(entry==null||entry.getSize()>limit)throw new IOException("Обновите каталог • "+label);
                return read(zip.getInputStream(entry),limit);
            }
            Path p=file.resolve(key).normalize();
            if(!p.startsWith(file)||!p.toRealPath().startsWith(file.toRealPath())||!Files.isRegularFile(p,NOFOLLOW_LINKS))throw new IOException("Нет файла • "+label);
            return read(Files.newInputStream(p),limit);
        }
    }
    record Skin(Source src,String path,String key,boolean meta,long size){
        String id(){return src.id;}
        String label(){return src.label;}
        boolean sample(){return id().startsWith("demo/");}
        String token(){return path+"|"+id();}
        byte[] png(ZipFile z)throws IOException{return src.bytes(z,key,PNG_LIMIT);}
        byte[] metadata(ZipFile z)throws IOException{return meta?src.bytes(z,key+".mcmeta",META_LIMIT):null;}
    }
    record Thumb(BufferedImage image,int width,int height,int tint,int frames,String model){
        String tag(){return !model.isEmpty()?model:frames>1?frames+" кадр.":"";}
    }
    static Thumb preview(Catalog c,Skin skin,ZipFile zip)throws IOException{
        Thumb t=decode(skin.png(zip),skin.metadata(zip));
        var model=ItemModel.get(c,skin,zip,null);
        if(!model.geometry()&&!model.complex)return t;
        BufferedImage view=model.geometry()?ShapePreview.render(t.image(),model.json):null;
        String mode=model.complex?"Модель":view==null?"3D · PNG":"3D";
        return new Thumb(view==null?t.image():view,t.width(),t.height(),t.tint(),t.frames(),mode);
    }
    static Thumb decode(byte[] b,byte[] meta)throws IOException{
        if(b.length<24||b[0]!=(byte)137||b[1]!=80||b[2]!=78||b[3]!=71)throw new IOException("Не PNG");
        var r=ImageIO.getImageReadersByFormatName("png").next();
        try(var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(b))){
            r.setInput(in,true,true);
            int w=r.getWidth(0), h=r.getHeight(0);
            if(w<1||h<1||w>8192||h>16384||(long)w*h>16777216L)throw new IOException("Текстура слишком большая");
            var param=r.getDefaultReadParam();
            var frame=Compatibility.frame(meta,w,h);
            param.setSourceRegion(new java.awt.Rectangle(frame.x(),frame.y(),frame.width(),frame.height()));
            int step=(Math.max(frame.width(),frame.height())+255)/256;
            param.setSourceSubsampling(step,step,0,0);
            BufferedImage img=r.read(0,param);
            int red=0,g=0,blue=0,n=0;
            for(int y=0;y<img.getHeight();y+=2)for(int x=0;x<img.getWidth();x+=2){
                int c=img.getRGB(x,y);
                if((c>>>24)<100)continue;
                int a=(c>>>16)&255,d=(c>>>8)&255,e=c&255;
                if(Math.max(a,Math.max(d,e))<105)continue;
                red+=a;g+=d;blue+=e;n++;
            }
            int tint=n==0?0x6982ed:((red/n)<<16)|((g/n)<<8)|(blue/n);
            return new Thumb(img,w,h,tint,frame.count(),"");
        }finally{r.dispose();}
    }
    static final class Item {
        final String path,id;
        final int group,rank;
        String name,search;
        boolean external;
        final LinkedHashMap<String,Skin> skins=new LinkedHashMap<>();
        int coverage; double score;
        volatile Map<String,Integer> copies=Map.of();
        volatile Set<Skin> hidden;
        int copies(Skin s){return copies.getOrDefault(s.id(),1);}
        volatile boolean checking;
        // Byte length is only a shortlist. Confirm repeated PNG and mcmeta contents off-thread.
        Set<Skin> duplicates(Catalog c){
            Set<Skin> result=new HashSet<>();Map<String,Integer> frequencies=new HashMap<>();
            Map<Long,List<Skin>> bySize=new HashMap<>();
            for(Skin s:skins.values())if(s.size>0)bySize.computeIfAbsent(s.size,n->new ArrayList<>()).add(s);
            for(List<Skin> list:bySize.values())if(list.size()>1){
                Map<String,List<Skin>> seen=new HashMap<>();
                for(Skin s:list)try(ZipFile zip=s.src.zip()){
                    var digest=java.security.MessageDigest.getInstance("SHA-256");
                    digest.update(s.png(zip));if(s.meta)digest.update(s.metadata(zip));
                    // Equal sheets with different 3D models must remain separate choices.
                    if(ItemModel.get(c,s,zip,digest).complex)continue;
                    var equal=seen.computeIfAbsent(Base64.getEncoder().encodeToString(digest.digest()),v->new ArrayList<>());
                    if(!equal.isEmpty())result.add(s);
                    equal.add(s);
                }catch(Exception ignored){}
                for(var equal:seen.values())if(equal.size()>1)for(Skin member:equal)frequencies.put(member.id(),equal.size());
            }
            copies=Map.copyOf(frequencies);return Set.copyOf(result);
        }
        Item(String path){
            this.path=path; id=base(path);
            String kind=path.substring(path.indexOf("/textures/")+10);
            group=kind.startsWith("item/")?2:kind.startsWith("block/")?3:kind.startsWith("entity/equipment/")?4:kind.startsWith("particle/")?5:kind.startsWith("gui/")?6:7;
            int x=TOP.indexOf(id);
            rank=group==2&&x>=0?x:100+group;
            name=name(id); index();
        }
        void index(){search=norm(name+" "+WORDS.getOrDefault(id,"")+" "+id+" "+path.substring(7,path.length()-4));}
        boolean match(int g){return g==0||g==group||g==1&&group==2&&(rank<100||id.matches(".*(sword|axe|helmet|leggings|chestplate|boots|potion|bow|arrow|spear|trident).*"));}
        Skin find(String source){return source==null?null:skins.get(source);}
    }
    // One entry per source, independent of all manual replacements.
    final class Pack {
        final Source source;
        int size;
        final ArrayList<Skin> cover=new ArrayList<>(),members=new ArrayList<>();
        Pack(Source source){this.source=source;}
        int priority(Skin s){
            Item it=items.get(s.path());
            if(it.group==2){
                int priority=List.of("diamond_sword","ender_pearl","golden_apple","totem_of_undying","diamond_pickaxe","mace").indexOf(it.id);
                if(priority>=0)return priority;
                return 20+it.rank;
            }
            return 300+it.group;
        }
        void add(Skin skin){
            size++;members.add(skin);
            int i=0;
            while(i<cover.size()&&priority(cover.get(i))<=priority(skin))i++;
            if(i<3){cover.add(i,skin);if(cover.size()>3)cover.remove(cover.size()-1);}
        }
        boolean sample(){return source.id().startsWith("demo/");}
    }
    final Map<String,Compatibility.Format> formats=new HashMap<>();
    void packFormat(Source src,ZipFile z,String key){
        if(!safe(key)||(!key.equals("pack.mcmeta")&&!key.endsWith("/pack.mcmeta")))return;
        if(formats.containsKey(src.id())&&!key.equals("pack.mcmeta"))return;
        try{formats.put(src.id(),Compatibility.format(src.bytes(z,key,META_LIMIT)));}
        catch(IOException e){formats.put(src.id(),new Compatibility.Format(-1,-1));}
    }
    final Map<String,Map<String,String>> companions=new HashMap<>();
    final Map<String,Pack> bases=new LinkedHashMap<>();
    final Map<String,Item> items=new LinkedHashMap<>();
    final List<String> warnings=new ArrayList<>();
    int sources,count,external,seen,embedded,localPacks;
    void add(Source s,String path,String key,boolean meta,long size){
        if(++seen>MAX_ENTRIES)throw new IllegalStateException("Достигнут лимит в 650 000 текстур");
        Item item=items.computeIfAbsent(path,Item::new);
        Skin skin=new Skin(s,item.path,key,meta,size);
        if(!skin.sample())item.external=true;
        if(item.skins.putIfAbsent(s.id,skin)==null){
            count++;
            if(!skin.sample())item.coverage++;
            bases.computeIfAbsent(s.id,id->new Pack(s)).add(skin);
        }
    }

    void builtins()throws IOException{
        Set<String> names=new HashSet<>();
        try(BufferedReader br=new BufferedReader(new InputStreamReader(Catalog.class.getResourceAsStream("/samples/index.tsv"),StandardCharsets.UTF_8))){
            for(String l;(l=br.readLine())!=null;){
                String[] a=l.split("\t");
                String key="samples/"+a[0]+"/"+a[2]+".png";
                add(new Source("demo/"+a[0],a[1],null,null),"assets/minecraft/textures/item/"+a[2]+".png",key,false,0);names.add(a[0]);
            }
        }
        sources+=names.size();
    }
    static ZipFile open(Path p)throws IOException{
        try{return new ZipFile(p.toFile());}
        catch(ZipException|IllegalArgumentException ex){return new ZipFile(p.toFile(),Charset.forName("windows-1251"));}
    }
    void zip(Path file,String id,String name)throws IOException{
        Charset cs=StandardCharsets.UTF_8;
        ZipFile zip;
        try{zip=new ZipFile(file.toFile());}catch(ZipException|IllegalArgumentException e){cs=Charset.forName("windows-1251");zip=new ZipFile(file.toFile(),cs);}
        try(ZipFile z=zip){
            if((z.getEntry(MARK)!=null||z.getEntry(OLD_MARK)!=null)&&id.startsWith("pack/"))return;
            if(z.size()>120000)throw new IOException("Слишком много файлов");
            var src=new Source(id,name,file,cs);
            Enumeration<? extends ZipEntry> it=z.entries();
            boolean found=false;
            while(it.hasMoreElements()){
                ZipEntry e=it.nextElement();
                String key=e.getName();if(!e.isDirectory()&&key.endsWith("pack.mcmeta"))packFormat(src,z,key);
                if(!e.isDirectory()&&e.getSize()<=PNG_LIMIT)Visuals.collect(this,src,key);
                if(key.length()>500||e.isDirectory()||!key.toLowerCase(Locale.ROOT).endsWith(".png"))continue;
                if(e.getSize()>PNG_LIMIT){warnings.add(name+" • PNG >16 МБ • "+key);continue;}
                String path=canonical(key);if(path==null)continue;
                ZipEntry m=z.getEntry(key+".mcmeta");
                add(src,path,key,m!=null,e.getSize());found=true;
            }
            if(found){sources++;external++;if(id.startsWith("lib/"))localPacks++;}else warnings.add(name+" • нет текстур PNG");
        }
    }
    void folder(Path file,String id,String name)throws IOException{
        var src=new Source(id,name,file,null);
        boolean found=false;
        try(var stream=Files.walk(file,18)){
            var it=stream.limit(120000).iterator();
            while(it.hasNext()){
                Path p=it.next();
                if(!Files.isRegularFile(p,NOFOLLOW_LINKS))continue;
                String key=file.relativize(p).toString().replace(File.separatorChar,'/');
                if(key.endsWith("pack.mcmeta"))packFormat(src,null,key);
                Visuals.collect(this,src,key);
                String path=canonical(key);if(path==null)continue;
                if(Files.size(p)>PNG_LIMIT){warnings.add(name+" • PNG >16 МБ • "+key);continue;}
                add(src,path,key,Files.isRegularFile(p.resolveSibling(p.getFileName()+".mcmeta"),NOFOLLOW_LINKS),Files.size(p));found=true;
            }
        }
        if(found){sources++;external++;if(id.startsWith("lib/"))localPacks++;}else warnings.add(name+" • нет текстур PNG");
    }
    static Catalog scan(Path library,Path packs,Consumer<String> progress)throws IOException{
        Catalog c=new Catalog();
        Files.createDirectories(library);Files.createDirectories(packs);
        List<Path> roots=new ArrayList<>(List.of(library,packs));
        Path old=library.getParent().resolveSibling("neformix").resolve("library");
        if(library.getParent().getFileName().toString().equals("resourcemix")&&Files.isDirectory(old,NOFOLLOW_LINKS))roots.add(old);
        for(Path root:roots){
            try(var dir=Files.list(root)){
                for(Path p:dir.sorted().toList()){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    String f=p.getFileName().toString();
                    if(f.startsWith(".")||f.equals(LiveFiles.NAME)&&LiveFiles.owned(p))continue;
                    String name=f.replaceFirst("(?i)\\.zip$","").replaceAll("§.","").replaceAll("[\\p{Cntrl}]","").strip();
                    String id=(root.equals(packs)?"pack/":"lib/")+f;
                    if(root.equals(old)&&c.bases.containsKey(id))continue;
                    progress.accept(name);
                    try{
                        if(Files.isDirectory(p,NOFOLLOW_LINKS))c.folder(p,id,name);
                        else if(Files.isRegularFile(p,NOFOLLOW_LINKS)&&f.toLowerCase(Locale.ROOT).endsWith(".zip"))c.zip(p,id,name);
                    }catch(IOException|IllegalArgumentException|UncheckedIOException e){c.warnings.add(name+" • "+e.getMessage());}
                }
            }
        }
        Shelf.load(c,Catalog.class.getResourceAsStream("/"+Shelf.INDEX));
        c.builtins();

        return c;
    }
    String equivalent(String id){
        if(id==null||id.isEmpty())return "";
        if(bases.containsKey(id))return id;
        String other=id.startsWith("pack/")?"lib/"+id.substring(5):id.startsWith("lib/")?"pack/"+id.substring(4):id;
        return bases.containsKey(other)?other:id;
    }
    // Read failures are tied to exact choices and expire with the catalog.
    final Set<Skin> unreadable=java.util.concurrent.ConcurrentHashMap.newKeySet();
    Skin resolve(String path,String id){
        Skin direct=lookup(path,id);
        if(direct!=null||id==null)return direct;
        if(id.startsWith("pack/"))return lookup(path,"lib/"+id.substring(5));
        if(id.startsWith("lib/"))return lookup(path,"pack/"+id.substring(4));
        return null;
    }
    Skin available(String path,String id){
        Skin s=resolve(path,id);
        return s==null||unreadable.contains(s)?null:s;
    }
    Skin lookup(String path,String source){Item i=items.get(path);return i==null?null:i.find(source);}
}
