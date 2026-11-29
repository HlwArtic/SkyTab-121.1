package dev.skytab.client;

import dev.skytab.core.Legacy;
import dev.skytab.core.Line;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Edits the text of one line. Changes apply immediately. */
public final class TemplateEditScreen extends Screen {
    private final Screen parent;
    private final List<String> lines;
    private int index;
    private TextFieldWidget field;

    public TemplateEditScreen(Screen parent, List<String> lines, int index) {
        super(Text.literal("Edit line"));
        this.parent = parent;
        this.lines = lines;
        this.index = index;
    }

    @Override
    protected void init() {
        this.clearChildren();
        int fw = Math.min(this.width - 20, 340);
        int fx = (this.width - fw) / 2;
        field = new TextFieldWidget(this.textRenderer, fx, 40, fw, 20, Text.literal("Template"));
        field.setMaxLength(300);
        field.setText(index >= 0 && index < lines.size() ? lines.get(index) : "");
        field.setChangedListener(s -> {
            if (index >= 0 && index < lines.size()) {
                lines.set(index, s);
                SkyTabMod.changed();
            }
        });
        this.addDrawableChild(field);
        this.setInitialFocus(field);

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
                .dimensions(this.width / 2 - 100, this.height - 26, 200, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 12, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("&a colours   &l bold   {value}   {? optional ?}   {block:name}"), this.width / 2, 26, 0x888888);
        String raw = index >= 0 && index < lines.size() ? lines.get(index) : "";
        Text preview = TextConv.toText(Line.of(Legacy.convertAmpersands(raw)));
        context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("Colours preview:"), this.width / 2, 100, 0xAAAAAA);
        context.drawCenteredTextWithShadow(this.textRenderer, preview, this.width / 2, 114, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Hold Tab in game to see the result. Full syntax: README."), this.width / 2, 136, 0x777777);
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
