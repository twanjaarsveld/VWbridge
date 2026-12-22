package nl.twanjaarsveld.vwbridge;

import java.net.URI;
import java.net.URLDecoder;
import java.util.regex.*;
import org.json.*;

/** Decode explicit GPS coordinates from a vehicle share link, offline. */
final class LocationShare {
    static final String KEY="vehicle_location";
    static final Pattern URL=Pattern.compile("https://[^\\s<>]+|geo:[^\\s<>]+",Pattern.CASE_INSENSITIVE);
    static final String NUMBER="[+-]?[0-9]{1,3}(?:\\.[0-9]{1,12})?";
    static final Pattern COORDS=Pattern.compile("^("+NUMBER+"),\\s*("+NUMBER+")$");
    final double latitude,longitude;
    LocationShare(double lat,double lon){latitude=lat;longitude=lon;}
    static LocationShare pair(String value){
        if(value==null)return null;
        Matcher m=COORDS.matcher(value.trim());if(!m.matches())return null;
        try{
            double a=Double.parseDouble(m.group(1)),b=Double.parseDouble(m.group(2));
            return Double.isFinite(a)&&Double.isFinite(b)&&Math.abs(a)<=90&&Math.abs(b)<=180?new LocationShare(a,b):null;
        }catch(Exception e){return null;}
    }
    static String decode(String s)throws Exception{return URLDecoder.decode(s,"UTF-8");}
    static LocationShare parse(String input){
        if(input==null||input.length()>8192)return null;
        Matcher links=URL.matcher(input);LocationShare found=null;
        while(links.find()){
            LocationShare parsed=link(links.group());
            if(parsed!=null){
                if(found!=null&&(found.latitude!=parsed.latitude||found.longitude!=parsed.longitude))return null;
                found=parsed;
            }
        }
        return found;
    }
    // A share preview can be visually ellipsized. Only accept the exact, full
    // six-decimal VW Maps pin format, never a partial URL or map viewport.
    static LocationShare preview(String value){
        if(value==null||value.length()>8192)return null;
        String t=value.trim();
        if(!t.matches("https://www\\.google\\.com/maps/place/[+-]?[0-9]{1,2}\\.[0-9]{6},[+-]?[0-9]{1,3}\\.[0-9]{6}"))return null;
        return parse(t);
    }
    private static LocationShare link(String raw){
        try{
            URI u=new URI(raw);
            if("geo".equalsIgnoreCase(u.getScheme())){
                // geo:0,0?q=... uses a search query instead of the leading placeholder.
                String s=u.getRawSchemeSpecificPart();int question=s.indexOf('?');
                String base=question<0?s:s.substring(0,question);
                if(question>=0){LocationShare result=query(s.substring(question+1));if(result!=null)return result;return null;}
                return pair(decode(base.split(";",2)[0]));
            }
            String host=u.getHost();
            if(host==null||!host.matches("(?i)(?:www\\.|maps\\.)?google\\.(?:com|nl|de|be|co\\.uk)"))return null;
            if(u.getUserInfo()!=null)return null;
            String path=u.getPath();
            if(path==null)return null;
            if(path.startsWith("/maps/place/")){
                String value=path.substring("/maps/place/".length()).split("/",2)[0];
                // Only an explicit pin, never a map viewport (@lat,lon).
                LocationShare place=pair(value);if(place!=null)return place;
            }
            if(path.equals("/maps")||path.startsWith("/maps/")||host.startsWith("maps."))return query(u.getRawQuery());
        }catch(Exception ignored){}
        return null;
    }
    private static LocationShare query(String raw)throws Exception{
        if(raw==null)return null;
        LocationShare found=null;
        for(String param:raw.split("&")){
            String[] p=param.split("=",2);if(p.length!=2)continue;
            if(!p[0].equals("q")&&!p[0].equals("query"))continue;
            LocationShare r=pair(decode(p[1]));if(r==null)return null;
            if(found!=null&&(r.latitude!=found.latitude||r.longitude!=found.longitude))return null;
            found=r;
        }
        return found;
    }
    String mapsUrl(){return "https://www.google.com/maps/place/"+latitude+","+longitude;}
    JSONObject reading(long now,String address)throws JSONException{
        JSONObject data=new JSONObject().put("latitude",latitude).put("longitude",longitude)
            .put("maps_url",mapsUrl()).put("read_at",java.time.Instant.ofEpochMilli(now).toString())
            .put("timestamp",now);
        String clean=address==null?"":address.trim();
        if(!clean.isEmpty()&&clean.length()<=250)data.put("address",clean);
        return data;
    }
}
