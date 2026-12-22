package nl.twanjaarsveld.vwbridge;

/** Fit only a small, well-verified axis-aligned transformation from actual touches on our own screen. */
final class VwTouchCalibration {
    final double sx,sy,tx,ty,error;
    VwTouchCalibration(double sx,double sy,double tx,double ty,double error){this.sx=sx;this.sy=sy;this.tx=tx;this.ty=ty;this.error=error;}
    float x(float screen){return (float)((screen-tx)/sx);}
    float y(float screen){return (float)((screen-ty)/sy);}
    float forwardX(float point){return (float)(sx*point+tx);}
    float forwardY(float point){return (float)(sy*point+ty);}
    boolean identity(){return Math.abs(sx-1)<.008&&Math.abs(sy-1)<.008&&Math.abs(tx)<4&&Math.abs(ty)<4;}
    static VwTouchCalibration fit(float[][] sent,float[][] received,int width,int height){
        if(sent==null||received==null||sent.length!=received.length||sent.length<4||width<300||height<400)return null;
        double[] a=axis(sent,received,0),b=axis(sent,received,1);
        if(a==null||b==null||a[0]<.75||a[0]>1.25||b[0]<.75||b[0]>1.25||Math.abs(a[1])>width*.10||Math.abs(b[1])>height*.10)return null;
        double error=0;
        for(int i=0;i<sent.length;i++)error=Math.max(error,Math.hypot(sent[i][0]*a[0]+a[1]-received[i][0],sent[i][1]*b[0]+b[1]-received[i][1]));
        if(error>6)return null;
        return new VwTouchCalibration(a[0],b[0],a[1],b[1],error);
    }
    static double[] axis(float[][] a,float[][] b,int dim){
        double m=0,n=0;
        for(int i=0;i<a.length;i++){if(a[i]==null||b[i]==null||a[i].length<2||b[i].length<2||!Float.isFinite(a[i][dim])||!Float.isFinite(b[i][dim]))return null;m+=a[i][dim];n+=b[i][dim];}
        m/=a.length;n/=a.length;double v=0,c=0;
        for(int i=0;i<a.length;i++){v+=(a[i][dim]-m)*(a[i][dim]-m);c+=(a[i][dim]-m)*(b[i][dim]-n);}
        if(v<10000)return null;double s=c/v;return new double[]{s,n-s*m};
    }
}
