package nl.twanjaarsveld.vwbridge;

import org.json.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Strict, testable release and asset selection. Only stable VW Bridge releases. */
final class GithubRelease {
    static final String REPO="twanjaarsveld/VWbridge";
    static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    static final long MAX_APK=32L*1024*1024;
    static final Pattern VERSION=Pattern.compile("(?i)^v?([0-9]{1,6})\\.([0-9]{1,6})\\.([0-9]{1,6})$");
    final String version,url,digest; final long size;
    GithubRelease(String version,String url,String digest,long size){this.version=version;this.url=url;this.digest=digest;this.size=size;}
    static String version(String raw){
        Matcher m=VERSION.matcher(raw==null?"":raw.trim());
        if(!m.matches())return null;
        return Integer.parseInt(m.group(1))+"."+Integer.parseInt(m.group(2))+"."+Integer.parseInt(m.group(3));
    }
    static int compare(String a,String b){
        String av=version(a),bv=version(b);
        if(av==null||bv==null)throw new IllegalArgumentException("Invalid release version");
        String[] x=av.split("\\."),y=bv.split("\\.");
        for(int i=0;i<3;i++){int c=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(c!=0)return c;}
        return 0;
    }
    static boolean trusted(URI uri,boolean metadata){
        if(!"https".equalsIgnoreCase(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||uri.getFragment()!=null)return false;
        String host=uri.getHost().toLowerCase(Locale.ROOT);
        if(metadata)return "api.github.com".equals(host)&&uri.getPath().equalsIgnoreCase("/repos/"+REPO+"/releases/latest");
        if("github.com".equals(host))return uri.getPath().toLowerCase(Locale.ROOT).startsWith(("/"+REPO+"/releases/download/").toLowerCase(Locale.ROOT));
        return Arrays.asList("release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com").contains(host);
    }
    static GithubRelease select(JSONObject json,String current)throws JSONException{
        if(json.optBoolean("draft")||json.optBoolean("prerelease"))return null;
        String version=version(json.optString("tag_name"));
        if(version==null)throw new JSONException("Release tag must be vX.Y.Z");
        if(compare(version,current)<=0)return null;
        JSONArray assets=json.optJSONArray("assets");
        List<JSONObject> apks=new ArrayList<>(),preferred=new ArrayList<>();
        if(assets!=null)for(int i=0;i<assets.length();i++){
            JSONObject a=assets.optJSONObject(i);if(a==null)continue;
            String name=a.optString("name");
            if(!name.toLowerCase(Locale.ROOT).endsWith(".apk"))continue;
            apks.add(a);
            if(name.equalsIgnoreCase("VW-Bridge-"+version+".apk"))preferred.add(a);
        }
        JSONObject a=preferred.size()==1?preferred.get(0):preferred.isEmpty()&&apks.size()==1?apks.get(0):null;
        if(a==null)throw new JSONException("New release "+version+" has no unique APK asset");
        String url=a.optString("browser_download_url"),digest=a.optString("digest","");
        if("null".equals(digest))digest="";
        URI u;try{u=URI.create(url);}catch(Exception e){throw new JSONException("Invalid APK link");}
        if(!trusted(u,false)||!"github.com".equalsIgnoreCase(u.getHost())||!u.getPath().toLowerCase(Locale.ROOT).endsWith(".apk"))throw new JSONException("Untrusted APK link");
        long count=a.optLong("size",-1);
        if(count<=0||count>MAX_APK)throw new JSONException("Invalid APK size");
        if(!digest.isEmpty()&&!digest.matches("(?i)sha256:[0-9a-f]{64}"))throw new JSONException("Invalid APK SHA-256");
        return new GithubRelease(version,url,digest.toLowerCase(Locale.ROOT),count);
    }
}
