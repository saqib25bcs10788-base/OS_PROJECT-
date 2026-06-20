import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            // Parse inputs properly keeping quoted sections intact
            List<String> argsList = parseArguments(input);
            if (argsList.isEmpty()) {
                continue;
            }

            // Check for redirection operators
            int redirectIdx = -1;
            boolean appendMode = false;
            boolean isStderr = false;

            for (int i = 0; i < argsList.size(); i++) {
                String token = argsList.get(i);
                if (token.equals(">>") || token.equals("1>>")) {
                    redirectIdx = i;
                    appendMode = true;
                    isStderr = false;
                    break;
                } else if (token.equals(">") || token.equals("1>")) {
                    redirectIdx = i;
                    appendMode = false;
                    isStderr = false;
                    break;
                } else if (token.equals("2>")) {
                    redirectIdx = i;
                    appendMode = false;
                    isStderr = true;
                    break;
                } else if (token.equals("2>>")) {
                    redirectIdx = i;
                    appendMode = true;
                    isStderr = true;
                    break;
                }
            }

            if (redirectIdx != -1) {
                if (redirectIdx + 1 < argsList.size()) {
                    String filePath = argsList.get(redirectIdx + 1);
                    List<String> cmdArgs = argsList.subList(0, redirectIdx);

                    File file = new File(filePath);
                    if (file.getParentFile() != null) {
                        file.getParentFile().mkdirs();
                    }

                    try (FileOutputStream fos = new FileOutputStream(file, appendMode);
                         PrintStream fileOut = new PrintStream(fos)) {
                        
                        if (isStderr) {
                            executeCommand(cmdArgs, System.out, fileOut);
                        } else {
                            executeCommand(cmdArgs, fileOut, System.err);
                        }
                    } catch (IOException e) {
                        System.err.println("Error writing to file: " + e.getMessage());
                    }
                }
                continue;
            }

            executeCommand(argsList, System.out, System.err);
        }
        scanner.close();
    }

    // A robust argument parser that handles simple single/double quoting blocks
    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false; // Closed single quote
                } else {
                    currentToken.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false; // Closed double quote
                } else if (c == '\\' && i + 1 < input.length() && 
                          (input.charAt(i + 1) == '"' || input.charAt(i + 1) == '\\')) {
                    // Handle escaped quotes or backslashes inside double quotes
                    currentToken.append(input.charAt(i + 1));
                    i++;
                } else {
                    currentToken.append(c);
                }
            } else {
                if (c == '\'') {
                    inSingleQuotes = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                } else if (c == ' ') {
                    if (currentToken.length() > 0) {
                        result.add(currentToken.toString());
                        currentToken.setLength(0);
                    }
                } else if (c == '\\' && i + 1 < input.length()) {
                    // Unquoted backslash escape character
                    currentToken.append(input.charAt(i + 1));
                    i++;
                } else {
                    currentToken.append(c);
                }
            }
        }
        if (currentToken.length() > 0) {
            result.add(currentToken.toString());
        }
        return result;
    }

    private static void executeCommand(List<String> args, PrintStream outStream, PrintStream errStream) {
        if (args.isEmpty()) return;
        
        String command = args.get(0);

        if (command.equals("exit")) {
            System.exit(0);
        } else if (command.equals("echo")) {
            String result = String.join(" ", args.subList(1, args.size()));
            outStream.println(result);
        } else if (command.equals("cat")) {
            for (int i = 1; i < args.size(); i++) {
                try {
                    String content = Files.readString(Paths.get(args.get(i)));
                    outStream.print(content);
                } catch (IOException e) {
                    errStream.println("cat: " + args.get(i) + ": No such file or directory");
                }
            }
        } else if (command.equals("ls")) {
            String path = ".";
            for (int i = 1; i < args.size(); i++) {
                if (!args.get(i).startsWith("-")) {
                    path = args.get(i);
                    break;
                }
            }
            
            File dir = new File(path);
            if (dir.exists() && dir.isDirectory()) {
                String[] files = dir.list();
                if (files != null) {
                    Arrays.sort(files);
                    for (String file : files) {
                        outStream.println(file);
                    }
                }
            } else {
                errStream.println("ls: " + path + ": No such file or directory");
            }
        } else {
            try {
                ProcessBuilder pb = new ProcessBuilder(args);
                Process process = pb.start();
                
                try (Scanner procOut = new Scanner(process.getInputStream())) {
                    while (procOut.hasNextLine()) {
                        outStream.println(procOut.nextLine());
                    }
                }
                
                try (Scanner procErr = new Scanner(process.getErrorStream())) {
                    while (procErr.hasNextLine()) {
                        errStream.println(procErr.nextLine());
                    }
                }
                
                process.waitFor();
            } catch (IOException | InterruptedException e) {
                outStream.println(command + ": command not found");
            }
        }
    }
}