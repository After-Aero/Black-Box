package blackbox;

import java.io.IOException;
import java.util.ArrayDeque;

// Starsector replaces entire files. Keep only the open part and any parts awaiting a checkpoint.
final class ReportTable {
    private final ExportFiles.Folder output;
    private final String stem,header;
    private final StringBuilder data=new StringBuilder();
    private final ArrayDeque<String> pending=new ArrayDeque<>();
    private int part=1;
    private boolean dirty;

    ReportTable(ExportFiles.Folder output,String stem,String columns) {
        this.output=output;
        this.stem=stem;
        header=columns+"\r\n";
        data.append(header);
        dirty=true;
    }

    private String file(int number) {
        return stem+(number==1?"":"_part"+Reports.number(number))+".tsv";
    }

    // Only runs.tsv uses this path. Both sides must fit in the same write.
    void commit(StringBuilder lines) throws IOException {
        if (header.length()+lines.length()>ExportFiles.PART_SIZE)
            throw new IOException("Fight exceeds the size limit for runs.tsv.");
        if (data.length()+lines.length()>ExportFiles.PART_SIZE) {
            part++;
            data.setLength(header.length());
        }
        int accepted=data.length();
        data.append(lines);
        try {
            output.write(file(part),data.toString());
            dirty=false;
        } catch (IOException error) {
            data.setLength(accepted);
            dirty=accepted>header.length(); // Restore previous rows if replacement failed.
            throw error;
        }
    }

    int size(String prefix,StringBuilder rows) throws IOException {
        int size=rows.length();
        for (int start=0;start<rows.length();) {
            int end=rows.indexOf("\n",start)+1;
            if (end==0 || end-start+prefix.length()+header.length()>ExportFiles.PART_SIZE)
                throw new IOException("Invalid or oversized row in "+file(part));
            size+=prefix.length();
            start=end;
        }
        return size;
    }

    void add(String prefix,StringBuilder rows) throws IOException {
        add(prefix,rows,size(prefix,rows));
    }

    void add(String prefix,StringBuilder rows,int size) {
        // Keep a fight together when its entire roster fits in a fresh part.
        if (size+data.length()>ExportFiles.PART_SIZE && size+header.length()<=ExportFiles.PART_SIZE)
            nextPart();
        for (int start=0;start<rows.length();) {
            int end=rows.indexOf("\n",start)+1;
            if (data.length()+prefix.length()+end-start>ExportFiles.PART_SIZE) nextPart();
            data.append(prefix).append(rows,start,end);
            dirty=true;
            start=end;
        }
    }

    private void nextPart() {
        if (dirty) pending.addLast(data.toString());
        else part++;
        data.setLength(header.length());
    }

    boolean hasFullPart() { return !pending.isEmpty(); }

    void flush() throws IOException {
        while (!pending.isEmpty()) {
            output.write(file(part),pending.getFirst());
            pending.removeFirst();
            part++;
        }
        if (!dirty) return;
        output.write(file(part),data.toString());
        dirty=false;
    }
}
