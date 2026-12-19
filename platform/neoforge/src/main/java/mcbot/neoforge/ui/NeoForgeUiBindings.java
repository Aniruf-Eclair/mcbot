package mcbot.neoforge.ui;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.binding.BindingContext;
import com.ldtteam.blockui.binding.BindingContexts;
import com.ldtteam.blockui.controls.AbstractTextElement;
import com.ldtteam.blockui.views.View;
import java.util.Map;

final class NeoForgeUiBindings {
    private NeoForgeUiBindings() {}

    static BindingContext bindingContext(Map<String, String> templateFields) {
        if (templateFields == null || templateFields.isEmpty()) {
            return BindingContexts.empty();
        }
        final BindingContexts.MapBindingContext builder = BindingContexts.builder();
        templateFields.forEach(builder::put);
        return builder.build();
    }

    static void refreshSubtree(final View root, final BindingContext context) {
        visitPanes(root, pane -> {
            if (pane instanceof final AbstractTextElement textElement) {
                textElement.refreshTextBindings(context);
            }
        });
    }

    /**
     * Refreshes text template bindings on the host window using {@code context}, without applying
     * that context to panes under embedded {@link UiComponentView} subtrees (those use child hosts).
     */
    static void refreshWindowTextPanesExcludingEmbeds(final View root, final BindingContext context) {
        visitPanesExcludingEmbedSubtrees(root, pane -> {
            if (pane instanceof final AbstractTextElement textElement) {
                textElement.refreshTextBindings(context);
            }
        });
    }

    private static void visitPanes(final Pane root, final java.util.function.Consumer<Pane> visitor) {
        visitor.accept(root);
        if (root instanceof final View view) {
            for (final Pane child : view.getChildren()) {
                visitPanes(child, visitor);
            }
        }
    }

    private static void visitPanesExcludingEmbedSubtrees(
            final Pane root, final java.util.function.Consumer<Pane> visitor) {
        visitor.accept(root);
        if (root instanceof UiComponentView) {
            return;
        }
        if (root instanceof final View view) {
            for (final Pane child : view.getChildren()) {
                visitPanesExcludingEmbedSubtrees(child, visitor);
            }
        }
    }
}