package ic2.neoforge;

import ic2.core.IC2;
import ic2.core.network.Ic2Payload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Carries IC2's own wire format in a single typed payload, and has NeoForge send IC2's client
 * machine and crafting interfaces the complete recipes they look up.
 */
public final class NeoNetwork {
  private static final String PROTOCOL_VERSION = "1";

  private NeoNetwork() {}

  static void register(IEventBus modBus) {
    modBus.addListener(NeoNetwork::registerPayloads);
    // Fired for a joining player and for every player after a datapack reload.
    NeoForge.EVENT_BUS.addListener(NeoNetwork::syncRecipes);
  }

  private static void registerPayloads(RegisterPayloadHandlersEvent event) {
    // The client-bound handler is registered by the client entrypoint.
    event
        .registrar(PROTOCOL_VERSION)
        .playBidirectional(
            Ic2Payload.TYPE,
            Ic2Payload.CODEC,
            (payload, context) -> dispatch(payload, context.player(), true));
  }

  /** Hands a received payload to the IC2 network manager of the receiving side. */
  public static void dispatch(Ic2Payload payload, Player player, boolean server) {
    var buffer = Unpooled.wrappedBuffer(payload.data());
    try {
      IC2.network.get(server).onPacket(buffer, player);
    } finally {
      buffer.release();
    }
  }

  private static void syncRecipes(OnDatapackSyncEvent event) {
    event.sendRecipes(BuiltInRegistries.RECIPE_TYPE);
  }
}
