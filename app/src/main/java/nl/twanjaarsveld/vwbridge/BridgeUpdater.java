package nl.twanjaarsveld.vwbridge;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.app.Activity;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;

/** One background worker per app process, shared by the UI and accessibility service. */
final class BridgeUpdater {
    static final String AUTO="github_auto_update";
    static final long CHECK_INTERVAL=6*60*60*1000L, RETRY_INTERVAL=30*60*1000L;
    static final String APK_PREFIX="update-";
    private static BridgeUpdater instance;
    static synchronized BridgeUpdater get(Context c){
        if(instance==null)instance=new BridgeUpdater(c.getApplicationContext());
        return instance;
    }
    final Context context;
    final Store store;
    final File directory;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    volatile String message="Checking installed version…", readyVersion="";
    volatile boolean busy=false;
    volatile long nextCheck=0;
    private final String current;
    private final long currentCode;
    BridgeUpdater(Context c){
        context=c;store=new Store(c);directory=new File(c.getFilesDir(),"github-updates");
        String v="0.6.30";long code=36;
        try{PackageInfo p=c.getPackageManager().getPackageInfo(c.getPackageName(),0);v=p.versionName;code=code(p);}catch(Exception ignored){}
        current=v;currentCode=code;
        // Discover a previously downloaded update on the worker, even with auto-check disabled.
        busy=true;
        worker.execute(()->{
            try{
                String saved=store.get("github_ready_version","");
                if(GithubRelease.version(saved)!=null&&GithubRelease.compare(saved,current)>0&&validApk(file(saved),saved)){
                    readyVersion=saved;message="Version "+saved+" downloaded · ready to install";
                }else{store.p.edit().remove("github_ready_version").apply();message="Installed: "+current;}
                cleanup(readyVersion);
            }catch(Exception e){message="Installed: "+current;}
            finally{busy=false;}
        });
    }
    String installed(){return current;}
    boolean auto(){return store.bool(AUTO,true);}
    boolean ready(){return !readyVersion.isEmpty();}
    String status(){return message;}
    File file(String v){return new File(directory,APK_PREFIX+v+".apk");}
    void cleanup(String keep){
        File[] files=directory.listFiles();if(files==null)return;
        for(File f:files)if(f.isFile()&&(f.getName().endsWith(".part")||f.getName().matches("update-[0-9]+\\.[0-9]+\\.[0-9]+(?:-verify)?\\.apk"))&&!f.getName().equals(APK_PREFIX+keep+".apk"))f.delete();
    }
    void setAuto(boolean enabled){store.p.edit().putBoolean(AUTO,enabled).apply();if(enabled){nextCheck=0;check(false);}}
    synchronized void check(boolean manual){
        if(busy||(!manual&&!auto()))return;
        long elapsed=SystemClock.elapsedRealtime();
        if(!manual&&elapsed<nextCheck)return;
        long now=System.currentTimeMillis(),last=store.p.getLong("github_last_check",0);
        long interval=store.bool("github_check_ok",false)?CHECK_INTERVAL:RETRY_INTERVAL;
        if(!manual&&last>0&&now>=last&&now-last<interval){nextCheck=elapsed+interval-(now-last);return;}
        busy=true;message="Checking GitHub for updates…";
        worker.execute(()->{
            boolean ok=false;
            try{
                GithubRelease release=GithubRelease.select(new JSONObject(fetchJson()),current);
                if(release==null){message=ready()?"Version "+readyVersion+" downloaded · ready to install":"You're up to date ("+current+")";ok=true;return;}
                if(readyVersion.equals(release.version)&&validApk(file(release.version),release.version)){
                    message="Version "+release.version+" downloaded · ready to install";ok=true;return;
                }
                if(!manual&&!auto()){message="Automatic updates disabled";return;}
                download(release,manual);
                readyVersion=release.version;
                store.p.edit().putString("github_ready_version",readyVersion).apply();
                message="Version "+readyVersion+" downloaded · ready to install";
                main.post(()->store.log("GitHub update "+release.version+" downloaded and signature verified"));ok=true;
            }catch(Exception e){
                String why=e instanceof IOException||e instanceof org.json.JSONException?e.getMessage():"Could not verify or download update";
                if(why==null||why.length()>160||why.contains("://"))why="Could not connect to GitHub";
                message=(ready()?"Version "+readyVersion+" ready · ":"")+"Update check failed: "+why;
            }finally{
                store.p.edit().putLong("github_last_check",System.currentTimeMillis()).putBoolean("github_check_ok",ok).apply();
                nextCheck=SystemClock.elapsedRealtime()+(ok?CHECK_INTERVAL:RETRY_INTERVAL);busy=false;
            }
        });
    }
    HttpURLConnection connect(String raw,boolean metadata)throws IOException{
        URI uri=URI.create(raw);
        for(int redirects=0;redirects<=5;redirects++){
            if(!GithubRelease.trusted(uri,metadata))throw new IOException("Untrusted GitHub redirect");
            HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent","VWBridge/"+current);
            c.setRequestProperty("Accept",metadata?"application/vnd.github+json":"application/octet-stream");
            int code;
            try{code=c.getResponseCode();}catch(IOException e){c.disconnect();throw e;}
            if(code==200)return c;
            String location=c.getHeaderField("Location");c.disconnect();
            if(code>=300&&code<400&&location!=null){uri=uri.resolve(location);continue;}
            if(metadata&&code==404)throw new IOException("No published GitHub release found");
            throw new IOException("GitHub HTTP "+code);
        }
        throw new IOException("Too many GitHub redirects");
    }
    String fetchJson()throws IOException{
        HttpURLConnection c=connect(GithubRelease.API,true);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1024*1024)throw new IOException("Release metadata too large");out.write(buf,0,n);}
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }finally{c.disconnect();}
    }
    void download(GithubRelease release,boolean manual)throws Exception{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot create update folder");
        File temp=new File(directory,APK_PREFIX+release.version+".part");
        File target=file(release.version);temp.delete();
        HttpURLConnection connection=connect(release.url,false);
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0,lastProgress=0;
            try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(temp)){
                byte[] buf=new byte[32768];int n;
                while((n=in.read(buf))!=-1){
                    if(!manual&&!auto())throw new IOException("Automatic download disabled");
                    count+=n;if(count>release.size||count>GithubRelease.MAX_APK)throw new IOException("APK size mismatch");
                    digest.update(buf,0,n);out.write(buf,0,n);
                    if(count-lastProgress>65536){message="Downloading "+release.version+" · "+(count*100/release.size)+"%";lastProgress=count;}
                }
                out.getFD().sync();
            }
            if(count!=release.size)throw new IOException("Incomplete APK download");
            StringBuilder hash=new StringBuilder("sha256:");for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!release.digest.isEmpty()&&!release.digest.equals(hash.toString()))throw new IOException("APK checksum mismatch");
            // Archive parsing may rely on the APK extension on some devices.
            File candidate=new File(directory,APK_PREFIX+release.version+"-verify.apk");
            try{
                if(!temp.renameTo(candidate))throw new IOException("Could not stage APK");
                if(!validApk(candidate,release.version))throw new IOException("APK version, package or signing certificate does not match");
                if(!candidate.renameTo(target))throw new IOException("Could not save APK");
            }finally{candidate.delete();}
        }finally{connection.disconnect();temp.delete();}
    }
    static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    static Set<String> signers(PackageInfo p){
        Signature[] sig=Build.VERSION.SDK_INT>=28&&p.signingInfo!=null?p.signingInfo.getApkContentsSigners():p.signatures;
        Set<String> out=new HashSet<>();if(sig!=null)for(Signature s:sig)out.add(s.toCharsString());return out;
    }
    boolean validApk(File f,String version){
        if(!f.isFile()||f.length()<=0||f.length()>GithubRelease.MAX_APK)return false;
        try{
            PackageManager pm=context.getPackageManager();
            int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
            PackageInfo candidate=pm.getPackageArchiveInfo(f.getAbsolutePath(),flags);
            PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags);
            Set<String> installedSigners=signers(installed);
            return candidate!=null&&context.getPackageName().equals(candidate.packageName)&&code(candidate)>currentCode&&version.equals(GithubRelease.version(candidate.versionName))&&!installedSigners.isEmpty()&&installedSigners.equals(signers(candidate));
        }catch(Exception e){return false;}
    }
    void install(Activity activity){
        String v=readyVersion;
        if(busy||v.isEmpty())return;
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.getPackageName())));}
            catch(Exception e){message="Allow installs from VW Bridge in Android settings";}
            return;
        }
        busy=true;
        worker.execute(()->{
            boolean verified=validApk(file(v),v);
            main.post(()->{
                busy=false;if(activity.isFinishing()||activity.isDestroyed())return;
                if(!verified){readyVersion="";store.p.edit().remove("github_ready_version").apply();message="Saved APK failed verification; check GitHub again";return;}
                try{
                    Uri uri=Uri.parse("content://"+context.getPackageName()+".updates/"+APK_PREFIX+v+".apk");
                    Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive");
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    intent.setClipData(ClipData.newRawUri("VW Bridge update",uri));
                    activity.startActivity(intent);
                }catch(Exception e){message="Android installer could not open the update";}
            });
        });
    }
}
