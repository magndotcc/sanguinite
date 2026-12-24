// The packs LoadCases.java tries: node cases.mjs > cases.json
// A case is {name, steps}: the server starts with the first step's files and `/reload`s with each further one's.
// A file's key is `pack/namespace/path`, its value JSON, or a string for text as it is.
const cases = [];
const add = (name, ...steps) => cases.push({ name, steps });
const filter = (path, namespace = "minecraft") => ({
  pack: { description: "p", min_format: 129, max_format: 129 }, filter: { block: [{ namespace, path }] },
});

// One good and two bad files of each kind, and one vanilla has that can be replaced and removed.
const kinds = {
  loot_table: {
    good: { type: "minecraft:chest", pools: [{ rolls: 2, entries: [{ type: "item", name: "stone", modifier: [{ type: "set_count", count: 3 }] }] }], random_sequence: "a:s" },
    bad: { pools: [{ rolls: 1, entries: [{ type: "item", name: "nothing" }] }] }, vanilla: "blocks/stone",
  },
  predicate: { good: { type: "random_chance", chance: 0.5 }, bad: { type: "random_chance" } },
  context_float_provider: { good: { type: "uniform", min: 0, max: { type: "from_int", input: 3 } }, bad: { type: "mul" } },
  context_int_provider: { good: { type: "uniform", min: 0, max: 3 }, bad: "x" },
  item_modifier: { good: { type: "set_count", count: 5, condition: "a:good" }, bad: [{ type: "discard" }], also: { "a/a/predicate/good.json": { type: "killed_by_player" } } },
  slot_source: { good: { type: "group", terms: [{ type: "slot_range", slots: "container.*" }] }, bad: { type: "slot_range", slots: "nowhere" } },
  advancement: {
    good: { criteria: { a: { trigger: "impossible" } }, display: { title: "t", description: "d", icon: { id: "stone" }, background: "a:b" } },
    bad: { criteria: { a: { trigger: "nothing" } } }, vanilla: "story/mine_stone",
  },
  recipe: {
    good: { type: "crafting_shaped", pattern: ["ab"], key: { a: "stone", b: "#minecraft:logs" }, result: { id: "stick", count: 4 } },
    bad: { type: "crafting_shaped", pattern: ["ab"], key: { a: "stone" }, result: "stick" }, vanilla: "stick",
  },
  villager_trade: { good: { wants: { id: "emerald" }, gives: { id: "stone" } }, bad: { wants: { id: "emerald" }, gives: { id: "stone" }, merchant_predicate: "a:x" }, vanilla: "farmer/1/wheat_emerald" },
  trade_set: { good: { trades: "#minecraft:farmer/level_1", amount: 2 }, bad: { trades: "#minecraft:farmer/level_1" }, vanilla: "farmer/level_1" },
  enchantment_provider: { good: { type: "single", enchantment: "mending", level: 1 }, bad: { type: "single", enchantment: "mendin", level: 1 } },
  trial_spawner: { good: { spawn_range: 5 }, bad: { spawn_range: 500 } },
  enchantment: {
    good: { description: "d", supported_items: "#minecraft:logs", weight: 1, max_level: 1, min_cost: { base: 1, per_level_above_first: 1 }, max_cost: { base: 1, per_level_above_first: 1 }, anvil_cost: 1, slots: ["any"] },
    bad: { description: "d" }, vanilla: "mending",
  },
  dialog: { good: { type: "notice", title: "t" }, bad: { type: "notice" } },
  banner_pattern: { good: { asset_id: "a:b", translation_key: "k" }, bad: { asset_id: "A" }, vanilla: "creeper" },
};
for (const [kind, k] of Object.entries(kinds)) {
  const file = (name, space = "a") => `a/${space}/${kind}/${name}.json`;
  add(`${kind}: one more`, { [file("good")]: k.good, ...k.also });
  add(`${kind}: broken`, { [file("bad")]: k.bad, [file("good")]: k.good, ...k.also });
  add(`${kind}: not JSON`, { [file("bad")]: "{\"a\":", [file("deep/twice")]: '{"a":1,"a":2}' });
  if (k.vanilla) {
    add(`${kind}: replaced, then as it was`, { [file(k.vanilla, "minecraft")]: k.good, ...k.also }, {});
    add(`${kind}: removed`, { "a/pack.mcmeta": filter(`${kind}/${k.vanilla}\\.json`) }, {});
  }
  add(`${kind}: added, broken, mended by /reload`, {}, { [file("good")]: k.good, ...k.also }, { [file("bad")]: k.bad }, { [file("good")]: k.good, ...k.also });
}

