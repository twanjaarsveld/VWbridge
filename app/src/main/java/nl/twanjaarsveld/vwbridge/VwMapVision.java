package nl.twanjaarsveld.vwbridge;

import java.util.*;

/** On-device map control detector. Sparse light/dark feature masks of the supplied
 * control icons only; no map, address, vehicle data or screenshots are embedded. */
final class VwMapVision {
    static final int WIDTH=626;
    enum Action { SHARE, CAR, PIN, OTHER_PANEL, NONE }
    static final class Hit {
        final Action action;final int x,y;final double score,scale;final boolean iconOnly;
        Hit(Action a,int x,int y,double s,double scale){this(a,x,y,s,scale,false);}
        Hit(Action a,int x,int y,double s,double scale,boolean iconOnly){action=a;this.x=x;this.y=y;score=s;this.scale=scale;this.iconOnly=iconOnly;}
        boolean close(Hit other){return other!=null&&action==other.action&&Math.abs(x-other.x)<12&&Math.abs(y-other.y)<12;}
    }
    static final class Frame {
        final int w,h;final int[] rgb;final byte[] lum;
        Frame(int w,int h,int[] pixels){
            this.w=w;this.h=h;rgb=pixels;lum=new byte[pixels.length];
            for(int i=0;i<pixels.length;i++){int p=pixels[i];lum[i]=(byte)((((p>>16)&255)+((p>>8)&255)+(p&255))/3);}
        }
        int gray(int x,int y){return x<0||y<0||x>=w||y>=h?128:lum[y*w+x]&255;}
    }
    static final class Mask {
        final int step,w,h;final int[][] dark,bright;
        Mask(int step,String... rows){
            this.step=step;w=(rows[0].length()-1)*step;h=(rows.length-1)*step;
            List<int[]> d=new ArrayList<>(),b=new ArrayList<>();
            for(int j=0;j<rows.length;j++)for(int i=0;i<rows[j].length();i++){
                char c=rows[j].charAt(i);if(c=='#'||c=='.'){
                    int[] sample={i*step-w/2,j*step-h/2};
                    if(c=='#')d.add(sample);else b.add(sample);
                }
            }
            dark=d.toArray(new int[0][]);bright=b.toArray(new int[0][]);
        }
        // Isolate only the localized button pictogram, excluding its text.
        Mask(Mask source,int left,int top,int right,int bottom){
            step=source.step;w=right-left;h=bottom-top;
            int cx=(left+right)/2,cy=(top+bottom)/2;
            dark=crop(source.dark,left,top,right,bottom,cx,cy);
            bright=crop(source.bright,left,top,right,bottom,cx,cy);
        }
        static int[][] crop(int[][] a,int l,int t,int r,int b,int x,int y){
            List<int[]> result=new ArrayList<>();
            for(int[] p:a)if(p[0]>=l&&p[0]<=r&&p[1]>=t&&p[1]<=b)result.add(new int[]{p[0]-x,p[1]-y});
            return result.toArray(new int[0][]);
        }
    }
    static final Mask CAR=new Mask(2,
        "............................",
        "............................",
        "............................",
        "............................",
        "............................",
        "............................",
        "........ ##########.........",
        "....... #......... #........",
        ".......#........... #.......",
        ".......#............#.......",
        "....#### .........  ####....",
        "......############## #......",
        ".....# ..............# .....",
        ".....#................#.....",
        ".....#................#.....",
        ".... #####...##...#####.....",
        ".... #.......# .......#.....",
        ".... #................#.....",
        ".... #................#.....",
        ".... #..############..#.....",
        ".... #..#          #..#.....",
        ".....####..........####.....",
        "............................",
        "............................",
        "............................",
        "............................",
        "............................",
        "............................");
    static final Mask PIN=new Mask(2,
        "... ####..... ### ....",
        ".. ## ..........###...",
        "..##.............###..",
        "###............... # .",
        "##.................##.",
        "##..................##",
        "#......########.....##",
        "#.....# ......# .... #",
        "#... ##....... ##....#",
        " .... ##########.....#",
        ".....########### ....#",
        " .......##.###.......#",
        "#....############....#",
        "#....############... #",
        "#....############...##",
        "##...##.......###.. # ",
        "## ................## ",
        "### ..............##..",
        "#####............## ..",
        "###### ........### ...");
    static final Mask SHARE=new Mask(2,
        "........  ########################################################  .........",
        "..... ########################################################### #### ......",
        "....## .............................................................. ##.....",
        ".. # .................................................................. ##...",
        ". #......................................................................##..",
        " #........................................................................# .",
        "#..........................................................................#.",
        "#..........................................................................##",
        "............................................................................#",
        "............................................................................#",
        "..................... ## ..............#.....................................",
        "................###..#..#........####..#.....................................",
        "...............# .#######........#.....#.....................................",
        "...............#...#..  .........#.....#### ..### ..###..###.................",
        "...............#.. #............. ## ..#...#.....#..#...#...#................",
        "............... #######.............# .#...#.. ###..#...#####................",
        "....................## #............ #.#...#.# ..#..#...#....................",
        ".................... ###.........#..#..#...#. #. #..#...##.. ............... ",
        ".....................  ...........##...#...#.. #. #.#.... # ................#",
        "............................................................................#",
        "#..........................................................................##",
        "##........................................................................ #.",
        ".# ...................................................................... #..",
        "..##.................................................................... #...",
        "...##..................................................................##....",
        ".... ## ............................................................ ###.....",
        "...... ############################################################## .......");
    static final Mask ROUTE=new Mask(2,
        "......... ########################################################### ..........",
        "......###################################################################.......",
        ".... ######################################################################.....",
        "...#########################################################################....",
        "..###########################################################################...",
        ".#############################################################################..",
        " ##############################################################################.",
        "###############################################################################.",
        "################################################################################",
        "########################..######################################################",
        "#####################.... ######################################################",
        "################## .. ##.#########.....#########################################",
        "################...#####.#########.###.################.########################",
        "################.. ####. #########.###.## ... ##.## .#...##....#################",
        "##################...##.##########.....##.###.##.## .##.##. ##.#################",
        "####################.#..##########.# .###.###.##.## .##.##.....#################",
        "####################.#.###########.##. ##.###.##.## .##.##.#####################",
        "#################### ..###########.###.##. # .##.##..##.###.##.#################",
        "#####################.############.####.## . ####..#.##..###..##################",
        "################################################################################",
        "###############################################################################.",
        ".############################################################################# .",
        ". ############################################################################..",
        ".. ##########################################################################...",
        "... ########################################################################....",
        ".....#####################################################################......",
        ".......#################################################################........");

