package nl.twanjaarsveld.vwbridge;

/** Maps a screenshot's pixel coordinates to Android gesture coordinates. */
final class VwMapCaptureGeometry {
    static boolean sameAspect(int sw,int sh,int w,int h){
        if(sw<=0||sh<=0||w<=0||h<=0)return false;
        return Math.abs((double)sw/sh/( (double)w/h)-1)<.025;
    }
    static boolean fullScreen(int l,int t,int r,int b,int displayWidth,int displayHeight){
        return displayWidth>0&&displayHeight>0&&l>=-4&&t>=-4&&r<=displayWidth+4&&b<=displayHeight+4
                &&r-l>=displayWidth*.96&&b-t>=displayHeight*.86;
    }
    static int normalizedHeight(int sw,int sh){return sw<=0?0:Math.round(sh*626f/sw);}
    static int navY(int navTop,int frameTop,int frameHeight,int normalizedHeight){
        return frameHeight<=0?0:Math.round((navTop-frameTop)*normalizedHeight/(float)frameHeight);
    }
    static float screenX(int x,int left,int width){return left+x*width/626f;}
    static float screenY(int y,int top,int height,int normalizedHeight){return top+y*height/(float)normalizedHeight;}
}
