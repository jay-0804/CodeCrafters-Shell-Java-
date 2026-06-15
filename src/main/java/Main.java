import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static String findExecutable(String command) {

        String path = System.getenv("PATH");

        if (path == null) {
            return null;
        }

        String[] directories = path.split(File.pathSeparator);

        for (String dir : directories) {

            File file = new File(dir, command);

            if (file.exists() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }

    private static List<String> parseCommand(String input) {

        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {

            char ch = input.charAt(i);

            if (inSingleQuotes) {

                if (ch == '\'') {
                    inSingleQuotes = false;
                } else {
                    current.append(ch);
                }

                continue;
            }

            if (inDoubleQuotes) {

                if (ch == '"') {
                    inDoubleQuotes = false;
                    continue;
                }

                if (ch == '\\' && i + 1 < input.length()) {

                    char next = input.charAt(i + 1);

                    if (next == '\\'
                            || next == '"'
                            || next == '$'
                            || next == '`') {

                        current.append(next);
                        i++;
                        continue;
                    }
                }

                current.append(ch);
                continue;
            }

            if (ch == '\'') {
                inSingleQuotes = true;
                continue;
            }

            if (ch == '"') {
                inDoubleQuotes = true;
                continue;
            }

            if (ch == '\\') {

                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }

                continue;
            }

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

    private static void runExternalCommand(
            List<String> commandParts,
            String outputFile,
            String errorFile,
            boolean appendOutput,
            boolean appendError)
            throws IOException, InterruptedException {

        String executablePath = findExecutable(commandParts.get(0));

        if (executablePath == null) {

            String errorMessage =
                    commandParts.get(0) + ": command not found";

            if (errorFile != null) {

                try (PrintStream ps =
                             new PrintStream(
                                     new FileOutputStream(
                                             errorFile,
                                             appendError))) {

                    ps.println(errorMessage);
                }

            } else {
                System.out.println(errorMessage);
            }

            return;
        }

        ProcessBuilder processBuilder =
                new ProcessBuilder(commandParts);

        if (outputFile != null) {

            if (appendOutput) {
                processBuilder.redirectOutput(
                        ProcessBuilder.Redirect.appendTo(
                                new File(outputFile)));
            } else {
                processBuilder.redirectOutput(
                        new File(outputFile));
            }

        } else {
            processBuilder.redirectOutput(
                    ProcessBuilder.Redirect.INHERIT);
        }

        if (errorFile != null) {

            if (appendError) {
                processBuilder.redirectError(
                        ProcessBuilder.Redirect.appendTo(
                                new File(errorFile)));
            } else {
                processBuilder.redirectError(
                        new File(errorFile));
            }

        } else {
            processBuilder.redirectError(
                    ProcessBuilder.Redirect.INHERIT);
        }

        Process process = processBuilder.start();
        process.waitFor();
    }

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {

            System.out.print("$ ");

            String input = scanner.nextLine();

            List<String> parts = parseCommand(input);

            if (parts.isEmpty()) {
                continue;
            }

            String outputFile = null;
            String errorFile = null;

            boolean appendOutput = false;
            boolean appendError = false;

            for (int i = 0; i < parts.size(); i++) {

                String token = parts.get(i);

                if (token.equals(">") || token.equals("1>")) {

                    if (i + 1 < parts.size()) {
                        outputFile = parts.get(i + 1);
                        appendOutput = false;
                    }

                    parts = new ArrayList<>(parts.subList(0, i));
                    break;
                }

                if (token.equals(">>") || token.equals("1>>")) {

                    if (i + 1 < parts.size()) {
                        outputFile = parts.get(i + 1);
                        appendOutput = true;
                    }

                    parts = new ArrayList<>(parts.subList(0, i));
                    break;
                }

                if (token.equals("2>")) {

                    if (i + 1 < parts.size()) {
                        errorFile = parts.get(i + 1);
                        appendError = false;
                    }

                    parts = new ArrayList<>(parts.subList(0, i));
                    break;
                }

                if (token.equals("2>>")) {

                    if (i + 1 < parts.size()) {
                        errorFile = parts.get(i + 1);
                        appendError = true;
                    }

                    parts = new ArrayList<>(parts.subList(0, i));
                    break;
                }
            }

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {

                if (parts.size() == 1
                        || (parts.size() > 1
                        && parts.get(1).equals("0"))) {
                    break;
                }
            }

            if (command.equals("echo")) {

                StringBuilder output = new StringBuilder();

                for (int i = 1; i < parts.size(); i++) {

                    if (i > 1) {
                        output.append(" ");
                    }

                    output.append(parts.get(i));
                }

                if (outputFile != null) {

                    try (PrintStream ps =
                                 new PrintStream(
                                         new FileOutputStream(
                                                 outputFile,
                                                 appendOutput))) {

                        ps.println(output);
                    }

                } else {
                    System.out.println(output);
                }

                if (errorFile != null) {
                    new FileOutputStream(
                            errorFile,
                            appendError).close();
                }

                continue;
            }

            if (command.equals("type")) {

                if (parts.size() < 2) {
                    continue;
                }

                String target = parts.get(1);
                String result;

                if (target.equals("echo")
                        || target.equals("exit")
                        || target.equals("type")) {

                    result = target + " is a shell builtin";

                } else {

                    String executable = findExecutable(target);

                    if (executable != null) {
                        result = target + " is " + executable;
                    } else {
                        result = target + ": not found";
                    }
                }

                if (outputFile != null) {

                    try (PrintStream ps =
                                 new PrintStream(
                                         new FileOutputStream(
                                                 outputFile,
                                                 appendOutput))) {

                        ps.println(result);
                    }

                } else {
                    System.out.println(result);
                }

                if (errorFile != null) {
                    new FileOutputStream(
                            errorFile,
                            appendError).close();
                }

                continue;
            }

            runExternalCommand(
                    parts,
                    outputFile,
                    errorFile,
                    appendOutput,
                    appendError);
        }

        scanner.close();
    }
}