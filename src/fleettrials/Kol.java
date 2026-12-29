package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.SalvageGenFromSeed.SDMParams;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.campaign.StarSystem;
import org.magiclib.util.MagicCampaign;
import org.selkie.kol.fleets.KnightsExpeditionsManager;
import org.selkie.zea.fleets.ZeaFleetManager;
import org.selkie.zea.fleets.ZeaTTBoss2DefenderPlugin;
import org.selkie.zea.helpers.ZeaStaticStrings;
import org.selkie.zea.helpers.ZeaUtils;
import org.selkie.zea.world.PrepareDarkDeeds;
import java.util.*;
import static com.fs.starfarer.api.impl.campaign.ids.Skills.*;

enum Kol {
    NIAN("Nian","Dawntide / The Devourer. 500 FP of escorts.","zea_boss_nian_Salvation"),
    YUKIONNA("Yukionna","Duskborne / Two Ayakashis and 360 FP of escorts.","zea_boss_yukionna_Ultimate"),
    AMATERASU("Amaterasu","Elysians / 440 FP of escorts.","zea_boss_amaterasu_Blinding"),
    HEART("Corrupting Heart","Elysians / A 440 FP task force plus another 440 FP of escorts.","zea_boss_corruptingheart_Unholy"),
    NINAYA("TTS Ninaya","Tri-Tachyon / Starts alone. Two Hyperions can join mid-fight.","zea_boss_ninaya_Nightdemon"),
    NINMAH("TTS Ninmah","Tri-Tachyon / Five escorts at the start. Three more can join mid-fight.","zea_boss_ninmah_Undoer"),
    NINEVEH("TTS Nineveh","Tri-Tachyon / Black Site Fleet with Remnant support. Six more ships can join mid-fight.","zea_boss_nineveh_Souleater"),
    HAMMER("Hammer of Ludd","Luddic Path / Invictus. In the Glory of the Blessed. 400 FP minimum.","kol_invictus_lp_Hallowed"),
    EMBRACE("Ludd's Embrace","Luddic Path / Retribution. To Them Eternal Rest. 275 FP minimum.","kol_boss_ret_lp_Overdriven"),

    DAWN("Dawntide - Patrol","zea_dawn",60,180),
    DAWN_HEAVY("Dawntide - Heavy patrol","zea_dawn",300,425),
    DUSK("Duskborne - Patrol","zea_dusk",70,175),
    DUSK_HEAVY("Duskborne - Heavy patrol","zea_dusk",300,425),
    ELYSIAN("Elysians - Patrol","zea_elysians",60,180),
    ELYSIAN_HEAVY("Elysians - Heavy patrol","zea_elysians",180,340),

    SCOUT("Knights - Scouts","kolScout",4,6,5,0),
    PATROL("Knights - Patrol","kolPatrol",8,16,8,0),
    WARRIORS("Knights - Holy Warriors","kolHolyWarriors",10,20,8,0),
    ARMADA("Knights - Armada","kolArmada",16,28,10,16);

    static final String MOD="knights_of_ludd";
    private static final String KNIGHTS="knights_of_selkie";
    private static final String BOSS="$zea_boss";
    private static final String EXCLUDE_TERRAIN="zea_rulesfortheebutnotforme";
    final Opponents.Preset preset;
    final String variant;
    private final Patrol patrol;
    private final Expedition expedition;
    private boolean unavailable;

    private record Patrol(String faction,int min,int max) {}
    private record Expedition(String type,int min,int max,int tanker,int freighter) {}

    Kol(String label,String description,String variant) {
        this(label,"Boss / "+description,variant,null,null);
    }

    Kol(String label,String faction,int min,int max) {
        this(label,"Abyssal patrol / "+min+"-"+max+" FP plus escorts from a second faction.",
                null,new Patrol(faction,min,max),null);
    }

    Kol(String label,String type,int min,int max,int tanker,int freighter) {
        this(label,"Knights expedition / "+5*min+"-"+5*max+" combat FP before market modifiers.",
                null,null,new Expedition(type,min,max,tanker,freighter));
    }

    Kol(String label,String description,String variant,Patrol patrol,Expedition expedition) {
        preset=new Opponents.Preset("kol/"+name().toLowerCase(Locale.ROOT),Opponents.Category.KOL,label,description,1,0,null,null);
        this.variant=variant;
        this.patrol=patrol;
        this.expedition=expedition;
    }

    static Kol encounter(String id) { return valueOf(id.substring("kol/".length()).toUpperCase(Locale.ROOT)); }

