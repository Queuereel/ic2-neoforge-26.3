package ic2.neoforge.client;

import ic2.core.event.EventHandlerClient;
import ic2.core.event.TickHandler;
import ic2.core.item.Ic2InventoryTickItem;
import ic2.core.item.armor.jetpack.JetpackHandler;
import ic2.core.item.armor.jetpack.LayerJetpackOverride;
import ic2.core.proxy.SideProxyClient;
import ic2.core.sound.DeferredSoundOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Client ticks, HUD, connection, overlay and the jetpack armor layer. */
final class NeoClientLifecycle {
  private NeoClientLifecycle() {}

  static void registerModBus(IEventBus modBus) {
    modBus.addListener(NeoClientLifecycle::addLayers);
    modBus.addListener(NeoClientLifecycle::registerHud);
  }

  static void registerGameBus(IEventBus bus) {
    bus.addListener(ClientTickEvent.Pre.class, NeoClientLifecycle::onTickStart);
    bus.addListener(ClientTickEvent.Post.class, NeoClientLifecycle::onTickEnd);
    bus.addListener(ClientPlayerNetworkEvent.LoggingIn.class, NeoClientLifecycle::onLogin);
    bus.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> EventHandlerClient.onDisconnect());
    bus.addListener(LevelEvent.Load.class, NeoClientLifecycle::onLevelLoad);
    bus.addListener(ExtractLevelRenderStateEvent.class, NeoClientLifecycle::extractOverlay);
    bus.addListener(SubmitCustomGeometryEvent.class, NeoClientLifecycle::submitOverlay);
    bus.addListener(ItemTooltipEvent.class, NeoClientLifecycle::tooltip);
  }

  private static void onTickStart(ClientTickEvent.Pre event) {
    TickHandler.onClientTick();
  }

  private static void onTickEnd(ClientTickEvent.Post event) {
    Minecraft client = Minecraft.getInstance();
    if (client.player != null) {
      var inventory = client.player.getInventory();
      for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
        var stack = inventory.getItem(slot);
        if (stack.getItem() instanceof Ic2InventoryTickItem tickingItem) {
          tickingItem.tickInventory(
              stack, client.player.level(), client.player, slot, slot == inventory.getSelectedSlot());
        }
      }
    }
    DeferredSoundOps.flush();
  }

  private static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
    ic2.neoforge.NeoEnvProxy.completeRegistryInit();
    EventHandlerClient.onClientPlayerJoin(event.getPlayer());
  }

  private static void onLevelLoad(LevelEvent.Load event) {
    if (!(event.getLevel() instanceof ClientLevel world)) {
      return;
    }
    Minecraft client = Minecraft.getInstance();
    TickHandler.requestSingleWorldTick(
        world,
        loadedWorld -> {
          var current = client.player;
          if (SideProxyClient.mc().player != null && current != null && current.level() == loadedWorld) {
            EventHandlerClient.onClientPlayerJoin(current);
          }
        });
  }

  private static void extractOverlay(ExtractLevelRenderStateEvent event) {
    EventHandlerClient.extractBlockHighlight(
        event.getRenderState(), event.getLevel(), Minecraft.getInstance().hitResult);
  }

  private static void submitOverlay(SubmitCustomGeometryEvent event) {
    EventHandlerClient.submitBlockHighlight(
        event.getLevelRenderState(), event.getPoseStack(), event.getSubmitNodeCollector());
  }

  private static void tooltip(ItemTooltipEvent event) {
    JetpackHandler handler = JetpackHandler.instance;
    if (handler != null) {
      handler.appendTooltip(event.getItemStack(), event.getToolTip());
    }
  }

  private static void registerHud(RegisterGuiLayersEvent event) {
    event.registerAbove(
        VanillaGuiLayers.HOTBAR,
        Identifier.fromNamespaceAndPath("ic2", "hud"),
        (graphics, delta) -> EventHandlerClient.onRenderHotBar(graphics));
  }

  private static void addLayers(EntityRenderersEvent.AddLayers event) {
    for (var type : event.getEntityTypes()) {
      attach(event.getRenderer(type));
    }
    for (PlayerModelType skin : event.getSkins()) {
      attach(event.getPlayerRenderer(skin));
      attach(event.getMannequinRenderer(skin));
    }
  }

  private static void attach(EntityRenderer<?, ?> renderer) {
    if (renderer instanceof LivingEntityRenderer<?, ?, ?> living) {
      LayerJetpackOverride.attachTo(living);
    }
  }
}
