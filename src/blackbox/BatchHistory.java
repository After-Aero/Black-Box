package blackbox;

import blackbox.BatchReport.*;
import blackbox.Reports.Stats;
import com.fs.starfarer.api.Global;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

// One game-managed cache for the whole installation. No campaign objects.
final class BatchHistory {
    static final int LIMIT=5;
    static final String FILE=BlackBox.FOLDER+"/recent_batches";
    private static final int VERSION=5;
    private static final int MAX_FILE=1_048_576;
    private final List<BatchReport> recent=new ArrayList<>();
    private boolean loaded;

    List<BatchReport> recent() {
        if (loaded) return recent;
        loaded=true;
        try {
            var settings=Global.getSettings();
            if (!settings.fileExistsInCommon(FILE)) return recent;
            var data=new JSONObject(unpack(settings.readTextFileFromCommon(FILE)));
            if (data.getInt("version")!=VERSION) return recent;
            var items=data.getJSONArray("batches");
            for (int i=0;i<Math.min(items.length(),LIMIT);i++) {
                try {
                    recent.add(read(items.getJSONObject(i)));
                } catch (JSONException | RuntimeException error) {
                    Global.getLogger(BlackBox.class).warn("Skipping unreadable batch "+i,error);
                }
            }
        } catch (Exception | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not read recent Black Box batches",error);
        }
        return recent;
    }

    boolean remember(BatchReport report) {
        recent().add(0,report);
        if (recent.size()>LIMIT) recent.remove(LIMIT);
        try {
            var batches=new JSONArray();
            for (var entry:recent) batches.put(write(entry));
            String text=new JSONObject().put("version",VERSION).put("batches",batches).toString();
            Global.getSettings().writeTextFileToCommon(FILE,pack(text));
            return true;
        } catch (Exception | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not save recent Black Box batches",error);
            return false;
        }
    }

    private static JSONObject write(BatchReport r) throws JSONException {
        var s=r.setup;
        var data=new JSONObject().put("started",s.started()).put("folder",r.folder).put("player",s.player()).put("opponent",s.opponent())
                .put("requested",s.requested()).put("size",s.size()).put("speed",s.speed())
                .put("objectives",s.objectives()).put("deploy",s.deploy()).put("reroll",s.reroll())
                .put("exportIssue",r.exportIssue).put("manual",r.manual).put("interrupted",r.interrupted).put("wall",r.wallSeconds)
                .put("voice",r.voice).put("enemyDeploy",r.enemyDeploy)
                .put("flagship",r.flagships[0]).put("opposingFlagship",r.flagships[1]);
        var fights=new JSONArray();
        for (var f:r.fights) {
            var a=f.player();
            var b=f.enemy();
            fights.put(new JSONArray().put(f.won()).put(f.seconds())
                    .put(a.disabled()).put(a.destroyed()).put(a.retreated()).put(a.dpLost()).put(a.peak()).put(a.fieldedDP())
                    .put(b.disabled()).put(b.destroyed()).put(b.retreated()).put(b.dpLost()).put(b.peak()).put(b.fieldedDP()));
        }
        var ships=new JSONArray();
        for (var entry:r.ships.entrySet()) {
            var key=entry.getKey();
            var group=entry.getValue();
            ships.put(new JSONArray().put(key.side()).put(key.name()).put(group.fielded).put(stats(group.total))
                    .put(key.id()));
        }
        var weapons=new JSONArray();
        for (var entry:r.weapons.entrySet()) {
            var key=entry.getKey();
            weapons.put(new JSONArray().put(key.side()).put(key.hull().name()).put(key.name()).put(damage(entry.getValue())).put(key.hull().id()));
        }
        return data.put("fights",fights).put("ships",ships).put("weapons",weapons)
                .put("left",stats(r.totals[0])).put("right",stats(r.totals[1]));
    }

