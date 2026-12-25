// Experimental, read-only: instructions whose text matches a pattern (arg 1), with their function.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.*;
public class FindText extends GhidraScript {
    @Override public void run() throws Exception {
        String[] a = getScriptArgs(); StringBuilder sb = new StringBuilder(); java.util.regex.Pattern p = java.util.regex.Pattern.compile(a[1]);
        for (Instruction i : currentProgram.getListing().getInstructions(true)) if (p.matcher(i.toString()).find()) {
            Function f = getFunctionContaining(i.getAddress()); sb.append(i.getAddress()).append(" ").append(f == null ? "?" : f.getName()).append(" ").append(i).append("\n"); }
        java.nio.file.Files.writeString(java.nio.file.Paths.get(a[0]), sb.toString());
    }
}
