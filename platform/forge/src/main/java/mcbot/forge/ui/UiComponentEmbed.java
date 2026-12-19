package mcbot.forge.ui;

import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneParams;
import com.ldtteam.blockui.binding.BindingContext;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.View;
import mcbot.platform.ui.UiException;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.UiResourceNames;
import mcbot.platform.ui.UiTemplateContext;
import mcbot.platform.ui.annotation.Ui;
import net.minecraft.resources.ResourceLocation;

final class UiComponentEmbed {
    private UiComponentEmbed() {}

    static Pane create(final PaneParams params) {
        final View parentView = params.getParentView();
        if (parentView == null) {
            throw new UiException("UI component <" + params.getType() + "> requires a parent view");
        }
        final UiHost parentHost = UiHosts.owningHost(parentView);
        if (parentHost == null) {
            throw new UiException("Cannot resolve parent UiHost for <" + params.getType() + ">");
        }

        final UiHost child;
        if ("slot".equals(params.getType())) {
            child = parentHost.slot(params.getString("id"));
        } else {
            var type = UiComponentRegistry.hostClass(params.getType());
            if (type == null) throw new UiException("Unknown UI component tag <" + params.getType() + ">");
            child = UiRuntime.newHost(type);
            ForgeUiAttributeProps.apply(params, child, parentHost);
        }

        final BOWindow owningWindow = UiHosts.owningWindow(parentView);
        if (owningWindow == null) {
            throw new UiException("Embedded component requires an open BlockUI window");
        }

        final UiComponentView embedRoot = new UiComponentView(params, child);
        params.setParentView(embedRoot);
        loadChildXml(child.getClass(), embedRoot, child, owningWindow);
        UiRuntime.mountEmbedded(child, embedRoot, parentHost);
        return embedRoot;
    }

    private static void loadChildXml(
            final Class<? extends UiHost> hostClass,
            final View embedRoot,
            final UiHost child,
            final BOWindow owningWindow) {
        final Ui ui = hostClass.getAnnotation(Ui.class);
        if (ui == null) {
            throw new UiException("Missing @Ui on " + hostClass.getName());
        }
        final ResourceLocation xml = ResourceLocation.tryParse(UiResourceNames.xmlResourceId(hostClass, ui));
        final BindingContext childContext =
                ForgeUiBindings.bindingContext(UiTemplateContext.templateFieldsFromHost(child));
        embedRoot.setWindow(owningWindow);
        final BindingContext previous = owningWindow.getBindingContext();
        owningWindow.setBindingContext(childContext);
        try {
            Loader.createFromXMLFile(xml, embedRoot);
        } finally {
            owningWindow.setBindingContext(previous);
        }
    }
}