package dev.skytab.core;

/**
 * Immutable text formatting state (pure Java, no Minecraft classes).
 * color is 0xRRGGBB, or -1 meaning "no explicit colour" (inherit / default).
 */
public record Fmt(int color, boolean bold, boolean italic, boolean underline, boolean strike) {
    public static final Fmt NONE = new Fmt(-1, false, false, false, false);

    /** Legacy semantics: choosing a colour clears every other formatting flag. */
    public Fmt withColor(int rgb) {
        return new Fmt(rgb, false, false, false, false);
    }

    public Fmt withBold() {
        return new Fmt(color, true, italic, underline, strike);
    }

    public Fmt withItalic() {
        return new Fmt(color, bold, true, underline, strike);
    }

    public Fmt withUnderline() {
        return new Fmt(color, bold, italic, true, strike);
    }

    public Fmt withStrike() {
        return new Fmt(color, bold, italic, underline, true);
    }

    /** Result of drawing a value that has format {@code this} inside a template whose state is {@code tpl}. */
    public Fmt inheritFrom(Fmt tpl) {
        if (color != -1) return this;
        return new Fmt(tpl.color, bold || tpl.bold, italic || tpl.italic, underline || tpl.underline, strike || tpl.strike);
    }
}
