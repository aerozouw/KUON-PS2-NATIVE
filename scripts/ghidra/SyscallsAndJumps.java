// Experimental, read-only: lists syscalls with their numbers and callers, and jumps that leave the image.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.mem.Memory;
import ghidra.program.model.symbol.*;
import java.util.*;

public class SyscallsAndJumps extends GhidraScript {
    Memory mem;
    int w(long a) throws Exception { return mem.getInt(toAddr(a)); }
    String fn(Address a) { Function f = getFunctionContaining(a); return f == null ? "-" : f.getName() + "@" + f.getEntryPoint(); }

    @Override
    public void run() throws Exception {
        mem = currentProgram.getMemory();
        long lo = 0x100000, hi = 0x257E80;
        for (long a = lo; a < hi; a += 4) {
            if (w(a) != 0x0000000C) continue;
            Instruction ins = getInstructionAt(toAddr(a));
            Integer num = null;
            for (int k = 1; k <= 8 && num == null; k++) {
                int x = w(a - 4 * k);
                if ((x >>> 16) == 0x2403) num = (int) (short) x;       // addiu v1,zero,imm
                else if ((x >>> 26) == 0x09 && ((x >>> 16) & 31) == 3) break;
            }
            Function f = getFunctionContaining(toAddr(a));
            int callers = 0; Set<String> cn = new TreeSet<>();
            if (f != null) for (Reference r : getReferencesTo(f.getEntryPoint())) if (r.getReferenceType().isCall()) { callers++; if (cn.size() < 6) cn.add(fn(r.getFromAddress())); }
            println("SYS " + Long.toHexString(a) + " code=" + (ins != null) + " num=" + (num == null ? "?" : num + " (0x" + Integer.toHexString(num) + ")") + " fn=" + fn(toAddr(a)) + " calls=" + callers + " from=" + cn);
        }
        for (long a = lo; a < hi; a += 4) {
            int x = w(a), op = x >>> 26;
            if ((op != 2 && op != 3) || getInstructionAt(toAddr(a)) == null) continue;
            long t = (x & 0x3FFFFFFL) << 2;
            if (t < lo || t >= hi) println("OUT " + Long.toHexString(a) + (op == 3 ? " jal " : " j ") + Long.toHexString(t) + " fn=" + fn(toAddr(a)));
        }
        // references into the region that holds the odd jumps, from outside it
        TreeMap<Address, List<String>> into = new TreeMap<>();
        AddressIterator it = currentProgram.getReferenceManager().getReferenceDestinationIterator(toAddr(0x224700L), true);
        while (it.hasNext()) {
            Address d = it.next(); if (d.getOffset() >= 0x229000L || !d.getAddressSpace().equals(toAddr(0).getAddressSpace())) break;
            for (Reference r : getReferencesTo(d)) { long s = r.getFromAddress().getOffset(); if (s < 0x224700L || s >= 0x229000L) into.computeIfAbsent(d, z -> new ArrayList<>()).add(r.getReferenceType() + " " + fn(r.getFromAddress())); }
        }
        for (Map.Entry<Address, List<String>> e : into.entrySet()) println("REF " + e.getKey() + " <- " + e.getValue());
        SymbolIterator si = currentProgram.getSymbolTable().getAllSymbols(false);
        while (si.hasNext()) { Symbol s = si.next(); if (s.getName().matches("(?i).*(kernel|patch|eenull|setup|InitAlarm|InitTLB|InitExec|InitThread|libosd|kCopy|SetSyscall|topthread).*")) println("SYM " + s.getAddress() + " " + s.getName()); }
    }
}
