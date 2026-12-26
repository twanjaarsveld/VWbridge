package nl.twanjaarsveld.vwbridge;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
import java.util.Arrays;
public final class MapVisionSmoke{
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    static void stamp(int[] pixels,int w,int h,VwMapVision.Mask mask,int cx,int cy,double scale){
        for(int i=0;i<mask.dark.length;i++){int[] p=mask.dark[i];draw(pixels,w,h,cx+(int)Math.round(p[0]*scale),cy+(int)Math.round(p[1]*scale),0xff171c29);}
        for(int i=0;i<mask.bright.length;i++){int[] p=mask.bright[i];draw(pixels,w,h,cx+(int)Math.round(p[0]*scale),cy+(int)Math.round(p[1]*scale),0xfffafafa);}
    }
    static void draw(int[] a,int w,int h,int x,int y,int c){for(int dy=-1;dy<=0;dy++)for(int dx=-1;dx<=0;dx++)if(x+dx>=0&&y+dy>=0&&x+dx<w&&y+dy<h)a[(y+dy)*w+x+dx]=c;}
    public static void main(String[] args)throws Exception{
        int w=626,h=1536;int[] p=new int[w*h];Arrays.fill(p,0xffeeeeee);
        req(VwMapVision.detect(new VwMapVision.Frame(w,h,p),1440,true,true)==null,"blank screen is not a map control");
        stamp(p,w,h,VwMapVision.CAR,552,900,1);
        VwMapVision.Hit hit=VwMapVision.detect(new VwMapVision.Frame(w,h,p),1440,true,true);
        req(hit!=null&&hit.action==VwMapVision.Action.CAR&&Math.abs(hit.y-900)<5,"floating car detected at moved position");
        Arrays.fill(p,0xffeeeeee);stamp(p,w,h,VwMapVision.SHARE,294,1370,1);
        req(VwMapVision.share(new VwMapVision.Frame(w,h,p),1440)==null,"isolated Share cannot trigger");
        stamp(p,w,h,VwMapVision.ROUTE,117,1370,1);
        hit=VwMapVision.share(new VwMapVision.Frame(w,h,p),1440);
        req(hit!=null&&Math.abs(hit.x-294)<5,"paired Route and Share identified");
        req(VwMapVision.vehicleShare(new VwMapVision.Frame(w,h,p),1440)==null,"generic map POI Route / Share cannot be imported as vehicle GPS");
        VwMapVision.Hit other=VwMapVision.detect(new VwMapVision.Frame(w,h,p),1440,true,true);
        req(other!=null&&other.action==VwMapVision.Action.OTHER_PANEL,"other location panel is recognized as non-vehicle");
        stamp(p,w,h,VwMapVision.PARKED_LABEL,99,1246,1);
        stamp(p,w,h,VwMapVision.BATTERY_ICON,44,1286,1);
        req(VwMapVision.vehicleShare(new VwMapVision.Frame(w,h,p),1440)!=null,"only vehicle panel with parked label and battery pictogram is accepted");
        // A vehicle panel with translated/changed button text: only actual icons
        // and battery/selected-marker evidence remain. No vehicle name/address.
        Arrays.fill(p,0xffeeeeee);
        stamp(p,w,h,VwMapVision.ROUTE,117,1370,1);
        stamp(p,w,h,VwMapVision.SHARE,294,1370,1);
        for(int yy=1354;yy<=1386;yy++)for(int xx=282;xx<=347;xx++)p[yy*w+xx]=0xfffafafa;
        for(int yy=1354;yy<=1386;yy++)for(int xx=93;xx<=166;xx++)p[yy*w+xx]=0xff171c29;
        stamp(p,w,h,VwMapVision.BATTERY_ICON,44,1286,1);
        req(VwMapVision.localizedVehicleShare(new VwMapVision.Frame(w,h,p),1440)==null,"no selected vehicle marker: cannot share other POI");
        stamp(p,w,h,VwMapVision.PIN,313,522,1);
        VwMapVision.Hit localized=VwMapVision.localizedVehicleShare(new VwMapVision.Frame(w,h,p),1440);
        req(localized!=null&&localized.iconOnly&&Math.abs(localized.x-257)<6,"localized vehicle panel uses Share pictogram instead of words");
        req(VwMapVision.detectRecenterFirst(new VwMapVision.Frame(w,h,p),1440,false,false,true).action==VwMapVision.Action.SHARE,"post marker navigation prioritizes verified Share");
        for(int yy=1268;yy<=1304;yy++)for(int xx=28;xx<=61;xx++)p[yy*w+xx]=0xffeeeeee;
        req(VwMapVision.localizedVehicleShare(new VwMapVision.Frame(w,h,p),1440)==null,"no vehicle battery icon: reject POI despite selected marker");
        if(args.length>0){
            BufferedImage image=ImageIO.read(new File(args[0]));VwMapVision.Frame real=new VwMapVision.Frame(image.getWidth(),image.getHeight(),image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth()));
            VwMapVision.Hit share=VwMapVision.share(real,1440),car=VwMapVision.car(real,1440),pin=VwMapVision.pin(real,1440);
            req(share!=null&&Math.abs(share.x-294)<5&&Math.abs(share.y-1370)<5,"real VW screenshot Share");
            VwMapVision.Hit icon=VwMapVision.localizedVehicleShare(real,1440);
            req(icon!=null&&Math.abs(icon.x-257)<6,"real VW screenshot language-independent Share glyph");
            int[] changed=real.rgb.clone();
            for(int y=1229;y<=1263;y++)for(int x=34;x<=165;x++)changed[y*w+x]=0xfffafafa;
            for(int y=1354;y<=1386;y++)for(int x=282;x<=347;x++)changed[y*w+x]=0xfffafafa;
            for(int y=1354;y<=1386;y++)for(int x=93;x<=166;x++)changed[y*w+x]=0xff171c29;
            req(VwMapVision.localizedVehicleShare(new VwMapVision.Frame(w,h,changed),1440)!=null,"real VW panel with localized words removed still shares");
            req(car!=null&&Math.abs(car.x-551)<5&&Math.abs(car.y-869)<5,"real VW screenshot floating car");
            req(pin!=null&&Math.abs(pin.x-313)<5&&Math.abs(pin.y-522)<5,"real VW screenshot vehicle pin");
        }
        for(int i=1;i<args.length;i++){
            BufferedImage image=ImageIO.read(new File(args[i]));
            VwMapVision.Frame frame=new VwMapVision.Frame(image.getWidth(),image.getHeight(),image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth()));
            VwMapVision.Hit detected=VwMapVision.detect(frame,1440,true,true);
            if(i<=2)req(detected!=null&&detected.action==VwMapVision.Action.PIN&&Math.abs(detected.x-313)<6&&Math.abs(detected.y-(i==1?613:357))<8,"actual map state "+i+" finds dark vehicle pin at moving position");
            else req(detected!=null&&detected.action==VwMapVision.Action.SHARE,"actual vehicle details screen selects Share");
        }
    }
}