// Names nobody defines, and all kinds of errors in one report.
add("everything broken together", Object.fromEntries(Object.entries(kinds).map(([kind, k]) => [`a/a/${kind}/bad.json`, k.bad])));
add("reloaded kinds broken together, at /reload", {}, Object.fromEntries(Object.entries(kinds).map(([kind, k]) => [`a/a/${kind}/bad.json`, k.bad])));
add("names nobody defines", {
  "a/a/loot_table/x.json": { pools: [{ rolls: "a:n1", bonus_rolls: "a:n2", condition: "a:p", modifier: "a:m", entries: [{ type: "loot_table", value: ["a:t", "#a:tt"] }, { type: "slots", slot_source: "a:s" }] }] },
  "a/a/advancement/x.json": { criteria: { a: { trigger: "tick", conditions: { player: "a:p2" } } }, rewards: { loot: "a:t2", recipes: ["a:r"], function: "a:f" } },
  "a/a/predicate/x.json": { type: "all_of", terms: "#a:pt" },
});
add("names across packs", {
  "a/a/loot_table/x.json": { pools: [{ rolls: "b:n", condition: "b:p", modifier: "b:m", entries: [{ type: "loot_table", value: "#b:t" }] }] },
  "b/b/context_int_provider/n.json": 3, "b/b/predicate/p.json": { type: "any_of", terms: "#b:some" }, "b/b/predicate/q.json": { type: "killed_by_player" },
  "b/b/item_modifier/m.json": { type: "sequence", functions: { type: "furnace_smelt" } }, "b/b/tags/loot_table/t.json": { values: ["blocks/stone", "blocks/dirt"] },
  "b/b/tags/predicate/some.json": { values: ["b:q"] },
});

// What `validateLootData` says.
add("loot: warnings only", {
  "a/a/loot_table/w.json": { type: "chest", pools: [
    { rolls: 1, entries: [{ type: "alternatives", children: [{ type: "item", name: "stone" }, { type: "item", name: "dirt" }] }, { type: "group", children: [] }] },
    { rolls: 1, condition: { type: "match_tool", predicate: {} }, entries: [] }, { rolls: 1, condition: { type: "survives_explosion" }, entries: [{ type: "empty" }] },
  ] },
  "a/a/predicate/w.json": { type: "all_of", terms: [] },
  "a/a/context_float_provider/w.json": { type: "mul", inputs: [] },
});
add("loot: errors", {
  "a/a/loot_table/e.json": { type: "chest", pools: [{ rolls: { type: "enchantment_level", amount: 1 }, entries: [
    { type: "item", name: "stone", modifier: [{ type: "copy_name", source: "block_entity" }, { type: "copy_state", block: "stone", properties: [] }] },
    { type: "slots", slot_source: { type: "slot_range", source: "attacker", slots: "contents" } },
    { type: "item", name: "stone", modifier: { type: "apply_bonus", enchantment: "fortune", formula: "ore_drops" } },
  ] }].map((p) => ({ ...p, rolls: 1 })) },
  "a/a/loot_table/r1.json": { pools: [{ rolls: 1, entries: [{ type: "loot_table", value: "a:r2" }] }] },
  "a/a/loot_table/r2.json": { pools: [{ rolls: 1, entries: [{ type: "loot_table", value: "a:r1" }] }] },
  "a/a/item_modifier/loop.json": { type: "sequence", functions: ["a:loop"] },
  "a/a/slot_source/loop.json": { type: "group", terms: "#a:loop" }, "a/a/tags/slot_source/loop.json": { values: ["a:loop"] },
});
add("loot: errors at /reload", {}, {
  "a/a/loot_table/e.json": { type: "barter", pools: [{ rolls: 1, entries: [
    { type: "item", name: "stone", modifier: { type: "exploration_map", destination: "#minecraft:on_treasure_maps" } },
    { type: "item", name: "stone", modifier: { type: "set_name", entity: "attacker", name: "x" } },
    { type: "item", name: "stone", modifier: { type: "enchanted_count_increase", enchantment: "looting", count: 1 } },
    { type: "item", name: "stone", modifier: { type: "enchant_randomly", include_additional_cost_component: true } },
    { type: "item", name: "stone", modifier: { type: "copy_custom_data", source: "block_entity", ops: [] } },
    { type: "item", name: "stone", modifier: { type: "set_contents", component: "container", entries: [{ type: "item", name: "stone", modifier: { type: "fill_player_head", entity: "target_entity" } }] } },
    { type: "item", name: "stone", modifier: { type: "copy_components", source: "tool" }, condition: { type: "random_chance", chance: 0.5 } },
    { type: "item", name: "stone", modifier: { type: "copy_components", source: "tool" }, condition: { type: "match_tool", predicate: {} } },
  ] }] },
});

