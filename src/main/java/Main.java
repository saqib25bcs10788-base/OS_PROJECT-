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

            String[] tokens = input.split(" ");
            List<String> argsList = new ArrayList<>(Arrays.asList(tokens));

            // Track redirection operator configurations
            int redirectIdx = -1;
            boolean appendMode = false;
            boolean isStderr = false; // Flag to check if we are redirecting stderr (fd 2)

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
                        
                        // Pass streams explicitly depending on whether it's stdout or stderr redirection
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
            // External command routing with dual stream support
            try {
                ProcessBuilder pb = new ProcessBuilder(args);
                Process process = pb.start();
                
                // Read normal stdout
                try (Scanner procOut = new Scanner(process.getInputStream())) {
                    while (procOut.hasNextLine()) {
                        outStream.println(procOut.nextLine());
                    }
                }
                
                // Read error stream (stderr)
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