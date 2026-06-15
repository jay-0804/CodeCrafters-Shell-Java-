import java.io.*;
import java.util.*;

public class Main {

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
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
        boolean background = false;
        List<String> cmd = new ArrayList<>();
    }

    // ---------- EXTRACT ----------
    private static R extract(List<String> parts) {
        R r = new R();

        if (!parts.isEmpty() && parts.get(parts.size() - 1).equals("&")) {
            r.background = true;
            parts = new ArrayList<>(parts);
            parts.remove(parts.size() - 1);
        }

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
    private static void ensureDir(String filePath) {
        File f = new File(filePath);
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
    }

    // ---------- MAIN ----------
    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!sc.hasNextLine()) break;
            String input = sc.nextLine();

            List<String> parts = parse(input);
            if (parts.isEmpty()) continue;

            R r = extract(parts);

            if (r.cmd.isEmpty()) continue;

            String c = r.cmd.get(0);

            // exit
            if (c.equals("exit")) break;

            // echo
            if (c.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < r.cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(r.cmd.get(i));
                }
                writeOutput(r, sb.toString() + "\n");
                continue;
            }

            // type
            if (c.equals("type")) {
                String t = r.cmd.size() > 1 ? r.cmd.get(1) : "";

                String res;
                if (t.equals("echo") || t.equals("exit") || t.equals("type") || t.equals("jobs")) {
                    res = t + " is a shell builtin\n";
                } else {
                    String exe = findExecutable(t);
                    res = (exe != null)
                            ? t + " is " + exe + "\n"
                            : t + ": not found\n";
                }

                writeOutput(r, res);
                continue;
            }

            // jobs builtin (empty)
            if (c.equals("jobs")) {
                continue;
            }

            runExternal(r);
        }

        sc.close();
    }

    // ---------- WRITE OUTPUT ----------
    private static void writeOutput(R r, String text) throws Exception {
        if (r.outFile == null) {
            System.out.print(text);
        } else {
            ensureDir(r.outFile);
            try (FileOutputStream fos = new FileOutputStream(r.outFile, r.appendOut)) {
                fos.write(text.getBytes());
            }
        }
    }

    // ---------- RUN EXTERNAL ----------
    private static void runExternal(R r) throws Exception {

        String exe = findExecutable(r.cmd.get(0));
        if (exe == null) {
            System.out.print(r.cmd.get(0) + ": command not found\n");
            return;
        }

        List<String> processCommand = new ArrayList<>();
        processCommand.add(exe);
        processCommand.addAll(r.cmd.subList(1, r.cmd.size()));

        ProcessBuilder pb = new ProcessBuilder(processCommand);

        // STDOUT
        if (r.outFile != null) {
            File out = new File(r.outFile);
            ensureDir(out.getPath());

            pb.redirectOutput(
                    r.appendOut
                            ? ProcessBuilder.Redirect.appendTo(out)
                            : ProcessBuilder.Redirect.to(out)
            );
        }

        // STDERR
        if (r.errFile != null) {
            File err = new File(r.errFile);
            ensureDir(err.getPath());

            pb.redirectError(
                    r.appendErr
                            ? ProcessBuilder.Redirect.appendTo(err)
                            : ProcessBuilder.Redirect.to(err)
            );
        }

        Process p = pb.start();

        if (r.background) {
            System.out.println("[1] " + p.pid());
        } else {
            p.waitFor();
        }
    }
}