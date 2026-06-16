import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        // Print the prompt
        System.out.print("$ ");

        // Read one line of user input
        if (!scanner.hasNextLine()) {
            return;
        }
        String line = scanner.nextLine();
        if (line == null || line.isEmpty()) {
            return;
        }

        // Extract the command name (first token) and print error
        String[] parts = line.split("\\s+");
        String cmd = parts.length > 0 ? parts[0] : line;
        System.out.println(cmd + ": command not found");
    }
}
