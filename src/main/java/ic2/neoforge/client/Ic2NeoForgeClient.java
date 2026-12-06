package ic2.neoforge.client;

import ic2.core.event.EventHandlerClient;
import ic2.core.gui.GlTexture;
import ic2.core.init.IC2ClientConfig;
import ic2.core.network.Ic2Payload;
import ic2.neoforge.Ic2NeoForge;
import ic2.neoforge.NeoNetwork;
import ic2.neoforge.client.model.Ic2ModelLoaders;
import java.io.IOException;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Client entrypoint. Common content stays in {@link Ic2NeoForge}. */
@Mod(value = Ic2NeoForge.MOD_ID, dist = Dist.CLIENT)
public final class Ic2NeoForgeClient {
  private static final Logger LOGGER = LogManager.getLogger("ic2");

  public Ic2NeoForgeClient(IEventBus modBus) {
    modBus.addListener(NeoClientEnvProxy::onScreens);
    modBus.addListener(NeoClientEnvProxy::onBlockColors);
    modBus.addListener(NeoClientEnvProxy::onKeys);
    modBus.addListener(NeoClientEnvProxy::onRenderers);
    modBus.addListener(NeoClientFluidHandler::registerModels);
    modBus.addListener(Ic2ModelLoaders::registerLoaders);
    modBus.addListener(Ic2ModelLoaders::wrapBakedModels);
    modBus.addListener(Ic2NeoForgeClient::onClientSetup);
    modBus.addListener(Ic2NeoForgeClient::onReloadListeners);
    modBus.addListener(Ic2NeoForgeClient::onClientPayloads);
    NeoClientLifecycle.registerModBus(modBus);
    NeoClientLifecycle.registerGameBus(NeoForge.EVENT_BUS);
    LegacyItemModel.register(modBus);
  }

  private static void onClientPayloads(RegisterClientPayloadHandlersEvent event) {
    event.register(
        Ic2Payload.TYPE, (payload, context) -> NeoNetwork.dispatch(payload, context.player(), false));
  }

  private static void onReloadListeners(AddClientReloadListenersEvent event) {
    event.addListener(Identifier.fromNamespaceAndPath("ic2", "model_json"), new Ic2ModelJson());
    event.addListener(Identifier.fromNamespaceAndPath("ic2", "gui_textures"), GlTexture.RELOAD_LISTENER);
  }

  private static void onClientSetup(FMLClientSetupEvent event) {
    event.enqueueWork(
        () -> {
          loadClientConfig();
          EventHandlerClient.onClientSetup();
          EventHandlerClient.onSoundSetup();
        });
  }

  private static void loadClientConfig() {
    try {
      IC2ClientConfig.SPEC.load(FMLPaths.CONFIGDIR.get().resolve("ic2-client.cfg"));
      IC2ClientConfig.SPEC.save();
    } catch (IOException e) {
      LOGGER.error("failed to load the IC2 client config", e);
    }
  }
}
