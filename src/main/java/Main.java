import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] tokens = input.split(" +");
            String command = tokens[0];

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                String message = input.length() > 5 ? input.substring(5) : "";
                System.out.println(message);
            } else if (command.equals("type")) {
                String commandToCheck = input.substring(4).trim();
                if (BUILTINS.contains(commandToCheck)) {
                    System.out.println(commandToCheck + " is a shell builtin");
                } else {
                    String fullPath = getPathToExecutable(commandToCheck);
                    if (fullPath != null) {
                        System.out.println(commandToCheck + " is " + fullPath);
                    } else {
                        System.out.println(commandToCheck + ": not found");
                    }
                }
            } else {
                String executablePath = getPathToExecutable(command);
                if (executablePath != null) {
                    runExternalCommand(executablePath, tokens);
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    /**
     * Searches the system PATH for the given command.
     * Returns the full absolute path if found and executable, otherwise null.
     */
    private static String getPathToExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isEmpty()) {
            return null;
        }

        // Use File.pathSeparator to safely handle ':' on Linux/macOS and ';' on Windows
        String[] directories = pathEnv.split(File.pathSeparator);

        for (String directory : directories) {
            Path filePath = Path.of(directory, command);
            
            // Check if the file exists and is an executable program
            if (Files.exists(filePath) && Files.isExecutable(filePath)) {
                return filePath.toAbsolutePath().toString();
            }
        }

        return null;
    }

    private static void runExternalCommand(String executablePath, String[] tokens) throws IOException, InterruptedException {
        List<String> commandWithArgs = new ArrayList<>();
        commandWithArgs.add(executablePath);
        for (int i = 1; i < tokens.length; i++) {
            commandWithArgs.add(tokens[i]);
        }

        ProcessBuilder processBuilder = new ProcessBuilder(commandWithArgs);
        processBuilder.inheritIO();
        Process process = processBuilder.start();
        process.waitFor();
    }

    private static String[] getExecutableExtensions(String command) {
        String fileName = Path.of(command).getFileName().toString();
        if (fileName.contains(".") || !isWindows()) {
            return new String[]{""};
        }

        String pathext = System.getenv("PATHEXT");
        if (pathext == null || pathext.isEmpty()) {
            return new String[]{".exe", ".bat", ".cmd", ""};
        }

        String[] extensions = pathext.split(";");
        String[] result = new String[extensions.length + 1];
        System.arraycopy(extensions, 0, result, 0, extensions.length);
        result[result.length - 1] = "";
        return result;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }
}