    private static BatchReport read(JSONObject data) throws JSONException {
        var r=new BatchReport(new Setup(data.getLong("started"),data.getString("player"),data.getString("opponent"),
                data.getInt("requested"),data.getInt("size"),data.getInt("speed"),data.getString("objectives"),
                data.getBoolean("deploy"),data.getBoolean("reroll")));
        r.folder=data.optString("folder",null);
        r.exportIssue=data.optString("exportIssue",null);
        r.manual=data.getBoolean("manual");
        r.interrupted=data.getBoolean("interrupted");
        r.wallSeconds=data.getDouble("wall");
        r.voice=data.optString("voice",null);
        r.enemyDeploy=data.optString("enemyDeploy",null);
        r.flagships[0]=data.optString("flagship",null);
        r.flagships[1]=data.optString("opposingFlagship",null);
        var fights=data.getJSONArray("fights");
        if (fights.length()==0 || fights.length()>r.setup.requested() || r.setup.requested()>500)
            throw new IllegalArgumentException("Invalid batch size");
        for (int i=0;i<fights.length();i++) {
            var f=fights.getJSONArray(i);
            r.add(new Fight(f.getBoolean(0),f.getDouble(1),
                    new Side(f.getInt(2),f.getInt(3),f.getInt(4),f.getInt(5),f.getInt(6),f.getInt(7)),
                    new Side(f.getInt(8),f.getInt(9),f.getInt(10),f.getInt(11),f.getInt(12),f.getInt(13))));
        }
        var ships=data.getJSONArray("ships");
        for (int i=0;i<ships.length();i++) {
            var row=ships.getJSONArray(i);
            var group=new ClassStats();
            group.fielded=row.getInt(2);
            if (group.fielded<=0) throw new IllegalArgumentException("Invalid deployment count");
            readStats(row.getJSONArray(3),group.total);
            r.ships.put(new Hull(row.getInt(0),row.getString(1),row.getString(4)),group);
        }
        var weapons=data.getJSONArray("weapons");
        for (int i=0;i<weapons.length();i++) {
            var row=weapons.getJSONArray(i);
            var total=new Stats();
            readDamage(row.getJSONArray(3),total);
            r.weapons.put(new Weapon(new Hull(row.getInt(0),row.getString(1),row.getString(4)),row.getString(2)),total);
        }
        readStats(data.getJSONArray("left"),r.totals[0]);
        readStats(data.getJSONArray("right"),r.totals[1]);
        return r;
    }

