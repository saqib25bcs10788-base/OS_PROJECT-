import java.io.File;
import java.io.PrintStream;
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
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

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

            String stdoutFile = null;
            String stderrFile = null;
            int redirectIndex = -1;

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    redirectIndex = i;
                    if (i + 1 < tokens.size()) {
                        stdoutFile = tokens.get(i + 1);
                    }
                    break;
                } else if (token.equals("2>")) {
                    redirectIndex = i;
                    if (i + 1 < tokens.size()) {
                        stderrFile = tokens.get(i + 1);
                    }
                    break;
                }
            }

            List<String> commandTokens = tokens;
            if (redirectIndex != -1) {
                commandTokens = new ArrayList<>(tokens.subList(0, redirectIndex));
            }

            if (commandTokens.isEmpty()) {
                continue;
            }

            String command = commandTokens.get(0);

            PrintStream fileOut = null;
            PrintStream fileErr = null;

            // Safely open the file streams only for built-in operations
            if (BUILTINS.contains(command)) {
                if (stdoutFile != null) {
                    File file = new File(stdoutFile);
                    if (file.getParentFile() != null) file.getParentFile().mkdirs();
                    fileOut = new PrintStream(file);
                    System.setOut(fileOut);
                }
                if (stderrFile != null) {
                    File file = new File(stderrFile);
                    if (file.getParentFile() != null) file.getParentFile().mkdirs();
                    fileErr = new PrintStream(file);
                    System.setErr(fileErr);
                }
            }

            try {
                if (command.equals("exit")) {
                    break;
                } 
                else if (command.equals("echo")) {
                    List<String> echoArgs = commandTokens.subList(1, commandTokens.size());
                    System.out.println(String.join(" ", echoArgs));
                } 
                else if (command.equals("pwd")) {
                    System.out.println(System.getProperty("user.dir"));
                }
                else if (command.equals("cd")) {
                    if (commandTokens.size() > 1) {
                        String targetDir = commandTokens.get(1);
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
                            System.err.println("cd: " + targetDir + ": No such file or directory");
                        }
                    }
                }
                else if (command.equals("type")) {
                    if (commandTokens.size() > 1) {
                        String commandToCheck = commandTokens.get(1);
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
                    String fullPath = getPathToExecutable(command);
                    if (fullPath != null) {
                        ProcessBuilder pb = new ProcessBuilder(commandTokens);
                        pb.directory(new File(System.getProperty("user.dir")));
                        
                        if (stdoutFile != null) {
                            File file = new File(stdoutFile);
                            if (file.getParentFile() != null) file.getParentFile().mkdirs();
                            pb.redirectOutput(file);
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        } else if (stderrFile != null) {
                            File file = new File(stderrFile);
                            if (file.getParentFile() != null) file.getParentFile().mkdirs();
                            pb.redirectError(file);
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            pb.inheritIO();
                        }
                        
                        Process process = pb.start();
                        process.waitFor(); 
                    } else {
                        System.err.println(command + ": command not found");
                    }
                }
            } finally {
                // Explicitly close the specific file streams, leaving console streams alone!
                if (fileOut != null) {
                    fileOut.close();
                    System.setOut(originalOut);
                }
                if (fileErr != null) {
                    fileErr.close();
                    System.setErr(originalErr);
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