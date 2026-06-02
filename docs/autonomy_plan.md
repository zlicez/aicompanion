# AI Companion — Autonomy Plan (full smart companion)

Design + research synthesis for turning the companion from one-shot actions into a **smart, autonomous, multi-step agent**: crafting, inventory, item transfer, tool-correct block break/place, best-weapon combat, navigation, pathfinding, waypoint memory. All APIs below were verified against the **decompiled NeoForge 1.21.1 sources** the mod compiles against, plus NeoForge docs / modding references (URLs inline).

> Supersedes the M5b-only "Next step" in `Handoff.md`. **M6 (voice) is deferred until this is done.**

---

## 1. Core architectural decision (the spine)

A local 7B is unreliable at long/deep structured output. So **the LLM does not plan multi-step jobs**. We split into two layers (the Baritone goals-vs-behaviors / MineColonies job-state-machine / ReAct pattern):

1. **LLM emits a small, flat command list** — one verb + a few typed params, from a **closed verb set**, wrapped as `{"say": "...", "commands": [ {...}, ... ]}` (max 3, usually 1). `say` is the only free text.
2. **Server-side execution** turns each command into either:
   - a **continuous Goal** (follow/stay/come/attack/defend/guard) — toggled by setting a field the goal reads; or
   - a **Task** pushed onto a per-entity **TaskExecutor** queue (mine/craft/goto/place/break/give/take/equip). A Task is a tiny state machine that **ticks on the server thread**, uses vanilla `PathNavigation`/goals for movement, and returns a **structured `TaskResult`**.
3. **Feedback loop (ReAct):** each `TaskResult` becomes (a) a friendly chat line to the player, and (b) an **Observation** appended to the next LLM prompt, so the model re-plans the next single step. Autonomy/depth comes from the **executor + loop**, not the model's planning.

**Why:** one command (`mine oak_log x5`) is already multi-step server-side (scan → path → equip axe → break → pickup → repeat). The model issues one tiny thing; the mod does the planning. Latency (~seconds/call) never blocks gameplay because jobs run over server ticks without per-tick LLM calls.

### Threading (unchanged, confirmed correct)
LLM calls off-thread; **all world reads/writes on the server thread** via `server.execute(...)`. The only thing crossing the boundary: (chat + observation in) → (small command list out). `customServerAiStep` / goal ticks drive Tasks on the server thread.

### Reply schema
```json
{ "say": "On it — grabbing some wood.",
  "commands": [ { "verb": "mine", "block": "oak_log", "count": 5 } ] }
```
Reliability rules: flat objects only (no nesting), ≤3 commands (parser hard-clamps, drops extras), closed `verb` enum, **all item/block ids validated server-side** (model never trusts its own ids), `say` always present. Unparseable → degrade to `say` only with `verb:none` (never crash). If the Ollama/llama.cpp build supports it, use **JSON-schema/grammar-constrained decoding** (`format` param) to lock the shape — verify availability at runtime.

### Verb set (closed, typed, tiered)
| Tier | Verb | Params | Backed by |
|---|---|---|---|
| Move | `follow` | – | goal |
| | `stay`/`come` | – | goal |
| | `goto` | `waypoint` \| `pos:[x,y,z]` | TravelToGoal/Task |
| Combat | `attack` | `target: id\|"nearest"\|name` | goal + commandedTarget |
| | `defend` | `target:"player"\|"self"` | goal |
| Gather | `mine` | `block, count` | Task |
| | `collect` | `item, count` | Task (pickup) |
| Build | `place` | `block, pos:[x,y,z], face?` | Task |
| | `break` | `pos:[x,y,z]` | Task |
| Items | `craft` | `item, count, recursive?` | Task |
| | `give`/`take` | `item, count` | Task |
| | `equip` | `"best_weapon"\|"best_tool_for", block?` | Task |
| Memory | `remember` | `name` (+ optional pos) | NBT write |
| Meta | `stop`/`none` | – | clears queue |

---

## 2. Verified capability designs (1.21.1 APIs)

