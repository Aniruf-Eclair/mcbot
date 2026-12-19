package mcbot.agent.runtime;

import mcbot.agent.AgentTest;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Map;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.runtime.domain.ToolExecutionResult;
import mcbot.agent.runtime.enums.LuaOutcome;
import mcbot.agent.runtime.enums.PublicChatControl;
import mcbot.agent.runtime.enums.PublicChatParseIssue;
import mcbot.agent.runtime.enums.PublicChatReplyFormat;
import mcbot.agent.runtime.enums.PublicChatReplyType;
import mcbot.agent.tool.enums.PublicToolIssue;
import mcbot.common.contrib.ToolContributionIndex.Group;
import mcbot.mcp.catalog.domain.ToolDefinition;
import mcbot.mcp.catalog.enums.ToolCapability;
import org.junit.Test;

public class PublicChatReplyParserTest extends AgentTest {
    @Test public void explicitControlIsOptionalUniqueAndLast() {
        for (var control : PublicChatControl.values()) {
            String marker = "<" + control.name().toLowerCase(java.util.Locale.ROOT) + "/>";
            assertEquals(control, PublicChatReplyParser.parse(marker).getControl());
            assertEquals(control, PublicChatReplyParser.parse("<message>好的</message>" + marker).getControl());
            for (var invalid : List.of(marker + "<message>好的</message>", marker + marker, marker + "<wait/>",
                    "<silence/>" + marker, "<message>好" + marker, "好" + marker, marker + "好")) {
                assertEquals(invalid, PublicChatReplyType.INVALID, PublicChatReplyParser.parse(invalid).getType());
            }
        }
        for (var raw : List.of("我在", "<message>我在</message>")) {
            assertEquals(PublicChatControl.FINISH, PublicChatReplyParser.parse(raw).getControl());
        }
        for (var raw : List.of("<continue>", "<lua id=\"a\">return 1</lua><continue/>",
                "<lua id=\"a\">return '<wait/>'</lua>", "<message>启动</message><finish/><continue/>")) {
            assertEquals(raw, PublicChatReplyType.INVALID, PublicChatReplyParser.parse(raw).getType());
        }
    }

    @Test public void onlyAnExactLeadingStampCanBeRemovedAndNeverPromoteTheBodyToMarkup() {
        for (String stamp : List.of("<Dev> ", "&lt;Dev&gt; ")) {
            assertEquals(List.of("又来？"), PublicChatReplyParser.parse(stamp + "又来？", "Dev").getMessages());
            var multiline = PublicChatReplyParser.parse(stamp + "hi\nthere", "Dev");
            assertEquals(PublicChatReplyType.MESSAGE, multiline.getType());
            assertEquals(PublicChatReplyFormat.PLAIN, multiline.getFormat());
            assertEquals(List.of("hi", "there"), multiline.getMessages());
            for (String unsafe : List.of("", "  ", "/say hello", "<silence/>",
                    "<message>发言</message>", "<lua id=\"a\">return true</lua>", "<tool/>")) {
                var parsed = PublicChatReplyParser.parse(stamp + unsafe, "Dev");
                assertEquals(unsafe, PublicChatReplyType.INVALID, parsed.getType());
            }
        }
        for (String name : List.of("think", "MESSAGE", "lua", "tool_call", "silence", "analysis", "system")) {
            var parsed = PublicChatReplyParser.parse("<message><" + name + "> 草稿</message>", name);
            assertEquals(name, PublicChatReplyType.INVALID, parsed.getType());
        }
        for (String body : List.of("&lt;dev&gt; 你好", "&lt;Dev&gt;正文", "引用 &lt;Dev&gt; 正文",
                "&amp; &lt; 3 &gt;", "&lt;Dev_1&gt; 正文")) {
            assertEquals(List.of(body), PublicChatReplyParser.parse("<message>" + body + "</message>", "Dev").getMessages());
        }
        assertEquals(PublicChatReplyType.INVALID,
                PublicChatReplyParser.parse("<message><Other> 你好</message>", "Dev").getType());
    }

