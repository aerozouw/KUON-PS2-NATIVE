// Experimental, read-only: prints decompiled C and direct callers for the function addresses given as arguments.
import ghidra.app.decompiler.*;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.Function;
import ghidra.program.model.symbol.Reference;

public class DecompileList extends GhidraScript {
    @Override
    public void run() throws Exception {
        DecompInterface d = new DecompInterface(); d.openProgram(currentProgram);
        StringBuilder sb = new StringBuilder();
        String[] args = getScriptArgs();
        for (int i = 1; i < args.length; i++) {
            Function f = getFunctionContaining(toAddr(Long.parseLong(args[i], 16)));
            if (f == null) { sb.append("== no function at ").append(args[i]).append("\n"); continue; }
            sb.append("== ").append(f.getName()).append("@").append(f.getEntryPoint()).append(" callers:");
            for (Reference r : getReferencesTo(f.getEntryPoint())) { Function c = getFunctionContaining(r.getFromAddress()); sb.append(" ").append(c == null ? r.getFromAddress() : c.getName()); }
            DecompileResults r = d.decompileFunction(f, 30, monitor);
            sb.append("\n").append(r.decompileCompleted() ? r.getDecompiledFunction().getC() : r.getErrorMessage()).append("\n");
        }
        java.nio.file.Files.writeString(java.nio.file.Paths.get(args[0]), sb.toString());
        d.dispose();
    }
}
