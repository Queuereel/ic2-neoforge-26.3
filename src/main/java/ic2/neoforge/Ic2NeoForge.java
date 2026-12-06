package ic2.neoforge;

import ic2.core.event.EventHandler;
import ic2.core.init.BlocksItems;
import ic2.core.init.IC2Config;
import ic2.core.loot.Ic2LootNbtProviderTypes;
import ic2.core.ref.Ic2Fluids;
import java.io.IOException;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Common entrypoint.
 *
 * <p>IC2 builds its content in one ordered pass: fluids, potions, then blocks/items/block entities,
 * fluid buckets, loot providers and finally game events and sounds. Each step can reference objects
 * made by the steps before it, so the order matters more than which registry event runs it.
 * NeoForge keeps every registry unfrozen for the whole {@link RegisterEvent} phase and fires the
 * attribute and data-component registries first (items and effects need both at construction), so
 * the whole pass runs once from the first registry event after those two.
 */
@Mod(Ic2NeoForge.MOD_ID)
public final class Ic2NeoForge {
  public static final String MOD_ID = "ic2";
  private static final Logger LOGGER = LogManager.getLogger(MOD_ID);

  private static boolean contentRegistered;

  public Ic2NeoForge(IEventBus modBus) {
    modBus.addListener(Ic2NeoForge::onRegister);
    modBus.addListener(Ic2NeoForge::onCommonSetup);
    modBus.addListener(NeoEnvProxy::applyBurnTimes);
    NeoNetwork.register(modBus);
    NeoBiomeModifier.register(modBus);
    NeoLifecycle.register(NeoForge.EVENT_BUS);
    NeoLootInjections.register(NeoForge.EVENT_BUS);
  }

  private static void onRegister(RegisterEvent event) {
    if (contentRegistered
        || event.getRegistryKey().equals(Registries.ATTRIBUTE)
        || event.getRegistryKey().equals(Registries.DATA_COMPONENT_TYPE)) {
      return;
    }
    contentRegistered = true;

    loadConfig();
    ic2.core.ChunkLoaderLogic.init();
    Ic2Fluids.init();
    BlocksItems.initPotions();
    EventHandler.onInitEarly();
    NeoFluidHandler.registerPendingItems();
    Ic2LootNbtProviderTypes.init();
    EventHandler.onInitGameEvents();
  }

  private static void onCommonSetup(FMLCommonSetupEvent event) {
    event.enqueueWork(
        () -> {
          EventHandler.onInit();
          // Item components are bound when world data loads, after mod setup. Stack-dependent
          // setup waits for that boundary on both dedicated servers and clients.
          ic2.core.IC2.envProxy.runAfterRegistryInit(EventHandler::onInitLate);
        });
  }

  private static void loadConfig() {
    try {
      IC2Config.SPEC.load(FMLPaths.CONFIGDIR.get().resolve("ic2.cfg"));
      IC2Config.SPEC.save();
    } catch (IOException e) {
      LOGGER.error("failed to load the IC2 common config", e);
    }
  }
}
