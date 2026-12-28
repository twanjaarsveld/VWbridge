package nl.twanjaarsveld.vwbridge;
import java.net.URI;
import org.json.*;
public final class GithubReleaseSmoke {
    static void req(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS: "+name);}
    static JSONObject release(String v)throws Exception{return new JSONObject().put("tag_name",v).put("assets",new JSONArray());}
    static JSONObject asset(String name)throws Exception{return new JSONObject().put("name",name).put("size",123456).put("browser_download_url","https://github.com/twanjaarsveld/VWbridge/releases/download/v0.6.31/"+name);}
    static JSONObject add(JSONObject r,JSONObject a)throws Exception{r.getJSONArray("assets").put(a);return r;}
    static boolean reject(JSONObject r){try{return GithubRelease.select(r,"0.6.30")==null;}catch(Exception e){return true;}}
    public static void main(String[] args)throws Exception{
        req(GithubRelease.compare("v0.6.31","0.6.30")>0,"newer stable release found");
        req(GithubRelease.compare("0.6.100","0.6.99")>0&&GithubRelease.compare("0.10.0","0.9.9")>0,"numeric version comparison");
        req(GithubRelease.compare("v0.6.30","0.6.30")==0,"v prefix handled");
        req(GithubRelease.version("v0.6.31-beta")==null,"prerelease tags rejected");
        req(reject(release("v0.6.29"))&&reject(release("v0.6.30")),"no downgrade or same release");
        req(reject(add(release("v0.6.31").put("draft",true),asset("bridge.apk"))),"draft skipped");
        req(reject(add(release("v0.6.31").put("prerelease",true),asset("bridge.apk"))),"prerelease skipped");
        req(reject(release("v0.6.31")),"missing APK rejected");
        req(reject(add(release("v0.6.31"),asset("source.zip"))),"source ZIP isn't an update");
        GithubRelease selected=GithubRelease.select(add(add(release("v0.6.31"),asset("source.zip")),asset("VW-Bridge-0.6.31.apk")),"0.6.30");
        req(selected.version.equals("0.6.31")&&selected.size==123456&&selected.url.endsWith(".apk"),"select official APK alongside source");
        req(reject(add(add(release("v0.6.31"),asset("one.apk")),asset("two.apk"))),"ambiguous APK rejected");
        req(GithubRelease.select(add(add(release("v0.6.31"),asset("other.apk")),asset("VW-Bridge-0.6.31.apk")),"0.6.30").url.endsWith("VW-Bridge-0.6.31.apk"),"prefer versioned release APK");
        req(reject(add(release("v0.6.31"),asset("bridge.apk").put("size",GithubRelease.MAX_APK+1))),"oversized file rejected");
        req(reject(add(release("v0.6.31"),asset("bridge.apk").put("digest","sha256:abc"))),"malformed digest rejected");
        req(reject(add(release("v0.6.31"),asset("bridge.apk").put("browser_download_url","https://github.com/other/project/releases/download/v0.6.31/bridge.apk"))),"other repository rejected");
        req(!GithubRelease.trusted(URI.create("http://github.com/twanjaarsveld/VWbridge/releases/download/v0.6.31/bridge.apk"),false),"plaintext download rejected");
        req(!GithubRelease.trusted(URI.create("https://release-assets.githubusercontent.com.evil.example/a"),false),"lookalike redirect rejected");
        req(!GithubRelease.trusted(URI.create("https://evil@release-assets.githubusercontent.com/a"),false),"userinfo rejected");
        req(!GithubRelease.trusted(URI.create("https://release-assets.githubusercontent.com:8443/a"),false),"nonstandard port rejected");
        req(GithubRelease.trusted(URI.create("https://release-assets.githubusercontent.com/a?token=redacted"),false),"official GitHub CDN redirect accepted");
        req(GithubRelease.trusted(URI.create(GithubRelease.API),true),"fixed release API accepted");
    }
}
