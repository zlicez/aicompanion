package com.mixan.aicompanion.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Arrays;

/**
 * Mod configuration, written to {@code config/aicompanion-common.toml}.
 *
 * <p>Switching the AI "brain" between the local model and the Claude API is a single
 * value here: {@code backend = "ollama"} (default, free) or {@code backend = "anthropic"}.</p>
 */
public class CompanionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.ConfigValue<String> BACKEND = BUILDER
            .comment("Which LLM backend to use: \"ollama\" (local, free) or \"anthropic\" (Claude API, paid).")
            .defineInList("backend", "ollama", Arrays.asList("ollama", "anthropic"));

    public static final ModConfigSpec.ConfigValue<String> OLLAMA_URL = BUILDER
            .comment("Base URL of the local Ollama server.")
            .define("ollamaUrl", "http://127.0.0.1:11434");

    public static final ModConfigSpec.ConfigValue<String> OLLAMA_MODEL = BUILDER
            .comment("Ollama model name. Pull it first with: ollama pull <model>. "
                    + "qwen2.5:7b fits an 8 GB GPU fully; qwen2.5:14b is smarter but spills to CPU on 8 GB.")
            .define("ollamaModel", "qwen2.5:7b");

    public static final ModConfigSpec.ConfigValue<String> ANTHROPIC_MODEL = BUILDER
            .comment("Claude model id, used only when backend = anthropic.")
            .define("anthropicModel", "claude-opus-4-8");

    public static final ModConfigSpec.ConfigValue<String> ANTHROPIC_API_KEY = BUILDER
            .comment("Anthropic API key. Only needed when backend = anthropic. Leave empty to stay fully local.")
            .define("anthropicApiKey", "");

    public static final ModConfigSpec.ConfigValue<String> COMPANION_NAME = BUILDER
            .comment("Default companion name. Normally set via the in-game menu on world load.")
            .define("companionName", "");

    public static final ModConfigSpec.BooleanValue ENABLE_VOICE = BUILDER
            .comment("Enable voice input/output (added in a later version).")
            .define("enableVoice", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private CompanionConfig() {
    }
}