    static final Mask PIN_UNSELECTED=new Mask(2,
        "       ######        ",
        "     ##########      ",
        "    #############    ",
        "   ###############   ",
        "  #################  ",
        " ##################. ",
        " #####........###### ",
        "######.#######.#####.",
        "#### . #######.. ### ",
        "#####...........#### ",
        "#####.......... #####",
        "####### ..#..## #### ",
        "#### ...........####.",
        " ### ...........####.",
        " ### ..       ..#### ",
        " ### ..#######..###. ",
        "  ################.  ",
        "   ##############    ",
        "    ############.    ",
        "     .######## .     ",
        "       ..  ...       ");
    static final Mask PARKED_LABEL=new Mask(2,
        "...................................................................",
        "...................................................................",
        "..### .............#.............. #...............................",
        "..#.. #............#..............  .........  ....................",
        "..#...#............#.............. #...............................",
        "..#...#..### ..###.#..#..####..#####....####.  .#####.. ###..####..",
        "..#####.....#..#...#.#..#...#.##.. #....#....  .#...#..#....#...#..",
        "..#......####..#...##...#####.#... #.... ##..# .#...#..#....#####..",
        "..#.....#...#..#...# #..#.....# .. #.......#.# .#...#..#....#......",
        "..#.....## ##..#...#. #..#  #..#  ##....#  #.# .#...#.. #  . #  #..",
        ".. ......  . .. ... ..  ..  .... .. .....  .. .. ... ....  ...  ...",
        "...................................................................",
        "...................................................................",
        "...................................................................");
    static final Mask BATTERY_ICON=new Mask(2,
        ".............",
        ".............",
        ".....###.....",
        "....#####....",
        "...# ... #...",
        "...#.....# ..",
        "...#..#..# ..",
        "...#.## .# ..",
        "...#..##.# ..",
        "...#..#..# ..",
        "...#.....# ..",
        "...##   ##...",
        "... ##### ...",
        ".............",
        ".............");
    static final Mask SHARE_ICON=new Mask(SHARE,-50,-15,-24,15);
    static final Mask ROUTE_ICON=new Mask(ROUTE,-50,-15,-22,15);
    static final double[] SCALES={1,.9,1.1,.8,1.2,.7,1.35,1.5};
    static final double[] SHARE_SCALES={1,.9,1.1,.8,1.2,.7,1.35,1.5,.6,.5,.42};
    // Score dark and bright points separately, so a plain white/black box cannot match.
    static double score(Frame f,Mask m,int x,int y,double scale,boolean coarse){
        int dx=(int)Math.ceil(m.w*scale/2),dy=(int)Math.ceil(m.h*scale/2);
        if(x-dx<0||y-dy<0||x+dx>=f.w||y+dy>=f.h)return 0;
        int stride=coarse?Math.max(1,m.dark.length/28):1;
        double dark=0;int n=0;
        for(int i=0;i<m.dark.length;i+=stride){
            int[] p=m.dark[i];int px=x+(int)Math.round(p[0]*scale),py=y+(int)Math.round(p[1]*scale);int g=f.gray(px,py);
            if(coarse&&g>=130)g=Math.min(g,Math.min(Math.min(f.gray(px-1,py),f.gray(px+1,py)),Math.min(f.gray(px,py-1),f.gray(px,py+1))));
            dark+=g<130?1:g<175?.4:0;n++;
        }
        dark/=n;if(dark<(coarse?.48:.66))return 0;
        stride=coarse?Math.max(1,m.bright.length/28):1;
        double white=0;n=0;
        for(int i=0;i<m.bright.length;i+=stride){
            int[] p=m.bright[i];int px=x+(int)Math.round(p[0]*scale),py=y+(int)Math.round(p[1]*scale);int g=f.gray(px,py);
            if(coarse&&g<=185)g=Math.max(g,Math.max(Math.max(f.gray(px-1,py),f.gray(px+1,py)),Math.max(f.gray(px,py-1),f.gray(px,py+1))));
            white+=g>185?1:g>145?.4:0;n++;
        }
        white/=n;if(white<(coarse?.60:.72))return 0;
        return (.58*dark+.42*white);
    }
    static Hit find(Frame f,Mask m,Action action,int l,int t,int r,int b,double min){
        return find(f,m,action,l,t,r,b,min,SCALES);
    }
    static Hit find(Frame f,Mask m,Action action,int l,int t,int r,int b,double min,double[] scales){
        List<Hit> near=new ArrayList<>();
        t=Math.max(0,t);b=Math.min(f.h,b);l=Math.max(0,l);r=Math.min(f.w,r);
        // Keep only a handful of plausible clusters for full-resolution refinement.
        for(double scale:scales){
            for(int y=t;y<b;y+=3)for(int x=l;x<r;x+=3){
                double c=score(f,m,x,y,scale,true);
                if(c<.67)continue;
                double s=0;int bx=x,by=y;
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    double candidate=score(f,m,x+dx,y+dy,scale,false);
                    if(candidate>s){s=candidate;bx=x+dx;by=y+dy;}
                }
                if(s<min-.10)continue;
                Hit hit=new Hit(action,bx,by,s,scale);
                boolean merged=false;
                for(int i=0;i<near.size();i++){
                    Hit old=near.get(i);
                    if(Math.abs(x-old.x)<Math.max(8,m.w*.15)&&Math.abs(y-old.y)<Math.max(8,m.h*.2)){
                        if(s>old.score)near.set(i,hit);merged=true;break;
                    }
                }
                if(!merged)near.add(hit);
                if(near.size()>16){near.sort((a,z)->Double.compare(z.score,a.score));near.remove(near.size()-1);}
            }
        }
        near.sort((a,z)->Double.compare(z.score,a.score));
        Hit best=null,second=null;
        for(Hit candidate:near){
            Hit fine=candidate;
            for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){
                int x=candidate.x+dx,y=candidate.y+dy;double s=score(f,m,x,y,candidate.scale,false);
                if(s>fine.score)fine=new Hit(action,x,y,s,candidate.scale);
            }
            if(best==null||fine.score>best.score){
                if(best!=null&&!best.close(fine))second=best;
                best=fine;
            }else if(!fine.close(best)&&(second==null||fine.score>second.score))second=fine;
        }
        if(best==null||best.score<min)return null;
        if(second!=null&&second.score>=min&&best.score-second.score<.035)return null;
        return best;
    }
    static Hit share(Frame f,int navY){
        // Locate filled Route first; its broad dark fill survives resampling better
        // than the thin outline of Share. Verify the partner on the same row.
        Hit route=find(f,ROUTE,Action.SHARE,(int)(f.w*.09),(int)(navY*.57),(int)(f.w*.36),navY-15,.82);
        if(route!=null){
            int expectedX=route.x+(int)Math.round(177*route.scale);
            Hit best=null;
            for(int dy=-6;dy<=6;dy++)for(int dx=-16;dx<=16;dx++){
                int x=expectedX+dx,y=route.y+dy;
                double confidence=score(f,SHARE,x,y,route.scale,false);
                if(confidence>=.80&&(best==null||confidence>best.score))best=new Hit(Action.SHARE,x,y,confidence,route.scale);
            }
            if(best!=null)return best;
        }
        // Alternative order when the filled pill was harder to match.
        Hit share=find(f,SHARE,Action.SHARE,(int)(f.w*.38),(int)(navY*.57),(int)(f.w*.63),navY-15,.82);
        if(share==null)return null;
        int expectedX=share.x-(int)Math.round(177*share.scale);
        double best=0;
        for(int dy=-5;dy<=5;dy++)for(int dx=-12;dx<=12;dx++)
            best=Math.max(best,score(f,ROUTE,expectedX+dx,share.y+dy,share.scale,false));
        return best>=.79?share:null;
    }
    static boolean vehiclePanel(Frame f,Hit share){
        if(share==null||share.action!=Action.SHARE)return false;
        int parkedX=share.x-(int)Math.round(195*share.scale),parkedY=share.y-(int)Math.round(124*share.scale);
        int batteryX=share.x-(int)Math.round(250*share.scale),batteryY=share.y-(int)Math.round(84*share.scale);
        double parked=0,battery=0;
        // Exact fixed English label and battery symbol. No address or actual
        // vehicle name/number is part of these signatures.
        for(int dy=-14;dy<=14;dy++)for(int dx=-10;dx<=10;dx++){
            parked=Math.max(parked,score(f,PARKED_LABEL,parkedX+dx,parkedY+dy,share.scale,false));
            battery=Math.max(battery,score(f,BATTERY_ICON,batteryX+dx,batteryY+dy,share.scale,false));
        }
        return parked>=.74&&battery>=.75;
    }
    /** Locale-independent fallback ONLY after the bridge tapped the vehicle marker.
     * Requires selected vehicle pin, the vehicle battery pictogram and two distinct
     * Route/Share icons on the same bottom row. Never accept a generic POI pair. */
    static Hit localizedVehicleShare(Frame f,int navY){
        Hit share=find(f,SHARE_ICON,Action.SHARE,(int)(f.w*.18),Math.max((int)(navY*.70),navY-150),(int)(f.w*.80),navY-10,.86,SHARE_SCALES);
        if(share==null)return null;
        double scale=share.scale;
        int left=Math.max(8,share.x-(int)(240*scale)),right=share.x-(int)(80*scale);
        double routeScore=0;int routeX=0;
        for(int x=left;x<right;x++)for(int dy=-5;dy<=5;dy++){
            double c=score(f,ROUTE_ICON,x,share.y+dy,scale,false);
            if(c>routeScore){routeScore=c;routeX=x;}
        }
        if(routeScore<.84)return null;
        // Both glyphs must be in the actual outlined/filled button interiors.
        if(f.gray(share.x+(int)(25*scale),share.y-(int)(17*scale))<185||
           f.gray(routeX+(int)(25*scale),share.y-(int)(17*scale))>130)return null;
        Hit battery=find(f,BATTERY_ICON,Action.SHARE,Math.max(3,routeX-(int)(65*scale)),
            Math.max((int)(navY*.50),share.y-(int)(170*scale)),routeX+(int)(18*scale),share.y-(int)(35*scale),.83,SHARE_SCALES);
        if(battery==null||Math.abs(battery.scale-scale)>.26)return null;
        // Require the selected white car marker (not the dark unselected car).
        // It must be on the map above the battery row, not a nearby charger.
        Hit selected=find(f,PIN,Action.PIN,(int)(f.w*.26),(int)(navY*.08),(int)(f.w*.74),
            Math.min(battery.y-(int)(35*scale),(int)(navY*.80)),.86,SHARE_SCALES);
        if(selected==null)return null;
        return new Hit(Action.SHARE,share.x,share.y,Math.min(share.score,routeScore),scale,true);
    }
    static Hit vehicleShare(Frame f,int navY){
        Hit h=share(f,navY);return vehiclePanel(f,h)?h:null;
    }
    static Hit car(Frame f,int navY){return find(f,CAR,Action.CAR,(int)(f.w*.79),(int)(navY*.20),(int)(f.w*.96),navY-25,.82);}
    static Hit pin(Frame f,int navY){
        Hit a=find(f,PIN_UNSELECTED,Action.PIN,(int)(f.w*.23),(int)(navY*.12),(int)(f.w*.77),(int)(navY*.82),.83);
        Hit b=find(f,PIN,Action.PIN,(int)(f.w*.32),(int)(navY*.16),(int)(f.w*.68),(int)(navY*.78),.84);
        if(a!=null&&b!=null&&!a.close(b)&&Math.abs(a.score-b.score)<.05)return null;
        return a==null?b:b==null||a.score>b.score?a:b;
    }
    static Hit detectRecenterFirst(Frame f,int navY,boolean allowCar,boolean allowPin){
        return detectRecenterFirst(f,navY,allowCar,allowPin,false);
    }
    static Hit detectRecenterFirst(Frame f,int navY,boolean allowCar,boolean allowPin,boolean afterMarker){
        Hit result=detect(f,navY,allowCar,allowPin);
        if(afterMarker&&(result==null||result.action!=Action.SHARE)){
            Hit localized=localizedVehicleShare(f,navY);if(localized!=null)return localized;
        }
        if(result!=null&&result.action==Action.PIN&&allowCar){Hit recenter=car(f,navY);if(recenter!=null)return recenter;}
        return result;
    }
    static Hit detect(Frame f,int navY,boolean allowCar,boolean allowPin){
        if(f.w!=WIDTH||navY<f.h*.45||navY>f.h)return null;
        Hit share=share(f,navY);
        if(share!=null){
            if(vehiclePanel(f,share))return share;
            return new Hit(Action.OTHER_PANEL,share.x,share.y,share.score,share.scale);
        }
        // Only a confirmed vehicle details sheet is shareable. The small vehicle pin opens details directly. The floating car button
        // recentres the map when the pin is not yet visible.
        if(allowPin){Hit pin=pin(f,navY);if(pin!=null)return pin;}
        return allowCar?car(f,navY):null;
    }
}
