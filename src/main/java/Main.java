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

            // Parse the command line into tokens respecting single and double quotes
            List<String> tokens = parseCommandLine(input);
            if (tokens.isEmpty()) {
                continue;
            }
            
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
                    } else if (targetDir.