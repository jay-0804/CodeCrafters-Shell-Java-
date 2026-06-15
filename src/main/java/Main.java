import java.io.*;
import java.util.*;

public class Main {

    // ---------- PATH EXECUTION ----------
    private static String findExecutable(String command) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        String[] dirs = path.split(File.pathSeparator);

        for (String dir : dirs) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    // ---------- PARSER ----------
    private static List<String> parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            // single quotes
            if (inSingle) {
                if (ch == '\'') inSingle = false;
                else cur.append(ch);
                continue;
            }

            // double quotes
            if (inDouble) {
                if (ch == '"') {
                    inDouble = false;
                    continue;
                }

                if (ch == '\\' && i + 1 < input.length()) {
                    char n = input.charAt(i + 1);
                    if (n == '"' || n == '\\' || n == '$' || n == '`') {
                        cur.append(n);
                        i++;
                        continue;
                    }
                }

                cur.append(ch);
                continue;
            }

            if (ch == '\'') {
                inSingle = true;
                continue;
            }

            if (ch == '"') {
                inDouble = true;
                continue;
            }

            if (ch == '\\' && i + 1 < input.length()) {
                cur.append(input.charAt(i + 1));
                i++;
                continue;
            }

            if (Character.isWhitespace(ch)) {
                if (cur.length() > 0) {
                    tokens.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(ch);
        }

        if (cur.length() > 0) tokens.add(cur.toString());

        return tokens;
    }

    // ---------- MAIN ----------
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();

            List<String> parts = parseCommand(input);
            if (parts.isEmpty()) continue;

            // ---------- REDIRECTION PARSING ----------
            String outFile = null;
            String errFile = null;
            boolean appendOut = false;
            boolean appendErr = false;

            List<String> cmd = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                String t = parts.get(i);

                if (t.equals(">") || t.equals("1>")) {
                    outFile = parts.get(++i);
                    appendOut = false;
                }
                else if (t.equals(">>") || t.equals("1>>")) {
                    outFile = parts.get(++i);
                    appendOut = true;
                }
                else if (t.equals("2>")) {
                    errFile = parts.get(++i);
                    appendErr = false;
                }
                else if (t.equals("2>>")) {
                    errFile = parts.get(++i);
                    appendErr = true;
                }
                else {
                    cmd.add(t);
                }
            }

            if (cmd.isEmpty()) continue;

            String command = cmd.get(0);

            // ---------- EXIT ----------
            if (command.equals("exit")) {
                break;
            }

            // ---------- ECHO ----------
            if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();

                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }

                writeOutput(sb.toString(), outFile, appendOut);
                continue;
            }

            // ---------- TYPE ----------
            if (command.equals("type")) {
                String target = cmd.size() > 1 ? cmd.get(1) : "";
                String result;

                if (target.equals("echo") ||
                    target.equals("exit") ||
                    target.equals("type") ||
                    target.equals("jobs")) {

                    result = target + " is a shell builtin";

                } else {
                    String exe = findExecutable(target);
                    result = (exe != null)
                            ? target + " is " + exe
                            : target + ": not found";
                }

                writeOutput(result, outFile, appendOut);
                continue;
            }

            // ---------- JOBS (BUILTIN) ----------
            if (command.equals("jobs")) {
                continue;
            }

            // ---------- EXTERNAL COMMAND ----------
            runExternal(cmd, outFile, errFile, appendOut, appendErr);
        }

        sc.close();
    }

    // ---------- OUTPUT HELPER ----------
    private static void writeOutput(String text, String file, boolean append) throws Exception {
        if (file != null) {
            try (PrintStream ps = new PrintStream(new FileOutputStream(file, append))) {
                ps.println(text);
            }
        } else {
            System.out.println(text);
        }
    }

    // ---------- EXECUTION ----------
    private static void runExternal(
            List<String> cmd,
            String outFile,
            String errFile,
            boolean appendOut,
            boolean appendErr
    ) throws Exception {

        String exe = findExecutable(cmd.get(0));

        if (exe == null) {
            String msg = cmd.get(0) + ": command not found";

            if (errFile != null) {
                try (PrintStream ps = new PrintStream(new FileOutputStream(errFile, appendErr))) {
                    ps.println(msg);
                }
            } else {
                System.out.println(msg);
            }
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);

        // stdout
        if (outFile != null) {
            if (appendOut)
                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(outFile)));
            else
                pb.redirectOutput(new File(outFile));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        // stderr
        if (errFile != null) {
            if (appendErr)
                pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(errFile)));
            else
                pb.redirectError(new File(errFile));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();
        p.waitFor();
    }
}