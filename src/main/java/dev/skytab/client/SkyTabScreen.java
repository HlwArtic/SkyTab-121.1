package dev.skytab.client;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * One page of the settings: a title, a paged list of option buttons and a Back button.
 * All settings pages (see {@link SkyTabMenus}) are instances of this class; the option list is rebuilt every
 * time the page is shown, so it always reflects the current config.
 */
public final class SkyTabScreen extends Screen {
    /** Creates one option widget at the given position. */
    public interface OptionFactory {
        ClickableWidget create(int x, int y, int w);
    }

    private final Screen parent;
    private final Function<SkyTabScreen, List<OptionFactory>> options;
    private final String hint;
    private int page = 0;

    public SkyTabScreen(Screen parent, String title, String hint, Function<SkyTabScreen, List<OptionFactory>> options) {
        super(Text.literal(title));
        this.parent = parent;
        this.options = options;
        this.hint = hint;
    }

    @Override
    protected void init() {
        this.clearChildren();
        SkyTabMod.refreshFromGame();

        List<OptionFactory> list = new ArrayList<>(options.apply(this));

        int cols = this.width >= 340 ? 2 : 1;
        int colW = Math.min(170, (this.width - 24 - (cols - 1) * 6) / cols);
        int rowH = 24;
        int top = 34;
        int bottomReserve = 62;
        int rows = Math.max(1, (this.height - top - bottomReserve) / rowH);
        int perPage = rows * cols;
        int pages = Math.max(1, (list.size() + perPage - 1) / perPage);
        if (page >= pages) page = pages - 1;
        if (page < 0) page = 0;

        int totalW = cols * colW + (cols - 1) * 6;
        int left = (this.width - totalW) / 2;
        int start = page * perPage;
        for (int i = start; i < Math.min(list.size(), start + perPage); i++) {
            int idx = i - start;
            int cx = left + (idx % cols) * (colW + 6);
            int cy = top + (idx / cols) * rowH;
            this.addDrawableChild(list.get(i).create(cx, cy, colW));
        }

        if (pages > 1) {
            int navY = this.height - 52;
            int navW = Math.min(100, (this.width - 24) / 3);
            int navLeft = (this.width - (navW * 3 + 8)) / 2;
            final int pageCount = pages;
            ButtonWidget prev = ButtonWidget.builder(Text.literal("<"), b -> {
                page = Math.max(0, page - 1);
                this.init();
            }).dimensions(navLeft, navY, navW, 20).build();
            prev.active = page > 0;
            this.addDrawableChild(prev);
            ButtonWidget label = ButtonWidget.builder(Text.literal("Page " + (page + 1) + "/" + pages), b -> {
            }).dimensions(navLeft + navW + 4, navY, navW, 20).build();
            label.active = false;
            this.addDrawableChild(label);
            ButtonWidget next = ButtonWidget.builder(Text.literal(">"), b -> {
                page = Math.min(pageCount - 1, page + 1);
                this.init();
            }).dimensions(navLeft + (navW + 4) * 2, navY, navW, 20).build();
            next.active = page < pages - 1;
            this.addDrawableChild(next);
        }

        this.addDrawableChild(ButtonWidget.builder(Text.literal(parent == null ? "Done" : "Back"), b -> this.close())
                .dimensions(this.width / 2 - 100, this.height - 26, 200, 20).build());
    }

    /** Rebuilds the option list (after a setting changed what the page shows). */
    public void rebuild() {
        this.init();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFF);
        if (hint != null && !hint.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(hint), this.width / 2, this.height - 66, 0xAAAAAA);
        }
    }

    @Override
    public void removed() {
        SkyTabMod.save();
    }

    @Override
    public void close() {
        this.client.setScreen(this.parent);
    }
}
