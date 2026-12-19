package mcbot.agent.runtime;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mcbot.agent.exception.AgentException;

/** Fixed prompt format: top-level `#` comments and `## key` sections only. */
final class PromptMarkdown {
    private final String path;
    private final Set<String> keys;
    private Map<String, String> cached;

    PromptMarkdown(String name, String... extraKeys) {
        path = "/mcbot/agent/minecraft-" + name + ".md";
        keys = new HashSet<>(List.of(extraKeys));
        keys.add("text");
    }

    String text() {
        return blocks().get("text");
    }

    synchronized Map<String, String> blocks() {
        if (cached != null) return cached;
        try (var stream = PromptMarkdown.class.getResourceAsStream(path)) {
            if (stream == null) throw AgentException.invalidArgument("Missing prompt resource " + path);
            var bytes = ByteBuffer.wrap(stream.readAllBytes());
            cached = parse(StandardCharsets.UTF_8.newDecoder().decode(bytes).toString());
            return cached;
        } catch (IOException ex) {
            throw AgentException.invalidArgument("Unable to read prompt resource " + path, ex);
        }
    }

    Map<String, String> parse(String markdown) {
        var lines = markdown.lines().toList();
        var blocks = new HashMap<String, String>();
        int i = 0;
        while (i < lines.size()) {
            if (skipSkippableLine(lines.get(i))) {
                i++;
                continue;
            }
            var section = sectionKeyAt(lines.get(i));
            if (section == null) throw invalid(i + 1, "expected section header");
            if (blocks.containsKey(section)) throw invalid(i + 1, "unexpected or duplicate key");
            i++;
            var value = new StringBuilder();
            while (i < lines.size()) {
                if (sectionKeyAt(lines.get(i)) != null) break;
                value.append(lines.get(i)).append('\n');
                i++;
            }
            String body = trimBody(value.toString());
            if (body.isEmpty()) throw invalid(i, "empty block " + section);
            blocks.put(section, body);
        }
        if (!blocks.keySet().equals(keys)) throw invalid(lines.size() + 1, "missing section");
        return Map.copyOf(blocks);
    }

    private String sectionKeyAt(String line) {
        if (!line.startsWith("## ")) return null;
        String key = line.substring(3).strip();
        return keys.contains(key) ? key : null;
    }

    private static boolean skipSkippableLine(String line) {
        if (line.isBlank()) return true;
        return line.startsWith("#") && !line.startsWith("## ");
    }

    private static String trimBody(String raw) {
        int start = 0;
        int end = raw.length();
        while (start < end && raw.charAt(start) == '\n') start++;
        while (end > start && raw.charAt(end - 1) == '\n') end--;
        while (start < end) {
            int lineEnd = raw.indexOf('\n', start);
            if (lineEnd < 0) lineEnd = end;
            if (start < lineEnd && !raw.substring(start, lineEnd).isBlank()) break;
            start = lineEnd < end ? lineEnd + 1 : end;
        }
        while (end > start) {
            int lineStart = raw.lastIndexOf('\n', end - 1);
            if (lineStart < 0) lineStart = 0;
            else lineStart++;
            if (lineStart < end && !raw.substring(lineStart, end).isBlank()) break;
            end = lineStart > 0 ? lineStart - 1 : 0;
        }
        return raw.substring(start, end);
    }

    private AgentException invalid(int line, String reason) {
        return AgentException.invalidArgument("Invalid prompt resource " + path + " at line " + line + " (" + reason + ")");
    }
}