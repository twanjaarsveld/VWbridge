package nl.twanjaarsveld.vwbridge;
public final class MapCaptureGeometrySmoke{
 static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
 public static void main(String[] args){
  req(VwMapCaptureGeometry.fullScreen(0,0,968,2376,968,2376),"full map window permits display screenshot");
  req(VwMapCaptureGeometry.fullScreen(0,30,968,2330,968,2376),"status and navigation insets permit display capture");
  req(!VwMapCaptureGeometry.fullScreen(0,0,484,2376,968,2376),"split screen does not permit full display capture");
  req(VwMapCaptureGeometry.sameAspect(626,1536,968,2376),"scaled capture maps to real display");
  req(!VwMapCaptureGeometry.sameAspect(626,1200,968,2376),"mismatched capture rejected");
  int height=VwMapCaptureGeometry.normalizedHeight(968,2376);
  req(Math.abs(VwMapCaptureGeometry.screenX(313,0,968)-484)<1,"marker horizontal mapping");
  req(Math.abs(VwMapCaptureGeometry.screenY(613,0,2376,height)-949)<2,"marker vertical mapping");
  req(Math.abs(VwMapCaptureGeometry.navY(2250,0,2376,height)-1455)<2,"navigation mapping");
  req(Math.abs(VwMapCaptureGeometry.screenY(600,30,2300,1488)-(30+600*2300f/1488))<1,"cropped window offset mapped");
 }
}
