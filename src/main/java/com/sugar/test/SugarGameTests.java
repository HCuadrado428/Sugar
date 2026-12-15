package com.sugar.test;

import com.sugar.SugarMod;
import com.sugar.block.AshStatueBlock;
import com.sugar.block.BombBushBlock;
import com.sugar.block.EchoDrumBlock;
import com.sugar.block.EchoGuideBlock;
import com.sugar.block.LensPedestalBlock;
import com.sugar.block.EchoPlatformBlock;
import com.sugar.entity.DrummerHand;
import com.sugar.entity.EchoDrummer;
import com.sugar.temple.EchoPuzzle;
import com.sugar.temple.gen.EchoTempleGenerator;
import com.sugar.block.EventDoorBlock;
import com.sugar.block.FireGeyserBlock;
import com.sugar.block.EventSwitchBlock;
import com.sugar.block.MagmaVentBlock;
import com.sugar.block.SupplyCrateBlock;
import com.sugar.entity.AshBeast;
import com.sugar.entity.AshBomb;
import com.sugar.entity.MagmaSerpent;
import com.sugar.registry.ModBlocks;
import com.sugar.temple.gen.AshTempleGenerator;
import com.sugar.registry.ModEntities;
import com.sugar.temple.TempleData;
import com.sugar.temple.TempleGenerator;
import com.sugar.temple.TempleSavedData;
import com.sugar.temple.TempleService;
import com.sugar.temple.TempleType;
import com.sugar.temple.gen.VolcanoTempleGenerator;
import net.minecraft.core.BlockPos;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Pruebas automáticas que se ejecutan en GitHub Actions con un servidor real:
 * comprueban que el mod arranca, que el templo se genera completo y que la Sierpe funciona sin errores.
 */
@GameTestHolder(SugarMod.MODID)
@PrefixGameTestTemplate(false)
public class SugarGameTests {

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void serpentRunsWithoutTemple(GameTestHelper helper) {
        MagmaSerpent serpent = helper.spawn(ModEntities.MAGMA_SERPENT.get(), new BlockPos(2, 2, 2));
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(serpent.isAlive(), "La Sierpe ha desaparecido");
            serpent.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void volcanoTempleFullFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(2, 2, 2)).offset(3000, 40, 3000);

        TempleGenerator.Result result = new VolcanoTempleGenerator().generate(level, feet);
        TempleSavedData saved = TempleSavedData.get(level.getServer());
        TempleData data = saved.define(TempleType.VOLCAN, level.dimension(), result.zone(), result.lobby());
        TempleService.scan(level, data);
        var server = level.getServer();

        helper.assertTrue(data.altar != null, "Falta el altar");
        int vents = TempleService.positionsOf(level, data, MagmaVentBlock.class).size();
        int keyChests = TempleService.positionsOf(level, data, com.sugar.block.KeyChestBlock.class).size();
        int bigChests = TempleService.positionsOf(level, data, com.sugar.block.BigChestBlock.class).size();
        int locks = TempleService.positionsOf(level, data, com.sugar.block.LockedDoorBlock.class).size();
        int hammerSwitches = TempleService.positionsOf(level, data, com.sugar.block.HammerSwitchBlock.class).size();
        int seals = TempleService.positionsOf(level, data, EventSwitchBlock.class).size() - hammerSwitches;
        int plates = TempleService.positionsOf(level, data, com.sugar.block.GroupPlateBlock.class).size();
        int relics = TempleService.positionsOf(level, data, com.sugar.block.RelicBlock.class).size();
        int altars = TempleService.positionsOf(level, data, com.sugar.block.WaveAltarBlock.class).size();
        int treasure = TempleService.positionsOf(level, data, com.sugar.block.TreasureCrateBlock.class).size();
        int cracks = TempleService.positionsOf(level, data, com.sugar.block.CrackedWallBlock.class).size();
        var lake = TempleService.positionsOf(level, data, com.sugar.block.DrainableMagmaBlock.class);
        helper.assertTrue(vents == 8, "Respiraderos: " + vents);
        helper.assertTrue(keyChests == 4, "Cofres con llave: " + keyChests);
        helper.assertTrue(bigChests == 3, "Grandes Cofres: " + bigChests);
        helper.assertTrue(locks == 27 + 12, "Bloques de cerradura (3 puertas + la del jefe): " + locks);
        helper.assertTrue(hammerSwitches == 6, "Interruptores de obsidiana: " + hammerSwitches);
        helper.assertTrue(seals == 0, "Sellos: " + seals);
        int targets = TempleService.positionsOf(level, data, com.sugar.block.PushTargetBlock.class).size();
        int pushes = TempleService.positionsOf(level, data, com.sugar.block.PushBlock.class).size();
        helper.assertTrue(targets == 3 && pushes == 3, "Puzle de bloques: " + pushes + " bloques y " + targets + " baldosas");
        helper.assertTrue(plates == 8, "Placas: " + plates);
        helper.assertTrue(relics == 3, "Reliquias: " + relics);
        helper.assertTrue(altars == 1, "Altares de oleadas: " + altars);
        for (var line : com.sugar.temple.TempleCheck.run(level, data))
            helper.assertTrue(line.have() >= line.min() && line.have() <= line.max(), "/eventtemple check: " + line.what() + " = " + line.have());
        helper.assertTrue(treasure == 3, "Cofres del tesoro: " + treasure);
        helper.assertTrue(cracks > 400, "Muros agrietados: " + cracks);
        helper.assertTrue(lake.size() > 800, "Lago de magma: " + lake.size());

        // Empieza: se abren el campamento y la reja de la Forja
        TempleService.start(server, data);
        helper.assertTrue(doorsOpen(level, data, 0), "No se abre la salida del campamento");
        helper.assertTrue(doorsOpen(level, data, com.sugar.temple.TempleObjectives.V_FORGE_GATE), "No se abre la reja de la Forja");

