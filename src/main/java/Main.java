import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

class RedirectionInfo {
    String[] args;
    String outputFile;
    boolean append;

    RedirectionInfo(String[] args, String outputFile, boolean append) {
        this.args = args;
        this.outputFile = outputFile;
        this.append = append;
    }
}

public class Main {
    // Track the current working directory for the shell
    static String currentDir = System.getProperty("user.dir");

    // Extract redirection from tokens
    static RedirectionInfo extractRedirection(String[] tokens) {
        List<String> args = new ArrayList<>();
        String outputFile = null;
        boolean append = false;

        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (">>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = true;
                i++;  // Skip the filename
            } else if (">".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else if ("1>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else {
                args.add(token);
            }
        }

        return new RedirectionInfo(args.toArray(new String[0]), outputFile, append);
    }

    // Parse a command line handling single quotes, double quotes, and backslash escaping
    static String[] parseCommand(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (c == '\\' && inDoubleQuotes) {
                // Backslash inside double quotes - only escapes $, ", backtick, \, and newline
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '$' || next == '\\' || next == '`' || next == '\n') {
                        current.append(next);
                        i++;  // Skip the escaped character
                    } else {
                        current.append('\\');  // Backslash is literal before other chars
                    }
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                // Backslash outside quotes - escape the next character
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;  // Skip the escaped character
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                // Toggle single quotes (not inside double quotes)
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                // Toggle double quotes (not inside single quotes)
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                // Whitespace outside quotes acts as token delimiter
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                // Regular character (or whitespace inside quotes)
                current.append(c);
            }
        }

        // Add the last token
        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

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
            String[] parts = parseCommand(line);
            if (parts.length == 0) {
                continue;
            }
            String cmd = parts[0];

            // Handle builtin `exit` — terminate the shell
            if ("exit".equals(cmd)) {
                break;
            }

            // Handle builtin `type` — report if a command is a shell builtin
            if ("type".equals(cmd)) {
                if (parts.length > 1) {
                    String target = parts[1];

                    // If target is a shell builtin
                    if ("echo".equals(target) || "exit".equals(target) || "type".equals(target) || "pwd".equals(target) || "cd".equals(target)) {
                        System.out.println(target + " is a shell builtin");
                        continue;
                    }

                    // Otherwise search PATH for an executable file named `target`
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;
                    if (pathEnv != null && !pathEnv.isEmpty()) {
                        String[] dirs = pathEnv.split(File.pathSeparator);
                        for (String dir : dirs) {
                            if (dir == null || dir.isEmpty()) continue;
                            File f = new File(dir, target);
                            if (!f.exists()) continue;
                            if (f.isFile() && f.canExecute()) {
                                System.out.println(target + " is " + f.getAbsolutePath());
                                found = true;
                                break;
                            }
                            // If file exists but isn't executable, skip it
                        }
                    }

                    if (!found) {
                        System.out.println(target + ": not found");
                    }
                } else {
                    System.out.println("type: not found");
                }
                continue;
            }

            // Handle builtin `echo` — print arguments joined by spaces
            if ("echo".equals(cmd)) {
                // Extract redirection
                RedirectionInfo redir = extractRedirection(java.util.Arrays.copyOfRange(parts, 1, parts.length));
                String output = "";
                if (redir.args.length > 0) {
                    output = String.join(" ", redir.args);
                }
                
                if (redir.outputFile != null) {
                    // Redirect to file
                    try (PrintStream ps = new PrintStream(new FileOutputStream(redir.outputFile, redir.append))) {
                        ps.println(output);
                    }
                } else {
                    System.out.println(output);
                }
                continue;
            }

            // Handle builtin `pwd` — print current working directory
            if ("pwd".equals(cmd)) {
                System.out.println(currentDir);
                continue;
            }

            // Handle builtin `cd` — change directory
            if ("cd".equals(cmd)) {
                if (parts.length < 2) {
                    System.out.println("cd: not enough arguments");
                    continue;
                }
                
                String originalPath = parts[1];
                String path = originalPath;
                
                // Expand ~ to home directory (from HOME env var, fallback to user.home)
                String homeDir = System.getenv("HOME");
                if (homeDir == null || homeDir.isEmpty()) {
                    homeDir = System.getProperty("user.home");
                }
                if (path.equals("~")) {
                    path = homeDir;
                } else if (path.startsWith("~/")) {
                    path = homeDir + path.substring(1);  // Replace ~ with home directory
                }
                
                // Fix: If it's an absolute path (or expanded ~), don't prepend currentDir
                File dir;
                if (path.startsWith("/")) {
                    dir = new File(path);
                } else {
                    dir = new File(currentDir, path);
                }
                
                try {
                    // Convert to canonical file to clean up any '.' or '..' sequences safely
                    File canonicalDir = dir.getCanonicalFile();
                    
                    if (canonicalDir.isDirectory()) {
                        currentDir = canonicalDir.getPath();
                    } else {
                        System.out.println("cd: " + originalPath + ": No such file or directory");
                    }
                } catch (Exception e) {
                    System.out.println("cd: " + originalPath + ": No such file or directory");
                }
                continue;
            }

            // Try to execute as external program
            String pathEnv = System.getenv("PATH");
            String executablePath = null;
            if (pathEnv != null && !pathEnv.isEmpty()) {
                String[] dirs = pathEnv.split(File.pathSeparator);
                for (String dir : dirs) {
                    if (dir == null || dir.isEmpty()) continue;
                    File f = new File(dir, cmd);
                    if (f.exists() && f.isFile() && f.canExecute()) {
                        executablePath = f.getAbsolutePath();
                        break;
                    }
                }
            }

            if (executablePath != null) {
                // Execute the program via shell so argv[0] is the command name, not the full path
                List<String> cmdList = new ArrayList<>();
                cmdList.add("/bin/sh");
                cmdList.add("-c");
                cmdList.add(line); // Pass the original line to the shell

                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdList);
                    pb.directory(new File(currentDir)); // Set working directory
                    pb.inheritIO(); // Inherit stdin/stdout/stderr from parent
                    Process p = pb.start();
                    p.waitFor(); // Wait for process to finish
                } catch (Exception e) {
                    System.err.println(cmd + ": error executing program");
                }
            } else {
                // Unknown command — print error
                System.out.println(cmd + ": command not found");
            }
        }
    }
}
import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

