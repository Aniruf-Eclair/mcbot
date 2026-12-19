package mcbot.forge.ui;

import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.View;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;
import mcbot.platform.ui.Bind;
import mcbot.platform.ui.UiException;
import mcbot.platform.ui.UiFieldParsing;
import mcbot.platform.ui.UiHost;
import mcbot.platform.ui.UiResourceNames;
import mcbot.platform.ui.UiTemplateContext;
import mcbot.platform.ui.annotation.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class UiRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger(UiRuntime.class);

    private UiRuntime() {}

    static <H extends UiHost> H show(Class<H> hostClass, Consumer<H> setup) {
        final H host = newHost(hostClass);
        setup.accept(host);
        final Minecraft game = Minecraft.getInstance();
        game.submit(() -> openOnClient(host));
        return host;
    }

    static <H extends UiHost> H newHost(Class<H> hostClass) {
        try {
            return hostClass.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new UiException("UI host requires a public no-arg constructor: " + hostClass.getName(), e);
        }
    }

    static void close(UiHost host) {
        final ForgeUiHostState.State state = ForgeUiHostState.stateOrNull(host);
        if (state == null) {
            return;
        }
        for (final UiHost child : state.embeddedHosts) {
            close(child);
        }
        if (state.window != null) {
            state.window.close();
        }
    }

    static void refreshTemplates(UiHost host) {
        final ForgeUiHostState.State state = ForgeUiHostState.stateOrNull(host);
        if (state == null) {
            return;
        }
        final var context = ForgeUiBindings.bindingContext(UiTemplateContext.templateFieldsFromHost(host));
        if (state.window != null) {
            state.window.setBindingContext(context);
            ForgeUiBindings.refreshWindowTextPanesExcludingEmbeds(state.window, context);
            for (final UiHost child : state.embeddedHosts) {
                refreshTemplates(child);
            }
            return;
        }
        if (state.embedRoot != null) {
            ForgeUiBindings.refreshSubtree(state.embedRoot, context);
        }
    }

    static void setPaneState(UiHost host, String id, boolean visible, boolean enabled) {
        var state = ForgeUiHostState.stateOrNull(host);
        if (state == null) return;
        var pane = contentRoot(state).findPaneByID(id);
        if (pane == null) throw new UiException("Missing UI pane: " + id);
        if (!visible || !enabled) {
            for (Pane focused = Pane.getFocus(); focused != null; focused = focused.getParent()) {
                if (focused == pane) {
                    Pane.clearFocus();
                    break;
                }
            }
        }
        pane.setVisible(visible);
        pane.setEnabled(enabled);
    }

    static void syncInputsFromFields(UiHost host) {
        final ForgeUiHostState.State state = ForgeUiHostState.stateOrNull(host);
        if (state == null) {
            return;
        }
        final View scope = contentRoot(state);
        syncInputsFromFields(host, scope);
    }

    private static View contentRoot(ForgeUiHostState.State state) {
        if (state.window != null) {
            return state.window;
        }
        if (state.embedRoot != null) {
            return state.embedRoot;
        }
        throw new UiException("UI host has no content root");
    }

    private static void openOnClient(UiHost host) {
        final Minecraft game = Minecraft.getInstance();
        try {
            final Ui ui = host.getClass().getAnnotation(Ui.class);
            if (ui == null) {
                throw new UiException("Missing @Ui on " + host.getClass().getName());
            }
            Loader.INSTANCE.ensurePrepared(game.getResourceManager());
            final ResourceLocation xml = ResourceLocation.tryParse(UiResourceNames.xmlResourceId(host.getClass(), ui));
            LOGGER.info("Opening UI host {} from {}", host.getClass().getSimpleName(), xml);
            final var context = ForgeUiBindings.bindingContext(UiTemplateContext.templateFieldsFromHost(host));
            final ForgeUiHostState.State state = ForgeUiHostState.state(host);
            final UiWindow window = new UiWindow(host, xml, context, ui.pause(), ui.lightbox());
            state.window = window;
            wireBinds(host, window);
            host.syncInputsFromFields();
            host.refreshTemplates();
            host.fireOnOpen();
            window.openOnClientThread();
        } catch (RuntimeException e) {
            ForgeUiHostState.clearWindow(host);
            LOGGER.error("Failed to open UI host {}", host.getClass().getName(), e);
        }
    }

    static void mountEmbedded(final UiHost child, final View embedRoot, final UiHost parentHost) {
        final ForgeUiHostState.State childState = ForgeUiHostState.state(child);
        childState.embedRoot = embedRoot;
        ForgeUiHostState.state(parentHost).embeddedHosts.add(child);
        wireBinds(child, embedRoot);
        child.syncInputsFromFields();
        child.refreshTemplates();
        child.fireOnOpen();
    }

    static void syncInputsFromFields(UiHost host, View scope) {
        for (Field field : host.getClass().getDeclaredFields()) {
            final Bind bind = field.getAnnotation(Bind.class);
            if (bind == null) {
                continue;
            }
            ensureBindableField(field);
            final String id = bindId(bind.value(), field.getName());
            final TextField input = scope.findPaneOfTypeByID(id, TextField.class);
            if (input == null) {
                throw new UiException("No <input> with id \"" + id + "\" on " + host.getClass().getSimpleName());
            }
            input.setText(fieldTextForInput(field, host));
        }
    }

    private static void wireBinds(UiHost host, View scope) {
        wireFieldBinds(host, scope);
        wireMethodBinds(host, scope);
    }

    private static void wireFieldBinds(UiHost host, View scope) {
        for (Field field : host.getClass().getDeclaredFields()) {
            final Bind bind = field.getAnnotation(Bind.class);
            if (bind == null) {
                continue;
            }
            ensureBindableField(field);
            field.setAccessible(true);
            final String id = bindId(bind.value(), field.getName());
            final TextField input = scope.findPaneOfTypeByID(id, TextField.class);
            if (input == null) {
                throw new UiException("No <input> with id \"" + id + "\" on " + host.getClass().getSimpleName());
            }
            if (bind.password() && (!(input instanceof ForgePasswordInput)
                    || !Modifier.isPrivate(field.getModifiers()) || field.getType() != String.class)) {
                throw new UiException("Password binding requires a private String and <password> pane");
            }
            input.setHandler(tf -> {
                writeFieldFromInput(field, host, tf.getText());
                host.fireInputChanged(id);
                host.refreshTemplates();
            });
        }
    }

    private static void wireMethodBinds(UiHost host, View scope) {
        for (Method method : host.getClass().getDeclaredMethods()) {
            final Bind bind = method.getAnnotation(Bind.class);
            if (bind == null) {
                continue;
            }
            ensureBindableMethod(method);
            method.setAccessible(true);
            final String id = bindId(bind.value(), method.getName());
            final Button button = scope.findPaneOfTypeByID(id, Button.class);
            if (button == null) {
                throw new UiException("No <button> with id \"" + id + "\" on " + host.getClass().getSimpleName());
            }
            button.setHandler(clicked -> invokeBoundMethod(host, method));
        }
    }

    private static void invokeBoundMethod(UiHost host, Method method) {
        try {
            method.invoke(host);
        } catch (IllegalAccessException e) {
            throw new UiException("Cannot invoke " + method.getName(), e);
        } catch (InvocationTargetException e) {
            final Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new UiException("Bound method failed: " + method.getName(), cause);
        }
    }

    private static void ensureBindableField(Field field) {
        if (Modifier.isStatic(field.getModifiers())) {
            throw new UiException("@Bind field must not be static: " + field.getName());
        }
        final Class<?> type = field.getType();
        if (type != String.class && type != int.class && type != Integer.class) {
            throw new UiException("@Bind field type must be String, int, or Integer: " + field.getName());
        }
    }

    private static void ensureBindableMethod(Method method) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw new UiException("@Bind method must not be static: " + method.getName());
        }
        if (method.getParameterCount() != 0) {
            throw new UiException("@Bind method must have no parameters: " + method.getName());
        }
        if (method.getReturnType() != void.class) {
            throw new UiException("@Bind method must return void: " + method.getName());
        }
    }

    private static String bindId(String annotationValue, String memberName) {
        return annotationValue == null || annotationValue.isBlank() ? memberName : annotationValue;
    }

    private static String fieldTextForInput(Field field, UiHost host) {
        try {
            field.setAccessible(true);
            final Object value = field.get(host);
            if (value == null) {
                return "";
            }
            return value.toString();
        } catch (IllegalAccessException e) {
            throw new UiException("Cannot read field " + field.getName(), e);
        }
    }

    private static void writeFieldFromInput(Field field, UiHost host, String text) {
        final Class<?> type = field.getType();
        try {
            if (type == String.class) {
                field.set(host, text);
                return;
            }
            if (type == int.class) {
                field.setInt(host, UiFieldParsing.parseIntOrDefault(text, field.getInt(host), 0));
                return;
            }
            if (type == Integer.class) {
                field.set(host, UiFieldParsing.parseIntegerOrNull(text, (Integer) field.get(host)));
            }
        } catch (IllegalAccessException e) {
            throw new UiException("Cannot write field " + field.getName(), e);
        }
    }
}