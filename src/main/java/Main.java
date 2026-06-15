import java.io.*;
import java.util.*;

public class Main {

    static class R {
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
        List<String> cmd = new ArrayList<>();
    }

    // ---------------- EXEC FIND ----------------
    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    // ---------------- PARSE ----------------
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

    // ---------------- EXTRACT REDIRECTS ----------------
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

    // ---------------- FILE WRITE SAFE ----------------
    private static void writeFile(String file, boolean append, String text) {
        try {
            if (file == null) {
                System.out.print(text);
                return;
            }

            File f = new File(file);
            File parent = f.getParentFile();

            if (parent != null) parent.mkdirs(); // 🔥 FIX for VZ4

            FileOutputStream fos = new FileOutputStream(f, append);
            fos.write(text.getBytes());
            fos.close();

        } catch (Exception ignored) {}
    }

    private static void writeOut(R r, String text) {
        writeFile(r.outFile, r.appendOut, text);
    }

    private static void writeErr(R r, String text) {
        writeFile(r.errFile, r.appendErr, text);
    }

    // ---------------- EXECUTE EXTERNAL ----------------
    private static void runExternal(R r) throws Exception {

        ProcessBuilder pb = new ProcessBuilder(r.cmd);
        Process p = pb.start();

        String stdout = new String(p.getInputStream().readAllBytes());
        String stderr = new String(p.getErrorStream().readAllBytes());

        p.waitFor();

        writeOut(r, stdout);
        writeErr(r, stderr);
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

            // jobs builtin
            if (c.equals("jobs")) continue;

            // echo builtin
            if (c.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }
                writeOut(r, sb.toString() + "\n");
                continue;
            }

            // type builtin
            if (c.equals("type")) {
                String t = cmd.size() > 1 ? cmd.get(1) : "";
                String res;

                if (t.equals("echo") || t.equals("exit") || t.equals("type") || t.equals("jobs")) {
                    res = t + " is a shell builtin\n";
                } else {
                    String exe = findExecutable(t);
                    res = (exe != null) ? t + " is " + exe + "\n" : t + ": not found\n";
                }

                writeOut(r, res);
                continue;
            }

            // external command
            runExternal(r);
        }

        sc.close();
    }
}