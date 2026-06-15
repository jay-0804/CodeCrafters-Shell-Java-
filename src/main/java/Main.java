import java.io.File;
import java.io.IOException;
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

        // Inside single quotes: everything literal
        if (inSingleQuotes) {

            if (ch == '\'') {
                inSingleQuotes = false;
            } else {
                current.append(ch);
            }

            continue;
        }

        // Inside double quotes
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

        // Outside quotes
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

    private static void runExternalCommand(List<String> commandParts)
            throws IOException, InterruptedException {

        String executablePath = findExecutable(commandParts.get(0));

        if (executablePath == null) {
            System.out.println(commandParts.get(0) + ": command not found");
            return;
        }


        ProcessBuilder processBuilder = new ProcessBuilder(commandParts);

        processBuilder.inheritIO();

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

            String command = parts.get(0);

            if (command.equals("exit")) {

                if (parts.size() > 1 && parts.get(1).equals("0")) {
                    break;
                }

                if (parts.size() == 1) {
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

                System.out.println(output);
                continue;
            }

            if (command.equals("type")) {

                if (parts.size() < 2) {
                    continue;
                }

                String target = parts.get(1);

                if (target.equals("echo")
                        || target.equals("exit")
                        || target.equals("type")) {

                    System.out.println(target + " is a shell builtin");

                } else {

                    String executable = findExecutable(target);

                    if (executable != null) {
                        System.out.println(target + " is " + executable);
                    } else {
                        System.out.println(target + ": not found");
                    }
                }

                continue;
            }

            runExternalCommand(parts);
        }

        scanner.close();
    }
}