    static boolean enabled() { return Global.getSettings().getModManager().isModEnabled(MOD); }

    boolean available() {
        if (!enabled() || unavailable) return false;
        try {
            if (variant!=null && Global.getSettings().getVariant(variant)==null)
                throw new IllegalStateException("Missing flagship "+variant);
            return true;
        } catch (RuntimeException | LinkageError | AssertionError error) {
            disable(error);
            return false;
        }
    }

    private IllegalStateException disable(Throwable error) {
        unavailable=true;
        String message=preset.label()+" is unavailable until restart. Check starsector.log for "+preset.id()+".";
        Global.getLogger(Kol.class).warn(message,error);
        return new IllegalStateException(message,error);
    }

    CampaignFleetAPI snapshot() {
        if (!available()) throw new IllegalStateException(preset.label()+" is unavailable.");
        try {
            return extract(build());
        } catch (RuntimeException | LinkageError | AssertionError error) {
            throw disable(error);
        }
    }

    CampaignFleetAPI extract(CampaignFleetAPI fleet) {
        if (fleet==null || fleet.getFlagship()==null) throw new IllegalStateException("Missing fleet or flagship");
        fleet.inflateIfNeeded();
        fleet.forceSync();
        if (variant!=null) {
            // Ninmah's inflater gives the fit a new ID.
            var hull=Global.getSettings().getVariant(variant).getHullSpec().getHullId();
            if (!hull.equals(fleet.getFlagship().getHullId())) throw new IllegalStateException("Expected "+variant);
        }
        var copy=Fleets.copy(fleet,1);
        if (variant!=null && !pather()) {
            // The fleet memory stays behind when you borrow the ship. KoL also checks the variant.
            var fit=copy.getFlagship().getVariant();
            fit.setSource(VariantSource.REFIT);
            fit.addTag(BOSS);
            fit.addTag(Tags.SHIP_LIMITED_TOOLTIP);
            if (this!=NINMAH) copy.addTag(EXCLUDE_TERRAIN);
        }
        for (var member:copy.getFleetData().getMembersListCopy())
            member.getRepairTracker().setCR(member.getRepairTracker().getMaxCR());
        return copy;
    }

    private boolean pather() { return this==HAMMER || this==EMBRACE; }

    private CampaignFleetAPI build() {
        if (expedition!=null) return expedition(expedition,new Random());
        if (pather()) {
            var captain=MagicCampaign.createCaptainBuilder(Factions.LUDDIC_PATH).create();
            return taskForce(Factions.LUDDIC_PATH,preset.label(),this==HAMMER?"In the Glory of the Blessed":"To Them Eternal Rest",
                    captain,this==HAMMER?400:275,2f);
        }
        if (patrol!=null) {
            var fleet=ZeaFleetManager.spawnFleet(new Random().nextLong(),.35f,new StarSystem("The Trials"),
                    patrol.faction,patrol.min,patrol.max);
            ZeaFleetManager.setAICaptains(fleet);
            fleet.addTag(EXCLUDE_TERRAIN);
            return fleet;
        }
        return switch (this) {
            case NIAN -> abyss("zea_dawn","The Devourer","XLLM01H3R","zea_boss_nian",500);
            case YUKIONNA -> abyss("zea_dusk","Yukionna","Songtress","zea_boss_yukionna",360);
            case AMATERASU -> abyss("zea_elysians","Amaterasu","Amaterasu","zea_boss_amaterasu",440);
            case HEART -> abyss("zea_elysians","Corrupting Heart","Corrupting","zea_boss_corrupting_heart",440);
            case NINAYA -> ninaya();
            case NINMAH -> {
                var defenders=Global.getFactory().createEmptyFleet(Factions.TRITACHYON,"Unidentified Fleet",true);
                var params=new SDMParams();
                params.factionId=Factions.TRITACHYON;
                new ZeaTTBoss2DefenderPlugin().modifyFleet(params,defenders,new Random(),true);
                defenders.getFleetData().sort();
                yield defenders;
            }
            case NINEVEH -> {
                var site=new BlackSite();
                PrepareDarkDeeds.addTT3Fleet(site.createToken(0,0),site);
                yield site.defenders;
            }
            default -> throw new IllegalArgumentException(preset.id());
        };
    }

    private CampaignFleetAPI taskForce(String faction,String name,String ship,PersonAPI captain,int fp,float quality) {
        return MagicCampaign.createFleetBuilder().setFleetName(name).setFleetFaction(faction).setFleetType(FleetTypes.TASK_FORCE)
                .setFlagshipName(ship).setFlagshipVariant(variant).setCaptain(captain).setMinFP(fp).setQualityOverride(quality).create();
    }

