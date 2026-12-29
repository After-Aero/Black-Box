package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference;
import com.fs.starfarer.api.impl.campaign.ids.*;
import org.magiclib.bounty.MagicBountySpec;
import org.magiclib.campaign.MagicFleetBuilder;
import org.magiclib.util.MagicCampaign;
import java.util.*;
import static com.fs.starfarer.api.impl.campaign.events.OfficerManagerEvent.SkillPickPreference.*;

// SKR_seekerGen also plants wrecks, moves patrols and marks the bosses alive in sector memory.
enum Seeker {
    DEMETER("SKR_demeter","Demeter","CIV_demeter_standard"),
    NOVA("SKR_nova","Nova","SKR_nova_falseOmega"),
    SAFEGUARD("SKR_safeguard","Safeguard","SKR_keep_safeguard"),
    RAMPAGE("SKR_rampage","Rampage","SKR_rampage_01"),
    WHITE_DWARF("SKR_whitedwarf","White Dwarf","SKR_whiteDwarf_1"),
    CATACLYSM("SKR_cataclysm","Cataclysm","SKR_cataclysm_1");

    final String id,name,variant;
    private static final Map<String,Seeker> targets=new HashMap<>();
    static {
        for (var boss:values()) targets.put(boss.id,boss);
    }

    Seeker(String id,String name,String variant) {
        this.id=id;
        this.name=name;
        this.variant=variant;
    }

    String memKey() {
        return "$"+id+(this==NOVA || this==DEMETER?"":"_boss");
    }

    static boolean enabled() {
        return Global.getSettings().getModManager().isModEnabled("SEEKER");
    }

    static Seeker target(String id,MagicBountySpec spec) {
        var boss=targets.get(id);
        if (boss==null || !enabled()) return null;
        if (spec==null) return boss;
        if (!boss.memKey().equals(spec.existing_target_memkey)) return null;
        return spec.job_pick_script==null || spec.job_pick_script.isBlank()?boss:null;
    }

    private static String text(String key) {
        return Global.getSettings().getString("seeker",key);
    }

    private MagicFleetBuilder plague(String letter,int level,int elite,SkillPickPreference skills) {
        String name=text("plague_"+letter+"_boss");
        var captain=MagicCampaign.createCaptainBuilder("plague")
                .setIsAI(true).setAICoreType(this==SAFEGUARD?Commodities.GAMMA_CORE:Commodities.ALPHA_CORE)
                .setFirstName(name).setLastName(name).setPortraitId("SKR_plague"+letter).setGender(FullName.Gender.ANY)
                .setRankId(Ranks.SPACE_COMMANDER).setPostId(Ranks.POST_FLEET_COMMANDER)
                .setPersonality(this==SAFEGUARD?Personalities.RECKLESS:Personalities.AGGRESSIVE)
                .setLevel(level).setEliteSkillsOverride(elite).setSkillPreference(skills).create();
        return MagicCampaign.createFleetBuilder().setFleetFaction("plague")
                .setFleetName(text("plague_"+letter+"_fleet")).setFlagshipName(name).setCaptain(captain);
    }

    static Map<String,Integer> retinue() {
        var ships=new HashMap<String,Integer>();
        for (String hull:List.of("believer","follower","devotee","doctrinaire","fanatic","cultist"))
            for (String fit:List.of("assault","standard","support")) ships.put("SKR_"+hull+"_"+fit,1);
        ships.put("SKR_guru_assault",1);
        ships.put("SKR_zealot_assault",1);
        return ships;
    }

    CampaignFleetAPI create() {
        var builder=switch (this) {
            case DEMETER -> MagicCampaign.createFleetBuilder()
                    .setFleetName(text("demeterFleet")).setFlagshipName(text("demeterShip"))
                    .setFleetFaction(Factions.INDEPENDENT).setFleetType(FleetTypes.FOOD_RELIEF_FLEET)
                    .setFlagshipAlwaysRecoverable(true).setMinFP(100).setReinforcementFaction(Factions.TRITACHYON)
                    .setQualityOverride(2f).setCaptain(MagicCampaign.createCaptainBuilder(Factions.TRITACHYON)
                            .setFirstName(text("demeterCaptainFN")).setLastName(text("demeterCaptainLN"))
                            .setPortraitId("SKR_demeter").setGender(FullName.Gender.MALE)
                            .setRankId(Ranks.SPACE_CHIEF).setPostId(Ranks.POST_ENTREPRENEUR)
                            .setPersonality(Personalities.CAUTIOUS).setLevel(4).setEliteSkillsOverride(-1)
                            .setSkillPreference(YES_ENERGY_NO_BALLISTIC_NO_MISSILE_YES_DEFENSE).create());
            case NOVA -> MagicCampaign.createFleetBuilder()
                    .setFleetName(text("nova_fleet")).setFlagshipName(text("nova_boss"))
                    .setFleetFaction(Factions.REMNANTS).setFleetType(FleetTypes.PERSON_BOUNTY_FLEET)
                    .setFlagshipAutofit(true).setSupportAutofit(true).setMinFP(200).setQualityOverride(2f);
            case SAFEGUARD -> plague("A",4,2,NO_ENERGY_YES_BALLISTIC_YES_MISSILE_NO_DEFENSE)
                    .setSupportAutofit(true).setMinFP(200).setReinforcementFaction(Factions.DERELICT).setQualityOverride(.5f);
            case RAMPAGE -> plague("B",10,10,NO_ENERGY_YES_BALLISTIC_NO_MISSILE_YES_DEFENSE);
            case WHITE_DWARF -> plague("C",12,6,YES_ENERGY_NO_BALLISTIC_YES_MISSILE_YES_DEFENSE)
                    .setSupportAutofit(true).setMinFP(200).setReinforcementFaction(Factions.REMNANTS).setQualityOverride(1f);
            case CATACLYSM -> plague("D",14,14,YES_ENERGY_YES_BALLISTIC_YES_MISSILE_YES_DEFENSE)
                    .setSupportFleet(retinue()).setQualityOverride(2f);
        };
        // MagicLib only puts the fleet on the map if we give it a spawn location or assignment target.
        var fleet=builder.setFlagshipVariant(variant).create();
        if (fleet==null || fleet.getFlagship()==null || !variant.equals(fleet.getFlagship().getVariant().getHullVariantId()))
            throw new IllegalStateException("Seeker could not build the flagship "+variant);
        if (this==CATACLYSM && fleet.getFleetData().getMembersListCopy().size()!=21)
            throw new IllegalStateException("Cataclysm needs all 20 escorts. Check the installed Seeker variants.");
        fleet.getMemoryWithoutUpdate().set(memKey(),this!=DEMETER && this!=NOVA);
        if (this!=DEMETER) {
            var fit=fleet.getFlagship().getVariant();
            fit.addTag(Tags.SHIP_LIMITED_TOOLTIP);
            fit.addTag(Tags.SHIP_UNIQUE_SIGNATURE);
            fit.addTag(Tags.VARIANT_UNBOARDABLE);
            fleet.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
        }
        return fleet;
    }
}
