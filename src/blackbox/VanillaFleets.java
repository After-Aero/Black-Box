package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.characters.FullName.Gender;
import com.fs.starfarer.api.impl.campaign.econ.impl.MilitaryBase;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.missions.FleetCreatorMission;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.*;
import com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantSeededFleetManager;
import com.fs.starfarer.api.impl.campaign.rulecmd.DwellerCMD;
import com.fs.starfarer.api.impl.combat.threat.DisposableThreatFleetManager;
import com.fs.starfarer.api.loading.VariantSource;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;

final class VanillaFleets {
    static List<CampaignFleetAPI> generate(Opponents.Preset p,Random random) {
        var fleets=new ArrayList<CampaignFleetAPI>();
        for (int i=0;i<p.groups();i++) {
            var f=switch(p.category()) {
                case THREAT -> DisposableThreatFleetManager.createThreatFleet(p.budget(),0,0,p.escorts(),random);
                case DWELLER -> DwellerCMD.createDwellerFleet(p.strength(),random);
                case REMNANT -> remnant(p.budget(),random);
                case VANILLA -> human(p,random);
                default -> throw new IllegalArgumentException(p.id());
            };
            if (f==null || f.isEmpty()) throw new IllegalStateException("Could not generate "+p.label());
            ready(f);
            f.setName(p.label());
            fleets.add(f);
        }
        return fleets;
    }

    static void ready(CampaignFleetAPI fleet) {
        fleet.inflateIfNeeded();
        fleet.forceSync();
        for (var ship:fleet.getFleetData().getMembersListCopy())
            ship.getRepairTracker().setCR(ship.getRepairTracker().getMaxCR());
    }

    static FleetParamsV3 remnantParams(int fp,Random random) {
        String type=fp>128?FleetTypes.PATROL_LARGE:fp>64?FleetTypes.PATROL_MEDIUM:FleetTypes.PATROL_SMALL;
        var loc=new Vector2f(Global.getSector().getPlayerFleet().getLocationInHyperspace());
        var params=new FleetParamsV3(null,loc,Factions.REMNANTS,1f,type,fp,0,0,0,0,0,0);
        params.random=random;
        return params;
    }

    private static CampaignFleetAPI remnant(int fp,Random random) {
        var f=FleetFactoryV3.createFleet(remnantParams(fp,random));
        if (f!=null) RemnantSeededFleetManager.initRemnantFleetProperties(random,f,false);
        return f;
    }

    // Mirror the RC10 defense fleet builders without registering a PersonalFleetScript in the save.
    private record Defense(String faction,String market,FleetQuality quality,float scale,OfficerNum officers,
                           OfficerQuality training,int carriers,int phase,String... skills) {}
    private static final Map<String,Defense> defense=Map.of(
        "hegemony",new Defense(Factions.HEGEMONY,"coatl",FleetQuality.SMOD_1,1.25f,OfficerNum.ALL_SHIPS,
            OfficerQuality.HIGHER,0,0,Skills.COORDINATED_MANEUVERS,Skills.TACTICAL_DRILLS,
            Skills.CREW_TRAINING,Skills.CARRIER_GROUP,Skills.OFFICER_TRAINING),
        "league",new Defense(Factions.PERSEAN,"kazeron",FleetQuality.SMOD_2,1.25f,OfficerNum.MORE,
            OfficerQuality.HIGHER,0,0,Skills.CREW_TRAINING,Skills.TACTICAL_DRILLS,Skills.SUPPORT_DOCTRINE,Skills.FLUX_REGULATION),
        "tritachyon",new Defense(Factions.TRITACHYON,"culann",FleetQuality.SMOD_3,1.15f,OfficerNum.DEFAULT,
            OfficerQuality.DEFAULT,0,3,Skills.FIGHTER_UPLINK,Skills.FLUX_REGULATION,Skills.PHASE_CORPS,
            Skills.ELECTRONIC_WARFARE,Skills.CYBERNETIC_AUGMENTATION),
        "church",new Defense(Factions.LUDDIC_CHURCH,"hesperus",FleetQuality.HIGHER,1.6f,OfficerNum.DEFAULT,
            OfficerQuality.DEFAULT,2,0,Skills.COORDINATED_MANEUVERS,Skills.CREW_TRAINING,Skills.CARRIER_GROUP));