// Advancements.
add("advancements: warnings", {
  "a/a/advancement/tool.json": { criteria: { c: { trigger: "tick", conditions: { player: [{ type: "match_tool", predicate: {} }][0] } } } },
  "a/a/advancement/orphan.json": { parent: "a:nobody", criteria: { c: { trigger: "impossible" } } },
  "a/a/advancement/child.json": { parent: "a:orphan", criteria: { c: { trigger: "impossible" } } },
});

// Recipes.
add("recipes: empty ingredients", {
  "a/a/tags/item/none.json": { values: [] },
  "a/a/recipe/one.json": { type: "crafting_shapeless", ingredients: ["#a:none"], result: "stone" },
  "a/a/recipe/two.json": { type: "smelting", ingredient: "#a:none", result: "stone", cookingtime: 10 },
  "a/a/recipe/three.json": { type: "stonecutting", ingredient: "#a:none", result: "stone" },
  "a/a/recipe/four.json": { type: "crafting_special_firework_rocket", shell: "#a:none", fuel: "stone", star: "stone", result: "stone" },
});
add("recipes: a tag that isn't there", { "a/a/recipe/one.json": { type: "smelting", ingredient: "#a:none", result: "stone", cookingtime: 10 } });

// Tags at the start and at /reload.
add("tags: changed by /reload", { "a/minecraft/tags/item/logs.json": { values: ["stone"] } }, {
  "a/minecraft/tags/item/logs.json": { replace: true, values: ["dirt"] }, "a/a/tags/enchantment/e.json": { values: ["mending", "a:none"] },
  "a/a/tags/block/b.json": { values: ["#a:c"] }, "a/a/tags/block/c.json": { values: ["stone", { id: "a:none", required: false }] },
}, {});
add("world registries stay at /reload", {}, { "a/a/enchantment/good.json": kinds.enchantment.good, "a/a/villager_trade/bad.json": "{", "a/a/tags/enchantment/e.json": { values: ["a:good"] } });

// Functions.
add("functions", {
  "a/a/function/good.mcfunction": "# a comment\nsay hello\n\nexecute as @a run say hi\r\nsay b",
  "a/a/function/deep/macro.mcfunction": "$say $(x)",
  "a/a/function/bad.mcfunction": "say ok\nnothing here",
  "a/a/function/slash.mcfunction": "/say x", "a/a/function/comment.mcfunction": "// x", "a/a/function/open.mcfunction": "say x \\",
  "a/a/function/item.mcfunction": "give @a a:none", "a/a/function/macro_bad.mcfunction": "$say x",
  "a/a/tags/function/some.json": { values: ["a:good", "a:deep/macro"] }, "a/minecraft/tags/function/tick.json": { values: ["a:good"] },
  "a/minecraft/tags/function/load.json": { values: ["a:good", "a:bad"] }, "a/a/tags/function/kept.json": { values: ["a:good", { id: "a:bad", required: false }, "#a:some"] },
});
add("functions: at /reload", { "a/a/function/x.mcfunction": "say 1" }, { "a/a/function/y.mcfunction": "say 2", "a/minecraft/tags/function/load.json": { values: ["a:y"] } }, {});
add("functions: what a pack defines", {
  "a/a/function/x.mcfunction": "loot give @a loot a:t\nadvancement grant @a only a:a\nrecipe give @a a:r\nexecute if predicate a:p run say x\nitem modify entity @a weapon a:m",
  "a/a/loot_table/t.json": {}, "a/a/advancement/a.json": { criteria: { c: { trigger: "impossible" } } }, "a/a/recipe/r.json": kinds.recipe.good,
  "a/a/predicate/p.json": kinds.predicate.good, "a/a/item_modifier/m.json": { type: "discard" },
});
add("functions: loot in the command", {
  "a/a/function/errors.mcfunction": "loot give @a loot {pools:[{rolls:1,entries:[{type:\"loot_table\",value:{pools:[{rolls:1,entries:[{type:\"item\",name:\"stone\",modifier:{type:\"copy_name\",source:\"block_entity\"}}]}]}}]}]}\nexecute if predicate {type:\"enchantment_active_check\",active:true} run say x",
  "a/a/function/fine.mcfunction": "execute if predicate {type:\"random_chance\",chance:0.5} run say x\nitem modify entity @a weapon {type:\"set_count\",count:2}",
  "a/a/function/warns.mcfunction": "execute if predicate {type:\"all_of\",terms:[{type:\"match_tool\",predicate:{}}]} run say x",
});

