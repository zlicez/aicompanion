package com.mixan.aicompanion;

import com.mixan.aicompanion.config.CompanionConfig;
import com.mixan.aicompanion.entity.CompanionEntity;
import com.mixan.aicompanion.item.CompanionCoreItem;
import com.mixan.aicompanion.llm.AnthropicClient;
import com.mixan.aicompanion.llm.LlmClient;
import com.mixan.aicompanion.llm.OllamaClient;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import java.util.concurrent.CompletableFuture;

@Mod(CompanionMod.MODID)
public class CompanionMod {
    public static final String MODID = "aicompanion";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<CompanionEntity>> COMPANION =
            ENTITY_TYPES.register("companion", () -> EntityType.Builder
                    .of(CompanionEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F)
                    .build("companion"));

    public static final DeferredItem<Item> COMPANION_CORE =
            ITEMS.register("companion_core", () -> new CompanionCoreItem(new Item.Properties().stacksTo(1)));

    public CompanionMod(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::onAttributeCreation);
        modEventBus.addListener(this::addCreative);
        ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        NeoForge.EVENT_BUS.register(this);
        modContainer.registerConfig(ModConfig.Type.COMMON, CompanionConfig.SPEC);
        LOGGER.info("[AI Companion] mod constructed");
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("[AI Companion] common setup complete");
    }

    private void onAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(COMPANION.get(), CompanionEntity.createAttributes().build());
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(COMPANION_CORE.get());
        }
    }

    public static LlmClient currentClient() {
        String backend = CompanionConfig.BACKEND.get();
        if ("anthropic".equalsIgnoreCase(backend)) {
            return new AnthropicClient(CompanionConfig.ANTHROPIC_API_KEY.get(), CompanionConfig.ANTHROPIC_MODEL.get());
        }
        return new OllamaClient(CompanionConfig.OLLAMA_URL.get(), CompanionConfig.OLLAMA_MODEL.get());
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        LlmClient client = currentClient();
        LOGGER.info("[AI Companion] LLM backend: {} — checking availability...", client.name());
        CompletableFuture.runAsync(() -> {
            boolean ok = client.ping();
            if (ok) {
                LOGGER.info("[AI Companion] LLM backend reachable: {}", client.name());
            } else {
                LOGGER.warn("[AI Companion] LLM backend NOT reachable: {} (is Ollama running / API key set?)", client.name());
            }
        });
    }
}
