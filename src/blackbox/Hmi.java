package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI.ShipPickParams;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent;
import com.fs.starfarer.api.impl.campaign.fleets.*;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.procgen.DefenderDataOverride;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageEntityGeneratorOld;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.SalvageGenFromSeed.*;
import data.campaign.procgen.*;
import data.scripts.world.HMI_Utils;
import java.lang.invoke.MethodHandles;
import java.util.Locale;
import java.util.Random;

enum Hmi {
    HORROR("Abyssal Horror","Seele / Its other forms appear in combat. Only the enemy Horror can take control of your ships."),
    MANSA("Mansa - Mess Remnant station","The Mess / The station fights alone. Nearby patrols are separate fleets."),
    RAMPANT("Rampant Domain Mothership","The mothership and its escorts. Their strength depends on the Derelicts you've defeated."),
    AUDIENCE("The Audience","Temple Mount / Brother Francis and his phase fleet."),
    EXECUTIVE("Disgraced executive","Kurita's target and escorts. The mission stays untouched."),

    PEGASUS("Deep Space Dockworks - Pegasus",1),
    INVICTUS("Deep Space Dockworks - Invictus",2),
    CONQUEST("Deep Space Dockworks - Conquest",3),
    ODYSSEY("Deep Space Dockworks - Odyssey",4),
    MERCENARIES("Dockworks - Outlying stations","Mercenary defenders of the Reactivated Mining Station and Makeshift Refinery."),

    OPUNTIA_PATROL("Opuntia - Mess patrol","The Mess / Patrol from the infested station."),
    MANSA_PATROL("Mansa - Mess Remnant patrol","The Mess / Patrol from the coronal tap."),
    RAMPANT_PATROL("Rampant Mothership - Patrol","Derelict patrol without the mothership."),
    TEMPLE_PATROL("Temple Mount - Patrol","Luddic Path / Phase ships with Solar Shielding."),
    DOCKS_PATROL("Deep Space Dockworks - Patrol","Mercenary patrol with Solar Shielding."),

    MINING("Opuntia - Mining station","The Mess / Mining station defenders, 20-60 FP."),
    HABITAT("Opuntia - Orbital habitat","The Mess / Orbital habitat defenders, 50-100 FP."),
    RESEARCH("Opuntia - Research station","The Mess / Research station defenders, 185-250 FP.");

    static final String MOD="HMI";
    final Opponents.Preset preset;
    private final int flagship;
    private boolean unavailable;

    Hmi(String label,int flagship) {
        this(label,"Blutarch's mercenary defense fleet. Your campaign keeps its own flagship roll.",flagship);
    }

    Hmi(String label,String description) { this(label,description,0); }

    Hmi(String label,String description,int flagship) {
        preset=new Opponents.Preset("hmi/"+name().toLowerCase(Locale.ROOT),Opponents.Category.HMI,label,description,1,0,null,null);
        this.flagship=flagship;
    }

    static boolean enabled() { return Global.getSettings().getModManager().isModEnabled(MOD); }
    static Hmi encounter(String id) { return valueOf(id.substring("hmi/".length()).toUpperCase(Locale.ROOT)); }
    boolean available() { return !unavailable && enabled(); }

    CampaignFleetAPI snapshot() {
        if (!available()) throw new IllegalStateException(preset.label()+" is unavailable.");
        // Several HMI builders flip this global while fitting ships.
        boolean automated=DModManager.assumeAllShipsAreAutomated;
        try {
            var fleet=Builders.build(this);
            if (fleet==null || fleet.isEmpty()) throw new IllegalStateException("No ships generated for "+preset.label());
            if (!fleet.isInflated() && fleet.getInflater()!=null) {
                fleet.getInflater().inflate(fleet);
                fleet.setInflated(true);
            }
            fleet.forceSync();
            return Fleets.copy(fleet,1);
        } catch (ReflectiveOperationException | LinkageError | AssertionError error) {
            unavailable=true;
            throw new IllegalStateException(preset.label()+" is unavailable until restart. Check starsector.log for "+preset.id()+".",error);
        } finally {
            DModManager.assumeAllShipsAreAutomated=automated;
        }
    }

