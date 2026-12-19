package mcbot.workspace.shell;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.workspace.file.WorkspaceFiles.MAX_FILE_BYTES;
import static mcbot.workspace.shell.ShellParser.syntax;
import static mcbot.workspace.shell.constant.ShellLimits.MAX_OPERATIONS;
import static mcbot.workspace.shell.constant.ShellLimits.MAX_OUTPUT_BYTES;
import static mcbot.workspace.shell.constant.ShellLimits.TIMEOUT_MS;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.VirtualPath;
import mcbot.workspace.file.WorkspaceFiles;
import mcbot.workspace.file.domain.RenameParam;
import mcbot.workspace.file.domain.WriteParam;
import mcbot.workspace.shell.domain.ShellParam;
import mcbot.workspace.shell.domain.ShellPipeline;
import mcbot.workspace.shell.domain.ShellResult;

/** A shell belongs to one restricted file handle. Only a successful standalone cd changes its directory. */
public final class WorkspaceShell {
    private final WorkspaceFiles files;
    private final LongSupplier clock;
    private String directory;

    public WorkspaceShell(WorkspaceFiles files, String directory) {
        this(files, directory, System::nanoTime);
    }

    WorkspaceShell(WorkspaceFiles files, String directory, LongSupplier clock) {
        this.files = files;
        this.clock = clock;
        this.directory = VirtualPath.normalize(directory);
        if (!files.stat(this.directory).isDirectory()) throw WorkspaceException.invalid();
    }

    public synchronized ShellResult run(ShellParam request) {
        var execution = new Execution();
        files.checkOpen();
        var pipeline = new ShellParser(request.getCommand()).parse();
        return execution.execute(pipeline);
    }

    private String path(String name) {
        if (name.isEmpty()) throw syntax();
        if (name.startsWith("/")) return VirtualPath.normalize(name);
        return VirtualPath.normalize((directory.equals("/") ? "/" : directory + "/") + name);
    }

    private final class Execution {
        private final long started = clock.getAsLong();
        private int remaining = MAX_OPERATIONS;
        private int status;
        private String nextDirectory = directory;

        private void checkpoint() {
            if (Thread.currentThread().isInterrupted()
                    || clock.getAsLong() - started >= TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS)) {
                throw new WorkspaceException("timeout", "Virtual shell interrupted or timed out; check any pending write");
            }
        }

        private void step() {
            checkpoint();
            if (--remaining < 0) throw WorkspaceException.limit();
        }

        ShellResult execute(ShellPipeline pipeline) {
            String data = pipeline.getInput() == null ? "" : read(pipeline.getInput());
            boolean standalone = pipeline.getStages().size() == 1
                    && pipeline.getInput() == null && pipeline.getOutput() == null;
            for (var stage : pipeline.getStages()) {
                step();
                status = 0;
                data = command(stage, data, standalone);
                bounded(data, MAX_FILE_BYTES);
            }
            if (pipeline.getOutput() == null) {
                bounded(data, MAX_OUTPUT_BYTES);
            } else {
                var target = new WriteParam(path(pipeline.getOutput()), data);
                step();
                if (pipeline.isAppend()) files.appendText(target);
                else files.write(target);
                data = "";
            }
            checkpoint();
            files.checkOpen();
            directory = nextDirectory;
            return new ShellResult(data, directory, status);
        }

