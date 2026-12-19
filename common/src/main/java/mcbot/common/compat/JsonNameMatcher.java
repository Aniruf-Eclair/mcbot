package mcbot.common.compat;

import java.util.Collection;
import java.util.function.Function;

/** Fuzzy matching for tool and field identifiers in JSON wire input. */
public interface JsonNameMatcher {
    <T> NameMatch<T> match(String written, Collection<T> entries, Function<T, String> nameOf, NameMatchKind kind);

    String normalized(String name);

    boolean oneEdit(String left, String right);
}