package studio.resourcemix;

import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Export the sample selection for clients without a Fabric installation. */
public final class Example {
    public static void main(String[] args)throws Exception{
        Path output=Path.of(args[0]).toAbsolutePath();
        Path temp=Files.createTempDirectory("resource-mix-example");
        try{
            var store=new Storage(temp.resolve("config"),temp.resolve("result"));
            var c=Catalog.scan(store.library,store.packs,s->{});
            String p="assets/minecraft/textures/item/";
            var recipe=Map.of("@base","demo/n5",p+"ender_pearl.png","demo/n3",
                p+"golden_apple.png","demo/n8",p+"diamond_sword.png","demo/n1");
            Files.createDirectories(output);
            for(int i=0;i<6;i++){
                Path file=store.export(c,recipe,false,i);
                try(var z=new ZipFile(file.toFile())){
                    if(z.getEntry(p+"diamond_sword.png")==null||store.broken!=0)throw new AssertionError();
                    System.out.println(Compatibility.VERSIONS.get(i)+"  "+store.written+" PNG");
                }
                Files.copy(file,output.resolve("ResourceMix-Rose-"+Compatibility.VERSIONS.get(i)+".zip"),StandardCopyOption.REPLACE_EXISTING);
            }
        }finally{
            try(var files=Files.walk(temp)){for(Path f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}
        }
    }
}
