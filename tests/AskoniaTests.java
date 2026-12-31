package blackbox;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import static com.fs.starfarer.api.impl.campaign.ids.Skills.*;
import static blackbox.Tests.*;

final class AskoniaTests {
    static void run() {
        AdversaryTests.setup(new JSONObject(),new JSONArray());
        var ids=Opponents.find(Opponents.Category.VANILLA,"askonia");
        assert ids.equals(List.of("defense/hyder","askonia/executive","askonia/executive_upgraded","askonia/mercenary"));
        var random=new Random(31);
        for (var entry:Askonia.values()) {
            var source=fleet(false);
            source.setCommander(entry.commander(random));
            var data=source.getFleetData();
            var civilian=stub(FleetMemberAPI.class,(k,a)->k.equals("isCivilian")?true:null);
            var frigate=stub(FleetMemberAPI.class,(k,a)->k.equals("isFrigate")?true:null);
            var cruiser=member(variant(),source.getCommander());
            for (var ship:List.of(civilian,frigate,cruiser)) data.addFleetMember(ship);
            entry.configure(source,random);
            var ships=data.getMembersListCopy();
            assert ships.contains(civilian) && !ships.contains(cruiser);
            assert ships.contains(frigate)==(entry!=Askonia.MERCENARY);
            data.removeFleetMember(civilian);
            data.removeFleetMember(frigate);
            for (int side=0;side<2;side++) {
                var copy=Fleets.copy(source,side);
                check(entry,copy);
                new SwapTests().compare(entry.preset.id(),copy);
            }
        }
        System.out.println("Askonia presets passed: patrol escorts, variants, commanders, core skills, vacancies and both sides.");
    }

    private static void check(Askonia entry,CampaignFleetAPI fleet) {
        boolean merc=entry==Askonia.MERCENARY;
        var leader=fleet.getCommander();
        assert fleet.getFlagship().getVariant().getHullVariantId().equals(merc?"kite_s_Command":"paragon_Executive");
        assert leader==fleet.getFlagship().getCaptain() && leader.getStats().getLevel()==15;
        assert PlayerFleetSwap.skills(leader.getStats()).size()==15;
        assert leader.getStats().getSkillLevel(merc?SUPPORT_DOCTRINE:ENERGY_WEAPON_MASTERY)==(merc?1:2);
        var counts=new HashMap<String,Integer>();
        var captains=new HashSet<>();
        for (var ship:fleet.getFleetData().getMembersListCopy()) {
            String id=ship.getVariant().getHullVariantId();
            counts.merge(id,1,Integer::sum);
            var captain=ship.getCaptain();
            if (id.equals("heron_Mercenary")) {
                assert captain==null || captain.isDefault();
                continue;
            }
            assert captain!=null && captains.add(captain);
            if (ship==fleet.getFlagship()) continue;
            var stats=captain.getStats();
            if (id.startsWith("radiant_") || id.equals("lumen_Mercenary")) {
                assert Commodities.ALPHA_CORE.equals(captain.getAICoreId());
                assert stats.getLevel()==8 && stats.getSkillLevel(merc?COMBAT_ENDURANCE:ORDNANCE_EXPERTISE)==2;
            } else {
                int level=merc?6:(id.startsWith("aurora_")?7:5);
                assert stats.getLevel()==level;
                assert stats.getSkillLevel(HELMSMANSHIP)==2;
            }
        }
        var expected=switch(entry) {
            case EXECUTIVE -> Map.of("paragon_Executive",1,"radiant_Advanced",1,"aurora_Advanced",4,"medusa_Advanced",4);
            case UPGRADED -> Map.of("paragon_Executive",1,"radiant_Restricted",1,"aurora_Advanced",2,
                    "aurora_Classified",1,"aurora_Restricted",1,"medusa_Advanced",4);
            case MERCENARY -> Map.of("kite_s_Command",1,"lumen_Mercenary",7,"eagle_LG_Mercenary",6,
                    "afflictor_Mercenary",4,"heron_Mercenary",3);
        };
        assert counts.equals(expected):counts;
    }
}
