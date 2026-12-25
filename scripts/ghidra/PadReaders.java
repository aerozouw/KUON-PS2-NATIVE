// Experimental, read-only: functions that load the pad data pointers (gp-0x7C20/-0x7C1C) and which bytes (4-7: sticks) they read.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.*;
import java.util.*;
public class PadReaders extends GhidraScript {
    @Override public void run() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Function f : currentProgram.getFunctionManager().getFunctions(true)) {
            boolean gp = false; StringBuilder hits = new StringBuilder();
            for (Instruction i : currentProgram.getListing().getInstructions(f.getBody(), true)) {
                String s = i.toString();
                if (s.contains("-0x7c20(gp)") || s.contains("-0x7c1c(gp)") || (s.contains("gp,-0x7c20"))) gp = true;
                if (s.matches("_?lbu? .*,0x[4567]\\(.*")) hits.append(" ").append(i.getAddress()).append(":").append(s.replace(' ', '_'));
            }
            if (gp) sb.append(f.getName()).append("@").append(f.getEntryPoint()).append(hits).append("\n");
        }
        java.nio.file.Files.writeString(java.nio.file.Paths.get(getScriptArgs()[0]), sb.toString());
    }
}
