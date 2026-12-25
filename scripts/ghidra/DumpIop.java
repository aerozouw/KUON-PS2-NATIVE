// Experimental: names import stubs from a list, then writes every function's decompiled C. Args: OUT STUBS
import ghidra.app.decompiler.*;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.SourceType;
import java.nio.file.*;
public class DumpIop extends GhidraScript {
    @Override public void run() throws Exception {
        String[] a = getScriptArgs();
        for (String l : Files.readAllLines(Paths.get(a[1]))) {
            String[] p = l.split(" "); var at = toAddr(Long.parseLong(p[0], 16));
            disassemble(at); Function f = getFunctionAt(at); if (f == null) f = createFunction(at, p[1]); if (f != null) f.setName(p[1], SourceType.USER_DEFINED);
        }
        analyzeChanges(currentProgram);
        DecompInterface d = new DecompInterface(); d.openProgram(currentProgram); StringBuilder sb = new StringBuilder();
        for (Function f : currentProgram.getFunctionManager().getFunctions(true)) {
            if (f.getBody().getNumAddresses() <= 8) continue;
            DecompileResults r = d.decompileFunction(f, 20, monitor);
            sb.append("== ").append(f.getEntryPoint()).append(r.decompileCompleted() ? r.getDecompiledFunction().getC() : r.getErrorMessage());
        }
        Files.writeString(Paths.get(a[0]), sb.toString());
    }
}
