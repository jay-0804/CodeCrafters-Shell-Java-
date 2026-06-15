import java.io.*;
import java.util.*;

public class Main {

    // ---------------- EXEC LOOKUP ----------------
    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    // ---------------- PARSER ----------------
    private static List<String> parse(String input) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean sq = false, dq = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (sq) {
                if (c == '\'') sq = false;
                else cur.append(c);
                continue;
            }

            if (dq) {
                if (c == '"') { dq = false; continue; }

                if (c == '\\' && i + 1 < input.length()) {
                    char n = input.charAt(i + 1);
                    if (n == '"' || n == '\\' || n == '$' || n == '`') {
                        cur.append(n);
                        i++;
                        continue;
                    }
                }

                cur.append(c);
                continue;
            }

            if (c == '\'') { sq = true; continue; }
            if (c == '"') { dq = true; continue; }

            if (c == '\\' && i + 1 < input.length()) {
                cur.append(input.charAt(i + 1));
                i++;
                continue;
            }

            if (Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(c);
        }

        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    // ---------------- REDIRECTION MODEL ----------------
    static class R {
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
        List<String> cmd = new ArrayList<>();
    }

    // ---------------- EXTRACT REDIRECTION ----------------
    private static R extract(List<String> parts) {
        R r = new R();

        for (int i = 0; i < parts.size(); i++) {
            String t = parts.get(i);

            switch (t) {
                case ">":
                case "1>":
                    r.outFile = parts.get(++i);
                    r.appendOut = false;
                    break;

                case ">>":
                case "1>>":
                    r.outFile = parts.get(++i);
                    r.appendOut = true;
                    break;

                case "2>":
                    r.errFile = parts.get(++i);
                    r.appendErr = false;
                    break;

                case "2>>":
                    r.errFile = parts.get(++i);
                    r.appendErr = true;
                    break;

                default:
                    r.cmd.add(t);
            }
        }

        return r;
    }

    // ---------------- ENSURE DIR ----------------
    private static void ensureDir(String filePath) {
        File f = new File(filePath);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
    }

    // ---------------- FORCE FILE CREATION (IMPORTANT FIX) ----------------
    private static void forceCreateFile(String file) throws Exception {
        if (file == null) return;
        ensureDir(file);
        new FileOutputStream(file, true).close();
    }

    // ---------------- WRITE HELPERS ----------------
    private static void writeOut(R r, String text) throws Exception {
        if (r.outFile == null) {
            System.out.print(text);
            return;
        }
        ensureDir(r.outFile);
        try (FileOutputStream fos = new FileOutputStream(r.outFile, r.appendOut)) {
            fos.write(text.getBytes());
        }
    }

    private static void writeErr(R r, String text) throws Exception {
        if (r.errFile == null) {
            System.out.print(text);
            return;
        }
        ensureDir(r.errFile);
        try (FileOutputStream fos = new FileOutputStream(r.errFile, r.appendErr)) {
            fos.write(text.getBytes());
        }
    }

    // ---------------- EXTERNAL COMMAND ----------------
    private static void runExternal(R r) throws Exception {

        String exe = findExecutable(r.cmd.get(0));

        if (exe == null) {
            writeErr(r, r.cmd.get(0) + ": command not found\n");
            return;
        }

        // 🔥 CRITICAL FIX: always create files BEFORE execution
        if (r.outFile != null) forceCreateFile(r.outFile);
        if (r.errFile != null) forceCreateFile(r.errFile);

        ProcessBuilder pb = new ProcessBuilder(r.cmd);

        if (r.outFile != null) {
            File out = new File(r.outFile);
            pb.redirectOutput(
                    r.appendOut
                            ? ProcessBuilder.Redirect.appendTo(out)
                            : ProcessBuilder.Redirect.to(out)
            );
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (r.errFile != null) {
            File err = new File(r.errFile);
            pb.redirectError(
                    r.appendErr
                            ? ProcessBuilder.Redirect.appendTo(err)
                            : ProcessBuilder.Redirect.to(err)
            );
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();
        p.waitFor();
    }

    // ---------------- MAIN ----------------
    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = sc.nextLine();
            List<String> parts = parse(input);

            if (parts.isEmpty()) continue;

            R r = extract(parts);
            List<String> cmd = r.cmd;

            if (cmd.isEmpty()) continue;

            String c = cmd.get(0);

            // exit
            if (c.equals("exit")) break;

            // echo
            if (c.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }
                writeOut(r, sb.toString() + "\n");
                continue;
            }

            // type
            if (c.equals("type")) {
                String t = cmd.size() > 1 ? cmd.get(1) : "";

                String res;
                if (t.equals("echo") || t.equals("exit") || t.equals("type") || t.equals("jobs")) {
                    res = t + " is a shell builtin\n";
                } else {
                    String exePath = findExecutable(t);
                    res = (exePath != null)
                            ? t + " is " + exePath + "\n"
                            : t + ": not found\n";
                }

                writeOut(r, res);
                continue;
            }

            // jobs builtin (empty stage requirement)
            if (c.equals("jobs")) continue;

            // external
            runExternal(r);
        }

        sc.close();
    }
}