package studio.resourcemix;

import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import java.lang.ref.WeakReference;

/** Query the actual winning resource provider after reload, on the client thread, in small batches. */
final class Verification {
    interface Provider { String find(String namespace,String path) throws Exception; }
    static Verification pending;
    final WeakReference<Studio> view;
    final String name,header,result;
    final List<String> paths;
    final List<String> log=new ArrayList<>();
    final Path file;
    final int skipped;
    int cursor,success,delay=12;
    Verification(Studio m,Path pack,boolean incremental){
        name=pack.getFileName().toString();
        header=m.store.liveReport.get(0);
        result=m.store.unavailable>0?m.store.selectionResult():null;
        paths=!incremental?List.copyOf(m.store.outputs):!m.store.delta.isEmpty()?List.copyOf(m.store.delta):List.of(m.store.outputs.get(0));
        file=m.store.dir.resolve("export.txt");skipped=m.store.broken+m.store.omitted;
        view=new WeakReference<>(m);
    }
    static void tick(boolean overlay,Provider provider){
        if(pending==null||overlay||pending.delay-->0)return;
        if(pending.step(provider))pending=null;
    }
    boolean step(Provider provider){
        int end=Math.min(cursor+48,paths.size());
        while(cursor<end){
            String p=paths.get(cursor++);String[] a=p.split("/",3);String source;
            try{source=provider.find(a[1],a[2]);}catch(Exception ex){source=null;}
            if(name.equals(source)||("file/"+name).equals(source)){success++;log.add("Подключено • "+p);}
            else log.add((source==null?"Не найдено":"Другой пак • "+source)+" • "+p);
        }
        if(cursor<paths.size())return false;
        String info="Игра выбрала "+success+" из "+paths.size()+" PNG"+(skipped>0?"   •   Пропущено "+skipped:"");
        log.add(0,"\n"+name+"   •   "+info);
        Studio m=view.get();
        if(m!=null&&!m.disposed)m.toast(result!=null&&success==paths.size()?result:info,success!=paths.size()||skipped>0);
        Studio.IO.execute(()->{
            try{
                boolean same;
                try(var reader=Files.newBufferedReader(file)){String line=reader.readLine();same=header.equals(line);}
                if(same)Files.write(file,log,StandardOpenOption.APPEND);
            }catch(IOException|IndexOutOfBoundsException ignored){}
        });
        return true;
    }
}