        // Llaves: la primera abre los sellos, el puente pide la 2 y la 3
        BlockPos sealLock = lockOf(level, data, com.sugar.temple.TempleObjectives.V_LOCK_SEALS);
        BlockPos bridgeLock = lockOf(level, data, com.sugar.temple.TempleObjectives.V_LOCK_BRIDGE);
        helper.assertTrue(!com.sugar.block.LockedDoorBlock.tryUnlock(level, sealLock, level.getBlockState(sealLock), data), "Se abre sin llave");
        openKeyChest(level, data, 1);
        helper.assertTrue(com.sugar.block.LockedDoorBlock.tryUnlock(level, sealLock, level.getBlockState(sealLock), data), "La Llave 1 no abre los sellos");
        openKeyChest(level, data, 2);
        helper.assertTrue(!com.sugar.block.LockedDoorBlock.tryUnlock(level, bridgeLock, level.getBlockState(bridgeLock), data), "La cerradura doble se abre con una llave");
        openKeyChest(level, data, 3);
        helper.assertTrue(com.sugar.block.LockedDoorBlock.tryUnlock(level, bridgeLock, level.getBlockState(bridgeLock), data), "Las llaves 2 y 3 no abren el puente");

        // Bloques empujables: llevarlos a sus baldosas abre la jaula de la Llave 2
        var pushBlocks = TempleService.positionsOf(level, data, com.sugar.block.PushBlock.class);
        BlockPos b0 = pushBlocks.stream().filter(p -> p.getX() == pushBlocks.stream().mapToInt(BlockPos::getX).min().getAsInt()).findFirst().orElseThrow();
        for (int i = 0; i < 5; i++) com.sugar.block.PushBlock.push(level, b0.north(i), net.minecraft.core.Direction.NORTH, data);
        helper.assertTrue(level.getBlockState(b0.north(5)).getBlock() instanceof com.sugar.block.PushBlock, "El bloque empujable no se mueve");
        helper.assertTrue(level.getBlockState(b0.north(5).below()).getValue(com.sugar.block.PushTargetBlock.LIT), "La baldosa no se enciende");
        for (BlockPos t : TempleService.positionsOf(level, data, com.sugar.block.PushTargetBlock.class)) {
            if (level.getBlockState(t.above()).isAir()) {
                level.setBlock(t.above(), com.sugar.registry.ModBlocks.PUSH_BLOCK.get().defaultBlockState(), 3);
            }
        }
        com.sugar.block.PushTargetBlock.check(level, data);
        helper.assertTrue(data.isDone(com.sugar.temple.TempleObjectives.V_SEALS), "Las tres baldosas no abren la jaula");

        // El Puente vacía el lago
        TempleService.setDoors(server, data, com.sugar.temple.TempleObjectives.V_BRIDGE, true);
        helper.assertTrue(level.getBlockState(lake.get(0)).getValue(EventDoorBlock.OPEN), "El lago no se vacía");

        // Martillo: muros agrietados e interruptores
        BlockPos crack = TempleService.positionsOf(level, data, com.sugar.block.CrackedWallBlock.class).get(0);
        helper.assertTrue(com.sugar.block.CrackedWallBlock.smash(level, crack) > 0, "El muro agrietado no se rompe");
        for (BlockPos p : TempleService.positionsOf(level, data, com.sugar.block.HammerSwitchBlock.class)) {
            var st = level.getBlockState(p);
            ((com.sugar.block.HammerSwitchBlock) st.getBlock()).activate(level, p, st, data);
        }
        helper.assertTrue(data.isDone(com.sugar.temple.TempleObjectives.V_SWITCHES), "Los interruptores no abren la jaula");

        // Llave del Jefe y puerta del jefe
        BlockPos bossLock = lockOf(level, data, com.sugar.temple.TempleObjectives.V_BOSS_DOOR);
        helper.assertTrue(!com.sugar.block.LockedDoorBlock.tryUnlock(level, bossLock, level.getBlockState(bossLock), data), "La puerta del jefe se abre sin su llave");
        for (BlockPos p : TempleService.positionsOf(level, data, com.sugar.block.BigChestBlock.class)) {
            var st = level.getBlockState(p);
            if (st.getValue(com.sugar.block.BigChestBlock.KIND) == com.sugar.block.BigChestBlock.BOSS_KEY)
                com.sugar.block.BigChestBlock.open(level, p, st, data, null);
        }
        helper.assertTrue(com.sugar.block.LockedDoorBlock.tryUnlock(level, bossLock, level.getBlockState(bossLock), data), "La Llave del Jefe no abre la puerta");

        // Sin jugadores cerca el servidor descargaría la zona: la mantenemos cargada durante la prueba
        BlockPos forgeAltar = TempleService.positionsOf(level, data, com.sugar.block.WaveAltarBlock.class).get(0);
        List<long[]> forced = new java.util.ArrayList<>();
        for (BlockPos c : new BlockPos[]{data.altar, forgeAltar})
            for (int cx = (c.getX() >> 4) - 2; cx <= (c.getX() >> 4) + 2; cx++)
                for (int cz = (c.getZ() >> 4) - 2; cz <= (c.getZ() >> 4) + 2; cz++) {
                    level.setChunkForced(cx, cz, true);
                    forced.add(new long[]{cx, cz});
                }

        // El Capataz
        com.sugar.entity.ForgeForeman foreman = com.sugar.temple.WaveRoom.spawnForeman(level, data, forgeAltar);
        helper.assertTrue(foreman != null, "No sale el Capataz");

