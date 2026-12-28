#!/usr/bin/env python3
"""Exercise the actual BridgeService.root() method with window/node lifecycle doubles.
No Android device or native allocation is simulated; this checks cleanup control flow.
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

source = (Path(__file__).resolve().parents[1] / "app/src/main/java/nl/twanjaarsveld/vwbridge/BridgeService.java").read_text()
method = source.split("    AccessibilityNodeInfo root(){", 1)[1].split("    boolean scheduledRefreshRunning()", 1)[0]
harness = """
import java.util.*;
public class RootWindowLifecycle {
    static class Store { static final String VW = "com.volkswagen.weconnect"; }
    static class AccessibilityNodeInfo {
        String pkg; int released;
        AccessibilityNodeInfo(String pkg){this.pkg=pkg;}
        String getPackageName(){return pkg;}
        void recycle(){if(++released!=1)throw new AssertionError("node recycled twice");}
    }
    static class AccessibilityWindowInfo {
        static final int TYPE_APPLICATION=1;
        int type, released; boolean active, focused, error;
        AccessibilityNodeInfo node;
        AccessibilityWindowInfo(int type,boolean active,boolean focused,AccessibilityNodeInfo node){
            this.type=type;this.active=active;this.focused=focused;this.node=node;
        }
        int getType(){return type;}
        boolean isActive(){return active;}
        boolean isFocused(){return focused;}
        AccessibilityNodeInfo getRoot(){if(error)throw new IllegalStateException("simulated failure");return node;}
        void recycle(){if(++released!=1)throw new AssertionError("window recycled twice");}
    }
    boolean isLocked;
    int windowReads;
    AccessibilityNodeInfo active;
    List<AccessibilityWindowInfo> windows;
    boolean locked(){return isLocked;}
    AccessibilityNodeInfo getRootInActiveWindow(){return active;}
    List<AccessibilityWindowInfo> getWindows(){windowReads++;return windows;}
    static String str(Object x){return x==null?"":x.toString();}
    AccessibilityNodeInfo root(){METHOD
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);System.out.println("PASS: "+what);}
    static AccessibilityWindowInfo w(int type,boolean active,boolean focused,AccessibilityNodeInfo n){return new AccessibilityWindowInfo(type,active,focused,n);}
    static AccessibilityNodeInfo n(String pkg){return new AccessibilityNodeInfo(pkg);}
    static boolean released(AccessibilityWindowInfo... windows){for(AccessibilityWindowInfo x:windows)if(x.released!=1)return false;return true;}
    public static void main(String[] args){
        RootWindowLifecycle s=new RootWindowLifecycle();
        s.isLocked=true;
        req(s.root()==null&&s.windowReads==0,"locked screen does not enumerate windows");
        s.isLocked=false;s.active=n(Store.VW);
        req(s.root()==s.active&&s.active.released==0&&s.windowReads==0,"active VW root is returned to caller without window enumeration");
        s.active=n("other");s.windows=null;
        req(s.root()==null&&s.active.released==1&&s.windowReads==1,"null window list handled and wrong active node recycled");
        s.active=null;
        AccessibilityWindowInfo skipped=w(2,true,true,n("overlay")),hidden=w(1,false,false,n(Store.VW));
        AccessibilityWindowInfo nonVw=w(1,true,false,n("other")),match=w(1,false,true,n(Store.VW)),after=w(1,true,true,n("later"));
        s.windows=Arrays.asList(skipped,hidden,nonVw,match,after);
        req(s.root()==match.node&&released(skipped,hidden,nonVw,match,after)&&match.node.released==0&&nonVw.node.released==1,"all windows recycled on early match; returned node remains owned by caller");
        AccessibilityWindowInfo missing=w(1,true,true,null),wrong=w(1,true,true,n("other"));
        s.windows=Arrays.asList(missing,wrong);
        req(s.root()==null&&released(missing,wrong)&&wrong.node.released==1,"all windows recycled on fallthrough");
        AccessibilityWindowInfo fail=w(1,true,true,null),later=w(1,true,true,null);fail.error=true;s.windows=Arrays.asList(fail,later);
        boolean threw=false;try{s.root();}catch(IllegalStateException expected){threw=true;}
        req(threw&&released(fail,later),"all windows recycled on exception");
    }
}
""".replace("METHOD", method)
with tempfile.TemporaryDirectory(prefix="vw-root-lifecycle-") as directory:
    path = Path(directory) / "RootWindowLifecycle.java"
    path.write_text(harness)
    if shutil.which("javac"):
        cmd = ["javac", "-d", directory, str(path)]
    else:
        ecj = os.environ.get("ECJ")
        if not ecj:
            raise SystemExit("Install javac or set ECJ to Eclipse compiler JAR")
        cmd = ["java", "-jar", ecj, "-nowarn", "-source", "1.8", "-target", "1.8", "-d", directory, str(path)]
    subprocess.run(cmd, check=True)
    subprocess.run(["java", "-cp", directory, "RootWindowLifecycle"], check=True)
