package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;

/** Only a labelled total distance on the Vehicle Health Report, not a range or trip. */
final class VwOdometer {
    static final String KEY="odometer_km", STORAGE="health_report_odometer";
    static final String TITLE="(?:vehicle health report|voertuigstatusrapport|voertuigstatus(?:rapport)?|autostatusrapport|autostatus|voertuigconditierapport|wagenstatusrapport|voertuigrapport|statusrapport van de auto)";
    static final String LABEL="(?:total distance|totale afstand|totaal afgelegde afstand|totale kilometerstand|kilometerstand|totaal aantal kilometers|totale gereden afstand)";
    static final String NUM="(?:[0-9]{1,3}(?:[., ][0-9]{3})+|[0-9]+)";
    static final String UNIT="(?:km|kilomet(?:re|er)s?)";
    static final Pattern VALUE=Pattern.compile("^("+NUM+")\\s*"+UNIT+"[.]?$");
    static final Pattern COMBINED=Pattern.compile("^"+LABEL+"\\s*[:.,;]?\\s*("+NUM+")\\s*"+UNIT+"[.]?$");
    static String norm(String text){return text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\u00a0\\u202f]+"," ").trim();}
    static boolean title(String t){return norm(t).matches(TITLE);}
    static boolean entry(String t){return norm(t).matches(TITLE+"(?:[.,;:]? (?:open details|details inzien|synchronised.*|synchronized.*|gesynchroniseerd.*|.*voor het laatst gesynchroniseerd))?");}
    static boolean service(String t){return norm(t).matches("service and repair|service en reparatie|service & repair|service & reparatie|service en onderhoud|service & onderhoud");}
    static long numeric(String s){try{long n=Long.parseLong(s.replaceAll("[., ]",""));return n<=9999999?n:-1;}catch(Exception e){return -1;}}
    static Long read(List<Token> ts,VwTapGeometry.Box frame){
        boolean report=false;for(Token t:ts)if(title(t.text)&&t.box.y()<frame.t+frame.h()*.20)report=true;
        if(!report)return null;
        Set<Long> hits=new HashSet<>();
        for(Token a:ts){
            String aText=norm(a.text);Matcher combined=COMBINED.matcher(aText);
            if(!a.box.valid()||!frame.contains(a.box)||a.box.y()>frame.t+frame.h()*.65)continue;
            if(combined.matches()){long n=numeric(combined.group(1));if(n>=0)hits.add(n);continue;}
            if(!aText.matches(LABEL))continue;
            double best=Double.POSITIVE_INFINITY;Set<Long> local=new HashSet<>();
            for(Token b:ts){
                Matcher m=VALUE.matcher(norm(b.text));if(!m.matches()||!b.box.valid()||!frame.contains(b.box))continue;
                double dy=b.box.y()-a.box.y();
                boolean below=dy>0&&dy<frame.h()*.11&&Math.abs(b.box.l-a.box.l)<frame.w()*.09;
                boolean right=Math.abs(dy)<Math.max(a.box.h(),b.box.h())*.6&&b.box.l>=a.box.r&&b.box.l-a.box.r<frame.w()*.6;
                if(!below&&!right)continue;
                long n=numeric(m.group(1));if(n<0)continue;
                double score=below?dy:Math.max(1,(b.box.l-a.box.r)*.2);
                if(score<best-1){best=score;local.clear();}if(score<=best+1)local.add(n);
            }
            hits.addAll(local);
        }
        return hits.size()==1?hits.iterator().next():null;
    }
    static String sourceAge(Collection<String> labels){
        for(String text:labels)if(norm(text).matches("(?:(?:synchronised|synchronized|gesynchroniseerd|laatst gesynchroniseerd)[: ].*|.*voor het laatst gesynchroniseerd)"))return text.length()<=160?text:"";
        return "";
    }
    static final class Token{final String text;final VwTapGeometry.Box box;Token(String t,VwTapGeometry.Box b){text=t;box=b;}}
}
