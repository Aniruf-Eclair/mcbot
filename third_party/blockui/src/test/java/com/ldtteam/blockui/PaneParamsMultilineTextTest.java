package com.ldtteam.blockui;

import net.minecraft.network.chat.MutableComponent;
import org.junit.Assert;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.List;

/**
 * Guards {@link AbstractTextElement} XML init: raw attribute read must not use {@link PaneParams#getString}
 * before {@link PaneParams#getMultilineText} on the same key (shared {@code propertyCache}).
 */
public class PaneParamsMultilineTextTest
{
    private static PaneParams paneParams(final String xml) throws Exception
    {
        final Document doc = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(new InputSource(new StringReader(xml)));
        final Node element = doc.getDocumentElement();
        return new PaneParams(element);
    }

    @Test
    public void getRawAttributeValueThenMultilineTextMatchesBindingTemplate() throws Exception
    {
        final PaneParams params = paneParams("<text text=\"Hello {name}\"/>");
        final String raw = params.getRawAttributeValue("text");
        final List<MutableComponent> lines = params.getMultilineText("text");

        Assert.assertEquals("Hello {name}", raw);
        Assert.assertEquals(1, lines.size());
        Assert.assertEquals("Hello ", lines.get(0).getString());
    }

    @Test
    public void getStringBeforeMultilineTextPollutesCache() throws Exception
    {
        final PaneParams params = paneParams("<text text=\"Hello {name}\"/>");
        Assert.assertEquals("Hello {name}", params.getString("text"));

        try
        {
            params.getMultilineText("text");
            Assert.fail("expected ClassCastException from polluted property cache");
        }
        catch (final ClassCastException expected)
        {
            // documented regression; AbstractTextElement must use getRawAttributeValue instead
        }
    }
}