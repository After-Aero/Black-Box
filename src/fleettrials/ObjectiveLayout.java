package fleettrials;

import com.fs.starfarer.api.combat.BattleObjectiveAPI;
import com.fs.starfarer.api.mission.MissionDefinitionAPI;
import java.util.List;
import static com.fs.starfarer.api.impl.campaign.ids.BattleObjectives.*;

enum ObjectiveLayout {
    RANDOM("Random layout"),
    OFF("Off"),
    BOX_NAV("Box",NAV_BUOY,-5000,3000,5000,3000),
    BOX_SENSOR("Box",SENSOR_JAMMER,-5000,3000,5000,3000),
    DIAMOND_NAV("Diamond",NAV_BUOY,-5000,0,0,3000),
    DIAMOND_SENSOR("Diamond",SENSOR_JAMMER,-5000,0,0,3000),
    DIAGONAL_NAV("Diagonal",NAV_BUOY,-5000,-3000,-2000,1000),
    DIAGONAL_SENSOR("Diagonal",SENSOR_JAMMER,-5000,-3000,-2000,1000),
    VANILLA_DIAGONAL("Vanilla diagonal",
            new Point(COMM_RELAY,-5000,-3000),new Point(NAV_BUOY,-2000,1000),
            new Point(COMM_RELAY,2000,-1000),new Point(NAV_BUOY,5000,3000));

    record Point(String type,int x,int y) {
        Point opposite() { return new Point(type,-x,-y); }
        boolean matches(BattleObjectiveAPI o) {
            return type.equals(o.getType()) && x==Math.round(o.getLocation().x) && y==Math.round(o.getLocation().y);
        }
    }

    final String label;
    final List<Point> points;

    ObjectiveLayout(String label,Point... points) {
        this.label=label;
        this.points=List.of(points);
    }

    ObjectiveLayout(String shape,String type,int relayX,int relayY,int x,int y) {
        label=shape+(NAV_BUOY.equals(type)?" / Nav buoys":" / Sensor arrays");
        // Rotate both pairs around the center so each admiral sees the same approach.
        var relay=new Point(COMM_RELAY,relayX,relayY);
        var other=new Point(type,x,y);
        points=List.of(relay,other,relay.opposite(),other.opposite());
    }

    boolean fixed() { return !points.isEmpty(); }

    void place(MissionDefinitionAPI map) {
        for (var point:points) map.addObjective(point.x,point.y,point.type);
    }

    boolean matches(List<BattleObjectiveAPI> actual) {
        return points.size()==actual.size() && points.stream().allMatch(p->actual.stream().anyMatch(p::matches));
    }
}