    @Test public void toleratesMsgAndMessageTagAliasesAndStripsMetadata() {
        assertEquals(List.of("在"), PublicChatReplyParser.parse("<msg>在</msg>").getMessages());
        assertEquals(List.of("在"), PublicChatReplyParser.parse("<messsage>在</message>").getMessages());
        assertEquals(List.of("你好"), PublicChatReplyParser.parse("<message id=\"m1\">你好</message>").getMessages());
        assertEquals(List.of("正文还在"),
                PublicChatReplyParser.parse("<msg><timestamp/>正文还在</msg>").getMessages());
        assertEquals(List.of("你好"),
                PublicChatReplyParser.parse("<timestamp/><msg>你好</msg>").getMessages());
        assertEquals(PublicChatParseIssue.UNKNOWN_TAG,
                PublicChatReplyParser.parse("<PRIVATE/>").getParseIssue());
    }

    @Test public void receiptAttributesCannotBeStrippedAsSpeechMetadata() {
        for (var text : List.of(
                "<message ref=\"1\" on=\"success\">到了</message>",
                "<message  ref=\"1\">到了</message>",
                "<message id=\"x\" ref=\"1\" on=\"success\">到了</message>",
                "<message id=\"x\"ref=\"1\">到了</message>",
                "<message   on=\"success\" ref=\"1\">到了</message>",
                "<message id=\"x\" tool=\"walk\">到了</message>",
                "<msg REF=\"1\" on=\"success\">到了</msg>",
                "<message ref=\"1\" on=\"success\" ref=\"2\">到了</message>",
                "<message ref=\"1\" on=\"success\">到了")) {
            var reply = PublicChatReplyParser.parse(text);
            assertEquals(text, PublicChatReplyType.INVALID, reply.getType());
            assertTrue(reply.getMessages().isEmpty());
        }
    }

    @Test public void repairsOnlyAnUnambiguousFinalBlockAndSpeechWinsOverSilence() {
        for (String raw : List.of("<silence/>", "  <SILENCE> ", "<silence />")) {
            var reply = PublicChatReplyParser.parse(raw);
            assertEquals(PublicChatReplyType.INVALID, reply.getType());
            assertEquals(PublicChatReplyFormat.EMPTY, reply.getFormat());
            assertTrue(reply.getMessages().isEmpty());
        }
        var reply = PublicChatReplyParser.parse(
                "  <Message> 你好\n世界 </message> <silence/> \n<MESSAGE>我§a在 ");
        assertEquals(PublicChatReplyType.MESSAGE, reply.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, reply.getFormat());
        assertEquals(List.of("你好 世界", "我 在"), reply.getMessages());
        assertEquals(List.of("ok"), PublicChatReplyParser.parse("<message>ok</message><silence/>").getMessages());
    }

    @Test public void acceptsOneOrdinaryLineIfTheModelOmitsTheMessageTag() {
        for (String raw : List.of("plain text", "（甩尾巴）我在，怎么啦？", "哼……才、才没有——",
                "I'm here! What's up?", "I think so.", "我在想你说的是哪座山。", "走呀🌱")) {
            var reply = PublicChatReplyParser.parse("  " + raw + "  ");
            assertEquals(raw, PublicChatReplyType.MESSAGE, reply.getType());
            assertEquals(PublicChatReplyFormat.PLAIN, reply.getFormat());
            assertEquals(List.of(raw), reply.getMessages());
        }
    }

    @Test public void acceptsMultiLinePlainTextAsSeparateMessages() {
        var reply = PublicChatReplyParser.parse("哼，虚惊一场。\n刚才北边那声动静...\n没危险，继续待着啦。");
        assertEquals(PublicChatReplyType.MESSAGE, reply.getType());
        assertEquals(PublicChatReplyFormat.PLAIN, reply.getFormat());
        assertEquals(List.of("哼，虚惊一场。", "刚才北边那声动静...", "没危险，继续待着啦。"), reply.getMessages());
        assertEquals(PublicChatControl.FINISH, reply.getControl());
        assertEquals(0, reply.getReceiptCount());

        for (String raw : List.of("第一句\r\n第二句\r第三句", "第一句\r\n第二句\n第三句", "第一句\r第二句\r\n第三句")) {
            var lineBreaks = PublicChatReplyParser.parse(raw);
            assertEquals(raw, PublicChatReplyType.MESSAGE, lineBreaks.getType());
            assertEquals(raw, PublicChatReplyFormat.PLAIN, lineBreaks.getFormat());
            assertEquals(raw, List.of("第一句", "第二句", "第三句"), lineBreaks.getMessages());
        }

        var spaced = PublicChatReplyParser.parse("\n 第一句 \n\n  第二句  \n");
        assertEquals(PublicChatReplyType.MESSAGE, spaced.getType());
        assertEquals(PublicChatReplyFormat.PLAIN, spaced.getFormat());
        assertEquals(List.of("第一句", "第二句"), spaced.getMessages());

        var allowedEmpty = PublicChatReplyParser.parse("第一句\n   \n第二句");
        assertEquals(List.of("第一句", "第二句"), allowedEmpty.getMessages());
    }

