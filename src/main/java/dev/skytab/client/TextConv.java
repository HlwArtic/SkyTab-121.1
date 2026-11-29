package dev.skytab.client;

import dev.skytab.core.Fmt;
import dev.skytab.core.Legacy;
import dev.skytab.core.Line;
import dev.skytab.core.Run;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Conversion between Minecraft Text and the pure-Java Line model. Read-only with respect to game data. */
public final class TextConv {
    private TextConv() {
    }

    private static Fmt base(Style st) {
        TextColor c = st.getColor();
        return new Fmt(c == null ? -1 : c.getRgb(), st.isBold(), st.isItalic(), st.isUnderlined(), st.isStrikethrough());
    }

    /** Text -> Line. Section-sign codes inside the strings (FakePixel sends them literally) are interpreted. */
    public static Line toLine(Text t) {
        if (t == null) return Line.EMPTY;
        List<Run> runs = new ArrayList<>();
        t.<Void>visit((style, s) -> {
            Fmt b = base(style);
            runs.addAll(new Legacy.Parser(b, b).feed(s).finish());
            return Optional.empty();
        }, Style.EMPTY);
        return Line.fromRuns(runs);
    }

    /** Line -> Text with explicit styles (no section signs). */
    public static Text toText(Line l) {
        MutableText root = Text.empty();
        for (Run r : l.runs()) {
            Fmt f = r.fmt();
            Style s = Style.EMPTY;
            if (f.color() >= 0) s = s.withColor(f.color());
            if (f.bold()) s = s.withBold(true);
            if (f.italic()) s = s.withItalic(true);
            if (f.underline()) s = s.withUnderline(true);
            if (f.strike()) s = s.withStrikethrough(true);
            root.append(Text.literal(r.text()).setStyle(s));
        }
        return root;
    }
}
