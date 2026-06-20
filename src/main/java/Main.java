import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Continuous loop to keep the shell running
        while (true) {
            System.out.print("$ ");

            // Read the user's input
            String input = scanner.nextLine();

            // Check if the command is the 'exit' builtin
            if (input.equals("exit 0") || input.equals("exit")) {
                break; // Break the loop to terminate the program gracefully
            }

            // If it's not exit, treat it as an invalid command for now
            System.out.println(input + ": command not found");
        }
    }
}
