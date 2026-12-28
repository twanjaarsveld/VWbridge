package nl.twanjaarsveld.vwbridge;

import java.util.*;
import java.util.regex.*;

/** Canonical semantic vocabulary for English and Dutch Volkswagen accessibility labels.
 * Translation is local, deterministic, and never changes raw user-recorded recipes. */
final class VwLabels {
    static final class Rule {
        final Pattern expression;final String value;
        Rule(String expression,String value){this.expression=Pattern.compile("(?<![\\p{L}\\p{N}])(?:"+expression+")(?![\\p{L}\\p{N}])");this.value=value;}
    }
    static final Rule[] RULES={
        // Long, specific phrases first, before words shared by multiple controls.
        new Rule("accu[- ]actieradius|actieradius van de accu|actieradius accu","battery range"),
        new Rule("overzicht actieradius|actieradiusoverzicht","range overview"),
        new Rule("details inzien|details bekijken|details weergeven|details openen","open details"),
        new Rule("digitale extra['’]s|digitale extras","digital extras"),
        new Rule("vertrektijden|vertrektijd(en)?","departure times"),
        new Rule("gebruikers","users"),
        new Rule("wijzigingen opslaan","save changes"),
        new Rule("opslaan","save"),
        new Rule("instellingen","settings"),
        new Rule("voertuignaam|autonaam|naam van de auto|naam van het voertuig|naam auto|naam voertuig","vehicle name"),
        new Rule("gereduceerde ac[- ]laadstroom|verlaagde ac[- ]laadstroom|verminderde ac[- ]laadstroom|lagere ac[- ]laadstroom|ac[- ]laadstroom verlagen|ac[- ]laadstroom beperken|ac[- ]laadstroom reduceren","reduced ac charging current"),
        new Rule("geoptimaliseerd accugebruik|geoptimaliseerd gebruik van de accu|accugebruik optimaliseren|accugebruik geoptimaliseerd|optimaal accugebruik|geoptimaliseerd gebruik accu","optimised battery use"),
        new Rule("laaddoel (?:is )?bereikt|laadlimiet (?:is )?bereikt|doellaadniveau (?:is )?bereikt|gewenst laadniveau (?:is )?bereikt|gewenste laadniveau (?:is )?bereikt|doel(?:laadniveau)? is bereikt","target charge level reached"),
        new Rule("conserveringsladen|instandhoudingsladen|onderhoudsladen|behoudsladen|conserverend laden|instandhouding(?:s)?laden","conservation charging"),
        new Rule("laadkabel niet aangesloten|geen laadkabel aangesloten","charging cable not connected"),
        new Rule("laadgrens|laadlimiet|laadlimiet van de accu|laaddoel|doellaadniveau","charge limit"),
        new Rule("(?:accu )?(?:opladen|laden) tot(?: maximaal| en met)?|maximaal laadniveau","charging up to"),
        new Rule("laadkabel aansluiten|sluit (?:de |een )?laadkabel aan|laadkabel verbinden|verbind (?:de |een )?laadkabel","connect charging cable"),
        new Rule("laadkabel aangesloten","charging cable connected"),
        new Rule("laden (?:is )?gepauzeerd|opladen (?:is )?gepauzeerd|laadproces gepauzeerd","charging paused"),
        new Rule("laden (?:is )?gestopt|opladen (?:is )?gestopt|laadproces gestopt|laadproces beëindigd|laden beëindigd","charging stopped"),
        new Rule("laden (?:is )?voltooid|opladen (?:is )?voltooid|laden (?:is )?afgerond|opladen (?:is )?afgerond|laadproces (?:is )?voltooid|laadproces (?:is )?afgerond|laadproces gereed|laden (?:is )?gereed|opladen (?:is )?gereed|volledig opgeladen|accu (?:is )?opgeladen","charging completed"),
        new Rule("laden (?:is )?onderbroken|opladen (?:is )?onderbroken|laadproces onderbroken","charging interrupted"),
        new Rule("laden (?:is )?gepland|opladen (?:is )?gepland","charging scheduled"),
        new Rule("wordt (?:momenteel |nu )?niet opgeladen|wordt niet geladen|niet aan het laden|niet aan het opladen|niet opgeladen|niet laden|niet opladen","not charging"),
        new Rule("wordt (?:momenteel |nu )?opgeladen|wordt (?:momenteel |nu )?geladen|bezig met opladen|bezig met laden|aan het opladen|aan het laden|laadproces actief","charging"),
        new Rule("wachten op laden|wachten op opladen|wacht op laden|wacht op opladen|wacht op laadproces","waiting to charge"),
        new Rule("klaar om (?:op te laden|te laden)|klaar voor laden","ready to charge"),
        new Rule("(?:opladen|laden|laadproces) (?:starten|start)|start(?:en)? (?:met )?(?:opladen|laden)|(?:begin|beginnen) met (?:opladen|laden)","start charging"),
        new Rule("(?:opladen|laden|laadproces) (?:stoppen|stop|beëindigen)|stop(?:pen)? (?:met )?(?:opladen|laden)","stop charging"),
        new Rule("direct opladen|direct laden|onmiddellijk opladen|onmiddellijk laden|meteen opladen|meteen laden","immediate charging"),
        new Rule("laden op (?:de |het )?vertrektijd|opladen op (?:de |het )?vertrektijd","charging at departure time"),
        new Rule("laden op voorkeurstijden|opladen op voorkeurstijden|laden tijdens voorkeurstijden","charging at preferred times"),
        new Rule("gepland opladen|gepland laden","scheduled charging"),
        new Rule("laadmethode wijzigen|laadmodus wijzigen|laadwijze wijzigen","change charging method"),
        new Rule("laadmethode|laadmodus|laadwijze","charging method"),
        new Rule("laadstatus|oplaadstatus|status van het laden","charging status"),
        new Rule("laadniveau van de accu|laadniveau van de batterij|laadniveau accu|acculading|acculaadniveau|accu[- ]laadniveau|accu[- ]laadstatus","battery charge level"),
        new Rule("laaddetails|laadgegevens|oplaadgegevens|oplaaddetails","charging details"),
        new Rule("resterende (?:op)?laadtijd|resterende tijd voor (?:op)?laden|nog te laden tijd","remaining charging time"),
        new Rule("laadtijd resterend|laadtijd over|resterende laadtijd","charging time left"),
        new Rule("laadvermogen|oplaadvermogen","charging power"),
        new Rule("laadsnelheid|oplaadsnelheid","charging speed"),
        new Rule("voorruitverwarming|ruitverwarming|raamverwarming|ruitenverwarming|ruitverwarming voor","window heating"),
        new Rule("voorklimatisering|voorklimatiseren|klimatisering|klimatiseren|klimaatregeling|airconditioning","air conditioning"),
        new Rule("accuniveau|accupercentage|accu|batterij(?:niveau)?","battery"),
        new Rule("actieradius","range"),
        new Rule("procent","percent"),
        new Rule("kilometers per uur|kilometer per uur|km per uur|km/u","km/h"),
        new Rule("één(?=\\s+(?:uur|uren|minuut|minuten))|een(?=\\s+(?:uur|uren|minuut|minuten))","one"),
        new Rule("minuten","minutes"),
        new Rule("minuut","minute"),
        new Rule("uren|uur","hours"),
        new Rule("knop","button")
    };
    static final Pattern DUTCH=Pattern.compile("(?i)[\\p{L}]*?(?:klimatiser|klimaatregeling|actieradius|accu|batterij|conserveringsladen|instandhoudingsladen|onderhoudsladen|behoudsladen|instandhoudingladen|laad|opladen|opgeladen|geladen|\\bladen\\b|autonaam|voertuignaam|naam van de auto|naam van het voertuig|naam auto|naam voertuig|instellingen|vertrektijd|digitale extra|details inzien|details bekijken|details weergeven|details openen|ruitverwarming|opslaan|procent|kilometer per uur|\\buur\\b|\\buren\\b|\\bminuut\\b|\\bminuten\\b|\\buit\\b|\\baan\\b|\\bstarten\\b|\\bstoppen\\b|\\bknop\\b|\\bgebruikers\\b|\\bairconditioning\\b)");
    static String canonical(String text){
        String t=text==null?"":text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\u00a0\\u202f]+"," ").trim();
        if(t.isEmpty()||!DUTCH.matcher(t).find())return t;
        // Exact or scoped state/action tokens, not arbitrary substrings of addresses or vehicle names.
        t=t.replaceFirst("^uit(?=\\s*[.]?$)","off").replaceFirst("^aan(?=\\s*[.]?$)","on");
        t=t.replaceFirst("^starten(?=\\s*[.]?$|[.,: ]+knop[.]?$)","start")
           .replaceFirst("^stoppen(?=\\s*[.]?$|[.,: ]+knop[.]?$)","stop");
        for(Rule rule:RULES)t=rule.expression.matcher(t).replaceAll(Matcher.quoteReplacement(rule.value));
        t=t.replaceAll("(air conditioning[.,: ]+)(?:uit)(?=[., ]|$)","$1off")
           .replaceAll("(air conditioning[.,: ]+)(?:aan)(?=[., ]|$)","$1on")
           .replaceAll("air conditioning (?:starten|start)","start air conditioning")
           .replaceAll("air conditioning (?:stoppen|stop|beëindigen)","stop air conditioning")
           .replaceAll("starten air conditioning","start air conditioning")
           .replaceAll("stoppen air conditioning","stop air conditioning")
           .replaceFirst("^(?:opladen|laden)(?=[.]?$)","charging")
           .replaceFirst("^(\\d{1,3} *% *[·•,.:;–-] *)laden(?=[.]?$)","$1charging");
        return t;
    }
}
