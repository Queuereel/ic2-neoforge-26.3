package ic2.neoforge;

import ic2.api.block.IPlayerBreakInterceptor;
import ic2.core.event.EventHandler;
import ic2.core.event.TickHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * World, tick and interaction hooks on the game event bus.
 *
 * <p>Item use before the block's own use needs no listener: {@code PriorityUsableItem#onItemUseFirst}
 * overrides NeoForge's item hook of the same signature. The post-break notification comes from
 * {@code ServerPlayerGameModeMixin}, and the damage and fall hooks from the shared mixins.
 */
final class NeoLifecycle {
  private NeoLifecycle() {}

  static void register(IEventBus bus) {
    // Fired after a server or client applies tags, which is when item components are bound.
    bus.addListener(TagsUpdatedEvent.class, event -> NeoEnvProxy.completeRegistryInit());
    bus.addListener(ServerStartedEvent.class, event -> {
      NeoEnvProxy.completeRegistryInit();
      EventHandler.onServerStart(event.getServer());
    });

    bus.addListener(LevelEvent.Load.class, event -> {
      if (event.getLevel() instanceof ServerLevel level) EventHandler.onWorldLoad(level);
    });
    bus.addListener(LevelEvent.Unload.class, event -> {
      if (event.getLevel() instanceof ServerLevel level) EventHandler.onWorldUnload(level);
    });
    bus.addListener(ChunkEvent.Load.class, event -> {
      if (event.getLevel() instanceof ServerLevel && event.getChunk() instanceof LevelChunk chunk) {
        EventHandler.onChunkLoad(chunk);
      }
    });
    bus.addListener(ChunkEvent.Unload.class, event -> {
      if (event.getLevel() instanceof ServerLevel && event.getChunk() instanceof LevelChunk chunk) {
        EventHandler.onChunkUnload(chunk);
      }
    });

    bus.addListener(LevelTickEvent.Pre.class, event -> {
      if (event.getLevel() instanceof ServerLevel level) TickHandler.onWorldTickStart(level);
    });
    bus.addListener(LevelTickEvent.Post.class, event -> {
      if (event.getLevel() instanceof ServerLevel level) TickHandler.onWorldTickEnd(level);
    });
    bus.addListener(ServerTickEvent.Pre.class, event -> TickHandler.onServerTick());

    // Fires for server players and for the local client player. Other players' entities on a client
    // are skipped: IC2's per-player logic (jetpack, fence) belongs to the controlling side.
    bus.addListener(PlayerTickEvent.Pre.class, event -> {
      if (isControlledHere(event.getEntity().level(), event.getEntity())) {
        EventHandler.onPlayerTickStart(event.getEntity());
      }
    });
    bus.addListener(PlayerTickEvent.Post.class, event -> {
      if (isControlledHere(event.getEntity().level(), event.getEntity())) {
        EventHandler.onPlayerTick(event.getEntity());
      }
    });
    bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
        event -> EventHandler.onPlayerLogout(event.getEntity()));

    bus.addListener(BreakBlockEvent.class, event -> {
      if (!(event.getLevel() instanceof Level level)) return;
      var player = event.getPlayer();
      var pos = event.getPos();
      var state = event.getState();
      if (state.getBlock() instanceof IPlayerBreakInterceptor interceptor
          && interceptor.onPlayerBreak(state, level, pos, player)) {
        event.setCanceled(true);
      } else if (!EventHandler.beforeBlockBreak(
          level, player, pos, state, level.getBlockEntity(pos))) {
        event.setCanceled(true);
      }
    });
    bus.addListener(PlayerInteractEvent.LeftClickBlock.class, event -> {
      var player = event.getEntity();
      if (player.isSpectator()
          || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) {
        return;
      }
      if (EventHandler.onEntitySwingHand(player, event.getHand())
          || EventHandler.onBlockStartBreak(
                  player, event.getLevel(), event.getHand(), event.getPos(), event.getFace())
              == InteractionResult.FAIL) {
        event.setCanceled(true);
      }
    });
    bus.addListener(AttackEntityEvent.class, event -> {
      var player = event.getEntity();
      if (!player.isSpectator() && !EventHandler.onAttackEntity(player, event.getTarget())) {
        event.setCanceled(true);
      }
    });
    bus.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
      var player = event.getEntity();
      if (!player.isSpectator()
          && EventHandler.onEntityInteract(player, event.getHand(), event.getTarget())) {
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
      }
    });
  }

  /** Server players tick on the server; on a client only the local player is simulated. */
  private static boolean isControlledHere(Level level, net.minecraft.world.entity.player.Player player) {
    return !level.isClientSide() || player.isLocalPlayer();
  }
}
