package mcbot.lua.contrib;

import org.junit.Test;

import static org.junit.Assert.*;

public class LuaMcpContributionsTest {
    @Test public void loadsNoLuaGroupUntilContributed() {
        assertTrue(LuaMcpContributions.load(getClass().getClassLoader()).mcpGroups().isEmpty());
    }
}