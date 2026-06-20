import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type", "pwd", "cd");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] tokens = input.split("\\s+");
            String command = tokens[0];

            if (command.equals("exit")) {
                break;
            } 
            else if (command.equals("echo")) {
                System.out.println(input.substring(5));
            } 
            else if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }
            else if (command.equals("cd")) {
                if (tokens.length > 1) {
                    String targetDir = tokens[1];
                    Path path;
                    
                    // Handle the ~ home directory character shortcut
                    if (targetDir.equals("~")) {
                        String homeEnv = System.getenv("HOME");
                        path = Path.of(homeEnv);
                    } else if (targetDir.startsWith("~/")) {
                        String homeEnv = System.getenv("HOME");
                        path = Path.of(homeEnv, targetDir.substring(2));
                    } else if (targetDir.startsWith("/")) {
                        path = Path.of(targetDir);
                    } else {
                        path = Path.of(System.getProperty("user.dir"), targetDir);
                    }
                    
                    path = path.normalize();
                    
                    if (Files.exists(path) && Files.isDirectory(path)) {
                        System.setProperty("user.dir", path.toAbsolutePath().toString());
                    } else {
                        System.out.println("cd: " + targetDir + ": No such file or directory");
                    }
                }
            }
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
            else {
                String fullPath = getPathToExecutable(command);
                if (fullPath != null) {
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command); 
                    for (int i = 1; i < tokens.length; i++) {
                        commandList.add(tokens[i]);
                    }

                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.directory(new File(System.getProperty("user.dir")));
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