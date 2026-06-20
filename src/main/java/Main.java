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
        String command; 
        String status;
        Process process; 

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
            checkAndReapBackgroundJobs(System.out);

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

    private static void checkAndReapBackgroundJobs(PrintStream outStream) {
        for (Job job : backgroundJobs) {
            if (job.status.equals("Running") && !job.process.isAlive()) {
                job.status = "Done";
            }
        }

        int size = backgroundJobs.size();
        List<Job> toRemove = new ArrayList<>();

        for (int i = 0; i < size; i++) {
            Job job = backgroundJobs.get(i);

            if (job.status.equals("Done")) {
                char marker = ' ';
                if (i == size - 1) {
                    marker = '+';
                } else if (i == size - 2) {
                    marker = '-';
                }

                String statusPadded = String.format("%-24s", job.status);
                outStream.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command);
                toRemove.add(job);
            }
        }

        backgroundJobs.removeAll(toRemove);
    }

    private static void executeCommand(List<String> args, PrintStream outStream, PrintStream errStream, boolean isRedirected) {
        if (args.isEmpty()) return;

        boolean isBackground = false;
        if (args.get(args.size() - 1).equals("&")) {
            isBackground = true;
            args.remove(args.size() - 1);
        }

        String cleanCommandString = String.join(" ", args);

        if (args.isEmpty()) return;
        String command = args.get(0);

        if (command.equals("exit")) {
            System.exit(0);
        } else if (command.equals("echo")) {
            List<String> echoArgs = args.subList(1, args.size());
            outStream.println(String.join(" ", echoArgs));
        } else if (command.equals("pwd")) {
            outStream.println(currentDir.getAbsolutePath());
        } else if (command.equals("cd")) {
            String path = args.size() > 1 ? args.get(1) : System.getProperty("user.home");
            if (path.equals("~")) {
                path = System.getProperty("user.home");
            }
            File targetDir = new File(path);
            if (!targetDir.isAbsolute()) {
                targetDir = new File(currentDir, path);
            }
            if (targetDir.exists() && targetDir.isDirectory()) {
                try {
                    currentDir = targetDir.getCanonicalFile();
                } catch (IOException e) {
                    currentDir = targetDir.getAbsoluteFile();
                }
            } else {
                errStream.println("cd: " + path + ": No such file or directory");
            }
        } else if (command.equals("type")) {
            if (args.size() < 2) {
                errStream.println("type: missing operand");
                return;
            }
            String target = args.get(1);
            if (BUILTINS.contains(target)) {
                outStream.println(target + " is a shell builtin");
            } else {
                String pathEnv = System.getenv("PATH");
                boolean found = false;
                if (pathEnv != null) {
                    String[] paths = pathEnv.split(File.pathSeparator);
                    for (String p : paths) {
                        File exec = new File(p, target);
                        if (exec.exists() && exec.canExecute()) {
                            outStream.println(target + " is " + exec.getAbsolutePath());
                            found = true;
                            break;
                        }
                    }
                }
                if (!found) {
                    errStream.println(target + ": not found");
                }
            }
        } else if (command.equals("jobs")) {
            for (Job job : backgroundJobs) {
                if (job.status.equals("Running") && !job.process.isAlive()) {
                    job.status = "Done";
                }
            }

            int size = backgroundJobs.size();
            List<Job> toRemove = new ArrayList<>();

            for (int i = 0; i < size; i++) {
                Job job = backgroundJobs.get(i);
                
                char marker = ' ';
                if (i == size - 1) {
                    marker = '+';
                } else if (i == size - 2) {
                    marker = '-';
                }

                if (job.status.equals("Done")) {
                    String statusPadded = String.format("%-24s", job.status);
                    outStream.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command);
                    toRemove.add(job);
                } else {
                    String statusPadded = String.format("%-24s", job.status + " ");
                    outStream.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command + " &");
                }
            }

            backgroundJobs.removeAll(toRemove);
        } else {
            String pathEnv = System.getenv("PATH");
            String fullPath = null;
            if (pathEnv != null) {
                String[] paths = pathEnv.split(File.pathSeparator);
                for (String p : paths) {
                    File exec = new File(p, command);
                    if (exec.exists() && exec.canExecute()) {
                        fullPath = exec.getAbsolutePath();
                        break;
                    }
                }
            }

            if (fullPath == null) {
                errStream.println(command + ": command not found");
                return;
            }

            try {
                List<String> execArgs = new ArrayList<>();
                execArgs.add(fullPath);
                execArgs.addAll(args.subList(1, args.size()));

                ProcessBuilder pb = new ProcessBuilder(execArgs);
                pb.directory(currentDir);

                if (!isRedirected) {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else {
                    if (errStream == System.err) {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    if (outStream == System.out) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                }

                Process process = pb.start();

                if (isRedirected) {
                    final Process p = process;
                    final PrintStream targetOut = outStream;
                    final PrintStream targetErr = errStream;

                    if (targetOut != System.out) {
                        new Thread(() -> {
                            try (var is = p.getInputStream()) {
                                is.transferTo(targetOut);
                            } catch (IOException ignored) {}
                        }).start();
                    }

                    if (targetErr != System.err) {
                        new Thread(() -> {
                            try (var es = p.getErrorStream()) {
                                es.transferTo(targetErr);
                            } catch (IOException ignored) {}
                        }).start();
                    }
                }

                if (isBackground) {
                    long pid = process.pid();
                    Job newJob = new Job(nextJobNumber++, pid, cleanCommandString, "Running", process);
                    backgroundJobs.add(newJob);

                    outStream.println("[" + newJob.id + "] " + newJob.pid);
                } else {
                    process.waitFor();
                }

            } catch (Exception e) {
                errStream.println("Error executing command: " + e.getMessage());
            }
        }
    }
}