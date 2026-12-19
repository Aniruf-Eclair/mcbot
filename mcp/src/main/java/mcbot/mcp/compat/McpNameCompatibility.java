package mcbot.mcp.compat;

import java.util.Collection;
import java.util.function.Function;
import mcbot.common.compat.DefaultJsonNameMatcher;
import mcbot.common.compat.NameMatch;
import mcbot.common.compat.NameMatchKind;

/** MCP tool and field name matching; thin wrapper over {@link DefaultJsonNameMatcher}. */
public final class McpNameCompatibility {
    public record Match<T>(java.util.List<T> candidates, boolean exact) {
        public T unique() { return candidates.size() == 1 ? candidates.get(0) : null; }
    }

    private static final DefaultJsonNameMatcher NAMES = DefaultJsonNameMatcher.INSTANCE;

    private McpNameCompatibility() {}

    public static <T> Match<T> tools(String written, Collection<T> tools, Function<T, String> nameOf) {
        return toMatch(NAMES.match(written, tools, nameOf, NameMatchKind.TOOL));
    }

    public static Match<String> fields(String written, Collection<String> fields) {
        return toMatch(NAMES.match(written, fields, Function.identity(), NameMatchKind.FIELD));
    }

    public static String normalized(String name) {
        return NAMES.normalized(name);
    }

    public static boolean oneEdit(String left, String right) {
        return NAMES.oneEdit(left, right);
    }

    private static <T> Match<T> toMatch(NameMatch<T> match) {
        return new Match<>(match.candidates(), match.exact());
    }
}