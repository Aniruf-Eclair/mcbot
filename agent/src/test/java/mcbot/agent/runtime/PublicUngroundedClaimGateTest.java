package mcbot.agent.runtime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PublicUngroundedClaimGateTest {

    @Test public void skipsWhenToolsRanOrNoneOffered() {
        assertFalse(PublicUngroundedClaimGate.blocksZeroToolTurn(true, true, "我这就上来。"));
        assertFalse(PublicUngroundedClaimGate.blocksZeroToolTurn(false, false, "我这就上来。"));
        assertTrue(PublicUngroundedClaimGate.blocksZeroToolTurn(false, true, "我这就上来。"));
    }

    @Test public void blocksUngroundedActionClaimsWithoutReceipt() {
        for (String line : new String[] {
                "来了来了，本鱼正往上爬。",
                "我这就上来。",
                "这就爬，等我。",
                "玩家让我上去找他，我还在下面。先过去。",
                "我在 y=100，玩家在 113 附近，差 13 格。先往他那边靠。",
                "我已经看完周围了。",
                "我这就去挖。" }) {
            assertTrue(line, PublicUngroundedClaimGate.isUngroundedActionClaim(line));
        }
    }

    @Test public void allowsDenialsQuestionsAndConditionals() {
        for (String line : new String[] {
                "刚才想上去找你，结果我还在下面呢。你在哪？喊一声本鱼就爬。",
                "怎么啦？",
                "我还在下面。",
                "我还没挖。",
                "我没有看。" }) {
            assertFalse(line, PublicUngroundedClaimGate.isUngroundedActionClaim(line));
        }
    }
}