package dev.sonora.config;

/** All persisted settings. Public fields so {@link dev.sonora.util.Json} can map them. */
public final class SonoraConfig {
    public enum Anchor { WORLD, SCREEN }
    public enum TitleMode { SKY, FRONT, DISABLED }
    public enum TransitionStyle { SMOOTH_FADE, FLOATING_FADE, TYPEWRITER, BLUR_FADE, SLIDE, MINIMAL }
    public enum FontStyle { DEFAULT, BOLD, ITALIC, BOLD_ITALIC }
    public enum Align { LEFT, CENTER, RIGHT }
    public enum Treatment { NONE, SHADOW, GLOW, OUTLINE }
    public enum Quality { LOW, MEDIUM, HIGH }
    public enum NotifAnim { SLIDE, FADE, POP }
    public enum Provider { LRCLIB, LOCAL_ONLY }
    public enum ScriptPref { ANY, LATIN, CJK, CYRILLIC, ARABIC }

    public int version = 1;
    public boolean enabled = true;
    public String stylePreset = "Lavender";

    public Lyrics lyrics = new Lyrics();
    public Sky sky = new Sky();
    public Hud hud = new Hud();
    public Sounds sounds = new Sounds();
    public Performance performance = new Performance();
    public General general = new General();

    public static final class Lyrics {
        public boolean enabled = true;
        public Anchor anchor = Anchor.WORLD;
        public float size = 1.0f;
        public FontStyle font = FontStyle.DEFAULT;
        public int color = 0xFFFFFF;
        public int glowColor = 0xB794F6;
        public Treatment treatment = Treatment.GLOW;
        public float opacity = 0.9f;
        public Align align = Align.CENTER;
        public float lineSpacing = 1.2f;
        public float distance = 10f;
        public float horizontal = 0f;
        public float vertical = 8f;
        public int fadeMs = 450;
        public TransitionStyle transition = TransitionStyle.FLOATING_FADE;
        public float transitionSpeed = 1f;
        public boolean showNext = false;
        public boolean showPrevious = false;
        public int maxLines = 3;
        public boolean floating = true;
        public float followSpeed = 1f;
    }

    public static final class TitleLayout {
        public boolean showTitle = true;
        public boolean showArtist = true;
        public boolean showArt = false;
        public Align align = Align.CENTER;
        public FontStyle font = FontStyle.DEFAULT;
        public int color = 0xFFFFFF;
        public int glowColor = 0xB794F6;
        public Treatment treatment = Treatment.GLOW;
        public float size = 1.6f;
        public float opacity = 0.9f;
        public float distance = 24f;
        public float horizontal = 0f;
        public float vertical = 32f;
        public float fadeSpeed = 1f;
        public TransitionStyle animation = TransitionStyle.FLOATING_FADE;
        public int holdSeconds = 8;
        public boolean persistent = false;
        public boolean worldFixed = true;
    }

    public static final class Sky {
        public TitleMode mode = TitleMode.SKY;
        public TitleMode lastEnabledMode = TitleMode.SKY;
        public TitleLayout sky = new TitleLayout();
        public TitleLayout front = frontDefaults();

        static TitleLayout frontDefaults() {
            TitleLayout t = new TitleLayout();
            t.size = 1.2f; t.distance = 10f; t.vertical = 22f; t.worldFixed = false;
            t.animation = TransitionStyle.SMOOTH_FADE; t.holdSeconds = 6;
            return t;
        }
        public TitleLayout active() { return mode == TitleMode.FRONT ? front : sky; }
    }

    public static final class Element {
        public boolean visible;
        public float x;        // centre as fraction of screen width
        public float y;        // centre as fraction of screen height
        public float scale = 1f;
        public float opacity = 1f;
        public Element() {}
        public Element(boolean visible, float x, float y) { this.visible = visible; this.x = x; this.y = y; }
    }

    public static final class Hud {
        public Element connection = new Element(true, 0.965f, 0.035f);
        public Element art = new Element(false, 0.11f, 0.90f);
        public Element progress = new Element(false, 0.5f, 0.965f);
        public Element notification = new Element(true, 0.85f, 0.12f);
        public int notifSeconds = 5;
        public NotifAnim notifAnim = NotifAnim.SLIDE;
    }