    private CampaignFleetAPI abyss(String faction,String name,String first,String portrait,int support) {
        var captain=ZeaFleetManager.createAICaptain(faction);
        captain.setName(new FullName(first,this==HEART?"Heart":"",this==YUKIONNA?FullName.Gender.FEMALE:FullName.Gender.ANY));
        String sprite=Global.getSettings().getSpriteName("characters",portrait);
        captain.setPortraitSprite(sprite);
        var fleet=taskForce(faction,name,preset.label(),captain,this==HEART?440:0,2f);
        fleet.setContainingLocation(new StarSystem("The Trials"));
        if (this==NIAN || this==YUKIONNA) fleet.getMemoryWithoutUpdate().set(BOSS,true);
        ZeaUtils.ZeaBossGenFleetWeaver(fleet,support);
        if (this==YUKIONNA) {
            for (String id:ZeaStaticStrings.duskBossSupportingFleet) fleet.getFleetData().addFleetMember(id);
            fleet.addTag("sic_fleet_encounter2");
        }
        fleet.getFleetData().sort();
        ZeaFleetManager.setAICaptains(fleet);
        fleet.getFlagship().getCaptain().setPortraitSprite(sprite);
        return fleet;
    }

    private CampaignFleetAPI ninaya() {
        var skills=new HashMap<String,Integer>();
        for (String id:List.of(HELMSMANSHIP,COMBAT_ENDURANCE,IMPACT_MITIGATION,DAMAGE_CONTROL,FIELD_MODULATION,
                TARGET_ANALYSIS,SYSTEMS_EXPERTISE,ENERGY_WEAPON_MASTERY)) skills.put(id,2);
        var captain=MagicCampaign.createCaptainBuilder(Factions.TRITACHYON).setIsAI(true).setAICoreType(Commodities.ALPHA_CORE)
                .setPortraitId("zea_boss_alphaplus").setLevel(8).setFirstName("Alpha").setLastName("(+)")
                .setGender(FullName.Gender.ANY).setPersonality(Personalities.RECKLESS).setSkillLevels(skills).create();
        captain.getStats().setSkillLevel(WOLFPACK_TACTICS,1);
        var fleet=taskForce(Factions.TRITACHYON,"Unidentified Vessel",preset.label(),captain,0,5f);
        fleet.getMemoryWithoutUpdate().set("$zea_ninaya",true); // KoL picks the smaller battlefield by this key.
        fleet.getMemoryWithoutUpdate().set(BOSS,true);
        return fleet;
    }

    // Even an unattached StarSystem reports spawns to campaign listeners. Nineveh gets added twice.
    private static final class BlackSite extends StarSystem {
        CampaignFleetAPI defenders;
        BlackSite() { super("The Trials"); }
        @Override public void addEntity(SectorEntityToken entity) {
            if (!(entity instanceof CampaignFleetAPI fleet) || (defenders!=null && defenders!=fleet))
                throw new IllegalStateException("Unexpected Black Site spawn");
            defenders=fleet;
            fleet.setContainingLocation(this);
        }
    }

    // KnightsExpeditionsManager.spawnFleet also sends the ships to the market and starts their patrol.
    private static CampaignFleetAPI expedition(Expedition e,Random random) {
        var market=KnightsExpeditionsManager.getSourceMarket();
        float quality=Misc.getShipQuality(market,KNIGHTS)+.2f;
        int combat=5*Math.round(e.min+random.nextFloat()*(e.max-e.min));
        int tanker=Math.round(random.nextFloat())*e.tanker;
        int freighter=e.freighter==0?0:Math.round(random.nextFloat())*e.freighter;
        var params=new FleetParamsV3(market,null,KNIGHTS,quality,e.type,combat,freighter,tanker,0,0,0,0);
        params.timestamp=Global.getSector().getClock().getTimestamp();
        params.random=random;
        return FleetFactoryV3.createFleet(params);
    }

    boolean allowsObjectives() { return this!=NINAYA && this!=NINMAH && this!=NINEVEH; }

    void configure(BattleCreationContext c) {
        if (expedition!=null || pather()) return;
        c.aiRetreatAllowed=false;
        if (patrol!=null) return;
        c.enemyDeployAll=true;
        c.fightToTheLast=this!=YUKIONNA && this!=NINMAH;
        if (!allowsObjectives()) c.objectivesAllowed=false;
    }
}
