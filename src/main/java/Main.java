import java.io.*;
import java.util.*;

public class Main {

    // ---------- JOB TRACKING ----------
    static class Job {
        int number;
        long pid;
        String command;
        Job(int number, long pid, String command) {
            this.number = number;
            this.pid = pid;
            this.command = command;
        }
    }
    static List<Job> jobList = new ArrayList<>();
    static int nextJobNumber = 1;

    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) return null;
        for (String dir : path.split(File.pathSeparator)) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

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
                        cur.append(n); i++; continue;
                    }
                }
                cur.append(c);
                continue;
            }

            if (c == '\'') { sq = true; continue; }
            if (c == '"')  { dq = true; continue; }
            if (c == '\\' && i + 1 < input.length()) {
                cur.append(input.charAt(i + 1)); i++; continue;
            }
            if (Character.isWhitespace(c)) {
                if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
                continue;
            }
            cur.append(c);
        }

        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    static class R {
        String outFile = null, errFile = null;
        boolean appendOut = false, appendErr = false;
        boolean background = false;
        List<String> cmd = new ArrayList<>();
    }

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
                case ">":  case "1>":  r.outFile = parts.get(++i); r.appendOut = false; break;
                case ">>": case "1>>": r.outFile = parts.get(++i); r.appendOut = true;  break;
                case "2>":             r.errFile = parts.get(++i); r.appendErr = false; break;
                case "2>>":            r.errFile = parts.get(++i); r.appendErr = true;  break;
                default: r.cmd.add(t);
            }
        }
        return r;
    }

    private static void ensureDir(String filePath) {
        File parent = new File(filePath).getParentFile();
        if (parent != null) parent.mkdirs();
    }

    private static void touchFile(String filePath, boolean append) throws Exception {
        ensureDir(filePath);
        try (FileOutputStream fos = new FileOutputStream(filePath, append)) {}
    }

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

    private static void writeError(R r, String text) throws Exception {
        if (r.errFile == null) {
            System.err.print(text);
        } else {
            ensureDir(r.errFile);
            try (FileOutputStream fos = new FileOutputStream(r.errFile, r.appendErr)) {
                fos.write(text.getBytes());
            }
        }
    }

    private static void runExternal(R r) throws Exception {
        String exe = findExecutable(r.cmd.get(0));
        if (exe == null) {
            writeError(r, r.cmd.get(0) + ": command not found\n");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(new ArrayList<>(r.cmd));
        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

        if (r.outFile != null) {
            ensureDir(r.outFile);
            pb.redirectOutput(r.appendOut
                ? ProcessBuilder.Redirect.appendTo(new File(r.outFile))
                : ProcessBuilder.Redirect.to(new File(r.outFile)));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (r.errFile != null) {
            ensureDir(r.errFile);
            pb.redirectError(r.appendErr
                ? ProcessBuilder.Redirect.appendTo(new File(r.errFile))
                : ProcessBuilder.Redirect.to(new File(r.errFile)));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();

        if (r.background) {
            int jobNum = nextJobNumber++;
            String cmdStr = String.join(" ", r.cmd) + " &";
            jobList.add(new Job(jobNum, p.pid(), cmdStr));
            System.out.println("[" + jobNum + "] " + p.pid());
            System.out.flush();
        } else {
            p.waitFor();
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!sc.hasNextLine()) break;
            String input = sc.nextLine();

            List<String> parts = parse(input);
            if (parts.isEmpty()) continue;

            R r = extract(parts);
            if (r.cmd.isEmpty()) continue;

            String c = r.cmd.get(0);

            if (c.equals("exit")) break;

            if (c.equals("echo")) {
                if (r.errFile != null) touchFile(r.errFile, r.appendErr);
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < r.cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(r.cmd.get(i));
                }
                writeOutput(r, sb.toString() + "\n");
                continue;
            }

            if (c.equals("type")) {
                if (r.errFile != null) touchFile(r.errFile, r.appendErr);
                String t = r.cmd.size() > 1 ? r.cmd.get(1) : "";
                Set<String> builtins = new HashSet<>(Arrays.asList("echo", "exit", "type", "jobs"));
                String res = builtins.contains(t)
                    ? t + " is a shell builtin\n"
                    : (findExecutable(t) != null
                        ? t + " is " + findExecutable(t) + "\n"
                        : t + ": not found\n");
                writeOutput(r, res);
                continue;
            }

            // jobs builtin - list background jobs
            // jobs builtin - list background jobs
if (c.equals("jobs")) {
    if (r.errFile != null) touchFile(r.errFile, r.appendErr);
    if (r.outFile != null) touchFile(r.outFile, r.appendOut);
    for (int i = 0; i < jobList.size(); i++) {
        Job j = jobList.get(i);
        String marker;
        if (i == jobList.size() - 1)      marker = "+";  // most recent
        else if (i == jobList.size() - 2)  marker = "-";  // second most recent
        else                               marker = " ";  // all others
        String status = String.format("%-24s", "Running");
        String line = "[" + j.number + "]" + marker + "  " + status + j.command + "\n";
        writeOutput(r, line);
    }
    continue;
}

            runExternal(r);
        }

        sc.close();
    }
}