    @Test public void rejectsUnsafeMultiLinePlainTextAsAWhole() {
        for (String raw : List.of("第一句\n§a第二句", "第一句\n\u0000第二句", "第一句\n\t第二句",
                "第一句\n第二句\u0085第三句", "第一句\n第二句\u2028第三句", "第一句\n第二句\u2029第三句",
                "第一句\n＜Bob＞ 嗨", "第一句\nanalysis private", "第一句\n/say hello",
                "第一句\nprint('hello')", "第一句\n<memory>secret", "第一句\n……")) {
            var reply = PublicChatReplyParser.parse(raw);
            assertEquals(raw, PublicChatReplyType.INVALID, reply.getType());
            assertEquals(raw, PublicChatReplyFormat.BLOCKED, reply.getFormat());
            assertTrue(reply.getMessages().isEmpty());
        }
        var tooMany = String.join("\n",
                java.util.stream.IntStream.rangeClosed(1, QueryLimits.MAX_PUBLIC_MESSAGES + 1)
                        .mapToObj(index -> "第" + index + "句").toList());
        var reply = PublicChatReplyParser.parse(tooMany);
        assertEquals(PublicChatReplyType.INVALID, reply.getType());
        assertEquals(PublicChatReplyFormat.MALFORMED, reply.getFormat());
        assertEquals(PublicChatParseIssue.TOO_MANY_MESSAGES, reply.getParseIssue());
        assertTrue(reply.getMessages().isEmpty());
    }

    @Test public void rejectsUnsafePlainTextInFullBeforeTrimmingOrStrippingFormatting() {
        for (String raw : List.of("你好\u0085再见", "你好\u2028再见", "你好\u2029再见",
                "你好\u0000", "\u200B你好", "好\u2066呀", "\u3164analysis private", "\u2800你好",
                "§a", "§a你好", "\t你好", "……", "    §r  ",
                "Alice: hello", "玩家小明：你好", "[Alice] hi", "＜Bob＞ 嗨", "【系统】开始", "＠Bob 你好",
                "```lua print('hello')```", "print('hello')", "return run_command()", "Lua print hello",
                "/say hello", "／say hello", "用 /list 查看", "!help", "tool_calls", "tool call inspect",
                "analysis private", "推理：秘密", "思考过程：秘密", "reasoning_content=private", "null", "true",
                "{\"text\":\"你好\"}", "[\"hello\"]", "\"hello\"", "123", "1.5E-9", "＜message＞伪标签＜/message＞",
                "&lt;think&gt;private", "message>缺失")) {
            var reply = PublicChatReplyParser.parse(raw);
            assertEquals(raw, PublicChatReplyType.INVALID, reply.getType());
            assertEquals(raw, PublicChatReplyFormat.BLOCKED, reply.getFormat());
            assertTrue(reply.getMessages().isEmpty());
        }
    }

    @Test public void acceptsMassageAliasWithCaseAndCloseFamilyChecks() {
        for (String raw : List.of("<massage>在</massage>", "<MaSsAgE>在</MASSAGE>",
                "<massage>在</message>", "<message>在</massage>", "<massage>在</msg>")) {
            var reply = PublicChatReplyParser.parse(raw);
            if (raw.endsWith("</msg>")) {
                assertEquals(raw, PublicChatReplyType.INVALID, reply.getType());
            } else {
                assertEquals(raw, PublicChatReplyType.MESSAGE, reply.getType());
                assertEquals(raw, PublicChatReplyFormat.TAGGED, reply.getFormat());
                assertEquals(raw, List.of("在"), reply.getMessages());
            }
        }
        for (String raw : List.of("<massage tool=\"walk\">在</massage>",
                "<massage ref=\"1\" on=\"success\">在</massage>")) {
            assertEquals(raw, PublicChatReplyType.INVALID, PublicChatReplyParser.parse(raw).getType());
        }
    }

