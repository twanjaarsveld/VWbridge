package nl.twanjaarsveld.vwbridge;
public final class TouchCalibrationSmoke {
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    public static void main(String[] args){
        float[][] a={{250,650},{484,950},{845,1600},{460,2100}};
        VwTouchCalibration t=VwTouchCalibration.fit(a,a,968,2376);
        req(t!=null&&t.identity(),"identity transform");
        float[][] b=new float[a.length][2];
        for(int i=0;i<a.length;i++){b[i][0]=a[i][0]*1.09f+8;b[i][1]=a[i][1]*.92f+27;}
        t=VwTouchCalibration.fit(a,b,968,2376);
        req(t!=null&&!t.identity()&&Math.abs(t.x(b[2][0])-a[2][0])<1&&Math.abs(t.y(b[2][1])-a[2][1])<1,"invert measured touch scale and offset");
        req(Math.abs(t.forwardX(a[2][0])-b[2][0])<1&&Math.abs(t.forwardY(a[2][1])-b[2][1])<1,"forward picture-to-screen correction");
        b[3][0]+=40;req(VwTouchCalibration.fit(a,b,968,2376)==null,"reject inconsistent touches");
        req(VwTouchCalibration.fit(a,new float[][]{{0,0},{0,0},{0,0},{0,0}},968,2376)==null,"reject no touch delivery");
        req(VwMapTarget.match(VwMapVision.Action.PIN,"",484,948,451,915,517,981,1.55f),"nameless compact actual car view");
        req(!VwMapTarget.match(VwMapVision.Action.PIN,"Charging station",484,948,451,915,517,981,1.55f),"refuse charger label even with overlapping bounds");
        req(!VwMapTarget.match(VwMapVision.Action.PIN,"",484,948,365,915,605,981,1.55f),"refuse overlapping wide charger pill");
        req(!VwMapTarget.match(VwMapVision.Action.PIN,"",484,948,0,0,968,2226,1.55f),"refuse whole map surface");
        req(VwMapTarget.match(VwMapVision.Action.SHARE,"Share",455,2119,330,2083,580,2155,1.55f),"accept compact matching Share button");
        req(!VwMapTarget.match(VwMapVision.Action.SHARE,"Route",455,2119,330,2083,580,2155,1.55f),"reject Route despite matching visual bounds");
    }
}
