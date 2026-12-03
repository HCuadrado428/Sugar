package com.sugar.client;

import com.sugar.SugarClientConfig;
import com.sugar.SugarMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Tema del jefe: un bucle por fase (sugar:music.<jefe>_<fase>), sin posición, que suena mientras el
 * servidor diga que el jugador está en la pelea. Al cambiar de fase se cambia de bucle (más instrumentos).
 * Usa el volumen de "Discos/Bloques musicales" y calla la música normal del juego mientras suena.
 */
@Mod.EventBusSubscriber(modid = SugarMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BossMusic {
    private static SoundInstance current;
    private static String currentKey = "";

    private BossMusic() {}

    /** stage 0 = parar. */
    public static void handle(String boss, int stage) {
        Minecraft mc = Minecraft.getInstance();
        String key = stage <= 0 || !SugarClientConfig.BOSS_MUSIC.get() ? "" : boss + "_" + stage;
        if (key.equals(currentKey)) return;
        if (current != null) mc.getSoundManager().stop(current);
        current = null;
        currentKey = key;
        if (key.isEmpty()) return;
        mc.getMusicManager().stopPlaying();
        current = new SimpleSoundInstance(new ResourceLocation(SugarMod.MODID, "music." + key), SoundSource.RECORDS, 0.6F, 1.0F,
                RandomSource.create(), true, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        mc.getSoundManager().play(current);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        handle("", 0);
    }
}
