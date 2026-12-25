// Experimental. Applies Mulberry symbol names to our SLUS_210.07 build using per-range address shifts.
// Arg 0: path to Mulberry's symbol_addrs.txt
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.mem.*;
import ghidra.program.model.symbol.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public class ApplyMulberryNames extends GhidraScript {
    // our start, our end (inclusive), shift: ours = theirs + shift
    static final long[][] R = {
        {0x100000, 0x13AB40, 0x0}, {0x13AFA0, 0x1D9690, 0x40}, {0x1D96C0, 0x1DC5C0, 0x70},
        {0x1E44D0, 0x1E4BA0, 0x170}, {0x1E8B70, 0x213320, 0x1A0}, {0x2133A0, 0x21C6E0, 0x1C0}};

    @Override
    public void run() throws Exception {
        Memory mem = currentProgram.getMemory();
        Address bss = toAddr(0x257E80L);
        if (!mem.contains(bss)) {
            MemoryBlock b = mem.createUninitializedBlock("bss", bss, 0x80BB00L, false);
            b.setRead(true); b.setWrite(true); b.setExecute(false);
            println("NAMES created bss " + b.getStart() + "-" + b.getEnd());
        }
        Pattern p = Pattern.compile("^(\\S+)\\s*=\\s*0x([0-9A-Fa-f]+);(.*)$");
        Pattern sz = Pattern.compile("size:0x([0-9A-Fa-f]+)");
        int n = R.length; int[] named = new int[n], same = new int[n], diff = new int[n], noFunc = new int[n];
        List<String> mism = new ArrayList<>();
        FunctionManager fm = currentProgram.getFunctionManager();
        for (String line : Files.readAllLines(Paths.get(getScriptArgs()[0]))) {
            if (line.startsWith("//")) continue;
            Matcher m = p.matcher(line); if (!m.find()) continue;
            String name = m.group(1); long theirs = Long.parseLong(m.group(2), 16);
            if (name.matches("^(func_|FUN_|sub_|unk_|D_|jtbl|lbl_|\\.L).*")) continue;
            for (int i = 0; i < n; i++) {
                long ours = theirs + R[i][2];
                if (ours < R[i][0] || ours > R[i][1]) continue;
                Function f = fm.getFunctionAt(toAddr(ours));
                if (f == null) { noFunc[i]++; continue; }
                Matcher s = sz.matcher(m.group(3));
                long want = s.find() ? Long.parseLong(s.group(1), 16) : -1, have = f.getBody().getNumAddresses();
                boolean ok = want == have;
                if (ok) same[i]++; else { diff[i]++; if (mism.size() < 12) mism.add(name + "@" + Long.toHexString(ours) + " mulberry=" + want + " ghidra=" + have); }
                if (!f.getName().equals(name)) { for (Symbol q : currentProgram.getSymbolTable().getSymbols(f.getEntryPoint())) if (q.getName().equals(name) && q.getSymbolType() == SymbolType.LABEL) q.delete(); f.setName(name, SourceType.IMPORTED); }
                if (!ok) f.setComment("Mulberry name by shifted address; body size differs (mulberry=" + want + ", ghidra=" + have + ")");
                named[i]++;
            }
        }
        int t = 0, st = 0;
        for (int i = 0; i < n; i++) { t += named[i]; st += same[i];
            println(String.format("NAMES range %X-%X shift=0x%X named=%d sameSize=%d diffSize=%d noFunctionHere=%d", R[i][0], R[i][1], R[i][2], named[i], same[i], diff[i], noFunc[i])); }
        println("NAMES total named=" + t + " sameSize=" + st + " functions=" + fm.getFunctionCount());
        for (String x : mism) println("NAMES mismatch " + x);
        Function mainF = fm.getFunctionAt(toAddr(0x13AB40L));
        println("NAMES 0x13AB40 = " + (mainF == null ? "none" : mainF.getName()));
        for (long a : new long[]{0x224F94L, 0x2259BCL}) { Function c = fm.getFunctionContaining(toAddr(a)); println("NAMES " + Long.toHexString(a) + " in " + (c == null ? "no function" : c.getName() + "@" + c.getEntryPoint())); }
    }
}
