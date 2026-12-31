package blackbox;

import blackbox.BatchReport.*;
import com.fs.starfarer.api.Global;
import static blackbox.BatchSummary.time;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Render once, when the batch ends.
final class HtmlReport {
    private static final String DASH="–";
    private static final Pattern SLOT=Pattern.compile("@@([a-z_]+)@@");
    private static final String CLASS_HEAD="<thead><tr><th>Class</th><th>Fielded</th><th>Lost</th><th>Avg. time</th>"
            +"<th>To ships</th><th>To fighters</th><th>Ship dmg / min</th></tr></thead>";
    private final BatchReport batch;
    private final Setup setup;
    HtmlReport(BatchReport batch) {
        this.batch=batch;
        setup=batch.setup;
    }

    private static String text(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }
    private static String on(boolean value) { return value?"On":"Off"; }
    private static String number(double value) {
        return Double.isFinite(value)?String.format(Locale.US,"%,.0f",value):DASH;
    }
    private static String decimal(double value) {
        return Double.isFinite(value)?String.format(Locale.US,"%,.1f",value):DASH;
    }
    private static String percent(double value) { return Double.isFinite(value)?decimal(value)+"%":DASH; }
    private static String item(String label,String value) {
        return "<div><dt>"+label+"</dt><dd>"+text(value)+"</dd></div>";
    }
    private String side(int i) { return i==0?"Your fleet":text(setup.opponent()); }

