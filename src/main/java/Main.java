import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class Main {

    private static AtomicInteger jobIdCounter = new AtomicInteger(1);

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
                    } else {
                        cur.append(c);
                    }
                    continue;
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

    // ---------- REDIRECTION MODEL ----------
    static class R {
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
        List<String> cmd = new ArrayList<>();
    }

    // ---------- EXTRACT ----------
    private static R extract(List<String> parts) {
        R r = new R();

        for (int i = 0; i < parts.size(); i++) {
            String t = parts.get(i);

            switch (t) {
                case ">":
                case "1>":
                    r.outFile = parts.get(++i);
                    break;

                case ">>":
                case "1>>":
                    r.outFile = parts.get(++i);
                    r.appendOut = true;
                    break;

                case "2>":
                    r.errFile = parts.get(++i);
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

    // ---------- FILE HELP ----------
    private static void ensureDir(String file) {
        File f = new File(file);
        File p = f.getParentFile();
        if (p != null) p.mkdirs();
    }

    private static void writeToFile(String file, boolean append, String text) throws Exception {
        if (file == null) return;

        ensureDir(file);

        try (FileOutputStream fos = new FileOutputStream(file, append)) {
            fos.write(text.getBytes());
        }
    }

    private static void writeOut(R r, String text) throws Exception {
        if (r.outFile == null) {
            System.out.print(text);
        } else {
            writeToFile(r.outFile, r.appendOut, text);
        }
    }

    private static void writeErr(R r, String text) throws Exception {
        if (r.errFile == null) {
            System.out.print(text);
        } else {
            writeToFile(r.errFile, r.appendErr, text);
        }
    }

    // ---------- BUILTIN CHECK ----------
    private static boolean isBuiltin(String c) {
        return c.equals("echo") ||
               c.equals("exit") ||
               c.equals("type") ||
               c.equals("jobs");
    }

    // ---------- FOREGROUND EXEC ----------
    private static void runForeground(List<String> cmd, R r) throws Exception {

        String exe = findExecutable(cmd.get(0));
        if (exe == null) {
            writeErr(r, cmd.get(0) + ": command not found\n");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);

        if (r.outFile != null) {
            File f = new File(r.outFile);
            ensureDir(f.getPath());

            pb.redirectOutput(r.appendOut ?
                    ProcessBuilder.Redirect.appendTo(f) :
                    ProcessBuilder.Redirect.to(f));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (r.errFile != null) {
            File f = new File(r.errFile);
            ensureDir(f.getPath());

            pb.redirectError(r.appendErr ?
                    ProcessBuilder.Redirect.appendTo(f) :
                    ProcessBuilder.Redirect.to(f));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();
        p.waitFor();
    }

    // ---------- BACKGROUND EXEC ----------
    private static void runBackground(List<String> cmd) throws Exception {

        String exe = findExecutable(cmd.get(0));
        if (exe == null) return;

        ProcessBuilder pb = new ProcessBuilder(cmd);

        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

        Process p = pb.start();

        int jobId = jobIdCounter.getAndIncrement();
        System.out.println("[" + jobId + "] " + p.pid());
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

            // ---------- BACKGROUND CHECK ----------
            boolean background = false;
            if (cmd.get(cmd.size() - 1).equals("&")) {
                background = true;
                cmd.remove(cmd.size() - 1);
            }

            String c = cmd.get(0);

            // exit
            if (c.equals("exit")) break;

            // echo (builtin)
            if (c.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }
                writeOut(r, sb.toString() + "\n");
                continue;
            }

            // type (builtin)
            if (c.equals("type")) {
                String t = cmd.size() > 1 ? cmd.get(1) : "";

                String res;
                if (isBuiltin(t)) {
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

            // jobs (empty builtin)
            if (c.equals("jobs")) continue;

            // external execution
            if (background) {
                runBackground(cmd);
            } else {
                runForeground(cmd, r);
            }
        }

        sc.close();
    }
}