// Packs over each other.
add("two packs with the same file", { "a/a/recipe/r.json": kinds.recipe.good, "b/a/recipe/r.json": kinds.recipe.bad });
add("the upper pack mends the lower", { "a/a/recipe/r.json": kinds.recipe.bad, "b/a/recipe/r.json": kinds.recipe.good });
add("all recipes removed", { "a/pack.mcmeta": filter("recipe/.*") });
add("all loot tables removed", { "a/pack.mcmeta": filter("loot_table/.*") });
add("vanilla alone", {}, {});

// Loot in commands that can't be read, and what else commands look up in the packs' data.
const lines = (name, all) => add(name, Object.fromEntries(all.map((l, i) => [`a/a/function/f${String(i).padStart(2, "0")}.mcfunction`, l])));
lines("functions: broken loot in the command", [
  "loot give @a loot {pools:[{rolls:1,entries:[{type:item,name:nothing}]}]}", "loot give @a loot {pools:3}", "loot give @a loot a:none", "loot give @a loot {pools:[{rolls:1,entries:[{type:loot_table,value:\"a:none\"}]}]}",
  "execute if predicate {type:nothing} run say x", "execute if predicate {} run say x", "execute if predicate a:none run say x", "execute if predicate [] run say x",
  "execute if predicate {type:all_of,terms:\"#a:none\"} run say x", "execute if predicate {type:all_of,terms:[\"a:none\"]} run say x", "execute if predicate {type:random_chance,chance:x} run say x",
  "execute if predicate {type:inverted,term:{type:match_tool,predicate:{items:\"a:none\"}}} run say x", "execute if predicate {type:time_check,value:{min:a,max:2}} run say x",
  "item modify entity @a weapon [{type:set_count,count:2},{type:set_name,name:{text:x}}]", "item modify entity @a weapon []", "item modify entity @a weapon {type:set_count}", "item modify entity @a weapon {type:set_count,count:{type:nothing}}",
  "item modify entity @a weapon {type:set_components,components:{\"a:b\":1}}", "item modify entity @a weapon {type:set_components,components:{max_stack_size:200}}", "item modify entity @a weapon {type:set_enchantments,enchantments:{\"a:none\":1}}",
  "item modify entity @a weapon {type:sequence,functions:[\"a:none\"]}", "item modify entity @a weapon 3", "item modify entity @a weapon {type:set_lore,lore:[],mode:x}", "execute if predicate {type:random_chance,chance:{type:nothing}} run say x",
  "execute if predicate {type:reference,name:x} run say x", "execute if predicate {type:location_check,offsetX:a} run say x", "execute if predicate {type:weather_check,raining:3} run say x", "execute if predicate {type:weather_check,raining:x} run say x",
]);
add("functions: names of the packs", {
  "a/a/enchantment/good.json": kinds.enchantment.good, "a/a/tags/enchantment/e.json": { values: ["a:good"] }, "a/a/tags/item/i.json": { values: ["stone"] }, "a/a/tags/block/b.json": { values: ["stone"] },
  "a/a/damage_type/d.json": { message_id: "x", scaling: "never", exhaustion: 0 }, "a/a/dialog/d.json": kinds.dialog.good,
  ...Object.fromEntries([
    "enchant @a a:good", "enchant @a a:none", "damage @a 1 a:d", "damage @a 1 a:none", "clear @a #a:i", "clear @a #a:none", "execute if block ~ ~ ~ #a:b run say x", "execute if block ~ ~ ~ #a:none run say x",
    "setblock ~ ~ ~ stone[axis=x]", "setblock ~ ~ ~ oak_log[axis=x]", "setblock ~ ~ ~ oak_log[axis=w]", "setblock ~ ~ ~ oak_log[a=w]", "give @a stick[enchantments={\"a:good\":2}]", "give @a stick[enchantments={\"a:none\":2}]",
    "give @a stick[max_stack_size=200]", "give @a stick[a:b=1]", "give @a stick[!damage,custom_name='x']", "dialog show @a a:d", "dialog show @a a:none", "dialog show @a {type:notice,title:x}", "dialog show @a {type:notice}",
    "effect give @a speed", "effect give @a a:none", "advancement grant @a only a:none", "recipe give @a a:none", "locate biome a:none", "locate structure village_plains", "locate structure #village", "locate structure a:none",
    "place feature a:none", "summon a:none", "tellraw @a {translate:a,with:[{text:1}]}", "tellraw @a {nothing:1}", "function a:none", "function #a:none", "attribute @p a:none get", "particle dust{color:[1,0,0],scale:1} ~ ~ ~", "particle dust{} ~ ~ ~",
    "execute in a:none run say x", "execute in the_nether run say x", "playsound a:x master @a", "fill ~ ~ ~ ~ ~ ~ a:none", "say @e[type=a:none]", "say @e[type=#a:none]", "say @e[predicate=a:none]", "say @e[nbt={a:1},limit=0]",
  ].map((l, i) => [`a/a/function/g${String(i).padStart(2, "0")}.mcfunction`, l])),
});
add("functions: long lines", { "a/a/function/long.mcfunction": `say ${"x".repeat(2000001)}`, "a/a/function/wide.mcfunction": `say ${"é".repeat(300)} \\\n${"b".repeat(300)}` });
add("functions: broken, then mended", { "a/a/function/x.mcfunction": "nothing" }, { "a/a/function/x.mcfunction": "say 1", "a/a/function/y.mcfunction": "nothing" }, { "a/a/function/x.mcfunction": "say 1", "b/a/function/x.mcfunction": "nothing" });

