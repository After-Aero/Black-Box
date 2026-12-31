package blackbox;

import blackbox.BatchReport.*;
import java.util.*;
import java.util.stream.DoubleStream;

final class BatchSummary {
    private BatchSummary() {}

    static final String HEADER="Fights with launchers\tMedian peak airborne"
            +"\tMean DP lost\tMedian DP lost\tMin DP lost\tMax DP lost\tMean DP lost per victory"
            +"\tMean fight seconds\tMedian fight seconds\tShortest fight seconds\tLongest fight seconds"
            +"\tMean victory seconds\tMedian victory seconds\tMean defeat seconds\tMedian defeat seconds"
            +"\tWin % low (95% Wilson)\tWin % high (95% Wilson)";

    private record Spread(int count,double mean,double median,double min,double max) {
        static Spread of(DoubleStream values) {
            double[] v=values.sorted().toArray();
            int n=v.length;
            if (n==0) return new Spread(0,Double.NaN,Double.NaN,Double.NaN,Double.NaN);
            double sum=0;
            for (double value:v) sum+=value;
            return new Spread(n,sum/n,(v[(n-1)/2]+v[n/2])/2,v[0],v[n-1]);
        }
    }

    static double dpLostPerWin(List<Fight> fights,int side) {
        return fights.stream().filter(f->f.wonBy(side)).mapToInt(f->f.side(side).dpLost()).average().orElse(Double.NaN);
    }

    static double medianPeak(List<Fight> fights,int side) {
        return peaks(fights,side).median;
    }

    static double medianTime(List<Fight> fights) {
        return Spread.of(fights.stream().mapToDouble(Fight::seconds)).median;
    }

    private static Spread peaks(List<Fight> fights,int side) {
        // An unfired launcher contributes zero. No launcher contributes no observation.
        return Spread.of(fights.stream().mapToDouble(f->f.side(side).peak()).filter(peak->peak>=0));
    }

    static String time(double seconds) {
        if (!Double.isFinite(seconds)) return "-";
        long t=Math.round(seconds);
        return (t/60)+(t%60<10?":0":":")+t%60;
    }

    // Only make this observation when a single victory is both quickest and most expensive.
    static String costNote(List<Fight> fights) {
        var wins=fights.stream().filter(Fight::won).toList();
        if (wins.size()<2) return "";
        var quick=Collections.min(wins,Comparator.comparingDouble(Fight::seconds));
        var cheap=Collections.min(wins,Comparator.comparingInt(f->f.player().dpLost()));
        if (wins.stream().filter(f->Math.round(f.seconds())==Math.round(quick.seconds())).count()!=1
                || wins.stream().filter(f->f.player().dpLost()>=quick.player().dpLost()).count()!=1) return "";
        boolean unique=wins.stream().filter(f->f.player().dpLost()==cheap.player().dpLost()).count()==1;
        return "The quickest win cost the most. You lost "+cost(fights,quick)+(unique?" and "+cost(fights,cheap):"")+".";
    }

    private static String cost(List<Fight> fights,Fight f) {
        return f.player().dpLost()+" DP in fight "+(fights.indexOf(f)+1)+" ("+time(f.seconds())+")";
    }

    static String classNote(BatchReport batch) {
        var own=batch.ships.entrySet().stream().filter(e->e.getKey().side()==0)
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(Hull::name))).toList();
        String casualty="",survivor="";
        int max=0,fielded=0;
        for (var entry:own) {
            var c=entry.getValue();
            int losses=c.total.disabled+c.total.destroyed;
            if (losses>max) { max=losses; casualty=entry.getKey().name(); }
            else if (losses==max) casualty="";
            if (losses==0 && c.fielded>fielded) { fielded=c.fielded; survivor=entry.getKey().name(); }
        }
        int total=batch.totals[0].disabled+batch.totals[0].destroyed;
        if (casualty.isEmpty() || total<2) return "";
        String note="The "+casualty+" class accounted for "+max+" of your "+total+" losses.";
        if (fielded>1) note+=" You fielded the "+survivor+" class "+fielded+" times without losing one.";
        return note;
    }

    static String columns(List<Fight> fights,int side) {
        var times=Spread.of(fights.stream().mapToDouble(Fight::seconds));
        var wins=Spread.of(fights.stream().filter(f->f.wonBy(side)).mapToDouble(Fight::seconds));
        var defeats=Spread.of(fights.stream().filter(f->!f.wonBy(side)).mapToDouble(Fight::seconds));
        var losses=Spread.of(fights.stream().mapToDouble(f->f.side(side).dpLost()));
        var peaks=peaks(fights,side);

        // Wilson score interval for the observed wins, including clean sweeps.
        double n=times.count,p=wins.count/n,z=1.959963984540054;
        double center=(p+z*z/(2*n))/(1+z*z/n);
        double margin=z*Math.sqrt((p*(1-p)+z*z/(4*n))/n)/(1+z*z/n);
        return Reports.values(peaks.count,peaks.median,losses.mean,losses.median,losses.min,losses.max,
                dpLostPerWin(fights,side),times.mean,times.median,times.min,times.max,
                wins.mean,wins.median,defeats.mean,defeats.median,
                100*Math.max(0,center-margin),100*Math.min(1,center+margin));
    }
}
