package mcbot.platform.ui;

import java.util.Map;
import org.junit.Assert;
import org.junit.Test;

public class UiTemplateContextTest {

    static class Host {
        @Bind(password = true) public String password = "hidden";
        public String title = "Hi";
        public int count = 3;
        public Integer optional = 7;
        public Integer empty = null;
        private String hidden = "nope";
        public double ignored = 1.5;
    }

    @Test
    public void bindsPublicStringAndIntegerFields() {
        Map<String, String> ctx = UiTemplateContext.templateFieldsFromHost(new Host());
        Assert.assertEquals("Hi", ctx.get("title"));
        Assert.assertEquals("3", ctx.get("count"));
        Assert.assertEquals("7", ctx.get("optional"));
        Assert.assertEquals("", ctx.get("empty"));
        Assert.assertFalse(ctx.containsKey("hidden"));
        Assert.assertFalse(ctx.containsKey("password"));
        Assert.assertEquals("", UiTemplateContext.templateValueByName(new Host(), "password"));
        Assert.assertFalse(ctx.containsKey("ignored"));
    }
}