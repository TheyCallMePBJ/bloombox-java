package bloombox.tui;

import bloombox.core.color.Lab;
import bloombox.core.color.PaletteExtractor;
import com.googlecode.lanterna.TextColor;

import java.awt.image.BufferedImage;

/**
 * Dark, low-contrast palette with one accent, in the spirit of Tauon's default theme.
 *
 * <p>The surface and accent colours are not constants: with {@code ui.theme=cover} they follow
 * the playing track's album art ({@link Scheme#fromCover}) and cross-fade when it changes
 * ({@link #transitionTo} / {@link #tick}). Text greys and status colours stay fixed so that
 * readability never depends on the cover. Only the UI thread reads or writes these fields.
 */
final class Theme {
    private Theme() {}

    // surfaces (tinted towards the cover's dominant hue)
    static TextColor BG, PANEL, STRIPE, BAR, SELECT, BORDER;
    // accents (taken from the cover)
    static TextColor ACCENT, ACCENT_DIM, ACCENT2;

    // fixed
    static final TextColor TEXT = rgb(0xd8, 0xd8, 0xde);
    static final TextColor DIM = rgb(0x80, 0x80, 0x8c);
    static final TextColor FAINT = rgb(0x55, 0x55, 0x60);
    static final TextColor GOOD = rgb(0x9f, 0xd8, 0xa8);
    static final TextColor WARN = rgb(0xf0, 0xc0, 0x7a);
    static final TextColor ERROR = rgb(0xf0, 0x80, 0x80);

    /** One full set of themeable colours, as 0xRRGGBB. */
    record Scheme(int bg, int panel, int stripe, int bar, int select, int border,
                  int accent, int accentDim, int accent2, String description) {

        static final Scheme DEFAULT = new Scheme(0x161619, 0x1c1c20, 0x1f1f24, 0x121214, 0x332a3a, 0x3a3a42,
                0xec9fc2 /* bloom pink */, 0x8a5d73, 0x9fc8ec, "default colours");

        /** Samples the cover, clusters it (k-means++ in Lab) and derives a readable scheme. */
        static Scheme fromCover(BufferedImage img) {
            int[] px = sample(img, 64);
            PaletteExtractor.Palette p = PaletteExtractor.extract(px, java.util.Arrays.hashCode(px));
            String work = "k-means++: " + p.clustering().swatches().size() + " clusters, "
                    + p.clustering().iterations() + " iterations";
            return switch (p.kind()) {
                case NONE -> withDescription(fallback, fallback.description());
                case MONO -> monochrome(p.accent(), "monochrome · " + work);
                case MUTED -> fromPalette(p, "muted · " + work);
                case VIVID -> fromPalette(p, work);
            };
        }

        /** Greyscale cover: neutral (hue-less) surfaces and silver accents. */
        static Scheme monochrome(int lightest, String description) {
            double l = Lab.fromRgb(lightest)[0];
            int accent = Lab.fromLch(Math.max(80, Math.min(90, l)), 0, 0);
            int accent2 = Lab.fromLch(68, 0, 0);
            Scheme d = DEFAULT;
            int panel = tint(d.panel(), 0, 0);
            return new Scheme(tint(d.bg(), 0, 0), panel, tint(d.stripe(), 0, 0), tint(d.bar(), 0, 0),
                    mixRgb(panel, accent, 0.16), tint(d.border(), 0, 0),
                    accent, mixRgb(panel, accent, 0.5), accent2, description);
        }

        static Scheme fromPalette(PaletteExtractor.Palette p, String description) {
            boolean muted = p.kind() == PaletteExtractor.Kind.MUTED;
            int accent = muted
                    ? PaletteExtractor.readable(p.accent(), 72, 84, 16, 30)  // keep a muted cover muted
                    : PaletteExtractor.readable(p.accent(), 70, 82, 32, 62);
            int accent2;
            if (p.secondary() >= 0) {
                // a faint tint may be made more readable, but not turned into a strong colour
                // the cover doesn't have: at most double its own chroma
                double c2 = Lab.chroma(Lab.fromRgb(p.secondary()));
                double minC = Math.min(muted ? 12 : 24, Math.max(6, 2 * c2));
                accent2 = PaletteExtractor.readable(p.secondary(), 74, 84, minC, muted ? 30 : 50);
            } else {
                // one hue on the whole cover: a neighbouring hue, lighter and softer, so the
                // theme stays in the cover's colour family (not a complementary colour)
                accent2 = Lab.fromLch(84, muted ? 16 : 26, (Lab.hue(Lab.fromRgb(accent)) + 30) % 360);
            }
            double hue = p.baseHue();
            double c = Math.min(p.baseChroma(), 40) / 40.0; // how much tint the cover can carry
            Scheme d = DEFAULT;
            int panel = tint(d.panel(), hue, 3 + 5 * c);
            return new Scheme(
                    tint(d.bg(), hue, 2.5 + 4 * c),
                    panel,
                    tint(d.stripe(), hue, 3.5 + 5 * c),
                    tint(d.bar(), hue, 2 + 3.5 * c),
                    mixRgb(panel, accent, 0.16),
                    tint(d.border(), hue, 5 + 6 * c),
                    accent,
                    mixRgb(panel, accent, 0.55),
                    accent2,
                    description);
        }

        static Scheme withDescription(Scheme s, String d) {
            return new Scheme(s.bg, s.panel, s.stripe, s.bar, s.select, s.border, s.accent, s.accentDim, s.accent2, d);
        }

        /**
         * Fallback scheme with the accents taken from the terminal's ANSI palette, picked the
         * same way as from a cover (most colourful slot; second one at a different hue). The
         * user chose these colours, so only too-dark ones are lightened; chroma is kept.
         */
        static Scheme fromTerminal(java.util.Map<Integer, Integer> ansi, String source) {
            java.util.List<PaletteExtractor.Swatch> sw = new java.util.ArrayList<>();
            for (int slot : TerminalPalette.ACCENT_SLOTS) {
                Integer c = ansi.get(slot);
                if (c != null) sw.add(new PaletteExtractor.Swatch(c, Lab.fromRgb(c), 0));
            }
            if (sw.isEmpty()) return DEFAULT;
            java.util.List<PaletteExtractor.Swatch> equal = new java.util.ArrayList<>();
            for (PaletteExtractor.Swatch x : sw) equal.add(new PaletteExtractor.Swatch(x.rgb(), x.lab(), 1.0 / sw.size()));
            PaletteExtractor.Palette p = PaletteExtractor.fromClustering(new PaletteExtractor.Clustering(equal, 0, 0));
            if (p.kind() == PaletteExtractor.Kind.MONO || p.kind() == PaletteExtractor.Kind.NONE) return DEFAULT; // all-grey palette
            int accent = PaletteExtractor.readable(p.accent(), 60, 95, 0, 200);
            int accent2 = p.secondary() >= 0 ? PaletteExtractor.readable(p.secondary(), 60, 95, 0, 200) : DEFAULT.accent2();
            Scheme d = DEFAULT;
            return new Scheme(d.bg(), d.panel(), d.stripe(), d.bar(), mixRgb(d.panel(), accent, 0.16), d.border(),
                    accent, mixRgb(d.panel(), accent, 0.55), accent2, source + " colours");
        }

        int[] values() {
            return new int[]{bg, panel, stripe, bar, select, border, accent, accentDim, accent2};
        }
    }

