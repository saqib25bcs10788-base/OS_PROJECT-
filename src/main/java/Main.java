import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            // Handle exit builtin
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            } 
            // Handle echo builtin
            else if (input.startsWith("echo ")) {
                // "echo " is 5 characters long, so we grab everything from index 5 onwards
                String arguments = input.substring(5);
                System.out.println(arguments);
            } 
            // Handle invalid commands
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}