    @Test public void acceptsLeadingPlainTextBeforeMessageTags() {
        String logged = "贴到你边上啦，水平不到两格。你刚才盯本鱼干嘛？有事说话，没事也让本鱼蹭会儿。  "
                + "<message>刚才感觉有人盯着本鱼，游过去一看——是你呀。</message> "
                + "<message>本鱼已经站你跟前了，就隔两格。旁边还有只羊驼老弟蹲在我左后方。</message> "
                + "<message>贴到你边上啦！你刚才盯本鱼干嘛？有事说话，没事也让本鱼蹭会儿。</message><wait/>";
        var reply = PublicChatReplyParser.parse(logged);
        assertEquals(PublicChatReplyType.MESSAGE, reply.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, reply.getFormat());
        assertEquals(PublicChatControl.WAIT, reply.getControl());
        assertEquals(List.of(
                "贴到你边上啦，水平不到两格。你刚才盯本鱼干嘛？有事说话，没事也让本鱼蹭会儿。",
                "刚才感觉有人盯着本鱼，游过去一看——是你呀。",
                "本鱼已经站你跟前了，就隔两格。旁边还有只羊驼老弟蹲在我左后方。",
                "贴到你边上啦！你刚才盯本鱼干嘛？有事说话，没事也让本鱼蹭会儿。"), reply.getMessages());

        var mixed = PublicChatReplyParser.parse("发言<message>混合</message>");
        assertEquals(PublicChatReplyType.MESSAGE, mixed.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, mixed.getFormat());
        assertEquals(List.of("发言", "混合"), mixed.getMessages());

        var multiline = PublicChatReplyParser.parse("第一句\r\n  第二句  \n\n<msg>第三句</msg><massage>第四句</massage>");
        assertEquals(PublicChatReplyType.MESSAGE, multiline.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, multiline.getFormat());
        assertEquals(List.of("第一句", "第二句", "第三句", "第四句"), multiline.getMessages());
        assertEquals(PublicChatControl.FINISH, multiline.getControl());
    }

    @Test public void rejectsUnsafeLeadingPlainTextBeforeMessageTags() {
        for (String raw : List.of("§a你好<message>好的</message>", "/say hello<message>好的</message>",
                "你好<PRIVATE/><message>好的</message>", "analysis private<message>好的</message>",
                "你好<memory>secret<message>好的</message>", "你好\n§c坏<message>好的</message>")) {
            var reply = PublicChatReplyParser.parse(raw);
            assertEquals(raw, PublicChatReplyType.INVALID, reply.getType());
            assertEquals(raw, PublicChatReplyFormat.BLOCKED, reply.getFormat());
            assertTrue(reply.getMessages().isEmpty());
        }
        String tooMany = "开头<message>第一句</message>"
                + "<message>后续</message>".repeat(QueryLimits.MAX_PUBLIC_MESSAGES - 1);
        var reply = PublicChatReplyParser.parse(tooMany);
        assertEquals(PublicChatReplyType.INVALID, reply.getType());
        assertEquals(PublicChatReplyFormat.MALFORMED, reply.getFormat());
        assertEquals(PublicChatParseIssue.TOO_MANY_MESSAGES, reply.getParseIssue());
        assertTrue(reply.getMessages().isEmpty());

        var silence = PublicChatReplyParser.parse("text<silence/>");
        assertEquals(PublicChatReplyType.INVALID, silence.getType());
        assertTrue(silence.getMessages().isEmpty());
    }

    @Test public void malformedOrMixedMarkupRejectsTheWholeTurn() {
        assertEquals(PublicChatReplyType.INVALID, PublicChatReplyParser.parse(null).getType());
        assertEquals(PublicChatReplyFormat.EMPTY, PublicChatReplyParser.parse(" \n ").getFormat());
        assertEquals(PublicChatReplyFormat.MALFORMED, PublicChatReplyParser.parse("<message>").getFormat());
        for (String raw : List.of("", " ", "<message>", "<message> §c </message>",
                "<unknown/>", "<silence>hidden", "text<silence/>", "<message>ok</message>draft",
                "<message>ok</message><lua>private</lua>", "<message lua=\"l1\">hello</message>",
                "<message><think>private</think></message>", "<tool_call>run_command</tool_call>",
                "<message>a<message>b</message></message>", "<message>hello</messag",
                "<message>first<silence/>", "<message>ok</message>".repeat(QueryLimits.MAX_PUBLIC_MESSAGES + 1))) {
            var reply = PublicChatReplyParser.parse(raw);
            assertEquals(raw, PublicChatReplyType.INVALID, reply.getType());
            assertTrue(reply.getMessages().isEmpty());
        }
    }