    private static JSONArray damage(Stats s) throws JSONException {
        return new JSONArray().put(s.shield).put(s.armor).put(s.hull).put(s.emp)
                .put(s.fighterShields).put(s.fighterArmor).put(s.fighter)
                .put(s.interceptions).put(s.kills).put(s.fighterKills);
    }
    private static void readDamage(JSONArray a,Stats s) throws JSONException {
        s.shield=a.getDouble(0); s.armor=a.getDouble(1); s.hull=a.getDouble(2); s.emp=a.getDouble(3);
        s.fighterShields=a.getDouble(4); s.fighterArmor=a.getDouble(5); s.fighter=a.getDouble(6);
        s.interceptions=a.getInt(7); s.kills=a.getInt(8); s.fighterKills=a.getInt(9);
    }
    private static JSONArray stats(Stats s) throws JSONException {
        var a=damage(s).put(s.deployed).put(s.disabled).put(s.destroyed).put(s.retreated);
        if (!(s instanceof FleetStats f)) return a;
        var disables=new JSONArray();
        for (var entry:f.empByWeapon.entrySet()) {
            var count=entry.getValue();
            disables.put(new JSONArray().put(entry.getKey()).put(count.pure()).put(count.mixed()));
        }
        var m=f.missiles;
        return a.put(new JSONObject()
                .put("empByWeapon",disables)
                .put("fieldedDP",f.fieldedDP).put("lostDP",f.lostDP).put("zeroDP",f.zeroDP).put("zeroDPLost",f.zeroDPLost)
                .put("dpSeconds",f.dpSeconds).put("dpDamage",f.dpDamage)
                .put("directFights",m.directFights).put("directSeconds",m.directSeconds).put("thrushFights",m.thrushFights)
                .put("coveredFights",m.coveredFights).put("coveredSeconds",m.coveredSeconds)
                .put("micros",m.direct).put("airtime",m.airtime).put("peak",m.peak).put("splits",m.splits)
                .put("trackedEMP",f.trackedEMP).put("unknownEMP",f.unknownEMP).put("pierce",f.pierce)
                .put("weapons",f.weapons).put("engines",f.engines)
                .put("mixedWeapons",f.mixedWeapons).put("mixedEngines",f.mixedEngines)
                .put("piercingHits",f.piercingHits).put("piercingWeapons",f.piercingWeapons)
                .put("piercingEngines",f.piercingEngines).put("piercingMixedWeapons",f.piercingMixedWeapons)
                .put("piercingMixedEngines",f.piercingMixedEngines));
    }
    private static void readStats(JSONArray a,Stats s) throws JSONException {
        readDamage(a,s);
        s.deployed=a.getDouble(10); s.disabled=a.getInt(11); s.destroyed=a.getInt(12); s.retreated=a.getInt(13);
        if (!(s instanceof FleetStats f)) return;
        var extra=a.getJSONObject(14);
        var disables=extra.getJSONArray("empByWeapon");
        for (int i=0;i<disables.length();i++) {
            var row=disables.getJSONArray(i);
            f.empByWeapon.put(row.getString(0),new FleetStats.Disables(row.getInt(1),row.getInt(2)));
        }
        f.fieldedDP=extra.getInt("fieldedDP"); f.lostDP=extra.getInt("lostDP");
        f.zeroDP=extra.getInt("zeroDP"); f.zeroDPLost=extra.getInt("zeroDPLost");
        f.dpSeconds=extra.getDouble("dpSeconds"); f.dpDamage=extra.getDouble("dpDamage");
        var m=f.missiles;
        m.directFights=extra.getInt("directFights"); m.directSeconds=extra.getDouble("directSeconds");
        m.thrushFights=extra.getInt("thrushFights");
        m.coveredFights=extra.getInt("coveredFights"); m.coveredSeconds=extra.getDouble("coveredSeconds");
        m.direct=extra.getInt("micros"); m.airtime=extra.getDouble("airtime");
        m.peak=extra.getInt("peak"); m.splits=extra.getInt("splits");
        f.trackedEMP=extra.getDouble("trackedEMP"); f.unknownEMP=extra.getDouble("unknownEMP"); f.pierce=extra.getDouble("pierce");
        f.weapons=extra.getInt("weapons"); f.engines=extra.getInt("engines");
        f.mixedWeapons=extra.getInt("mixedWeapons"); f.mixedEngines=extra.getInt("mixedEngines");
        f.piercingHits=extra.getInt("piercingHits"); f.piercingWeapons=extra.getInt("piercingWeapons");
        f.piercingEngines=extra.getInt("piercingEngines"); f.piercingMixedWeapons=extra.getInt("piercingMixedWeapons");
        f.piercingMixedEngines=extra.getInt("piercingMixedEngines");
    }

    // A rerolled opponent can bring thousands of class/weapon pairs. Starsector caps a file at 1 MiB.
    private static String pack(String text) throws IOException {
        if (text.length()<=MAX_FILE) return text;
        byte[] raw=text.getBytes(StandardCharsets.UTF_8);
        if (raw.length>MAX_FILE*12) throw new IOException("Batch history too large");
        var zip=new Deflater(Deflater.BEST_SPEED);
        try {
            zip.setInput(raw);
            zip.finish();
            byte[] out=new byte[MAX_FILE*3/4-16];
            int n=zip.deflate(out);
            if (!zip.finished()) throw new IOException("Batch history exceeds the game file limit");
            return "z"+raw.length+" "+Base64.getEncoder().encodeToString(Arrays.copyOf(out,n));
        } finally { zip.end(); }
    }

    private static String unpack(String text) throws Exception {
        if (!text.startsWith("z")) return text;
        int split=text.indexOf(' ');
        int size=Integer.parseInt(text.substring(1,split));
        if (size<=0 || size>MAX_FILE*12) throw new IOException("Invalid batch history size");
        var zip=new Inflater();
        try {
            zip.setInput(Base64.getDecoder().decode(text.substring(split+1).strip()));
            byte[] raw=new byte[size];
            if (zip.inflate(raw)!=size || !zip.finished()) throw new IOException("Incomplete batch history");
            return new String(raw,StandardCharsets.UTF_8);
        } finally { zip.end(); }
    }
}
