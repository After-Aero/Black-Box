package blackbox;

import java.io.IOException;

// Starsector replaces entire files. Keep only the open part, with a header on every part.
final class ReportTable {
    private final String stem,header;
    private final StringBuilder data=new StringBuilder();
    private int part=1;
    private boolean dirty;

    ReportTable(String stem,String columns) {
        this.stem=stem;
        header=columns+"\r\n";
        data.append(header);
        dirty=true;
    }

    void add(String prefix,StringBuilder rows) throws IOException {
        // Keep a fight together when its entire roster fits in a fresh part.
        int size=rows.length();
        if (!prefix.isEmpty()) {
            for (int i=rows.indexOf("\n");i>=0;i=rows.indexOf("\n",i+1)) size+=prefix.length();
        }
        if (size+data.length()>ExportFiles.PART_SIZE && size+header.length()<=ExportFiles.PART_SIZE)
            nextPart();
        for (int start=0;start<rows.length();) {
            int end=rows.indexOf("\n",start)+1;
            if (end==0 || end-start+prefix.length()+header.length()>ExportFiles.PART_SIZE)
                throw new IOException("Invalid or oversized row in "+stem);
            if (data.length()+prefix.length()+end-start>ExportFiles.PART_SIZE) nextPart();
            data.append(prefix).append(rows,start,end);
            dirty=true;
            start=end;
        }
    }

    private void nextPart() throws IOException {
        flush();
        part++;
        data.setLength(header.length());
    }

    void flush() throws IOException {
        if (!dirty) return;
        String suffix=part==1?"":"_part"+Reports.number(part);
        ExportFiles.write(stem+suffix+".tsv",data.toString());
        dirty=false;
    }
}