    @Test public void malformedDiagnosticsNeverCarryRejectedTextTagsOrScripts() {
        malformed("<PRIVATE/>", PublicChatParseIssue.UNKNOWN_TAG);
        malformed("<message>PRIVATE</messag", PublicChatParseIssue.BROKEN_TAG);
        malformed("<message>PRIVATE<wait/></message>", PublicChatParseIssue.BROKEN_TAG);
        malformed("<message>ok</message>PRIVATE", PublicChatParseIssue.TRAILING_TEXT);
        malformed("<wait/><finish/>", PublicChatParseIssue.CONTROL_CONFLICT);
        malformed("<message></message>", PublicChatParseIssue.EMPTY_MESSAGE);
        malformed("<message><PRIVATE> 你好</message>", PublicChatParseIssue.UNEXPECTED_MARKUP);
        malformed("<message>PRIVATE</message>".repeat(QueryLimits.MAX_PUBLIC_MESSAGES + 1),
                PublicChatParseIssue.TOO_MANY_MESSAGES);
        malformed("<lua id=\"a\">PRIVATE</lua>".repeat(2), PublicChatParseIssue.INVALID_SCRIPT);
        malformed("<message lua=\"a\" on=\"PRIVATE\">ok</message>", PublicChatParseIssue.INVALID_CONDITION);
        malformed("<message lua=\"PRIVATE\" on=\"success\">ok</message>", PublicChatParseIssue.MISSING_SCRIPT);
    }

    private static void malformed(String raw, PublicChatParseIssue issue) {
        var parsed = PublicChatReplyParser.parse(raw);
        assertEquals(PublicChatReplyType.INVALID, parsed.getType());
        assertEquals(PublicChatReplyFormat.MALFORMED, parsed.getFormat());
        assertEquals(issue, parsed.getParseIssue());
        assertFalse(parsed.toString().contains("PRIVATE"));
    }

    @Test public void resolvesOnlyThisRepliesIdsWithoutRewritingLua() {
        var source = "  assert(1 < 2)\nreturn '&lt;'  ";
        var parsed = PublicChatReplyParser.parse("""
                <message on="failed" lua="first">失败</message>
                <lua id="first">%s</lua>
                <message lua="first" on="failed">再试试</message>
                <lua id="second">return false</lua>
                """.formatted(source));
        assertEquals(PublicChatReplyType.SCRIPT, parsed.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, parsed.getFormat());
        var first = parsed.getScripts().get(0);
        assertEquals(source, first.getSource());
        assertEquals(List.of("失败", "再试试"), first.getMessages().get(LuaOutcome.FAILED));
        assertTrue(parsed.getScripts().get(1).getMessages().isEmpty());
        assertFalse(parsed.toString().contains("assert"));
    }

    @Test public void allowsVerifiedReceiptBlocksAlongsideOrdinarySpeech() {
        var walk = new ToolDefinition("walk", "Walk", Group.ACTION, ToolCapability.WALK, Map.of(), null, null);
        var actions = new PublicActions(false);
        actions.reserve("sys", List.of(walk), 1);
        actions.record(new ToolExecutionResult("walk", "", PublicToolIssue.WALK_FAILED),
                Map.of("angle", 0, "distance", 2));
        String ref = actions.prompt("sys").substring(actions.prompt("sys").lastIndexOf('\n') + 1).split(" ")[0];
        var parsed = PublicChatReplyParser.parse(
                "<message tool=\"walk\" ref=\"" + ref + "\" on=\"failed\">只走了一点。</message>"
                        + "<message>要我再试一次吗？</message>",
                "Dev", actions);
        assertEquals(PublicChatReplyType.MESSAGE, parsed.getType());
        assertEquals(PublicChatReplyFormat.TAGGED, parsed.getFormat());
        assertEquals(List.of("只走了一点。", "要我再试一次吗？"), parsed.getMessages());
        assertEquals(1, parsed.getReceiptCount());
        assertNull(parsed.getParseIssue());
    }