// Broken metadata and tags.
const meta = (v) => ({ "a/pack.mcmeta": v, "a/a/recipe/r.json": kinds.recipe.good });
add("pack.mcmeta: not JSON", meta("{\"pack\":"));
add("pack.mcmeta: no pack", meta({ a: 1 }));
add("pack.mcmeta: no object", meta("[]"));
add("pack.mcmeta: no formats", meta({ pack: { description: "p" } }));
add("pack.mcmeta: an old format", meta({ pack: { description: "p", pack_format: 48 } }));
add("pack.mcmeta: a broken filter", meta({ pack: { description: "p", min_format: 129, max_format: 129 }, filter: { block: [{ namespace: "(" }] } }));
add("pack.mcmeta: an overlay", { "a/pack.mcmeta": { pack: { description: "p", min_format: 129, max_format: 129 }, overlays: { entries: [{ directory: "o", min_format: 129, max_format: 129 }] } }, "a/a/recipe/r.json": kinds.recipe.good });
const tags = { "a/a/tags/item/x.json": "{\"values\":", "a/a/tags/item/y.json": { values: 3 }, "a/a/tags/item/z.json": { values: ["stone", "#a:x"] }, "a/a/tags/function/x.json": "{", "a/a/tags/recipe/x.json": { value: [] },
  "a/a/tags/block/round.json": { values: ["#a:round"] }, "a/minecraft/tags/item/logs.json": { values: ["a:none"] } };
