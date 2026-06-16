import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

class RedirectionInfo {
    String[] args;
    String outputFile;
    String errorFile;
    boolean outputAppend;
    boolean errorAppend;
    boolean background;

    RedirectionInfo(String[] args, String outputFile, boolean outputAppend, String errorFile, boolean errorAppend, boolean background) {
        this.args = args;
        this.outputFile = outputFile;
        this.errorFile = errorFile;
        this.outputAppend = outputAppend;
        this.errorAppend = errorAppend;
        this.background = background;
    }
}

public class Main {
    // Track the current working directory for the shell
    static String currentDir = System.getProperty("user.dir");

    // Simple job struct
    static class Job {
        int id;
        Process process;
        String command;
        boolean done;

        Job(int id, Process process, String command) {
            this.id = id;
            this.process = process;
            this.command = command;
            this.done = false;
        }
    }

    static List<Job> jobs = new ArrayList<>();
    static int nextJobId = 1;

    // Extract redirection properties from command tokens uniformly
    static RedirectionInfo extractRedirection(String[] tokens) {
        List<String> args = new ArrayList<>();
        String outputFile = null;
        String errorFile = null;
        boolean outputAppend = false;
        boolean errorAppend = false;
        boolean background = false;

        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            // handle append-aware tokens first
            if ("1>>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = true;
                i++; // skip filename
            } else if ("2>>".equals(token) && i + 1 < tokens.length) {
                errorFile = tokens[i + 1];
                errorAppend = true;
                i++; // skip filename
            } else if (">>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = true;
                i++;  // Skip filename
            } else if ("2>".equals(token) && i + 1 < tokens.length) {
                errorFile = tokens[i + 1];
                errorAppend = false;
                i++;  // Skip filename
            } else if ("1>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = false;
                i++;  // Skip the filename
            } else if (">".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = false;
                i++;  // Skip filename
            } else if ("&".equals(token) && i == tokens.length - 1) {
                // Trailing & means background job
                background = true;
            } else {
                args.add(token);
            }
        }

