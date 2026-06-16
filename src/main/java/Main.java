import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            // Print the prompt
            System.out.print("$ ");

            // Read a line; exit if EOF
            if (!scanner.hasNextLine()) {
                break;
            }
            String line = scanner.nextLine();
            if (line == null) {
                break;
            }

            line = line.trim();
            if (line.isEmpty()) {
                // empty input — continue loop and show prompt again
                continue;
            }

            // Extract the command name (first token)
            String[] parts = line.split("\\s+");
            String cmd = parts.length > 0 ? parts[0] : line;

            // Handle builtin `exit` — terminate the shell
            if ("exit".equals(cmd)) {
                break;
            }

            // Handle builtin `type` — report if a command is a shell builtin
            if ("type".equals(cmd)) {
                if (parts.length > 1) {
                    String target = parts[1];
                    if ("echo".equals(target) || "exit".equals(target) || "type".equals(target)) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        System.out.println(target + ": not found");
                    }
                } else {
                    System.out.println("type: not found");
                }
                continue;
            }

            // Handle builtin `echo` — print arguments joined by spaces
            if ("echo".equals(cmd)) {
                if (parts.length > 1) {
                    String[] argsPart = java.util.Arrays.copyOfRange(parts, 1, parts.length);
                    System.out.println(String.join(" ", argsPart));
                } else {
                    System.out.println();
                }
                continue;
            }

            // Unknown command — print error
            System.out.println(cmd + ": command not found");
        }
    }
}
