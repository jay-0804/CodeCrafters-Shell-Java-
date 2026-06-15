import java.io.File;
import java.io.IOException;
import java.util.Arrays;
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

    private static void runExternalCommand(String input)
            throws IOException, InterruptedException {

        List<String> commandParts = Arrays.asList(input.split(" "));

        String executablePath = findExecutable(commandParts.get(0));

        if (executablePath == null) {
            System.out.println(commandParts.get(0) + ": command not found");
            return;
        }

        commandParts.set(0, executablePath);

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

            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            }

            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

            if (input.startsWith("type ")) {

                String command = input.substring(5);

                if (command.equals("echo")
                        || command.equals("exit")
                        || command.equals("type")) {

                    System.out.println(command + " is a shell builtin");

                } else {

                    String executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(command + " is " + executable);
                    } else {
                        System.out.println(command + ": not found");
                    }
                }

                continue;
            }

            runExternalCommand(input);
        }

        scanner.close();
    }
}