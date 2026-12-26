package studio.resourcemix;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.*;
import static java.lang.Math.*;
import static studio.resourcemix.Catalog.*;

final class Canvas {
    static final Color BG=c(0x0d101a), PANEL=c(0x151925),LINE=c(0x2a3042),LIGHT=c(0xf3f5ff),MUTED=c(0x9ca7c2),DIM=c(0x79849e), HILITE=c(0xa6b8ff),ACC=c(0x637bff),INPUT=c(0x101420),GOLD=c(0xffcf59),RED=c(0xff919d),GREEN=c(0x61e1bb);
    static final Font REG=font(550),BOLD=font(750);
    static Font font(int n){
        try(InputStream f=Canvas.class.getResourceAsStream("/manrope"+n+".ttf")){return Font.createFont(Font.TRUETYPE_FONT,f);}
        catch(Exception e){return new Font(Font.SANS_SERIF,n==550?0:1,16);}
    }
    static Color c(int rgb){return new Color(rgb);}
    static Color alpha(Color c,int a){return new Color(c.getRed(),c.getGreen(),c.getBlue(),a);}
    final Studio m;
    Graphics2D g;
    record Hit(String id, Rectangle rect, Runnable action, Runnable right, String tip){}
    final ArrayList<Hit> hits=new ArrayList<>();
    final Map<String,Skin> cells=new HashMap<>();
    final Map<String,Rectangle> regions=new HashMap<>();
    record Scroll(String id,Rectangle bar,int max,int page,int unit){}
    final ArrayList<Scroll> scrolls=new ArrayList<>();
    Scroll dragging;
    int grab;
    int W,H,x0,y0,left,mid,right,cx,rx,bottom,cols,rows,visibleItems,cellH;
    double scale;
    String hot="",delete="";
    int mx=-1,my=-1;
    BufferedImage surface;
    Canvas(Studio model){m=model;}
    void box(int x,int y,int w,int h,int radius,Paint p){
        if(w<=0||h<=0)return;g.setPaint(p);g.fillRoundRect(x,y,w,h,radius*2,radius*2);
    }
    void edge(int x,int y,int w,int h,int radius,Color color,float width){
        g.setColor(color);g.setStroke(new BasicStroke(width));g.draw(new RoundRectangle2D.Float(x+width/2,y+width/2,w-width,h-width,radius*2,radius*2));
    }
    void line(int x,int y,int a,int b,Color color,float size){
        g.setColor(color);g.setStroke(new BasicStroke(size,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));g.drawLine(x,y,a,b);
    }
    void glow(int x,int y,int r,Color color,int strength){
        g.setPaint(new RadialGradientPaint(x,y,r,new float[]{0f,1f},new Color[]{alpha(color,strength),alpha(color,0)}));
        g.fillRect(x-r,y-r,2*r,2*r);
    }
    int measure(String s,int size,boolean bold){
        g.setFont((bold?BOLD:REG).deriveFont((float)size));return g.getFontMetrics().stringWidth(s);
    }
    String fit(String s,int max){
        if(max<=0)return "";
        FontMetrics fm=g.getFontMetrics();
        if(fm.stringWidth(s)<=max)return s;
        int n=s.length();
        while(n>0&&fm.stringWidth(s.substring(0,n)+"…")>max)n--;
        return s.substring(0,n)+"…";
    }
    void text(String s,int x,int y,int size,Color color,boolean bold,int limit){
        g.setFont((bold?BOLD:REG).deriveFont((float)size));g.setColor(color);
        FontMetrics fm=g.getFontMetrics();
        g.drawString(fit(s,limit),x,y+(fm.getAscent()-fm.getDescent())/2);
    }
    void txt(String s,int x,int y,int size,Color color,boolean bold){text(s,x,y,size,color,bold,10000);}
    void center(String s,int x,int y,int size,Color color,boolean bold,int width){
        measure(s,size,bold);String cut=fit(s,width);txt(cut,x-measure(cut,size,bold)/2,y,size,color,bold);
    }
    void poly(Color col,int... coords){
        Polygon p=new Polygon();for(int i=0;i<coords.length;i+=2)p.addPoint(coords[i],coords[i+1]);
        g.setColor(col);g.fill(p);
    }
    void path(int... pts){
        var p=new Path2D.Float();p.moveTo(pts[0],pts[1]);for(int i=2;i<pts.length;i+=2)p.lineTo(pts[i],pts[i+1]);g.draw(p);
    }
    void icon(String id,int x,int y,int size,Color col){
        if(id==null||id.isEmpty())return;
        AffineTransform prev=g.getTransform();g.translate(x-size/2.,y-size/2.);g.scale(size/24.,size/24.);
        g.setColor(col);g.setStroke(new BasicStroke(1.9f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(id){
            case "star","on"->{
                var a=new Path2D.Double();
                for(int i=0;i<10;i++){
                    double rad=i*PI/5,r=i%2==0?10:5.35;
                    double u=12+sin(rad)*r,v=12.4-cos(rad)*r;
                    if(i==0)a.moveTo(u,v);else a.lineTo(u,v);
                }
                a.closePath();if(id.equals("on"))g.fill(a);g.draw(a);
            }
            case "search"->{g.drawOval(3,3,14,14);path(15,15,21,21);}
            case "plus"->{path(5,12,19,12);path(12,5,12,19);}
            case "close"->{path(6,6,18,18);path(6,18,18,6);}
            case "check"->path(4,12,10,18,20,6);
            case "down"->path(6,9,12,15,18,9);
            case "next"->path(9,6,15,12,9,18);
            case "undo"->{path(8,4,3,9,8,14);path(3,9,14,9);g.drawArc(9,9,10,10,90,-180);path(14,19,9,19);}
            case "folder"->{path(2,8,2,5,9,5,11,7,21,7,21,11);path(2,8,2,19,20,19,22,10,5,10,2,19);}
            case "refresh"->{g.drawArc(4,4,16,16,30,260);path(20,3,20,9,14,9);}
            case "dice"->{g.drawRoundRect(3,3,18,18,5,5);for(int[] a:new int[][]{{7,7},{7,17},{12,12},{17,7},{17,17}})g.fillOval(a[0]-1,a[1]-1,3,3);}
            case "export"->{path(12,3,12,15);path(7,10,12,15,17,10);path(3,15,3,20,21,20,21,15);}
            case "layers"->{path(2,7,12,2,22,7,12,12,2,7);path(2,12,12,17,22,12);path(2,17,12,22,22,17);}
            case "save"->{path(5,3,19,3,19,21,12,16,5,21,5,3);}
            case "copy"->{g.drawRoundRect(8,8,13,13,4,4);path(5,15,3,15,3,3,15,3,15,5);}
            case "paste"->{g.drawRoundRect(4,5,16,16,4,4);g.fillRoundRect(8,2,8,5,3,3);path(9,12,15,12);path(9,16,13,16);}
            case "eye"->{path(2,12,6,7,12,5,18,7,22,12,18,17,12,19,6,17,2,12);g.drawOval(9,9,6,6);}
            case "filter"->{path(3,6,21,6);path(6,12,18,12);path(10,18,14,18);}
            case "trash"->{path(3,6,21,6);path(7,6,8,21,17,21,18,6);path(9,3,15,3);}
            case "resize"->{path(3,10,3,4,10,4);path(14,4,21,4,21,10);path(3,14,3,20,10,20);path(14,20,21,20,21,14);}
            case "grid"->{for(int u:new int[]{3,14})for(int v:new int[]{3,14})g.drawRoundRect(u,v,7,7,2,2);}
        }
        g.setTransform(prev);
    }
    void hit(String id,int x,int y,int w,int h,Runnable doIt,Runnable right,String tip){
        Rectangle r=new Rectangle(x,y,w,h);
        if(g.getClipBounds()!=null)r=r.intersection(g.getClipBounds());
        if(!r.isEmpty())hits.add(new Hit(id,r,doIt,right,tip));
    }
    Hit at(int x,int y){for(int i=hits.size()-1;i>=0;i--)if(hits.get(i).rect.contains(x,y))return hits.get(i);return null;}
    boolean on(String id){return hot.equals(id);}
    void button(String id,String sym,String label,int x,int y,int w,int h,int style,Runnable fn,String tip){
        boolean over=on(id),disabled=fn==null;
        Color fg=disabled?DIM:style==2?GOLD:style==3?HILITE:style==4?RED:style==5&&!over?MUTED:LIGHT;
        if(style==1&&!disabled)box(x,y,w,h,11,new GradientPaint(x,y,over?c(0x809cff):c(0x597cff),x+w,y+h,over?c(0x9265ff):c(0x7749e9)));
        else if(style!=5||over){
            box(x,y,w,h,10,style==2?c(0x382f25):style==3?c(0x26345a):over?c(0x30384e):c(0x202637));
            edge(x,y,w,h,10,over?c(0x596884):style==2?c(0x685633):style==3?c(0x516cb7):c(0x30394e),1);
        }
        int width=measure(label,14,true)+(sym.isEmpty()?0:label.isEmpty()?18:26);
        int sx=x+(w-min(w-10,width))/2;
        if(!sym.isEmpty())icon(sym,label.isEmpty()?x+w/2:sx+9,y+h/2,18,fg);
        if(!label.isEmpty())text(label,sx+(sym.isEmpty()?0:26),y+h/2,14,fg,true,w-(sym.isEmpty()?10:36));
        if(!disabled)hit(id,x,y,w,h,fn,null,tip);
    }
    void field(String id,String value,String placeholder,int x,int y,int w,int h,String hint){
        boolean f=m.focus.equals(id);
        box(x,y,w,h,10,INPUT);edge(x,y,w,h,10,f?ACC:on(id)?DIM:LINE,f?1.7f:1f);
        boolean search=!id.equals("preset");
        if(search)icon("search",x+19,y+h/2,18,f?HILITE:MUTED);
        int xx=x+(search?36:14),wid=w-(xx-x)-36;
        if(value.isEmpty()){
            text(placeholder,xx,y+h/2,14,DIM,false,wid+10);
            if(!f&&!hint.isEmpty()&&w>210){box(x+w-38,y+h/2-11,28,22,5,c(0x242a3a));center(hint,x+w-24,y+h/2,12,MUTED,true,28);}
        }
        String v=value;
        while(v.length()>1&&measure(v,14,false)>wid)v=v.substring(1);
        int n=measure(v,14,false);
        if(f&&m.selectAll)box(xx-1,y+h/2-11,n+4,22,3,c(0x425797));
        txt(v,xx,y+h/2,14,LIGHT,false);
        if(f&&!m.selectAll)line(xx+n+1,y+h/2-9,xx+n+1,y+h/2+9,HILITE,1.3f);
        hit(id,x,y,w,h,()->{m.focus=id;m.selectAll=false;},null,"");
        if(!value.isEmpty()){
            icon("close",x+w-18,y+h/2,15,MUTED);
            hit("clear"+id,x+w-36,y,36,h,()->{m.focus=id;m.change("");},null,"Очистить");
        }
    }
    void art(Thumb t,int x,int y,int size,boolean shadow){
        if(t==null)return;
        var b=t.image();
        double ratio=(double)size/max(b.getWidth(),b.getHeight());int w=max(1,(int)round(b.getWidth()*ratio)),h=max(1,(int)round(b.getHeight()*ratio));
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        if(shadow){
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,.17f));
            g.drawImage(b,x-w/2,y-h/2+4,w,h,null);g.setComposite(AlphaComposite.SrcOver);
        }
        g.drawImage(b,x-w/2,y-h/2,w,h,null);
    }
    void scroll(String id,int x,int y,int w,int height,int total,int visible,int offset,int unit){
        regions.put(id,new Rectangle(x,y,w,height));
        int maxScroll=max(0,total-visible);
        if(maxScroll<=0)return;
        int bh=max(22,(int)((double)height*visible/total)),by=y+(int)round((double)(height-bh)*offset/maxScroll);
        box(x+w-4,y,4,height,2,c(0x202639));box(x+w-4,by,4,bh,2,on(id+"bar")?HILITE:c(0x505c78));
        Rectangle track=new Rectangle(x+w-9,y,13,height);
        Scroll scroll=new Scroll(id,track,maxScroll,bh,unit);scrolls.add(scroll);
        hit(id+"bar",track.x,y,track.width,height,()->{dragging=scroll;grab=my>=by&&my<=by+bh?my-by:bh/2;drag(my);},null,"");
    }
    void drag(int y){
        if(dragging==null)return;
        Scroll s=dragging;
        int v=(int)round((y-grab-s.bar.y)*1.0*s.max/max(1,s.bar.height-s.page));
        setOffset(s.id,max(0,min(s.max,v))*s.unit);
    }
    void setOffset(String id,int v){
        switch(id){case "items"->m.is=v;case "grid"->m.vs=v;case "chosen"->m.cs=v;case "presets"->m.ps=v;case "bases"->m.baseScroll=v;}
        m.dirty=true;m.hover=null;hot="";
    }
    void wheel(int x,int y,int direction){
        for(Scroll s:scrolls){
            if(!regions.get(s.id).contains(x,y))continue;
            int n=switch(s.id){case "items"->m.is;case "grid"->m.vs;case "chosen"->m.cs;case "bases"->m.baseScroll;default->m.ps;};
            setOffset(s.id,max(0,min(s.max,n/s.unit+direction*(s.id.equals("items")?3:1)))*s.unit);
            break;
        }
    }
    void move(int x,int y){
        if(dragging!=null){if(my!=y)drag(y);my=y;return;}
        if(mx==x&&my==y&&hot.isEmpty()&&m.hover==null)return;
        mx=x;my=y;Hit h=at(x,y);String key=h==null?"":h.id;
        if(key.equals(hot))return;
        hot=key;m.hover=cells.get(key);m.dirty=true;
    }
    void click(int x,int y,int btn){
        if(!m.busy.isEmpty())return;
        move(x,y);Hit h=at(x,y);m.selectAll=false;m.dirty=true;
        m.focus="";
        if(h!=null){
            Runnable r=btn==1?h.right:btn==0?h.action:null;
            if(r!=null)r.run();
        }
        hot="";m.hover=null;
    }
    void header(){
        int y=y0/2;
        for(int i=2;i>=0;i--){int yy=y-17+i*8;poly(c(new int[]{0xabccff,0x628aff,0x784cfc}[i]),x0+18,yy,x0+36,yy+9,x0+18,yy+18,x0,yy+9);}
        txt("Resource",x0+47,y,23,LIGHT,true);txt("Mix",x0+47+measure("Resource ",23,true),y,23,HILITE,true);
        hit("logo",x0-3,y-22,44,44,m::authorTap,null,"");
        int start=x0+224;
        if(m.catalog!=null){
            line(start-15,y-12,start-15,y+12,LINE,1);
            if(m.choosing){
                int n=m.catalog.external;
                txt(n==0?"20 стартовых тем":"Своих паков   "+n,start+5,y,14,MUTED,false);
            }else{
                int w=318;
                box(start,y-20,w,40,11,on("base")?c(0x31416a):c(0x212b48));
                edge(start,y-20,w,40,11,on("base")?HILITE:c(0x374876),1);
                icon("layers",start+20,y,18,HILITE);txt("Основа",start+38,y,14,HILITE,false);
                text(m.baseName(),start+102,y,14,m.missingBase()?RED:LIGHT,true,w-137);
                icon("down",start+w-19,y,17,HILITE);
                hit("base",start,y-20,w,40,m::openBases,null,"Сменить основу и сохранить замены");
            }
        }
        int end=W-x0;
        button("binding","","Клавиша   "+m.host.bindingLabel(),end-450,y-19,146,38,0,()->{m.message="";m.popup("binding");},"Изменить клавишу открытия");
        button("library","folder","Мои паки",end-294,y-19,137,38,0,()->m.popup("library"),"Добавить ZIP и папки");
        button("refresh","refresh","",end-148,y-19,38,38,0,()->m.scan(java.util.List.of()),"Обновить каталог   F5");
        button("scale","resize","",end-100,y-19,38,38,0,()->{m.state.scale=(m.state.scale+1)%3;m.saveSoon();},"Размер окна   •   "+java.util.List.of("Маленькое","Среднее","Большое").get(m.state.scale));
        button("exit","close","",end-42,y-20,40,40,5,m.host::leave,"Закрыть   Esc");
        line(x0,y0-1,W-x0,y0-1,LINE,1);
    }
    void chooser(){
        int y=y0+43,side=x0+7;
        txt(m.state.baseChosen?"Сменить основу":"Выбери основу",side,y,26,LIGHT,true);
        txt(m.state.baseChosen?"Все ручные замены останутся на месте.":"Возьми целый пак и поменяй только то, что захочешь.",side,y+33,15,MUTED,false);
        field("baseSearch",m.baseQuery,"Найти ресурспак",W-side-334,y-10,334,42,"/");
        int start=y+68,gap=14,columns=4,vis=3;
        int area=W-side*2,cw=(area-9+gap)/columns-gap;
        int h=H-start-79,ch=(h+gap)/vis-gap;
        int size=m.packList.size(),total=(size+columns-1)/columns;
        m.baseScroll=max(0,min(m.baseScroll/columns,total-vis))*columns;
        if(size==0){
            icon("search",W/2,start+h/2-40,35,MUTED);
            center("Пак не найден",W/2,start+h/2,19,LIGHT,true,480);
            button("baseClear","","Сбросить поиск",W/2-94,start+h/2+28,188,39,3,()->{m.baseQuery="";m.bases();},"");
        }
        for(int i=m.baseScroll;i<min(size,m.baseScroll+columns*vis);i++){
            String source=m.packList.get(i),id="base"+i;
            var p=m.catalog.bases.get(source);
            int k=i-m.baseScroll,x=side+(k%columns)*(cw+gap),yy=start+(k/columns)*(ch+gap),cx=x+cw/2,cy=yy+(ch-38)/2;
            boolean selected=m.state.baseChosen&&source.equals(m.state.base),over=on(id);
            box(x,yy,cw,ch,15,selected?c(0x222e4e):over?c(0x232c40):c(0x181d2c));
            Shape clip=g.getClip();g.clip(new RoundRectangle2D.Float(x,yy,cw,ch,30,30));
            if(p==null){
                glow(cx,cy,123,ACC,66);
                for(int j=2;j>=0;j--){int sy=cy-32+j*15;poly(c(new int[]{0xabccff,0x628aff,0x784cfc}[j]),cx,sy,cx+34,sy+17,cx,sy+34,cx-34,sy+17);}
            }else{
                Thumb main=m.preview(p.cover.get(0));Color tint=main==null?ACC:c(main.tint());
                glow(cx,cy,138,tint,58);
                for(int j=1;j<p.cover.size();j++)art(m.preview(p.cover.get(j)),cx+(j==1?-70:70),cy+8,48,true);
                art(main,cx,cy+3,over?78:72,true);
            }
            if(p!=null&&!p.sample()){
                var format=m.catalog.formats.getOrDefault(source,Compatibility.UNKNOWN);
                String stamp=format.label(Compatibility.HERE);
                int sw=measure(stamp,12,true)+16;
                box(x+cw-9-sw,yy+8,sw,22,8,INPUT);
                center(stamp,x+cw-9-sw/2,yy+19,12,format.different(Compatibility.HERE)?GOLD:format.low()<0?RED:HILITE,true,sw-4);
            }
            g.setClip(clip);
            edge(x,yy,cw,ch,15,selected?ACC:over?HILITE:c(0x2b3449),selected?2:1);
            if(selected){box(x+10,yy+10,22,22,11,ACC);icon("check",x+21,yy+21,15,LIGHT);}
            text(p==null?"Как в игре":p.source.label(),x+15,yy+ch-23,16,LIGHT,true,cw-92);
            String badge=p==null?"Свои":p.sample()?"Тема":Integer.toString(p.size);
            box(x+cw-70,yy+ch-35,57,24,8,c(0x28324a));center(badge,x+cw-42,yy+ch-23,12,HILITE,true,55);
            hit(id,x,yy,cw,ch,()->m.setBase(source),null,p==null?"Оставить активные паки и менять отдельные текстуры":measure(p.source.label(),16,true)>cw-92?p.source.label():"");
        }
        scroll("bases",side,start,area+1,h,total,vis,m.baseScroll/columns,columns);
        line(side,H-64,W-side,H-64,LINE,1);
        if(m.state.baseChosen)button("back","","К заменам",W-side-145,H-53,145,40,3,()->{m.choosing=false;m.baseQuery="";},"");
        else button("emptyBase","","Начать без пака",W-side-182,H-53,182,40,0,()->m.setBase(""),"Оставить активные ресурспаки");
        icon("folder",side+11,H-33,18,HILITE);
        text(m.missingBase()?"Предыдущая основа недоступна. Выбери другую.":"Свой пак можно перетащить в это окно или добавить через «Мои паки».",side+32,H-33,14,m.missingBase()?RED:MUTED,false,W-320);
    }
    void diagnostics(boolean exporting){
        int w=510,h=exporting?348:318,x=(W-w)/2,y=(H-h)/2;
        box(x,y,w,h,18,c(0x191e2d));edge(x,y,w,h,18,c(0x3a4563),1);
        hit("sheet",x,y,w,h,()->{},null,"");
        button("close","close","",x+w-50,y+11,38,38,5,()->m.popup(""),"");
        txt(exporting?"Экспорт ZIP":"Проверка текстур",x+24,y+32,21,LIGHT,true);
        if(exporting){
            txt("Для какой версии Minecraft собрать ресурспак?",x+24,y+71,15,MUTED,false);
            for(int i=0;i<Compatibility.VERSIONS.size();i++){
                int t=i;
                button("target"+i,t==m.exportTarget?"check":"",Compatibility.VERSIONS.get(t),
                    x+24+(i%3)*157,y+95+(i/3)*52,147,43,t==m.exportTarget?3:0,()->{m.exportTarget=t;m.dirty=true;},
                    t==Compatibility.HERE?"Текущая игра":"Формат "+Compatibility.FORMAT[t]);
            }
            boolean local=m.exportTarget==Compatibility.HERE;
            txt(local?"Для своей версии сохраняются и модели совместимой основы.":"Переносим только PNG и анимации по путям выбранной игры.",x+24,y+225,13,HILITE,true);
            txt("Пропущенные файлы будут в отчёте экспорта.",x+24,y+250,14,MUTED,false);
            button("saveAs","export","Собрать для "+Compatibility.VERSIONS.get(m.exportTarget),x+24,y+h-68,w-48,44,1,()->m.output(false,m.exportTarget),"Сохранить в resourcepacks");
        }else if(m.result!=null){
            var r=m.result;
            txt("Minecraft "+Compatibility.version()+"   •   Свои паки",x+24,y+71,15,MUTED,false);
            String[] labels={"PNG по пути игры","Не подходят для этой версии","Ошибки PNG и анимаций","Требуют своей модели или мода"};
            int[] n={r.ready(),r.omitted(),r.broken(),r.custom()};
            for(int i=0;i<4;i++){
                int yy=y+107+32*i;
                txt(labels[i],x+25,yy,15,LIGHT,false);center(""+n[i],x+w-63,yy,16,i==0?GREEN:i==2&&n[i]>0?RED:HILITE,true,68);
            }
            txt("Проверяем файлы и пути. Вид сложных моделей может отличаться.",x+24,y+232,13,MUTED,false);
            button("openAudit","folder","Открыть отчёт по файлам",x+24,y+h-65,w-48,43,1,()->m.host.folder(r.log()),"textures.txt");
        }
    }
    void specialOverlay(boolean author){
        int w=author?410:490,h=author?241:304,x=(W-w)/2,y=(H-h)/2;
        box(x,y,w,h,19,c(0x191e2d));edge(x,y,w,h,19,c(0x3a4563),1);
        hit("surface",x,y,w,h,()->{},null,"");
        button("cancel","close","",x+w-49,y+10,38,38,5,()->m.popup(""),"");
        if(author){
            icon("on",W/2,y+47,32,GOLD);
            center("Автор мода — Нефор",W/2,y+96,22,LIGHT,true,w-30);
            center("ТГК автора: @NeforYT",W/2,y+133,16,HILITE,true,w-30);
            button("copyTG","copy","Скопировать ссылку",W/2-111,y+173,222,42,3,()->{m.host.clipboard("https://t.me/NeforYT");m.toast("Ссылка скопирована",false);},"");
        }else{
            txt("Сортировка",x+23,y+30,20,LIGHT,true);
            var hint=java.util.List.of("Частота в руках, выбор текстур и доступность в паках","Сначала предметы и варианты из большего числа паков","От А до Я по названию предмета или пака");
            for(int i=0;i<3;i++){
                int j=i,sy=y+60+67*i;
                boolean selected=m.state.sort==i;
                box(x+15,sy,w-30,61,10,selected?c(0x27355a):on("order"+i)?LINE:INPUT);
                txt(Studio.ORDER.get(i),x+30,sy+19,15,LIGHT,true);
                text(hint.get(i),x+30,sy+42,13,MUTED,false,w-75);
                if(selected)icon("check",x+w-38,sy+22,18,HILITE);
                hit("order"+i,x+15,sy,w-30,62,()->{m.state.sort=j;m.popup("");m.refresh(true);m.saveSoon();},null,"");
            }
            txt("Избранное всегда идёт первым",x+25,y+h-23,13,MUTED,false);
        }
    }
    void sidebar(int top){
        box(x0,top,left,bottom-top,16,PANEL);
        int x=x0+14,w=left-28;
        txt("Предметы",x+3,top+29,20,LIGHT,true);
        button("onlyitems",m.onlyItems?"on":"star","",x+w-33,top+12,34,34,m.onlyItems?2:5,()->{m.onlyItems=!m.onlyItems;m.refresh(true);},"Предметы с избранным");
        field("q",m.q,"Найти предмет",x,top+57,w,40,"/");
        box(x,top+106,w,36,9,on("group")?c(0x30384e):c(0x202637));
        icon("filter",x+18,top+124,17,HILITE);text(GROUPS.get(m.group),x+34,top+124,13,LIGHT,true,w-56);icon("down",x+w-15,top+124,15,MUTED);
        hit("group",x,top+106,w,36,()->m.popup("category"),null,"");
        int y=top+154,avail=bottom-y-11,rh=46;
        visibleItems=max(1,avail/rh);
        m.is=max(0,min(m.is,m.items.size()-visibleItems));
        int last=min(m.items.size(),m.is+visibleItems);
        if(m.items.isEmpty()){
            center("Ничего не найдено",x+w/2,y+40,15,LIGHT,true,w);
            button("resetFilter","","Сбросить фильтры",x,y+65,w,38,3,()->{m.q="";m.onlyItems=false;m.group=0;m.refresh(true);},"");
        }
        for(int n=m.is;n<last;n++){
            Item it=m.items.get(n);String id="item"+n;
            int yy=y+(n-m.is)*rh,cy=yy+rh/2;
            boolean selected=it==m.current;
            if(selected||on(id))box(x-4,yy+2,w+8,rh-4,10,selected?c(0x27355c):c(0x202738));
            if(selected)box(x-4,cy-10,3,21,2,ACC);
            Skin cover=m.cover(it);
            art(m.preview(cover),x+21,cy,30,false);
            text(it.name,x+44,cy,14,selected?LIGHT:c(0xc5cde0),true,w-71);
            if(m.starred(it))icon("on",x+w-11,cy,15,GOLD);
            else if(m.choice(it)!=null)icon("check",x+w-11,cy,15,GREEN);
            else if(it.coverage>0)center(""+it.coverage,x+w-11,cy,12,selected?HILITE:MUTED,true,31);
            else if(selected)icon("next",x+w-10,cy,16,HILITE);
            hit(id,x-4,yy+2,w+8,rh-4,()->m.item(it),null,it.path.substring(7,it.path.length()-4));
        }
        scroll("items",x0,y,left-4,avail,m.items.size(),visibleItems,m.is,1);
    }
    void gallery(int top){
        Item current=m.current;
        String title=current==null?"Варианты":current.name;
        int n=m.options.size(),x=cx,ww=mid;
        int pill=measure(""+n,13,true)+22;
        int limit=ww-(ww<530?66:169)-pill;
        int tw=measure(title,23,true);
        text(title,x,top+22,23,LIGHT,true,limit);
        int px=x+min(tw,limit)+12;
        box(px,top+10,pill,25,9,c(0x232e50));center(""+n,px+pill/2,top+22,13,HILITE,true,pill);
        int favW=ww<530?40:143;
        button("only",m.onlyStars?"on":"star",favW>40?"Избранное":"",cx+ww-favW,top+3,favW,38,m.onlyStars?2:0,()->{m.onlyStars=!m.onlyStars;m.vs=0;m.variants();},"Только избранные варианты");
        int diceW=ww<530?40:143;
        field("pack",m.pack,"Поиск по названию пака",x,top+56,ww-diceW-10,40,"");
        button("random","dice",diceW>40?"Случайная":"",cx+ww-diceW,top+56,diceW,40,0,n==0?null:m::random,"Выбрать случайную текстуру");
        int y=top+114,h=bottom-y;
        int gap=12;
        cols=max(3,(ww+gap)/135);cols=min(cols,7);
        int cw=(ww-8+gap)/cols-gap;
        rows=max(1,(h+gap)/(min(161,cw+6)+gap));
        if(h>=260)rows=max(rows,2);
        if(h>=392)rows=max(rows,3);
        if(h>=536)rows=max(rows,4);
        cellH=min(184,(h+gap)/rows-gap);
        int totalRows=(n+cols-1)/cols;
        m.vs=min(max(0,totalRows-rows),max(0,m.vs/cols))*cols;
        if(n==0){
            icon("search",x+ww/2,y+h/2-50,36,DIM);
            center(m.onlyStars?"Нет избранных вариантов":"Нет подходящих текстур",x+ww/2,y+h/2,18,LIGHT,true,ww);
            if(current!=null)button("resetGrid","","Все варианты",x+ww/2-86,y+h/2+26,172,40,3,()->{m.onlyStars=false;m.pack="";m.variants();},"");
        }
        for(int i=m.vs;i<min(n,m.vs+cols*rows);i++){
            int k=i-m.vs;
            int xx=x+k%cols*(cw+gap),yy=y+k/cols*(cellH+gap);
            Skin s=m.options.get(i);Thumb t=m.preview(s);boolean selected=s.equals(m.effective(current)),star=m.star(s);
            String key="tile"+i,pin="pin"+i;
            boolean over=on(key)||on(pin);
            Color tint=t==null?ACC:c(t.tint());
            box(xx,yy,cw,cellH,14,selected?c(0x212f53):over?c(0x22293b):c(0x181c2a));
            Shape clip=g.getClip();g.clip(new RoundRectangle2D.Float(xx,yy,cw,cellH,28,28));
            int cy=yy+(cellH-24)/2+1;
            glow(xx+cw/2,cy,max(50,min(cw,cellH)*2/3),tint,over?92:53);
            int size=min(cw-46,cellH-48);
            if(t!=null)art(t,xx+cw/2-3,cy+4,size+(over?3:0),true);
            else center(m.previews.containsKey(s)?"Ошибка":"···",xx+cw/2,cy,14,MUTED,true,cw-16);
            g.setClip(clip);
            edge(xx,yy,cw,cellH,14,selected?c(0x849bff):over?c(0x6478a6):c(0x272d40),selected?2:1);
            if(selected){
                boolean base=m.choice(current)==null;
                box(xx+8,yy+8,20,20,10,base?c(0x376e70):ACC);icon(base?"layers":"check",xx+18,yy+18,14,Color.WHITE);
            }else if(s.equals(m.inherited(current)))icon("layers",xx+18,yy+18,16,GREEN);
            else if(current.copies(s)>1)txt("×"+current.copies(s),xx+9,yy+17,12,MUTED,true);
            if(t!=null&&!t.tag().isEmpty()){
                int tagW=min(cw-56,measure(t.tag(),11,true)+12);
                box(xx+(cw-tagW)/2,yy+5,tagW,19,6,INPUT);
                center(t.tag(),xx+cw/2,yy+15,11,t.model().equals("Модель")?GOLD:HILITE,true,tagW-4);
            }
            icon(star?"on":"star",xx+cw-20,yy+20,18,star||on(pin)?GOLD:over?LIGHT:c(0x60708c));
            center(s.label(),xx+cw/2,yy+cellH-19,14,over||selected?LIGHT:c(0xd0d8ec),true,cw-15);
            String help=t==null?"":switch(t.model()){
                case "Модель" -> "Сложная модель. При ручной замене берётся только PNG";
                case "3D" -> "Объёмная модель • приближённое превью";
                case "3D · PNG" -> "Переносится с моделью. В превью видна развёртка";
                default -> t.frames()>1?"Анимация • первый кадр по .mcmeta":"";
            };
            hit(key,xx,yy,cw,cellH,()->m.pick(s),()->m.pin(s),help);
            hit(pin,xx+cw-37,yy+2,35,35,()->m.pin(s),()->m.pin(s),star?"Убрать из избранного":"Добавить в избранное");
            cells.put(key,s);cells.put(pin,s);
        }
        scroll("grid",x,y,ww+1,h,totalRows,rows,m.vs/cols,cols);
    }
    void preview(int top){
        int height=bottom-top,ph=min(375,max(228,(int)(height*.54))),x=rx,w=right,center=x+w/2;
        box(x,top,w,ph,16,PANEL);
        Skin s=m.show();Thumb t=m.preview(s);
        int p=top+45,sz=ph-130;
        Color tint=t==null?ACC:c(t.tint());
        Shape saved=g.getClip();g.clip(new RoundRectangle2D.Float(x,top,w,ph,32,32));
        glow(center,p+sz/2,w*2/3,tint,65);
        for(int i=x+21;i<x+w-16;i+=16)for(int j=p+6;j<p+sz;j+=16)box(i,j,2,2,1,alpha(LIGHT,21));
        if(t!=null){
            if(!m.hand)art(t,center,p+sz/2,min(sz-4,w-38),true);
            else{
                int cell=min(w-30,240)/5;
                box(center-cell*5/2-2,p+sz/2-cell/2-2,cell*5+4,cell+4,7,c(0x0b0e1b));
                for(int i=-2;i<=2;i++){
                    int xx=center+i*cell,yy=p+sz/2;
                    box(xx-cell/2+1,yy-cell/2+1,cell-2,cell-2,5,c(0x30374a));
                    if(i==0){edge(xx-cell/2,yy-cell/2,cell,cell,5,HILITE,2);art(t,xx,yy,cell-6,false);}
                    else{
                        int index=i<0?i+2:i+1;
                        if(index<m.items.size())art(m.preview(m.cover(m.items.get(index))),xx,yy,cell-8,false);
                    }
                }
            }
        }
        g.setClip(saved);
        txt("Просмотр",x+17,top+25,16,LIGHT,true);
        button("mode",m.hand?"eye":"grid",m.hand?"Крупно":"В слоте",x+w-115,top+10,103,31,5,()->m.hand=!m.hand,"Переключить масштаб");
        if(s!=null){
            center(s.label(),center,top+ph-52,19,LIGHT,true,w-24);
            String info=t==null?(m.previews.containsKey(s)?"Ошибка PNG":""):t.width()+" × "+t.height()+"    ·    "+Compatibility.status(m.catalog,s,Compatibility.HERE);
            center(info,center,top+ph-24,13,Compatibility.skip(m.catalog,s,Compatibility.HERE)?GOLD:MUTED,false,w-18);
        }else center("Нет варианта",center,p+sz/2,15,MUTED,false,w-24);
        int y=top+ph+14,h=bottom-y;
        box(x,y,w,h,16,PANEL);
        txt("Замены",x+16,y+25,17,LIGHT,true);
        int n=m.state.selected.size();
        txt(""+n,x+105,y+25,15,HILITE,true);
        if(n>0)button("clear","trash","",x+w-44,y+8,34,34,5,()->m.popup("reset"),"Очистить сборку");
        int missing=m.missingCount(),start=y+48;
        if(missing>0){
            button("removeUnavailable","close","Убрать недоступные · "+missing,x+12,y+45,w-24,34,4,m::removeUnavailable,
                "Убрать из замен. Файлы паков сохранятся");
            start+=37;
        }
        int rh=missing>0?47:h<198?43:53,vis=max(1,(bottom-start-5)/rh);
        if(n==0){
            center("Выбери текстуру,",center,start+(h-48)/2-12,14,MUTED,false,w-10);
            center("чтобы заменить её в основе",center,start+(h-48)/2+10,14,MUTED,false,w-10);
        }
        m.cs=min(max(0,n-vis),m.cs);
        int k=0;
        var choices=reverseEntries(m.state.selected);
        if(missing>0)choices.sort(Comparator.comparing(e->!m.unavailable(e)));
        for(var e:choices){
            int i=k++;if(i<m.cs)continue;if(i>=m.cs+vis)break;
            String path=e.getKey(),id="pick"+i;
            Item it=m.catalog.items.get(path);
            Skin c=m.catalog.available(path,e.getValue());
            int yy=start+(i-m.cs)*rh,cy=yy+rh/2;
            if(on(id))box(x+8,yy+1,w-16,rh-2,8,c(0x242b3f));
            if(c==null){
                box(x+18,cy-14,28,28,8,alpha(RED,25));
                center("!",x+32,cy,17,RED,true,22);
            }else art(m.preview(c),x+32,cy,33,false);
            text(it==null?base(path):it.name,x+57,cy-9,13,LIGHT,true,w-101);
            text(c==null?"Источник недоступен":c.label(),x+57,cy+10,12,c==null?RED:MUTED,false,w-101);
            hit(id,x+8,yy,w-55,rh,()->m.jump(path),null,c==null?"Пропускается • "+e.getValue():"Перейти к предмету");
            button("remove"+i,"close","",x+w-43,cy-15,30,30,5,()->m.remove(path),"Убрать из сборки");
        }
        scroll("chosen",x,start,w-4,bottom-start-5,n,vis,m.cs,1);
    }
    void footer(){
        int y=(bottom+H)/2,xx=W-x0;
        line(x0,bottom+13,xx,bottom+13,LINE,1);
        y+=5;
        button("presets","layers","Пресеты",x0,y-21,139,42,0,()->{delete="";m.popup("presets");},"Сохранить сборку или обменяться кодом");
        button("undo","undo","",x0+150,y-21,42,42,0,m.history.isEmpty()?null:m::undo,"Отменить действие   Ctrl + Z");
        button("order","filter",Studio.ORDER.get(m.state.sort),x0+209,y-21,178,42,0,()->m.popup("order"),"Изменить сортировку");
        if(W>1090)txt("ПКМ — в избранное",x0+411,y,13,MUTED,false);
        button("export","export","Экспорт ZIP",xx-362,y-23,166,46,0,m.empty()||m.missingBase()?null:()->{m.exportTarget=Compatibility.HERE;m.popup("export");},"Выбрать версию Minecraft");
        button("apply","check",m.empty()&&m.host.active()?"Отключить":"Применить",xx-184,y-23,184,46,1,(m.empty()&&!m.host.active())||m.missingBase()?null:()->m.output(true),m.empty()?"Снять слой Resource Mix":"Включить в Minecraft");
    }
    void overlay(){
        hits.clear();cells.clear();scrolls.clear();regions.clear();
        box(0,0,W,H,0,new Color(5,7,15,184));
        String type=m.modal;
        if(!m.busy.isEmpty()){
            box(W/2-220,H/2-58,440,116,16,PANEL);
            center(m.busy,W/2,H/2-13,19,LIGHT,true,400);
            center(m.progress,W/2,H/2+17,14,MUTED,false,390);return;
        }
        hit("backdrop",0,0,W,H,()->m.popup(""),null,"");
        if(type.equals("binding")){
            int w=432,h=254,x=(W-w)/2,y=(H-h)/2;
            box(x,y,w,h,18,c(0x191e2d));edge(x,y,w,h,18,c(0x3a4563),1);
            hit("sheet",x,y,w,h,()->{},null,"");
            center("Клавиша открытия",W/2,y+33,21,LIGHT,true,w-60);
            box(W/2-76,y+61,152,57,12,c(0x29375f));edge(W/2-76,y+61,152,57,12,ACC,1);
            center(m.host.bindingLabel(),W/2,y+90,23,LIGHT,true,136);
            center("Нажми новую клавишу",W/2,y+148,16,HILITE,true,w-30);
            center("Изменение сохранится в управлении Minecraft.",W/2,y+171,13,MUTED,false,w-30);
            button("resetKey","","Сбросить на K",x+22,y+h-61,187,41,3,m.host::resetBinding,"");
            button("cancelKey","","Отмена   Esc",x+223,y+h-61,187,41,0,()->m.popup(""),"");
            return;
        }
        if(type.equals("export")||type.equals("report")){diagnostics(type.equals("export"));return;}
        if(type.equals("author")||type.equals("order")){specialOverlay(type.equals("author"));return;}
        boolean category=type.equals("category"),library=type.equals("library"),presets=type.equals("presets"),bundle=type.equals("bundle");
        int w=category?left:presets?550:library||bundle?550:424,h=category?336:presets?min(540,H-40):library?492:bundle?360:202;
        int x=category?x0:(W-w)/2,y=category?min(y0+139,H-h-18):(H-h)/2;
        box(x,y,w,h,17,c(0x191e2d));edge(x,y,w,h,17,c(0x374460),1);
        hit("dialog",x,y,w,h,()->{},null,"");
        if(category){
            for(int i=0;i<GROUPS.size();i++){
                int k=i,yy=y+8+40*i;
                if(on("grp"+i)||i==m.group)box(x+9,yy,w-18,39,9,i==m.group?c(0x2b3963):LINE);
                txt(GROUPS.get(i),x+23,yy+19,15,i==m.group?HILITE:LIGHT,true);
                if(i==m.group)icon("check",x+w-30,yy+20,17,HILITE);
                hit("grp"+i,x+9,yy,w-18,39,()->{m.group=k;m.popup("");m.refresh(true);},null,"");
            }
            return;
        }
        String title=presets?"Пресеты":library?"Мои паки":bundle?"JAR со своей коллекцией":"Убрать все замены?";
        txt(title,x+24,y+34,22,LIGHT,true);
        button("cancel","close","",x+w-56,y+14,38,38,5,()->m.popup(""),"Закрыть");
        if(bundle){
            int count=m.catalog==null?0:m.catalog.localPacks;
            txt("Из папки library   •   "+count+" паков",x+24,y+80,16,HILITE,true);
            txt("В JAR войдут текстуры, модели, другие визуальные файлы",x+24,y+114,14,LIGHT,false);
            txt("и имена паков библиотеки. Личные настройки, пресеты",x+24,y+136,14,LIGHT,false);
            txt("и содержимое resourcepacks останутся на компьютере.",x+24,y+158,14,LIGHT,false);
            txt("Проверь, что можешь распространять эти текстуры.",x+24,y+194,14,GOLD,false);
            txt("Файл появится в config/resourcemix/dist. Игроку понадобятся",x+24,y+227,14,MUTED,false);
            txt("только этот JAR и Fabric API под "+Compatibility.version()+".",x+24,y+249,14,MUTED,false);
            button("backlib","folder","Библиотека",x+24,y+292,192,44,0,()->m.popup("library"),"");
            button("generate","layers",count>0?"Собрать JAR":"Добавь паки в library",x+230,y+292,296,44,1,count>0?m::bundle:null,"");
        }else if(library){
            txt("Перетащи ZIP в окно или добавь паки в папку.",x+24,y+78,15,LIGHT,true);
            txt("В библиотеке можно хранить ZIP и распакованные паки.",x+24,y+104,14,MUTED,false);
            txt("Мод также читает resourcepacks, даже если пак выключен.",x+24,y+126,14,MUTED,false);
            button("openLib","folder","Открыть библиотеку",x+24,y+155,241,43,3,()->m.host.folder(m.store.library),"config/resourcemix/library");
            button("openPacks","folder","resourcepacks",x+277,y+155,249,43,0,()->m.host.folder(m.store.packs),"");
            if(m.catalog!=null){
                txt("Свои паки   "+m.catalog.external+"      /      Стартовые темы   20",x+24,y+232,15,LIGHT,true);
                int errors=m.catalog.warnings.size();
                if(errors>0){
                    text("Пропущено • "+errors+"    "+m.catalog.warnings.get(0),x+24,y+264,13,RED,false,374);
                    button("log","","Журнал",x+416,y+248,108,32,0,()->m.host.folder(m.store.dir.resolve("scan.log")),"");
                }else txt("Варианты из своих паков идут первыми после избранного.",x+24,y+262,14,MUTED,false);
                if(m.catalog.external>0)button("samples",m.hideSamples()?"check":"layers","Только мои паки",x+24,y+290,225,40,m.hideSamples()?3:0,()->{m.state.hideSamples=!m.state.hideSamples;m.refresh(true);m.bases();m.saveSoon();},"Скрыть стартовые темы из каталога");
                else txt("Перетащи один или несколько ZIP.",x+24,y+308,13,MUTED,false);
                button("bundle","layers","Собрать JAR",x+308,y+290,218,40,0,()->m.popup("bundle"),"Копия мода с вашей коллекцией");
            }
            button("audit","check","Проверить PNG",x+24,y+354,241,44,3,m.catalog.external>0?m::audit:null,"Проверить все свои паки для "+Compatibility.version());
            button("lastReport","folder","Отчёт экспорта",x+277,y+354,249,44,0,java.nio.file.Files.isRegularFile(m.store.dir.resolve("export.txt"))?()->m.host.folder(m.store.dir.resolve("export.txt")):null,"Последнее применение или экспорт");
            button("rescan","refresh","Обновить каталог",x+24,y+h-68,w-48,44,1,()->m.scan(java.util.List.of()),"F5");
        }else if(presets){
            field("preset",m.preset,"Название новой сборки",x+24,y+68,w-210,42,"");
            button("save","save","Сохранить",x+w-174,y+68,150,42,3,m::savePreset,"");
            int yy=y+123,avail=h-277,vis=max(1,avail/49),n=m.state.presets.size();
            m.ps=max(0,min(m.ps,n-vis));
            if(n==0)center("Здесь появятся сохранённые сборки",W/2,yy+avail/2,15,MUTED,false,w-60);
            int k=0;
            for(var e:reverseEntries(m.state.presets)){
                int i=k++;if(i<m.ps)continue;if(i>=m.ps+vis)break;
                String name=e.getKey(),id="load"+i;
                int sy=yy+(i-m.ps)*49;
                box(x+24,sy,w-48,44,10,on(id)?LINE:INPUT);
                icon("layers",x+46,sy+22,18,HILITE);
                text(name,x+68,sy+14,14,LIGHT,true,w-270);
                var origin=m.catalog.bases.get(m.catalog.equivalent(e.getValue().get("@base")));
                text(origin==null?"Как в игре":origin.source.label(),x+68,sy+32,12,MUTED,false,w-260);
                txt(""+(e.getValue().size()-(e.getValue().containsKey("@base")?1:0)),x+w-180,sy+22,14,MUTED,false);
                hit(id,x+24,sy,w-188,44,()->{m.use(e.getValue());m.toast("Загружено • "+name,false);},null,"Загрузить");
                button("del"+i,"trash",delete.equals(name)?"Удалить?":"",x+w-136,sy+4,108,36,delete.equals(name)?4:5,()->{
                    if(delete.equals(name)){m.state.presets.remove(name);m.saveSoon();delete="";}else delete=name;
                },"Нажмите дважды для удаления");
            }
            scroll("presets",x+20,yy,w-32,avail,n,vis,m.ps,1);
            line(x+24,y+h-143,x+w-24,y+h-143,LINE,1);
            txt("Поделиться сборкой",x+24,y+h-116,16,LIGHT,true);
            txt("Для кода нужны те же исходные паки. Без них передайте ZIP.",x+24,y+h-90,13,MUTED,false);
            button("copy","copy","Скопировать код",x+24,y+h-65,244,42,0,m::share,"");
            button("paste","paste","Из буфера",x+280,y+h-65,246,42,0,m::pasteCode,"");
        }else{
            txt("Основа и избранное сохранятся.",x+24,y+83,15,MUTED,false);
            button("stay","","Отмена",x+24,y+132,176,44,0,()->m.popup(""),"");
            button("yes","trash","Очистить",x+212,y+132,188,44,4,()->m.use(m.state.base.isEmpty()?Map.of():Map.of("@base",m.state.base)),"");
        }
    }
    void paint(int width,int height){
        if(surface==null||surface.getWidth()!=width||surface.getHeight()!=height)surface=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        W=1140;H=704;
        scale=min(width/(double)W,height/(double)H);
        g=surface.createGraphics();
        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,width,height);g.setComposite(AlphaComposite.SrcOver);
        g.translate((width-W*scale)/2,(height-H*scale)/2);g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        box(0,0,W,H,22,BG);
        g.clip(new RoundRectangle2D.Double(0,0,W,H,44,44));
        glow(W/2,0,490,c(0x445fc8),18);
        x0=20;y0=70;
        left=240;right=249;
        int gap=W>1250?23:16;
        cx=x0+left+gap;rx=W-x0-right;mid=rx-gap-cx;
        int top=y0+14;bottom=H-81;
        hits.clear();cells.clear();regions.clear();scrolls.clear();
        header();
        if(m.catalog!=null){if(m.choosing)chooser();else{sidebar(top);gallery(top);preview(top);footer();}}
        else center("Добавьте ресурспаки через «Мои паки»",W/2,H/2,18,LIGHT,true,W-100);
        if(!m.modal.isEmpty()||!m.busy.isEmpty())overlay();
        if(!m.message.isEmpty()){
            int w=min(W-56,measure(m.message,14,true)+46),y=H-72;
            box((W-w)/2,y,w,42,11,c(0x20283b));edge((W-w)/2,y,w,42,11,m.warning?RED:GREEN,1.3f);
            center(m.message,W/2,y+21,14,m.warning?RED:GREEN,true,w-24);
        }else{
            Hit h=at(mx,my);
            if(h!=null&&h.id.equals(hot)&&!h.tip.isEmpty()&&(!h.id.startsWith("item")||m.current!=null&&m.current.group>3)){
                int w=min(400,measure(h.tip,13,true)+22);
                int x=max(6,min(W-w-6,h.rect.x+h.rect.width/2-w/2)),y=h.rect.y<50?h.rect.y+h.rect.height+7:h.rect.y-37;
                box(x,y,w,31,8,c(0x343d54));center(h.tip,x+w/2,y+15,13,LIGHT,true,w-10);
            }
        }
        edge(0,0,W,H,22,c(0x3c4661),1.4f);g.dispose();m.dirty=false;
    }
    int lx(double ratio){return (int)floor((ratio-.5)*surface.getWidth()/scale+W*.5);}
    int ly(double ratio){return (int)floor((ratio-.5)*surface.getHeight()/scale+H*.5);}
}
