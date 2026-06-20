import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;
import java.util.Set;

public class Main {
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            } 
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } 
            else if (input.startsWith("type ")) {
                String commandToCheck = input.substring(5).trim();
                
                // 1. Check if it's a shell builtin
                if (BUILTINS.contains(commandToCheck)) {
                    System.out.println(commandToCheck + " is a shell builtin");
                } else {
                    // 2. Search for the command in the PATH directories
                    String fullPath = getPathToExecutable(commandToCheck);
                    if (fullPath != null) {
                        System.out.println(commandToCheck + " is " + fullPath);
                    } else {
                        System.out.println(commandToCheck + ": not found");
                    }
                }
            } 
            else {
                System.out.println(input + ": command not found");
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
}