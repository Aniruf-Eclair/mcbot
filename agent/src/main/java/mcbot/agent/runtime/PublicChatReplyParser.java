package mcbot.agent.runtime;

import static mcbot.agent.runtime.enums.PublicChatParseIssue.*;
import static mcbot.agent.runtime.enums.PublicChatReplyFormat.*;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mcbot.agent.compat.PublicChatMarkupCompat;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.runtime.domain.PublicChatReply;
import mcbot.agent.runtime.domain.PublicChatScript;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.enums.PublicActionStatus;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.tool.ToolCatalog;

/** Parse a complete public response before allowing speech, continuation, or script execution. */
final class PublicChatReplyParser {
    private static final String ID = "[a-zA-Z][a-zA-Z0-9_-]{0,31}";
    // A literal name is allowed only at the start and must match the current sender below.
    private static final String BODY = "(?: *<[\\p{L}\\p{Nd}_]+>)?[^<]*+";
    // Match the original reply before compatibility repairs can remove attributes or metadata.
    private static final Pattern SINGLE_MESSAGE = Pattern.compile("(?i)<message\\s*>(" + BODY + ")</message\\s*>");
    private static final String BLOCK_PREFIX = "(?i:(?<silence><silence\\s*/?>)|<message\\s*>(?<text>" + BODY + ")(?:</message\\s*>|\\z))"
            + "|<(?<control>continue|finish|wait)\\s*/>";
    private static final String BLOCK_SUFFIX = "|<lua\\s+id=\"(?<id>" + ID + ")\"\\s*>(?<source>(?s:.*?))</lua>"
            + "|<message\\s+(?<first>lua|on)=\"(?<a>" + ID + ")\"\\s+(?<second>lua|on)=\"(?<b>"
            + ID + ")\"\\s*>(?<linked>" + BODY + ")</message>)\\s*";
  // Repair only speech. Source, IDs and conditions require complete, exact delimiters.
    private static final Pattern BLOCK_STRICT = Pattern.compile("\\G(?:" + BLOCK_PREFIX
            + "|<message\\s+(?:tool=\"(?<tool>[a-zA-Z][a-zA-Z0-9_]{0,47})\"\\s+)?ref=\"(?<ref>[a-zA-Z0-9_-]{1,48})\""
            + "\\s+on=\"(?<status>success|failed|timeout|unknown|interrupted)\"\\s*>(?<result>" + BODY + ")</message>"
            + BLOCK_SUFFIX);
    private static final Pattern BLOCK_LOOSE = Pattern.compile("\\G(?:" + BLOCK_PREFIX
            + "|<message\\s+(?=[^>]*(?:tool=|ref=|on=))(?:tool=\"(?<tool>[a-zA-Z][a-zA-Z0-9_]{0,47})\"\\s*)?"
            + "(?:ref=\"(?<ref>[a-zA-Z0-9_-]{1,48})\")?\\s*(?:on=\"(?<status>success|failed|timeout|unknown|interrupted)\")?"
            + "\\s*>(?<result>" + BODY + ")</message>" + BLOCK_SUFFIX);
    private static final Pattern NESTED_BLOCK = Pattern.compile("(?i)</?(?:message|lua|silence|tool|continue|wait|finish)\\b");
    private static final Pattern MIXED_MESSAGE_OPEN = Pattern.compile(
            "(?i)<(?:mes{2,}age|massage|msg)(?=[\\s>/])");
    private static final Pattern CONTROL = Pattern.compile(
            "(?i)</?(?:continue|wait|finish|lua|silence|tool)\\b|<message\\s+\\w+=");
    private static final Pattern FORMATTING = Pattern.compile("§[0-9A-FK-ORa-fk-or]?|[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+");
    // Plain fallback is deliberately narrower than tagged speech. Check normalized syntax, publish the original.
    // Exclude the invisible Hangul fillers even though Unicode classifies them as letters.
    private static final Pattern SPEECH = Pattern.compile(
            "[\\p{L}\\p{Nd}\\x{1F300}-\\x{1FAFF} ,.!?'‘’“”「」。、~—()\\-&&[^\\u115F\\u1160]]+");
    private static final Pattern PROTOCOL = Pattern.compile(
            "(?i)^(?:true|false|null|-?\\d+(?:\\.\\d+)?e-?\\d+)$"
            + "|^(?:analysis|reasoning|thoughts?|thinking|tool(?: calls?)?|function calls?|silence|message|"
            + "lua|python|javascript|bash|思考过程|分析过程|工具调用)(?:$|[ .,-])"
            + "|^[.!~-][a-z]|(?<![a-z0-9])[a-z][a-z0-9]*+ *+\\(");

