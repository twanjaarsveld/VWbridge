package nl.twanjaarsveld.vwbridge;
import org.json.JSONObject;
public final class LocationShareSmoke {
    static void require(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS: "+name);}
    public static void main(String[] args)throws Exception{
        LocationShare r=LocationShare.parse("https://www.google.com/maps/place/12.345678,23.456789");
        require(r!=null&&r.latitude==12.345678&&r.longitude==23.456789,"VW exact share link format, no network");
        require(LocationShare.preview("https://www.google.com/maps/place/12.345678,23.456789")!=null,"full six decimal sharesheet preview");
        require(LocationShare.preview("https://www.google.com/maps/place/12.345678,23.456…")==null&&LocationShare.preview("https://www.google.com/maps/place/12.345678,23.456")==null,"reject truncated preview");
        require(LocationShare.preview("https://www.google.com/maps/@12.345678,23.456789,12z")==null,"preview must be explicit pin");
        JSONObject json=r.reading(1760000000000L,"");
        require(json.getDouble("latitude")==12.345678&&json.getDouble("longitude")==23.456789&&json.has("read_at")&&!json.has("gps_accuracy")&&!json.has("address"),"GPS coordinates and timestamp without invented accuracy or address");
        require(r.reading(1760000000000L,"Example address").getString("address").equals("Example address"),"Optional user-entered address");
        require(LocationShare.parse("Shared vehicle https://maps.google.com/maps?q=-23.456%2C12.34")!=null,"Shared text with encoded coordinates");
        require(LocationShare.parse("geo:12.1,23.4")!=null,"Geo URI");
        require(LocationShare.parse("https://www.google.com/maps/search/?api=1&query=12.1%2C23.4")!=null,"Maps search pin");
        require(LocationShare.parse("https://www.google.com/maps/@12.1,23.4,12z")==null,"Never use camera viewport");
        require(LocationShare.parse("https://example.com/maps/place/12.1,23.4")==null,"Untrusted domains rejected");
        require(LocationShare.parse("https://www.google.com/maps/place/91,23.4")==null&&LocationShare.parse("https://www.google.com/maps/place/12,181")==null,"Coordinate bounds");
        require(LocationShare.parse("https://maps.app.goo.gl/shortlink")==null,"No resolving external short links");
        require(LocationShare.parse("https://www.google.com/maps/place/12.1,23.4 https://www.google.com/maps/place/12.2,23.4")==null,"Conflicting pins rejected");
        require(LocationShare.parse("geo:0,0?q=address")==null,"Geo search placeholder not a position");
    }
}
