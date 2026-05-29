# Handoff — AI Companion mod (for Claude Code)

> Working context for the next Claude Code session. Read this first, then continue from **Next step**.

## Goal
A personal Minecraft mod: an **AI-driven companion** the player can summon, **name**, **talk to** (chat now, voice later), and **assign tasks** (follow, gather, craft, defend, attack). The companion must be **world-aware** (its position, surroundings, the player, current goal) and hold conversation context.

The "brain" is a **pluggable LLM backend**, chosen in config:
- **Ollama** (local, free, private) — DEFAULT. Model `qwen2.5:7b` (fallback `qwen2.5:3b`).
- **Claude API** (`backend = anthropic`) — opt-in, paid, much smarter (Opus).

Hard constraint set by the user: **no scraping of the Claude.ai web account** (ToS violation). Only the official API or a local model.

## Tech stack
- **NeoForge 1.21.1**, ModDevGradle `2.0.141`, NeoForge `21.1.231`, **Java 21**.
- Project root: this folder (`ai-companion-mod/`). Package `com.mixan.aicompanion`, mod id `aicompanion`.
- Build: `./gradlew build`; run in dev: `./gradlew runClient`. Output jar: `build/libs/aicompanion-<ver>.jar`.
- LLM transport: the mod calls the model **directly over local HTTP** (no WebSocket, no separate bridge process). Gson (bundled) for JSON.

## Current state — what works (verified in-game)
- **M1** skeleton: mod loads, config `config/aicompanion-common.toml` (backend switch ollama/anthropic), LLM ping on server start.
- **M2** entity + item + commands: `CompanionEntity` (TamableAnimal — float/sit/follow-owner/stroll/look goals; right-click empty hand toggles sit with sound + actionbar). `CompanionCoreItem` (right-click a block → spawn tamed companion). `/companion summon|dismiss|come|rename <name>`. Humanoid renderer + generated 64x64 skin + 16x16 item icon. Shaped recipe (emerald/gold/diamond, EGE/GDG/EGE).
- **M3** world-load flow: on first login a **`CompanionChoiceScreen`** asks "with AI companion or without?". Without → remembered, never prompts again. With → **`CompanionNamingScreen`** → on confirm, server stores the name in `CompanionSavedData` (per-world, with a `decided` flag) and **spawns** a named companion. Networking via NeoForge payloads (`net/` package).
- **M4** chat: type `@Name ...` or `Name, ...` → `CompanionChatHandler` (ServerChatEvent) runs the LLM off-thread (daemon executor), shows "<name> is thinking…" actionbar, posts `<name> reply`. Per-player history (max 12 turns) in `ConversationManager`. **Confirmed working in-game in Russian.**
- **M5a** perception: `world/WorldSnapshot` builds a live text snapshot (companion+player pos/health, player hunger/held item, biome, day/night, weather, light, nearby hostiles by distance+compass, passive mob count) and `CompanionChatHandler` appends it to the system prompt — so chat answers are grounded in real game state.

## Key files
- `CompanionMod.java` — entry point, registers entity/item/attributes/creative tab, `currentClient()` (backend selection), LLM ping.
- `config/CompanionConfig.java` — backend, ollamaUrl/Model, anthropicModel/apiKey, companionName, enableVoice.
- `entity/CompanionEntity.java` — the companion (TamableAnimal). **registerGoals() will gain combat goals in M5b.**
- `item/CompanionCoreItem.java` — summon item.
- `command/CompanionCommands.java` — `/companion ...`.
- `client/` — `CompanionChoiceScreen`, `CompanionNamingScreen`, `CompanionClientNetwork`, `CompanionClient` (renderer + model layer).
- `net/` — `OpenNamingScreenPayload` (clientbound; opens the CHOICE screen), `SetCompanionNamePayload`, `CompanionChoicePayload`, `CompanionNetwork` (registers payloads + server handlers; spawns companion on name confirm).
- `data/CompanionSavedData.java` — per-world `companionName` + `decided` flag.
- `event/CompanionServerEvents.java` — on login, if `!decided` send the open-screen payload.
- `llm/` — `LlmClient` (interface: `name()`, `ping()`, `chat(system, List<ChatTurn>)`), `OllamaClient` (`/api/chat`), `AnthropicClient` (`/v1/messages`), `ChatTurn`.
- `chat/` — `ConversationManager` (history + executor + `systemPrompt(name)`), `CompanionChatHandler` (chat interception + snapshot injection).
- `world/WorldSnapshot.java` — perception.