    private static final Pattern INTERNAL_OUTPUT = Pattern.compile(
            "(?i)\\[\\s*notice\\s*]|(?:<|&lt;)\\s*/?\\s*(?:memory|item|think(?:ing)?|analysis|reasoning|system)\\b"
                    + "|(?:^|\\R)\\s*(?:analysis|reasoning|thoughts?|thinking|思考过程|分析过程)\\s*[:：]");

    // These are displaced protocol output. Other blocked replies, including private analysis, end the turn.
    private static final Pattern RECOVERABLE_PROTOCOL = Pattern.compile(
            "(?i)\\[\\s*notice\\s*]|(?:<|&lt;)\\s*memory\\b");

    private PublicChatReplyParser() {}

    static boolean recoverableProtocolOutput(String raw) {
        return raw != null && RECOVERABLE_PROTOCOL.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC)).find();
    }

    static boolean hasInternalOutput(String raw) {
        return raw != null && INTERNAL_OUTPUT.matcher(Normalizer.normalize(raw, Normalizer.Form.NFKC)).find();
    }

    private static PublicChatReply invalid(PublicChatReplyFormat format) {
        return new PublicChatReply(PublicChatReplyType.INVALID, format, List.of(), List.of(), List.of(), null, null, 0);
    }

    private static PublicChatReply malformed(PublicChatParseIssue issue) {
        return new PublicChatReply(PublicChatReplyType.INVALID, MALFORMED, List.of(), List.of(), List.of(), null, issue, 0);
    }

    static PublicChatReply parse(String raw) {
        return parse(raw, null);
    }

    static PublicChatReply parse(String raw, String sender) {
        return parse(raw, sender, null);
    }

    static boolean hasControl(String raw) {
        return raw != null && CONTROL.matcher(raw).find();
    }

    static PublicChatReply parse(String raw, String sender, PublicActions actions) {
        if (raw == null || raw.isBlank()) return invalid(EMPTY);
        if (sender != null && sender.matches("(?i)wait|finish|continue")) sender = null;
        String input = raw.strip();
        var stamped = new ArrayList<String>();
        var movement = actions == null ? null : actions.latestMovement();
        boolean movementSucceeded = movement != null && movement.getStatus() == PublicActionStatus.SUCCESS;
        var single = SINGLE_MESSAGE.matcher(input);
        boolean tagged = movementSucceeded && single.matches();
        String speech = tagged ? single.group(1) : raw;
        String plain = PublicChatProjection.withoutSender(speech, sender);
        Matcher mixedOpen = null;
        if (!tagged && plain.equals(speech) && !input.startsWith("<")) {
            mixedOpen = MIXED_MESSAGE_OPEN.matcher(input);
            if (!mixedOpen.find()) mixedOpen = null;
        }
        boolean mixed = mixedOpen != null;
        if (tagged || (!mixed && (!input.startsWith("<") || !plain.equals(speech)))) {
            if (tagged) {
                String line = Normalizer.normalize(plain, Normalizer.Form.NFKC);
                if (!SPEECH.matcher(line).matches() || line.codePoints().noneMatch(Character::isLetter)
                        || PROTOCOL.matcher(line.strip()).find() || hasInternalOutput(speech)) {
                    return invalid(BLOCKED);
                }
                if (!plain.equals(speech)) stamped.add("<" + sender + "> " + plain);
                return new PublicChatReply(PublicChatReplyType.MESSAGE, TAGGED,
                        List.of(plain.strip()), List.of(), List.copyOf(stamped), PublicChatControl.FINISH, null,
                        movementSucceeded ? 1 : 0);
            }
            if (hasInternalOutput(speech)) return invalid(BLOCKED);
            var messages = new ArrayList<String>();
            for (String rawLine : plain.split("\\r\\n|\\r|\\n", -1)) {
                String line = Normalizer.normalize(rawLine, Normalizer.Form.NFKC);
                if (line.chars().allMatch(ch -> ch == ' ')) continue;
                if (!SPEECH.matcher(line).matches() || line.codePoints().noneMatch(Character::isLetter)
                        || PROTOCOL.matcher(line.strip()).find() || hasInternalOutput(rawLine)
                        || hasInternalOutput(line)) {
                    return invalid(BLOCKED);
                }
                messages.add(rawLine.strip());
            }
            if (messages.isEmpty()) return invalid(BLOCKED);
            if (messages.size() > QueryLimits.MAX_PUBLIC_MESSAGES) return malformed(TOO_MANY_MESSAGES);
            if (!plain.equals(speech)) stamped.add("<" + sender + "> " + plain);
            return new PublicChatReply(PublicChatReplyType.MESSAGE, PLAIN,
                    List.copyOf(messages), List.of(), List.copyOf(stamped), PublicChatControl.FINISH, null,
                    movementSucceeded ? 1 : 0);
        }
        var messages = new ArrayList<String>();
        int count = 0;
        if (mixed) {
            String leading = input.substring(0, mixedOpen.start());
            if (hasInternalOutput(leading)) return invalid(BLOCKED);
            for (String rawLine : leading.split("\\r\\n|\\r|\\n", -1)) {
                String line = Normalizer.normalize(rawLine, Normalizer.Form.NFKC);
                if (line.chars().allMatch(ch -> ch == ' ')) continue;
                if (!SPEECH.matcher(line).matches() || line.codePoints().noneMatch(Character::isLetter)
                        || PROTOCOL.matcher(line.strip()).find() || hasInternalOutput(rawLine)
                        || hasInternalOutput(line)) {
                    return invalid(BLOCKED);
                }
                messages.add(rawLine.strip());
            }
            if (messages.isEmpty()) return invalid(BLOCKED);
            if (messages.size() > QueryLimits.MAX_PUBLIC_MESSAGES) return malformed(TOO_MANY_MESSAGES);
            input = PublicChatMarkupCompat.prepareForTaggedParse(input.substring(mixedOpen.start()));
            count = messages.size();
        } else if (!tagged && input.startsWith("<")) {
            input = PublicChatMarkupCompat.prepareForTaggedParse(input);
        }
        var matcher = (actions != null && actions.size() > 0 ? BLOCK_LOOSE : BLOCK_STRICT).matcher(input);
        var sources = new LinkedHashMap<String, String>();
        var conditions = new LinkedHashMap<String, Map<LuaOutcome, List<String>>>();
        int end = 0;
        boolean silent = false;
        boolean reportedMovement = false;
        int results = 0;
        PublicChatControl control = PublicChatControl.FINISH;
        while (matcher.find()) {
            end = matcher.end();
            if (matcher.group("control") != null) {
                if (end != input.length() || silent) return malformed(CONTROL_CONFLICT);
                control = PublicChatControl.valueOf(matcher.group("control").toUpperCase(Locale.ROOT));
                if (control != PublicChatControl.FINISH && (!sources.isEmpty() || results > 0)) {
                    return malformed(CONTROL_CONFLICT);
                }
                continue;
            }
            if (matcher.group("silence") != null) {
                if (silent) return malformed(CONTROL_CONFLICT);
                silent = true;
                continue;
            }
            String source = matcher.group("source");
            if (source != null) {
                if (sources.size() >= QueryLimits.MAX_PUBLIC_SCRIPTS || source.isBlank()
                        || source.length() > QueryLimits.MAX_PUBLIC_SCRIPT_CHARS || source.indexOf('\0') >= 0
                        || NESTED_BLOCK.matcher(source).find()
                        || sources.putIfAbsent(matcher.group("id"), source) != null) return malformed(INVALID_SCRIPT);
                continue;
            }
            boolean linked = matcher.group("linked") != null;
            boolean result = matcher.group("result") != null;
            if (result) {
                String status = matcher.group("status");
                var action = actions == null || status == null ? null
                        : actions.resolve(matcher.group("ref"), matcher.group("tool"), status);
                if (action == null) {
                    if (actions == null || actions.size() == 0) return invalid(INVALID_RECEIPT);
                } else if (!(movementSucceeded && action != movement
                        && action.getStatus() == PublicActionStatus.SUCCESS
                        && ToolCatalog.isMovement(actions.toolCapability(action.getTool()))
                        && actions.recoveredMovement())) {
                    results++;
                    if (action == movement) reportedMovement = true;
                }
            }
            String rawBody = matcher.group(linked ? "linked" : result ? "result" : "text");
            String body = FORMATTING.matcher(rawBody).replaceAll(" ").strip();
            String text = PublicChatProjection.withoutSender(body, sender).strip();
            if (text.isEmpty()) return malformed(EMPTY_MESSAGE);
            if (hasInternalOutput(rawBody) || !rawBody.equals(body) && hasInternalOutput(body)) return invalid(BLOCKED);
            if (text.contains("<")) return malformed(UNEXPECTED_MARKUP);
            if (++count > QueryLimits.MAX_PUBLIC_MESSAGES) return malformed(TOO_MANY_MESSAGES);
            if (!text.equals(body)) stamped.add("<" + sender + "> " + text);
            if (!linked) {
                messages.add(text);
                continue;
            }
            if (matcher.group("first").equals(matcher.group("second"))) return malformed(INVALID_CONDITION);
            boolean idFirst = "lua".equals(matcher.group("first"));
            String id = matcher.group(idFirst ? "a" : "b");
            var outcome = switch (matcher.group(idFirst ? "b" : "a")) {
                case "success" -> LuaOutcome.SUCCESS;
                case "interrupted" -> LuaOutcome.INTERRUPTED;
                case "failed" -> LuaOutcome.FAILED;
                default -> null;
            };
            if (outcome == null) return malformed(INVALID_CONDITION);
            conditions.computeIfAbsent(id, ignored -> new EnumMap<>(LuaOutcome.class))
                    .computeIfAbsent(outcome, ignored -> new ArrayList<>()).add(text);
        }
        if (end != input.length()) {
            if (input.charAt(end) != '<') return malformed(TRAILING_TEXT);
            boolean broken = input.indexOf('>', end) < 0 || NESTED_BLOCK.matcher(input).region(end, input.length()).lookingAt();
            return malformed(broken ? BROKEN_TAG : UNKNOWN_TAG);
        }
        if (!sources.keySet().containsAll(conditions.keySet())) return malformed(MISSING_SCRIPT);
        if (results > 0 && (silent || !sources.isEmpty())) return malformed(MIXED_RECEIPT);
        if (movementSucceeded && !sources.isEmpty() && results == 0 && !messages.isEmpty()) {
            return malformed(MIXED_RECEIPT);
        }
        if (results == 0 && movementSucceeded && !messages.isEmpty()) results = 1;
        if (sources.isEmpty() && messages.isEmpty()) {
            if (silent) return invalid(EMPTY);
            return new PublicChatReply(PublicChatReplyType.SILENCE, TAGGED,
                    List.of(), List.of(), List.of(), control, null, results);
        }
        if (silent && !sources.isEmpty()) return malformed(CONTROL_CONFLICT);
        var scripts = new ArrayList<PublicChatScript>();
        conditions.values().forEach(branches -> branches.replaceAll((outcome, lines) -> List.copyOf(lines)));
        sources.forEach((id, source) -> {
            var branches = conditions.getOrDefault(id, Map.of());
            scripts.add(new PublicChatScript(source, Map.copyOf(branches)));
        });
        return new PublicChatReply(scripts.isEmpty() ? PublicChatReplyType.MESSAGE : PublicChatReplyType.SCRIPT,
                TAGGED, List.copyOf(messages), List.copyOf(scripts), List.copyOf(stamped), control, null, results);
    }
}
