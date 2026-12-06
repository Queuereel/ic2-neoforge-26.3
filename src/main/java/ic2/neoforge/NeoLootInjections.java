package ic2.neoforge;

import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.LootTableLoadEvent;

/**
 * Adds IC2's chest loot to twelve vanilla structure chests: each gets one extra pool that rolls the
 * matching {@code ic2:chests/...} table, without conditions.
 */
final class NeoLootInjections {
  private static final Map<Identifier, ResourceKey<LootTable>> INJECTIONS =
      Map.ofEntries(
          entry(BuiltInLootTables.ABANDONED_MINESHAFT, "chests/abandoned_mineshaft"),
          entry(BuiltInLootTables.DESERT_PYRAMID, "chests/desert_pyramid"),
          entry(BuiltInLootTables.END_CITY_TREASURE, "chests/end_city_treasure"),
          entry(BuiltInLootTables.IGLOO_CHEST, "chests/igloo_chest"),
          entry(BuiltInLootTables.JUNGLE_TEMPLE, "chests/jungle_temple"),
          entry(BuiltInLootTables.NETHER_BRIDGE, "chests/nether_bridge"),
          entry(BuiltInLootTables.SIMPLE_DUNGEON, "chests/simple_dungeon"),
          entry(BuiltInLootTables.SPAWN_BONUS_CHEST, "chests/spawn_bonus_chest"),
          entry(BuiltInLootTables.STRONGHOLD_CORRIDOR, "chests/stronghold_corridor"),
          entry(BuiltInLootTables.STRONGHOLD_CROSSING, "chests/stronghold_crossing"),
          entry(BuiltInLootTables.STRONGHOLD_LIBRARY, "chests/stronghold_library"),
          entry(BuiltInLootTables.VILLAGE_TOOLSMITH, "chests/village_toolsmith"));

  private NeoLootInjections() {}

  private static Map.Entry<Identifier, ResourceKey<LootTable>> entry(
      ResourceKey<LootTable> vanilla, String ic2Path) {
    return Map.entry(
        vanilla.identifier(),
        ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("ic2", ic2Path)));
  }

  static void register(IEventBus bus) {
    bus.addListener(LootTableLoadEvent.class, event -> {
      ResourceKey<LootTable> injection = INJECTIONS.get(event.getName());
      if (injection == null) {
        return;
      }

      var tables = event.getRegistries().lookupOrThrow(Registries.LOOT_TABLE);
      event
          .getTable()
          .addPool(
              LootPool.lootPool()
                  .add(NestedLootTable.lootTableReference(tables.getOrThrow(injection)))
                  .build());
    });
  }
}
