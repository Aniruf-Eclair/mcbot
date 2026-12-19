package mcbot.workspace.shell;

import static mcbot.workspace.shell.constant.ShellLimits.MAX_COMMAND_CHARS;
import static mcbot.workspace.shell.constant.ShellLimits.MAX_STAGES;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mcbot.workspace.exception.WorkspaceException;
import mcbot.workspace.shell.domain.ShellPipeline;

/** Parse the entire request before I/O. There is no interpolation, command substitution or command list. */
@RequiredArgsConstructor
final class ShellParser {
    private final String text;
    private int cursor;

    ShellPipeline parse() {
        if (text == null) throw syntax();
        if (text.length() > MAX_COMMAND_CHARS) throw WorkspaceException.limit();
        if (text.indexOf('\0') >= 0) throw syntax();
        var stages = new ArrayList<List<String>>();
        var words = new ArrayList<String>();
        String input = null;
        String output = null;
        boolean append = false;
        while (more()) {
            switch (text.charAt(cursor)) {
                case '|' -> {
                    if (output != null || words.isEmpty()) throw syntax();
                    if (stages.size() + 1 >= MAX_STAGES) throw WorkspaceException.limit();
                    stages.add(words);
                    words = new ArrayList<>();
                    cursor++;
                }
                case '<' -> {
                    if (input != null || !stages.isEmpty()) throw syntax();
                    cursor++;
                    input = word();
                }
                case '>' -> {
                    if (output != null) throw syntax();
                    cursor++;
                    append = cursor < text.length() && text.charAt(cursor) == '>';
                    if (append) cursor++;
                    output = word();
                }
                default -> words.add(word());
            }
        }
        if (words.isEmpty()) throw syntax();
        stages.add(words);
        return new ShellPipeline(stages, input, output, append);
    }

    private boolean more() {
        while (cursor < text.length() && " \t".indexOf(text.charAt(cursor)) >= 0) cursor++;
        return cursor < text.length();
    }

    private String word() {
        if (!more()) throw syntax();
        int start = cursor;
        var value = new StringBuilder();
        char quote = 0;
        while (cursor < text.length()) {
            char c = text.charAt(cursor);
            if (quote == 0 && " \t<>|".indexOf(c) >= 0) break;
            cursor++;
            if (c == quote) quote = 0;
            else if (quote == 0 && (c == '"' || c == '\'')) quote = c;
            else if (c == '\\' && quote != '\'') {
                if (cursor == text.length()) throw syntax();
                char escaped = text.charAt(cursor++);
                if (" \t<>|\"'\\".indexOf(escaped) < 0) throw syntax();
                value.append(escaped);
            } else {
                if (quote == 0 && ";&$()\r\n`".indexOf(c) >= 0) throw syntax();
                value.append(c);
            }
        }
        if (cursor == start || quote != 0) throw syntax();
        return value.toString();
    }

    static WorkspaceException syntax() {
        return new WorkspaceException("syntax", "Invalid virtual shell syntax or arguments");
    }
}
