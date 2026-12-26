package studio.resourcemix;

import com.google.gson.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;

/** Approximate orthographic view for a single sheet. The game renders the actual geometry. */
final class ShapePreview {
    record Face(double depth,double[][] points,double[] uv,int turn){}
    static final int SIZE=144;
    static double[] numbers(JsonObject o,String name,double... defaults){
        if(o==null||!o.has(name))return defaults;
        JsonArray list=o.getAsJsonArray(name);double[] r=new double[list.size()];
        for(int i=0;i<r.length;i++)r[i]=list.get(i).getAsDouble();
        return r;
    }
    static void rotate(double[] p,int axis,double angle,double[] origin){
        if(angle==0)return;
        int i=(axis+1)%3,j=(axis+2)%3;
        double s=Math.sin(Math.toRadians(angle)),c=Math.cos(Math.toRadians(angle));
        double a=p[i]-origin[i],b=p[j]-origin[j];
        p[i]=origin[i]+c*a-s*b;p[j]=origin[j]+s*a+c*b;
    }
    static BufferedImage render(BufferedImage tex,JsonObject model){
        try{
            var display=model.getAsJsonObject("display");
            var gui=display==null?null:display.getAsJsonObject("gui");
            double[] angles=numbers(gui,"rotation",0,0,0),sc=numbers(gui,"scale",1,1,1),origin={0,0,0};
            double x0=Double.POSITIVE_INFINITY,y0=x0,x1=-x0,y1=-x0;
            var faces=new ArrayList<Face>();
            for(var entry:model.getAsJsonArray("elements")){
                var e=entry.getAsJsonObject();
                double[] a=numbers(e,"from"),b=numbers(e,"to");
                var rot=e.getAsJsonObject("rotation");
                double[][] v=new double[8][3];
                for(int i=0;i<8;i++){
                    double[] p=v[i];
                    for(int k=0;k<3;k++)p[k]=((i>>k)&1)==0?a[k]:b[k];
                    if(rot!=null)rotate(p,"xyz".indexOf(rot.get("axis").getAsString()),rot.get("angle").getAsDouble(),numbers(rot,"origin"));
                    for(int k=0;k<3;k++)p[k]=(p[k]-8)*sc[k];
                    for(int k=2;k>=0;k--)rotate(p,k,angles[k],origin);
                    p[1]=-p[1];
                    x0=Math.min(x0,p[0]);y0=Math.min(y0,p[1]);x1=Math.max(x1,p[0]);y1=Math.max(y1,p[1]);
                }
                for(var item:e.getAsJsonObject("faces").entrySet()){
                    var f=item.getValue().getAsJsonObject();
                    String side=item.getKey();
                    int[] idx=switch(side){
                        case "south"->new int[]{6,7,5,4};
                        case "north"->new int[]{3,2,0,1};
                        case "west"->new int[]{2,6,4,0};
                        case "east"->new int[]{7,3,1,5};
                        case "up"->new int[]{2,3,7,6};
                        default->new int[]{4,5,1,0};
                    };
                    double[][] q={v[idx[0]],v[idx[1]],v[idx[2]],v[idx[3]]};
                    double cross=(q[1][0]-q[0][0])*(q[3][1]-q[0][1])-(q[3][0]-q[0][0])*(q[1][1]-q[0][1]);
                    if(cross<=1e-7)continue;
                    var fallback=switch(side){
                        case "south"->new double[]{a[0],16-b[1],b[0],16-a[1]};
                        case "north"->new double[]{16-b[0],16-b[1],16-a[0],16-a[1]};
                        case "west"->new double[]{a[2],16-b[1],b[2],16-a[1]};
                        case "east"->new double[]{16-b[2],16-b[1],16-a[2],16-a[1]};
                        case "up"->new double[]{a[0],a[2],b[0],b[2]};
                        default->new double[]{a[0],16-b[2],b[0],16-a[2]};
                    };
                    double[] uv=numbers(f,"uv",fallback);
                    if(uv[0]==uv[2]||uv[1]==uv[3])continue;
                    int turn=f.has("rotation")?f.get("rotation").getAsInt()/90:0;
                    faces.add(new Face((q[0][2]+q[2][2])*.5,q,uv,turn));
                }
            }
            if(faces.isEmpty()||faces.size()>900||Math.max(x1-x0,y1-y0)<1e-6)return null;
            faces.sort(Comparator.comparingDouble(Face::depth));
            var out=new BufferedImage(SIZE,SIZE,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=out.createGraphics();
            try{
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                double unit=(SIZE-4)/Math.max(x1-x0,y1-y0);
                g.translate((SIZE-(x0+x1)*unit)/2,(SIZE-(y0+y1)*unit)/2);
                g.scale(unit,unit);
                for(Face face:faces){
                    double[][] p=face.points;double[] uv=face.uv;
                    double[] a=p[(4-face.turn)%4],b=p[(5-face.turn)%4],d=p[(7-face.turn)%4];
                    var clip=new Path2D.Double();
                    clip.moveTo(p[0][0],p[0][1]);
                    for(int i=1;i<4;i++)clip.lineTo(p[i][0],p[i][1]);
                    clip.closePath();g.setClip(clip);
                    var xf=new AffineTransform(b[0]-a[0],b[1]-a[1],d[0]-a[0],d[1]-a[1],a[0],a[1]);
                    xf.scale(1/(uv[2]-uv[0]),1/(uv[3]-uv[1]));
                    xf.translate(-uv[0],-uv[1]);xf.scale(16d/tex.getWidth(),16d/tex.getHeight());
                    g.drawImage(tex,xf,null);
                }
            }finally{g.dispose();}
            for(int i=0;i<SIZE;i+=2)for(int j=0;j<SIZE;j+=2)if((out.getRGB(i,j)>>>24)>20)return out;
        }catch(RuntimeException ignored){}
        return null;
    }
}
