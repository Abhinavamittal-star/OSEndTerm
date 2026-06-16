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
    static String currentDir = System.getProperty("user.dir");

    static class Job {
        int id;
        Process process;
        String command;
        boolean done;
        int sequence; // Tracks true execution order for markers (+/-)

        Job(int id, Process process, String command, int sequence) {
            this.id = id;
            this.process = process;
            this.command = command;
            this.done = false;
            this.sequence = sequence;
        }
    }

    static List<Job> jobs = new ArrayList<>();
    static int globalSequence = 0;

    // Dynamically calculate the smallest unassigned job ID starting from 1
    static int getSmallestAvailableJobId() {
        int id = 1;
        while (true) {
            boolean found = false;
            for (Job j : jobs) {
                if (j.id == id) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return id;
            }
            id++;
        }
    }

    // Centralized reaping logic used before prompts and by the jobs builtin
    static void reapJobs(boolean forcePrintAll) {
        if (jobs.isEmpty()) return;

        // 1. Sort jobs by ID to ensure sequential listing (1, 2, 3...)
        jobs.sort((a, b) -> Integer.compare(a.id, b.id));

        // 2. Identify the most recent (+) and second most recent (-) jobs by sequence order
        int maxSeq = -1;
        int secondMaxSeq = -1;
        for (Job j : jobs) {
            if (j.sequence > maxSeq) {
                secondMaxSeq = maxSeq;
                maxSeq = j.sequence;
            } else if (j.sequence > secondMaxSeq) {
                secondMaxSeq = j.sequence;
            }
        }

        List<Job> toRemove = new ArrayList<>();

        for (Job j : jobs) {
            boolean alive = j.process.isAlive();

            char marker = ' ';
            if (j.sequence == maxSeq) {
                marker = '+';
            } else if (j.sequence == secondMaxSeq) {
                marker = '-';
            }

            if (!alive) {
                String status = "Done";
                String paddedStatus = String.format("%-24s", status);
                System.out.println("[" + j.id + "]" + marker + "  " + paddedStatus + j.command);
                toRemove.add(j);
            } else if (forcePrintAll) {
                String status = "Running";
                String paddedStatus = String.format("%-24s", status);
                System.out.println("[" + j.id + "]" + marker + "  " + paddedStatus + j.command + " &");
            }
        }

        // Flush reaped jobs from the tracking table
        jobs.removeAll(toRemove);
    }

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
            if ("1>>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = true;
                i++;
            } else if ("2>>".equals(token) && i + 1 < tokens.length) {
                errorFile = tokens[i + 1];
                errorAppend = true;
                i++;
            } else if (">>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = true;
                i++;
            } else if ("2>".equals(token) && i + 1 < tokens.length) {
                errorFile = tokens[i + 1];
                errorAppend = false;
                i++;
            } else if ("1>".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = false;
                i++;
            } else if (">".equals(token) && i + 1 < tokens.length) {
                outputFile = tokens[i + 1];
                outputAppend = false;
                i++;
            } else if ("&".equals(token) && i == tokens.length - 1) {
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
            reapJobs(false);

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

            String[] parts = parseCommand(line);
            if (parts.length == 0) {
                continue;
            }

            RedirectionInfo redir = extractRedirection(parts);
            if (redir.args.length == 0) {
                continue;
            }
            String cmd = redir.args[0];

            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            PrintStream newOut = null;
            PrintStream newErr = null;

            try {
                if (redir.outputFile != null) {
                    File outFile = new File(redir.outputFile);
                    File parentDir = outFile.getParentFile();
                    if (parentDir != null && !parentDir.exists()) {
                        parentDir.mkdirs();
                    }
                    newOut = new PrintStream(new FileOutputStream(outFile, redir.outputAppend));
                    System.setOut(newOut);
                }

                if (redir.errorFile != null) {
                    File errFile = new File(redir.errorFile);
                    File parentDir = errFile.getParentFile();
                    if (parentDir != null && !parentDir.exists()) {
                        parentDir.mkdirs();
                    }
                    newErr = new PrintStream(new FileOutputStream(errFile, redir.errorAppend));
                    System.setErr(newErr);
                }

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
                    reapJobs(true);
                    continue;
                }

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
                        ProcessBuilder pb = new ProcessBuilder(redir.args);
                        pb.directory(new File(currentDir));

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

                        if (redir.errorFile != null) {
                            File errFile = new File(redir.errorFile);
                            if (redir.errorAppend) pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile)); else pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        Process p = pb.start();

                        if (redir.background) {
                            int id = getSmallestAvailableJobId();
                            String baseCommand = String.join(" ", redir.args);
                            Job j = new Job(id, p, baseCommand, ++globalSequence);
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
                System.setOut(originalOut);
                System.setErr(originalErr);
                if (newOut != null) newOut.close();
                if (newErr != null) newErr.close();
            }
        }
    }
}