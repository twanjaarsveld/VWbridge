package nl.twanjaarsveld.vwbridge;

import java.util.*;

/** The VW climate sheet's own Compose CTA, not a Start in another screen. */
final class VwClimatePanel {
    static final String SHEET="design_bottom_sheet", CTA="cta_button_compose_view", MENU="clima_menu_card_compose_view", TITLE="vwd_title";
    static final class Node {
        final String id,text;
        final VwTapGeometry.Box box;
        final boolean enabled;
        Node(String id,String text,VwTapGeometry.Box box,boolean enabled){
            this.id=id.replaceFirst("^com\\.volkswagen\\.weconnect:id/","");this.text=VwPresetRules.norm(text);this.box=box;this.enabled=enabled;
        }
    }
    static boolean same(VwTapGeometry.Box a,VwTapGeometry.Box b){return a!=null&&b!=null&&a.l==b.l&&a.t==b.t&&a.r==b.r&&a.b==b.b;}
    static VwTapGeometry.Box uniqueId(List<Node> nodes,String id,VwTapGeometry.Box frame){
        VwTapGeometry.Box found=null;
        for(Node n:nodes)if(id.equals(n.id)&&n.box.valid()&&frame.contains(n.box)){
            if(found!=null&&!same(found,n.box))return null;
            found=n.box;
        }
        return found;
    }
    static boolean hasLabel(List<Node> nodes,VwTapGeometry.Box scope,String term){
        if(scope==null)return false;
        for(Node n:nodes)if(n.box.valid()&&scope.contains(n.box)&&n.text.contains(term))return true;
        return false;
    }
    static final class Result {
        final boolean confirmed,startVisible,stopVisible;
        final VwTapGeometry.Box scope,start,stop;
        Result(boolean confirmed,VwTapGeometry.Box scope,boolean startVisible,boolean stopVisible,VwTapGeometry.Box start,VwTapGeometry.Box stop){
            this.confirmed=confirmed;this.scope=scope;this.startVisible=startVisible;this.stopVisible=stopVisible;this.start=start;this.stop=stop;
        }
        boolean visible(boolean desired){return desired?startVisible:stopVisible;}
        Boolean state(){if(startVisible==stopVisible)return null;return startVisible?(start!=null?Boolean.FALSE:null):(stop!=null?Boolean.TRUE:null);}
        VwTapGeometry.Box action(boolean desired){return startVisible==stopVisible?null:desired?start:stop;}
        String summary(){return "climate CTA="+(confirmed?"verified Compose":"label fallback")+", Start="+(start!=null?"enabled":startVisible?"not ready":"absent")+", Stop="+(stop!=null?"enabled":stopVisible?"not ready":"absent");}
    }
    static Result read(VwTapGeometry.Box frame,List<Node> nodes,VwPresetRules.Page fallback){
        VwTapGeometry.Box sheet=uniqueId(nodes,SHEET,frame),cta=uniqueId(nodes,CTA,frame),menu=uniqueId(nodes,MENU,frame),title=uniqueId(nodes,TITLE,frame),wheel=uniqueId(nodes,"clima_compose_view",frame);
        boolean confirmed=sheet!=null&&cta!=null&&menu!=null&&title!=null&&wheel!=null
            &&sheet.contains(cta)&&sheet.contains(menu)&&sheet.contains(title)&&sheet.contains(wheel)
            &&sheet.w()>=frame.w()*.65&&cta.w()>=frame.w()*.60&&cta.h()<=frame.h()*.20
            &&cta.y()>sheet.t+sheet.h()*.75&&title.b<=wheel.t&&wheel.b<=menu.t&&menu.b<=cta.t
            &&hasLabel(nodes,title,"air conditioning")&&hasLabel(nodes,menu,"air conditioning");
        // When the real Compose CTA is provided, scope to it; never pick a button on
        // the dimmed dashboard, climate settings or a competing charging dialog.
        boolean safeCta=cta!=null&&sheet!=null&&sheet.contains(cta)&&cta.w()>=frame.w()*.60&&cta.h()<=frame.h()*.20&&cta.y()>sheet.t+sheet.h()*.75;
        VwTapGeometry.Box scope=confirmed?cta:(fallback==VwPresetRules.Page.CLIMATE?(safeCta?cta:cta==null?(sheet!=null?sheet:frame):null):null);
        if(scope==null)return new Result(confirmed,null,false,false,null,null);
        List<VwTapGeometry.Box> starts=new ArrayList<>(),stops=new ArrayList<>(),allStarts=new ArrayList<>(),allStops=new ArrayList<>();
        boolean ctaEnabled=true;
        if(scope==cta)for(Node n:nodes)if(CTA.equals(n.id)&&same(n.box,cta)&&!n.enabled)ctaEnabled=false;
        for(Node n:nodes)if(n.box.valid()&&scope.contains(n.box)){
            if(VwPresetRules.climateAction(n.text,true)){allStarts.add(n.box);if(n.enabled&&ctaEnabled)starts.add(n.box);}
            if(VwPresetRules.climateAction(n.text,false)){allStops.add(n.box);if(n.enabled&&ctaEnabled)stops.add(n.box);}
        }
        boolean startVisible=!allStarts.isEmpty(),stopVisible=!allStops.isEmpty();
        VwTapGeometry.Box start=VwTapGeometry.climateAction(frame,starts),stop=VwTapGeometry.climateAction(frame,stops);
        // Reject multiple distinct visible actions, including a disabled conflicting target.
        if(startVisible&&VwTapGeometry.climateAction(frame,allStarts)==null)start=null;
        if(stopVisible&&VwTapGeometry.climateAction(frame,allStops)==null)stop=null;
        return new Result(confirmed,scope,startVisible,stopVisible,start,stop);
    }
}