        private String command(List<String> words, String input, boolean standalone) {
            String name = words.get(0);
            List<String> args = words.subList(1, words.size());
            return switch (name) {
                case "pwd" -> {
                    require(args, 0);
                    yield directory + "\n";
                }
                case "ls" -> {
                    String root = args.isEmpty() ? directory : path(single(args));
                    step();
                    var output = new StringBuilder();
                    for (String child : files.list(root)) {
                        step();
                        output.append(child).append('\n');
                    }
                    yield output.toString();
                }
                case "find" -> find(args);
                case "echo" -> {
                    boolean noNewline = args.size() > 0 && args.get(0).equals("-n");
                    yield noNewline ? String.join(" ", args.subList(1, args.size())) : String.join(" ", args) + "\n";
                }
                case "cat" -> {
                    if (args.isEmpty()) yield input;
                    var output = new StringBuilder();
                    for (var file : args) {
                        var part = read(file);
                        if (output.length() + part.length() > MAX_FILE_BYTES) throw WorkspaceException.limit();
                        output.append(part);
                    }
                    yield output.toString();
                }
                case "head", "tail" -> {
                    int count = 10;
                    if (!args.isEmpty() && args.get(0).equals("-n")) {
                        if (args.size() < 2) throw syntax();
                        count = ShellText.count(args.get(1));
                        args = args.subList(2, args.size());
                    }
                    yield ShellText.ends(source(args, input), count, name.equals("tail"));
                }
                case "grep" -> {
                    boolean numbers = !args.isEmpty() && args.get(0).equals("-n");
                    int index = numbers ? 1 : 0;
                    if (args.size() <= index) throw syntax();
                    String pattern = args.get(index);
                    String text = source(args.subList(index + 1, args.size()), input);
                    String result = ShellText.grep(text, pattern, numbers, this::checkpoint);
                    if (result.isEmpty()) status = 1;
                    yield result;
                }
                case "wc" -> {
                    boolean option = !args.isEmpty() && args.get(0).startsWith("-");
                    String text = source(option ? args.subList(1, args.size()) : args, input);
                    yield ShellText.wc(text, option ? args.get(0) : "");
                }
                default -> {
                    if (!standalone) throw syntax();
                    change(name, args);
                    yield "";
                }
            };
        }

        private void change(String name, List<String> args) {
            step();
            switch (name) {
                case "cd" -> {
                    String target = path(single(args));
                    if (!files.stat(target).isDirectory()) throw WorkspaceException.invalid();
                    nextDirectory = target;
                }
                case "mkdir" -> {
                    if (args.size() == 2 && args.get(0).equals("-p")) args = args.subList(1, 2);
                    files.mkdir(path(single(args)));
                }
                case "touch" -> files.appendText(new WriteParam(path(single(args)), ""));
                case "rm" -> files.delete(path(single(args)));
                case "cp" -> {
                    require(args, 2);
                    String text = read(args.get(0));
                    step();
                    files.write(new WriteParam(path(args.get(1)), text));
                }
                case "mv" -> {
                    require(args, 2);
                    files.rename(new RenameParam(path(args.get(0)), path(args.get(1))));
                }
                default -> throw new WorkspaceException("command", "Unknown virtual shell command");
            }
        }

        private String find(List<String> args) {
            String glob = "*";
            if (args.size() >= 2 && args.get(args.size() - 2).equals("-name")) {
                glob = args.get(args.size() - 1);
                if (glob.length() > 255) throw WorkspaceException.limit();
                args = args.subList(0, args.size() - 2);
            }
            var pending = new ArrayDeque<String>();
            pending.push(args.isEmpty() ? directory : path(single(args)));
            var output = new StringBuilder();
            while (!pending.isEmpty()) {
                step();
                var current = pending.pop();
                if (ShellText.matches(current.substring(current.lastIndexOf('/') + 1), glob)) {
                    output.append(current).append('\n');
                }
                if (files.stat(current).isDirectory()) {
                    step();
                    var children = files.list(current);
                    if (children.size() + pending.size() > remaining) throw WorkspaceException.limit();
                    for (int i = children.size() - 1; i >= 0; i--) pending.push(children.get(i));
                }
            }
            return output.toString();
        }

        private String read(String file) {
            step();
            String value = files.read(path(file));
            checkpoint();
            return value;
        }

        private String source(List<String> args, String input) {
            return args.isEmpty() ? input : read(single(args));
        }
    }

    private static String single(List<String> args) {
        require(args, 1);
        return args.get(0);
    }

    private static void require(List<String> args, int count) {
        if (args.size() != count) throw syntax();
    }

    private static void bounded(String data, int limit) {
        if (data.length() > limit || data.getBytes(UTF_8).length > limit) throw WorkspaceException.limit();
    }
}
