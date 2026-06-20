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
    private static File currentDir = new File(System.getProperty("user.dir"));
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "cd", "pwd", "jobs");
    private static int nextJobNumber = 1;

    private static class Job {
        int id;
        long pid;
        String command; // Stores command without the trailing '&'
        String status;
        Process process; // Kept to track when the background task terminates

        Job(int id, long pid, String command, String status, Process process) {
            this.id = id;
            this.pid = pid;
            this.command = command;
            this.status = status;
            this.process = process;
        }
    }
    private static final List<Job> backgroundJobs = new ArrayList<>();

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
                    if (!file.isAbsolute()) {
                        file = new File(currentDir, filePath);
                    }

                    if (file.getParentFile() != null) {
                        file.getParentFile().mkdirs();
                    }

                    try (FileOutputStream fos = new FileOutputStream(file, appendMode);
                         PrintStream fileOut = new PrintStream(fos)) {
                        
                        if (isStderr) {
                            executeCommand(cmdArgs, System.out, fileOut, true);
                        } else {
                            executeCommand(cmdArgs, fileOut, System.err, true);
                        }
                    } catch (IOException e) {
                        System.err.println("Error writing to file: " + e.getMessage());
                    }
                }
                continue;
            }

            executeCommand(argsList, System.out, System.err, false);
        }
        scanner.close();
    }

    private static List<String> parseArguments(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    currentToken.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                } else if (c == '\\' && i + 1 < input.length() && 
                          (input.charAt(i + 1) == '"' || input.charAt(i + 1) == '\\')) {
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

    private static void executeCommand(List<String> args, PrintStream outStream, PrintStream errStream, boolean isRedirected) {
        if (args.isEmpty()) return;

        // Detect if the command should run in the background
        boolean isBackground = false;
        if (args.get(args.size() - 1).equals("&")) {
            isBackground = true;
            args.remove(args.size() - 1);
        }

        // Capture a clean version of the command string without the trailing '&'
        String cleanCommandString = String.join(" ", args);

        if (args.isEmpty()) return;
        String command = args.get(0);

        if (command.equals("exit")) {
            System.exit(0);
        } else if (command.equals("echo")) {
            String result = String.join(" ", args.subList(1, args.size()));
            outStream.println(result);
        } else if (command.equals("pwd")) {
            try {
                outStream.println(currentDir.getCanonicalPath());
            } catch (IOException e) {
                outStream.println(currentDir.getAbsolutePath());
            }
        } else if (command.equals("jobs")) {
            // First pass: update statuses dynamically
            for (Job job : backgroundJobs) {
                if (job.status.equals("Running") && !job.process.isAlive()) {
                    job.status = "Done";
                }
            }

            int size = backgroundJobs.size();
            List<Job> toRemove = new ArrayList<>();

            // Second pass: output current states
            for (int i = 0; i < size; i++) {
                Job job = backgroundJobs.get(i);
                
                char marker = ' ';
                if (i == size - 1) {
                    marker = '+';
                } else if (i == size - 2) {
                    marker = '-';
                }

                String statusPadded = String.format("%-24s", job.status);
                
                // Add trailing ' &' conditionally depending on whether it's running
                String displayCmd = job.status.equals("Running") ? job.command + " &" : job.command;
                outStream.println("[" + job.id + "]" + marker + "  " + statusPadded + displayCmd);

                if (job.status.equals("Done")) {
                    toRemove.add(job);
                }
            }

            // Purge reaped jobs from our registry
            backgroundJobs.removeAll(toRemove);

        } else if (command.equals("type")) {
            if (args.size() > 1) {
                String targetCmd = args.get(1);
                if (BUILTINS.contains(targetCmd)) {
                    outStream.println(targetCmd + " is a shell builtin");
                } else {
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;
                    if (pathEnv != null) {
                        String[] paths = pathEnv.split(File.pathSeparator);
                        for (String p : paths) {
                            File file = new File(p, targetCmd);
                            if (file.exists() && file.canExecute()) {
                                outStream.println(targetCmd + " is " + file.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }
                    }
                    if (!found) {
                        outStream.println(targetCmd + ": not found");
                    }
                }
            }
        } else if (command.equals("cd")) {
            String path = args.size() > 1 ? args.get(1) : "~";
            if (path.equals("~")) {
                path = System.getenv("HOME");
            }

            File targetDir = new File(path);
            if (!targetDir.isAbsolute()) {
                targetDir = new File(currentDir, path);
            }

            try {
                targetDir = targetDir.getCanonicalFile();
                if (targetDir.exists() && targetDir.isDirectory()) {
                    currentDir = targetDir;
                } else {
                    errStream.println("cd: " + args.get(1) + ": No such file or directory");
                }
            } catch (IOException e) {
                errStream.println("cd: " + args.get(1) + ": No such file or directory");
            }
        } else if (command.equals("cat") && !isBackground && isRedirected) {
            for (int i = 1; i < args.size(); i++) {
                File targetFile = new File(args.get(i));
                if (!targetFile.isAbsolute()) {
                    targetFile = new File(currentDir, args.get(i));
                }
                try {
                    String content = Files.readString(targetFile.toPath());
                    outStream.print(content);
                } catch (IOException e) {
                    errStream.println("cat: " + args.get(i) + ": No such file or directory");
                }
            }
        } else if (command.equals("ls") && !isBackground && isRedirected) {
            String path = ".";
            for (int i = 1; i < args.size(); i++) {
                if (!args.get(i).startsWith("-")) {
                    path = args.get(i);
                    break;
                }
            }
            File dir = new File(path);
            if (!dir.isAbsolute()) {
                dir = new File(currentDir, path);
            }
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
            // System Executables Handler
            try {
                ProcessBuilder pb = new ProcessBuilder(args);
                pb.directory(currentDir);
                
                if (isRedirected) {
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
                } else {
                    pb.inheritIO();
                    Process process = pb.start();
                    
                    if (isBackground) {
                        long pid = process.pid();
                        System.out.println("[" + nextJobNumber + "] " + pid);
                        
                        // Pass reference to the 'process' itself to evaluate .isAlive() later
                        backgroundJobs.add(new Job(nextJobNumber, pid, cleanCommandString, "Running", process));
                        nextJobNumber++;
                    } else {
                        process.waitFor();
                    }
                }
            } catch (IOException | InterruptedException e) {
                outStream.println(command + ": command not found");
            }
        }
    }
}