    // ---- transitions

    private static final long FADE_MS = 450;
    private static int[] from = Scheme.DEFAULT.values(), shown = from;
    private static Scheme target = Scheme.DEFAULT;
    private static long fadeStart = 0;
    /** Used when there is no usable cover: the terminal-derived scheme, or {@link Scheme#DEFAULT}. */
    private static Scheme fallback = Scheme.DEFAULT;

    static Scheme fallback() {
        return fallback;
    }

    /** Sets the fallback; if it is what is showing now, switches to it immediately. */
    static void setFallback(Scheme s) {
        boolean showingFallback = target.equals(fallback);
        fallback = s;
        if (showingFallback) {
            target = s;
            from = shown = s.values();
            apply(shown);
        }
    }

    static {
        apply(shown);
    }

    static Scheme current() {
        return target;
    }

    /** Starts a cross-fade from whatever is on screen now to {@code next}. */
    static void transitionTo(Scheme next, long nowMs) {
        if (next.equals(target)) return;
        from = shown;
        target = next;
        fadeStart = nowMs;
    }

    /** Advances the fade; returns true while it is still running (caller should keep redrawing). */
    static boolean tick(long nowMs) {
        int[] to = target.values();
        if (shown == to || java.util.Arrays.equals(shown, to)) return false;
        double t = Math.min(1, (nowMs - fadeStart) / (double) FADE_MS);
        double e = t * t * (3 - 2 * t); // smoothstep
        int[] v = new int[to.length];
        for (int i = 0; i < v.length; i++) v[i] = mixRgb(from[i], to[i], e);
        shown = t >= 1 ? to : v;
        apply(shown);
        return t < 1;
    }

    private static void apply(int[] v) {
        BG = rgb(v[0]);
        PANEL = rgb(v[1]);
        STRIPE = rgb(v[2]);
        BAR = rgb(v[3]);
        SELECT = rgb(v[4]);
        BORDER = rgb(v[5]);
        ACCENT = rgb(v[6]);
        ACCENT_DIM = rgb(v[7]);
        ACCENT2 = rgb(v[8]);
    }

    // ---- helpers

    /** Keeps the colour's lightness, gives it {@code chroma} at {@code hue} (LCh). */
    static int tint(int rgb, double hue, double chroma) {
        return Lab.fromLch(Lab.fromRgb(rgb)[0], chroma, hue);
    }

    /** Evenly spaced pixel sample (at most max×max), as 0xRRGGBB; transparent pixels skipped. */
    static int[] sample(BufferedImage img, int max) {
        int w = img.getWidth(), h = img.getHeight();
        int sx = Math.max(1, (w + max - 1) / max), sy = Math.max(1, (h + max - 1) / max);
        int[] out = new int[((w + sx - 1) / sx) * ((h + sy - 1) / sy)];
        int n = 0;
        for (int y = sy / 2; y < h; y += sy) {
            for (int x = sx / 2; x < w; x += sx) {
                int argb = img.getRGB(x, y);
                if ((argb >>> 24) < 128) continue;
                out[n++] = argb & 0xffffff;
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    static TextColor rgb(int r, int g, int b) {
        return new TextColor.RGB(r, g, b);
    }

    static TextColor rgb(int v) {
        return new TextColor.RGB((v >> 16) & 0xff, (v >> 8) & 0xff, v & 0xff);
    }

    static int mixRgb(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 0xff) + (((b >> 16) & 0xff) - ((a >> 16) & 0xff)) * t);
        int g = (int) Math.round(((a >> 8) & 0xff) + (((b >> 8) & 0xff) - ((a >> 8) & 0xff)) * t);
        int bl = (int) Math.round((a & 0xff) + ((b & 0xff) - (a & 0xff)) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Linear blend between two RGB colours, t in [0,1]. */
    static TextColor mix(TextColor a, TextColor b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
        int g = (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return rgb(r, g, bl);
    }
}