    boolean allowsObjectives() {
        return switch (this) {
            case HORROR, MANSA, RAMPANT, OPUNTIA_PATROL, MINING, HABITAT, RESEARCH -> false;
            default -> true;
        };
    }

    void configure(BattleCreationContext c) {
        switch (this) {
            case EXECUTIVE, TEMPLE_PATROL, DOCKS_PATROL -> { return; }
            case OPUNTIA_PATROL, MANSA_PATROL, RAMPANT_PATROL -> {}
            default -> c.enemyDeployAll=true;
        }
        c.aiRetreatAllowed=false;
        if (!allowsObjectives()) c.objectivesAllowed=false;
        if (this==MANSA || this==RAMPANT_PATROL) c.fightToTheLast=true;
    }

    // Keep references to HMI's classes out of the picker when the mod is disabled.
    private static final class Builders {
        static CampaignFleetAPI build(Hmi entry) throws ReflectiveOperationException {
            return switch (entry) {
                case MANSA -> station();
                case EXECUTIVE -> executive();
                case RAMPANT -> defenders("derelict_rampant_mothership",null,new SalvageDefenderModificationPluginImpl());
                case HORROR -> defenders("hmi_station_nightmare",new DefenderDataOverride("hmi_nightmare",1,100,400,10),
                        new NightmareDefenderPluginImpl());
                case AUDIENCE -> defenders(Entities.STATION_RESEARCH,new DefenderDataOverride(Factions.LUDDIC_PATH,1,20,20,1),
                        new BlackLuddStationPluginImpl());
                case PEGASUS, INVICTUS, CONQUEST, ODYSSEY -> dockworks(entry.flagship);
                case MERCENARIES -> defenders(Entities.STATION_MINING,new DefenderDataOverride(Factions.MERCENARY,1,50,120,300),null);
                case MINING -> defenders(Entities.STATION_MINING,new DefenderDataOverride("mess",1,20,60),null);
                case HABITAT -> defenders(Entities.ORBITAL_HABITAT,new DefenderDataOverride("mess",1,50,100),null);
                case RESEARCH -> defenders(Entities.STATION_RESEARCH,new DefenderDataOverride("mess",1,185,250),null);
                default -> patrol(entry);
            };
        }

        private static CampaignFleetAPI patrol(Hmi entry) {
            var system=new PreviewSystem();
            var anchor=system.createToken(0,0);
            // A minimum and maximum of one lets the manager roll its first patrol at any distance.
            SourceBasedFleetManager manager=switch (entry) {
                case OPUNTIA_PATROL -> new MessStationFleetManager(anchor,1,1,1,15,5,25);
                case MANSA_PATROL -> new MessRemnStationFleetManager(anchor,1,1,1,10,30,60);
                case RAMPANT_PATROL -> new HMIRAMPANTStationFleetManager(anchor,1,1,1,25,10,14);
                case TEMPLE_PATROL -> new BlackLuddStationFleetManager(anchor,1,1,1,15,20,50);
                case DOCKS_PATROL -> new MysterySiteStationFleetManager(anchor,1,1,1,25,8,12);
                default -> throw new IllegalArgumentException(entry.preset.id());
            };
            manager.advance(0);
            return system.fleet();
        }

        private static CampaignFleetAPI dockworks(int flagship) throws ReflectiveOperationException {
            // HMI rolls once per game session. Even an unrolled campaign must get its null back.
            var type=HMIThemeGenerator.randomNumberGetter.class;
            var roll=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findStaticVarHandle(type,"randomNumber",Float.class);
            Float before=(Float)roll.getAndSet(Float.valueOf(flagship));
            try {
                return defenders(Entities.STATION_RESEARCH,new DefenderDataOverride(Factions.MERCENARY,1,20,20,1),
                        new MysteryDockyardsStationPluginImpl());
            } finally {
                roll.set(before);
            }
        }