### 2.1 Crafting (server-side, no GUI)
- Find recipes producing a target: iterate `level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)`, keep those whose `value().getResultItem(level.registryAccess()).is(target)`.
- Build `CraftingInput.of(width, height, List<ItemStack>)` (row-major, EMPTY-padded; `of` auto-trims). Validate with `recipe.matches(input, level)`, produce via `recipe.assemble(input, level.registryAccess())` (note: **`HolderLookup.Provider`**, satisfied by `registryAccess()`).
- Consume **1 per occupied ingredient slot** (vanilla `ResultSlot` behavior); honor `getRemainingItems(input)` (buckets). `Ingredient.test(stack)` handles **tags** (`#planks`) — never match by exact id.
- **Critical fix vs naive code:** a recipe needing N>1 of one item lists it as N separate `Ingredient`s; the slot picker must allow one stack to back multiple ingredients via a per-slot `consumed` counter (else "8 cobblestone from one stack" falsely fails).
- Skip recipes with empty `getIngredients()` (special/dynamic). `recursive:true` → auto-craft missing sub-ingredients if satisfiable (7B can't decompose reliably).
- Smelting deferred (`RecipeType.SMELTING` + `SingleRecipeInput`; needs furnace/fuel model).
- Docs: https://docs.neoforged.net/docs/1.21.1/resources/server/recipes/

### 2.2 Inventory / equip / transfer
- Backing: `SimpleContainer(9)` field. Persist in `addAdditionalSaveData`/`readAdditionalSaveData` via `inventory.createTag(registryAccess())` / `fromTag(list, registryAccess())` (1.21 needs `HolderLookup.Provider`; `ItemStack.save` throws on empty — guarded by createTag). Use `ContainerHelper.saveAllItems/loadAllItems` if stable slot indices are needed.
- Equip: `setItemSlot(EquipmentSlot.MAINHAND, stack)` + **`setDropChance(MAINHAND, 0.0F)`** (don't lose tools on death). Held weapon **auto-raises melee damage** — `Mob.doHurtTarget` reads `getAttributeValue(ATTACK_DAMAGE)` which includes the held item's `ItemAttributeModifiers` (applied on equip via `detectEquipmentUpdates`). Requires base `ATTACK_DAMAGE` attribute (already present).
- Rank weapons: `stack.getAttributeModifiers().compute(1.0, EquipmentSlot.MAINHAND)` (NeoForge accessor handles defaults + event). Rank tools vs block: `stack.isCorrectToolForDrops(state)` then `stack.getDestroySpeed(state)`.
- **Transfer v1 = intent-based** (move stacks between `player.getInventory()` and the `SimpleContainer` by item id+count), **not a GUI** — a real `MenuType`+`Screen`+sync is large surface area and desync-prone; add later as polish.
- Auto-pickup: keep `setCanPickUpLoot(false)`; route pickups through a controlled `collect` Task that deposits into the container (avoid auto-equip/grief).

### 2.3 Block break (tool-correct) & place
- **`Level.destroyBlock(pos,true,entity)` drops with `ItemStack.EMPTY`** → wrong/empty drops for ore/stone. **Do not use it for mining.** Instead: `Block.dropResources(state, serverLevel, pos, blockEntity, companion, toolStack)` (fires NeoForge `BlockDropsEvent`; TOOL loot param makes `match_tool` gate work — wrong tool → no drops, which is correct) then `level.removeBlock(pos, false)`. Capture the `BlockEntity` **before** removal (chests).
- Tool durability: `tool.hurtAndBreak(1, companion, EquipmentSlot.MAINHAND)`. Guard: refuse to break with the last point of durability / refuse bedrock (`getDestroySpeed < 0`).
- Place: `new BlockPlaceContext(level, null, hand, stack, BlockHitResult)` then `((BlockItem)item).place(ctx)` — **null player is allowed**; handles collision/replaceable/consume-1/sound/updates. Directional blocks default to NORTH without a player (acceptable v1; use a cached `FakePlayer` later if orientation matters — beware UUID memory-leak issue, cache one per level).
- Breaking is **instant** v1 (skip dig-time animation). Resolver tool `find_nearest_block{name,radius}` returns coords; break/place act on explicit coords (deterministic).
- Docs: https://docs.neoforged.net/docs/1.21.1/resources/server/loottables/lootconditions/ ; migration: https://docs.neoforged.net/primer/docs/1.21/

### 2.4 Navigation / pathfinding / waypoints
- **Hard limit:** path search is capped by `FOLLOW_RANGE` three ways (node count `=FOLLOW_RANGE*16`, straight-line expand cap, walked-distance cap). With FOLLOW_RANGE=32 a single `moveTo` only reaches **< ~32 blocks**. **Do not raise FOLLOW_RANGE for travel** — it also widens combat aggro (`NearestAttackableTargetGoal` uses it).
- **Long travel** = `TravelToGoal` (Flag.MOVE) that repeatedly `moveTo`s a **stepping point clamped to `FOLLOW_RANGE-margin`** toward the goal. Re-path every ~10 ticks (vanilla cadence), not every tick.
- **Stuck:** `getNavigation().isStuck()` (5s/100-tick no-progress) + a distance-delta watchdog → recover: re-path → jump → **teleport-hop** gated by vanilla `canTeleportTo` (`WalkNodeEvaluator.getPathTypeStatic==WALKABLE` + `noCollision`), like FollowOwnerGoal's 12-block teleport. Persist the active travel goal in NBT so it survives unload/relog.
- **Orientation:** smooth `getLookControl().setLookAt(x,y,z)`; instant face `entity.lookAt(Anchor.EYES, vec)`.
- **Waypoints:** `Map<String, GlobalPos>` on the entity, persisted via `GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, ...)` in `addAdditionalSaveData` (cross-dimension safe). Cap count (~16). `goto` rejects cross-dimension walks with a spoken explanation.
- **Chunks:** travel near the player needs no tickets; sending it far requires NeoForge `ForcedChunkManager.forceChunk(...)` along the route, released on arrival (later phase).

### 2.5 Memory (layered)
- **Short-term:** chat history (capped, already) **+ last N TaskResults** (ReAct scratchpad).
- **Long-term (entity-scoped):** waypoints, standing orders ("guard the base"), known resources — persisted via entity NBT (`addAdditionalSaveData`) or NeoForge **Data Attachments** (`copyOnDeath`). Loaded into the snapshot prompt as a compact facts list and as default goal config.
- **Global/shared:** `SavedData` only when data must outlive/cross the entity.

---

## 3. Risk register (stress-tested doubts → resolutions)

| # | Doubt | Resolution |
|---|---|---|
| R1 | 7B emits invalid/un-parseable JSON | lenient parse (first `{...}`) + repair/clamp (coerce single action→array, drop >3, default missing); unparseable → `say` only. Optional grammar-constrained decoding. |
| R2 | 7B hallucinates item/block ids | validate against `BuiltInRegistries`; fuzzy-match to nearest id; `equip best_tool_for` etc. resolve intent server-side so model needn't name tools. |
| R3 | Over-ambitious plans ("build a castle") | model only emits ≤3 small commands; depth lives in executor + loop; step/retry budgets cap it. |
| R4 | Infinite loops / no progress | hard caps: ≤5 LLM follow-ups/turn, max ticks/Task, retry budget ≤3, no-progress detection (count not rising → FAIL). |
| R5 | LLM call flooding | single in-flight call per companion, cooldown/debounce; only job-kickoff & re-plan cost a call (goals tick free). |
| R6 | Latency vs real-time | `say`+goal toggles apply instantly; long jobs run over ticks without per-step LLM calls. |
| R7 | **Griefing player's stuff** (highest) | break/place whitelist+blacklist (never break containers/player-placed valuables); radius/region limits; confirmation for high-impact (break chest, give rare item); all params validated server-side; **no arbitrary code execution**. |
| R8 | Stale state between off-thread reply & apply | re-validate every param at execution time on the server thread (target/path/block still valid?) → FAIL gracefully, never act on stale coords. |
| R9 | destroyBlock drops wrong items | use `Block.dropResources(...,tool)` + `removeBlock(pos,false)`, never `destroyBlock(true)`. |
| R10 | Path can't reach far goal | stepping-point clamped to FOLLOW_RANGE; never one `moveTo` to a far goal. |
| R11 | Crafting N>1 of one item from one stack fails | per-slot `consumed` counter in ingredient matching. |
| R12 | Tool/inventory lost on death | `setDropChance(0.0F)`; decide backing-inventory death policy explicitly. |
| R13 | manual attack target dropped by MeleeAttackGoal.stop() | already fixed: `commandedTarget` re-asserted by priority-0 target goal. |
| R14 | Mining navigation lost to FollowOwnerGoal | already fixed: `CompanionMineGoal` owns Flag.MOVE above follow. |

---

## 4. Phased rollout (dependencies in parentheses)

- **P0 — Protocol & plumbing (foundation; all depend on it).** New `{say, commands[]}` schema + lenient parse/repair/clamp + closed verb enum. `CompanionCommand` record + parser. `TaskExecutor` (queue + per-tick advance + `TaskResult`). Rewire existing follow/stay/come/attack/defend through the dispatcher; turn current mine into the first `MineTask`. `TaskResult` → chat line. (Re-plan auto-loop can come in P1.)
- **P1 — Navigation & memory (P0).** `TravelToGoal` (near+far stepping-point + stuck/teleport recovery), `goto`, waypoint store + `remember` (NBT/GlobalPos), standing orders as default goals. ReAct observation feedback into next prompt.
- **P2 — Gathering & equip (P1).** `mine(block,count)` full state-machine + `collect`; server-side `equip best_tool_for` + `equip best_weapon`; no-progress detection.
- **P3 — Inventory & crafting (P2).** `SimpleContainer` + persistence; `give`/`take`; `craft(item,count,recursive)` with missing-ingredient → sub-task gathering.
- **P4 — Building (P1+P3; highest grief risk, last).** `place`/`break` tool-correct, with safety whitelist, region limits, confirmation for valuables.
- **P5 — (optional) Skill/macro library.** Remember successful task sequences as named macros. Lowest priority for a 7B.

---

## 5. Agent-delegation plan

Foundation (P0) and the LLM protocol are **kept coherent in the main session** (architectural glue, sequential). The **capability helpers are pure, well-isolated, and parallelizable**, so each is delegated to one implementation agent once P0 exists, then integrated + verified in the main session:

| Work item | Owner | Notes |
|---|---|---|
| P0 protocol + `CompanionCommand` + parser + `TaskExecutor` + rewire | main session | foundation, sequential, must stay coherent |
| `CompanionCrafting` helper (§2.1) | Agent | pure helper, has verified API + sketch; unit-testable logic |
| Inventory + equip helpers (§2.2) | Agent | `SimpleContainer` persistence, equip-best, transfer |
| Block break/place helpers (§2.3) | Agent | `breakBlockWithBestTool`, `placeBlock` |
| `TravelToGoal` + waypoint store (§2.4) | Agent | goal + NBT persistence |
| Prompt/verb-set + few-shot examples for the new protocol | Agent | extend `actionSystemPrompt`; reuse `docs/companion_prompt_design.md` style |
| Integration, build, in-game verification, safety guards (R7) | main session | wires helpers into Tasks; verifies each phase in-game |

Each delegated agent gets: the verified API facts from this doc, the exact target file(s), "don't break the build / match existing style," and "return code + risks," with integration done in the main session so phases stay buildable and verifiable.

---

## 6. Sources
Decompiled NeoForge 1.21.1 sources (gradle `neoformruntime` cache). NeoForge docs: recipes, items, data-components, menus, loot-conditions, data-storage. Patterns: Baritone (goals/behaviors, PathExecutor timeouts), MineColonies (job state-machine + request system), Voyager (ReAct feedback loop, skill library), mindcraft (command protocol, untrusted-LLM warning). URLs inline in sections above.
