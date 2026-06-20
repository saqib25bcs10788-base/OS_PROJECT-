import java.util.Scanner;
import java.util.Set;

public class Main {
    // Keep track of all valid shell builtins in one place
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            // Handle exit builtin
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            } 
            // Handle echo builtin
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } 
            // Handle type builtin
            else if (input.startsWith("type ")) {
                String commandToCheck = input.substring(5).trim();
                
                if (BUILTINS.contains(commandToCheck)) {
                    System.out.println(commandToCheck + " is a shell builtin");
                } else {
                    System.out.println(commandToCheck + ": not found");
                }
            } 
            // Handle invalid commands
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
