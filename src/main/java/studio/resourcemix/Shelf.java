package studio.resourcemix;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.zip.*;

/** Optional self-contained distribution. Only assets from the explicit author
 * library are eligible. No preferences, local paths, or game files are added. */
final class Shelf {
    static final String ROOT="resourcemix-shelf/", INDEX=ROOT+"catalog.tsv";
    static boolean eligible(Catalog.Source s){return s.file()!=null&&s.id().startsWith("lib/");}

    static void load(Catalog catalog,InputStream data)throws IOException{
        if(data==null)return;
        Set<String> local=new HashSet<>();
        for(var item:catalog.items.values())for(var s:item.skins.values())if(eligible(s.src()))local.add(s.id());
        int n=0;
        Catalog.Source source=null;
        try(var in=new BufferedReader(new InputStreamReader(data,StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                String[] row=line.split("\t",-1);
                if(row.length==3&&row[0].equals("@")){
                    if(!row[1].startsWith("lib/")||row[1].length()>300)throw new IOException("Повреждено имя пака");
                    source=local.contains(row[1])?null:new Catalog.Source(row[1],row[2],null,null);
                    if(source!=null){catalog.sources++;catalog.external++;catalog.embedded++;}
                }else if(row.length==3&&row[0].equals("!")){
                    if(source!=null)catalog.formats.put(source.id(),new Compatibility.Format(Integer.parseInt(row[1]),Integer.parseInt(row[2])));
                }else if(row.length==4&&row[0].equals("+")&&source!=null){
                    if(!Visuals.accept(row[1])||!row[2].matches("[0-9]{1,7}"))throw new IOException("Повреждён каталог визуальных файлов");
                    catalog.companions.computeIfAbsent(source.id(),s->new LinkedHashMap<>()).put(row[1],ROOT+row[2]+".data");
                }else if(row.length==3&&source!=null){
                    if(!row[0].equals(Catalog.canonical(row[0]))||!row[1].matches("[0-9]{1,7}"))throw new IOException("Ошибка формата коллекции");
                    long length=Long.parseLong(row[2]);
                    catalog.add(source,row[0],ROOT+row[1]+".png",length<0,Math.abs(length));
                }
                if(++n>Catalog.MAX_ENTRIES*2)throw new IOException("Каталог слишком большой");
            }
        }
    }
    static Path build(Catalog cat,Path jar,Path folder,Consumer<String> progress)throws IOException{
        if(jar==null||!Files.isRegularFile(jar))throw new IOException("Нужна установленная версия JAR");
        Map<Catalog.Source,List<Catalog.Skin>> bySource=new TreeMap<>(Comparator.comparing(Catalog.Source::id));
        for(var item:cat.items.values())for(var s:item.skins.values())if(eligible(s.src()))
            bySource.computeIfAbsent(s.src(),k->new ArrayList<>()).add(s);
        if(bySource.isEmpty())throw new IOException("Сначала добавьте паки в библиотеку");
        Files.createDirectories(folder);
        Path tmp=Files.createTempFile(folder,".mix",".part");
        try{
            try(ZipFile base=new ZipFile(jar.toFile());
                var out=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))){
                out.setLevel(1);
                if(base.getEntry("studio/resourcemix/ResourceMix.class")==null)throw new IOException("Исходный JAR не найден");
                for(var entries=base.entries();entries.hasMoreElements();){
                    ZipEntry e=entries.nextElement();String name=e.getName();
                    if(e.isDirectory()||name.startsWith(ROOT))continue;
                    Storage.entry(out,name,Catalog.read(base.getInputStream(e),8<<20));
                }
                long bytes=0;
                int index=0,number=0;
                StringBuilder list=new StringBuilder();
                for(var p:bySource.entrySet()){
                    var src=p.getKey();
                    progress.accept((++number)+" / "+bySource.size()+"    "+src.label());
                    if(src.id().matches("(?s).*\\p{Cntrl}.*"))throw new IOException("Переименуйте пак • "+src.label());
                    list.append("@\t").append(src.id()).append('\t').append(src.label()).append('\n');
                    var format=cat.formats.getOrDefault(src.id(),Compatibility.UNKNOWN);
                    list.append("!\t").append(format.low()).append('\t').append(format.high()).append('\n');
                    try(ZipFile z=src.zip()){
                        for(var e:cat.companions.getOrDefault(src.id(),Map.of()).entrySet()){
                            if(!Visuals.accept(e.getKey()))continue;
                            byte[] data=src.bytes(z,e.getValue(),Catalog.PNG_LIMIT);
                            if((bytes+=data.length)>(1536L<<20))throw new IOException("Объём коллекции превышает 1,5 ГБ");
                            Storage.entry(out,ROOT+index+".data",data);
                            list.append("+\t").append(e.getKey()).append('\t').append(index++).append("\t0\n");
                        }
                        for(var skin:p.getValue()){
                            byte[] data=skin.png(z),meta=skin.metadata(z);
                            if(data.length<24||data[0]!=(byte)137||data[1]!=80||data[2]!=78||data[3]!=71)
                                throw new IOException("Повреждён PNG • "+src.label()+" / "+Catalog.base(skin.path()));
                            bytes+=data.length+(meta==null?0:meta.length);
                            if(bytes>(1536L<<20))throw new IOException("Объём текстур превышает 1,5 ГБ. Разделите коллекцию");
                            String path=ROOT+index+".png";
                            Storage.entry(out,path,data);
                            if(meta!=null)Storage.entry(out,path+".mcmeta",meta);
                            list.append(skin.path()).append('\t').append(index++).append('\t').append(meta==null?data.length:-data.length).append('\n');
                        }
                    }
                }
                Storage.entry(out,INDEX,list.toString().getBytes(StandardCharsets.UTF_8));
            }
            Path result=folder.resolve("ResourceMix-"+Compatibility.version()+"-"+bySource.size()+"packs-"+System.currentTimeMillis()+".jar");
            return Files.move(tmp,result);
        }finally{Files.deleteIfExists(tmp);}
    }
}
