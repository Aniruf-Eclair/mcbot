package mcbot.agent.memory;

import static mcbot.agent.memory.SegmentIndex.terms;
import static mcbot.agent.memory.constant.MemoryLimits.QUERY_TERMS;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import mcbot.agent.memory.domain.MemoryImpression;

/** Local term overlap against impression text, structured fields, and content kind. */
final class ImpressionRecallMatch {
    private ImpressionRecallMatch() {}

    static int overlapTerms(Set<String> query, MemoryImpression impression) {
        if (query.isEmpty() || impression == null) return 0;
        var bag = new HashSet<String>();
        if (impression.getText() != null) {
            bag.addAll(terms(impression.getText().toLowerCase(Locale.ROOT), QUERY_TERMS));
        }
        if (impression.getContentKind() != null) {
            bag.addAll(terms(impression.getContentKind().toLowerCase(Locale.ROOT), QUERY_TERMS));
        }
        Map<String, String> structured = impression.getStructured();
        if (structured != null) {
            for (String value : structured.values()) {
                if (value != null) {
                    bag.addAll(terms(value.toLowerCase(Locale.ROOT), QUERY_TERMS));
                }
            }
        }
        bag.retainAll(query);
        return bag.size();
    }
}