        // SalvageGenFromSeed normally stores the defenders on the campaign entity.
        private static CampaignFleetAPI defenders(String site,DefenderDataOverride override,SalvageDefenderModificationPlugin plugin) {
            var spec=SalvageEntityGeneratorOld.getSalvageSpec(site);
            var random=new Random();
            var p=new SDMParams();
            p.entity=new PreviewSystem().createToken(0,0);
            p.factionId=override==null?spec.getDefFaction():override.defFaction;
            float min=override==null?spec.getMinStr():override.minStr;
            float max=override==null?spec.getMaxStr():override.maxStr;
            float strength=min+Math.round(random.nextFloat()*(max-min));
            float quality=spec.getDefQuality();
            if (plugin!=null) {
                strength=plugin.getStrength(p,strength,random,override!=null);
                quality=plugin.getQuality(p,quality,random,override!=null);
            }
            var params=new FleetParamsV3(null,null,p.factionId,quality,FleetTypes.PATROL_SMALL,(int)strength,0,0,0,0,0,0);
            params.random=random;
            var faction=Global.getSector().getFaction(p.factionId);
            params.withOfficers=faction.getCustomBoolean(Factions.CUSTOM_OFFICERS_ON_AUTOMATED_DEFENSES);
            params.minShipSize=override==null?(int)spec.getMinDefenderSize():override.minDefenderSize;
            params.maxShipSize=override==null?(int)spec.getMaxDefenderSize():override.maxDefenderSize;
            var fleet=FleetFactoryV3.createFleet(params);
            if (fleet==null || fleet.isEmpty()) throw new IllegalStateException("No defenders generated for "+site);
            if (fleet.getInflater()!=null) fleet.getInflater().setRemoveAfterInflating(false);
            fleet.setName("Automated Defenses");
            if (override==null) {
                faction.pickShipAndAddToFleet(spec.getStationRole(),ShipPickParams.all(),fleet,random);
                if (fleet.getFleetData().getMembersListCopy().stream().noneMatch(m -> m.isStation()))
                    throw new IllegalStateException("Missing Rampant Domain Mothership");
                fleet.getFleetData().sort();
            }
            fleet.clearAbilities();
            if (plugin!=null) plugin.modifyFleet(p,fleet,random,override!=null);
            fleet.getFleetData().sort();
            return fleet;
        }

        private static CampaignFleetAPI station() {
            var fleet=FleetFactoryV3.createEmptyFleet("mess_remnant",FleetTypes.BATTLESTATION,null);
            var station=fleet.getFleetData().addFleetMember(HMI_Utils.MESS_REMNANT_STATION);
            station.getRepairTracker().setCR(station.getRepairTracker().getMaxCR());
            fleet.setStationMode(true);
            fleet.addTag("mess_remnant_station");
            var commander=OfficerManagerEvent.createOfficer(fleet.getFaction(),HMI_Utils.level,true);
            commander.getStats().setSkillLevel(Skills.GUNNERY_IMPLANTS,3);
            fleet.setCommander(commander);
            station.setCaptain(commander);
            return fleet;
        }

        // Starting Kurita's mission would also abort any copy already in progress.
        private static CampaignFleetAPI executive() {
            var executive=Global.getSector().getFaction(MOD).createRandomPerson();
            executive.setRankId(Ranks.SPACE_ADMIRAL);
            executive.setPostId(Ranks.POST_SENIOR_EXECUTIVE);
            var params=new FleetParamsV3(null,null,MOD,null,FleetTypes.PATROL_MEDIUM,50,10,10,0,0,0,-.25f);
            params.averageSMods=2;
            var fleet=FleetFactoryV3.createFleet(params);
            fleet.setName(executive.getNameString()+"'s Fleet");
            fleet.setNoFactionInName(true);
            fleet.setCommander(executive);
            fleet.getFlagship().setCaptain(executive);
            return fleet;
        }
    }
}
