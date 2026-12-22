package nl.twanjaarsveld.vwbridge;

import java.util.*;

public final class ChargeSaveSmoke {
    static VwPresetRules.Page settings=VwPresetRules.Page.SETTINGS,dashboard=VwPresetRules.Page.DASHBOARD,unknown=VwPresetRules.Page.UNKNOWN;
    static VwChargeLimitFlow.Action wait=VwChargeLimitFlow.Action.WAIT,save=VwChargeLimitFlow.Action.SAVE,reopen=VwChargeLimitFlow.Action.REOPEN,verified=VwChargeLimitFlow.Action.VERIFIED,failed=VwChargeLimitFlow.Action.FAILED;
    static void req(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
    static VwTapGeometry.Box b(int l,int t,int r,int d){return new VwTapGeometry.Box(l,t,r,d);}
    public static void main(String[] args){
        List<String> clean=Arrays.asList("Settings","Vehicle name","Charging","Charging up to (50-100%)","100%","Reduced AC charging current");
        List<String> draft=Arrays.asList("Save","Vehicle name","Charging","Charging up to (50-100%)","90%","Reduced AC charging current");
        req(VwPresetRules.page(clean)==settings&&VwPresetRules.page(draft)==settings,"both clean and editing screenshot recognized");
        req(!VwPresetRules.pendingChargeSave(clean)&&VwPresetRules.pendingChargeSave(draft),"Save marks pending edits even without Settings title");
        req(VwPresetRules.chargeSave("Save. Button")&&!VwPresetRules.chargeSave("Don't save")&&!VwPresetRules.chargeSave("Save charging location"),"exact Save action only");
        VwTapGeometry.Box frame=b(0,0,626,1536),button=b(516,74,610,136),label=b(534,90,592,120);
        req(VwTapGeometry.chargeSave(frame,Arrays.asList(button,label))==label,"Save header from screenshot selected, nested duplicate collapsed");
        req(VwTapGeometry.chargeSave(frame,Arrays.asList(b(20,70,75,135),b(530,600,600,660),frame))==null,"left cancel, lower action and whole screen refused");
        req(VwTapGeometry.chargeSave(frame,Arrays.asList(label,b(474,155,520,185)))==null,"separate Save candidates refused");
        VwChargeLimitFlow f=new VwChargeLimitFlow(90);
        req(f.next(settings,100,false,false,0)==wait,"old slider value never submitted");
        req(f.next(settings,90,false,false,1000)==wait,"draft value alone is not success");
        req(f.next(settings,90,true,false,1200)==wait,"disabled or ambiguous Save not clicked");
        req(f.next(unknown,90,true,true,1300)==wait,"unknown screen cannot trigger Save");
        req(f.next(settings,80,true,true,1400)==wait,"wrong draft never submitted");
        req(f.next(settings,90,true,true,1500)==save,"correct pending value requires Save");
        f.submitted(1500);
        req(f.next(settings,90,true,true,4500)==wait,"accepted Save is not repeated even if editor remains");
        req(f.next(settings,90,false,false,2000)==wait,"wait for UI transition");
        req(f.next(dashboard,null,false,false,5000)==reopen,"reopen Settings after Save returns to dashboard");
        f.reopening();
        req(f.next(dashboard,null,false,false,6000)==wait,"reopen performed only once");
        req(f.next(settings,90,true,true,7000)==wait,"still dirty is not verification");
        req(f.next(settings,90,false,false,8000)==verified,"saved value read back from clean Settings");
        VwChargeLimitFlow g=new VwChargeLimitFlow(80);g.submitted(0);
        req(g.next(settings,100,false,false,3000)==failed,"old stored value after Save reports failure");
        req(g.next(settings,80,false,false,3000)==verified,"Save can also return to clean Settings directly");
    }
}
