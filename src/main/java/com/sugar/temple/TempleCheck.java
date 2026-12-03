package com.sugar.temple;

import com.sugar.block.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * /event check: repasa un templo antes del evento y dice qué falta o sobra comparado con cómo lo
 * genera el mod (llaves, cofres, cerraduras, puzles, tótems, rebotadores...). Sirve para detectar
 * un templo roto, editado a mano o a medio reiniciar antes de que entren 50 personas.
 */
public final class TempleCheck {
    private TempleCheck() {}

    public record Line(String what, int have, int min, int max) {
        boolean ok() { return have >= min && have <= max; }
    }

    private static int count(ServerLevel level, TempleData data, Class<? extends TempleBlock> type) {
        return TempleService.positionsOf(level, data, type).size();
    }

    public static List<Line> run(ServerLevel level, TempleData data) {
        List<Line> out = new ArrayList<>();
        out.add(new Line("Altar del jefe", data.altar != null ? 1 : 0, 1, 1));
        out.add(new Line("Cofres con llave", count(level, data, KeyChestBlock.class), 4, 4));
        out.add(new Line("Grandes Cofres", count(level, data, BigChestBlock.class), 3, 3));
        out.add(new Line("Bloques de cerradura", count(level, data, LockedDoorBlock.class), 39, 39));
        out.add(new Line("Reliquias", count(level, data, RelicBlock.class), 3, 3));
        out.add(new Line("Altar de oleadas", count(level, data, WaveAltarBlock.class), 1, 1));
        out.add(new Line("Cofres del tesoro", count(level, data, TreasureCrateBlock.class), 3, 3));
        out.add(new Line("Placas de grupo", count(level, data, GroupPlateBlock.class), 8, 99));
        out.add(new Line("Nidos de guardianes", count(level, data, GuardianNestBlock.class), 6, 99));
        out.add(new Line("Tótems del jefe", count(level, data, BossTotemBlock.class), 6, 6));
        switch (data.type) {
            case VOLCAN -> {
                out.add(new Line("Interruptores de obsidiana", count(level, data, HammerSwitchBlock.class), 6, 6));
                out.add(new Line("Bloques empujables", count(level, data, PushBlock.class), 3, 3));
                out.add(new Line("Baldosas destino", count(level, data, PushTargetBlock.class), 3, 3));
                out.add(new Line("Respiraderos", count(level, data, MagmaVentBlock.class), 8, 8));
            }
            case CENIZA -> {
                out.add(new Line("Braseros", count(level, data, BrazierBlock.class), 4, 4));
                int bumpers = 0;
                if (data.altar != null)
                    for (BlockPos q : BlockPos.betweenClosed(data.altar.offset(-12, 0, -12), data.altar.offset(12, 4, 12)))
                        if (level.getBlockState(q).getBlock() instanceof StoneBumperBlock) bumpers++;
                out.add(new Line("Piezas de rebotador (4 columnas)", bumpers, 108, 108));
            }
            case ECO -> {
                out.add(new Line("Ojos de piedra", count(level, data, EyeSwitchBlock.class), 6, 6));
                out.add(new Line("Tambores", count(level, data, EchoDrumBlock.class), 8, 8));
            }
        }
        return out;
    }

    /** Informe para el chat. */
    public static Component report(ServerLevel level, TempleData data) {
        List<Line> lines = run(level, data);
        long bad = lines.stream().filter(l -> !l.ok()).count();
        MutableComponent c = Component.literal("Comprobación de " + data.type.id() + ": ")
                .append(bad == 0 ? Component.literal("todo en orden ✔").withStyle(ChatFormatting.GREEN)
                        : Component.literal(bad + " problema" + (bad == 1 ? "" : "s") + " ✘").withStyle(ChatFormatting.RED));
        for (Line l : lines) {
            String want = l.min() == l.max() ? String.valueOf(l.min()) : "≥" + l.min();
            c.append(Component.literal("\n  " + (l.ok() ? "✔ " : "✘ ") + l.what() + ": " + l.have() + (l.ok() ? "" : " (deberían ser " + want + ")"))
                    .withStyle(l.ok() ? ChatFormatting.GRAY : ChatFormatting.RED));
        }
        if (data.active) c.append(Component.literal("\n  ⚠ El evento está en marcha: algunos números cambian al jugar.").withStyle(ChatFormatting.GOLD));
        if (bad > 0) c.append(Component.literal("\n  Prueba con /event scan " + data.type.id() + " (relee los bloques) o /event reset " + data.type.id() + ".").withStyle(ChatFormatting.YELLOW));
        return c;
    }
}
