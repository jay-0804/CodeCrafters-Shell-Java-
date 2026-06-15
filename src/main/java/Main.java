import java.io.*;
import java.util.*;

public class Main {

    // ---------- JOB COUNTER ----------
    static int jobCounter = 1;

    // ---------- FIND EXECUTABLE ----------
    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    // ---------- PARSER ----------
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

    // ---------- REDIRECTION MODEL ----------
    static class R {
        List<String> cmd = new ArrayList<>();
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
    }

    // ---------- EXTRACT REDIRECTION ----------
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

    // ---------- ENSURE DIR ----------
    private static void ensureDir(String path) {
        File f = new File(path);
        File p = f.getParentFile();
        if (p != null && !p.exists()) p.mkdirs();
    }

    // ---------- WRITE STDOUT ----------
    private static void writeOut(R r, String text) throws Exception {
        if (r.outFile == null) {
            System.out.print(text);
        } else {
            ensureDir(r.outFile);
            try (FileOutputStream fos = new FileOutputStream(r.outFile, r.appendOut)) {
                fos.write(text.getBytes());
            }
        }
    }

    // ---------- WRITE STDERR ----------
    private static void writeErr(R r, String text) throws Exception {
        if (r.errFile == null) {
            System.out.print(text);
        } else {
            ensureDir(r.errFile);
            try (FileOutputStream fos = new FileOutputStream(r.errFile, r.appendErr)) {
                fos.write(text.getBytes());
            }
        }
    }

    // ---------- FOREGROUND EXECUTION ----------
    private static void runExternal(R r) throws Exception {

        if (r.cmd.isEmpty()) return;

        String exe = findExecutable(r.cmd.get(0));

        if (exe == null) {
            writeErr(r, r.cmd.get(0) + ": command not found\n");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(r.cmd);

        if (r.outFile != null) {
            File out = new File(r.outFile);
            ensureDir(r.outFile);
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
            ensureDir(r.errFile);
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

    // ---------- BACKGROUND EXECUTION ----------
    private static void runBackground(List<String> cmd, R r) throws Exception {

        ProcessBuilder pb = new ProcessBuilder(cmd);

        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

        Process p = pb.start();

        System.out.println("[" + jobCounter + "] " + p.pid());
        jobCounter++;
    }

    // ---------- MAIN ----------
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
                    String exe = findExecutable(t);
                    res = (exe != null)
                            ? t + " is " + exe + "\n"
                            : t + ": not found\n";
                }

                writeOut(r, res);
                continue;
            }

            // jobs builtin (empty for now)
            if (c.equals("jobs")) continue;

            // ---------- BACKGROUND CHECK ----------
            boolean background = false;

            if (cmd.get(cmd.size() - 1).equals("&")) {
                background = true;
                cmd = new ArrayList<>(cmd);
                cmd.remove(cmd.size() - 1);
            }

            // execute
            if (background) {
                runBackground(cmd, r);
            } else {
                runExternal(r);
            }
        }

        sc.close();
    }
}