    @Test public void looseReceiptsStillPublishPlayerFacingMessageAfterSuccessfulMove() {
        var move = new ToolDefinition("move_to", "Move", Group.ACTION, ToolCapability.MOVE_TO, Map.of(), null, null);
        var arrival = PublicToolReceipts.checked(new ToolExecutionResult("move_to", """
                {"success":true,"outcome":"APPROACHED","stage":"EXECUTION","started":true}
                """, null));
        var actions = new PublicActions(false);
        actions.reserve("sys", List.of(move), 1);
        actions.record(arrival, Map.of());
        String speech = "跟上了！又走了二十来格，就在你边上。";
        var parsed = PublicChatReplyParser.parse("<message>" + speech + "</message><finish/>", "Dev", actions);
        assertEquals(PublicChatReplyType.MESSAGE, parsed.getType());
        assertEquals(List.of(speech), parsed.getMessages());
        assertEquals(PublicChatControl.FINISH, parsed.getControl());
        assertEquals(1, parsed.getReceiptCount());
    }

    @Test public void implicitReceiptRequiresOnlyOneVerifiedMovementAndSafeSpeechWithoutAttributes() {
        var move = new ToolDefinition("move_to", "Move", Group.ACTION, ToolCapability.MOVE_TO, Map.of(), null, null);
        var observe = new ToolDefinition("perception", "Scene", Group.SENSE, ToolCapability.PERCEPTION, Map.of(), null, null);
        var command = new ToolDefinition("run_command", "Command", Group.CHAT, ToolCapability.COMMAND, Map.of(), null, null);
        var arrival = PublicToolReceipts.checked(new ToolExecutionResult("move_to", """
                {"success":true,"outcome":"ARRIVED","stage":"EXECUTION","started":true}
                """, null));
        var actions = new PublicActions(false);
        actions.reserve("sys", List.of(move, observe, command), 3);
        actions.record("perception", null);
        actions.record(arrival, Map.of());
        actions.record("perception", null);
        for (var text : List.of(
                "到了", "<message>到了</message>", "<message ref=\"2\" on=\"success\">到了</message>",
                "<message ref=\"1\" on=\"success\">到了</message>",
                "<message ref=\"2\" on=\"failed\">到了</message>",
                "<message tool=\"walk\" ref=\"2\" on=\"success\">到了</message>",
                "<message ref=\"2\">到了</message>", "<message on=\"success\">到了</message>",
                "<message tool=\"move_to\">到了</message>",
                "<message>到了</message><wait/>", "<message>到了</message><finish/>",
                "<message>到了</message><continue/>", "<message>到了</message><silence/>",
                "<message>到了</message><message ref=\"1\" on=\"success\">看过了</message>")) {
            var reply = PublicChatReplyParser.parse(text, "Dev", actions);
            assertEquals(text, PublicChatReplyType.MESSAGE, reply.getType());
            assertTrue(reply.getReceiptCount() >= 1);
            if (text.contains("看过了")) {
                assertEquals(List.of("到了", "看过了"), reply.getMessages());
            } else {
                assertEquals(List.of("到了"), reply.getMessages());
            }
            if (text.endsWith("<continue/>")) {
                assertEquals(PublicChatControl.CONTINUE, reply.getControl());
            }
        }
        for (var extra : List.of("run_command", "perception", "move_to")) {
            var mixed = new PublicActions(false);
            mixed.reserve("sys", List.of(move, observe, command), 2);
            mixed.record(arrival, Map.of());
            mixed.record(extra, extra.equals("perception") ? PublicToolIssue.TIMEOUT : null);
            var reply = PublicChatReplyParser.parse("到了", "Dev", mixed);
            assertEquals(extra, PublicChatReplyType.MESSAGE, reply.getType());
            assertEquals(List.of("到了"), reply.getMessages());
        }
        for (var text : List.of(
                "<message>到了</message><lua id=\"x\">return 1</lua>",
                "<message>到了</message>尾巴",
                "<Other> 到了", "analysis private", "/say hi", "tool call move",
                "<message><Other> 到了</message>", "<message>analysis private</message>", "<message>/say hi</message>")) {
            var reply = PublicChatReplyParser.parse(text, "Dev", actions);
            assertEquals(text, PublicChatReplyType.INVALID, reply.getType());
            assertEquals(0, reply.getReceiptCount());
        }
        var multiline = PublicChatReplyParser.parse("到了\n再走", "Dev", actions);
        assertEquals(PublicChatReplyType.MESSAGE, multiline.getType());
        assertEquals(PublicChatReplyFormat.PLAIN, multiline.getFormat());
        assertEquals(List.of("到了", "再走"), multiline.getMessages());
        assertEquals(1, multiline.getReceiptCount());
    }