    public static final class Cat {
        public boolean enabled = true;
        public float volume = 0.5f;
        public Cat() {}
        public Cat(boolean e, float v) { enabled = e; volume = v; }
    }

    public static final class Sounds {
        public boolean master = true;
        public float masterVolume = 0.8f;
        public Cat lyric = new Cat(true, 0.35f);
        public Cat songChange = new Cat(true, 0.6f);
        public Cat title = new Cat(true, 0.5f);
        public Cat notification = new Cat(true, 0.5f);
    }

    public static final class Performance {
        public Quality renderQuality = Quality.HIGH;
        public Quality animationQuality = Quality.HIGH;
        public int pollMs = 1500;
        public boolean backgroundSync = true;
        public boolean reduceAnimation = false;
        public boolean lowPerformance = false;

        public Quality effectiveRender() { return lowPerformance ? Quality.LOW : renderQuality; }
        public Quality effectiveAnim() { return lowPerformance ? Quality.LOW : animationQuality; }
        public boolean motion() { return !reduceAnimation && !lowPerformance; }
    }

    public static final class General {
        public String clientId = "";
        public int callbackPort = 8898;
        public boolean autoConnect = true;
        public boolean autoLyrics = true;
        public Provider provider = Provider.LRCLIB;
        public ScriptPref scriptPref = ScriptPref.ANY;
        public int syncOffsetMs = 0;
    }

    /** Clamp everything into sane ranges (guards against hand-edited or imported files). */
    public void sanitize() {
        if (lyrics == null) lyrics = new Lyrics();
        if (sky == null) sky = new Sky();
        if (hud == null) hud = new Hud();
        if (sounds == null) sounds = new Sounds();
        if (performance == null) performance = new Performance();
        if (general == null) general = new General();
        Lyrics l = lyrics;
        l.size = cl(l.size, 0.5f, 3f); l.opacity = cl(l.opacity, 0.05f, 1f);
        l.lineSpacing = cl(l.lineSpacing, 0.9f, 2.5f); l.distance = cl(l.distance, 3f, 40f);
        l.horizontal = cl(l.horizontal, -60f, 60f); l.vertical = cl(l.vertical, -50f, 70f);
        l.fadeMs = ci(l.fadeMs, 100, 2000); l.transitionSpeed = cl(l.transitionSpeed, 0.5f, 2f);
        l.maxLines = ci(l.maxLines, 1, 6); l.followSpeed = cl(l.followSpeed, 0.2f, 3f);
        l.color &= 0xFFFFFF; l.glowColor &= 0xFFFFFF;
        for (TitleLayout t : new TitleLayout[]{sky.sky, sky.front}) {
            t.size = cl(t.size, 0.5f, 4f); t.opacity = cl(t.opacity, 0.05f, 1f);
            t.distance = cl(t.distance, 3f, 60f); t.horizontal = cl(t.horizontal, -90f, 90f);
            t.vertical = cl(t.vertical, -40f, 80f); t.fadeSpeed = cl(t.fadeSpeed, 0.3f, 3f);
            t.holdSeconds = ci(t.holdSeconds, 2, 60);
            t.color &= 0xFFFFFF; t.glowColor &= 0xFFFFFF;
        }
        if (sky.lastEnabledMode == TitleMode.DISABLED) sky.lastEnabledMode = TitleMode.SKY;
        for (Element e : new Element[]{hud.connection, hud.art, hud.progress, hud.notification}) {
            e.x = cl(e.x, 0f, 1f); e.y = cl(e.y, 0f, 1f); e.scale = cl(e.scale, 0.5f, 2.5f); e.opacity = cl(e.opacity, 0.1f, 1f);
        }
        hud.notifSeconds = ci(hud.notifSeconds, 2, 20);
        sounds.masterVolume = cl(sounds.masterVolume, 0f, 1f);
        for (Cat c : new Cat[]{sounds.lyric, sounds.songChange, sounds.title, sounds.notification}) c.volume = cl(c.volume, 0f, 1f);
        performance.pollMs = ci(performance.pollMs, 1000, 10000);
        general.callbackPort = ci(general.callbackPort, 1024, 65535);
        general.syncOffsetMs = ci(general.syncOffsetMs, -3000, 3000);
        if (general.clientId == null) general.clientId = "";
        general.clientId = general.clientId.trim();
    }

    private static float cl(float v, float lo, float hi) { return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v)); }
    private static int ci(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