class RedirectionInfo {
    String[] args;
    String outputFile;
    boolean append;

    RedirectionInfo(String[] args, String outputFile, boolean append) {
        this.args = args;
        this.outputFile = outputFile;
        this.append = append;
    }
}

public class Main {
    // Track the current working directory for the shell
    static String currentDir = System.getProperty("user.dir");

    // Extract redirection from tokens
    static RedirectionInfo extractRedirection(String[] tokens) {
        List<String> args = new ArrayList<>();
        String outputFile = null;
        boolean append = false;

        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (">>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = true;
                i++;  // Skip the filename
            } else if (">".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else if ("1>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else {
                args.add(token);
            }
        }

        return new RedirectionInfo(args.toArray(new String[0]), outputFile, append);
    }

    // Parse a command line handling single quotes, double quotes, and backslash escaping
    static String[] parseCommand(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (c == '\\' && inDoubleQuotes) {
                // Backslash inside double quotes - only escapes $, ", backtick, \, and newline
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '$' || next == '\\' || next == '`' || next == '\n') {
                        current.append(next);
                        i++;  // Skip the escaped character
                    } else {
                        current.append('\\');  // Backslash is literal before other chars
                    }
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                // Backslash outside quotes - escape the next character
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;  // Skip the escaped character
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                // Toggle single quotes (not inside double quotes)
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                // Toggle double quotes (not inside single quotes)
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                // Whitespace outside quotes acts as token delimiter
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                // Regular character (or whitespace inside quotes)
                current.append(c);
            }
        }

        // Add the last token
        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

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
            String[] parts = parseCommand(line);
            if (parts.length == 0) {
                continue;
            }
            String cmd = parts[0];

            // Handle builtin `exit` — terminate the shell
            if ("exit".equals(cmd)) {
                break;
            }

            // Handle builtin `type` — report if a command is a shell builtin
            if ("type".equals(cmd)) {
                if (parts.length > 1) {
                    String target = parts[1];

                    // If target is a shell builtin
                    if ("echo".equals(target) || "exit".equals(target) || "type".equals(target) || "pwd".equals(target) || "cd".equals(target)) {
                        System.out.println(target + " is a shell builtin");
                        continue;
                    }

                    // Otherwise search PATH for an executable file named `target`
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;
                    if (pathEnv != null && !pathEnv.isEmpty()) {
                        String[] dirs = pathEnv.split(File.pathSeparator);
                        for (String dir : dirs) {
                            if (dir == null || dir.isEmpty()) continue;
                            File f = new File(dir, target);
                            if (!f.exists()) continue;
                            if (f.isFile() && f.canExecute()) {
                                System.out.println(target + " is " + f.getAbsolutePath());
                                found = true;
                                break;
                            }
                            // If file exists but isn't executable, skip it
                        }
                    }

                    if (!found) {
                        System.out.println(target + ": not found");
                    }
                } else {
                    System.out.println("type: not found");
                }
                continue;
            }

            // Handle builtin `echo` — print arguments joined by spaces
            if ("echo".equals(cmd)) {
                // Extract redirection
                RedirectionInfo redir = extractRedirection(java.util.Arrays.copyOfRange(parts, 1, parts.length));
                String output = "";
                if (redir.args.length > 0) {
                    output = String.join(" ", redir.args);
                }
                
                if (redir.outputFile != null) {
                    // Redirect to file
                    try (PrintStream ps = new PrintStream(new FileOutputStream(redir.outputFile, redir.append))) {
                        ps.println(output);
                    }
                } else {
                    System.out.println(output);
                }
                continue;
            }

            // Handle builtin `pwd` — print current working directory
            if ("pwd".equals(cmd)) {
                System.out.println(currentDir);
                continue;
            }

            // Handle builtin `cd` — change directory
            if ("cd".equals(cmd)) {
                if (parts.length < 2) {
                    System.out.println("cd: not enough arguments");
                    continue;
                }
                
                String originalPath = parts[1];
                String path = originalPath;
                
                // Expand ~ to home directory (from HOME env var, fallback to user.home)
                String homeDir = System.getenv("HOME");
                if (homeDir == null || homeDir.isEmpty()) {
                    homeDir = System.getProperty("user.home");
                }
                if (path.equals("~")) {
                    path = homeDir;
                } else if (path.startsWith("~/")) {
                    path = homeDir + path.substring(1);  // Replace ~ with home directory
                }
                
                // Fix: If it's an absolute path (or expanded ~), don't prepend currentDir
                File dir;
                if (path.startsWith("/")) {
                    dir = new File(path);
                } else {
                    dir = new File(currentDir, path);
                }
                
                try {
                    // Convert to canonical file to clean up any '.' or '..' sequences safely
                    File canonicalDir = dir.getCanonicalFile();
                    
                    if (canonicalDir.isDirectory()) {
                        currentDir = canonicalDir.getPath();
                    } else {
                        System.out.println("cd: " + originalPath + ": No such file or directory");
                    }
                } catch (Exception e) {
                    System.out.println("cd: " + originalPath + ": No such file or directory");
                }
                continue;
            }

            // Try to execute as external program
            String pathEnv = System.getenv("PATH");
            String executablePath = null;
            if (pathEnv != null && !pathEnv.isEmpty()) {
                String[] dirs = pathEnv.split(File.pathSeparator);
                for (String dir : dirs) {
                    if (dir == null || dir.isEmpty()) continue;
                    File f = new File(dir, cmd);
                    if (f.exists() && f.isFile() && f.canExecute()) {
                        executablePath = f.getAbsolutePath();
                        break;
                    }
                }
            }

            if (executablePath != null) {
                // Execute the program via shell so argv[0] is the command name, not the full path
                List<String> cmdList = new ArrayList<>();
                cmdList.add("/bin/sh");
                cmdList.add("-c");
                cmdList.add(line); // Pass the original line to the shell

                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdList);
                    pb.directory(new File(currentDir)); // Set working directory
                    pb.inheritIO(); // Inherit stdin/stdout/stderr from parent
                    Process p = pb.start();
                    p.waitFor(); // Wait for process to finish
                } catch (Exception e) {
                    System.err.println(cmd + ": error executing program");
                }
            } else {
                // Unknown command — print error
                System.out.println(cmd + ": command not found");
            }
        }
    }
}
import java.util.Scanner;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class Main {
    // Track the current working directory for the shell
    static String currentDir = System.getProperty("user.dir");


    // Extract redirection from tokens
    static RedirectionInfo extractRedirection(String[] tokens) {
        List<String> args = new ArrayList<>();
        String outputFile = null;
        boolean append = false;

        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (">>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = true;
                i++;  // Skip the filename
            } else if (">".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else if ("1>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                append = false;
                i++;  // Skip the filename
            } else {
                args.add(token);
            }
        }

        return new RedirectionInfo(args.toArray(new String[0]), outputFile, append);
    }
    // Parse a command line handling single quotes, double quotes, and backslash escaping
    static String[] parseCommand(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (c == '\\' && inDoubleQuotes) {
                // Backslash inside double quotes - only escapes $, ", backtick, \, and newline
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '$' || next == '\\' || next == '`' || next == '\n') {
                        current.append(next);
                        i++;  // Skip the escaped character
                    } else {
                        current.append('\\');  // Backslash is literal before other chars
                    }
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                // Backslash outside quotes - escape the next character
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;  // Skip the escaped character
                } else {
                    current.append('\\');  // Trailing backslash stays as-is
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                // Toggle single quotes (not inside double quotes)
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                // Toggle double quotes (not inside single quotes)
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                // Whitespace outside quotes acts as token delimiter
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                // Regular character (or whitespace inside quotes)
                current.append(c);
            }
        }

        // Add the last token
        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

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
            String[] parts = parseCommand(line);
            if (parts.length == 0) {
                continue;
            }
            String cmd = parts[0];

            // Handle builtin `exit` — terminate the shell
            if ("exit".equals(cmd)) {
                break;
            }

            // Handle builtin `type` — report if a command is a shell builtin
            if ("type".equals(cmd)) {
                if (parts.length > 1) {
                    String target = parts[1];

                    // If target is a shell builtin
                    if ("echo".equals(target) || "exit".equals(target) || "type".equals(target) || "pwd".equals(target) || "cd".equals(target)) {
                        System.out.println(target + " is a shell builtin");
                        continue;
                    }

                    // Otherwise search PATH for an executable file named `target`
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;
                    if (pathEnv != null && !pathEnv.isEmpty()) {
                        String[] dirs = pathEnv.split(File.pathSeparator);
                        for (String dir : dirs) {
                            if (dir == null || dir.isEmpty()) continue;
                            File f = new File(dir, target);
                            if (!f.exists()) continue;
                            if (f.isFile() && f.canExecute()) {
                                System.out.println(target + " is " + f.getAbsolutePath());
                                found = true;
                                break;
                            }
                            // If file exists but isn't executable, skip it
                        }
                    }

                    if (!found) {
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

            // Handle builtin `pwd` — print current working directory
            if ("pwd".equals(cmd)) {
                System.out.println(currentDir);
                continue;
            }

            // Handle builtin `cd` — change directory
            if ("cd".equals(cmd)) {
                if (parts.length < 2) {
                    System.out.println("cd: not enough arguments");
                    continue;
                }
                
                String originalPath = parts[1];
                String path = originalPath;
                
                // Expand ~ to home directory (from HOME env var, fallback to user.home)
                String homeDir = System.getenv("HOME");
                if (homeDir == null || homeDir.isEmpty()) {
                    homeDir = System.getProperty("user.home");
                }
                if (path.equals("~")) {
                    path = homeDir;
                } else if (path.startsWith("~/")) {
                    path = homeDir + path.substring(1);  // Replace ~ with home directory
                }
                
                // Fix: If it's an absolute path (or expanded ~), don't prepend currentDir
                File dir;
                if (path.startsWith("/")) {
                    dir = new File(path);
                } else {
                    dir = new File(currentDir, path);
                }
                
                try {
                    // Convert to canonical file to clean up any '.' or '..' sequences safely
                    File canonicalDir = dir.getCanonicalFile();
                    
                    if (canonicalDir.isDirectory()) {
                        currentDir = canonicalDir.getPath();
                    } else {
                        System.out.println("cd: " + originalPath + ": No such file or directory");
                    }
                } catch (Exception e) {
                    System.out.println("cd: " + originalPath + ": No such file or directory");
                }
                continue;
            }

            // Try to execute as external program
            String pathEnv = System.getenv("PATH");
            String executablePath = null;
            if (pathEnv != null && !pathEnv.isEmpty()) {
                String[] dirs = pathEnv.split(File.pathSeparator);
                for (String dir : dirs) {
                    if (dir == null || dir.isEmpty()) continue;
                    File f = new File(dir, cmd);
                    if (f.exists() && f.isFile() && f.canExecute()) {
                        executablePath = f.getAbsolutePath();
                        break;
                    }
                }
            }

            if (executablePath != null) {
                // Execute the program via shell so argv[0] is the command name, not the full path
                List<String> cmdList = new ArrayList<>();
                cmdList.add("/bin/sh");
                cmdList.add("-c");
                cmdList.add(line); // Pass the original line to the shell

                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdList);
                    pb.directory(new File(currentDir)); // Set working directory
                    pb.inheritIO(); // Inherit stdin/stdout/stderr from parent
                    Process p = pb.start();
                    p.waitFor(); // Wait for process to finish
                } catch (Exception e) {
                    System.err.println(cmd + ": error executing program");
                }
            } else {
                // Unknown command — print error
                System.out.println(cmd + ": command not found");
            }
        }
    }
}


