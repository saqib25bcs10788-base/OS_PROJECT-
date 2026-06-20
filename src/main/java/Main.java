import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type", "pwd", "cd", "jobs");

    private static class Job {
        int id;
        long pid;
        Process process;
        String commandString;
        char marker; 

        Job(int id, long pid, Process process, String commandString) {
            this.id = id;
            this.pid = pid;
            this.process = process;
            this.commandString = commandString;
            this.marker = ' ';
        }
    }

    private static final List<Job> jobTable = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            reapBeforePrompt();

            System.out.print("$ ");
            if (!scanner.hasNextLine()) {
                break;
            }
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            List<String> tokens = parseCommandLine(input);
            if (tokens.isEmpty()) {
                continue;
            }

            boolean isBackground = false;
            if (tokens.get(tokens.size() - 1).equals("&")) {
                isBackground = true;
                tokens.remove(tokens.size() - 1);
            }

            if (tokens.isEmpty()) {
                continue;
            }

            // Detect Pipeline Operator '|'
            int pipeIndex = -1;
            for (int i = 0; i < tokens.size(); i++) {
                if (tokens.get(i).equals("|")) {
                    pipeIndex = i;
                    break;
                }
            }

            if (pipeIndex != -1) {
                // Split tokens into left and right commands
                List<String> leftTokens = new ArrayList<>(tokens.subList(0, pipeIndex));
                List<String> rightTokens = new ArrayList<>(tokens.subList(pipeIndex + 1, tokens.size()));
                
                if (!leftTokens.isEmpty() && !rightTokens.isEmpty()) {
                    executePipeline(leftTokens, rightTokens);
                }
                continue;
            }

            // Fallthrough for single command processing logic
            String stdoutFile = null;
            String stderrFile = null;
            boolean isAppend = false;
            int redirectIndex = -1;

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    redirectIndex = i;
                    isAppend = false;
                    if (i + 1 < tokens.size()) {
                        stdoutFile = tokens.get(i + 1);
                    }
                    break;
                } else if (token.equals(">>") || token.equals("1>>")) {
                    redirectIndex = i;
                    isAppend = true;
                    if (i + 1 < tokens.size()) {
                        stdoutFile = tokens.get(i + 1);
                    }
                    break;
                } else if (token.equals("2>")) {
                    redirectIndex = i;
                    isAppend = false;
                    if (i + 1 < tokens.size()) {
                        stderrFile = tokens.get(i + 1);
                    }
                    break;
                } else if (token.equals("2>>")) {
                    redirectIndex = i;
                    isAppend = true;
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

            if (BUILTINS.contains(command)) {
                if (stdoutFile != null) {
                    File file = new File(stdoutFile);
                    if (file.getParentFile() != null) file.getParentFile().mkdirs();
                    fileOut = new PrintStream(new FileOutputStream(file, isAppend));
                    System.setOut(fileOut);
                }
                if (stderrFile != null) {
                    File file = new File(stderrFile);
                    if (file.getParentFile() != null) file.getParentFile().mkdirs();
                    fileErr = new PrintStream(new FileOutputStream(file, isAppend));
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
                else if (command.equals("jobs")) {
                    Iterator<Job> it = jobTable.iterator();
                    while (it.hasNext()) {
                        Job job = it.next();
                        boolean isAlive = true;
                        try {
                            job.process.exitValue();
                            isAlive = false; 
                        } catch (IllegalThreadStateException e) {
                            isAlive = true;
                        }

                        if (!isAlive) {
                            String mStr = (job.marker == ' ') ? " " : String.valueOf(job.marker);
                            System.out.printf("[%d]%s  Done                    %s%n", job.id, mStr, job.commandString);
                            it.remove(); 
                        } else {
                            String mStr = (job.marker == ' ') ? " " : String.valueOf(job.marker);
                            System.out.printf("[%d]%s  Running                 %s &%n", job.id, mStr, job.commandString);
                        }
                    }
                    updateJobMarkers();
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
                            if (isAppend) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                            } else {
                                pb.redirectOutput(file);
                            }
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        } else if (stderrFile != null) {
                            File file = new File(stderrFile);
                            if (file.getParentFile() != null) file.getParentFile().mkdirs();
                            if (isAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                            } else {
                                pb.redirectError(file);
                            }
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            if (isBackground) {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                                pb.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));
                            } else {
                                pb.inheritIO();
                            }
                        }
                        
                        Process process = pb.start();
                        
                        if (isBackground) {
                            int jobId = 1;
                            if (!jobTable.isEmpty()) {
                                int maxId = 0;
                                for (Job j : jobTable) {
                                    if (j.id > maxId) {
                                        maxId = j.id;
                                    }
                                }
                                jobId = maxId + 1;
                            }

                            long pid = process.toHandle().pid(); 
                            String reconstructedCmd = String.join(" ", commandTokens);
                            System.out.println("[" + jobId + "] " + pid);
                            jobTable.add(new Job(jobId, pid, process, reconstructedCmd));
                            updateJobMarkers();
                        } else {
                            process.waitFor(); 
                        }
                    } else {
                        System.err.println(command + ": command not found");
                    }
                }
            } finally {
                if (fileOut != null) {
                    fileOut.close();
                }
                if (fileErr != null) {
                    fileErr.close();
                }
                System.setOut(originalOut);
                System.setErr(originalErr);
            }
        }
    }

    /**
     * Executes pipelines natively using ProcessBuilder.startPipeline.
     */
    private static void executePipeline(List<String> cmd1, List<String> cmd2) throws Exception {
        String path1 = getPathToExecutable(cmd1.get(0));
        String path2 = getPathToExecutable(cmd2.get(0));
        
        if (path1 == null) {
            System.err.println(cmd1.get(0) + ": command not found");
            return;
        }
        if (path2 == null) {
            System.err.println(cmd2.get(0) + ": command not found");
            return;
        }

        ProcessBuilder pb1 = new ProcessBuilder(cmd1);
        ProcessBuilder pb2 = new ProcessBuilder(cmd2);

        pb1.directory(new File(System.getProperty("user.dir")));
        pb2.directory(new File(System.getProperty("user.dir")));

        // Configure streams: inherit terminal inputs/outputs across boundaries
        pb1.redirectInput(ProcessBuilder.Redirect.INHERIT);
        pb1.redirectError(ProcessBuilder.Redirect.INHERIT);
        pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        pb2.redirectError(ProcessBuilder.Redirect.INHERIT);

        List<ProcessBuilder> builders = List.of(pb1, pb2);
        List<Process> processes = ProcessBuilder.startPipeline(builders);

        // Wait completely for the terminal process chain to finish execution
        for (Process p : processes) {
            p.waitFor();
        }
    }

    private static void reapBeforePrompt() {
        Iterator<Job> it = jobTable.iterator();
        boolean changed = false;
        while (it.hasNext()) {
            Job job = it.next();
            boolean isAlive = true;
            try {
                job.process.exitValue();
                isAlive = false;
            } catch (IllegalThreadStateException e) {
                isAlive = true;
            }

            if (!isAlive) {
                String mStr = (job.marker == ' ') ? " " : String.valueOf(job.marker);
                System.out.printf("[%d]%s  Done                    %s%n", job.id, mStr, job.commandString);
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            updateJobMarkers();
        }
    }

    private static void updateJobMarkers() {
        for (Job job : jobTable) {
            job.marker = ' ';
        }
        int size = jobTable.size();
        if (size > 0) {
            jobTable.get(size - 1).marker = '+';
        }
        if (size > 1) {
            jobTable.get(size - 2).marker = '-';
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