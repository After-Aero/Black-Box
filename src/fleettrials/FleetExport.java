package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.WithSourceMod;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class FleetExport {
    record Ship(int index, FleetMemberAPI member, PersonAPI captain) {
        String name() {
            String name=member.getShipName();
            return name==null || name.isBlank() ? member.getVariant().getHullSpec().getHullId() : name;
        }
    }

    private final CampaignFleetAPI fleet;
    private final PersonAPI player;
    final List<Ship> ships=new ArrayList<>(), vacant=new ArrayList<>();
    Ship flagship;
    int mothballed;
    private boolean aboard;

    FleetExport(CampaignFleetAPI fleet, PersonAPI player) {
        this.fleet=fleet;
        this.player=player;
        int index=0;
        for (FleetMemberAPI m:fleet.getFleetData().getMembersListCopy()) {
            index++;
            if (m.isFighterWing() || PlayerFleetSwap.shuttle(m)) continue;
            PersonAPI p=m.getCaptain();
            boolean admiral=p!=null && (p==player || p.isPlayer()
                    || player.getId()!=null && !player.getId().isBlank() && player.getId().equals(p.getId()));
            aboard|=admiral;
            if (m.isMothballed()) { mothballed++; continue; }
            var ship=new Ship(index,m,admiral?player:p==null || p.isDefault()?null:p);
            ships.add(ship);
            if (admiral) {
                if (flagship!=null) throw new IllegalStateException("Player assigned to multiple ships.");
                flagship=ship;
            } else if (ship.captain()==null) vacant.add(ship);
        }
    }

    static String slug(String s,String fallback) {
        String id=s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","_").replaceAll("^_|_$","");
        return id.isEmpty()?fallback:id;
    }

    record Bundle(String key, String json, int files, int officers, int fits, boolean boss) {
        String save() throws IOException {
            if (json.getBytes(StandardCharsets.UTF_8).length>990000)
                throw new IOException("Export exceeds Starsector's 1 MB limit. Export smaller groups of ships.");
            var settings=Global.getSettings();
            String base="FleetTrials/Exports/"+System.currentTimeMillis()+"_"+key;
            String name=base;
            int duplicate=1;
            while (settings.fileExistsInCommon(name)) name=base+"_"+(++duplicate);
            settings.writeTextFileToCommon(name,json);
            return "saves/common/"+name+".data";
        }
    }

    Bundle build(String title,boolean withCrew,Ship lead) throws Exception {
        if (ships.isEmpty()) throw new IllegalArgumentException("No active ships to export.");
        if (withCrew && (flagship!=null ? lead!=flagship : lead!=null && !vacant.contains(lead)))
            throw new IllegalArgumentException("Choose a ship with a vacant seat.");
        title=title.strip();
        if (title.isEmpty() || title.length()>60) throw new IllegalArgumentException("Enter a fleet name of 1 to 60 characters.");
        return new Writer(title,withCrew,withCrew?lead:null).build();
    }

    private static void put(Map<String,Object> map,String key,String value) {
        if (value!=null && !value.isBlank()) map.put(key,value);
    }

    private static String unique(String base, Set<String> used) {
        String id=base;
        for(int i=2;!used.add(id);i++) id=base+"_"+i;
        return id;
    }

    private final class Writer {
        final String title,key;
        final boolean crew;
        final Ship lead;
        final Map<String,Object> files=new LinkedHashMap<>();
        final Map<String,Object> officers=new LinkedHashMap<>();
        final List<String> notes=new ArrayList<>();
        final Map<String,Set<String>> dependencies=new TreeMap<>();
        final Set<String> sourceIds=new HashSet<>(), fitIds=new HashSet<>(), names=new HashSet<>();
        final Map<Map<String,Object>,String> shared=new HashMap<>();
        final List<Map<String,Object>> roster=new ArrayList<>(), escorts=new ArrayList<>();
        final Map<Integer,String> shipNames=new HashMap<>();
        final Map<String,List<Object>> seats=new LinkedHashMap<>();
        Map<String,Object> originalFlagship, bossFlagship;

        Writer(String title,boolean crew,Ship lead) {
            this.title=title;
            key="da_"+slug(title,"fleet");
            this.crew=crew;
            this.lead=lead;
        }

        Bundle build() throws Exception {
            if (crew) {
                officers.put("admiral",profile(player));
                // Resolve duplicate names in fleet order even when the flagship is listed last.
                for (Ship ship:ships) {
                    String original=ship.member().getShipName();
                    if (original==null || original.isBlank()) continue;
                    String name=original;
                    for (int i=2;!names.add(name);i++) name=original+" ("+i+")";
                    if (!name.equals(original)) notes.add("Duplicate ship name "+original+" exported as "+name+".");
                    shipNames.put(ship.index(),name);
                }
            }
            if (lead!=null) {
                var ordered=new ArrayList<>(ships);
                ordered.remove(lead);
                ordered.add(0,lead);
                // Assign fit IDs in flagship order. Keep the original fleet order in Source.
                for (Ship ship:ordered) export(ship);
                roster.sort(Comparator.comparingInt(r->(int)r.get("index")));
            } else for (Ship ship:ships) export(ship);
            if (crew) {
                var source=new LinkedHashMap<String,Object>();
                source.put("fleet_name",Objects.toString(fleet.getName(),"Player Fleet"));
                source.put("faction",fleet.getFaction().getId());
                source.put("commander","admiral");
                source.put("command_shuttle",!aboard);
                source.put("officers",officers);
                source.put("flagship",originalFlagship==null?JSONObject.NULL:originalFlagship);
                source.put("ships",roster);
                source.put("notes",notes);
                files.put("Source/officers.json",source);
                if (lead!=null) handoff();
            }
            var bundle=new JSONObject();
            bundle.put("format","fleet-trials-1");
            bundle.put("name",title);
            bundle.put("id",key);
            bundle.put("ships",ships.size());
            bundle.put("files",files);
            return new Bundle(key,bundle.toString(0),files.size(),officers.size(),shared.size(),lead!=null);
        }

        void export(Ship ship) {
            var member=ship.member();
            String index=String.format(Locale.ROOT,"%02d",ship.index());
            String hull=slug(member.getVariant().getHullSpec().getHullId(),"ship");
            String id=unique("exported_"+index+"_"+hull,sourceIds);
            String fit=variant(member.getVariant(),id,0);
            if (!crew) return;

            var row=new LinkedHashMap<String,Object>();
            row.put("index",ship.index());
            row.put("variant",id);
            put(row,"member_id",member.getId());
            var staged=new LinkedHashMap<String,Object>();
            staged.put("variant",fit);
            String name=shipNames.get(ship.index());
            if (name!=null) {
                if (!name.equals(member.getShipName())) row.put("source_ship_name",member.getShipName());
                row.put("ship_name",name);
                staged.put("ship_name",name);
            }
            Object captain=JSONObject.NULL;
            if (ship==flagship) captain="admiral";
            else if (ship.captain()!=null) {
                String captainKey="captain_"+index;
                officers.put(captainKey,profile(ship.captain()));
                captain=captainKey;
            }
            row.put("officer",captain);
            if (ship==flagship) originalFlagship=row;
            else roster.add(row);
            if (ship==lead) bossFlagship=staged;
            else if (lead!=null) {
                staged.put("officer",captain);
                escorts.add(staged);
                Object seat=staged.containsKey("ship_name")?Map.of("officer",captain,"ship_name",staged.get("ship_name")):captain;
                seats.computeIfAbsent(fit,k->new ArrayList<>()).add(seat);
            }
        }

        Map<String,Object> profile(PersonAPI p) {
            var fields=new LinkedHashMap<String,Object>();
            var name=p.getName();
            if (name!=null) {
                put(fields,"first_name",name.getFirst());
                if (fields.containsKey("first_name")) {
                    put(fields,"last_name",name.getLast());
                    if (name.getGender()!=null) fields.put("gender",name.getGender().name());
                }
            }
            put(fields,"portrait",p.getPortraitSprite());
            if (p.getPersonalityAPI()!=null) put(fields,"personality",p.getPersonalityAPI().getId());
            put(fields,"rank",p.getRankId());
            put(fields,"post",p.getPostId());
            put(fields,"ai_core",p.getAICoreId());
            fields.put("level",p.getStats().getLevel());
            var skills=new TreeMap<String,Number>();
            for (var skill:p.getStats().getSkillsCopy()) {
                float level=skill.getLevel();
                if (level<=0) continue;
                String id=skill.getSkill().getId();
                if (level==(int)level) skills.put(id,(int)level);
                else skills.put(id,level);
                if (level!=(int)level || level>2) notes.add("Check skill "+id+" at level "+level+" before using the Diable builder.");
                recordMod("skill",id,skill.getSkill());
            }
            fields.put("skills",skills);
            return fields;
        }

        void recordMod(String kind,String id,WithSourceMod spec) {
            if (lead==null || spec==null || spec.getSourceMod()==null) return;
            String mod=spec.getSourceMod().getId();
            if (mod!=null && !Set.of("diableavionics","MagicLib","starsector").contains(mod))
                dependencies.computeIfAbsent(mod,k->new TreeSet<>()).add(kind+" "+id);
        }


        String variant(ShipVariantAPI v,String id,int depth) {
            if (depth>32) throw new IllegalArgumentException("Recursive module on "+id);
            var spec=v.getHullSpec();
            var data=new LinkedHashMap<String,Object>();
            data.put("displayName",Objects.toString(v.getDisplayName(),"Custom"));
            data.put("hullId",spec.getHullId());
            data.put("fluxCapacitors",v.getNumFluxCapacitors());
            data.put("fluxVents",v.getNumFluxVents());
            data.put("goalVariant",v.isGoalVariant());
            data.put("hullMods",new TreeSet<>(v.getHullMods()));
            data.put("permaMods",new TreeSet<>(v.getPermaMods()));
            data.put("sMods",new TreeSet<>(v.getSMods()));
            data.put("sModdedBuiltIns",new TreeSet<>(v.getSModdedBuiltIns()));
            if (!v.getSuppressedMods().isEmpty()) data.put("suppressedMods",new TreeSet<>(v.getSuppressedMods()));
            if (!v.getTags().isEmpty()) data.put("tags",new TreeSet<>(v.getTags()));
            var wings=new ArrayList<String>();
            for (String wing:v.getWings()) wings.add(Objects.toString(wing,""));
            data.put("wings",wings);
            var guns=new TreeMap<String,String>();
            for (String slot:v.getFittedWeaponSlots()) {
                String gun=v.getWeaponId(slot);
                if (gun!=null && !gun.isBlank()) guns.put(slot,gun);
            }
            if (lead!=null) {
                var settings=Global.getSettings();
                recordMod("hull",spec.getHullId(),spec);
                for (String weapon:guns.values()) recordMod("weapon",weapon,settings.getWeaponSpec(weapon));
                for (String wing:wings) if (!wing.isBlank()) recordMod("wing",wing,settings.getFighterWingSpec(wing));
                var mods=new TreeSet<>(v.getHullMods());
                mods.addAll(v.getPermaMods());
                mods.addAll(v.getSuppressedMods());
                for (String mod:mods) recordMod("hullmod",mod,settings.getHullModSpec(mod));
            }
            var groups=new ArrayList<Map<String,Object>>();
            for (var group:v.getWeaponGroups()) {
                var assigned=new LinkedHashMap<String,String>();
                for (String slot:group.getSlots()) if (guns.containsKey(slot)) assigned.put(slot,guns.remove(slot));
                if (!assigned.isEmpty()) groups.add(Map.of("weapons",assigned,"mode",group.getType().name(),
                        "autofire",group.isAutofireOnByDefault()));
            }
            if (!guns.isEmpty()) groups.add(Map.of("weapons",guns,"mode","LINKED","autofire",false));
            data.put("weaponGroups",groups);
            var children=new ArrayList<Map<String,String>>();
            var stagedChildren=new ArrayList<Map<String,String>>();
            if (v.getStationModules()!=null && v.getModuleSlots()!=null) for (String slot:v.getModuleSlots()) {
                var child=v.getModuleVariant(slot);
                if (child==null) {
                    String ref=v.getStationModules().get(slot);
                    if (ref==null || ref.isBlank()) continue;
                    child=Global.getSettings().getVariant(ref);
                    if (child==null) throw new IllegalArgumentException("Missing module "+ref+" on "+id);
                }
                String childId=unique(id+"_"+slug(slot,"module"),sourceIds);
                String staged=variant(child,childId,depth+1);
                children.add(Map.of(slot,childId));
                if (lead!=null) stagedChildren.add(Map.of(slot,staged));
            }
            if (!children.isEmpty()) data.put("modules",children);
            data.put("variantId",id);
            files.put((crew?"Source/":"")+id+".variant",data);
            if (lead==null) return null;

            // Module IDs must be shared before comparing their parents.
            var fit=new LinkedHashMap<>(data);
            fit.remove("variantId");
            fit.put("goalVariant",false);
            if (!children.isEmpty()) fit.put("modules",stagedChildren);
            String found=shared.get(fit);
            if (found!=null) return found;
            String hull=slug(spec.getHullId(),"ship").replaceFirst("^diableavionics_","");
            String staged=unique(key+"_"+hull,fitIds);
            shared.put(fit,staged);
            var output=new LinkedHashMap<>(fit);
            output.put("variantId",staged);
            files.put("Handcrafted/data/variants/"+key+"/"+staged+".variant",output);
            return staged;
        }

        void handoff() {
            String path="data/config/fleets/"+key+".json";
            files.put("Handcrafted/"+path,Map.of("fleet_name",title,"faction","diableavionics_unknown",
                    "officers",officers,"commander","admiral","flagship",bossFlagship,"ships",escorts,"assignments",seats));
            String trigger="DAFleetPicked_"+key;
            var job=new LinkedHashMap<String,Object>();
            job.put("job_name",title.toUpperCase(Locale.ROOT));
            job.put("job_pick_script",trigger);
            job.put("fleet_name",title);
            job.put("fleet_faction","diableavionics_unknown");
            job.put("fleet_composition_faction","diableavionics");
            job.put("fleet_flagship_variant",bossFlagship.get("variant"));
            if (bossFlagship.containsKey("ship_name")) job.put("fleet_flagship_name",bossFlagship.get("ship_name"));
            job.put("fleet_flagship_autofit",false);
            job.put("fleet_preset_autofit",false);
            var counts=new LinkedHashMap<String,Integer>();
            seats.forEach((fit,group)->counts.put(fit,group.size()));
            job.put("fleet_preset_ships",counts);
            var admiral=(Map<?,?>)officers.get("admiral");
            admiral.forEach((k,v)->job.put("target_"+("ai_core".equals(k)?"aiCoreId":k),v));
            files.put("Handcrafted/bounty-roster.json",Map.of(key,job));
            files.put("Handcrafted/rule-row.csv","daPicked_"+key+","+trigger+",,DAConfigureBounty "+key+",,,\n");
            var lines=new ArrayList<String>();
            lines.add(title);
            lines.add(ships.size()+" ships, "+officers.size()+" officers including the admiral.");
            lines.add("Flagship    "+bossFlagship.getOrDefault("ship_name",bossFlagship.get("variant")));
            lines.add("Crew file   "+path);
            if (flagship==null) lines.add("The admiral commands ship "+lead.index()+" in the boss copy only.");
            lines.add("");
            lines.add("Merge data into a test copy of Diable. Restart after adding variants.");
            lines.add("Quest    DAFleetBuilder.create(\""+key+"\") reads ships. Place the returned fleet in the quest.");
            lines.add("MagicBounty    Merge bounty-roster.json into the contract. Append rule-row.csv to data/campaign/rules.csv.");
            lines.add("Supply terms, location, reward and victory condition. Keep escort counts aligned with assignments.");
            lines.add("Source preserves the original roster. Re-export after refitting.");
            lines.addAll(notes);
            if (!dependencies.isEmpty()) {
                lines.add("");
                lines.add("Check these additional mods before shipping");
                dependencies.forEach((mod,items)->lines.add(mod+"    "+String.join(", ",items)));
            }
            files.put("Handcrafted/For the coder.txt",String.join("\n",lines)+"\n");
        }
    }
}
