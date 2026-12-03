package com.sugar.temple;

import com.sugar.SugarConfig;
import com.sugar.SugarMod;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kit del evento: mientras un templo está en marcha, todos juegan con el mismo equipo.
 *  - Al empezar (o al entrar tarde) se guarda en disco el inventario del jugador y se le da el kit:
 *    armadura de netherita con Protección III y espada de netherita, irrompibles, más lo que diga
 *    la tabla de botín sugar:kits/evento (arco, flechas, comida, antorchas).
 *  - Al caer el jefe, con /event stop o reset, al salir del templo, al desconectarse o al parar el
 *    servidor, recupera su inventario. Lo que ganó dentro (objetos del templo, recompensas) se lo queda.
 *  - Las piezas del kit llevan una marca: no se pueden tirar, no caen al morir y desaparecen del
 *    inventario de quien no esté en el evento.
 */
@Mod.EventBusSubscriber(modid = SugarMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class KitService {
    public static final String MARK = "sugar_kit";
    private static final ResourceLocation EXTRAS = new ResourceLocation(SugarMod.MODID, "kits/evento");

    private KitService() {}

    // ---------- Guardado ----------

    public static class Store extends SavedData {
        final Map<UUID, CompoundTag> saved = new HashMap<>();

        static Store get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(Store::load, Store::new, "sugar_kits");
        }

        static Store load(CompoundTag tag) {
            Store s = new Store();
            ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) s.saved.put(list.getCompound(i).getUUID("id"), list.getCompound(i));
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            list.addAll(saved.values());
            tag.put("players", list);
            return tag;
        }
    }

    public static boolean hasKit(ServerPlayer p) {
        return Store.get(p.server).saved.containsKey(p.getUUID());
    }

    public static boolean isKitItem(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getBoolean(MARK);
    }

    // ---------- Dar y devolver ----------

    private static ItemStack piece(Item item, boolean armor) {
        ItemStack s = new ItemStack(item);
        if (armor) s.enchant(Enchantments.ALL_DAMAGE_PROTECTION, 3);
        s.getOrCreateTag().putBoolean("Unbreakable", true);
        s.getOrCreateTag().putBoolean(MARK, true);
        return s;
    }

    private static void removeKitItems(Player p) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isKitItem(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
    }

    /** Pone el kit (quitando antes cualquier pieza marcada, para no duplicar). No guarda nada. */
    public static void equip(ServerPlayer p) {
        removeKitItems(p);
        putOrGive(p, EquipmentSlot.HEAD, piece(Items.NETHERITE_HELMET, true));
        putOrGive(p, EquipmentSlot.CHEST, piece(Items.NETHERITE_CHESTPLATE, true));
        putOrGive(p, EquipmentSlot.LEGS, piece(Items.NETHERITE_LEGGINGS, true));
        putOrGive(p, EquipmentSlot.FEET, piece(Items.NETHERITE_BOOTS, true));
        give(p, piece(Items.NETHERITE_SWORD, false));
        LootParams params = new LootParams.Builder(p.serverLevel())
                .withParameter(LootContextParams.THIS_ENTITY, p).withParameter(LootContextParams.ORIGIN, p.position())
                .create(LootContextParamSets.GIFT);
        for (ItemStack s : p.server.getLootData().getLootTable(EXTRAS).getRandomItems(params)) {
            s.getOrCreateTag().putBoolean(MARK, true);
            give(p, s);
        }
        p.inventoryMenu.broadcastChanges();
    }

    private static void putOrGive(ServerPlayer p, EquipmentSlot slot, ItemStack stack) {
        if (p.getItemBySlot(slot).isEmpty()) p.setItemSlot(slot, stack); else give(p, stack);
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    /** Guarda el inventario del jugador en disco, lo vacía y le da el kit. */
    public static void start(ServerPlayer p, TempleData data) {
        Store store = Store.get(p.server);
        if (store.saved.containsKey(p.getUUID())) return;
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", p.getUUID());
        tag.putString("temple", data.type.id());
        tag.put("inv", p.getInventory().save(new ListTag()));
        store.saved.put(p.getUUID(), tag);
        store.setDirty();
        p.getInventory().clearContent();
        equip(p);
        p.sendSystemMessage(Component.literal("⚔ Kit del evento equipado. Tu inventario está guardado y volverá al terminar.").withStyle(ChatFormatting.AQUA));
    }

    /** Devuelve el inventario guardado. Lo que haya conseguido durante el evento (sin marca) se lo queda. */
    public static void restore(ServerPlayer p) {
        Store store = Store.get(p.server);
        CompoundTag tag = store.saved.get(p.getUUID());
        if (tag == null) return;
        Inventory inv = p.getInventory();
        List<ItemStack> earned = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && !isKitItem(s)) earned.add(s.copy());
        }
        inv.clearContent();
        inv.load(tag.getList("inv", Tag.TAG_COMPOUND));
        store.saved.remove(p.getUUID());
        store.setDirty();
        for (ItemStack s : earned) give(p, s);
        p.inventoryMenu.broadcastChanges();
        p.sendSystemMessage(Component.literal("Has recuperado tu inventario.").withStyle(ChatFormatting.AQUA));
    }

    // ---------- Quién debe llevarlo ----------

    private static boolean running(TempleData data) {
        return data.active && !data.isDone(TempleObjectives.BOSS);
    }

    /** Pone el kit a quien está en un templo en marcha y se lo quita a quien ya no lo está. */
    public static void sync(MinecraftServer server) {
        if (!SugarConfig.EVENT_KIT.get()) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) if (hasKit(p) && p.isAlive()) restore(p);
            return;
        }
        Map<UUID, TempleData> inside = new HashMap<>();
        for (TempleData data : TempleSavedData.get(server).all()) {
            ServerLevel level = TempleService.levelOf(server, data);
            if (level == null || !running(data)) continue;
            for (ServerPlayer p : TempleService.playersInside(level, data)) if (!p.isCreative()) inside.put(p.getUUID(), data);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive()) continue;                       // muerto: se decide al reaparecer
            boolean kitted = hasKit(p);
            TempleData data = inside.get(p.getUUID());
            if (data != null && !kitted) start(p, data);
            else if (data == null && kitted) restore(p);
            else if (data == null && !p.isCreative()) removeKitItems(p);   // piezas sueltas fuera del evento
        }
    }

    // ---------- Eventos ----------

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && hasKit(p)) restore(p);
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) if (hasKit(p)) restore(p);
    }

    /** Las piezas del kit no se pueden tirar: vuelven al inventario. */
    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        ItemEntity item = event.getEntity();
        if (!isKitItem(item.getItem())) return;
        event.setCanceled(true);
        event.getPlayer().getInventory().add(item.getItem());
    }

    /** Al morir no caen las piezas del kit. */
    @SubscribeEvent
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof Player) event.getDrops().removeIf(d -> isKitItem(d.getItem()));
    }

    /** Al reaparecer con el evento en marcha vuelve a tener el kit completo. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && hasKit(p)) equip(p);
    }
}
