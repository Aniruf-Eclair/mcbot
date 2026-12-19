package mcbot.workspace.shell;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.workspace.shell.ShellParser.syntax;

import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.file.WorkspaceFiles;

/** Text operations use literal patterns; the command never supplies a regular expression. */
final class ShellText {
    private ShellText() {}

    static String ends(String text, int count, boolean tail) {
        if (count == 0 || text.isEmpty()) return "";
        if (tail) {
            int start = text.endsWith("\n") ? text.length() - 1 : text.length();
            while (count-- > 0) {
                start = text.lastIndexOf('\n', start - 1);
                if (start < 0) return text;
            }
            return text.substring(start + 1);
        }
        int end = 0;
        while (count-- > 0) {
            int newline = text.indexOf('\n', end);
            if (newline < 0) return text;
            end = newline + 1;
        }
        return text.substring(0, end);
    }

    static String grep(String text, String pattern, boolean numbered, Runnable checkpoint) {
        if (pattern.length() > 255) throw WorkspaceException.limit();
        var output = new StringBuilder();
        var lines = text.lines().iterator();
        int number = 0;
        while (lines.hasNext()) {
            if ((number & 1023) == 0) checkpoint.run();
            var line = lines.next();
            number++;
            if (line.contains(pattern)) {
                if (numbered) output.append(number).append(':');
                output.append(line).append('\n');
                if (output.length() > WorkspaceFiles.MAX_FILE_BYTES) throw WorkspaceException.limit();
            }
        }
        return output.toString();
    }

    static String wc(String text, String option) {
        int lines = 0;
        int words = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (character == '\n') lines++;
            boolean space = Character.isWhitespace(character);
            if (!space && !inWord) words++;
            inWord = !space;
        }
        return switch (option) {
            case "-w" -> words + "\n";
            case "-l" -> lines + "\n";
            case "-c" -> text.getBytes(UTF_8).length + "\n";
            case "" -> lines + " " + words + " " + text.getBytes(UTF_8).length + "\n";
            default -> throw syntax();
        };
    }

    /** A single basename and a bounded glob with * and ? only. */
    static boolean matches(String name, String glob) {
        int i = 0, j = 0, star = -1, resume = -1;
        while (i < name.length()) {
            if (j < glob.length() && glob.charAt(j) == '*') {
                star = j++;
                resume = i;
            } else if (j < glob.length() && (glob.charAt(j) == '?' || glob.charAt(j) == name.charAt(i))) {
                i++;
                j++;
            } else if (star >= 0) {
                i = ++resume;
                j = star + 1;
            } else return false;
        }
        while (j < glob.length() && glob.charAt(j) == '*') j++;
        return j == glob.length();
    }

    static int count(String value) {
        if (value.isEmpty() || value.length() > 9 || !value.chars().allMatch(c -> c >= '0' && c <= '9')) throw syntax();
        return Integer.parseInt(value);
    }
}
