package studio.resourcemix;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.*;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Small original pixel-art library for first launch. Rebuild from project root. */
public class MakeThemes{
    static final String[] THEMES={
        "Aurora 50eddb 1547c7 e3ffff f3b854","Amethyst b473fc 5e1ba7 ffdfff 81f3ff","Inferno ff7432 9a1629 ffe788 ffc74f","Glacier 8ecbff 375697 ffffff 69f5ee",
        "Rose Quartz ff7dae b93161 ffe7ed ffc878","Obsidian 8a84ae 30264b ebd9ff f55fee","Verdant 7af06a 00756a f2ffc1 fcca5f","Solstice f9c247 b45420 fffccd ff8861",
        "Tidal 2ea7fc 2b289d bffcff 47f3fb","Crimson ff435f 85163f ffc6a2 ffd787","Moonlit c4d7f0 4c5d82 ffffff 80baff","Nebula 846cfc 461485 ead4ff f682d1",
        "Citrus ddec53 6d9619 fffac8 f9a349","Sakura e29dda 7d468d fff1ff 97fcdb","Frostfire 55e2ff 19558f ffffff ff754f","Ember ff9471 c33838 fff3cb f4c970",
        "Prism 53efba 047897 b3fff8 ec7eff","Honey f9a945 c6691c fff895 70dbfc","Cherry ff6392 c52b57 ffecec 5affa7","Eclipse a6a8e8 503888 f0efff f5c748"
    };
    static final String[] TYPES={"diamond_sword","netherite_sword","ender_pearl","totem_of_undying","golden_apple","diamond_axe","mace","end_crystal","diamond_pickaxe","iron_sword","trident","firework_rocket","wind_charge","experience_bottle","arrow","diamond","emerald","bow"};
    static int light,mid,dark,trim,ink=0x100f27,steel=0x423958;
    static Graphics2D g;
    static void c(int rgb){g.setColor(new Color(rgb));}
    static void p(int color,int... coords){
        Polygon poly=new Polygon();
        for(int i=0;i<coords.length;i+=2)poly.addPoint(coords[i],coords[i+1]);
        c(color);g.fillPolygon(poly);
    }
    static void r(int color,int x,int y,int w,int h){c(color);g.fillRect(x,y,w,h);}
    static void gem(int x,int y,int rad){
        p(dark,x,y-rad,x+rad,y,x,y+rad,x-rad,y);
        p(mid,x,y-rad,x,y+rad-1,x-rad,y);
        p(light,x,y-rad,x,y-1,x-rad+1,y);
    }
    static void grip(){
        r(steel,14,21,4,13);r(ink,16,22,2,12);
        for(int i=22;i<34;i+=3)r(trim,14,i,3,1);
        gem(16,33,3);
    }
    static void sword(int k,int shortness){
        g.rotate(Math.PI/4,16,16);
        grip();
        int t=-3+shortness+(k%4==1?4:0), w=new int[]{3,4,3,2,4,3,2,4}[k%8];
        if(k%4==1||k%4==2){
            p(dark,16,t,16+w,t+6,16+w,14,19+w,11,17+w,18,16,23,15-w,18,13-w,11,16-w,14,16-w,t+6);
            p(trim,16-w,17,11-w,9,16-w,12,16,19);
        }
        p(dark,16,t,16+w,t+5,16+w,16,18,21,14,21,16-w,16,16-w,t+5);
        p(mid,16,t,16,t+5,16,21,16-w,16,16-w,t+5);
        p(light,16,t,16,t+2,17-w,t+6,17-w,16,16,20,16-w,16,16-w,t+5);
        p(mid,16,t,16+w,t+5,16+w,15,15+w,12,15+w,t+6);
        if(k%3==1){r(light,16,t+6,1,11-t);gem(16,13,2);}
        if(k%4==2){p(trim,16,14,20,12,16,10,12,12);r(light,15,11,2,2);}
        if(k%3==0){r(light,15,t+3,1,15-t);r(ink,16,14,1,4);}
        for(int side=0;side<2;side++){
            if(k%4==0)p(trim,16,20,11,19,7,15,8,21,12,22,13,24,16,23);
            if(k%4==1)p(trim,16,20,8,20,6,17,6,21,15,24);
            if(k%4==2)p(trim,16,20,12,20,10,16,9,20,6,24,12,22,16,23);
            if(k%4==3)p(trim,16,19,10,19,8,17,6,19,14,22,16,24);
            r(light,10,20,3,1);g.translate(32,0);g.scale(-1,1);
        }
        gem(16,21,k%2+3);r(light,15,19,2,2);
    }
    static void orb(int x,int y,int a){
        c(dark);g.fillOval(x-a,y-a,2*a,2*a);c(mid);g.fillOval(x-a+1,y-a,2*a-4,2*a-4);
        p(light,x-a+2,y-2,x-a+3,y-6,x-3,y-a+1,x+1,y-a+2,x-3,y-a+3,x-a+4,y-4);
        r(light,x-a+2,y-3,3,3);r(trim,x+2,y+a-3,3,1);
    }
    static BufferedImage draw(int k,int i){
        var b=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);g=b.createGraphics();
        switch(i){
            case 0,1,9->sword(k+i,i==0?0:i==1?1:4);
            case 2,12->{orb(16,16,12);gem(16,16,7);gem(16,16,4);r(light,15,12,2,5);if(i==12){p(light,1,22,13,14,31,9,23,16,11,20);r(mid,12,17,7,1);}}
            case 3->{gem(16,9,7);r(trim,11,9,10,5);r(dark,12,10,3,2);r(dark,17,10,3,2);gem(16,20,9);
                for(int s=0;s<2;s++){p(trim,15,18,3,11,5,20,12,24,14,29,16,28);p(light,4,12,11,17,6,16);r(dark,7,19,4,1);g.translate(32,0);g.scale(-1,1);}gem(16,19,5);}
            case 4->{orb(15,18,11);orb(20,18,9);r(steel,15,5,2,7);p(trim,17,8,20,3,27,3,24,7);r(light,8,12,4,3);r(dark,15,11,5,1);}
            case 5,6,8,10,14->{g.rotate(Math.PI/4,16,16);grip();r(steel,14,3,4,20);r(trim,14,4,1,19);
                if(i==5){p(dark,19,3,20,11,9,12,4,16,2,8,5,0,9,3);p(mid,6,1,13,4,11,10,5,14,3,8);p(light,5,1,4,11,6,14,4,15,2,7);gem(16,7,5);}
                if(i==6){r(dark,6,1,20,11);r(mid,8,2,16,6);r(trim,9,1,2,11);r(trim,21,1,2,11);gem(16,6,6);}
                if(i==8){p(mid,3,12,6,4,16,2,26,4,29,12,24,8,16,7,8,8);r(light,10,3,13,1);gem(16,6,4);}
                if(i==10){r(dark,9,10,14,3);for(int a=10;a<=22;a+=6){r(mid,a-1,2,3,9);gem(a,2,3);r(light,a-1,2,1,9);}gem(16,11,4);}
                if(i==14){p(mid,16,-2,23,9,16,6,9,9);r(light,15,1,1,5);p(trim,15,25,10,29,10,33,16,30,22,33,22,29);}}
            case 7,15,16->{if(i==7){gem(16,16,15);gem(16,16,11);gem(16,16,7);r(light,15,14,3,3);break;}
                p(dark,3,12,9,5,23,5,29,12,16,28);p(mid,3,12,9,5,23,5,29,12);p(light,3,12,9,5,15,5,10,12,16,27);p(mid,11,13,21,13,16,27);r(light,13,7,8,2);if(i==16)gem(16,14,8);}
            case 11->{g.rotate(Math.PI/4,16,16);r(light,12,8,8,17);r(trim,15,24,2,9);p(mid,16,-2,23,9,9,9);for(int j=9;j<24;j+=6)p(mid,12,j+4,20,j,20,j+3,12,j+7);}
            case 13->{orb(16,20,10);r(light,12,6,8,8);r(mid,15,6,4,8);r(trim,10,4,12,4);gem(16,20,6);}
            case 17->{g.rotate(Math.PI/4,16,16);p(mid,5,3,16,8,22,16,16,24,5,29,14,21,17,16,14,11);r(light,5,3,1,26);gem(19,16,4);r(trim,15,9,3,2);r(trim,15,21,3,2);}
        }
        g.dispose();
        var out=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for(int y=1;y<31;y++)for(int x=1;x<31;x++){
            int v=b.getRGB(x,y);
            if(v!=0)out.setRGB(x,y,v);
            else if((b.getRGB(x-1,y)|b.getRGB(x+1,y)|b.getRGB(x,y-1)|b.getRGB(x,y+1))!=0)out.setRGB(x,y,0xff000000|ink);
        }
        return out;
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of("src/main/resources/samples");
        Files.createDirectories(root);
        try(var list=Files.newBufferedWriter(root.resolve("index.tsv"))){
            for(int k=0;k<THEMES.length;k++){
                String[] a=THEMES[k].split(" (?=[0-9a-f]{6}( |$))");
                mid=Integer.parseInt(a[1],16);dark=Integer.parseInt(a[2],16);light=Integer.parseInt(a[3],16);trim=Integer.parseInt(a[4],16);
                String code="n"+(k+1);
                Files.createDirectories(root.resolve(code));
                for(int i=0;i<TYPES.length;i++){
                    var b=draw(k,i);
                    ImageIO.write(b,"png",root.resolve(code+"/"+TYPES[i]+".png").toFile());
                    list.write(code+"\t"+a[0]+"\t"+TYPES[i]+"\n");
                }
            }
        }
        BufferedImage icon=new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
        g=icon.createGraphics();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        c(0x121429);g.fillRoundRect(0,0,128,128,32,32);
        for(int i=2;i>=0;i--){int y=18+i*24;p(new int[]{0xa5ccff,0x697bff,0x824bef}[i],64,y,111,y+21,64,y+42,17,y+21);}
        g.dispose();ImageIO.write(icon,"png",Path.of("src/main/resources/assets/resourcemix/icon.png").toFile());
    }
}