## What was tried that DIDN'T work (and the fix)
- `ModConfigSpec.defineInList(..., List.of(...))` → **NPE crash** on config load (`ValueSpec.test` → `List12.indexOf` → requireNonNull). FIX: use `Arrays.asList(...)` (allows `contains(null)`).
- Shaped recipe with **bare-string ingredients** (`"E": "minecraft:emerald"`) → `JsonParseException: Not a json array`. FIX (1.21.1): ingredient must be an object `{"item":"minecraft:emerald"}`.
- Right-click sit gave **no feedback** (returned SUCCESS only server-side). FIX: `InteractionResult.sidedSuccess(...)` + actionbar message + pling sound.
- `qwen2.5:7b` ignored "reply in the player's language" → answered English. FIX: explicit **bilingual** line in `ConversationManager.systemPrompt` ("Если игрок пишет по-русски — отвечай по-русски").
- `qwen2.5:7b` once hit a **transient `CUDA error: shared object initialization failed` (HTTP 500)** — VRAM contention (game + model on an 8 GB RTX 5060). Recovered after restarting Ollama. `qwen2.5:3b` (~2 GB) is pulled as a lighter fallback; switch via `ollamaModel` in the config.

## Next step — M5b (actions / "hands")
Give the companion the ability to act. **Decision: use JSON-intent, NOT native tool-calling** (more robust on a local 7B, backend-agnostic):
1. Change the companion's system prompt (action mode) to request a strict JSON reply:
   `{"say": "<short message in the player's language>", "action": {"type": "<none|follow|stay|come|attack|defend|mine>", "target": "<optional>"}}`.
2. Parse it leniently with Gson (extract first `{...}`, tolerate missing fields). Say the message; execute the action.
3. New `world/ActionExecutor` maps action → entity behavior.
4. Add combat goals to `CompanionEntity.registerGoals()`: `MeleeAttackGoal(this, 1.2, true)` (goalSelector), and targetSelector `OwnerHurtByTargetGoal`, `OwnerHurtTargetGoal`, `HurtByTargetGoal` (see vanilla `Wolf` for the exact pattern — already studied).
5. First action set: **follow / stay / come / attack(nearest or named hostile) / defend**. Then mining (`level.destroyBlock(pos, true, companion)` when adjacent to nearest matching block) and crafting later.
6. Verification APIs already confirmed against decompiled sources: `setTarget(LivingEntity)`, `setOrderedToSit(boolean)`, `getNavigation().moveTo(...)`, `Enemy` marker.

This step splits cleanly for multi-agent orchestration: (a) intent parser + prompt, (b) `ActionExecutor`, (c) entity combat goals.

## Overall roadmap
M1 skeleton ✅ · M2 entity/summon/commands ✅ · M3 choice+name+spawn ✅ · M4 chat ✅ · M5a perception ✅ · **M5b actions ← next** · M6 voice (Whisper STT + optional TTS, small local helper) · M7 polish (better model/texture/sit pose, persistent goals & long-term memory, clean up deprecated `@EventBusSubscriber(bus=...)`, RU localization pass).

## How to build & verify (dev)
1. JDK 21 available (set `JAVA_HOME` or `org.gradle.java.home` in `gradle.properties`).
2. Ollama running on `127.0.0.1:11434` with `qwen2.5:7b` pulled (`ollama pull qwen2.5:7b`).
3. `./gradlew runClient` → enter a world → choose "with companion" → name it → chat `@Name ...`.
- Cold first reply ~60s (model loads into VRAM), then ~3s. Network is off-thread, the game does not stall.

## Notes / gotchas for the next session
- The companion is found per-player via `getEntitiesOfClass(CompanionEntity.class, player.box.inflate(256), c -> player.uuid == c.getOwnerUUID())`.
- All LLM/network calls MUST stay off the server thread; apply results via `server.execute(...)`. `WorldSnapshot.build` must run ON the server thread.
- `@EventBusSubscriber(bus = EventBusSubscriber.Bus.MOD)` is deprecated but still works — clean up later.
- Decompiled MC/NeoForge sources for API lookups: `~/.gradle/caches/neoformruntime/intermediate_results/sourcesAndCompiledWithNeoForge_*_output.jar` and the `neoforge-21.1.231-sources.jar`. Verifying signatures there before coding has prevented almost all compile errors.
