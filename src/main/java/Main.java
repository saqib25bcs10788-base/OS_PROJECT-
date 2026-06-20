import java.io.File;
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

            // Split the input line by spaces to separate the command from arguments
            String[] tokens = input.split("\\s+");
            String command = tokens[0];

            // Handle exit builtin
            if (command.equals("exit")) {
                break;
            } 
            // Handle echo builtin
            else if (command.equals("echo")) {
                System.out.println(input.substring(5));
            } 
            // Handle type builtin
            else if (command.equals("type")) {
                String commandToCheck = tokens[1];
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
            } 
            // Handle external commands or invalid commands
            else {
                String fullPath = getPathToExecutable(command);
                if (fullPath != null) {
                    // Reconstruct the command arguments to pass to the external program
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command); // Use the simple command name so Arg #0 matches perfectly
                    for (int i = 1; i < tokens.length; i++) {
                        commandList.add(tokens[i]);
                    }

                    // Start the process and inherit I/O so its output goes directly to your console
                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor(); 
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    private static String getPathToExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isEmpty()) {
            return null;
        }

        String[] directories = pathEnv.split(File.pathSeparator);
        for (String directory : directories) {
            Path filePath = Path.of(directory, command);
            if (Files.exists(filePath) && Files.isExecutable(filePath)) {
                return filePath.toAbsolutePath().toString();
            }
        }
        return null;
    }
}