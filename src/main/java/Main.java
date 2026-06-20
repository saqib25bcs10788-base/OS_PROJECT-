import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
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

            System.setOut(originalOut);
            System.setErr(originalErr);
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

            // Detect Multi-stage Pipelines
            List<List<String>> pipelineCommands = new ArrayList<>();
            List<String> currentCommandTokens = new ArrayList<>();
            for (String token : tokens) {
                if (token.equals("|")) {
                    if (!currentCommandTokens.isEmpty()) {
                        pipelineCommands.add(currentCommandTokens);
                        currentCommandTokens = new ArrayList<>();
                    }
                } else {
                    currentCommandTokens.add(token);
                }
            }
            if (!currentCommandTokens.isEmpty()) {
                pipelineCommands.add(currentCommandTokens);
            }

            if (pipelineCommands.size() > 1) {
                executeMultiStagePipeline(pipelineCommands, originalOut, originalErr);
                continue;
            }

            // Single command processing branch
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

            executeSingleCommand(commandTokens, stdoutFile, stderrFile, isAppend, isBackground, originalOut, originalErr, null, null);
        }
    }

    private static void executeSingleCommand(List<String> commandTokens, String stdoutFile, String stderrFile, 
                                            boolean isAppend, boolean isBackground, PrintStream originalOut, 
                                            PrintStream originalErr, InputStream pipelineIn, OutputStream pipelineOut) throws Exception {
        String command = commandTokens.get(0);
        PrintStream fileOut = null;
        PrintStream fileErr = null;

        if (BUILTINS.contains(command)) {
            if (stdoutFile != null) {
                File file = new File(stdoutFile);
                if (file.getParentFile() != null) file.getParentFile().mkdirs();
                fileOut = new PrintStream(new FileOutputStream(file, isAppend));
                System.setOut(fileOut);
            } else if (pipelineOut != null) {
                System.setOut(new PrintStream(pipelineOut));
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
                System.exit(0);
            } 
            else if (command.equals("echo")) {
                List<String> echoArgs = commandTokens.subList(1, commandTokens.size());
                System.out.println(String.join(" ", echoArgs));
            } 
            else if (command.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }
            else if (command.equals("jobs")) {
                runJobsBuiltin();
            }
            else if (command.equals("cd")) {
                runCdBuiltin(commandTokens);
            }
            else if (command.equals("type")) {
                runTypeBuiltin(commandTokens);
            } 
            else {
                String fullPath = getPathToExecutable(command);
                if (fullPath != null) {
                    ProcessBuilder pb = new ProcessBuilder(commandTokens);
                    pb.directory(new File(System.getProperty("user.dir")));
                    
                    if (stdoutFile != null) {
                        File file = new File(stdoutFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb.redirectOutput(isAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else if (pipelineOut == null) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    if (stderrFile != null) {
                        File file = new File(stderrFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb.redirectError(isAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (pipelineIn == null) {
                        if (isBackground) {
                            pb.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));
                        } else {
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        }
                    }
                    
                    Process process = pb.start();

                    List<Thread> pumpThreads = new ArrayList<>();

                    if (pipelineIn != null) {
                        Thread pumpInput = new Thread(() -> {
                            try (OutputStream os = process.getOutputStream()) {
                                byte[] buffer = new byte[1024];
                                int read;
                                while ((read = pipelineIn.read(buffer)) != -1) {
                                    os.write(buffer, 0, read);
                                    os.flush();
                                }
                            } catch (Exception ignored) {}
                        });
                        pumpInput.start();
                        pumpThreads.add(pumpInput);
                    }
                    
                    if (pipelineOut != null) {
                        Thread pumpOutput = new Thread(() -> {
                            try (InputStream is = process.getInputStream(); OutputStream os = pipelineOut) {
                                byte[] buffer = new byte[1024];
                                int read;
                                while ((read = is.read(buffer)) != -1) {
                                    os.write(buffer, 0, read);
                                    os.flush();
                                }
                            } catch (Exception ignored) {}
                        });
                        pumpOutput.start();
                        pumpThreads.add(pumpOutput);
                    }
                    
                    if (isBackground) {
                        int jobId = 1;
                        if (!jobTable.isEmpty()) {
                            int maxId = 0;
                            for (Job j : jobTable) {
                                if (j.id > maxId) maxId = j.id;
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
                        for (Thread t : pumpThreads) {
                            t.join(200); 
                        }
                    }
                } else {
                    System.err.println(command + ": command not found");
                }
            }
        } finally {
            if (fileOut != null) fileOut.close();
            if (fileErr != null) fileErr.close();
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    /**
     * Executes arbitrary N-stage pipelines sequentially connecting internal stream pairs.
     */
    private static void executeMultiStagePipeline(List<List<String>> commands, 
                                                 PrintStream originalOut, PrintStream originalErr) throws Exception {
        int n = commands.size();
        List<PipedInputStream> inputs = new ArrayList<>();
        List<PipedOutputStream> outputs = new ArrayList<>();

        // Generate N-1 streaming channel layers
        for (int i = 0; i < n - 1; i++) {
            PipedOutputStream po = new PipedOutputStream();
            PipedInputStream pi = new PipedInputStream(po);
            inputs.add(pi);
            outputs.add(po);
        }

        List<Thread> stageThreads = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            final int index = i;
            List<String> cmd = commands.get(index);
            
            InputStream stageIn = (index == 0) ? null : inputs.get(index - 1);
            OutputStream stageOut = (index == n - 1) ? null : outputs.get(index);

            Thread stageThread = new Thread(() -> {
                try {
                    String commandName = cmd.get(0);
                    if (commandName.equals("type")) {
                        runTypeBuiltin(cmd);
                    } else {
                        executeSingleCommand(cmd, null, null, false, false, originalOut, originalErr, stageIn, stageOut);
                    }
                } catch (Exception ignored) {
                } finally {
                    try { if (stageIn != null) stageIn.close(); } catch (Exception ignored) {}
                    try { if (stageOut != null) stageOut.close(); } catch (Exception ignored) {}
                }
            });
            stageThreads.add(stageThread);
        }

        // Fire all execution layers concurrently
        for (Thread t : stageThreads) {
            t.start();
        }

        // Wait sequentially until the chain processes completely
        for (Thread t : stageThreads) {
            t.join();
        }
    }

    private static void runJobsBuiltin() {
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

    private static void runCdBuiltin(List<String> commandTokens) {
        if (commandTokens.size() > 1) {
            String targetDir = commandTokens.get(1);
            Path path;
            if (targetDir.equals("~")) {
                path = Path.of(System.getenv("HOME"));
            } else if (targetDir.startsWith("~/")) {
                path = Path.of(System.getenv("HOME"), targetDir.substring(2));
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

    private static void runTypeBuiltin(List<String> commandTokens) {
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