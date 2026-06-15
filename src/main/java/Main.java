import java.io.*;
import java.util.*;

public class Main {

    // ---------------- EXEC LOOKUP ----------------
    private static String findExecutable(String command) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, command);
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
                if (c == '"') {
                    dq = false;
                    continue;
                }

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
        String outFile;
        String errFile;
        boolean appendOut;
        boolean appendErr;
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

    // ---------------- FILE SAFE CREATE ----------------
    private static void ensureDir(String file) {
        if (file == null) return;
        File f = new File(file);
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
    }

    // ---------------- BUILTIN OUTPUT ----------------
    private static void write(String text, String file, boolean append) throws Exception {
        if (file == null) {
            System.out.println(text);
            return;
        }

        ensureDir(file);

        try (PrintStream ps = new PrintStream(new FileOutputStream(file, append))) {
            ps.println(text);
        }
    }

    private static void writeErr(String text, String file, boolean append) throws Exception {
        if (file == null) {
            System.out.println(text);
            return;
        }

        ensureDir(file);

        try (PrintStream ps = new PrintStream(new FileOutputStream(file, append))) {
            ps.println(text);
        }
    }

    // ---------------- EXECUTION ----------------
    private static void runExternal(List<String> cmd, R r) throws Exception {

        String exe = findExecutable(cmd.get(0));

        if (exe == null) {
            writeErr(cmd.get(0) + ": command not found", r.errFile, r.appendErr);
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);

        // stdout
        if (r.outFile != null) {
            ensureDir(r.outFile);
            if (r.appendOut) {
                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(r.outFile)));
            } else {
                pb.redirectOutput(new File(r.outFile));
            }
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        // stderr
        if (r.errFile != null) {
            ensureDir(r.errFile);
            if (r.appendErr) {
                pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(r.errFile)));
            } else {
                pb.redirectError(new File(r.errFile));
            }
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

            // jobs builtin (must exist but empty)
            if (c.equals("jobs")) continue;

            // echo
            if (c.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }
                write(sb.toString(), r.outFile, r.appendOut);
                continue;
            }

            // type
            if (c.equals("type")) {
                String t = cmd.size() > 1 ? cmd.get(1) : "";

                String res;
                if (t.equals("echo") || t.equals("exit") || t.equals("type") || t.equals("jobs")) {
                    res = t + " is a shell builtin";
                } else {
                    String exe = findExecutable(t);
                    res = (exe != null) ? t + " is " + exe : t + ": not found";
                }

                write(res, r.outFile, r.appendOut);
                continue;
            }

            // external commands
            runExternal(cmd, r);
        }

        sc.close();
    }
}