import java.io.*;
import java.util.*;

public class Main {

    // ---------- JOB TRACKING ----------
    static class Job {
        int number;
        long pid;
        String command;
        Process process;
        Job(int number, long pid, String command, Process process) {
            this.number = number;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }
    }
    static List<Job> jobList = new ArrayList<>();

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

    // Split token list on "|" into segments
    private static List<List<String>> splitPipe(List<String> parts) {
        List<List<String>> segments = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (String t : parts) {
            if (t.equals("|")) {
                segments.add(cur);
                cur = new ArrayList<>();
            } else {
                cur.add(t);
            }
        }
        segments.add(cur);
        return segments;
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

    private static void reapJobs() {
        List<Job> toRemove = new ArrayList<>();

        for (int i = 0; i < jobList.size(); i++) {
            Job j = jobList.get(i);
            if (!j.process.isAlive()) {
                String marker;
                if (i == jobList.size() - 1)      marker = "+";
                else if (i == jobList.size() - 2)  marker = "-";
                else                               marker = " ";

                String cmdNoBg = j.command.endsWith(" &")
                    ? j.command.substring(0, j.command.length() - 2)
                    : j.command;
                String status = String.format("%-24s", "Done");
                System.out.print("[" + j.number + "]" + marker + "  " + status + cmdNoBg + "\n");
                System.out.flush();
                toRemove.add(j);
            }
        }

        jobList.removeAll(toRemove);
    }

    private static int nextJobNumber() {
        Set<Integer> used = new HashSet<>();
        for (Job j : jobList) used.add(j.number);
        int n = 1;
        while (used.contains(n)) n++;
        return n;
    }

    // Run a pipeline of 2+ commands
    private static void runPipeline(List<List<String>> segments) throws Exception {
        int n = segments.size();
        Process[] procs = new Process[n];

        // Extract last segment's redirections
        List<String> lastSeg = segments.get(n - 1);
        R lastR = extract(new ArrayList<>(lastSeg));

        Process prev = null;

        for (int i = 0; i < n; i++) {
            List<String> seg = segments.get(i);
            R r = extract(new ArrayList<>(seg));

            if (r.cmd.isEmpty()) continue;

            String exe = findExecutable(r.cmd.get(0));
            if (exe == null) {
                System.err.print(r.cmd.get(0) + ": command not found\n");
                return;
            }

            ProcessBuilder pb = new ProcessBuilder(new ArrayList<>(r.cmd));

            // stdin: inherit for first, pipe from prev for rest
            if (i == 0) {
                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            } else {
                // stdin comes from previous process's stdout via pipe (set below)
            }

            // stdout: pipe to next for all but last; last uses INHERIT or file
            if (i < n - 1) {
                pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
            } else {
                if (lastR.outFile != null) {
                    ensureDir(lastR.outFile);
                    pb.redirectOutput(lastR.appendOut
                        ? ProcessBuilder.Redirect.appendTo(new File(lastR.outFile))
                        : ProcessBuilder.Redirect.to(new File(lastR.outFile)));
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }
            }

            // stderr: always inherit (or redirect if specified on last segment)
            if (i == n - 1 && lastR.errFile != null) {
                ensureDir(lastR.errFile);
                pb.redirectError(lastR.appendErr
                    ? ProcessBuilder.Redirect.appendTo(new File(lastR.errFile))
                    : ProcessBuilder.Redirect.to(new File(lastR.errFile)));
            } else {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            Process p = pb.start();

            // Connect previous process's stdout to this process's stdin via thread
            if (prev != null) {
                final Process prevFinal = prev;
                final Process curFinal = p;
                Thread pipe = new Thread(() -> {
                    try {
                        InputStream in = prevFinal.getInputStream();
                        OutputStream out = curFinal.getOutputStream();
                        byte[] buf = new byte[4096];
                        int len;
                        while ((len = in.read(buf)) != -1) {
                            out.write(buf, 0, len);
                            out.flush();
                        }
                        out.close();
                    } catch (IOException e) {
                        // pipe broken, that's ok
                    }
                });
                pipe.setDaemon(true);
                pipe.start();
            }

            procs[i] = p;
            prev = p;
        }

        // Wait for last process to finish
        if (procs[n - 1] != null) procs[n - 1].waitFor();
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
            int jobNum = nextJobNumber();
            String cmdStr = String.join(" ", r.cmd) + " &";
            jobList.add(new Job(jobNum, p.pid(), cmdStr, p));
            System.out.println("[" + jobNum + "] " + p.pid());
            System.out.flush();
        } else {
            p.waitFor();
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            reapJobs();
            System.out.print("$ ");
            System.out.flush();

            if (!sc.hasNextLine()) break;
            String input = sc.nextLine();

            List<String> parts = parse(input);
            if (parts.isEmpty()) continue;

            // Check for pipeline
            if (parts.contains("|")) {
                List<List<String>> segments = splitPipe(parts);
                runPipeline(segments);
                continue;
            }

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

            if (c.equals("jobs")) {
                if (r.errFile != null) touchFile(r.errFile, r.appendErr);
                if (r.outFile != null) touchFile(r.outFile, r.appendOut);

                List<Job> toRemove = new ArrayList<>();

                for (int i = 0; i < jobList.size(); i++) {
                    Job j = jobList.get(i);
                    String marker;
                    if (i == jobList.size() - 1)      marker = "+";
                    else if (i == jobList.size() - 2)  marker = "-";
                    else                               marker = " ";

                    if (!j.process.isAlive()) {
                        String cmdNoBg = j.command.endsWith(" &")
                            ? j.command.substring(0, j.command.length() - 2)
                            : j.command;
                        String status = String.format("%-24s", "Done");
                        writeOutput(r, "[" + j.number + "]" + marker + "  " + status + cmdNoBg + "\n");
                        toRemove.add(j);
                    } else {
                        String status = String.format("%-24s", "Running");
                        writeOutput(r, "[" + j.number + "]" + marker + "  " + status + j.command + "\n");
                    }
                }

                jobList.removeAll(toRemove);
                continue;
            }

            runExternal(r);
        }

        sc.close();
    }
}