package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.campaign.StarSystem;
import data.scripts.SWPModPlugin;
import data.scripts.campaign.intel.SWP_IBBIntel;
import data.scripts.campaign.intel.SWP_IBBIntel.FamousBountyStage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.*;

final class Ibb {
    private static boolean incompatible;

    // The LunaLib setting can change between visits. SWP's faction list lasts until restart.
    static boolean load() {
        if (incompatible || !Global.getSettings().getModManager().isModEnabled("swp")) return false;
        try {
            return SWPModPlugin.isIBBEnabled() && !Board.stages.isEmpty();
        } catch (RuntimeException | LinkageError | AssertionError e) {
            incompatible=true;
            Global.getLogger(Ibb.class).warn("Unable to load the International Bounty Board",e);
            return false;
        }
    }

    static boolean available(String id) { return Board.stages.containsKey(id); }

    static CampaignFleetAPI snapshot(String id) {
        if (!load() || !available(id)) throw new IllegalStateException(id+" is unavailable.");
        try {
            return Board.build(id);
        } catch (Throwable e) {
            if (e instanceof Error fatal && !(e instanceof LinkageError || e instanceof AssertionError)) throw fatal;
            Board.stages.remove(id);
            String message=Opponents.label(id)+" is unavailable until restart. Check starsector.log for "+id+".";
            Global.getLogger(Ibb.class).warn(message,e);
            throw new IllegalStateException(message,e);
        }
    }

    private static final class Board {
        static final Map<String,FamousBountyStage> stages=new HashMap<>();
        static final MethodHandle stage,person,hideout,spawn;
        static {
            try {
                var type=SWP_IBBIntel.class;
                var lookup=MethodHandles.privateLookupIn(type,MethodHandles.lookup());
                stage=lookup.findSetter(type,"thisStage",FamousBountyStage.class);
                person=lookup.findSetter(type,"person",PersonAPI.class);
                hideout=lookup.findSetter(type,"hideoutLocation",SectorEntityToken.class);
                spawn=lookup.findVirtual(type,"spawnFleet",MethodType.methodType(void.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
            for (var entry:FamousBountyStage.values()) {
                if (!entry.mod.isLoaded()) continue;
                String id="ibb/"+entry.name().replaceFirst("^STAGE_","").toLowerCase(Locale.ROOT);
                String name=(entry.firstName+" "+entry.lastName).strip();
                String label=entry.flagshipName+" / "+name;
                String description="Level "+entry.level+" commander. The enemy uses Deploy All. Your IBB progress stays the same.";
                stages.put(id,entry);
                Opponents.add(new Opponents.Preset(id,Opponents.Category.IBB,label,description,1,0,null,null));
            }
        }

        static CampaignFleetAPI build(String id) throws Throwable {
            // Go straight to spawnFleet(). init() picks the job and start() accepts it.
            var system=new StarSystem("The Trials") {
                CampaignFleetAPI target;

                // Even a temporary system announces fleet spawns to campaign listeners.
                @Override public void addEntity(SectorEntityToken entity) {
                    if (target!=null || !(entity instanceof CampaignFleetAPI fleet))
                        throw new IllegalStateException("Expected one IBB fleet");
                    target=fleet;
                    fleet.setContainingLocation(this);
                }
            };
            var intel=new SWP_IBBIntel();
            stage.invokeExact(intel,stages.get(id));
            var captain=intel.initPerson(Global.getSector().getFaction("famous_bounty"));
            person.invokeExact(intel,captain);
            hideout.invokeExact(intel,system.createToken(0,0));
            spawn.invokeExact(intel);

            var source=system.target;
            if (source==null || source.getFlagship()==null || source.getFlagship().getCaptain()!=captain)
                throw new IllegalStateException("Missing IBB flagship or captain");
            source.removeEventListener(intel);
            // Let SWP finish the refits without notifying campaign listeners.
            if (!source.isInflated() && source.getInflater()!=null) {
                source.getInflater().inflate(source);
                source.setInflated(true);
            }
            return Fleets.copy(source,1);
        }
    }
}
