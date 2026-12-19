package com.ldtteam.blockui.binding;

import org.junit.Assert;
import org.junit.Test;

public class BindingTextParserTest
{
    @Test
    public void replacesContextPlaceholdersAfterSkippingI18nSyntax()
    {
        final String raw = "Hello {name}";
        final BindingContext ctx = BindingContexts.builder().put("name", "Steve").build();
        final String parsed = BindingTextParser.parseRawText(raw, ctx);
        Assert.assertEquals("Hello Steve", parsed);
    }

    @Test
    public void missingKeyBecomesEmptyString()
    {
        final String parsed = BindingTextParser.parseRawText("Hi {missing}", BindingContexts.empty());
        Assert.assertEquals("Hi ", parsed);
    }
}