package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.OfficerQuality;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantSeededFleetManager;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;

final class FleetGenerator {
    private static final Set<String> VANILLA=Set.of(
            Factions.HEGEMONY,Factions.INDEPENDENT,Factions.LUDDIC_CHURCH,Factions.LUDDIC_PATH,
            Factions.PERSEAN,Factions.PIRATES,Factions.REMNANTS,Factions.DIKTAT,Factions.TRITACHYON,
            Factions.DIKTAT_ACHILLES,Factions.KOL,Factions.LIONS_GUARD,Factions.MERCENARY,
            Factions.NEUTRAL,Factions.POOR,Factions.SCAVENGERS,Factions.SLEEPER,
            Factions.PLAYER,Factions.DERELICT,Factions.OMEGA,Factions.THREAT,Factions.DWELLER);
    private static final Comparator<FactionAPI> MENU_ORDER=Comparator
            .comparing((FactionAPI f)->!VANILLA.contains(f.getId()))
            .thenComparing(FactionAPI::getDisplayName,String.CASE_INSENSITIVE_ORDER);

    enum Quality {
        DEFAULT("Faction default",null), PRISTINE("Pristine",null),
        ONE("1 S-mod",1), TWO("2 S-mods",2), THREE("3 S-mods",3);
        final String label;
        final Integer average;
        Quality(String label,Integer average) { this.label=label; this.average=average; }
    }

    enum Officers {
        DEFAULT("Faction default"), COMMANDER("Commander only"), MAXIMUM("Vanilla maximum");
        final String label;
        Officers(String label) { this.label=label; }
    }

    enum Cores {
        DEFAULT("Faction default",null), GAMMA("Gamma",OfficerQuality.AI_GAMMA),
        BETA("Beta",OfficerQuality.AI_BETA), ALPHA("Alpha",OfficerQuality.AI_ALPHA);
        final String label;
        final OfficerQuality grade;
        Cores(String label,OfficerQuality grade) { this.label=label; this.grade=grade; }
    }

    final FactionAPI faction;
    int target=240;
    Quality quality=Quality.DEFAULT;
    Officers officers=Officers.DEFAULT;
    Cores cores=Cores.DEFAULT;
    boolean admiral=true;

    FleetGenerator(FactionAPI faction,FleetGenerator from) {
        this.faction=faction;
        if (from==null) return;
        target=from.target;
        quality=from.quality;
        officers=from.officers;
        cores=from.cores;
        admiral=from.admiral;
    }

    static List<FactionAPI> find(String query) {
        String key=searchKey(query);
        return Global.getSector().getAllFactions().stream()
                .filter(FleetGenerator::supports)
                .filter(f->key.isEmpty() || searchKey(f.getDisplayName()).contains(key) || searchKey(f.getId()).contains(key))
                .sorted(MENU_ORDER).toList();
    }

    private static String searchKey(String text) {
        return text.toLowerCase(Locale.ROOT).replace(" ","").replace("-","").replace("_","");
    }

    private static boolean supports(FactionAPI faction) {
        if (faction.isPlayerFaction()) return false;
        return switch (faction.getId()) {
            case Factions.REMNANTS -> true;
            case Factions.THREAT, Factions.DWELLER, Factions.OMEGA, Factions.DERELICT -> false;
            default -> faction.isShowInIntelTab() && !faction.getKnownShips().isEmpty();
        };
    }

    boolean remnant() { return Factions.REMNANTS.equals(faction.getId()); }

    int officerLimit() {
        var settings=Global.getSettings();
        return settings.getInt("officerAIMax")+
                (int)(faction.getDoctrine().getOfficerQuality()*settings.getFloat("officerAIMaxMercsMult"));
    }

    private FleetParamsV3 params(int fp,Random random) {
        FleetParamsV3 params;
        if (remnant()) {
            params=VanillaFleets.remnantParams(fp,random);
            params.aiCores=cores.grade;
        } else {
            var location=Global.getSector().getPlayerFleet().getLocationInHyperspace();
            params=new FleetParamsV3(new Vector2f(location),faction.getId(),null,FleetTypes.PATROL_LARGE,fp,0,0,0,0,0,0);
            params.random=random;
            // RC10's simulator uses 2. At 1 the inflater can still roll a D-mod.
            if (quality!=Quality.DEFAULT) params.qualityOverride=2f;
            params.averageSMods=quality.average;
            if (officers==Officers.COMMANDER) params.maxOfficersToAdd=0;
            if (officers==Officers.MAXIMUM) {
                // FleetFactoryV3 adds the bonus to both the request and its ceiling. Keep the original ceiling.
                params.officerNumberBonus=officerLimit();
                params.maxOfficersToAdd=params.officerNumberBonus;
            }
        }
        params.ignoreMarketFleetSizeMult=true;
        if (!admiral) params.noCommanderSkills=true;
        return params;
    }

    FleetChoice generate() {
        var anchor=Global.getSector().getPlayerFleet();
        var random=new Random();
        CampaignFleetAPI best=null;
        int fp=target,closest=0;
        // The factory spends FP. Measure DP after outfitting and keep the closest whole fleet.
        for (int attempt=0;attempt<3;attempt++) {
            var fleet=FleetFactoryV3.createFleet(params(fp,random));
            if (fleet==null || fleet.isEmpty()) continue;
            if (fleet==anchor || fleet.getBattle()!=null
                    || fleet.getContainingLocation()!=null && fleet.getContainingLocation().getFleets().contains(fleet))
                throw new IllegalStateException("The generator returned a live campaign fleet.");
            VanillaFleets.ready(fleet);
            int actual=FleetChoice.dp(fleet);
            if (actual<=0) continue;
            if (best==null || Math.abs(actual-target)<Math.abs(closest-target)) {
                best=fleet;
                closest=actual;
            }
            if (actual==target) break;
            fp=Math.max(1,Math.min(2*target,Math.round((float)fp*target/actual)));
        }
        if (best==null) throw new IllegalStateException("Could not generate a combat fleet for "+faction.getDisplayName()+".");
        if (remnant()) RemnantSeededFleetManager.initRemnantFleetProperties(random,best,false);
        String settings=remnant()?cores.name():quality.name()+"/"+officers.name();
        String id="generated/"+faction.getId()+"/"+target+"/"+settings+(admiral?"/doctrine":"/no-admiral-skills");
        return new FleetChoice(id,
                faction.getDisplayName()+" / "+closest+" DP",List.of(best),"");
    }
}
