package com.ldtteam.blockui.views;

import com.ldtteam.blockui.PaneParams;
import com.ldtteam.blockui.views.BOWindow.WindowRenderType;
import org.junit.Test;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class WindowRenderTypeTest
{
    @Test
    public void fitGuiRequiresExplicitWindowType() throws Exception
    {
        final Element window = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument().createElement("window");
        final WindowRenderType fallback = WindowRenderType.OVERSIZED_VANILLA;
        assertSame(fallback, new PaneParams(window).getEnum("type", WindowRenderType.class, fallback));
        window.setAttribute("type", "FIT_GUI");
        assertSame(WindowRenderType.FIT_GUI, new PaneParams(window).getEnum("type", WindowRenderType.class, fallback));
    }

    @Test
    public void fitsWholeMultiplesWithinFramebufferAndGuiScale()
    {
        // An 854 x 480 Retina window has a 1708 x 960 framebuffer.
        assertEquals(3.0, WindowRenderType.fitGuiScale(1708, 960, 4, 414, 248), 0.0);
        assertEquals(4.0, WindowRenderType.fitGuiScale(1920, 1080, 4, 414, 248), 0.0);
        assertEquals(2.0, WindowRenderType.fitGuiScale(1920, 1080, 2, 414, 248), 0.0);
        assertEquals(1.0, WindowRenderType.fitGuiScale(1280, 720, 1, 414, 248), 0.0);
    }

    @Test
    public void smallFramesKeepMarginsWithoutDroppingToOneOrClipping()
    {
        assertEquals(1.875, WindowRenderType.fitGuiScale(854, 480, 2, 414, 248), 0.0);
        assertEquals(320.0 / 422, WindowRenderType.fitGuiScale(320, 240, 1, 414, 248), 0.0);
    }
}
