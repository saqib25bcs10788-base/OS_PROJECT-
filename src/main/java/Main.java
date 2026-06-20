import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // 2. Initialize the Scanner to read from standard input
        Scanner scanner = new Scanner(System.in);

        while (true) {
            // 1. Print the shell prompt (using print instead of println so the cursor stays on the same line)
            System.out.print("$ ");

            // 3. Wait for the user to type a command and hit Enter
            String input = scanner.nextLine();

            // 4. Print the exact error message format required by the stage
            System.out.println(input + ": command not found");
        }
    }
}