        return new RedirectionInfo(args.toArray(new String[0]), outputFile, outputAppend, errorFile, errorAppend, background);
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
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '$' || next == '\\' || next == '`' || next == '\n') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append('\\');
                }
            } else if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;
                } else {
                    current.append('\\');
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current = new StringBuilder();
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }
            String line = scanner.nextLine();
            if (line == null) {
                break;
            }

            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }

            // 1. Initial Token Parsing
            String[] parts = parseCommand(line);
            if (parts.length == 0) {
                continue;
            }

            // 2. Extract Redirection Properties Globally
            RedirectionInfo redir = extractRedirection(parts);
            if (redir.args.length == 0) {
                continue;
            }
            String cmd = redir.args[0];

            // Capture original streams to restore them after executing builtins
            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            PrintStream newOut = null;
            PrintStream newErr = null;

            try {
                // Handle standard output redirection for builtins
                if (redir.outputFile != null) {
                    File outFile = new File(redir.outputFile);
                    File parentDir = outFile.getParentFile();
                    if (parentDir != null && !parentDir.exists()) {
                        parentDir.mkdirs();
                    }
                    newOut = new PrintStream(new FileOutputStream(outFile, redir.outputAppend));
                    System.setOut(newOut);
                }

                // Handle standard error redirection for builtins
                if (redir.errorFile != null) {
                    File errFile = new File(redir.errorFile);
                    File parentDir = errFile.getParentFile();
                    if (parentDir != null && !parentDir.exists()) {
                        parentDir.mkdirs();
                    }
                    newErr = new PrintStream(new FileOutputStream(errFile, redir.errorAppend));
                    System.setErr(newErr);
                }

                // --- Handle Builtin Commands ---
                if ("exit".equals(cmd)) {
                    break;
                }

                if ("type".equals(cmd)) {
                    if (redir.args.length > 1) {
                        String target = redir.args[1];
                        if ("echo".equals(target) || "exit".equals(target) || "type".equals(target) || "pwd".equals(target) || "cd".equals(target) || "jobs".equals(target)) {
                            System.out.println(target + " is a shell builtin");
                        } else {
                            String pathEnv = System.getenv("PATH");
                            boolean found = false;
                            if (pathEnv != null && !pathEnv.isEmpty()) {
                                String[] dirs = pathEnv.split(File.pathSeparator);
                                for (String dir : dirs) {
                                    if (dir == null || dir.isEmpty()) continue;
                                    File f = new File(dir, target);
                                    if (f.exists() && f.isFile() && f.canExecute()) {
                                        System.out.println(target + " is " + f.getAbsolutePath());
                                        found = true;
                                        break;
                                    }
                                }
                            }
                            if (!found) {
                                System.out.println(target + ": not found");
                            }
                        }
                    } else {
                        System.out.println("type: not found");
                    }
                    continue;
                }

                if ("echo".equals(cmd)) {
                    String[] echoArgs = java.util.Arrays.copyOfRange(redir.args, 1, redir.args.length);
                    System.out.println(String.join(" ", echoArgs));
                    continue;
                }

                if ("pwd".equals(cmd)) {
                    System.out.println(currentDir);
                    continue;
                }

                if ("cd".equals(cmd)) {
                    if (redir.args.length < 2) {
                        System.out.println("cd: not enough arguments");
                        continue;
                    }
                    String originalPath = redir.args[1];
                    String path = originalPath;
                    String homeDir = System.getenv("HOME");
                    if (homeDir == null || homeDir.isEmpty()) {
                        homeDir = System.getProperty("user.home");
                    }
                    if (path.equals("~")) {
                        path = homeDir;
                    } else if (path.startsWith("~/")) {
                        path = homeDir + path.substring(1);
                    }

                    File dir = path.startsWith("/") ? new File(path) : new File(currentDir, path);
                    try {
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

                if ("jobs".equals(cmd)) {
                    // Create snapshots to process and display cleanly without side effects during loop
                    List<Job> displayList = new ArrayList<>();
                    List<Job> toRemove = new ArrayList<>();

                    for (Job j : jobs) {
                        displayList.add(j);
                        if (!j.process.isAlive()) {
                            toRemove.add(j); // Flag completed jobs to clear them after this call
                        }
                    }

                    int n = displayList.size();
                    for (int i = 0; i < n; i++) {
                        Job j = displayList.get(i);
                        char marker = ' ';
                        
                        if (i == n - 1) {
                            marker = '+';
                        } else if (i == n - 2) {
                            marker = '-';
                        }

                        String status;
                        String cmdStr;
                        if (j.process.isAlive()) {
                            status = "Running";
                            cmdStr = j.command + " &"; // Appends '&' dynamically for active jobs
                        } else {
                            status = "Done";
                            cmdStr = j.command;     // Exited cleanly without trailing '&'
                        }

                        String paddedStatus = String.format("%-24s", status);
                        System.out.println("[" + j.id + "]" + marker + "  " + paddedStatus + cmdStr);
                    }

                    // Flush reaped jobs out of the global state tracker
                    jobs.removeAll(toRemove);
                    continue;
                }

                // --- Handle External Executables ---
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
                    try {
                        // Pass cleaned arguments directly to ProcessBuilder
                        ProcessBuilder pb = new ProcessBuilder(redir.args);
                        pb.directory(new File(currentDir));

                        // Route Process stdout
                        if (redir.outputFile != null) {
                            File outFile = new File(redir.outputFile);
                            if (redir.outputAppend) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.to(outFile));
                            }
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        // Route Process stderr
                        if (redir.errorFile != null) {
                            File errFile = new File(redir.errorFile);
                            if (redir.errorAppend) pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile)); else pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        Process p = pb.start();

                        if (redir.background) {
                            int id = nextJobId++;
                            // Store the raw base command without the explicit background trailing indicator
                            String baseCommand = String.join(" ", redir.args);
                            Job j = new Job(id, p, baseCommand);
                            jobs.add(j);
                            long pid = -1;
                            try { pid = p.pid(); } catch (Throwable t) {}
                            System.out.println("[" + id + "] " + pid);
                        } else {
                            p.waitFor();
                        }
                    } catch (Exception e) {
                        System.err.println(cmd + ": error executing program");
                    }
                } else {
                    System.out.println(cmd + ": command not found");
                }

            } finally {
                // Ensure streams are always cleaned up and restored back to normal console output
                System.setOut(originalOut);
                System.setErr(originalErr);
                if (newOut != null) newOut.close();
                if (newErr != null) newErr.close();
            }
        }
    }
}