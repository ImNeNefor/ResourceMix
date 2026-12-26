package studio.resourcemix;

import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import static java.nio.charset.StandardCharsets.UTF_8;

public class SelfTest {
    static final String sword="assets/minecraft/textures/item/diamond_sword.png";
    static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
    static class Host implements Studio.Host{
        String clip="";
        public void leave(){}
        public String clipboard(){return clip;}
        public void clipboard(String s){clip=s;}
        public void activate(Path p){}
        public boolean active(){return false;}
        public void folder(Path p){}
        public String local(Catalog.Item it){return null;}
    }
    static byte[] bytes(int k)throws Exception{
        BufferedImage im=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        for(int i=1;i<15;i++)im.setRGB(i,15-i,0xff35a200+k);
        var out=new ByteArrayOutputStream();ImageIO.write(im,"png",out);return out.toByteArray();
    }
    static void gen(Path p,int size)throws Exception{
        for(int i=0;i<200;i++){
            Path f=p.resolve("Test-"+String.format("%03d",i)+".zip");
            try(var z=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(f)))){
                z.setLevel(0);byte[] b=bytes(i);
                Storage.entry(z,i%2==0?sword:"Folder/"+sword.replace("/item/","/items/"),b);
                Storage.entry(z,"wrapper/assets/minecraft/textures/item/diamond.png",b);
                if(i<3){
                    Storage.entry(z,"wrapper/assets/minecraft/models/item/diamond_sword.json","{}".getBytes(UTF_8));
                    Storage.entry(z,"wrapper/assets/minecraft/items/diamond_sword.json","{}".getBytes(UTF_8));
                    Storage.entry(z,"wrapper/assets/minecraft/models/item/demo1.json","{}".getBytes(UTF_8));
                }
                Storage.entry(z,"wrapper/assets/minecraft/textures/item/diamond.png.mcmeta","{\"texture\":{\"blur\":false}}".getBytes(UTF_8));
                for(int j=0;j<size-2;j++)Storage.entry(z,"assets/minecraft/textures/item/demo"+j+".png",b);
            }
        }
    }
    static void portability(Path root)throws Exception{
        var store=new Storage(root.resolve("config"),root.resolve("output"));
        Files.createDirectories(store.library);
        String mace=sword.replace("diamond_sword","mace"),armor="assets/minecraft/textures/entity/equipment/humanoid/diamond.png";
        var pack=store.library.resolve("Test-75.zip");String id="lib/Test-75.zip";
        try(var z=new ZipOutputStream(Files.newOutputStream(pack))){
            Storage.entry(z,"pack.mcmeta",Compatibility.metadata(4,"Test").getBytes(UTF_8));
            Storage.entry(z,sword,bytes(11));Storage.entry(z,mace,bytes(5));Storage.entry(z,armor,bytes(4));
            Storage.entry(z,sword.replace("diamond_sword","apple"),new byte[]{0,1});
            Storage.entry(z,sword.replace("diamond_sword","bow"),bytes(6));
            Storage.entry(z,sword.replace("diamond_sword","bow")+".mcmeta","{\"animation\":{\"frames\":[40]}}".getBytes(UTF_8));
            Storage.entry(z,"assets/minecraft/items/diamond_sword.json","{}".getBytes(UTF_8));
        }
        var c=Catalog.scan(store.library,store.packs,t->{});
        ok(c.formats.get(id).low()==75,"metadata read");
        var result=Compatibility.audit(c,store.dir,q->{});
        ok(result.broken()==2,"broken image and frame");
        ok(Compatibility.format("{\"pack\":{\"pack_format\":22,\"supported_formats\":[15,46]}}".getBytes(UTF_8)).low()==15,"pack format range");
        for(int i=0;i<6;i++){
            Path out=store.export(c,Map.of("@base",id),false,i);
            try(var z=new ZipFile(out.toFile())){
                ok(Compatibility.format(z.getInputStream(z.getEntry("pack.mcmeta")).readAllBytes()).low()==Compatibility.FORMAT[i],"format");
                ok(Arrays.equals(bytes(11),z.getInputStream(z.getEntry(sword)).readAllBytes()),"sword transferred");
                ok((z.getEntry(mace)!=null)==(i>=3),"mace skipped before 1.21");
                ok(z.getEntry(i<3?"assets/minecraft/textures/models/armor/diamond_layer_1.png":armor)!=null,"armor mapping");
                ok(store.broken==2,"skip broken png and animation");
                if(i!=4)ok(z.getEntry("assets/minecraft/items/diamond_sword.json")==null,"no wrong model");
            }
        }
        System.out.println("OK: 6 export formats, sword byte-for-byte, armor conversion, mace, broken PNG, invalid animation");
    }
    static void models(Path root)throws Exception{
        var storage=new Storage(root.resolve("cfg"),root.resolve("packs"));
        Files.createDirectories(storage.library);
        var subject="assets/minecraft/textures/item/totem_of_undying.png";
        var key="assets/minecraft/models/item/totem_of_undying.json";
        var tex=bytes(3);
        String json="""
            {"textures":{"part":"minecraft:item/totem_of_undying"},"elements":[
              {"from":[0,0,7],"to":[16,16,9],"faces":{"south":{"uv":[0,0,16,16],"texture":"#part"}}}
            ]}
            """;
        for(int i=0;i<5;i++){
            try(var z=new ZipOutputStream(Files.newOutputStream(storage.library.resolve("m"+i+".zip")))){
                Storage.entry(z,"pack.mcmeta",Compatibility.metadata(1,"test").getBytes(UTF_8));
                Storage.entry(z,subject,tex);
                if(i!=0){
                    String model=i==2?json.replace("16,16,9","13,16,9"):i==4?json.replace("item/totem_of_undying","item/other"):json;
                    Storage.entry(z,key,model.getBytes(UTF_8));
                }
            }
        }
        var c=Catalog.scan(storage.library,storage.packs,t->{});
        var item=c.items.get(subject);
        ok(item.duplicates(c).size()==1,"only identical geometry and png are duplicates");
        var skin=item.find("lib/m1.zip");
        try(var z=skin.src().zip()){
            var preview=Catalog.preview(c,skin,z);
            ok(preview.model().equals("3D")&&preview.image().getWidth()==144,"3D tile");
        }
        for(int i=0;i<6;i++){
            try(var z=new ZipFile(storage.export(c,Map.of("@base","lib/m0.zip",subject,"lib/m1.zip"),false,i).toFile())){
                ok(z.getEntry(key)!=null&&Arrays.equals(tex,z.getInputStream(z.getEntry(subject)).readAllBytes()),"manual geometry and PNG");
            }
            try(var z=new ZipFile(storage.export(c,Map.of("@base","lib/m1.zip",subject,"lib/m0.zip"),false,i).toFile())){
                ok(z.getEntry(key)==null,"flat override drops base geometry");
            }
            try(var z=new ZipFile(storage.export(c,Map.of(subject,"lib/m4.zip"),false,i).toFile())){
                ok(z.getEntry(key)==null,"discard unresolved model");
            }
        }
        var sheet=new BufferedImage(32,736,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<736;y++)for(int x=0;x<32;x++)sheet.setRGB(x,y,0xff000000|y/32+1);
        var output=new ByteArrayOutputStream();ImageIO.write(sheet,"png",output);
        var animated=Catalog.decode(output.toByteArray(),"{\"animation\":{}}".getBytes(UTF_8));
        ok(animated.frames()==23&&animated.image().getHeight()==32,"23 frame totem");
        var offset=Catalog.decode(output.toByteArray(),"{\"animation\":{\"frames\":[{\"index\":5},1,2]}}".getBytes(UTF_8));
        ok(offset.frames()==3&&offset.image().getRGB(1,1)==0xff000006,"explicit first frame");
        var grid=Catalog.decode(output.toByteArray(),"{\"animation\":{\"width\":16,\"height\":32,\"frames\":[5,0]}}".getBytes(UTF_8));
        ok(grid.image().getWidth()==16&&grid.image().getRGB(0,0)==0xff000003,"2D animation sheet");
        var regular=Catalog.decode(output.toByteArray(),"{\"texture\":{\"blur\":true}}".getBytes(UTF_8));
        ok(regular.frames()==0&&regular.image().getHeight()>32,"non-animated metadata");
        System.out.println("OK: 3D selector, duplicate identity, geometry, fallback, animation frame order and 32x736");
    }
    static void compareExport(Storage store,Catalog c,Map<String,String> choice,Path active)throws Exception{
        Path out=store.export(c,choice,false);
        try(ZipFile z=new ZipFile(out.toFile());var paths=Files.walk(active.resolve("assets"))){
            Set<String> missing=new HashSet<>();
            for(Path p:paths.filter(Files::isRegularFile).toList())missing.add(active.relativize(p).toString().replace(File.separatorChar,'/'));
            for(ZipEntry e:Collections.list(z.entries())){
                if(!e.getName().startsWith("assets/"))continue;
                ok(missing.remove(e.getName()),"missing live file "+e.getName());
                try(var in=z.getInputStream(e)){
                    ok(Arrays.equals(Files.readAllBytes(active.resolve(e.getName())),in.readAllBytes()),"wrong live file "+e.getName());
                }
            }
            ok(missing.isEmpty(),"extra live file "+missing);
        }
    }
    static void live(Path root)throws Exception{
        Storage store=new Storage(root.resolve("config"),root.resolve("packs"));
        Files.createDirectories(store.library);
        String base="lib/base.zip",flat="lib/flat.zip",model="assets/minecraft/models/item/diamond_sword.json",
            definition="assets/minecraft/items/diamond_sword.json",pearl=sword.replace("diamond_sword","ender_pearl");
        var meta="{\"animation\":{\"frametime\":3}}".getBytes(UTF_8);
        try(var out=new ZipOutputStream(Files.newOutputStream(store.library.resolve("base.zip")))){
            Storage.entry(out,sword,bytes(7));
            Storage.entry(out,sword+".mcmeta",meta);
            Storage.entry(out,pearl,bytes(8));
            Storage.entry(out,definition,"{}".getBytes(UTF_8));
            Storage.entry(out,model,"{}".getBytes(UTF_8));
            for(int n=0;n<96;n++)Storage.entry(out,"assets/test/textures/demo/"+n+".png",bytes(7));
        }
        try(var out=new ZipOutputStream(Files.newOutputStream(store.library.resolve("flat.zip")))){
            Storage.entry(out,sword,bytes(22));
        }
        var c=Catalog.scan(store.library,store.packs,v->{});
        var initial=Map.of("@base",base);
        var edit=Map.of("@base",base,sword,flat);
        var active=store.export(c,initial,true);
        ok(store.decoded==98&&store.written==98&&Files.isDirectory(active),"initial live folder");
        var index=active.resolve(LiveFiles.INDEX);
        var oldIndex=Files.getLastModifiedTime(index);
        var oldPearl=Files.getLastModifiedTime(active.resolve(pearl));
        store=new Storage(store.dir,store.packs);
        c=Catalog.scan(store.library,store.packs,v->{});
        ok(c.external==2&&!c.bases.containsKey("pack/"+LiveFiles.NAME),"working folder accidentally added to catalog");
        store.export(c,initial,true);
        ok(store.unchanged&&store.decoded==0&&oldIndex.equals(Files.getLastModifiedTime(index)),"no-op across restart");
        for(int i=0;i<3;i++){
            ok(active.equals(store.export(c,edit,true)),"stable folder");
            ok(store.decoded==1&&store.updated==1&&store.deleted==3,"only sword, model, item definition, metadata changed");
            ok(oldPearl.equals(Files.getLastModifiedTime(active.resolve(pearl))),"unchanged asset rewritten");
            ok(!Files.exists(active.resolve(model))&&!Files.exists(active.resolve(definition))&&!Files.exists(active.resolve(sword+".mcmeta")),"stale model or metadata");
            if(i==0)compareExport(store,c,edit,active);
            store.export(c,initial,true);
            ok(store.decoded==1&&store.updated==4&&store.deleted==0,"restore base dependencies");
            ok(Arrays.equals(meta,Files.readAllBytes(active.resolve(sword+".mcmeta"))),"restored animation");
        }
        compareExport(store,c,initial,active);
        Files.delete(active.resolve(pearl));
        store.export(c,initial,true);
        ok(store.updated==1&&store.decoded==1&&Files.isRegularFile(active.resolve(pearl)),"repair missing PNG");
        Files.writeString(active.resolve("user.txt"),"do not touch");
        store.export(c,Map.of(sword,flat),true);
        ok(!Files.exists(active.resolve(pearl))&&Files.readString(active.resolve("user.txt")).equals("do not touch"),"only remove stale owned files");
        Path dir=store.library.resolve("Dynamic"),src=dir.resolve(sword);
        Files.createDirectories(src.getParent());Files.write(src,bytes(5));
        c=Catalog.scan(store.library,store.packs,v->{});
        var dynamic=Map.of(sword,"lib/Dynamic");
        store.export(c,dynamic,true);
        Files.writeString(dir.resolve(sword+".mcmeta"),"{\"animation\":{}}");
        store.export(c,dynamic,true);
        ok(store.updated==1&&Files.exists(active.resolve(sword+".mcmeta")),"new metadata in folder");
        Files.delete(dir.resolve(sword+".mcmeta"));
        store.export(c,dynamic,true);
        ok(store.updated==0&&store.deleted==1,"drop sidecar without rewriting sheet");
        Files.write(src,new byte[]{4,2});
        try{store.export(c,dynamic,true);throw new AssertionError("corrupt replacement accepted");}catch(IOException expected){}
        ok(Arrays.equals(bytes(5),Files.readAllBytes(active.resolve(sword))),"bad source preserves active sword");
        Files.write(src,bytes(42));store.export(c,dynamic,true);
        ok(Arrays.equals(bytes(42),Files.readAllBytes(active.resolve(sword))),"refresh after source change");
        var crash=new LiveFiles(store.packs);
        var tmp=crash.stage(sword,bytes(99));
        Files.writeString(crash.work.resolve("plan"),Storage.JSON.toJson(List.of(new LiveFiles.Step(sword,true,true))));
        Files.move(active.resolve(sword),crash.work.resolve("old-0"));Files.move(tmp,active.resolve(sword));
        crash.channel.close();
        LiveFiles.recoverOnBoot(store.packs);
        ok(!Files.exists(crash.work)&&Arrays.equals(bytes(42),Files.readAllBytes(active.resolve(sword))),"journal recovery");
        for(String name:List.of("ResourceMix-live-11.zip","ResourceMix-live-12.zip","ResourceMix-live-13.zip","NeforMix-live-14.zip","ResourceMix-123.zip")){
            try(var out=new ZipOutputStream(Files.newOutputStream(store.packs.resolve(name)))){
                Storage.entry(out,"pack.mcmeta","{}".getBytes(UTF_8));
                Storage.entry(out,name.startsWith("Nefor")?Catalog.OLD_MARK:Catalog.MARK,(name.contains("-13.")?"export":"live").getBytes(UTF_8));
            }
        }
        LiveFiles.clean(store.packs,Set.of("file/ResourceMix-live-12.zip"));
        for(String name:List.of("ResourceMix-live-12.zip","ResourceMix-live-13.zip","ResourceMix-123.zip",LiveFiles.NAME))
            ok(Files.exists(store.packs.resolve(name)),"preserve "+name);
        for(String name:List.of("ResourceMix-live-11.zip","NeforMix-live-14.zip"))
            ok(!Files.exists(store.packs.resolve(name)),"clean "+name);
        var userDir=root.resolve("custom");
        Files.createDirectories(userDir.resolve(LiveFiles.NAME));
        try(var ignored=new LiveFiles(userDir)){throw new AssertionError("foreign folder claimed");}catch(IOException expected){}
        System.out.println("OK: incremental, undo, no-op after restart, models, metadata, full export equivalence, refresh, recovery, selective cleanup");
    }

    static void missing(Path root)throws Exception{
        Storage st=new Storage(root.resolve("config"),root.resolve("packs"));
        Files.createDirectories(st.library);
        String pearl=sword.replace("diamond_sword","ender_pearl"),apple=sword.replace("diamond_sword","golden_apple");
        String bow=sword.replace("diamond_sword","bow"),arrow=sword.replace("diamond_sword","arrow");
        String model="assets/minecraft/models/item/diamond_sword.json",definition="assets/minecraft/items/diamond_sword.json";
        Path base=st.library.resolve("base.zip"),good=st.library.resolve("good.zip"),late=st.library.resolve("late.zip");
        byte[] meta="{\"animation\":{\"frametime\":3}}".getBytes(UTF_8);
        try(var z=new ZipOutputStream(Files.newOutputStream(base))){
            Storage.entry(z,sword,bytes(1));Storage.entry(z,apple,bytes(2));Storage.entry(z,pearl,bytes(3));
            Storage.entry(z,sword+".mcmeta",meta);Storage.entry(z,model,"{}".getBytes(UTF_8));Storage.entry(z,definition,"{}".getBytes(UTF_8));
        }
        try(var z=new ZipOutputStream(Files.newOutputStream(good))){
            Storage.entry(z,pearl,bytes(77));Storage.entry(z,apple,new byte[]{1,2,3});
            Storage.entry(z,arrow,bytes(5));Storage.entry(z,arrow+".mcmeta","{\"animation\":{\"frames\":[999]}}".getBytes(UTF_8));
        }
        try(var z=new ZipOutputStream(Files.newOutputStream(late))){
            Storage.entry(z,sword,bytes(9));Storage.entry(z,bow,bytes(4));
        }
        var c=Catalog.scan(st.library,st.packs,x->{});
        Map<String,String> recipe=new LinkedHashMap<>(Map.of("@base","lib/base.zip",pearl,"pack/good.zip",apple,"lib/good.zip",
            sword,"lib/late.zip",bow,"lib/ghost.zip",arrow,"lib/good.zip"));
        var before=new LinkedHashMap<>(recipe);
        MixPlan.checkSaved(c,recipe);
        ok(c.available(apple,"lib/good.zip")==null&&c.available(arrow,"lib/good.zip")==null,"bad image or metadata offered for cleanup");
        ok(c.available(pearl,"pack/good.zip")!=null,"alias from resourcepacks to library");
        var active=st.export(c,recipe,true);
        ok(st.unavailable==3&&st.accepted==2&&st.requested==5,"partial mix");
        ok(Arrays.equals(Files.readAllBytes(active.resolve(sword)),bytes(9))&&!Files.exists(active.resolve(model)),"valid manual takes priority");
        Files.move(late,root.resolve("away.zip"));
        st.export(c,recipe,true);
        ok(st.unavailable==4&&st.accepted==1&&st.written==3,"ZIP deleted after scan");
        ok(Arrays.equals(Files.readAllBytes(active.resolve(sword)),bytes(1))&&Files.exists(active.resolve(model))
                &&Files.exists(active.resolve(definition))&&Arrays.equals(meta,Files.readAllBytes(active.resolve(sword+".mcmeta"))),"restore full base");
        ok(Arrays.equals(Files.readAllBytes(active.resolve(pearl)),bytes(77))&&Arrays.equals(Files.readAllBytes(active.resolve(apple)),bytes(2)),"healthy sibling and fallback");
        ok(!Files.exists(active.resolve(bow))&&!Files.exists(active.resolve(arrow)),"leave lower packs in effect");
        compareExport(st,c,recipe,active);
        for(int target=0;target<6;target++){
            try(var z=new ZipFile(st.export(c,recipe,false,target).toFile())){
                ok(st.unavailable==4&&st.written==3,"partial multi-version ZIP");
                ok(Arrays.equals(z.getInputStream(z.getEntry(pearl)).readAllBytes(),bytes(77))&&z.getEntry(bow)==null,"valid partial export");
            }
        }
        ok(recipe.equals(before),"no mutation of selection");
        ok(Storage.parse(Storage.code(recipe),c).containsKey(bow),"partially portable sharing code");
        var noBase=Map.of(pearl,"lib/good.zip",bow,"pack/missing.zip");
        st.export(c,noBase,true);
        ok(st.written==1&&st.unavailable==1&&Files.exists(active.resolve(pearl))&&!Files.exists(active.resolve(sword)),"no base, partial");
        var index=Files.readAllBytes(active.resolve(LiveFiles.INDEX));
        for(boolean live:List.of(false,true)){
            try{
                st.export(c,Map.of(bow,"lib/ghost.zip"),live);
                throw new AssertionError("empty output should not replace active pack");
            }catch(IOException expected){}
        }
        ok(Arrays.equals(index,Files.readAllBytes(active.resolve(LiveFiles.INDEX))),"all missing preserves previous pack");
        Files.move(root.resolve("away.zip"),late);
        var fresh=Catalog.scan(st.library,st.packs,x->{});
        MixPlan.checkSaved(fresh,recipe);
        st.export(fresh,recipe,true);
        ok(st.unavailable==3&&st.accepted==2,"restored on refresh");
        Studio.last=null;Studio.cache=fresh;
        Studio studio=new Studio(st,new Host());
        studio.restore(recipe);
        var original=studio.mix();
        studio.state.stars.add(pearl);studio.state.presets.put("safe",new LinkedHashMap<>(original));
        var canvas=new Canvas(studio);
        for(int[] wh:new int[][]{{854,480},{1440,900},{1920,1080}}){
            canvas.paint(wh[0],wh[1]);
            var action=canvas.hits.stream().filter(h->h.id().equals("removeUnavailable")).findFirst().orElseThrow();
            ok(!canvas.regions.get("chosen").intersects(action.rect())&&action.rect().width>180,"unobstructed cleanup");
            canvas.click((int)action.rect().getCenterX(),(int)action.rect().getCenterY(),0);
            ok(studio.state.selected.size()==2&&studio.state.selected.containsKey(pearl)&&studio.state.selected.containsKey(sword),"remove only unavailable");
            ok(studio.state.base.equals("lib/base.zip")&&studio.state.presets.get("safe").equals(original)&&studio.state.stars.contains(pearl),"preserve preset, base, favorites");
            canvas.paint(wh[0],wh[1]);ok(canvas.hits.stream().noneMatch(h->h.id().equals("removeUnavailable")),"hide cleanup");
            studio.undo();ok(studio.mix().equals(original)&&studio.missingCount()==3,"one-step undo");
        }
        studio.cleanup();Studio.last=null;Studio.cache=null;
        System.out.println("OK: absent and stale ZIP, bad PNG/metadata, sibling recovery, models, 6 ZIP targets, no base, all missing, F5, one-click cleanup and undo");
    }

    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("resourcemix-test-");
        try{
            missing(root.resolve("missing"));
            live(root.resolve("incremental"));
            models(root.resolve("models"));
            portability(root.resolve("portability"));
            Storage storage=new Storage(root.resolve("config"),root.resolve("packs"));
            Files.createDirectories(storage.library);
            int size=args.length>0?Integer.parseInt(args[0]):50;
            gen(storage.library,size);
            Files.writeString(storage.library.resolve("bad.zip"),"bad data");
            Path folder=storage.packs.resolve("folder").resolve("assets/minecraft/textures/block/stone.png");
            Files.createDirectories(folder.getParent());Files.write(folder,bytes(19));
            long start=System.nanoTime();
            var c=Catalog.scan(storage.library,storage.packs,s->{});
            System.out.printf(Locale.ROOT,"scan %d packs / %d png = %.2fs%n",c.external,c.count,(System.nanoTime()-start)/1e9);
            ok(c.external==201&&c.warnings.size()==1,"scan");
            ok(c.count==200*size+361,"count");
            ok(c.items.get(sword).skins.size()==220,"swords");
            ok(Catalog.canonical("../../assets/minecraft/textures/item/bad.png")==null,"unsafe paths");
            Studio.cache=c;Studio m=new Studio(storage,new Host());
            ok(m.choosing&&m.packList.size()==221,"show base first");
            m.focus="baseSearch";m.change("test 126");ok(m.packList.size()==1,"search bases");m.setBase("");
            ok(!m.choosing&&m.state.baseChosen,"skip base");
            m.focus="q";m.change("мечи");ok(m.items.size()==3,"Russian search");
            m.change("diamond sword");ok(m.items.size()==1,"English search");
            m.change("vtx");ok(m.items.size()==3,"wrong keyboard layout");
            m.change("minecraft:diamond_sword");
            var fav=m.options.get(127);
            m.pin(fav);ok(m.options.get(0).equals(fav),"pinned");
            m.pick(fav);m.focus="pack";m.change("test 127");ok(m.options.size()==1,"search pack");
            m.change("");m.focus="q";m.change("алмаз");m.onlyItems=true;m.refresh(true);ok(m.items.size()==1,"favorite filter");
            m.state.hideSamples=true;m.refresh(true);ok(m.options.size()==200,"hide samples");
            m.onlyItems=false;m.change("diamond");m.item(c.items.get(sword.replace("diamond_sword","diamond")));m.pick(m.options.get(5));
            m.preset="Сборка";m.savePreset();ok(m.state.presets.size()==1,"preset");
            m.share();var picks=Storage.parse(m.host.clipboard(),c);ok(picks.equals(m.state.selected),"code");
            m.remove(sword);m.undo();ok(picks.equals(m.state.selected),"undo");
            storage.save(Storage.JSON.toJson(m.state));var state=storage.load();
            ok(state.selected.equals(picks)&&state.stars.contains(fav.token()),"persistence");
            Path out=storage.export(c,picks,false);
            try(var z=new ZipFile(out.toFile())){
                ok(z.size()==6,"zip");
                ok("export".equals(new String(z.getInputStream(z.getEntry(Catalog.MARK)).readAllBytes(),UTF_8)),"generated export marker");
                ok(Arrays.equals(bytes(127),z.getInputStream(z.getEntry(sword)).readAllBytes()),"exact PNG");
                ok(z.getEntry(sword.replace("diamond_sword","diamond")+".mcmeta")!=null,"mcmeta");
                ok(z.getEntry("pack.mcmeta")!=null,"pack metadata");
            }
            String firstBase="lib/Test-001.zip",secondBase="lib/Test-002.zip";
            m.setBase(firstBase);m.setBase(secondBase);ok(m.state.selected.equals(picks),"switch keeps overrides");
            m.undo();ok(m.state.base.equals(firstBase)&&m.state.selected.equals(picks),"undo switch");
            m.setBase(secondBase);
            var withBase=m.mix();
            m.share();ok(Storage.parse(m.host.clipboard(),c).equals(withBase),"base in code");
            m.preset="Вторая";m.savePreset();m.setBase(firstBase);m.use(m.state.presets.get("Вторая"));ok(m.mix().equals(withBase),"base in preset");
            Path mix=storage.export(c,withBase,false);
            try(var z=new ZipFile(mix.toFile())){
                ok(Arrays.equals(bytes(127),z.getInputStream(z.getEntry(sword)).readAllBytes()),"overlay on second base");
                String path=sword.replace("diamond_sword","demo1");
                ok(Arrays.equals(bytes(2),z.getInputStream(z.getEntry(path)).readAllBytes()),"new base contents");
                ok(z.getEntry("assets/minecraft/items/diamond_sword.json")==null,"manual overrides custom base item model");
                ok(z.getEntry("assets/minecraft/models/item/diamond_sword.json")==null,"manual overrides base model");
                ok(z.getEntry("assets/minecraft/models/item/demo1.json")!=null,"companion resources");
            }
            m.remove(sword);ok(m.effective(c.items.get(sword)).id().equals(secondBase),"reset to inherited");
            m.undo();
            m.use(Map.of("@base",firstBase));ok(!m.empty()&&m.state.selected.isEmpty(),"base-only mix");
            Path baseOnly=storage.export(c,m.mix(),false);
            try(var z=new ZipFile(baseOnly.toFile())){
                ok(Arrays.equals(bytes(1),z.getInputStream(z.getEntry(sword)).readAllBytes()),"base only");
                ok(z.getEntry("assets/minecraft/items/diamond_sword.json")!=null,"base preserves its own model");
            }
            m.setBase("");m.q="";m.state.stars.clear();m.state.used.clear();
            Usage.sample(0,"minecraft:demo1",true);Usage.sample(0,"minecraft:demo1",true);
            m.state.sort=0;m.refresh(true);ok(m.items.get(0).id.equals("demo1"),"hand frequency");
            m.state.sort=1;m.refresh(true);ok(m.items.get(0).coverage==200,"pack popularity");
            m.pin(fav);ok(m.items.get(0).path.equals(sword),"favorite on top");
            m.state.sort=0;
            var dedup=new Catalog();
            dedup.zip(storage.library.resolve("Test-003.zip"),"lib/a.zip","a");
            dedup.zip(storage.library.resolve("Test-004.zip"),"lib/b.zip","b");
            dedup.zip(storage.library.resolve("Test-004.zip"),"lib/c.zip","c");
            var repeated=dedup.items.get(sword);
            ok(repeated.duplicates(dedup).size()==1&&repeated.copies(repeated.find("lib/b.zip"))==2,"same texture across packs");
            for(int i=0;i<5;i++)m.authorTap();ok(m.modal.equals("author"),"hidden author");
            m.popup("");
            Path jar=Path.of(Catalog.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            var sample=new Catalog();
            sample.zip(storage.library.resolve("Test-001.zip"),"lib/Test-001.zip","Test-001");
            sample.zip(storage.library.resolve("Test-002.zip"),"lib/Test-002.zip","Test-002");
            var bundle=Shelf.build(sample,jar,root.resolve("dist"),v->{});
            try(var z=new ZipFile(bundle.toFile())){
                var bundled=new Catalog();
                Shelf.load(bundled,z.getInputStream(z.getEntry(Shelf.INDEX)));
                ok(bundled.companions.get(firstBase).size()==3,"embedded companions");
                ok(bundled.embedded==2&&bundled.count==size*2,"embedded pack count");
                var first=bundled.items.get(sword).find("lib/Test-001.zip");
                ok(Arrays.equals(bytes(1),z.getInputStream(z.getEntry(first.key())).readAllBytes()),"embedded png");
                ok(z.getEntry("studio.json")==null,"personal settings excluded");
            }
            var view=new Canvas(m);m.q="";m.group=0;m.refresh(true);m.item(c.items.get(sword));
            for(int[] wh:new int[][]{{854,480},{1440,900},{1920,1080},{1280,720},{1024,768},{960,540}}){
                for(String modal:new String[]{"","library","presets","category","reset","bundle","author","order","export","binding"}){
                    m.popup(modal);view.paint(wh[0],wh[1]);
                    for(Canvas.Hit hit:view.hits)ok(hit.rect().x>=0&&hit.rect().getMaxX()<=view.W+1&&hit.rect().y>=0&&hit.rect().getMaxY()<=view.H+1,hit.id()+" bounds");
                }
            }
            m.popup("");view.paint(1440,900);
            view.wheel(view.cx+5,300,1);ok(m.vs==view.cols,"scroll row");
            m.cleanup();Studio.IO.shutdown();Studio.IMAGES.shutdown();
            Studio.IO.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS);
            Studio.IMAGES.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS);
            System.out.println("OK: import, wrapped ZIP, malformed ZIP, folders, aliases, favorites, filters, codes, undo, presets, exports, UI, first launch, base swaps, manual overlays, held items, popularity, shelf dependencies, credits.");
        }finally{
            try(var walk=Files.walk(root)){for(Path p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
    }
}