        BlockPos spawn = data.altar.above();
        MagmaSerpent boss = ModEntities.MAGMA_SERPENT.get().create(level);
        helper.assertTrue(boss != null, "No se pudo crear la Sierpe");
        boss.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0.0F, 0.0F);
        boss.finalizeSpawn(level, level.getCurrentDifficultyAt(spawn), MobSpawnType.EVENT, null, null);
        boss.bindTemple(TempleType.VOLCAN);
        boss.rescale();
        level.addFreshEntity(boss);
        boss.beginIntro();
        data.bossId = boss.getUUID();

        helper.runAfterDelay(120, () -> {
            helper.assertTrue(foreman.isAlive(), "El Capataz ha desaparecido");
            helper.assertTrue(foreman.phase() != com.sugar.entity.ForgeForeman.INTRO, "El Capataz no termina su presentación");
            foreman.kill();
        });
        helper.runAfterDelay(180, () ->
            helper.assertTrue(data.isDone(com.sugar.temple.TempleObjectives.V_FORGE) && doorsOpen(level, data, com.sugar.temple.TempleObjectives.V_FORGE),
                    "Al morir el Capataz no se abre la Forja"));

        helper.runAfterDelay(400, () -> {
            helper.assertTrue(!boss.inIntro(), "La presentación de la Sierpe no ha terminado (fase " + boss.phase() + ")");
            helper.assertTrue(boss.isAlive(), "La Sierpe ha desaparecido durante el evento (motivo: "
                    + boss.getRemovalReason() + ", fase " + boss.phase() + ", pos " + boss.blockPosition().toShortString() + ")");
            TempleService.reset(server, data);
            helper.assertTrue(!boss.isAlive(), "El reset no ha quitado a la Sierpe");
            helper.assertTrue(data.keys == 0, "El reset no quita las llaves");
            helper.assertTrue(!level.getBlockState(lake.get(0)).getValue(EventDoorBlock.OPEN), "El reset no vuelve a llenar el lago");
            helper.assertTrue(!level.getBlockState(crack).getValue(com.sugar.block.CrackedWallBlock.BROKEN), "El reset no levanta el muro");
            saved.remove(TempleType.VOLCAN);
            for (long[] c : forced) level.setChunkForced((int) c[0], (int) c[1], false);
            helper.succeed();
        });
    }

    /** Kit del evento: guarda el inventario, da el kit y al devolverlo conserva lo ganado y quita el kit. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void eventKitSwapsInventory(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var p = net.minecraftforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "kit_test"));
        var inv = p.getInventory();
        inv.clearContent();
        inv.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
        inv.armor.set(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
        TempleData data = new TempleData(TempleType.CENIZA, level.dimension(), new net.minecraft.world.level.levelgen.structure.BoundingBox(0, 0, 0, 1, 1, 1), BlockPos.ZERO);
        com.sugar.temple.KitService.start(p, data);
        helper.assertTrue(com.sugar.temple.KitService.hasKit(p), "No se guarda el inventario");
        helper.assertTrue(inv.countItem(net.minecraft.world.item.Items.DIAMOND) == 0, "El inventario propio no se vacía");
        helper.assertTrue(inv.countItem(net.minecraft.world.item.Items.NETHERITE_SWORD) == 1, "Falta la espada del kit");
        var chest = inv.armor.get(2);
        helper.assertTrue(chest.is(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE) && chest.getTag().getBoolean("Unbreakable")
                && net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(net.minecraft.world.item.enchantment.Enchantments.ALL_DAMAGE_PROTECTION, chest) == 3,
                "La pechera del kit no es de netherita irrompible con Protección III");
        helper.assertTrue(inv.countItem(net.minecraft.world.item.Items.ARROW) == 64, "Faltan los extras del kit");
        inv.add(new net.minecraft.world.item.ItemStack(com.sugar.registry.ModItems.HEART_CONTAINER.get()));
        com.sugar.temple.KitService.restore(p);
        helper.assertTrue(!com.sugar.temple.KitService.hasKit(p), "El kit no se da por devuelto");
        helper.assertTrue(inv.countItem(net.minecraft.world.item.Items.DIAMOND) == 7 && inv.armor.get(3).is(net.minecraft.world.item.Items.LEATHER_HELMET), "No se recupera el inventario");
        helper.assertTrue(inv.countItem(com.sugar.registry.ModItems.HEART_CONTAINER.get()) == 1, "Se pierde lo ganado en el evento");
        boolean left = false;
        for (int i = 0; i < inv.getContainerSize(); i++) left |= com.sugar.temple.KitService.isKitItem(inv.getItem(i));
        helper.assertTrue(!left, "Quedan piezas del kit");
        helper.succeed();
    }

    /** Usar un Contenedor de Corazón sube la vida máxima y queda guardado en el jugador. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void heartContainerAddsHealth(GameTestHelper helper) {
        net.minecraft.world.entity.player.Player pl = helper.makeMockPlayer();
        float before = pl.getMaxHealth();
        net.minecraft.world.item.ItemStack heart = new net.minecraft.world.item.ItemStack(com.sugar.registry.ModItems.HEART_CONTAINER.get());
        pl.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, heart);
        heart.getItem().use(helper.getLevel(), pl, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(pl.getMaxHealth() == before + 2.0F, "El corazón no sube la vida: " + before + " -> " + pl.getMaxHealth());
        helper.assertTrue(com.sugar.item.HeartContainerItem.hearts(pl) == 1, "El corazón no se guarda");
        // Cada jefe tiene su propia gema para los admins
        var gems = java.util.Arrays.stream(com.sugar.temple.TempleType.values()).map(com.sugar.registry.ModItems::gemFor).distinct().count();
        helper.assertTrue(gems == com.sugar.temple.TempleType.values().length, "Las gemas de los jefes no son distintas");
        helper.succeed();
    }

    /** El Caballero del Eco aparece, termina su presentación y pierde la armadura a media vida. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void echoKnightBreaksArmor(GameTestHelper helper) {
        com.sugar.entity.EchoKnight k = ModEntities.ECHO_KNIGHT.get().create(helper.getLevel());
        helper.assertTrue(k != null, "No se pudo crear el Caballero");
        BlockPos p = helper.absolutePos(new BlockPos(1, 2, 1));
        k.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        k.scaleFor(10);
        helper.getLevel().addFreshEntity(k);
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(k.phase() != com.sugar.entity.TempleMiniBoss.INTRO, "No termina la presentación");
            k.setHealth(k.getMaxHealth() * 0.4F);
        });
        helper.runAfterDelay(140, () -> {
            helper.assertTrue(k.broken(), "No pierde la armadura a media vida");
            k.discard();
            helper.succeed();
        });
    }

    private static boolean doorsOpen(ServerLevel level, TempleData data, int channel) {
        boolean any = false;
        for (BlockPos p : TempleService.positionsOf(level, data, EventDoorBlock.class)) {
            var st = level.getBlockState(p);
            if (st.getValue(EventDoorBlock.CHANNEL) != channel) continue;
            if (!st.getValue(EventDoorBlock.OPEN)) return false;
            any = true;
        }
        return any;
    }

    private static BlockPos lockOf(ServerLevel level, TempleData data, int channel) {
        return TempleService.positionsOf(level, data, com.sugar.block.LockedDoorBlock.class).stream()
                .filter(p -> level.getBlockState(p).getValue(EventDoorBlock.CHANNEL) == channel).findFirst().orElseThrow();
    }

    private static void openKeyChest(ServerLevel level, TempleData data, int key) {
        for (BlockPos p : TempleService.positionsOf(level, data, com.sugar.block.KeyChestBlock.class)) {
            var st = level.getBlockState(p);
            if (st.getValue(com.sugar.block.KeyChestBlock.KEY) == key) com.sugar.block.KeyChestBlock.open(level, p, st, data);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void bombBreaksStatue(GameTestHelper helper) {
        BlockPos statue = new BlockPos(2, 1, 2);
        helper.setBlock(statue, ModBlocks.ASH_STATUE.get());
        AshBomb bomb = new AshBomb(ModEntities.ASH_BOMB.get(), helper.getLevel());
        BlockPos at = helper.absolutePos(statue.above());
        bomb.moveTo(at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, 0, 0);
        helper.getLevel().addFreshEntity(bomb);
        helper.runAfterDelay(AshBomb.FUSE + 15, () -> {
            helper.assertTrue(helper.getBlockState(statue).getValue(AshStatueBlock.BROKEN), "La bomba no ha roto la estatua");
            helper.succeed();
        });
    }

    /** La Bestia rodando rebota en un rebotador de piedra: vuelve hacia atrás y el rebotador se ilumina. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void beastBouncesOffBumper(GameTestHelper helper) {
        var bumper = (com.sugar.block.StoneBumperBlock) com.sugar.registry.ModBlocks.STONE_BUMPER.get();
        for (int dy = 0; dy < 3; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) helper.setBlock(new BlockPos(11 + dx, 1 + dy, 2 + dz), bumper.piece(dx, dy, dz));
        AshBeast beast = helper.spawn(ModEntities.ASH_BEAST.get(), new BlockPos(2, 1, 2));
        helper.runAfterDelay(5, () -> beast.debugRoll(new net.minecraft.world.phys.Vec3(1, 0, 0)));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(beast.bounces() >= 1, "La Bestia no rebota (fase " + beast.phase() + ")");
            helper.assertTrue(beast.firstBounce().x < -0.5, "No sale despedida hacia atrás: " + beast.firstBounce());
            beast.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void beastSwallowsBombAndStuns(GameTestHelper helper) {
        AshBeast beast = helper.spawn(ModEntities.ASH_BEAST.get(), new BlockPos(2, 1, 2));
        helper.runAfterDelay(5, () -> {
            beast.debugSetPhase(AshBeast.INHALE);
            AshBomb bomb = new AshBomb(ModEntities.ASH_BOMB.get(), helper.getLevel());
            var m = beast.mouthPos();
            bomb.moveTo(m.x, m.y, m.z, 0, 0);
            helper.getLevel().addFreshEntity(bomb);
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(beast.phase() == AshBeast.STUNNED, "La Bestia no se ha aturdido (fase " + beast.phase() + ")");
            beast.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void ashTempleFullFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(2, 2, 2)).offset(-3000, 45, 6000);
        TempleGenerator.Result result = new AshTempleGenerator().generate(level, feet);
        TempleSavedData saved = TempleSavedData.get(level.getServer());
        TempleData data = saved.define(TempleType.CENIZA, level.dimension(), result.zone(), result.lobby());
        TempleService.scan(level, data);

        helper.assertTrue(data.altar != null, "Falta el altar");
        int statues = TempleService.positionsOf(level, data, AshStatueBlock.class).size();
        helper.assertTrue(statues > 300, "Estatuas: " + statues);
        checkOot(helper, level, data, 0, 6);

        int acx = data.altar.getX() >> 4, acz = data.altar.getZ() >> 4;
        for (int cx = acx - 2; cx <= acx + 2; cx++)
            for (int cz = acz - 2; cz <= acz + 2; cz++)
                level.setChunkForced(cx, cz, true);

        TempleService.start(level.getServer(), data);
        BlockPos spawn = data.altar.above();
        AshBeast boss = ModEntities.ASH_BEAST.get().create(level);
        helper.assertTrue(boss != null, "No se pudo crear la Bestia");
        boss.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0.0F, 0.0F);
        boss.finalizeSpawn(level, level.getCurrentDifficultyAt(spawn), MobSpawnType.EVENT, null, null);
        boss.bindTemple(TempleType.CENIZA);
        boss.rescale();
        level.addFreshEntity(boss);
        boss.beginIntro();
        data.bossId = boss.getUUID();

        helper.runAfterDelay(400, () -> {
            helper.assertTrue(!boss.inIntro(), "La presentación de la Bestia no ha terminado (fase " + boss.phase() + ")");
            helper.assertTrue(boss.isAlive(), "La Bestia ha desaparecido (" + boss.getRemovalReason() + ")");
            TempleService.reset(level.getServer(), data);
            helper.assertTrue(!boss.isAlive(), "El reset no ha quitado a la Bestia");
            saved.remove(TempleType.CENIZA);
            for (int cx = acx - 2; cx <= acx + 2; cx++)
                for (int cz = acz - 2; cz <= acz + 2; cz++)
                    level.setChunkForced(cx, cz, false);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void drummerRunsWithoutTemple(GameTestHelper helper) {
        EchoDrummer drummer = helper.spawn(ModEntities.ECHO_DRUMMER.get(), new BlockPos(2, 2, 2));
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(drummer.isAlive(), "El Tamborilero ha desaparecido");
            helper.assertTrue(drummer.hand(true) != null && drummer.hand(false) != null, "No tiene las dos manos");
            drummer.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void echoTempleFullFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(2, 2, 2)).offset(6000, 45, -3000);
        TempleGenerator.Result result = new EchoTempleGenerator().generate(level, feet);
        TempleSavedData saved = TempleSavedData.get(level.getServer());
        TempleData data = saved.define(TempleType.ECO, level.dimension(), result.zone(), result.lobby());
        TempleService.scan(level, data);

        helper.assertTrue(data.altar != null, "Falta el altar");
        int drums = TempleService.positionsOf(level, data, EchoDrumBlock.class).size();
        int gongs = TempleService.positionsOf(level, data, EchoGuideBlock.class).size();
        helper.assertTrue(drums == 8, "Tambores: " + drums);
        helper.assertTrue(gongs == 1, "Gongs: " + gongs);
        checkOot(helper, level, data, 6, 0);
        int platforms = 0;
        BlockPos o = EchoTempleGenerator.origin(feet);
        for (BlockPos p : BlockPos.betweenClosed(o.offset(10, -26, -10), o.offset(72, 1, 25))) {
            if (level.getBlockState(p).getBlock() instanceof EchoPlatformBlock) platforms++;
        }
        helper.assertTrue(platforms > 150, "Caminos ocultos: " + platforms);

        BlockPos gong = TempleService.positionsOf(level, data, EchoGuideBlock.class).get(0);
        java.util.List<int[]> forced = new java.util.ArrayList<>();
        for (BlockPos c : new BlockPos[]{gong, data.altar}) {
            for (int cx = (c.getX() >> 4) - 2; cx <= (c.getX() >> 4) + 2; cx++)
                for (int cz = (c.getZ() >> 4) - 2; cz <= (c.getZ() >> 4) + 2; cz++) {
                    level.setChunkForced(cx, cz, true);
                    forced.add(new int[]{cx, cz});
                }
        }
        TempleService.start(level.getServer(), data);
        EchoPuzzle.start(level, gong, (EchoGuideBlock) level.getBlockState(gong).getBlock());

        // Simón dice: el grupo repite cada ritmo en cuanto termina de sonar
        Runnable play = () -> {
            helper.assertTrue(EchoPuzzle.isWaitingInput(gong), "El puzle no espera a los jugadores (" + EchoPuzzle.describe(gong) + ")");
            String before = EchoPuzzle.describe(gong);
            for (int note : EchoPuzzle.currentSequence(gong)) {
                BlockPos drum = TempleService.positionsOf(level, data, EchoDrumBlock.class).stream()
                        .filter(p -> level.getBlockState(p).getValue(EchoDrumBlock.NOTE) == note).findFirst().orElseThrow();
                EchoPuzzle.drumHit(level, drum, note, null);
            }
            SugarMod.LOGGER.info("Puzle del eco: {} -> {}", before, EchoPuzzle.describe(gong));
        };
        helper.runAfterDelay(90, () -> play.run());
        helper.runAfterDelay(200, () -> play.run());
        helper.runAfterDelay(330, () -> play.run());
        helper.runAfterDelay(340, () -> {
            helper.assertTrue(EchoPuzzle.isSolved(gong), "El puzle de los tambores no se ha resuelto (" + EchoPuzzle.describe(gong) + ")");
            BlockPos door = TempleService.positionsOf(level, data, EventDoorBlock.class).stream()
                    .filter(p -> level.getBlockState(p).getValue(EventDoorBlock.CHANNEL) == EchoPuzzle.CHANNEL).findFirst().orElseThrow();
            helper.assertTrue(level.getBlockState(door).getValue(EventDoorBlock.OPEN), "La jaula de la Llave 1 no se ha abierto");
        });

        EchoDrummer[] boss = new EchoDrummer[1];
        helper.runAfterDelay(345, () -> {
            BlockPos spawn = data.altar.above();
            EchoDrummer b = ModEntities.ECHO_DRUMMER.get().create(level);
            helper.assertTrue(b != null, "No se pudo crear el Tamborilero");
            b.moveTo(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0.0F, 0.0F);
            b.finalizeSpawn(level, level.getCurrentDifficultyAt(spawn), MobSpawnType.EVENT, null, null);
            b.bindTemple(TempleType.ECO);
            b.rescale();
            level.addFreshEntity(b);
            b.beginIntro();
            data.bossId = b.getUUID();
            boss[0] = b;
        });
        helper.runAfterDelay(560, () -> {
            EchoDrummer b = boss[0];
            helper.assertTrue(!b.inIntro(), "La presentación del Tamborilero no ha terminado (fase " + b.phase() + ")");
            helper.assertTrue(b.isAlive(), "El Tamborilero ha desaparecido (" + b.getRemovalReason() + ")");
            DrummerHand l = b.hand(true), r = b.hand(false);
            helper.assertTrue(l != null && r != null, "Faltan manos");
            l.debugStun();
            r.debugStun();
            helper.assertTrue(b.isExposed(), "Con las dos manos en el suelo el torso no cae (fase " + b.phase() + ")");
        });
        helper.runAfterDelay(590, () -> {
            EchoDrummer b = boss[0];
            float before = b.getHealth();
            b.hurt(level.damageSources().generic(), 20.0F);
            helper.assertTrue(b.getHealth() < before, "El torso expuesto no recibe daño");
            TempleService.reset(level.getServer(), data);
            helper.assertTrue(!b.isAlive(), "El reset no ha quitado al Tamborilero");
            helper.assertTrue(!EchoPuzzle.isSolved(gong), "El reset no reinicia el puzle");
        });
        helper.runAfterDelay(660, () -> {
            int hands = level.getEntitiesOfClass(DrummerHand.class, new net.minecraft.world.phys.AABB(data.altar).inflate(40)).size();
            helper.assertTrue(hands == 0, "Quedan manos sueltas tras el reset: " + hands);
            saved.remove(TempleType.ECO);
            for (int[] c : forced) level.setChunkForced(c[0], c[1], false);
            helper.succeed();
        });
    }

    /** Fuerza las fases 2 y 3 de un jefe y comprueba que termina la escena y sigue peleando. */
    private static void runStages(GameTestHelper helper, com.sugar.boss.SugarBoss boss, java.util.function.IntSupplier phase, int ragePhase) {
        helper.runAfterDelay(20, () -> {
            boss.debugNextStage();
            helper.assertTrue(boss.stage() == 2, "No pasa a la fase 2");
            helper.assertTrue(phase.getAsInt() == ragePhase, "No arranca la escena de la fase 2 (fase " + phase.getAsInt() + ")");
        });
        helper.runAfterDelay(110, () -> {
            helper.assertTrue(boss.isAlive(), "Ha desaparecido en la fase 2");
            helper.assertTrue(phase.getAsInt() != ragePhase, "La escena de la fase 2 no termina");
            boss.debugNextStage();
            helper.assertTrue(boss.stage() == 3, "No pasa a la fase 3");
        });
        helper.runAfterDelay(220, () -> {
            helper.assertTrue(boss.isAlive(), "Ha desaparecido en la fase 3");
            helper.assertTrue(phase.getAsInt() != ragePhase, "La escena de la fase 3 no termina");
            boss.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void serpentStages(GameTestHelper helper) {
        MagmaSerpent b = helper.spawn(ModEntities.MAGMA_SERPENT.get(), new BlockPos(2, 2, 2));
        runStages(helper, b, b::phase, MagmaSerpent.RAGE);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void beastStages(GameTestHelper helper) {
        AshBeast b = helper.spawn(ModEntities.ASH_BEAST.get(), new BlockPos(2, 2, 2));
        runStages(helper, b, b::phase, AshBeast.RAGE);
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void drummerStages(GameTestHelper helper) {
        EchoDrummer b = helper.spawn(ModEntities.ECHO_DRUMMER.get(), new BlockPos(2, 2, 2));
        runStages(helper, b, b::phase, EchoDrummer.RAGE);
    }

    /** Cada templo tiene una sala de oleadas, cuatro placas, tres reliquias, la campana y el tesoro. */
    /** Piezas comunes de los templos al estilo Ocarina: llaves, cofres, cerraduras, placas, sellos y reliquias. */
    private static void checkOot(GameTestHelper helper, ServerLevel level, TempleData data, int seals, int hammerSwitches) {
        helper.assertTrue(data.altar != null, "Falta el altar");
        int keyChests = TempleService.positionsOf(level, data, com.sugar.block.KeyChestBlock.class).size();
        int bigChests = TempleService.positionsOf(level, data, com.sugar.block.BigChestBlock.class).size();
        int locks = TempleService.positionsOf(level, data, com.sugar.block.LockedDoorBlock.class).size();
        int hs = TempleService.positionsOf(level, data, com.sugar.block.HammerSwitchBlock.class).size();
        int sw = TempleService.positionsOf(level, data, EventSwitchBlock.class).size() - hs;
        int plates = TempleService.positionsOf(level, data, com.sugar.block.GroupPlateBlock.class).size();
        int relics = TempleService.positionsOf(level, data, com.sugar.block.RelicBlock.class).size();
        int altars = TempleService.positionsOf(level, data, com.sugar.block.WaveAltarBlock.class).size();
        int treasure = TempleService.positionsOf(level, data, com.sugar.block.TreasureCrateBlock.class).size();
        helper.assertTrue(keyChests == 4, "Cofres con llave: " + keyChests);
        helper.assertTrue(bigChests == 3, "Grandes Cofres: " + bigChests);
        helper.assertTrue(locks == 27 + 12, "Bloques de cerradura: " + locks);
        helper.assertTrue(hs == hammerSwitches, "Interruptores de obsidiana: " + hs);
        helper.assertTrue(sw == seals, "Sellos: " + sw);
        helper.assertTrue(plates >= 8, "Placas: " + plates);
        helper.assertTrue(relics == 3, "Reliquias: " + relics);
        helper.assertTrue(altars == 1, "Altares de oleadas: " + altars);
        for (var line : com.sugar.temple.TempleCheck.run(level, data))
            helper.assertTrue(line.have() >= line.min() && line.have() <= line.max(), "/eventtemple check: " + line.what() + " = " + line.have());
        helper.assertTrue(treasure == 3, "Cofres del tesoro: " + treasure);
    }

    private static void checkEventRooms(GameTestHelper helper, ServerLevel level, TempleData data) {
        int altars = TempleService.positionsOf(level, data, com.sugar.block.WaveAltarBlock.class).size();
        int plates = TempleService.positionsOf(level, data, com.sugar.block.GroupPlateBlock.class).size();
        int relics = TempleService.positionsOf(level, data, com.sugar.block.RelicBlock.class).size();
        int bells = TempleService.positionsOf(level, data, com.sugar.block.BossBellBlock.class).size();
        int treasure = TempleService.positionsOf(level, data, com.sugar.block.TreasureCrateBlock.class).size();
        helper.assertTrue(altars == 1, "Altares de oleadas: " + altars);
        helper.assertTrue(plates >= 4, "Placas de grupo: " + plates);
        helper.assertTrue(relics == 3, "Reliquias: " + relics);
        helper.assertTrue(bells == 1, "Campanas: " + bells);
        helper.assertTrue(treasure == 3, "Cofres del tesoro: " + treasure);
    }

    /** Recorrido del templo de ceniza: oleadas, bombas e interruptores, llaves, lago, reliquias y jefe. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "evento")
    public static void eventModeFlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos feet = helper.absolutePos(new BlockPos(2, 2, 2)).offset(-3000, 45, -6000);
        TempleGenerator.Result result = new AshTempleGenerator().generate(level, feet);
        TempleSavedData saved = TempleSavedData.get(level.getServer());
        TempleData data = saved.define(TempleType.CENIZA, level.dimension(), result.zone(), result.lobby());
        TempleService.scan(level, data);
        var server = level.getServer();
        java.util.List<int[]> forced = new java.util.ArrayList<>();
        BlockPos altarWave = TempleService.positionsOf(level, data, com.sugar.block.WaveAltarBlock.class).get(0);
        BlockPos sw = TempleService.positionsOf(level, data, com.sugar.block.HammerSwitchBlock.class).get(0);
        for (BlockPos c : new BlockPos[]{altarWave, sw, data.altar}) {
            for (int cx = (c.getX() >> 4) - 2; cx <= (c.getX() >> 4) + 2; cx++)
                for (int cz = (c.getZ() >> 4) - 2; cz <= (c.getZ() >> 4) + 2; cz++) {
                    level.setChunkForced(cx, cz, true);
                    forced.add(new int[]{cx, cz});
                }
        }
        java.util.function.IntPredicate doorOpen = ch -> TempleService.positionsOf(level, data, EventDoorBlock.class).stream()
                .filter(p -> level.getBlockState(p).getValue(EventDoorBlock.CHANNEL) == ch)
                .allMatch(p -> level.getBlockState(p).getValue(EventDoorBlock.OPEN));
        int gate = com.sugar.temple.TempleObjectives.V_FORGE_GATE, cage = com.sugar.temple.TempleObjectives.V_FORGE;

        // Abrir para reunirse: entrada abierta, el camino todavía cerrado
        TempleService.open(server, data);
        helper.assertTrue(data.open && !data.active, "/event open no deja el templo abierto sin empezar");
        helper.assertTrue(doorOpen.test(com.sugar.temple.TempleObjectives.ENTRANCE), "No se abre la entrada");
        helper.assertTrue(!doorOpen.test(0), "El camino se abre antes de /event start");
        TempleService.start(server, data);
        helper.assertTrue(doorOpen.test(0), "No se abre el camino");
        // Nidos de guardianes: hacen salir a sus bichos y el reset los quita
        var nests = TempleService.positionsOf(level, data, com.sugar.block.GuardianNestBlock.class);
        helper.assertTrue(nests.size() >= 6, "Nidos de guardianes: " + nests.size());
        BlockPos nest0 = nests.get(0);
        com.sugar.block.GuardianNestBlock.trigger(level, nest0, level.getBlockState(nest0), data);
        helper.assertTrue(!level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(nest0).inflate(4),
                e -> e.getTags().contains(com.sugar.block.GuardianNestBlock.TAG)).isEmpty(), "El nido no hace salir a nadie");
        helper.assertTrue(doorOpen.test(gate), "No se abre la reja del nido");
        helper.runAfterDelay(50, () -> {
            com.sugar.block.WaveAltarBlock.activate(level, altarWave, level.getBlockState(altarWave), data);
            helper.assertTrue(!doorOpen.test(gate), "La reja del nido no se cierra con las oleadas");
            // Una bomba junto a un interruptor de obsidiana lo enciende
            AshBomb bomb = new AshBomb(ModEntities.ASH_BOMB.get(), level);
            bomb.moveTo(sw.getX() + 1.5, sw.getY() + 0.1, sw.getZ() + 0.5, 0, 0);
            level.addFreshEntity(bomb);
        });
        helper.runAfterDelay(50 + AshBomb.FUSE + 15, () ->
            helper.assertTrue(level.getBlockState(sw).getValue(EventSwitchBlock.ACTIVE), "La bomba no enciende el interruptor"));
        for (int w = 0; w < 3; w++) {
            final int wave = w;
            helper.runAfterDelay(50 + 80 * (w + 1), () -> {
                java.util.List<net.minecraft.world.entity.Mob> mobs = level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                        new net.minecraft.world.phys.AABB(altarWave).inflate(16), m -> m.getTags().contains(com.sugar.temple.WaveRoom.TAG));
                helper.assertTrue(!mobs.isEmpty(), "No ha salido la oleada " + (wave + 1));
                mobs.forEach(net.minecraft.world.entity.Entity::discard);
            });
        }
        helper.runAfterDelay(50 + 80 * 3 + 20, () -> {
            // Tras las oleadas sale la Matriarca; al morir se abre la sala
            var mats = level.getEntitiesOfClass(com.sugar.entity.NestMatriarch.class, new net.minecraft.world.phys.AABB(altarWave).inflate(16));
            helper.assertTrue(!mats.isEmpty(), "No sale la Matriarca del Nido");
            helper.assertTrue(!doorOpen.test(cage), "La jaula se abre antes de vencer a la Matriarca");
            mats.forEach(net.minecraft.world.entity.LivingEntity::kill);
        });
        helper.runAfterDelay(50 + 80 * 3 + 80, () -> {
            helper.assertTrue(doorOpen.test(cage) && data.isDone(cage), "Vencer a la Matriarca no abre la jaula del Gran Cofre");
            helper.assertTrue(doorOpen.test(gate), "La reja del nido no se vuelve a abrir");
            // Reliquias: al encontrar las tres se abre el tesoro
            for (BlockPos r : TempleService.positionsOf(level, data, com.sugar.block.RelicBlock.class))
                com.sugar.block.RelicBlock.collect(level, r, level.getBlockState(r), data, "Prueba");
            helper.assertTrue(doorOpen.test(com.sugar.temple.TempleObjectives.VAULT), "Las reliquias no abren la cámara del tesoro");
            // Llaves y cerraduras
            for (int key = 1; key <= 4; key++) openKeyChest(level, data, key);
            for (int ch : new int[]{1, 2, 3}) {
                BlockPos lock = lockOf(level, data, ch);
                helper.assertTrue(com.sugar.block.LockedDoorBlock.tryUnlock(level, lock, level.getBlockState(lock), data), "No se abre la cerradura " + ch);
            }
            TempleService.setDoors(server, data, com.sugar.temple.TempleObjectives.V_BRIDGE, true);
            for (BlockPos p : TempleService.positionsOf(level, data, com.sugar.block.BigChestBlock.class)) {
                var st = level.getBlockState(p);
                if (st.getValue(com.sugar.block.BigChestBlock.KIND) == com.sugar.block.BigChestBlock.BOSS_KEY)
                    com.sugar.block.BigChestBlock.open(level, p, st, data, null);
            }
            BlockPos bossLock = lockOf(level, data, com.sugar.temple.TempleObjectives.V_BOSS_DOOR);
            helper.assertTrue(com.sugar.block.LockedDoorBlock.tryUnlock(level, bossLock, level.getBlockState(bossLock), data), "No se abre la puerta del jefe");
            helper.assertTrue(TempleService.summonBoss(level, data, e -> {}) != null, "No despierta el jefe");
        });
        helper.runAfterDelay(50 + 80 * 3 + 80 + 120, () -> {
            var boss = TempleService.findBoss(level, data);
            helper.assertTrue(boss != null, "El jefe ha desaparecido");
            // Tótems: el jefe carga varios; romperlos le quita vida y corta la carga
            var totems = TempleService.positionsOf(level, data, com.sugar.block.BossTotemBlock.class);
            BlockPos alt = data.altar;
            int bumpers = 0;
            for (BlockPos q : BlockPos.betweenClosed(alt.offset(-12, 0, -12), alt.offset(12, 4, 12)))
                if (level.getBlockState(q).getBlock() instanceof com.sugar.block.StoneBumperBlock) bumpers++;
            helper.assertTrue(bumpers == 4 * 27, "Piezas de rebotador en la arena: " + bumpers);
            helper.assertTrue(totems.size() == 6, "Tótems en la arena: " + totems.size());
            boss.debugTotems();
            var lit = totems.stream().filter(t -> level.getBlockState(t).getValue(com.sugar.block.BossTotemBlock.CHARGED)).toList();
            helper.assertTrue(lit.size() >= 2, "El jefe no carga los tótems: " + lit.size());
            float hp = boss.getHealth();
            for (BlockPos t : lit) helper.assertTrue(com.sugar.block.BossTotemBlock.hit(level, t, data, 15, null), "El tótem no se rompe");
            helper.assertTrue(boss.getHealth() < hp, "Romper tótems no le quita vida");
            BlockPos broken = lit.get(0);
            helper.assertTrue(level.getBlockState(broken).getValue(com.sugar.block.BossTotemBlock.BUILD) == 0, "El tótem roto no queda en escombros");
            level.getBlockState(broken).tick(level, broken, level.random);
            helper.assertTrue(level.getBlockState(broken).getValue(com.sugar.block.BossTotemBlock.BUILD) == 1, "El tótem no se reconstruye");
            boss.debugTotems();

            // ---- Jugadores conectados de verdad (simulados): kit, admins en creativo, gemas, muerte y desconexión ----
            net.minecraft.world.phys.Vec3 in = net.minecraft.world.phys.Vec3.atBottomCenterOf(data.altar.offset(4, 1, 0));
            var diamond = net.minecraft.world.item.Items.DIAMOND;
            var sword = net.minecraft.world.item.Items.NETHERITE_SWORD;
            ServerPlayer p1 = mockPlayer(level, "sugar_p1", false, in), admin = mockPlayer(level, "sugar_admin", true, in), p3 = mockPlayer(level, "sugar_p3", false, in);
            for (ServerPlayer pl : new ServerPlayer[]{p1, p3}) { pl.getInventory().clearContent(); pl.getInventory().add(new net.minecraft.world.item.ItemStack(diamond, 5)); }
            helper.assertTrue(TempleService.playersInside(level, data).size() == 3, "Jugadores dentro: " + TempleService.playersInside(level, data).size());
            helper.assertTrue(TempleService.fightersInside(level, data).size() == 2, "El admin en creativo cuenta como jugador");
            com.sugar.temple.KitService.sync(server);
            helper.assertTrue(com.sugar.temple.KitService.hasKit(p1) && com.sugar.temple.KitService.hasKit(p3), "Los jugadores no reciben el kit al estar en el evento");
            helper.assertTrue(!com.sugar.temple.KitService.hasKit(admin), "El admin en creativo recibe el kit");
            helper.assertTrue(p1.getInventory().countItem(sword) == 1 && p1.getInventory().countItem(diamond) == 0, "El kit no sustituye al inventario");
            // Gemas: solo para el admin en creativo
            helper.assertTrue(TempleService.giveGems(level, data) == 1, "Las gemas no van solo a los de creativo");
            helper.assertTrue(admin.getInventory().countItem(com.sugar.registry.ModItems.GEM_BEAST.get()) == 1, "El admin no recibe la Gema de la Bestia");
            // Desconectarse con el kit puesto: recupera su inventario antes de guardarse
            server.getPlayerList().remove(p1);
            helper.assertTrue(!com.sugar.temple.KitService.hasKit(p1) && p1.getInventory().countItem(diamond) == 5 && p1.getInventory().countItem(sword) == 0,
                    "Al desconectarse no recupera su inventario");
            // Morir con el kit: las piezas no caen al suelo y al reaparecer vuelve a tenerlo
            p3.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(p3.isDeadOrDying(), "El jugador simulado no muere");
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(data.altar).inflate(12),
                    it -> com.sugar.temple.KitService.isKitItem(it.getItem())).isEmpty(), "Las piezas del kit caen al morir");
            com.sugar.temple.KitService.sync(server);
            helper.assertTrue(com.sugar.temple.KitService.hasKit(p3), "Se le devuelve el inventario estando muerto");
            ServerPlayer p3b = server.getPlayerList().respawn(p3, false);
            helper.assertTrue(com.sugar.temple.KitService.hasKit(p3b) && p3b.getInventory().countItem(sword) == 1
                    && p3b.getInventory().armor.get(2).is(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE), "Al reaparecer no vuelve a tener el kit");
            TempleService.reset(server, data);
            // Fin del evento: quien seguía con el kit recupera lo suyo
            com.sugar.temple.KitService.sync(server);
            helper.assertTrue(!com.sugar.temple.KitService.hasKit(p3b) && p3b.getInventory().countItem(diamond) == 5 && p3b.getInventory().countItem(sword) == 0,
                    "Al terminar el evento no recupera su inventario");
            server.getPlayerList().remove(p3b);
            server.getPlayerList().remove(admin);
            helper.assertTrue(totems.stream().noneMatch(t -> level.getBlockState(t).getValue(com.sugar.block.BossTotemBlock.CHARGED)), "El reset no apaga los tótems");
            helper.assertTrue(totems.stream().allMatch(t -> com.sugar.block.BossTotemBlock.whole(level.getBlockState(t))), "El reset no rehace los tótems");
            helper.assertTrue(data.progressMask == 0 && !data.active && !data.open && data.keys == 0, "El reset no borra el progreso");
            helper.assertTrue(!doorOpen.test(com.sugar.temple.TempleObjectives.ENTRANCE), "El reset no cierra la entrada");
            helper.assertTrue(!doorOpen.test(cage), "El reset no cierra las jaulas");
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(nest0).inflate(24),
                    e -> e.getTags().contains(com.sugar.block.GuardianNestBlock.TAG)).isEmpty(), "El reset no quita a los guardianes");
            saved.remove(TempleType.CENIZA);
            for (int[] c : forced) level.setChunkForced(c[0], c[1], false);
            helper.succeed();
        });
    }

    /** Un jugador conectado de mentira: entra en la lista de jugadores del servidor como uno real, sin cliente detrás. */
    private static ServerPlayer mockPlayer(ServerLevel level, String name, boolean creative, net.minecraft.world.phys.Vec3 at) {
        var server = level.getServer();
        ServerPlayer p = new ServerPlayer(server, level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name));
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        channel.attr(net.minecraft.network.Connection.ATTRIBUTE_PROTOCOL).set(net.minecraft.network.ConnectionProtocol.PLAY);
        server.getPlayerList().placeNewPlayer(connection, p);
        p.setGameMode(creative ? net.minecraft.world.level.GameType.CREATIVE : net.minecraft.world.level.GameType.SURVIVAL);
        p.teleportTo(level, at.x, at.y, at.z, 0, 0);
        return p;
    }
}
