package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.loading.*;
import org.json.*;
import java.util.*;

final class FleetReader {
    private final SettingsAPI settings=Global.getSettings();
    private final JSONObject files;
    private final Set<String> used=new HashSet<>();

    FleetReader(JSONObject files) {
        this.files=files;
    }

    private static <T> T require(T spec,String kind,String id) {
        if (spec==null) throw new IllegalArgumentException("Missing "+kind+" "+id+". Check your enabled mods.");
        return spec;
    }

    CampaignFleetAPI fleet(String title,int expected) throws Exception {
        var roster=files.getJSONObject("Source/officers.json");
        var profiles=roster.getJSONObject("officers");
        var rows=roster.getJSONArray("ships");
        var flagship=roster.optJSONObject("flagship");
        if (flagship!=null) rows.put(flagship);
        if (rows.length()!=expected) throw new IllegalArgumentException("Incomplete ship roster.");
        var ordered=new TreeMap<Integer,JSONObject>();
        for (int i=0;i<rows.length();i++) {
            var row=rows.getJSONObject(i);
            if (ordered.put(row.getInt("index"),row)!=null) throw new IllegalArgumentException("Duplicate ship index.");
        }

        String faction=roster.getString("faction");
        require(Global.getSector().getFaction(faction),"faction",faction);
        var fleet=Global.getFactory().createEmptyFleet(faction,title,true);
        fleet.setName(title);
        var anchor=Global.getSector().getPlayerFleet();
        fleet.setContainingLocation(anchor.getContainingLocation());
        fleet.setLocation(anchor.getLocation().x,anchor.getLocation().y);
        if (roster.optBoolean("adversary")) fleet.addTag(Adversary.APPLIED);
        var commander=person(profiles.getJSONObject("admiral"));
        fleet.setCommander(commander);
        var data=fleet.getFleetData();
        var readiness=new LinkedHashMap<FleetMemberAPI,Float>();
        data.setForceNoSync(true);
        try {
            for (var row:ordered.values()) {
                var fit=variant(row.getString("variant"),0);
                var ship=Global.getFactory().createFleetMember(FleetMemberType.SHIP,fit);
                ship.setOwner(1);
                ship.setShipName(row.optString("source_ship_name",row.optString("ship_name",ship.getShipName())));
                if (row.has("override")) ship.setPersonalityOverride(personality(row.getString("override")));
                if (row.has("sprite")) ship.setSpriteOverride(row.getString("sprite"));
                data.addFleetMember(ship);
                if (!row.isNull("officer")) {
                    String key=row.getString("officer");
                    var captain=key.equals("admiral")?commander:person(profiles.getJSONObject(key));
                    if (captain!=commander && captain.getAICoreId()==null) data.addOfficer(captain);
                    ship.setCaptain(captain);
                }
                ship.setFlagship(row.getBoolean("lead"),false);
                ship.getStatus().setHullFraction((float)row.getDouble("hull"));
                readiness.put(ship,(float)row.getDouble("cr"));
            }
            fleet.getCargo().addCrew(roster.getInt("crew"));
        } finally {
            data.setForceNoSync(false);
        }
        fleet.setInflated(true);
        fleet.forceSync();
        fleet.updateCounts();
        readiness.forEach((ship,cr)->ship.getRepairTracker().setCR(cr));
        return fleet;
    }

    private String personality(String id) {
        require(settings.getPersonaltySpec(id),"personality",id);
        return id;
    }