    @Test public void shortReferencesResolveOnlyThisQueriesRealActionsAndLatestMovement() {
        var walk = new ToolDefinition("walk", "Walk", Group.ACTION, ToolCapability.WALK, Map.of(), null, null);
        var observe = new ToolDefinition("perception", "Scene", Group.SENSE, ToolCapability.PERCEPTION, Map.of(), null, null);
        var actions = new PublicActions(false);
        actions.reserve("sys", List.of(walk, observe), 2);
        actions.record("walk", null);
        actions.record("perception", null);
        String success = "<message ref=\"1\" on=\"success\">走完了</message>";
        assertEquals(PublicChatReplyType.MESSAGE, PublicChatReplyParser.parse(success, "Dev", actions).getType());
        for (String reference : List.of("2", "0", "01", "3", "-1", "incorrect-1", "99999999999999999999")) {
            assertEquals(PublicChatReplyType.MESSAGE,
                    PublicChatReplyParser.parse(success.replace("1", reference), "Dev", actions).getType());
            assertEquals(List.of("走完了"),
                    PublicChatReplyParser.parse(success.replace("1", reference), "Dev", actions).getMessages());
        }
        actions.reserve("sys", List.of(walk, observe), 1);
        actions.record("walk", PublicToolIssue.WALK_FAILED);
        String failed = "<message ref=\"3\" on=\"failed\">第二段没走完</message>";
        assertEquals(PublicChatReplyType.MESSAGE, PublicChatReplyParser.parse(failed, "Dev", actions).getType());
        for (String text : List.of(success, failed.replace("failed", "success"),
                failed.replace("ref=", "tool=\"perception\" ref="))) {
            var loose = PublicChatReplyParser.parse(text, "Dev", actions);
            assertEquals(PublicChatReplyType.MESSAGE, loose.getType());
            assertFalse(loose.getMessages().isEmpty());
        }
        var other = new PublicActions(false);
        other.record(null, PublicToolIssue.UNKNOWN);
        other.record("lua", null);
        assertNull(other.resolve("1", null, "unknown"));
        assertNull(other.resolve("2", null, "success"));
    }

    @Test public void doesNotGuessExecutionAttributesOrRepairBrokenScriptBoundaries() {
        String script = "<lua id=\"a\">return true</lua>";
        String success = "<message lua=\"a\" on=\"success\">ok</message>";
        var batch = new StringBuilder();
        for (int i = 0; i <= QueryLimits.MAX_PUBLIC_SCRIPTS; i++) {
            batch.append("<lua id=\"a").append(i).append("\">return true</lua>");
        }
        for (String invalid : List.of(
                success, script + script, "<lua id=\"x\"> </lua>", "<lua id=\"x\">return true",
                batch.toString(), script + "<tool>run</tool>",
                script + success.replace("success", "return"), script + success.replace("lua=", "on="),
                script + success.replace("\"a\"", "\"A\""), script + success.replace(" lua=\"a\"", ""),
                script + success.replace("</message>", ""), script + "<silence/>",
                script + success.repeat(QueryLimits.MAX_PUBLIC_MESSAGES + 1),
                "<lua id=\"x\">" + "x".repeat(QueryLimits.MAX_PUBLIC_SCRIPT_CHARS + 1) + "</lua>")) {
            var parsed = PublicChatReplyParser.parse("<message>hello</message>" + invalid);
            assertEquals(PublicChatReplyType.INVALID, parsed.getType());
            assertEquals(PublicChatReplyFormat.MALFORMED, parsed.getFormat());
            assertTrue(parsed.getMessages().isEmpty() && parsed.getScripts().isEmpty());
        }
    }
}
