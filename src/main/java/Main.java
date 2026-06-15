import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    // ---------- PATH EXEC SEARCH ----------
    private static String findExecutable(String command) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        String[] directories = path.split(File.pathSeparator);

        for (String dir : directories) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    // ---------- TOKENIZER (quotes + backslashes) ----------
    private static List<String> parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            // single quotes: literal everything
            if (inSingle) {
                if (ch == '\'') inSingle = false;
                else current.append(ch);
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
                        current.append(n);
                        i++;
                        continue;
                    }
                }

                current.append(ch);
                continue;
            }

            // start quotes
            if (ch == '\'') {
                inSingle = true;
                continue;
            }
            if (ch == '"') {
                inDouble = true;
                continue;
            }

            // escape outside quotes
            if (ch == '\\' && i + 1 < input.length()) {
                current.append(input.charAt(i + 1));
                i++;
                continue;
            }

            // whitespace split
            if (Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }

            current.append(ch);
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    // ---------- REDIRECTION PARSER ----------
    private static class Redirection {
        String outFile = null;
        String errFile = null;
        boolean appendOut = false;
        boolean appendErr = false;
    }

    private static Redirection parseRedirection(List<String> parts) {
        Redirection r = new Redirection();
        List<String> cmd = new ArrayList<>();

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
                    cmd.add(t);
            }
        }

        r.cmd = cmd;
        return r;
    }

    // attach command list to object
    private static class RedirectionExtended extends Redirection {
        List<String> cmd;
    }

    private static RedirectionExtended parse(List<String> parts) {
        RedirectionExtended r = new RedirectionExtended();
        List<String> cmd = new ArrayList<>();

        for (int i = 0; i < parts.size(); i++) {
            String t = parts.get(i);

            if (t.equals(">") || t.equals("1>")) {
                r.outFile = parts.get(++i);
                r.appendOut = false;
            } else if (t.equals(">>") || t.equals("1>>")) {
                r.outFile = parts.get(++i);
                r.appendOut = true;
            } else if (t.equals("2>")) {
                r.errFile = parts.get(++i);
                r.appendErr = false;
            } else if (t.equals("2>>")) {
                r.errFile = parts.get(++i);
                r.appendErr = true;
            } else {
                cmd.add(t);
            }
        }

        r.cmd = cmd;
        return r;
    }

    // ---------- EXECUTION ----------
    private static void runExternal(List<String> cmd,
                                    Redirection r) throws Exception {

        if (cmd.isEmpty()) return;

        String exec = cmd.get(0);

        if (findExecutable(exec) == null) {
            String msg = exec + ": command not found";

            if (r.errFile != null) {
                try (PrintStream ps = new PrintStream(
                        new FileOutputStream(r.errFile, r.appendErr))) {
                    ps.println(msg);
                }
            } else {
                System.out.println(msg);
            }
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);

        if (r.outFile != null) {
            pb.redirectOutput(r.appendOut
                    ? ProcessBuilder.Redirect.appendTo(new File(r.outFile))
                    : new File(r.outFile));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (r.errFile != null) {
            pb.redirectError(r.appendErr
                    ? ProcessBuilder.Redirect.appendTo(new File(r.errFile))
                    : new File(r.errFile));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();
        p.waitFor();
    }

    // ---------- MAIN ----------
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = sc.nextLine();
            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) continue;

            Redirection r = parse(parts);
            List<String> cmd = r.cmd;

            if (cmd.isEmpty()) continue;

            String command = cmd.get(0);

            // EXIT
            if (command.equals("exit")) {
                break;
            }

            // ECHO
            if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();

                for (int i = 1; i < cmd.size(); i++) {
                    if (i > 1) sb.append(" ");
                    sb.append(cmd.get(i));
                }

                String out = sb.toString();

                if (r.outFile != null) {
                    try (PrintStream ps = new PrintStream(
                            new FileOutputStream(r.outFile, r.appendOut))) {
                        ps.println(out);
                    }
                } else {
                    System.out.println(out);
                }

                continue;
            }

            // TYPE
            if (command.equals("type")) {
                if (cmd.size() < 2) continue;

                String target = cmd.get(1);
                String result;

                if (target.equals("echo")
                        || target.equals("exit")
                        || target.equals("type")
                        || target.equals("jobs")) {
                    result = target + " is a shell builtin";
                } else {
                    String exe = findExecutable(target);
                    result = (exe != null)
                            ? target + " is " + exe
                            : target + ": not found";
                }

                if (r.outFile != null) {
                    try (PrintStream ps = new PrintStream(
                            new FileOutputStream(r.outFile, r.appendOut))) {
                        ps.println(result);
                    }
                } else {
                    System.out.println(result);
                }

                continue;
            }

            // JOBS BUILTIN (required for your test)
            if (command.equals("jobs")) {
                continue;
            }

            // external program
            runExternal(cmd, r);
        }

        sc.close();
    }
}