    private PersonAPI person(JSONObject profile) throws JSONException {
        var p=Global.getFactory().createPerson();
        p.setName(new FullName(profile.optString("first_name"),profile.optString("last_name"),
                FullName.Gender.valueOf(profile.optString("gender","ANY"))));
        if (profile.has("faction")) {
            String id=profile.getString("faction");
            require(Global.getSector().getFaction(id),"faction",id);
            p.setFaction(id);
        }
        if (profile.has("ai_core")) {
            String id=profile.getString("ai_core");
            require(settings.getCommoditySpec(id),"AI core",id);
            p.setAICoreId(id);
        }
        if (profile.has("personality")) p.setPersonality(personality(profile.getString("personality")));
        if (profile.has("portrait")) p.setPortraitSprite(profile.getString("portrait"));
        if (profile.has("rank")) p.setRankId(profile.getString("rank"));
        if (profile.has("post")) p.setPostId(profile.getString("post"));
        if (profile.has("voice")) p.setVoice(profile.getString("voice"));
        strings(profile,"tags").forEach(p::addTag);
        for (String flag:List.of("$virtuous",Adversary.EXCEPTIONAL))
            if (profile.optBoolean(flag)) p.getMemoryWithoutUpdate().set(flag,true);
        var stats=p.getStats();
        stats.resetSkills();
        stats.setLevel(profile.getInt("level"));
        var skills=profile.getJSONObject("skills");
        for (var it=skills.keys();it.hasNext();) {
            String skill=(String)it.next();
            require(settings.getSkillSpec(skill),"skill",skill);
            stats.setSkillLevel(skill,(float)skills.getDouble(skill));
        }
        return p;
    }

    private static List<String> strings(JSONObject row,String name) throws JSONException {
        var values=row.optJSONArray(name);
        if (values==null) return List.of();
        var list=new ArrayList<String>(values.length());
        for (int i=0;i<values.length();i++) list.add(values.getString(i));
        return list;
    }

    // Every saved ship and module has its own variant. Never edit a registered game variant.
    private ShipVariantAPI variant(String id,int depth) throws JSONException {
        if (depth>32 || !used.add(id)) throw new IllegalArgumentException("Repeated or recursive variant "+id);
        var row=files.getJSONObject("Source/"+id+".variant");
        String hull=row.getString("hullId");
        var v=settings.createEmptyVariant(id,require(settings.getHullSpec(hull),"hull",hull));
        v.setSource(VariantSource.REFIT);
        v.setVariantDisplayName(row.getString("displayName"));
        v.setGoalVariant(row.getBoolean("goalVariant"));
        v.setNumFluxVents(row.getInt("fluxVents"));
        v.setNumFluxCapacitors(row.getInt("fluxCapacitors"));
        for (String kind:List.of("hullMods","permaMods","sMods","sModdedBuiltIns","suppressedMods")) {
            for (String mod:strings(row,kind)) {
                require(settings.getHullModSpec(mod),"hullmod",mod);
                switch (kind) {
                    case "hullMods" -> v.addMod(mod);
                    case "permaMods" -> v.addPermaMod(mod);
                    case "sMods" -> v.addPermaMod(mod,true);
                    case "sModdedBuiltIns" -> v.getSModdedBuiltIns().add(mod);
                    case "suppressedMods" -> v.addSuppressedMod(mod);
                }
            }
        }
        strings(row,"tags").forEach(v::addTag);
        var wings=row.getJSONArray("wings");
        int builtIn=v.getHullSpec().getBuiltInWings().size();
        for (int i=0;i<wings.length();i++) {
            String wing=wings.getString(i);
            if (!wing.isEmpty()) require(settings.getFighterWingSpec(wing),"wing",wing);
            v.setWingId(builtIn+i,wing);
        }
        var groups=row.getJSONArray("weaponGroups");
        for (int i=0;i<groups.length();i++) {
            var entry=groups.getJSONObject(i);
            var group=new WeaponGroupSpec(WeaponGroupType.valueOf(entry.getString("mode")));
            group.setAutofireOnByDefault(entry.getBoolean("autofire"));
            var weapons=entry.getJSONObject("weapons");
            var slots=entry.getJSONArray("slots");
            for (int j=0;j<slots.length();j++) {
                String slot=slots.getString(j);
                String weapon=weapons.getString(slot);
                require(v.getSlot(slot),"slot",hull+"/"+slot);
                require(settings.getWeaponSpec(weapon),"weapon",weapon);
                v.addWeapon(slot,weapon);
                group.addSlot(slot);
            }
            v.addWeaponGroup(group);
        }
        v.setMayAutoAssignWeapons(false);
        var modules=row.optJSONArray("modules");
        if (modules!=null) for (int i=0;i<modules.length();i++) {
            var module=modules.getJSONObject(i);
            String slot=(String)module.keys().next();
            require(v.getSlot(slot),"module slot",hull+"/"+slot);
            v.setModuleVariant(slot,variant(module.getString(slot),depth+1));
        }
        return v;
    }
}
