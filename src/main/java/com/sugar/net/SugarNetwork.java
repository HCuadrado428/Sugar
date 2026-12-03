package com.sugar.net;

import com.sugar.SugarMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/** Canal de red del mod. Por ahora solo lleva la sacudida de pantalla. */
public final class SugarNetwork {
    private static final String VERSION = "3";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(SugarMod.id("main"),
            () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.registerMessage(0, ShakePacket.class, ShakePacket::encode, ShakePacket::decode, ShakePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, WavePacket.class, WavePacket::encode, WavePacket::decode, WavePacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, MusicPacket.class, MusicPacket::encode, MusicPacket::decode, MusicPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, ShaderPacket.class, ShaderPacket::encode, ShaderPacket::decode, ShaderPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void wave(ServerPlayer player, net.minecraft.world.phys.Vec3 c, double speed, double max, int style) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WavePacket(c.x, c.y, c.z, (float) speed, (float) max, style));
    }

    public record WavePacket(double x, double y, double z, float speed, float max, int style) {
        static void encode(WavePacket p, FriendlyByteBuf buf) {
            buf.writeDouble(p.x); buf.writeDouble(p.y); buf.writeDouble(p.z);
            buf.writeFloat(p.speed); buf.writeFloat(p.max); buf.writeVarInt(p.style);
        }

        static WavePacket decode(FriendlyByteBuf buf) {
            return new WavePacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
        }

        static void handle(WavePacket p, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.sugar.client.ClientFx.addWave(p.x, p.y, p.z, p.speed, p.max, p.style)));
            ctx.get().setPacketHandled(true);
        }
    }

    public static void shake(ServerPlayer player, float intensity, int ticks) {
        if (intensity <= 0 || ticks <= 0) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ShakePacket(intensity, ticks));
    }

    public record ShakePacket(float intensity, int ticks) {
        static void encode(ShakePacket p, FriendlyByteBuf buf) {
            buf.writeFloat(p.intensity);
            buf.writeVarInt(p.ticks);
        }

        static ShakePacket decode(FriendlyByteBuf buf) {
            return new ShakePacket(buf.readFloat(), buf.readVarInt());
        }

        static void handle(ShakePacket p, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.sugar.client.ClientFx.startShake(p.intensity, p.ticks)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** 0 = avisar, 1 = apagar shaders, 2 = volver a encenderlos. */
    public static void shaders(ServerPlayer player, int mode) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new ShaderPacket(mode));
    }

    public record ShaderPacket(int mode) {
        static void encode(ShaderPacket p, FriendlyByteBuf buf) { buf.writeVarInt(p.mode); }

        static ShaderPacket decode(FriendlyByteBuf buf) { return new ShaderPacket(buf.readVarInt()); }

        static void handle(ShaderPacket p, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.sugar.client.ShaderCompat.handle(p.mode)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Tema del jefe: boss = id de la entidad (magma_serpent...), stage 1-3, o 0 para parar. */
    public static void music(ServerPlayer player, String boss, int stage) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new MusicPacket(boss, stage));
    }

    public record MusicPacket(String boss, int stage) {
        static void encode(MusicPacket p, FriendlyByteBuf buf) { buf.writeUtf(p.boss); buf.writeVarInt(p.stage); }

        static MusicPacket decode(FriendlyByteBuf buf) { return new MusicPacket(buf.readUtf(), buf.readVarInt()); }

        static void handle(MusicPacket p, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.sugar.client.BossMusic.handle(p.boss, p.stage)));
            ctx.get().setPacketHandled(true);
        }
    }

    private SugarNetwork() {}
}