    String render() throws IOException {
        var settings=Global.getSettings();
        String page;
        try (var source=settings.openStream("data/blackbox/report.html")) {
            page=new String(source.readAllBytes(),StandardCharsets.UTF_8);
        }
        var values=new HashMap<String,String>();
        try (var icon=settings.openStream("graphics/blackbox/icons/black-box.png")) {
            values.put("icon","data:image/png;base64,"+Base64.getEncoder().encodeToString(icon.readAllBytes()));
        }
        var started=Instant.ofEpochMilli(setup.started()).atZone(ZoneId.systemDefault());
        values.put("iso",started.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        values.put("day",started.format(DateTimeFormatter.ofPattern("dd MMM yyyy",Locale.ENGLISH)));
        values.put("date",started.format(DateTimeFormatter.ofPattern("dd MMM yyyy / HH:mm",Locale.ENGLISH)));
        values.put("label",setup.requested()==1?"Combat report":"Batch report");
        values.put("voice",text(batch.voice));
        values.put("player_fleet",text(setup.player()));
        values.put("enemy_fleet",text(setup.opponent()));
        values.put("player_flagship",text(batch.flagships[0]));
        values.put("enemy_flagship",text(batch.flagships[1]));
        values.put("context",String.join(" &nbsp; / &nbsp; ",batch.control(),"Battle size "+setup.size(),
                setup.objectives().equals(ObjectiveLayout.RANDOM.label)?"Random objectives":"Objectives "+text(setup.objectives()),
                setup.reroll()?"Rerolled opponent":"Fixed opponent"));
        int n=batch.played();
        // Keep long lists below the comparisons, with every fight still visible in print.
        if (n>20) {
            int fights=page.indexOf("<!-- fights -->"),fleets=page.indexOf("<!-- fleets -->"),end=page.indexOf("</main>");
            page=page.substring(0,fights)+page.substring(fleets,end)+page.substring(fights,fleets)+page.substring(end);
        }
        var a=batch.totals[0];
        var b=batch.totals[1];
        values.put("kpi",item("Wins",batch.wins+" / "+n)+item("Average fight",time(batch.seconds/n))
                +item("DP lost per win",decimal(BatchSummary.dpLostPerWin(batch.fights,0)))
                +item("Fielded DP lost",percent(a.dpLossPercent())));
        values.put("notice",!batch.partial()?"":"<p class=\"notice\">"+(batch.interrupted
                ?"Stopped during fight "+(n+1)+" of "+setup.requested()+". Only completed fights count."
                :"Stopped after "+n+" of "+setup.requested()+" fights.")+"</p>");
        values.put("cost",batch.wins==n && n>1?"Cost of each win":"Fight results");
        values.put("median",time(BatchSummary.medianTime(batch.fights)));
        String note=BatchSummary.costNote(batch.fights);
        values.put("fight_note",note.isEmpty()?"":"<p class=\"blurb\">"+note+"</p>");
        values.put("rows",fightRows());
        values.put("classes",CLASS_HEAD);
        String losses=BatchSummary.classNote(batch);
        values.put("ships_note",losses.isEmpty()?"":"<p>"+text(losses)+"</p>");
        values.put("own",classes(0));
        values.put("foe",classes(1));
        values.put("vs","<thead><tr><th scope=\"col\">Metric</th><th scope=\"col\">Your fleet</th><th scope=\"col\">"+side(1)+"</th></tr></thead>");
        values.put("avg",averages(n));
        values.put("damage",damage());
        values.put("emp",emp());
        values.put("empranks",empRankings());
        values.put("firstguns",ranking(0,false));
        values.put("lastguns",ranking(1,false));
        values.put("firstanti",ranking(0,true));
        values.put("lastanti",ranking(1,true));
        if (a.interceptions+b.interceptions>0) values.put("missiles",missiles(0)+missiles(1));
        else page=omit(page,"interceptions");
        if (a.missiles.coveredFights+b.missiles.coveredFights>0) values.put("micros",micros(n));
        else page=omit(page,"saturation");
        values.put("setup",settings());
        // Don't interpret tokens, dollar signs or backslashes from ship and fleet names.
        return SLOT.matcher(page).replaceAll(m->Matcher.quoteReplacement(Objects.requireNonNull(values.get(m.group(1)),m.group())));
    }

    private static String omit(String page,String key) {
        String end="<!-- /"+key+" -->";
        return page.substring(0,page.indexOf("<!-- "+key+" -->"))+page.substring(page.indexOf(end)+end.length());
    }

    private String settings() {
        return item("Your fleet",setup.player())+item("Opponent",setup.opponent())
                +item("Your flagship",batch.flagships[0])+item("Opposing flagship",batch.flagships[1])
                +item("Control",batch.control())+item("Battle size",String.valueOf(setup.size()))+item("Objectives",setup.objectives())
                +item("Player Deploy All",on(setup.deploy()))+item("Enemy Deploy All",batch.enemyDeploy)
                +item("Opponent selection",setup.reroll()?"Rerolled":"Fixed")
                +item("Requested speed",setup.speed()+"×")+item("Effective speed",batch.wallSeconds>0?decimal(batch.effectiveSpeed())+"×":DASH);
    }

    private String fightRows() {
        var rows=new StringBuilder();
        for (int i=0;i<batch.played();i++) {
            Fight f=batch.fights.get(i);
            int lost=f.player().dpLost(),dp=f.player().fieldedDP();
            String share=percent(f.player().lossPercent());
            String label=dp>0?lost+" of "+dp+" deployed DP lost ("+share+")":"No DP deployed";
            String scale=dp>0?"<span class=\"scale\" aria-hidden=\"true\"><i style=\"width:"
                    +String.format(Locale.ROOT,"%.5f",f.player().lossPercent())+"%\"></i></span>"
                    :"<span class=\"scale na\" aria-hidden=\"true\"></span>";
            rows.append("<tr><th scope=\"row\">").append(Reports.number(i+1)).append("</th><td class=\"left\">")
                    .append(f.won()?"Win":"Loss").append("</td><td>").append(time(f.seconds()))
                    .append("</td><td>").append(f.player().lost()).append("</td><td class=\"bar\"><span class=\"cost\" title=\"")
                    .append(label).append("\">").append(scale).append("<b>").append(lost).append("</b> <span class=\"share\">")
                    .append(share).append("</span></span></td><td>").append(f.enemy().dpLost()).append("</td></tr>");
        }
        return rows.toString();
    }

    private String classes(int side) {
        var rows=new StringBuilder();
        batch.classes(side).forEach(entry->{
            var c=entry.getValue();
            rows.append("<tr><th scope=\"row\">").append(text(batch.label(entry.getKey()))).append("</th><td>")
                    .append(c.fielded).append("</td><td>").append(c.total.disabled+c.total.destroyed).append("</td><td>")
                    .append(time(c.total.deployed/c.fielded)).append("</td><td>").append(number(c.perShip()))
                    .append("</td><td>").append(number(c.total.fighterDamage()/c.fielded)).append("</td><td>")
                    .append(number(c.perMinute())).append("</td></tr>");
        });
        return rows.toString();
    }

    private String pair(String label,Function<FleetStats,String> value) {
        return "<tr><th scope=\"row\">"+label+"</th><td>"+value.apply(batch.totals[0])+"</td><td>"
                +value.apply(batch.totals[1])+"</td></tr>";
    }

    private String averages(int n) {
        return pair("DP fielded",s->decimal((double)s.fieldedDP/n))
                +pair("DP lost",s->decimal((double)s.lostDP/n))
                +pair("Fielded DP lost",s->percent(s.dpLossPercent()))
                +pair("Ships lost",s->decimal((double)(s.disabled+s.destroyed)/n))
                +pair("Damage to ships",s->number(s.shipDamage()/n))
                +pair("Damage to fighters",s->number(s.fighterDamage()/n))
                +pair("Ship damage per DP-minute",s->decimal(s.damagePerDPMinute()))
                +pair("Fighters shot down",s->decimal((double)s.fighterKills/n))
                +pair("Missiles intercepted",s->decimal((double)s.interceptions/n));
    }

    private String damage() {
        return pair("Shield damage dealt",s->number(s.shield))
                +pair("Armor damage dealt",s->number(s.armor))
                +pair("Hull damage dealt",s->number(s.hull))
                +pair("Ship kills",s->number(s.kills))
                +pair("Own ships disabled",s->number(s.disabled)).replace("<tr>","<tr class=\"start\">")
                +pair("Own ships destroyed",s->number(s.destroyed))
                +pair("Own ships retreated",s->number(s.retreated))
                +pair("DP lost",s->number(s.lostDP));
    }

    private String emp() {
        return pair("EMP damage dealt",s->number(s.emp))
                +pair("Confirmed through shields",s->s.trackedEMP>0?number(s.pierce)+" ("+percent(s.throughPercent())+")":DASH)
                +pair("Through-shield EMP hits",s->number(s.piercingHits))
                +pair("Unknown contact",s->percent(s.unknownPercent()))
                +pair("Weapons disabled by EMP alone",s->number(s.weapons)).replace("<tr>","<tr class=\"start\">")
                +pair("Engines disabled by EMP alone",s->number(s.engines))
                +pair("Weapons disabled by mixed hits",s->number(s.mixedWeapons))
                +pair("Engines disabled by mixed hits",s->number(s.mixedEngines));
    }

    private String micros(int n) {
        var rows=new StringBuilder();
        var a=batch.totals[0].missiles;
        var b=batch.totals[1].missiles;
        if (a.directFights+b.directFights>0) {
            rows.append(pair("Fights with launchers",s->s.missiles.directFights+" / "+n))
                    .append(pair("Direct launches",s->s.missiles.directFights>0?number(s.missiles.direct):DASH))
                    .append(pair("Direct launches per battle minute",s->decimal(s.missiles.launchesPerMinute())));
        }
        if (a.thrushFights+b.thrushFights>0) {
            rows.append(pair("Fights with Thrush",s->s.missiles.thrushFights+" / "+n))
                    .append(pair("Thrush splits",s->s.missiles.thrushFights>0?number(s.missiles.splits):DASH));
            if (a.directFights+b.directFights>0)
                rows.append(pair("Fights for saturation",s->s.missiles.coveredFights+" / "+n));
        }
        rows.append(pair("Mean airborne",s->decimal(s.missiles.meanAirborne())));
        if (Math.max(a.coveredFights,b.coveredFights)>1) rows.append(pair("Median peak airborne",s->{
            double v=BatchSummary.medianPeak(batch.fights,s==batch.totals[0]?0:1);
            return v==Math.rint(v)?number(v):decimal(v);
        }));
        rows.append(pair("Peak airborne",s->s.missiles.coveredFights>0?number(s.missiles.peak):DASH));
        return rows.toString();
    }

    private static String cell(String label,double value) {
        return "<td data-stat=\""+label+"\">"+number(value)+"</td>";
    }

    private String ranking(int side,boolean fighters) {
        var weapons=batch.top(side,fighters?Ranking.FIGHTERS:Ranking.SHIPS);
        if (weapons.isEmpty()) return "<p class=\"note\">No damage recorded.</p>";
        var out=new StringBuilder("<table class=\"split\" aria-label=\"")
                .append(fighters?"Fighter":"Ship").append(" damage by ").append(side(side)).append("\"><thead><tr>");
        for (String column:List.of("Weapon","Class","Total","Shields","Armor","Hull","Kills"))
            out.append("<th scope=\"col\">").append(column).append("</th>");
        out.append("</tr></thead><tbody>");
        for (var w:weapons) {
            var s=batch.weapons.get(w);
            out.append("<tr><th scope=\"row\">").append(text(w.name())).append("</th><td>").append(text(batch.label(w.hull()))).append("</td>")
                    .append(cell("Total",fighters?s.fighterDamage():s.shipDamage()))
                    .append(cell("Shields",fighters?s.fighterShields:s.shield))
                    .append(cell("Armor",fighters?s.fighterArmor:s.armor))
                    .append(cell("Hull",fighters?s.fighter:s.hull))
                    .append(cell("Kills",fighters?s.fighterKills:s.kills)).append("</tr>");
        }
        return out.append("</tbody></table>").toString();
    }

    private String missiles(int side) {
        int total=batch.totals[side].interceptions;
        var out=new StringBuilder("<h3 class=\"gunlabel\">").append(side(side)).append("<small>")
                .append(number(total)).append(" intercepted</small></h3>");
        if (total==0) return out.toString();
        out.append("<table class=\"guns missile\" aria-label=\"Missile kills by ").append(side(side))
                .append("\"><thead><tr><th>Weapon</th><th>Class</th><th>Missile kills</th><th>Fleet share</th></tr></thead><tbody>");
        for (var w:batch.top(side,Ranking.MISSILES)) {
            int k=batch.weapons.get(w).interceptions;
            out.append("<tr><th scope=\"row\" data-class=\"").append(text(batch.label(w.hull()))).append("\">").append(text(w.name()))
                    .append("</th><td>").append(text(batch.label(w.hull()))).append("</td><td>").append(number(k)).append("</td><td>")
                    .append(percent(100d*k/total)).append("</td></tr>");
        }
        return out.append("</tbody></table>").toString();
    }

    private String empRankings() {
        if (batch.totals[0].emp+batch.totals[1].emp==0) return "";
        var out=new StringBuilder("<div class=\"emp-rankings\"><h3>Top weapons by EMP damage</h3>"
                +"<p class=\"note\">Up to five per fleet, ranked by total EMP damage to enemy ships across all hull classes. Disables include weapons and engines.</p>");
        for (int i=0;i<2;i++) {
            var weapons=batch.topEMP(i);
            if (weapons.isEmpty()) continue;
            out.append("<h4 class=\"gunlabel\">").append(side(i)).append("</h4><table class=\"emp-guns\" aria-label=\"EMP weapons by damage for ")
                    .append(side(i)).append("\"><thead><tr><th>Weapon</th><th>EMP damage</th><th>Fleet share</th>")
                    .append("<th>EMP-only disables</th><th>Mixed-hit disables</th></tr></thead><tbody>");
            for (var weapon:weapons) {
                String share=percent(weapon.share());
                var hits=weapon.disables();
                out.append("<tr><th scope=\"row\">").append(text(weapon.name())).append("</th><td data-share=\"").append(share)
                        .append("\">").append(number(weapon.damage())).append("</td><td>").append(share)
                        .append("</td><td>").append(hits==null?DASH:number(hits.pure()))
                        .append("</td><td>").append(hits==null?DASH:number(hits.mixed())).append("</td></tr>");
            }
            out.append("</tbody></table>");
        }
        return out.append("</div>").toString();
    }
}
