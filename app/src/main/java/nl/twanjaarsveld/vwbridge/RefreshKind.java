package nl.twanjaarsveld.vwbridge;

import java.math.BigDecimal;

/** Stable settings keys, commands and schedule types shared by the app and MQTT discovery. */
enum RefreshKind {
    BATTERY("battery","Battery","charging_read","auto_charge"),
    CLIMATE("climate","Climate","climate_read","auto_climate"),
    LOCATION("location","Location","location_read","auto_location"),
    ODOMETER("odometer","Odometer","odometer_read","auto_odometer");
    final String key,label,command,pref;
    RefreshKind(String key,String label,String command,String pref){this.key=key;this.label=label;this.command=command;this.pref=pref;}
    String enabledPref(){return pref+"_refresh";}
    String minutesPref(){return pref+"_minutes";}
    String launchPref(){return pref+"_launch";}
    String enabledKey(){return key+"_auto_refresh";}
    String minutesKey(){return key+"_refresh_interval";}
    static RefreshKind forCommand(String command){for(RefreshKind k:values())if(k.command.equals(command))return k;return null;}
    enum Route { WAIT, READ, OPEN_TILE, CLOSE_OTHER }
    Route route(boolean editor,boolean batteryPopup,boolean climatePopup,boolean targetTile){
        if(editor||(batteryPopup&&climatePopup))return Route.WAIT;
        if(batteryPopup)return this==BATTERY?Route.READ:Route.CLOSE_OTHER;
        if(climatePopup)return this==CLIMATE?Route.READ:Route.CLOSE_OTHER;
        return targetTile?Route.OPEN_TILE:Route.WAIT;
    }
    static final class Change {
        final RefreshKind kind;final Boolean enabled;final Integer minutes;
        Change(RefreshKind kind,Boolean enabled,Integer minutes){this.kind=kind;this.enabled=enabled;this.minutes=minutes;}
    }
    static Change parse(String nonce,String payload,boolean retained,boolean duplicate){
        if(retained||duplicate||payload==null||!payload.startsWith(nonce+":"))return null;
        String command=payload.substring(nonce.length()+1);
        for(RefreshKind k:values()){
            String on=k.enabledKey()+":",interval=k.minutesKey()+":";
            if(command.startsWith(on)){
                String v=command.substring(on.length());
                if("ON".equals(v)||"OFF".equals(v))return new Change(k,"ON".equals(v),null);
                return null;
            }
            if(command.startsWith(interval)){
                String v=command.substring(interval.length());
                if(!v.matches("[0-9]{1,2}(?:[.]0{1,6})?"))return null;
                try{int n=new BigDecimal(v).intValueExact();if(n>=1&&n<=60)return new Change(k,null,n);}catch(Exception ignored){}
                return null;
            }
        }
        return null;
    }
}
