package mcbot.common.compat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Default fuzzy name matching shared by MCP, Lua, and other modules. */
public class DefaultJsonNameMatcher implements JsonNameMatcher {
    public static final DefaultJsonNameMatcher INSTANCE = new DefaultJsonNameMatcher();

    private static final Pattern SEPARATOR = Pattern.compile("[\\s_-]+");

    @Override
    public <T> NameMatch<T> match(String written, Collection<T> entries, Function<T, String> nameOf, NameMatchKind kind) {
        boolean tool = kind == NameMatchKind.TOOL;
        if (written.isBlank() || written.length() > 128) return new NameMatch<>(List.of(), false);
        String query = normalized(tool ? written.replace(':', '_') : written);
        var equivalent = new ArrayList<T>();
        var fuzzy = new ArrayList<T>();
        for (var entry : entries) {
            String name = nameOf.apply(entry);
            if (name.equals(written)) return new NameMatch<>(List.of(entry), true);
            String candidate = normalized(tool ? name.replace(':', '_') : name);
            if (candidate.equals(query)) equivalent.add(entry);
            else if (query.length() >= 4 && candidate.length() >= 4 && oneEdit(query, candidate)) fuzzy.add(entry);
        }
        if (!equivalent.isEmpty()) return new NameMatch<>(List.copyOf(equivalent), true);
        return new NameMatch<>(List.copyOf(fuzzy), false);
    }

    @Override
    public String normalized(String name) {
        return SEPARATOR.matcher(name.strip().toLowerCase(Locale.ROOT)).replaceAll("_");
    }

    @Override
    public boolean oneEdit(String left, String right) {
        if (Math.abs(left.length() - right.length()) > 1) return false;
        if (left.length() > right.length()) return oneEdit(right, left);
        int index = 0;
        while (index < left.length() && left.charAt(index) == right.charAt(index)) index++;
        if (left.length() < right.length())
            return left.regionMatches(index, right, index + 1, left.length() - index);
        if (index == left.length()) return false;
        if (left.regionMatches(index + 1, right, index + 1, left.length() - index - 1)) return true;
        return index + 1 < left.length() && left.charAt(index) == right.charAt(index + 1)
                && left.charAt(index + 1) == right.charAt(index)
                && left.regionMatches(index + 2, right, index + 2, left.length() - index - 2);
    }
}