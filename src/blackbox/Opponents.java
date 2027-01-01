package blackbox;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import java.util.*;
import static com.fs.starfarer.api.impl.combat.threat.DisposableThreatFleetManager.FabricatorEscortStrength;
import static com.fs.starfarer.api.impl.campaign.rulecmd.DwellerCMD.DwellerStrength;

final class Opponents {
    enum Category {
        BOUNTIES("MagicBounties"), THREAT("Threat"), DWELLER("Shrouded Dwellers"),
        REMNANT("Remnant"), VANILLA("Vanilla faction presets"),
        TANIA("Navarchy of Tania"), KOL("Knights of Ludd"), HMI("Hazard Mining Incorporated"),
        BULTACH("Bultach Coalition"), IBB("IBB"), SAVED("Saved fleets");
        final String label;
        Category(String label) { this.label=label; }
    }
    // Reports need the ID. Two different fleets can both be called Holy Armada.
    record Preset(String id, Category category, String label, String description, int groups,
                  int budget, FabricatorEscortStrength escorts, DwellerStrength strength) {}
    static final Map<String,Preset> presets=new LinkedHashMap<>();
    static {
        threat("solo","Isolated Fabricator",1,FabricatorEscortStrength.NONE);
        threat("first","First Strike",1,FabricatorEscortStrength.LOW);
        threat("reinforced","First Strike - Reinforced",1,FabricatorEscortStrength.MEDIUM);
        threat("second","Second Strike",2,FabricatorEscortStrength.MEDIUM);
        threat("third","Third Strike",3,FabricatorEscortStrength.MEDIUM);
        threat("heavy","Third Strike - Heavy escort",2,FabricatorEscortStrength.HIGH);
        threat("max","Third Strike - Maximum escort",2,FabricatorEscortStrength.MAXIMUM);
        threat("overwhelming","Third Strike - Overwhelming",3,FabricatorEscortStrength.MAXIMUM);
        dweller(DwellerStrength.JUVENILE,"Feeble","3-4 Tendrils and one Eye or Maelstrom.");
        dweller(DwellerStrength.LOW,"Lesser","6-8 Tendrils, one Eye and 1-2 Maelstroms.");
        dweller(DwellerStrength.MEDIUM,"Greater","9-12 Tendrils, 2-3 Eyes and Maelstroms, one Maw.");
        dweller(DwellerStrength.HIGH,"Transcendent","11-14 Tendrils, 3-5 Eyes and Maelstroms, one Maw.");
        dweller(DwellerStrength.EXTREME,"Transcendent","12-15 Tendrils, 3-5 Eyes and Maelstroms, two Maws.");
        remnant("fragment","Fragment",1,48);
        remnant("sub","Sub-Ordo",1,96);
        remnant("ordo","Ordo",1,160);
        remnant("reinforced","Reinforced Ordo",1,192);
        remnant("heavy","Heavy Ordo",1,288);
        remnant("max","Maximum Ordo",1,384);
        remnant("double","Double Ordo",2,192);
        remnant("triple","Triple Ordo",3,192);
        remnant("ten","Decuple Ordo (10 Ordos)",10,192);
        human("defense/hegemony","Core Worlds Armada","Hegemony / XIV variants and an officer on every ship.",1);
        human("defense/league","All-League Aegis","Persean League / Extra officers and support doctrine.",1);
        human("defense/tritachyon","Capital Assurance Reserve","Tri-Tachyon / High tech and phase ships.",1);
        human("defense/church","Armada of the Ecumene","Luddic Church / Large fleet with carrier support.",1);
        human("defense/hyder","Askonia System Defense Armada","Sindrian Diktat / Oxana Hyder.",1);
        human("defense/caden","Lion's Guard Grand Armada","Sindrian Diktat / Horacio Caden and the Lion's Guard.",1);
        human("patrol/pirates","Pirate Armada","Pirates / Large raiding force.",1);
        human("patrol/path","Holy Armada","Luddic Path / Close-range pressure.",1);
        human("patrol/independent","Elite Mercenary Company","Independents / High-quality ships and extra officers.",1);
        human("patrol/knights","Crusading Armada","Knights of Ludd / Church warships with a heavy combat doctrine.",1);
        human("patrol/hegemony","Hegemony - Double heavy patrol","Two heavy patrols, each with its own commander.",2);
        human("patrol/tritachyon","Tri-Tachyon - Double heavy patrol","Two heavy patrols, each with its own commander.",2);
        human("patrol/league","Persean League - Double heavy patrol","Two heavy patrols, each with its own commander.",2);
        for (var entry:Askonia.values()) add(entry.preset);
        for (var entry:Tania.values()) add(entry.preset);
        for (var entry:Kol.values()) add(entry.preset);
        for (var entry:Hmi.values()) add(entry.preset);
        for (var entry:Bultach.values()) add(entry.preset);
    }
    static void add(Preset p) {
        if (presets.putIfAbsent(p.id,p)!=null) throw new IllegalArgumentException(p.id);
    }
    private static void threat(String key,String label,int n,FabricatorEscortStrength escorts) {
        String desc=n+" Fabricator"+(n==1?"":"s")+
                (escorts==FabricatorEscortStrength.NONE?" with no escorts.":" with "+escorts.name().toLowerCase(Locale.ROOT)+" escort strength.")+
                (key.equals("overwhelming")?" Custom stress test.":"");
        add(new Preset("threat/"+key,Category.THREAT,label,desc,1,n,escorts,null));
    }
    private static void dweller(DwellerStrength str,String label,String desc) {
        add(new Preset("dweller/"+str.name().toLowerCase(Locale.ROOT),Category.DWELLER,
                label+" Manifestation"+(str==DwellerStrength.EXTREME?" - Extreme":""),desc,1,0,null,str));
    }
    private static void remnant(String key,String label,int n,int fp) {
        add(new Preset("remnant/"+key,Category.REMNANT,label,
                (n==1?"Fleet budget of "+fp+" FP.":n+" Ordos with a budget of "+fp+" FP each.")+
                (n==10?" Expect a long fight and large exports.":" Total DP varies with the ships drawn."),
                n,fp,null,null));
    }
    private static void human(String id,String label,String desc,int n) {
        add(new Preset(id,Category.VANILLA,label,desc,n,0,null,null));
    }
    static String label(String key) {
        Preset p=presets.get(key);
        return p==null?Bounties.label(key):p.label;
    }
    static List<String> find(Category category,String query) {
        if (category==Category.BOUNTIES) return Bounties.find(query);
        if (category==Category.IBB && !Ibb.load()) return List.of();
        String q=query.strip().toLowerCase(Locale.ROOT);
        return presets.values().stream().filter(p->p.category==category && available(p.id) &&
                (p.label+" "+p.description+" "+p.id).toLowerCase(Locale.ROOT).contains(q)).map(Preset::id).toList();
    }
    static boolean available(String id) {
        var p=presets.get(id);
        if (p==null) return true;
        return switch(p.category) {
            case TANIA -> Tania.encounter(id).available();
            case KOL -> Kol.encounter(id).available();
            case HMI -> Hmi.encounter(id).available();
            case BULTACH -> Bultach.encounter(id).available();
            case IBB -> Ibb.available(id);
            default -> true;
        };
    }
    static List<CampaignFleetAPI> snapshot(String key) throws Exception {
        Preset p=presets.get(key);
        if (p==null) return List.of(Bounties.snapshot(key));
        if (p.category==Category.SAVED) return List.of(new SavedFleets.Selection(key).load());
        if (p.category==Category.TANIA) return List.of(Tania.encounter(key).snapshot());
        if (p.category==Category.KOL) return List.of(Kol.encounter(key).snapshot());
        if (p.category==Category.HMI) return List.of(Hmi.encounter(key).snapshot());
        if (p.category==Category.BULTACH) return List.of(Bultach.encounter(key).snapshot());
        if (p.category==Category.IBB) return List.of(Ibb.snapshot(key));
        return VanillaFleets.generate(p,new Random());
    }
    static boolean allowsObjectives(String id) {
        var p=presets.get(id);
        if (p==null) return true;
        return switch(p.category) {
            case TANIA -> Tania.encounter(id).allowsObjectives();
            case KOL -> Kol.encounter(id).allowsObjectives();
            case HMI -> Hmi.encounter(id).allowsObjectives();
            case DWELLER -> false;
            default -> true;
        };
    }
    static void configure(String id,BattleCreationContext c) {
        if (id.startsWith("generated/remnant/")) c.aiRetreatAllowed=false;
        if (Bounties.GULF_II.equals(id)) {
            c.aiRetreatAllowed=false;
            c.enemyDeployAll=true;
            c.fightToTheLast=true;
            return;
        }
        var preset=presets.get(id);
        if (preset==null) return;
        switch (preset.category) {
            case THREAT -> {
                c.aiRetreatAllowed=false;
                c.fightToTheLast=true;
                c.extraMapHeight=6000f;
                c.forceObjectivesOnMap=c.objectivesAllowed;
            }
            case DWELLER -> {
                c.aiRetreatAllowed=false;
                c.fightToTheLast=true;
                c.objectivesAllowed=false;
                c.enemyDeployAll=true;
            }
            case REMNANT -> c.aiRetreatAllowed=false;
            case IBB -> c.enemyDeployAll=true;
            case TANIA -> Tania.encounter(id).configure(c);
            case KOL -> Kol.encounter(id).configure(c);
            case HMI -> Hmi.encounter(id).configure(c);
            case BULTACH -> Bultach.encounter(id).configure(c);
            default -> {}
        }
    }
}
