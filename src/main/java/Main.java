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

            List<String> tokens = parseCommandLine(input);
            if (tokens.isEmpty()) {
                continue;
            }
            
            // The first token is our command/executable name (quotes already stripped by parser)
            String command = tokens.get(0);

            if (command.equals("exit")) {
                break;
            } 
            else if (command.equals("echo")) {
                List<String> echoArgs = tokens.subList(1, tokens.size());
                System.out.println(String.join(" ", echoArgs));
            } 
            else if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }
            else if (command.equals("cd")) {
                if (tokens.size() > 1) {
                    String targetDir = tokens.get(1);
                    Path path;
                    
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
                if (tokens.size() > 1) {
                    String commandToCheck = tokens.get(1);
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
            } 
            else {
                // Pass the unquoted command name directly to find its path in the system
                String fullPath = getPathToExecutable(command);
                if (fullPath != null) {
                    ProcessBuilder pb = new ProcessBuilder(tokens);
                    pb.directory(new File(System.getProperty("user.dir")));
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor(); 
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }

    private static List<String> parseCommandLine(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean isEscaped = false; 
        boolean hasContent = false; 

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (isEscaped) {
                currentToken.append(c);
                hasContent = true;
                isEscaped = false;
            } else if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                    hasContent = true; 
                } else {
                    currentToken.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '\\') {
                    if (i + 1 < input.length()) {
                        char nextChar = input.charAt(i + 1);
                        if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                            currentToken.append(nextChar);
                            i++; 
                        } else {
                            currentToken.append(c); 
                        }
                    } else {
                        currentToken.append(c);
                    }
                    hasContent = true;
                } else if (c == '"') {
                    inDoubleQuotes = false;
                    hasContent = true; 
                } else {
                    currentToken.append(c);
                }
            } else {
                if (c == '\\') {
                    isEscaped = true;
                } else if (c == '\'') {
                    inSingleQuotes = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                } else if (Character.isWhitespace(c)) {
                    if (currentToken.length() > 0 || hasContent) {
                        tokens.add(currentToken.toString());
                        currentToken.setLength(0);
                        hasContent = false;
                    }
                } else {
                    currentToken.append(c);
                }
            }
        }

        if (currentToken.length() > 0 || hasContent) {
            tokens.add(currentToken.toString());
        }

        return tokens;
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