add("tags: broken", tags);
add("tags: broken at /reload", {}, tags);
add("tags: names nobody defines", { "a/a/tags/enchantment/e.json": { values: ["a:none"] }, "a/a/tags/recipe/r.json": { values: ["a:none", "#a:nothing"] }, "a/a/tags/loot_table/l.json": { values: ["blocks/stone"] } });
// World generation: read at the start only.
const flat = { type: "flat", settings: { layers: [{ height: 1, block: "bedrock" }], biome: "plains" } };
const jigsaw = { type: "jigsaw", biomes: "#minecraft:is_ocean", spawn_overrides: {}, step: "surface_structures", start_pool: "a:good", size: 3, start_height: { absolute: 0 }, use_expansion_hack: false, max_distance_from_center: 80 };
const world = {
  carver: [{ type: "cave", probability: 0.1, y: { absolute: 3 }, count: 2, thickness: 1.5, room_vertical_radius_multiplier: 1, horizontal_radius_multiplier: 1, vertical_radius_multiplier: 1, floor_level: -0.5 }, { type: "cave", probability: 2 }],
  feature: [{ type: "simple_block", to_place: { id: "stone" } }, { type: "tree" }],
  placed_feature: [{ feature: "a:good", placement: [{ type: "count", count: 3 }, { type: "biome" }] }, { feature: "a:nobody", placement: [{ type: "count", count: -3 }] }],
  structure: [jigsaw, { ...jigsaw, max_distance_from_center: 120, terrain_adaptation: "bury" }],
  structure_set: [{ structures: [{ structure: "a:good", weight: 1 }], placement: { type: "random_spread", salt: 3, spacing: 9, separation: 3 } }, { structures: [], placement: { type: "random_spread", salt: 3, spacing: 3, separation: 3 } }],
  processor_list: [[{ processor_type: "block_rot", integrity: 0.5 }], { processors: [{ processor_type: "block_rot" }] }],
  template_pool: [{ fallback: "empty", elements: [{ element: { element_type: "single_pool_element", location: "a:b", processors: "a:good", projection: "rigid" }, weight: 1 }] }, { fallback: "empty", elements: [{ element: { element_type: "list_pool_element", elements: [], projection: "rigid" }, weight: 1 }] }],
  noise: [{ base_octave: -3, octave_count: 2, amplitude_modifiers: [1, 0.5] }, { base_octave: -3, octave_count: 3, amplitude_modifiers: [1] }],
  density_function: [{ type: "add", left: 1, right: { type: "noise", noise: "a:good", xz_scale: 1, y_scale: 0.5 } }, { type: "clamp", input: 1, min: 3, max: 2 }],
  material_rule: [{ type: "condition", if_true: "a:good", then_run: { type: "block", result_state: "stone" } }, { type: "sequence" }],
  material_condition: [{ type: "biome", biome_is: ["plains"] }, { type: "biome", biome_is: "#a:nobody" }],
  world_preset: [{ dimensions: { overworld: { type: "overworld", generator: flat } } }, { dimensions: { the_nether: { type: "the_nether", generator: flat } } }],
  flat_level_generator_preset: [{ display: "stone", settings: { ...flat.settings, features: true } }, { display: "air", settings: flat.settings }],
  multi_noise_biome_source_parameter_list: [{ preset: "nether" }, { preset: "a:b" }],
};
const goods = (space, name) => Object.fromEntries(Object.entries(world).map(([k, v]) => [`a/${space}/worldgen/${k}/${name}.json`, v[0]]));
add("world generation: one more of each", { ...goods("a", "good"), "a/a/tags/worldgen/structure/t.json": { values: ["a:good", "igloo"] }, "a/a/tags/worldgen/biome/b.json": { values: ["#minecraft:is_ocean", "plains"] } }, {});
add("world generation: all broken together", Object.fromEntries(Object.entries(world).map(([k, v]) => [`a/a/worldgen/${k}/bad.json`, v[1]])));
for (const [k, v] of Object.entries(world)) add(`${k}: broken`, { ...goods("a", "good"), [`a/a/worldgen/${k}/bad.json`]: v[1] });
add("world generation: broken only at /reload", {}, { "a/a/worldgen/noise/bad.json": world.noise[1], "a/a/worldgen/carver/bad.json": "{" });
add("world generation: vanilla's replaced", {
  "a/minecraft/worldgen/noise/surface.json": world.noise[0], "a/minecraft/worldgen/placed_feature/ore_dirt.json": { feature: "ore_dirt", placement: [] },
  "a/minecraft/worldgen/density_function/overworld/erosion.json": 0.25, "a/minecraft/worldgen/structure_set/igloos.json": { structures: [{ structure: "igloo", weight: 1 }], placement: { type: "random_spread", salt: 3, spacing: 9, separation: 3 } },
  "a/minecraft/tags/worldgen/biome/is_ocean.json": { replace: true, values: ["plains"] },
});
add("world generation: vanilla's removed", { "a/pack.mcmeta": filter("worldgen/structure_set/igloos\\.json") });
add("world generation: removed, but named", { "a/pack.mcmeta": filter("worldgen/noise/surface\\.json") });
add("a biome: features and carvers that don't read", { "a/a/worldgen/biome/b.json": {
  has_precipitation: true, temperature: 1, downfall: 0, effects: { water_color: "#ffffff" }, carvers: ["a:nobody"], features: [["ore_dirt"], 3] } });
