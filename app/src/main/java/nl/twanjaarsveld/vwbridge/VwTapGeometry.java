package nl.twanjaarsveld.vwbridge;

import java.util.*;

/** Portable geometry guards. No stored coordinates, only current visible VW widget rectangles. */
final class VwTapGeometry {
    static final class Box {
        final int l,t,r,b;
        Box(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
        int w(){return r-l;} int h(){return b-t;}
        double x(){return (l+r)/2.0;} double y(){return (t+b)/2.0;}
        long area(){return (long)w()*h();}
        boolean valid(){return w()>0&&h()>0;}
        boolean contains(Box o){return l<=o.l&&t<=o.t&&r>=o.r&&b>=o.b;}
        boolean overlaps(Box o){return l<o.r&&r>o.l&&t<o.b&&b>o.t;}
        boolean containsPoint(double x,double y){return x>=l&&x<r&&y>=t&&y<b;}
    }
    static boolean rightTile(Box a,Box frame){
        if(!a.valid()||!frame.valid()||!frame.contains(a))return false;
        // The dashboard screenshots show side-by-side battery and climate cards.
        return a.w()<=frame.w()*.54 && a.h()<=frame.h()*.40
            &&a.l>=frame.l+frame.w()*.45 && a.x()>=frame.l+frame.w()*.55
            &&a.y()>frame.t+frame.h()*.12 && a.y()<frame.b-frame.h()*.10;
    }
    static boolean belowAnchor(Box a,Box frame,Collection<Box> below){
        for(Box b:below)if(b.valid()&&frame.contains(b)&&b.y()>a.y()+Math.max(3,frame.h()*.025))return true;
        return false;
    }
    static boolean leftAnchor(Box a,Box frame,Collection<Box> battery){
        for(Box b:battery)if(b.valid()&&frame.contains(b)&&b.w()<=frame.w()*.54&&b.x()<frame.l+frame.w()*.46
            &&b.r<a.r&&Math.abs(b.y()-a.y())<Math.max(a.h(),b.h())*.6+frame.h()*.09)return true;
        return false;
    }
    static Box climateTile(Box frame,Collection<Box> air,Collection<Box> battery,Collection<Box> below){
        return climateTile(frame,air,battery,below,false);
    }
    static Box climateTile(Box frame,Collection<Box> air,Collection<Box> battery,Collection<Box> below,boolean strict){
        List<Box> candidates=new ArrayList<>();
        for(Box a:air)if(rightTile(a,frame)&&(strict?(leftAnchor(a,frame,battery)&&belowAnchor(a,frame,below)):(leftAnchor(a,frame,battery)||belowAnchor(a,frame,below))))candidates.add(a);
        // Prefer the actual short label if nested in a larger card; disjoint locations are ambiguous.
        candidates.sort(Comparator.comparingLong(Box::area));
        if(candidates.isEmpty())return null;
        Box best=candidates.get(0);
        for(Box a:candidates)if(!a.contains(best)&&!best.contains(a)&&!a.overlaps(best))return null;
        return best;
    }
    static boolean safeTileTarget(Box target,Box label,Box frame){
        return rightTile(target,frame)&&target.contains(label)&&target.containsPoint(label.x(),label.y());
    }
    static Box dashboardSettings(Box frame,Collection<Box> rows){
        List<Box> candidates=new ArrayList<>();
        for(Box b:rows)if(b.valid()&&frame.contains(b)&&b.y()>frame.t+frame.h()*.52&&b.h()<=frame.h()*.20)candidates.add(b);
        candidates.sort(Comparator.comparingLong(Box::area));
        if(candidates.isEmpty())return null;
        Box best=candidates.get(0);
        for(Box b:candidates)if(!b.overlaps(best)&&!b.contains(best)&&!best.contains(b))return null;
        return best;
    }
    // The Settings editor has a Save action in its upper-right header.
    static boolean chargeSaveBox(Box b,Box frame){
        return b.valid()&&frame.valid()&&frame.contains(b)
            &&b.w()<=frame.w()*.40&&b.h()<=frame.h()*.16
            &&b.x()>=frame.l+frame.w()*.70&&b.y()<=frame.t+frame.h()*.16;
    }
    static Box chargeSave(Box frame,Collection<Box> buttons){
        List<Box> candidates=new ArrayList<>();
        for(Box b:buttons)if(chargeSaveBox(b,frame))candidates.add(b);
        candidates.sort(Comparator.comparingLong(Box::area));
        if(candidates.isEmpty())return null;
        Box best=candidates.get(0);
        for(Box b:candidates)if(!b.overlaps(best)&&!b.contains(best)&&!best.contains(b))return null;
        return best;
    }
    static Box climateAction(Box frame,Collection<Box> buttons){
        List<Box> filtered=new ArrayList<>();
        for(Box b:buttons)if(b.valid()&&frame.contains(b)&&b.y()>frame.t+frame.h()*.55&&b.h()<=frame.h()*.20)filtered.add(b);
        filtered.sort(Comparator.comparingLong(Box::area));
        if(filtered.isEmpty())return null;
        Box best=filtered.get(0);for(Box b:filtered)if(!b.overlaps(best)&&!b.contains(best)&&!best.contains(b))return null;
        return best;
    }
}
