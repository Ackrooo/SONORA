package dev.sonora.mc;

import dev.sonora.config.SonoraConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.EnumMap;
import java.util.Random;
import java.util.function.Supplier;

/** HUD-only sounds (lyric tick, song change, title shimmer, notification chime). The menu is deliberately silent. */
public final class SonoraSounds {
    public enum Kind { LYRIC, SONG_CHANGE, TITLE, NOTIFICATION }

    private static final EnumMap<Kind, SoundEvent> EVENTS = new EnumMap<>(Kind.class);
    private final EnumMap<Kind, Long> last = new EnumMap<>(Kind.class);
    private final Supplier<SonoraConfig> cfg;
    private final Random rnd = new Random();

    public SonoraSounds(Supplier<SonoraConfig> cfg) { this.cfg = cfg; }

    /** Call once during mod initialisation (before registries freeze). */
    public static void register() {
        for (Kind k : Kind.values()) {
            Identifier id = Identifier.fromNamespaceAndPath("sonora", k.name().toLowerCase());
            EVENTS.put(k, Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
        }
    }

    private static long minGapMs(Kind k) { return k == Kind.LYRIC ? 1100 : 700; }

    /** Rate-limited so rapid lyric changes or re-syncs can never machine-gun the sound. */
    public void play(Kind kind) {
        SonoraConfig c = cfg.get();
        SonoraConfig.Sounds s = c.sounds;
        if (!c.enabled || !s.master || !McCompat.inWorld()) return;
        SonoraConfig.Cat cat = switch (kind) { case LYRIC -> s.lyric; case SONG_CHANGE -> s.songChange; case TITLE -> s.title; case NOTIFICATION -> s.notification; };
        if (!cat.enabled) return;
        float vol = s.masterVolume * cat.volume;
        if (vol <= 0.001f) return;
        long now = System.currentTimeMillis();
        Long prev = last.get(kind);
        if (prev != null && now - prev < minGapMs(kind)) return;
        last.put(kind, now);
        SoundEvent ev = EVENTS.get(kind);
        if (ev == null) return;
        float pitch = kind == Kind.LYRIC ? 0.96f + rnd.nextFloat() * 0.1f : 1f;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch, vol));
    }
}
