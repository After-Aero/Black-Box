package com.fs.starfarer.campaign;

import com.fs.starfarer.api.campaign.*;
import static fleettrials.Tests.stub;

// The game constructor loads background textures. The headless test only needs a hideout.
public class StarSystem {
    public StarSystem(java.lang.String name) {}
    public void addEntity(SectorEntityToken entity) { throw new AssertionError("Reported campaign spawn"); }
    public SectorEntityToken createToken(float x,float y) {
        var system=stub(LocationAPI.class,(k,a)->{
            if (k.equals("addEntity")) addEntity((SectorEntityToken)a[0]);
            return null;
        });
        return stub(SectorEntityToken.class,(k,a)->k.equals("getContainingLocation")?system:null);
    }
}
