package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.VariantSource;
import java.util.*;

final class PlayerFleetSwap {
    private static final String KEY="aero_black_box_original_v1";

    private PlayerFleetSwap() {}

    private static final String SHUTTLE="black_box_command_shuttle";
    private static final String OFFICER_LIMIT="$FT_NO-OVER-OFFICER-LIMIT-MOTHBALL";

    static boolean shuttle(FleetMemberAPI m) {
        return m.getVariant()!=null && (m.getVariant().hasTag(SHUTTLE) || m.getVariant().hasHullMod("FT_commandershuttle"));
    }

    static boolean wasLead(FleetMemberAPI m) {
        var saved=backup();
        return saved!=null && m.getId()!=null && m.getId().equals(saved.get("lead"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String,Object> backup() {
        return (Map<String,Object>)Global.getSector().getPersistentData().get(KEY);
    }

    static String current() {
        var saved=backup();
        return saved==null?null:(String)saved.get("label");
    }

    static String currentId() {
        var saved=backup();
        return saved==null?null:(String)saved.get("id");
    }

    record Original(String flagship,int ships,int officers,int level) {}

    static Original original() {
        var saved=backup();
        if (saved==null) return null;
        var flagship=(FleetMemberAPI)saved.get("flagship");
        String name=flagship==null?"None":flagship.getShipName();
        if (name==null || name.isBlank()) name="Unnamed";
        int ships=0;
        for (var member:(List<?>)saved.get("ships"))
            if (member instanceof FleetMemberAPI ship && !ship.isFighterWing() && !shuttle(ship)) ships++;
        return new Original(name,ships,((List<?>)saved.get("officers")).size(),(int)saved.get("level"));
    }

    static boolean usedAdversarySetup() {
        var saved=backup();
        return saved!=null && Boolean.TRUE.equals(saved.get(Adversary.APPLIED));
    }

    static Map<String,Float> skills(MutableCharacterStatsAPI stats) {
        var values=new LinkedHashMap<String,Float>();
        for (var skill:stats.getSkillsCopy())
            if (skill.getLevel()>0) values.put(skill.getSkill().getId(),skill.getLevel());
        return values;
    }

    private record Build(int level,int points,long xp,Map<String,Float> skills) {
        static Build from(MutableCharacterStatsAPI stats) {
            return new Build(stats.getLevel(),stats.getPoints(),stats.getXP(),PlayerFleetSwap.skills(stats));
        }

        void apply(MutableCharacterStatsAPI stats) {
            boolean skipped=stats.isSkipRefresh();
            stats.setSkipRefresh(true);
            try {
                for (String id:PlayerFleetSwap.skills(stats).keySet())
                    if (!skills.containsKey(id)) stats.setSkillLevel(id,0);
                stats.setLevel(level);
                stats.setXP(xp);
                skills.forEach(stats::setSkillLevel);
                stats.setPoints(points);
            } finally {
                stats.setSkipRefresh(skipped);
                if (!skipped) stats.refreshCharacterStatsEffects();
            }
        }
    }

    private static final class Roster {
        final List<FleetMemberAPI> ships=new ArrayList<>();
        final List<PersonAPI> captains=new ArrayList<>(), officers=new ArrayList<>();
        final List<OfficerDataAPI> officerData=new ArrayList<>();
        final List<Boolean> active=new ArrayList<>();
        final List<Float> readiness=new ArrayList<>();
        final Map<PersonAPI,Build> expected=new IdentityHashMap<>();
        FleetMemberAPI flagship;
        String combatLead;
        Build build;

        void add(FleetMemberAPI ship,PersonAPI captain,float cr) {
            ships.add(ship);
            captains.add(captain);
            readiness.add(cr);
        }
        void officer(PersonAPI person,OfficerDataAPI data,boolean activated) {
            officers.add(person);
            officerData.add(data);
            active.add(activated);
        }

        // Keep the original ships and officers in the save. Roster itself belongs to the mod.
        Map<String,Object> store() {
            var out=new HashMap<String,Object>();
            out.put("flagship",flagship);
            out.put("ships",ships);
            out.put("captains",captains);
            out.put("officers",officers);
            out.put("records",officerData);
            out.put("active",active);
            out.put("cr",readiness);
            out.put("level",build.level);
            out.put("xp",build.xp);
            out.put("points",build.points);
            out.put("skills",build.skills);
            return out;
        }

        @SuppressWarnings("unchecked")
        static Roster read(Map<String,Object> stored) {
            var r=new Roster();
            r.flagship=(FleetMemberAPI)stored.get("flagship");
            r.ships.addAll((List<FleetMemberAPI>)stored.get("ships"));
            r.captains.addAll((List<PersonAPI>)stored.get("captains"));
            r.officers.addAll((List<PersonAPI>)stored.get("officers"));
            r.officerData.addAll((List<OfficerDataAPI>)stored.get("records"));
            r.active.addAll((List<Boolean>)stored.get("active"));
            r.readiness.addAll((List<Float>)stored.get("cr"));
            r.build=new Build((int)stored.get("level"),(int)stored.get("points"),(long)stored.get("xp"),
                    (Map<String,Float>)stored.get("skills"));
            return r;
        }

        static Roster capture(CampaignFleetAPI fleet,MutableCharacterStatsAPI stats) {
            var r=new Roster();
            r.build=Build.from(stats);
            r.flagship=fleet.getFlagship();
            for (var m:fleet.getFleetData().getMembersListCopy())
                r.add(m,m.getCaptain(),m.getRepairTracker().getBaseCR());
            for (var o:fleet.getFleetData().getOfficersCopy())
                r.officer(o.getPerson(),o,o.isActivated());
            return r;
        }
    }

    private static Roster prepare(List<CampaignFleetAPI> sources,PersonAPI player) {
        var r=new Roster();
        var primary=sources.get(0);
        var admiral=primary.getCommander();
        if (admiral==null || admiral.isDefault()) r.build=new Build(1,0,0,new LinkedHashMap<>());
        else {
            var stats=admiral.getStats();
            int level=Math.max(1,stats.getLevel());
            long xp=Global.getSettings().getLevelupPlugin().getXPForLevel(level);
            r.build=new Build(level,0,xp,skills(stats));
        }

        // Check who's actually on the bridge. Bounty scripts can change the crew after generation.
        var people=new IdentityHashMap<PersonAPI,PersonAPI>();
        for (var source:sources) {
            for (var m:source.getFleetData().getMembersListCopy()) {
                var ship=Fleets.copyShip(m,0,true);
                if (source==primary && m==primary.getFlagship()) r.flagship=ship;
                PersonAPI captain=null;
                var c=m.getCaptain();
                if (c!=null && !c.isDefault()) {
                    if (c==admiral && !c.isAICore() && c.getAICoreId()==null) {
                        captain=player;
                        if (m.getPersonalityOverride()==null) ship.setPersonalityOverride(c.getPersonalityAPI().getId());
                    } else {
                        captain=people.get(c);
                        if (captain==null) {
                            captain=Fleets.person(c);
                            people.put(c,captain);
                            r.expected.put(captain,Build.from(c.getStats()));
                            if (!c.isAICore() && c.getAICoreId()==null) {
                                var officer=source.getFleetData().getOfficerData(c);
                                r.officer(captain,null,officer==null || officer.isActivated());
                            }
                        }
                    }
                    if (captain!=player && (!skills(captain.getStats()).equals(skills(c.getStats()))
                            || captain.getStats().getLevel()!=c.getStats().getLevel()
                            || !Objects.equals(captain.getAICoreId(),c.getAICoreId())
                            || !captain.getPersonalityAPI().getId().equals(c.getPersonalityAPI().getId())))
                        throw new IllegalStateException("Could not copy the captain of "+m.getShipName());
                }
                r.add(ship,captain,Fleets.copiedCR(m));
            }
        }
        if (r.ships.isEmpty()) throw new IllegalArgumentException("Empty fleet.");
        if (!r.captains.contains(player)) {
            // Give the player a shuttle so the core or the boss keeps the flagship.
            r.combatLead=r.flagship==null?null:r.flagship.getId();
            var shuttle=Global.getSettings().createFleetMember(FleetMemberType.SHIP,"shuttlepod_Hull");
            var pod=shuttle.getVariant().clone();
            // A bare hull loses its tags when the campaign reloads.
            pod.setSource(VariantSource.REFIT);
            pod.addTag(SHUTTLE);
            pod.addTag(Tags.NO_SIM);
            pod.addTag(Tags.NO_SELL);
            shuttle.setVariant(pod,false,false);
            shuttle.setShipName("Command Shuttle");
            r.add(shuttle,player,shuttle.getRepairTracker().getMaxCR());
            r.flagship=shuttle;
        }
        return r;
    }

    static void replace(String id,String label,List<CampaignFleetAPI> sources) {
        if (sources.isEmpty()) throw new IllegalArgumentException("Empty selection.");
        var copy=prepare(sources,Global.getSector().getPlayerPerson());
        change(copy,id,label,sources.get(0).hasTag(Adversary.APPLIED));
    }

    static void restore() {
        var saved=backup();
        if (saved==null) throw new IllegalStateException("No original fleet stored.");
        change(Roster.read(saved),null,null,false);
    }

    private static void change(Roster next,String id,String label,boolean adversarySetup) {
        var sector=Global.getSector();
        var me=sector.getPlayerFleet();
        if (me.getBattle()!=null || BlackBox.batch!=null) throw new IllegalStateException("Finish combat before switching fleets.");
        var stats=sector.getPlayerStats();
        var before=Roster.capture(me,stats);
        var stored=backup();
        int crew=me.getCargo().getCrew();
        int base=Math.max(0,crew-(stored==null?0:(int)stored.get("extraCrew")));
        try {
            apply(next,me,stats);
            int wanted=id==null?base:Math.max(base,(int)Math.ceil(me.getFleetData().getMinCrew()));
            crew(me,wanted);
            verify(next,me,stats);
            if (id==null) {
                if (Boolean.TRUE.equals(stored.get("wasFalse"))) me.getMemoryWithoutUpdate().set(OFFICER_LIMIT,false);
                else if (Boolean.TRUE.equals(stored.get("addedProtection"))) me.getMemoryWithoutUpdate().unset(OFFICER_LIMIT);
                sector.getPersistentData().remove(KEY);
            } else {
                // Even after a dozen swaps, Restore should bring back the very first fleet.
                var original=stored==null?before.store():new HashMap<>(stored);
                original.put("lead",next.combatLead);
                // Fleet Toolkit would mothball the ships over the officer cap.
                if (Global.getSettings().getModManager().isModEnabled("SN_FleetToolkit")
                        && !me.getMemoryWithoutUpdate().getBoolean(OFFICER_LIMIT)) {
                    original.put("wasFalse",me.getMemoryWithoutUpdate().contains(OFFICER_LIMIT));
                    me.getMemoryWithoutUpdate().set(OFFICER_LIMIT,true);
                    original.put("addedProtection",true);
                }
                original.put("id",id);
                original.put("label",label);
                original.put(Adversary.APPLIED,adversarySetup);
                original.put("extraCrew",wanted-base);
                sector.getPersistentData().put(KEY,original);
            }
        } catch (RuntimeException | LinkageError failure) {
            try {
                apply(before,me,stats);
                crew(me,crew);
                verify(before,me,stats);
            } catch (RuntimeException | LinkageError rollback) {
                failure.addSuppressed(rollback);
                throw new IllegalStateException("Could not restore the previous fleet. Reload your test save without saving.",failure);
            }
            throw failure;
        }
        SessionIntel.syncCustody(true);
    }

    private static void crew(CampaignFleetAPI fleet,int wanted) {
        var cargo=fleet.getCargo();
        int difference=wanted-cargo.getCrew();
        if (difference>0) cargo.addCrew(difference);
        if (difference<0) cargo.removeCrew(-difference);
        if (difference!=0) fleet.forceSync();
    }

    private static void apply(Roster r,CampaignFleetAPI fleet,MutableCharacterStatsAPI stats) {
        var data=fleet.getFleetData();
        boolean was=data.isForceNoSync();
        data.setForceNoSync(true);
        try {
            for (var m:data.getMembersListCopy()) data.removeFleetMember(m);
            for (var o:data.getOfficersCopy()) data.removeOfficer(o.getPerson());
            r.build.apply(stats);
            for (int i=0;i<r.officers.size();i++) {
                var person=r.officers.get(i);
                var entry=r.officerData.get(i);
                if (entry==null) data.addOfficer(person);
                else data.addOfficer(entry);
                data.getOfficerData(person).setActivated(r.active.get(i));
            }
            for (int i=0;i<r.ships.size();i++) {
                var m=r.ships.get(i);
                data.addFleetMember(m);
                m.setFlagship(m==r.flagship,false);
                m.setCaptain(r.captains.get(i));
                m.setStatUpdateNeeded(true);
            }
            data.setSyncNeeded();
        } finally { data.setForceNoSync(was); }
        fleet.forceSync();
        fleet.updateCounts();
        for (int i=0;i<r.ships.size();i++) r.ships.get(i).getRepairTracker().setCR(r.readiness.get(i));
        fleet.updateFleetView();
    }

    private static void verify(Roster r,CampaignFleetAPI fleet,MutableCharacterStatsAPI stats) {
        var installed=fleet.getFleetData().getMembersListCopy();
        if (installed.size()!=r.ships.size() || !installed.containsAll(r.ships))
            throw new IllegalStateException("Incomplete fleet after campaign sync.");
        if (stats.getLevel()!=r.build.level || !skills(stats).equals(r.build.skills))
            throw new IllegalStateException("The campaign changed the admiral's skills.");
        for (var entry:r.expected.entrySet()) {
            var actual=entry.getKey().getStats();
            if (actual.getLevel()!=entry.getValue().level || !skills(actual).equals(entry.getValue().skills))
                throw new IllegalStateException("The campaign changed the skills of "+entry.getKey().getNameString());
        }
        for (int i=0;i<r.ships.size();i++) {
            var expected=r.captains.get(i);
            var actual=r.ships.get(i).getCaptain();
            if (expected==null || expected.isDefault() ? actual!=null && !actual.isDefault() : actual!=expected)
                throw new IllegalStateException("The campaign changed the captain of "+r.ships.get(i).getShipName());
        }
    }
}
