package studio.resourcemix;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;
import static studio.resourcemix.Catalog.*;

final class Compatibility {
    static final List<String> VERSIONS=List.of("1.16.5","1.20.1","1.20.4","1.21.4","1.21.11","26.3");
    static final int[] FORMAT={6,15,22,46,75,97};
    static final String ROOT="assets/minecraft/textures/";
    static final Map<String,Integer> PATHS=new HashMap<>();
    static final int HERE;
    static {
        try(var stream=Compatibility.class.getResourceAsStream("/target.txt");
            var rows=new BufferedReader(new InputStreamReader(Compatibility.class.getResourceAsStream("/texture-paths.tsv"),StandardCharsets.UTF_8))){
            HERE=VERSIONS.indexOf(new String(stream.readAllBytes(),StandardCharsets.UTF_8).trim());
            if(HERE<0)throw new IOException("Unknown target");
            for(String line;(line=rows.readLine())!=null;){
                int tab=line.indexOf('\t');PATHS.put(ROOT+line.substring(tab+1),Integer.parseInt(line.substring(0,tab)));
            }
        }catch(IOException ex){throw new ExceptionInInitializerError(ex);}
    }
    static String version(){return VERSIONS.get(HERE);}
    static String metadata(int t,String label){
        var pack=new JsonObject();pack.addProperty("description",label);pack.addProperty("pack_format",FORMAT[t]);
        if(t>=4){
            var arr=new JsonArray();arr.add(FORMAT[t]);arr.add(t==5?1:0);
            pack.add("min_format",arr);pack.add("max_format",arr);
        }
        var root=new JsonObject();root.add("pack",pack);return root.toString();
    }
    static int number(JsonElement e){
        if(e==null||e.isJsonNull())return 0;
        return (e.isJsonArray()?e.getAsJsonArray().get(0):e).getAsInt();
    }
    record Format(int low,int high){
        String label(int t){
            if(low<0)return "Ошибка pack.mcmeta";
            if(low==0)return "Без версии";
            String kind=low>FORMAT[t]?"Новее":high<FORMAT[t]?"Старее":"Подходит";
            return kind+" · "+low+(low==high?"":"–"+high);
        }
        boolean different(int t){return low>0&&(low>FORMAT[t]||high<FORMAT[t]);}
    }
    static Format format(byte[] data){
        try{
            var p=new JsonParser().parse(new String(data,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("pack");
            int l=number(p.get("pack_format")),h=l;
            if(p.has("supported_formats")){
                var f=p.get("supported_formats");
                if(f.isJsonArray()){l=number(f);h=number(f.getAsJsonArray().get(1));}
                else if(f.isJsonObject()){l=number(f.getAsJsonObject().get("min_inclusive"));h=number(f.getAsJsonObject().get("max_inclusive"));}
                else h=l=number(f);
            }
            if(p.has("min_format"))l=number(p.get("min_format"));
            if(p.has("max_format"))h=number(p.get("max_format"));
            return l>0&&h>=l?new Format(l,h):new Format(-1,-1);
        }catch(Exception ex){return new Format(-1,-1);}
    }
    static final Format UNKNOWN=new Format(0,0);
    static String path(String p,int t){
        if(t>=3||!p.startsWith(ROOT+"entity/equipment/"))return p;
        String key=p.substring((ROOT+"entity/equipment/").length());
        if(key.equals("wings/elytra.png"))return ROOT+"entity/elytra.png";
        if(key.startsWith("humanoid/")||key.startsWith("humanoid_leggings/")){
            String stem=base(p);boolean overlay=stem.endsWith("_overlay");
            return ROOT+"models/armor/"+stem.replaceFirst("_overlay$","")+"_layer_"+(key.startsWith("humanoid/")?1:2)+(overlay?"_overlay":"")+".png";
        }
        return p;
    }
    static boolean known(String p,int t){return (PATHS.getOrDefault(path(p,t),0)&(1<<t))!=0;}
    static boolean absent(String p,int t){return !known(p,t)&&(PATHS.containsKey(p)||PATHS.containsKey(path(p,0)));}
    static boolean portable(Catalog c,String id,int t){
        return t!=HERE||c.formats.getOrDefault(id,UNKNOWN).different(t);
    }
    static boolean skip(Catalog c,Skin s,int t){
        return !known(s.path(),t)&&(portable(c,s.id(),t)||absent(s.path(),t));
    }
    static String status(Catalog c,Skin s,int t){
        if(skip(c,s,t))return absent(s.path(),t)?"Нет в "+VERSIONS.get(t):"Вне ванили";
        if(!known(s.path(),t))return "Свой путь";
        return !path(s.path(),t).equals(s.path())?"Перенос":s.sample()?"Тема":c.formats.getOrDefault(s.id(),UNKNOWN).label(t);
    }
    record Frame(int x,int y,int width,int height,int count){}
    static void check(byte[] image,byte[] metadata)throws IOException{
        Thumb thumb=decode(image,null);
        frame(metadata,thumb.width(),thumb.height());
    }
    static Frame frame(byte[] metadata,int width,int height)throws IOException{
        if(metadata==null)return new Frame(0,0,width,height,0);
        try{
            var meta=new JsonParser().parse(new String(metadata,StandardCharsets.UTF_8)).getAsJsonObject();
            if(meta.has("animation")){
                var a=meta.getAsJsonObject("animation");
                int w=a.has("width")?a.get("width").getAsInt():a.has("height")?width:Math.min(width,height);
                int h=a.has("height")?a.get("height").getAsInt():a.has("width")?height:w;
                if(w<=0||h<=0||width%w!=0||height%h!=0||a.has("frametime")&&a.get("frametime").getAsInt()<=0)throw new IOException("Размер или время кадра");
                int count=0,first=0;
                if(a.has("frames"))for(var f:a.getAsJsonArray("frames")){
                    int i=f.isJsonObject()?f.getAsJsonObject().get("index").getAsInt():f.getAsInt();
                    if(count++==0)first=i;
                    if(i<0||i>=(width/w)*(height/h))throw new IOException("Номер кадра вне PNG");
                    if(f.isJsonObject()&&f.getAsJsonObject().has("time")&&f.getAsJsonObject().get("time").getAsInt()<1)throw new IOException("Время кадра");
                }
                int columns=width/w;
                return new Frame(first%columns*w,first/columns*h,w,h,count==0?columns*(height/h):count);
            }
            return new Frame(0,0,width,height,0);
        }catch(RuntimeException|StackOverflowError ex){throw new IOException("Повреждён .png.mcmeta");}
    }
    record Result(int ready,int omitted,int broken,int custom,Path log){}
    static Result audit(Catalog c,Path dir,Consumer<String> progress)throws IOException{
        int ready=0,omitted=0,broken=0,custom=0,n=0;
        var log=dir.resolve("textures.txt");
        var grouped=new LinkedHashMap<Source,List<Skin>>();
        for(var it:c.items.values())for(var s:it.skins.values())if(!s.sample())grouped.computeIfAbsent(s.src(),x->new ArrayList<>()).add(s);
        try(var writer=Files.newBufferedWriter(log)){
            writer.write("Resource Mix  •  Minecraft "+version()+"\nПроверка PNG, анимаций и путей. Отрисовка сложных моделей и правила сторонних модов не проверяются.\n");
            for(String w:c.warnings)writer.write("Пропущено при чтении: "+w+"\n");
            for(var e:grouped.entrySet()){
                Source src=e.getKey();progress.accept((++n)+" / "+grouped.size()+"   "+src.label());
                writer.write("\n"+src.label()+"    "+c.formats.getOrDefault(src.id(),UNKNOWN).label(HERE)+"\n");
                try(ZipFile zip=src.zip()){
                    for(Skin s:e.getValue()){
                        String msg;
                        try{
                            check(s.png(zip),s.metadata(zip));
                            if(skip(c,s,HERE)){omitted++;msg="ПРОПУСК • "+status(c,s,HERE);}
                            else if(!known(s.path(),HERE)){custom++;msg="НЕИЗВЕСТНЫЙ ПУТЬ • нужна модель или мод";}
                            else{
                                ready++;msg="PNG OK";
                                ItemModel model=ItemModel.get(c,s,zip,null);
                                if(model.geometry())msg+=" • 3D из одного PNG";
                                else if(model.complex)msg+=" • сложная модель, при замене переносится только PNG";
                            }
                        }catch(Exception ex){broken++;msg="ОШИБКА • "+ex.getMessage();}
                        writer.write(msg+"\t"+s.key()+" → "+path(s.path(),HERE)+"\n");
                    }
                }catch(IOException ex){broken+=e.getValue().size();writer.write("Архив недоступен\n");}
            }
            writer.write("\nPNG по пути игры: "+ready+"   Не подходят: "+omitted+"   Ошибок: "+broken+"   Свои пути: "+custom+"\n");
        }
        return new Result(ready,omitted,broken,custom,log);
    }
}