    private static CampaignFleetAPI human(Opponents.Preset p,Random random) {
        for (var entry:Askonia.values()) if (entry.preset.id().equals(p.id())) return entry.generate(random);
        String key=p.id().split("/")[1];
        Defense d=defense.get(key);
        boolean caden=key.equals("caden");
        var sector=Global.getSector();
        var market=sector.getEconomy().getMarket(d!=null?d.market:"sindria");
        var loc=new Vector2f(market!=null?market.getLocationInHyperspace():sector.getPlayerFleet().getLocationInHyperspace());
        if (p.groups()>1) {
            if (market!=null && !d.faction.equals(market.getFactionId())) market=null;
            return MilitaryBase.createPatrol(FleetFactory.PatrolType.HEAVY,d.faction,null,market,loc,random);
        }
        var m=new FleetCreatorMission(random);
        m.beginFleet();
        if (d!=null) {
            m.triggerCreateFleet(FleetSize.MAXIMUM,d.quality,d.faction,FleetTypes.PATROL_LARGE,loc);
            m.triggerSetFleetSizeFraction(d.scale);
            m.triggerSetFleetOfficers(d.officers,d.training);
            m.triggerSetFleetDoctrineComp(5,d.carriers,d.phase);
            var preference=key.equals("tritachyon")?SkillPickPreference.YES_ENERGY_NO_BALLISTIC_NO_MISSILE_YES_DEFENSE:
                SkillPickPreference.NO_ENERGY_YES_BALLISTIC_YES_MISSILE_YES_DEFENSE;
            var admiral=OfficerManagerEvent.createOfficer(sector.getFaction(d.faction),7,preference,false,null,true,true,-1,random);
            if (Personalities.TIMID.equals(admiral.getPersonalityAPI().getId())) admiral.setPersonality(Personalities.CAUTIOUS);
            admiral.setRankId(Ranks.SPACE_ADMIRAL);
            admiral.setPostId(Ranks.POST_FLEET_COMMANDER);
            m.triggerSetFleetCommander(admiral);
            for(String skill:d.skills) m.triggerFleetAddCommanderSkill(skill,1);
        } else if (caden || key.equals("hyder")) {
            m.triggerCreateFleet(FleetSize.HUGE,caden?FleetQuality.VERY_HIGH:FleetQuality.DEFAULT,
                    caden?Factions.LIONS_GUARD:Factions.DIKTAT,FleetTypes.PATROL_LARGE,loc);
            m.triggerSetFleetOfficers(OfficerNum.MORE,OfficerQuality.DEFAULT);
            m.triggerSetFleetCommander(diktatCommander(caden));
            m.triggerSetFleetFaction(Factions.DIKTAT);
        } else {
            String faction=switch(key) {
                case "pirates" -> Factions.PIRATES;
                case "path" -> Factions.LUDDIC_PATH;
                case "independent" -> Factions.INDEPENDENT;
                // RC10 defines Knights personnel but no independent ship list.
                case "knights" -> Factions.LUDDIC_CHURCH;
                default -> throw new IllegalArgumentException(p.id());
            };
            boolean merc=key.equals("independent");
            m.triggerCreateFleet(FleetSize.HUGE,merc?FleetQuality.VERY_HIGH:FleetQuality.DEFAULT,
                    faction,merc?FleetTypes.MERC_ARMADA:FleetTypes.PATROL_LARGE,sector.getPlayerFleet().getLocationInHyperspace());
            if (key.equals("knights")) {
                m.triggerSetFleetDoctrineComp(5,0,0);
                m.triggerSetFleetFaction(Factions.KOL);
            }
            if (merc) m.triggerSetFleetOfficers(OfficerNum.MORE,OfficerQuality.HIGHER);
        }
        m.triggerSetPatrol();
        m.triggerFleetSetName(p.label());
        m.triggerFleetSetNoFactionInName();
        var f=m.createFleet();
        if (f==null) return null;
        for(var member:f.getFleetData().getMembersListCopy()) {
            if (key.equals("hegemony")) {
                String variant=switch(member.getHullId()) {
                    case "legion","onslaught","eagle" -> member.getHullId()+"_xiv_Elite";
                    case "falcon" -> random.nextBoolean()?"falcon_xiv_Elite":"falcon_xiv_Escort";
                    case "dominator","enforcer" -> member.getHullId()+"_XIV_Elite";
                    default -> null;
                };
                if (variant!=null) member.setVariant(Global.getSettings().getVariant(variant).clone(),false,false);
            }
            if (caden && member.isCapital()) {
                var v=member.getVariant().clone();
                v.setSource(VariantSource.REFIT);
                v.addTag(Tags.TAG_NO_AUTOFIT);
                v.addTag(Tags.VARIANT_CONSISTENT_WEAPON_DROPS);
                member.setVariant(v,false,false);
            }
        }
        return f;
    }

    private static PersonAPI diktatCommander(boolean caden) {
        var original=People.getPerson(caden?People.CADEN:People.HYDER);
        if (original!=null) return Fleets.person(original);
        var p=Global.getFactory().createPerson();
        p.setFaction(Factions.DIKTAT);
        p.setGender(caden?Gender.MALE:Gender.FEMALE);
        p.getName().setFirst(caden?"Horacio":"Oxana");
        p.getName().setLast(caden?"Caden":"Hyder");
        p.setRankId(caden?Ranks.GUARD_HIGH_DEPUTY_EXECUTOR:Ranks.DEPUTY_STAR_MARSHAL);
        p.setPostId(caden?Ranks.POST_GUARD_LEADER:Ranks.POST_FLEET_COMMANDER);
        p.getStats().setLevel(caden?1:4);
        for (String skill:caden?List.of(Skills.CARRIER_GROUP):List.of(Skills.COORDINATED_MANEUVERS,
                Skills.TACTICAL_DRILLS,Skills.SUPPORT_DOCTRINE,Skills.CREW_TRAINING)) p.getStats().setSkillLevel(skill,1);
        return p;
    }
}
