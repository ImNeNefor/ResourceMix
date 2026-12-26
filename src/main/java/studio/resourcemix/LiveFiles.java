package studio.resourcemix;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.*;
import static java.nio.file.StandardOpenOption.*;

/** One owned directory. Never replace a user pack or recursively remove a pack. */
final class LiveFiles implements AutoCloseable {
    static final String NAME="ResourceMix-Active", ID="file/"+NAME;
    static final String OWNER="directory-v1", INDEX="resourcemix/index.json";
    static final Pattern OLD=Pattern.compile("(?:ResourceMix|NeforMix)-live-[0-9]+\\.zip");
    static final Pattern ASSET=Pattern.compile("assets/[a-z0-9_.-]+/[a-z0-9_./-]+");
    static boolean owned(Path root){
        try{
            Path mark=root.resolve(Catalog.MARK);
            return Files.isDirectory(root,NOFOLLOW_LINKS)&&Files.isDirectory(mark.getParent(),NOFOLLOW_LINKS)
                &&Files.isRegularFile(mark,NOFOLLOW_LINKS)&&Files.size(mark)==OWNER.length()&&OWNER.equals(Files.readString(mark));
        }catch(IOException e){return false;}
    }
    static boolean legacy(Path zip){
        if(!OLD.matcher(zip.getFileName().toString()).matches()||!Files.isRegularFile(zip,NOFOLLOW_LINKS))return false;
        try(ZipFile z=Catalog.open(zip)){
            var m=z.getEntry(zip.getFileName().toString().startsWith("NeforMix-")?Catalog.OLD_MARK:Catalog.MARK);
            if(m==null||m.getSize()!=4||z.getEntry("pack.mcmeta")==null)return false;
            return Arrays.equals(Catalog.read(z.getInputStream(m),4),new byte[]{'l','i','v','e'});
        }catch(IOException|RuntimeException e){return false;}
    }
    static boolean member(Path dir,String id){
        return ID.equals(id)?owned(dir.resolve(NAME)):
            id.startsWith("file/")&&OLD.matcher(id.substring(5)).matches()&&legacy(dir.resolve(id.substring(5)));
    }
    static boolean current(Path packs,Collection<String> ids){
        boolean active=false;
        for(String id:ids){
            if(ID.equals(id))active=true;
            else if(id.startsWith("file/")&&(active||member(packs,id)))return false;
        }
        return active;
    }
    // Capture enabled packs on the game thread, perform all disk work on the file worker.
    static int sweepAfter=50;
    static void sweep(Path dir,Collection<String> enabled){
        Set<String> keep=new HashSet<>(enabled);
        Studio.IO.execute(()->clean(dir,keep));
    }
    static void clean(Path dir,Set<String> keep){
        try(var files=Files.newDirectoryStream(dir,"*-live-*.zip")){
            for(Path p:files){
                if(keep.contains("file/"+p.getFileName())||!legacy(p))continue;
                try{Files.deleteIfExists(p);}catch(IOException ignored){} // Locked on Windows: retry next launch.
            }
        }catch(IOException|DirectoryIteratorException ignored){}
    }
    static void recoverOnBoot(Path dir){
        Path root=dir.resolve(NAME);
        if(owned(root)&&Files.exists(root.resolve("resourcemix/work"),NOFOLLOW_LINKS)){
            try(var ignored=new LiveFiles(dir)){}catch(IOException ex){
                System.err.println("[Resource Mix] "+ex.getMessage());
            }
        }
    }

