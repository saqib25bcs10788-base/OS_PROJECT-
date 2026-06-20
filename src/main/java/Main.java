import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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

            // Split by space (Note: Basic parsing for the challenge stages)
            String[] tokens = input.split(" ");
            List<String> argsList = new ArrayList<>(Arrays.asList(tokens));

            // Check for append redirection operators
            int redirectIdx = -1;
            for (int i = 0; i < argsList.size(); i++) {
                if (argsList.get(i).equals(">>") || argsList.get(i).equals("1>>")) {
                    redirectIdx = i;
                    break;
                }
            }

            if (redirectIdx != -1) {
                if (redirectIdx + 1 < argsList.size()) {
                    String filePath = argsList.get(redirectIdx + 1);
                    // Extract command arguments before the '>>' operator
                    List<String> cmdArgs = argsList.subList(0, redirectIdx);

                    // Ensure target directory exists if it's nested
                    File file = new File(filePath);
                    if (file.getParentFile() != null) {
                        file.getParentFile().mkdirs();
                    }

                    // Open FileOutputStream with append = true
                    try (FileOutputStream fos = new FileOutputStream(file, true);
                         PrintStream fileOut = new PrintStream(fos)) {
                        
                        executeCommand(cmdArgs, fileOut);
                    } catch (IOException e) {
                        System.err.println("Error writing to file: " + e.getMessage());
                    }
                }
                continue;
            }

            // Standard execution path without redirection
            executeCommand(argsList, System.out);
        }
        scanner.close();
    }

    private static void executeCommand(List<String> args, PrintStream outputStream) {
        if (args.isEmpty()) return;
        
        String command = args.get(0);

        if (command.equals("exit")) {
            System.exit(0);
        } else if (command.equals("echo")) {
            String result = String.join(" ", args.subList(1, args.size()));
            outputStream.println(result);
        } else if (command.equals("cat")) {
            for (int i = 1; i < args.size(); i++) {
                try {
                    String content = Files.readString(Paths.get(args.get(i)));
                    outputStream.print(content);
                } catch (IOException e) {
                    System.err.println("cat: " + args.get(i) + ": No such file or directory");
                }
            }
        } else if (command.equals("ls")) {
            String path = args.size() > 1 ? args.get(1) : ".";
            File dir = new File(path);
            if (dir.exists() && dir.isDirectory()) {
                String[] files = dir.list();
                if (files != null) {
                    Arrays.sort(files);
                    for (String file : files) {
                        outputStream.println(file);
                    }
                }
            } else {
                System.err.println("ls: " + path + ": No such file or directory");
            }
        } else {
            // Fallback for external system commands
            try {
                ProcessBuilder pb = new ProcessBuilder(args);
                Process process = pb.start();
                
                // Read from process output and pipe it out to our custom output stream
                try (Scanner procScanner = new Scanner(process.getInputStream())) {
                    while (procScanner.hasNextLine()) {
                        outputStream.println(procScanner.nextLine());
                    }
                }
                process.waitFor();
            } catch (IOException | InterruptedException e) {
                System.out.println(command + ": command not found");
            }
        }
    }
}