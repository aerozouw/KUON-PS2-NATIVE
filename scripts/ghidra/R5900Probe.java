import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.mem.MemoryBlock;
import java.util.*;

public class R5900Probe extends GhidraScript {
    @Override
    public void run() throws Exception {
        println("PROBE language=" + currentProgram.getLanguageID() + " compiler=" + currentProgram.getCompilerSpec().getCompilerSpecID());
        for (MemoryBlock b : currentProgram.getMemory().getBlocks())
            println("PROBE block " + b.getName() + " " + b.getStart() + "-" + b.getEnd() + " init=" + b.isInitialized());
        Listing l = currentProgram.getListing();
        println("PROBE functions=" + currentProgram.getFunctionManager().getFunctionCount() + " instructions=" + l.getNumInstructions());
        int bad = 0; Map<Integer, Integer> ops = new TreeMap<>(); List<String> sample = new ArrayList<>();
        BookmarkIterator it = dummy();
        Iterator<Bookmark> bi = currentProgram.getBookmarkManager().getBookmarksIterator("Error");
        while (bi.hasNext()) {
            Bookmark k = bi.next(); bad++;
            try { int op = currentProgram.getMemory().getInt(k.getAddress()) >>> 26; ops.merge(op, 1, Integer::sum); } catch (Exception e) { }
            if (sample.size() < 8) sample.add(k.getAddress() + " " + k.getComment());
        }
        println("PROBE errorBookmarks=" + bad + " byPrimaryOpcode=" + ops);
        for (String s : sample) println("PROBE sample " + s);
        Map<String, Integer> mn = new HashMap<>();
        for (Instruction i : l.getInstructions(true)) mn.merge(i.getMnemonicString().replaceFirst("^_", ""), 1, Integer::sum);
        for (String m : new String[]{"lq", "sq", "lqc2", "sqc2", "paddw", "pcpyld", "por", "vadd", "qmtc2", "mult1", "jal", "syscall"})
            println("PROBE mnemonic " + m + "=" + mn.getOrDefault(m, 0));
    }
    private BookmarkIterator dummy() { return null; }
    private interface BookmarkIterator { }
}
