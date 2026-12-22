package nl.twanjaarsveld.vwbridge;

/** A draft slider value is never a committed charge limit. One Save only, then read back. */
final class VwChargeLimitFlow {
    enum Stage { DRAFT, SAVING, REOPENING }
    enum Action { WAIT, SAVE, REOPEN, VERIFIED, FAILED }
    final int desired;
    Stage stage=Stage.DRAFT;
    long savedAt;
    VwChargeLimitFlow(int desired){this.desired=desired;}
    Action next(VwPresetRules.Page page,Integer actual,boolean dirty,boolean saveReady,long now){
        if(stage==Stage.DRAFT){
            if(page==VwPresetRules.Page.SETTINGS&&actual!=null&&actual==desired&&dirty&&saveReady)return Action.SAVE;
            return Action.WAIT;
        }
        // Give the app time to leave its editor / finish updating after the Save touch.
        if(now-savedAt<2000)return Action.WAIT;
        if(stage==Stage.SAVING&&page==VwPresetRules.Page.DASHBOARD)return Action.REOPEN;
        if(page==VwPresetRules.Page.SETTINGS&&!dirty&&actual!=null){
            return actual==desired?Action.VERIFIED:Action.FAILED;
        }
        return Action.WAIT;
    }
    void submitted(long now){stage=Stage.SAVING;savedAt=now;}
    void reopening(){stage=Stage.REOPENING;}
    String timeout(){
        return stage==Stage.DRAFT?"Charging limit not saved: requested draft or enabled Save button not confirmed"
            :"Save sent, but Volkswagen did not confirm the stored charging limit";
    }
}
