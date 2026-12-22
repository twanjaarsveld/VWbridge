package nl.twanjaarsveld.vwbridge;

import java.util.*;

/** Read only the central number in the verified VW climate Compose wheel. */
final class VwTemperatureWheel {
    static final String VIEW_ID="com.volkswagen.weconnect:id/clima_compose_view";
    static final double DEFAULT_MIN=16, DEFAULT_MAX=30;
    static final class Label {
        final String text;final VwTapGeometry.Box box;
        Label(String text,VwTapGeometry.Box box){this.text=text;this.box=box;}
    }
    static final class Reading {
        final double value;final VwTapGeometry.Box wheel;final boolean ascending;
        Reading(double value,VwTapGeometry.Box wheel,boolean ascending){this.value=value;this.wheel=wheel;this.ascending=ascending;}
    }
    static Double number(String value){
        String s=VwPresetRules.norm(value).replace(',','.').replaceAll("\\s*°\\s*c?$","");
        return VwPresetRules.temp(s);
    }
    static Reading read(VwTapGeometry.Box frame,VwTapGeometry.Box wheel,List<Label> labels){
        if(!frame.valid()||wheel==null||!wheel.valid()||!frame.contains(wheel)||wheel.w()<frame.w()*.65||wheel.h()>frame.h()*.33||wheel.h()<frame.h()*.045)return null;
        List<Label> center=new ArrayList<>(),sides=new ArrayList<>();
        for(Label label:labels){
            VwTapGeometry.Box b=label.box;if(!b.valid()||!wheel.contains(b)||number(label.text)==null)continue;
            if(Math.abs(b.x()-wheel.x())<=wheel.w()*.19)center.add(label);else sides.add(label);
        }
        if(center.isEmpty())return null;
        center.sort(Comparator.comparingDouble(a->Math.abs(a.box.x()-wheel.x())));
        Label selected=center.get(0);double value=number(selected.text);
        for(Label label:center)if(number(label.text)!=value)return null;
        // The user-supplied tree has 18.5 | 19 | 19.5. Require a consistent
        // neighbouring half-degree label before deciding the direction to drag.
        Boolean ascending=null;
        for(Label side:sides){
            double v=number(side.text),delta=v-value;
            if(Math.abs(Math.abs(delta)-.5)>.01)continue;
            boolean a=(side.box.x()>selected.box.x())==(delta>0);
            if(ascending!=null&&ascending!=a)return null;
            ascending=a;
        }
        // A single central temperature is readable, but don't swipe without a
        // corroborating direction (e.g. at an endpoint, one neighbour suffices).
        return ascending==null?null:new Reading(value,wheel,ascending);
    }
}
