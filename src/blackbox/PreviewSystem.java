package blackbox;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.campaign.StarSystem;

// Even an unattached StarSystem announces new fleets to campaign listeners.
final class PreviewSystem extends StarSystem {
    private CampaignFleetAPI fleet;

    PreviewSystem() { super("Black Box"); }

    @Override public void addEntity(SectorEntityToken entity) {
        // Nineveh adds the same fleet twice.
        if (!(entity instanceof CampaignFleetAPI added) || (fleet!=null && fleet!=added))
            throw new IllegalStateException("Expected one preview fleet");
        fleet=added;
        fleet.setContainingLocation(this);
    }

    CampaignFleetAPI fleet() {
        if (fleet==null) throw new IllegalStateException("No fleet was created");
        return fleet;
    }
}