    final Path root,work;
    final FileChannel channel;
    final Map<String,Path> staged=new LinkedHashMap<>();
    final Set<String> removed=new LinkedHashSet<>();
    private final Set<Path> checked=new HashSet<>();
    LiveFiles(Path dir)throws IOException{
        Files.createDirectories(dir);
        root=dir.resolve(NAME);
        if(!Files.exists(root,NOFOLLOW_LINKS)){
            Files.createDirectory(root);
            Files.createDirectory(root.resolve("resourcemix"));
            Files.writeString(root.resolve(Catalog.MARK),OWNER,CREATE_NEW);
        }
        if(!owned(root))throw new IOException("Папка "+NAME+" занята другим паком");
        work=root.resolve("resourcemix/work");
        channel=FileChannel.open(root.resolve("resourcemix/lock"),CREATE,WRITE,NOFOLLOW_LINKS);
        try{
            if(channel.tryLock()==null)throw new IOException("Сборка открыта в другом клиенте");
            recover();
        }catch(Exception e){channel.close();throw e;}
    }
    static void safe(String key)throws IOException{
        if(key==null||(!key.equals(INDEX)&&!key.equals("pack.png")&&!key.equals("pack.mcmeta")&&
           !(Catalog.safe(key)&&ASSET.matcher(key).matches()&&!key.endsWith("/..")&&!key.endsWith("/."))))
            throw new IOException("Недопустимый путь в рабочей сборке");
    }
    Path path(String key)throws IOException{
        safe(key);
        Path file=root.resolve(key);
        for(Path p=file.getParent();!p.equals(root)&&!checked.contains(p);p=p.getParent()){
            if(Files.exists(p,NOFOLLOW_LINKS)&&!Files.isDirectory(p,NOFOLLOW_LINKS))throw new IOException("Проверьте путь • "+key);
            checked.add(p);
        }
        if(Files.isSymbolicLink(file))throw new IOException("Ссылка в рабочей сборке • "+key);
        return file;
    }
    static BasicFileAttributes attrs(Path file)throws IOException{
        var a=Files.readAttributes(file,BasicFileAttributes.class,NOFOLLOW_LINKS);
        if(!a.isRegularFile())throw new IOException("Ожидался файл • "+file.getFileName());
        return a;
    }
    static String stamp(BasicFileAttributes a){return a.size()+"@"+a.lastModifiedTime();}
    Path stage(String key,byte[] data)throws IOException{
        path(key);
        if(staged.isEmpty())Files.createDirectory(work);
        Path f=work.resolve("new-"+staged.size());
        if(staged.putIfAbsent(key,f)!=null)throw new IOException("Повтор пути • "+key);
        Files.write(f,data,CREATE_NEW);
        return f;
    }
    // A plan is published only after the entire delta is staged. Backups are moves on the
    // same volume. Removing the plan commits; an interrupted plan is undone on restart.
    static final class Step {
        String key;
        boolean existed,write;
        Step(String k,boolean e,boolean w){key=k;existed=e;write=w;}
    }
    void commit(Set<String> managed)throws IOException{
        List<Step> plan=new ArrayList<>();
        var keys=new LinkedHashSet<>(staged.keySet());keys.addAll(removed);
        for(String key:keys){
            Path p=path(key);
            boolean exists=Files.exists(p,NOFOLLOW_LINKS);
            if(exists){
                attrs(p);
                if(!managed.contains(key)&&!INDEX.equals(key))throw new IOException("Посторонний файл в "+NAME+" • "+key);
            }
            plan.add(new Step(key,exists,staged.containsKey(key)));
        }
        Path tmp=work.resolve("pending"),journal=work.resolve("plan");
        Files.writeString(tmp,Storage.JSON.toJson(plan),CREATE_NEW);
        Files.move(tmp,journal);
        int n=0;
        for(Step s:plan){
            Path dest=path(s.key);
            if(s.existed)Files.move(dest,work.resolve("old-"+n));
            if(s.write){
                Files.createDirectories(dest.getParent());
                Files.move(staged.get(s.key),dest);
            }
            n++;
        }
        Files.delete(journal);
    }
    void recover()throws IOException{
        if(!Files.exists(work,NOFOLLOW_LINKS))return;
        if(!Files.isDirectory(work,NOFOLLOW_LINKS))throw new IOException("Проверьте папку временных файлов");
        Path journal=work.resolve("plan");
        if(Files.exists(journal,NOFOLLOW_LINKS)){
            attrs(journal);
            Step[] plan=Storage.JSON.fromJson(Files.readString(journal),Step[].class);
            for(int i=plan.length-1;i>=0;i--){
                Step s=plan[i];
                Path dest=path(s.key),backup=work.resolve("old-"+i);
                if(s.existed){
                    if(Files.exists(backup,NOFOLLOW_LINKS)){
                        attrs(backup);
                        Files.move(backup,dest,REPLACE_EXISTING);
                    }
                }else if(s.write&&!Files.exists(work.resolve("new-"+i),NOFOLLOW_LINKS)){
                    if(Files.isRegularFile(dest,NOFOLLOW_LINKS))Files.delete(dest);
                }
            }
            Files.delete(journal);
        }
        try(var files=Files.newDirectoryStream(work)){
            for(Path f:files)if(f.getFileName().toString().matches("pending|(?:old|new)-[0-9]+")&&Files.isRegularFile(f,NOFOLLOW_LINKS))
                Files.delete(f);
        }
        Files.delete(work);
    }
    public void close()throws IOException{try{recover();}finally{channel.close();}}
}