const generator = { type: "noise", settings: "overworld", biome_source: { type: "multi_noise", preset: "overworld" } };
add("dimension: one more", { "a/a/dimension/good.json": { type: "overworld", generator }, "a/a/dimension/flat.json": { type: "the_end", generator: flat }, ...goods("a", "good"), "a/a/dimension/ours.json": { type: "a:t", generator: { ...generator, settings: "overworld", biome_source: { type: "fixed", biome: "plains" } } },
  "a/a/dimension_type/t.json": { has_skylight: true, has_ceiling: false, has_ender_dragon_fight: false, coordinate_scale: 1, min_y: 0, height: 256, logical_height: 256, infiniburn: "#minecraft:infiniburn_overworld", ambient_light: 0, monster_spawn_light_level: 0, monster_spawn_block_light_limit: 0 } }, {});
add("dimension: broken", { "a/a/dimension/bad.json": { type: "a:none", generator }, "a/a/dimension/worse.json": { type: "overworld" }, "a/a/dimension/text.json": "{\"a\"", "a/a/dimension/good.json": { type: "overworld", generator } });
add("dimension: broken only at /reload", {}, { "a/a/dimension/bad.json": { type: "a:none" } });
// Dialogs that texts name: those of the packs, and some nobody has.
const opens = (dialog, text = "t") => ({ text, click_event: { action: "show_dialog", dialog } });
const shows = (components) => ({ text: "t", hover_event: { action: "show_item", id: "stone", components } });
const told = (title) => ({ criteria: { a: { trigger: "impossible" } }, display: { title, description: "d", icon: { id: "stone" }, background: "a:b" } });
const song = (description) => ({ sound_event: "entity.pig.ambient", description, length_in_seconds: 1, comparator_output: 1 });
const list = { type: "dialog_list", title: "l", dialogs: "#a:t" };
const ours = { "a/a/dialog/d.json": kinds.dialog.good, "a/a/tags/dialog/t.json": { values: ["a:d"] } };
add("dialogs in texts: the pack's own", { ...ours, "a/a/dialog/title.json": { type: "notice", title: opens("a:d") }, "a/a/jukebox_song/s.json": song(opens(list)),
  "a/a/advancement/a.json": told(opens("a:d")), "a/a/advancement/b.json": told(shows({ custom_name: opens(list) })) }, {});
add("dialogs in texts: lost", { ...ours, "a/a/dialog/title.json": { type: "notice", title: opens("a:none") }, "a/a/jukebox_song/s.json": song(opens({ ...list, dialogs: "#a:none" })) });
add("dialogs in texts: lost in a hovered item", { "a/a/jukebox_song/s.json": song(shows({ lore: [opens("a:deep")], custom_name: opens("a:none") })) });
add("dialogs in texts: named where nothing reads them", { "a/a/jukebox_song/s.json": song({ text: "t", click_event: { action: "change_page", page: 1, dialog: "a:none" } }),
  "a/a/dialog/d.json": { type: "server_links", title: opens({ type: "server_links", title: "t", dialogs: ["a:none"] }) } });
add("dialogs in texts: lost in what is read later", { ...ours, "a/a/advancement/a.json": told(opens("a:none")), "a/a/advancement/b.json": told(shows({ custom_name: opens("#a:t") })),
  "a/a/item_modifier/m.json": { type: "set_name", name: opens("a:none"), target: "item_name" }, "a/a/recipe/r.json": { type: "crafting_shapeless", ingredients: ["dirt"], result: { id: "stone", components: { custom_name: opens("a:none") } } } });
add("dialogs in texts: lost after /reload", { ...ours }, { "a/a/advancement/a.json": told(opens("a:d")), "a/a/item_modifier/m.json": { type: "set_name", name: opens("a:none") } });
const arrays = [
  "loot give @a loot {type:chest,pools:[I;1,2]}", "loot give @a loot {type:chest,pools:[{rolls:1,entries:[B;]}]}", "loot give @a loot {pools:[{rolls:[L;1L],entries:[{type:item,name:stone}]}]}",
  "execute if predicate [I;1] run say a", "dialog show @a {type:notice,title:[I;1]}", "dialog show @a {type:notice,title:t,body:[B;1b]}", "dialog show @a {type:notice,title:{text:a,click_event:{action:show_dialog,dialog:\"a:none\"}}}" ];
add("typed arrays in functions", Object.fromEntries(arrays.map((c, i) => [`a/a/function/f${i}.mcfunction`, c])));
console.log(JSON.stringify(cases, null, 1));
