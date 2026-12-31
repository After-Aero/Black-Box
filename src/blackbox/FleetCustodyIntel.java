package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class FleetCustodyIntel extends BaseIntelPlugin {
    FleetCustodyIntel() {
        // Clicking a new entry would open the New filter instead of Black Box.
        setNew(false);
    }

    @Override protected String getName() { return "Original fleet in custody"; }
    @Override public String getIcon() { return Global.getSettings().getSpriteName("aero_black_box","icon"); }
    @Override public Set<String> getIntelTags(SectorMapAPI map) { return new LinkedHashSet<>(List.of(BlackBox.FOLDER)); }
    @Override public IntelSortTier getSortTier() { return IntelSortTier.TIER_0; }
    @Override public boolean hasImportantButton() { return false; }
    // Keep the restore instructions accessible during the Galatia tutorial.
    @Override public boolean isHidden() { return hidden!=null; }

    @Override public void createIntelInfo(TooltipMakerAPI info,ListInfoMode mode) {
        String title=mode==ListInfoMode.MESSAGES?"Black Box / "+getName():getName();
        info.addPara(title,getTitleColor(mode),0f);
        info.addPara("Replacement active / "+FleetChoice.campaignName(),2f);
    }

    @Override public void createSmallDescription(TooltipMakerAPI info,float width,float height) {
        var original=PlayerFleetSwap.original();
        if (original==null) return;
        var highlight=Misc.getHighlightColor();
        info.addPara("< Construct/Object/Entity is keeping your fleet/labour/dreams safe. >",0f).italicize();
        info.addPara("Flagship held     %s",10f,highlight,original.flagship());
        info.addPara("Original fleet     %s     /     %s",3f,highlight,
                original.ships()+(original.ships()==1?" ship":" ships"),
                original.officers()+(original.officers()==1?" officer":" officers"));
        info.addPara("Original level     %s",3f,highlight,String.valueOf(original.level()));
        info.addSectionHeading("How to restore your fleet",Alignment.MID,10f);
        info.addPara("Close Intel. On the campaign map, press %s and choose %s.",10f,highlight,
                BlackBox.SHORTCUT,"Restore original fleet and skills");
        info.addPara("%s Restoring removes your current ships and officers, including any you acquired after the swap.",
                10f,highlight,"Save or export your refits first.");
        info.addPara("Your level, XP and skills return to their original values. Credits and story points spent stay spent. Quest progress carries over.",10f);
        info.addPara("Restore your fleet before disabling Black Box.",highlight,10f);
    }
}
