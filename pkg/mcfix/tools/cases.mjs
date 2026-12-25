// The package's own cases for the fix steps that Calcite's `datafix` cases don't reach: old data written
// here by hand, a line of JSON each, for Answers.java to have vanilla upgrade. `gen.sh` runs both.
const out = [];
const seen = new Map();
function add(name, input) {
  const n = seen.get(name) ?? 0;
  seen.set(name, n + 1);
  out.push(JSON.stringify({ id: n ? `${name}-${n}` : name, input }));
}

const entities = (name, version, list, extra = {}) =>
  add(name, { type: "entity_chunk", snbt: `{DataVersion:${version},Position:[I;0,0],Entities:[${list.join(",")}]}`, ...extra });
const dropped = (item) => `{id:"minecraft:item",Pos:[0d,64d,0d],Item:${item}}`;
const items = (name, version, list) => entities(name, version, list.map(dropped));
const blockEntities = (name, version, list) =>
  add(name, {
    type: "chunk",
    snbt: `{DataVersion:${version},xPos:0,zPos:0,yPos:-4,Status:"minecraft:full",sections:[],block_entities:[${list.join(",")}]}`,
  });
const level = (body) => `{DataVersion:${body.v},Level:{xPos:0,zPos:0,Status:"${body.status ?? "full"}",${body.nbt}}}`;

// --- Items ---------------------------------------------------------------------------------------
const stateValues = `lit:1b,level:3,power:7s,moisture:2L,half:0.5f,chance:0.25d,facing:"north",open:"yes",up:0,crafting:2,bites:0b,waterlogged:"true"`;
items("block-state-tag", 3700, [
  `{id:"minecraft:furnace",Count:1b,tag:{BlockStateTag:{${stateValues}}}}`,
  `{id:"minecraft:lever",Count:1b,tag:{BlockStateTag:{}}}`,
  `{id:"minecraft:lever",Count:1b,tag:{BlockStateTag:"lit"}}`,
  `{id:"minecraft:lever",Count:1b,tag:{BlockStateTag:{powered:[I;1],lit:"1"}}}`,
]);
items("block-entity-tag", 3700, [
  `{id:"minecraft:chest",Count:1b,tag:{BlockEntityTag:{LootTable:"minecraft:chests/igloo_chest",LootTableSeed:5L,Lock:"key",Items:[{Slot:3b,id:"minecraft:stone",Count:2b}]}}}`,
  `{id:"minecraft:barrel",Count:1b,tag:{BlockEntityTag:{LootTable:"minecraft:chests/igloo_chest"}}}`,
  `{id:"minecraft:decorated_pot",Count:1b,tag:{BlockEntityTag:{sherds:["minecraft:brick","minecraft:angler_pottery_sherd","minecraft:brick","minecraft:brick"],item:{id:"minecraft:apple",Count:3b}}}}`,
  `{id:"minecraft:decorated_pot",Count:1b,tag:{BlockEntityTag:{item:{id:"minecraft:apple",Count:3b,tag:{x:1}}}}}`,
  `{id:"minecraft:beehive",Count:1b,tag:{BlockEntityTag:{Bees:[{EntityData:{id:"minecraft:bee",Health:3f},TicksInHive:12,MinOccupationTicks:600}],FlowerPos:{X:1,Y:2,Z:3}},BlockStateTag:{honey_level:"5"}}}`,
  `{id:"minecraft:bee_nest",Count:1b,tag:{BlockEntityTag:{Bees:[]}}}`,
  `{id:"minecraft:player_head",Count:1b,tag:{BlockEntityTag:{note_block_sound:"minecraft:block.bell.use"}}}`,
  `{id:"minecraft:white_banner",Count:1b,tag:{BlockEntityTag:{Base:4,Patterns:[{Pattern:"bo",Color:3},{Pattern:"zz",Color:99},{Color:1}]}}}`,
  `{id:"minecraft:shield",Count:1b,tag:{BlockEntityTag:{Base:4,Patterns:[{Pattern:"bo",Color:3}]}}}`,
]);
items("buckets", 3700, [
  `{id:"minecraft:axolotl_bucket",Count:1b,tag:{NoAI:1b,Silent:1b,NoGravity:0b,Glowing:1b,Invulnerable:1b,Health:7f,Age:-20,Variant:2,HuntingCooldown:50L,other:1}}`,
  ...[0, 1, 2, 3, 4, 5, -1].map((v) => `{id:"minecraft:axolotl_bucket",Count:1b,tag:{Variant:${v}}}`),
  `{id:"minecraft:pufferfish_bucket",Count:1b,tag:{NoAI:1b}}`,
  `{id:"minecraft:cod_bucket",Count:1b,tag:{Health:2f,display:{Name:'"cod"'}}}`,
  `{id:"minecraft:salmon_bucket",Count:1b,tag:{NoAI:1b,Health:2f}}`,
  `{id:"minecraft:tadpole_bucket",Count:1b,tag:{Age:3}}`,
]);
const patterns = [0, 1, 256, 257, 512, 513, 768, 769, 1024, 1025, 1280, 1281, 2, 65535];
items("tropical-fish-buckets", 3700, [
  ...patterns.map((p, i) => `{id:"minecraft:tropical_fish_bucket",Count:1b,tag:{BucketVariantTag:${p | (i << 16) | ((15 - i) << 24)}}}`),
  `{id:"minecraft:tropical_fish_bucket",Count:1b,tag:{BucketVariantTag:-1}}`,
  `{id:"minecraft:tropical_fish_bucket",Count:1b,tag:{BucketVariantTag:"x",Health:1f}}`,
]);
for (const v of [4298, 4200, 3900]) {
  items(`variant-components-${v}`, v, [
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":{id:"minecraft:painting",variant:"minecraft:kebab"}}}`,
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":{id:"minecraft:painting",variant:"minecraft:kebab",facing:1b}}}`,
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":{id:"minecraft:painting"}}}`,
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":{id:"minecraft:cow",variant:"minecraft:kebab"}}}`,
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":{id:"painting",variant:"minecraft:kebab"}}}`,
    `{id:"minecraft:painting",count:1,components:{"minecraft:entity_data":"x"}}`,
    `{id:"minecraft:painting",count:1,components:{}}`,
    `{id:"minecraft:painting",count:1,components:"x"}`,
    `{id:"minecraft:salmon_bucket",count:1,components:{"minecraft:bucket_entity_data":{type:"large",Health:2f}}}`,
    `{id:"minecraft:salmon_bucket",count:1,components:{"minecraft:bucket_entity_data":{type:"large"}}}`,
    `{id:"minecraft:salmon_bucket",count:1,components:{"minecraft:bucket_entity_data":{Health:2f}}}`,
    `{id:"minecraft:axolotl_bucket",count:1,components:{"minecraft:bucket_entity_data":{Variant:3,Age:1}}}`,
    `{id:"minecraft:axolotl_bucket",count:1,components:{"minecraft:bucket_entity_data":{Variant:9}}}`,
    `{id:"minecraft:axolotl_bucket",count:1,components:{"minecraft:bucket_entity_data":{Variant:"3"}}}`,
    `{id:"minecraft:axolotl_bucket",count:1,components:{"minecraft:bucket_entity_data":{}}}`,
    `{id:"minecraft:tropical_fish_bucket",count:1,components:{"minecraft:bucket_entity_data":{BucketVariantTag:${1281 | (14 << 16) | (4 << 24)}}}}`,
    `{id:"minecraft:tropical_fish_bucket",count:1,components:{"minecraft:bucket_entity_data":{BucketVariantTag:77,Health:1f}}}`,
    `{id:"minecraft:tropical_fish_bucket",count:1,components:{"minecraft:bucket_entity_data":[1]}}`,
  ]);
}
const mapNames = ["buried_treasure", "explorer_jungle", "explorer_swamp", "mansion", "monument", "trial_chambers", "village_desert", "village_plains", "village_savanna", "village_snowy", "village_taiga", "nowhere"];
const tr = (key) => `'{"translate":"${key}"}'`;
items("custom-name-override", 3820, [
  ...mapNames.map((n) => `{id:"minecraft:filled_map",count:1,components:{"minecraft:custom_name":${tr("filled_map." + n)},"minecraft:map_color":3}}`),
  `{id:"minecraft:white_banner",count:1,components:{"minecraft:custom_name":${tr("block.minecraft.ominous_banner")}}}`,
  `{id:"minecraft:white_banner",count:1,components:{"minecraft:custom_name":${tr("filled_map.mansion")}}}`,
  `{id:"minecraft:filled_map",count:1,components:{"minecraft:custom_name":${tr("block.minecraft.ominous_banner")}}}`,
  `{id:"minecraft:filled_map",count:1,components:{"minecraft:custom_name":'"plain"'}}`,
  `{id:"minecraft:filled_map",count:1,components:{"minecraft:custom_name":7}}`,
  `{id:"minecraft:filled_map",count:1,components:{"minecraft:custom_name":"not json {"}}`,
  `{id:"minecraft:filled_map",count:1,components:[]}`,
]);
for (const v of [3819, 4174, 4175, 5124, 4980]) {
  items(`component-shapes-${v}`, v, [
    `{id:"minecraft:compass",count:1,components:{"minecraft:lodestone_target":{pos:[I;1,2,3],dimension:"minecraft:overworld",tracked:0b}}}`,
    `{id:"minecraft:compass",count:1,components:{"minecraft:lodestone_target":{pos:[I;1,2,3]}}}`,
    `{id:"minecraft:compass",count:1,components:{"minecraft:lodestone_target":{dimension:"minecraft:the_nether"}}}`,
    `{id:"minecraft:compass",count:1,components:{"minecraft:lodestone_target":{}}}`,
    `{id:"minecraft:compass",count:1,components:{"minecraft:lodestone_target":4}}`,
    `{id:"minecraft:compass",count:1,components:{"!minecraft:lodestone_target":{}}}`,
    `{id:"minecraft:compass",count:1,components:{"!lodestone_target":{}, "!minecraft:lock":{},"!minecraft:map_color":{},"!minecraft:swing_animation":{},"!minecraft:hide_tooltip":{}}}`,
    `{id:"minecraft:saddle",count:1,components:{"minecraft:equippable":{slot:"saddle",model:"minecraft:saddle"}}}`,
    `{id:"minecraft:saddle",count:1,components:{"minecraft:equippable":{slot:"saddle",asset_id:"minecraft:saddle",equip_sound:"minecraft:a",shearing_sound:"minecraft:b"}}}`,
    `{id:"minecraft:saddle",count:1,components:{"minecraft:equippable":{slot:"saddle",equip_sound:"minecraft:a"}}}`,
    `{id:"minecraft:saddle",count:1,components:{"minecraft:equippable":"saddle"}}`,
    `{id:"minecraft:saddle",count:1,components:{"minecraft:swing_animation":{type:"none",duration:4},"minecraft:map_color":4,"minecraft:block_transformer":"x"}}`,
    `{id:"minecraft:stone",count:1,components:{"minecraft:custom_model_data":5,"minecraft:lock":"","minecraft:pot_decorations":["minecraft:brick"]}}`,
    `{id:"minecraft:stone",count:1,components:{"minecraft:custom_model_data":"5","minecraft:lock":"abc"}}`,
    `{id:"minecraft:stone",count:1,components:{"minecraft:can_place_on":"stone","minecraft:can_break":[{blocks:"minecraft:stone"}],"minecraft:enchantments":"x","minecraft:dyed_color":7}}`,
    `{id:"minecraft:stone",count:1,components:{"minecraft:can_place_on":{predicates:[{blocks:"minecraft:stone"}],show_in_tooltip:0b},"minecraft:can_break":{blocks:"minecraft:stone"},"minecraft:enchantments":{levels:{"minecraft:mending":1},show_in_tooltip:0b},"minecraft:dyed_color":{rgb:4,show_in_tooltip:0b},"minecraft:trim":{pattern:"a",material:"b",show_in_tooltip:0b},"minecraft:unbreakable":{show_in_tooltip:0b},"minecraft:jukebox_playable":{song:"a",show_in_tooltip:0b},"minecraft:attribute_modifiers":{modifiers:[{type:"minecraft:generic.armor",slot:"any",id:"a",amount:1d,operation:"add_value"}],show_in_tooltip:0b},"minecraft:hide_additional_tooltip":{}}}`,
    `{id:"minecraft:stone",count:1,components:{"minecraft:hide_tooltip":{},"minecraft:enchantments":{levels:{},show_in_tooltip:0b}}}`,
  ]);
}
// An entity in an item that can't be written: a locator bar icon that isn't a map.
const badIcon = `{id:"minecraft:cow",locator_bar_icon:4,Passengers:[{id:"minecraft:pig",locator_bar_icon:"x"}]}`;
for (const v of [4400, 4423, 4424, 4990]) {
  items(`unwritable-in-item-${v}`, v, [`{id:"minecraft:bee_nest",count:1,components:{"minecraft:entity_data":${badIcon}}}`]);
  entities(`unwritable-${v}`, v, [badIcon, `{id:"minecraft:pig",locator_bar_icon:[1]}`, `{id:"minecraft:cow",locator_bar_icon:{color:3}}`]);
  add(`unwritable-player-${v}`, { type: "player", snbt: `{DataVersion:${v},locator_bar_icon:5,Inventory:[{Slot:0b,id:"minecraft:stone",count:1}],RootVehicle:{Entity:${badIcon}},EnderItems:[]}` });
  add(`unwritable-player-parts-${v}`, { type: "player", snbt: `{DataVersion:${v},RootVehicle:{Entity:${badIcon}},ShoulderEntityLeft:{id:"minecraft:parrot",locator_bar_icon:2},ender_pearls:[${badIcon},{id:"minecraft:ender_pearl"}]}` });
  add(`unwritable-player-icon-${v}`, { type: "player", snbt: `{DataVersion:${v},locator_bar_icon:5}` });
}

// --- Entities ------------------------------------------------------------------------------------
entities("trader-llama-decor", 3799, [
  `{id:"minecraft:trader_llama",DecorItem:{id:"minecraft:red_carpet",Count:1b},Items:[{Slot:2b,id:"minecraft:stone",Count:1b}]}`,
  `{id:"minecraft:llama",DecorItem:{id:"minecraft:red_carpet",Count:1b},Items:[{Slot:2b,id:"minecraft:stone",Count:1b}]}`,
  `{id:"minecraft:horse",ArmorItem:{id:"minecraft:iron_horse_armor",Count:1b},ArmorDropChances:[0.1f,0.2f,0.3f,0.4f],ArmorItems:[{},{},{},{}]}`,
]);
entities("block-positions", 3812, [
  `{id:"minecraft:wandering_trader",WanderTarget:{X:1,Y:2,Z:3},Leash:{X:4,Y:5,Z:6}}`,
  `{id:"minecraft:wandering_trader",WanderTarget:{X:1,Y:2}}`,
  `{id:"minecraft:pillager",PatrolTarget:{X:1,Y:2,Z:3}}`,
  `{id:"minecraft:end_crystal",BeamTarget:{X:1,Y:2,Z:3}}`,
  `{id:"minecraft:bee",HivePos:{X:1,Y:2,Z:3},FlowerPos:{X:1,Y:2,Z:3},Leash:{UUID:[I;1,2,3,4]}}`,
]);
entities("inline-positions", 4313, [
  `{id:"minecraft:vex",LifeTicks:4,BoundX:1,BoundY:2,BoundZ:3}`,
  `{id:"minecraft:vex",BoundX:1,BoundY:2}`,
  `{id:"minecraft:phantom",Size:4,AX:1,AY:2,AZ:3}`,
  `{id:"minecraft:turtle",TravelPosX:1,TravelPosY:2,TravelPosZ:3,HomePosX:4,HomePosY:5,HomePosZ:6,HasEgg:1b}`,
  `{id:"minecraft:villager",SleepingX:1,SleepingY:2,SleepingZ:3}`,
  `{id:"minecraft:painting",TileX:1,TileY:2,TileZ:3}`,
]);
entities("follow-range", 4080, [
  `{id:"minecraft:zombie",attributes:[{id:"minecraft:follow_range",base:16d},"x",{id:"follow_range",base:35d}]}`,
  `{id:"minecraft:creeper",attributes:[{id:"minecraft:follow_range",base:16d}]}`,
  `{id:"minecraft:creeper",attributes:"x"}`,
  `{id:"minecraft:creeper",attributes:[1,2]}`,
]);
for (const v of [4300, 4305, 4311]) {
  entities(`saddles-${v}`, v, [
    `{id:"minecraft:horse",SaddleItem:{id:"minecraft:saddle",count:1},drop_chances:{head:1f}}`,
    `{id:"minecraft:horse",SaddleItem:{id:"minecraft:saddle",count:1},drop_chances:[1f]}`,
    `{id:"minecraft:horse",SaddleItem:{id:"minecraft:saddle",count:1},drop_chances:3}`,
    `{id:"minecraft:pig",Saddle:1b,drop_chances:"x"}`,
    `{id:"minecraft:pig",Saddle:0b}`,
    `{id:"minecraft:strider",Saddle:1b}`,
    `{id:"minecraft:pig",saddle:{id:"minecraft:saddle",count:1},drop_chances:7}`,
  ]);
}
entities("modifiers", 3930, [
  `{id:"minecraft:zombie",attributes:[{id:"minecraft:generic.armor",base:1d,modifiers:[{uuid:[I;-1545827211,-1552921002,-1124426128,-1396187186],name:"x",amount:1d,operation:0},{uuid:[I;1,2,3,4],name:"Random spawn bonus",amount:1d},{uuid:[I;1,2,3,5],name:"Random spawn bonus",amount:2d},{uuid:[I;1,2,3,6],name:"mine",amount:2d},{name:"none"},5]}]}`,
]);
items("known-modifiers", 3930, [
  `{id:"minecraft:stone",count:1,components:{"minecraft:attribute_modifiers":{modifiers:[{type:"minecraft:generic.armor",uuid:[I;-1545827211,-1552921002,-1124426128,-1396187186],name:"x",amount:1d,operation:"add_value",slot:"any"},{type:"minecraft:generic.armor",uuid:[I;1,2,3,4],name:"Armor modifier",amount:1d,operation:"add_value",slot:"any"}]}}}`,
]);
entities("villager-professions", 1900, [0, 1, 2, 3, 4, 5, 6, -1].flatMap((p) => [0, 1, 2, 3, 4, 5].map((c) => `{id:"minecraft:villager",Profession:${p},Career:${c},CareerLevel:${c}}`)));
for (const v of [700, 100]) {
  add(`horses-and-zombies-${v}`, {
    type: "chunk",
    snbt: `{DataVersion:${v},Level:{xPos:0,zPos:0,Sections:[],TileEntities:[],Entities:[${[0, 1, 2, 3, 4, 5].map((t) => `{id:"EntityHorse",Type:${t},ArmorItem:{id:"minecraft:iron_horse_armor",Count:1b}}`).join(",")},${[0, 1, 5, 6, 7].map((t) => `{id:"Zombie",ZombieType:${t}}`).join(",")}]}}`,
  });
}
for (const v of [3817, 3818, 4100, 4418, 4420, 4421]) {
  entities(`clouds-${v}`, v, [
    `{id:"minecraft:area_effect_cloud",Particle:"minecraft:block minecraft:chain[axis=x]",Radius:3f}`,
    `{id:"minecraft:area_effect_cloud",Particle:{type:"minecraft:block",block_state:"minecraft:chain"}}`,
    `{id:"minecraft:area_effect_cloud",Particle:{type:"minecraft:falling_dust",block_state:{Name:"minecraft:chain",Properties:{axis:"x"}}}}`,
    `{id:"minecraft:area_effect_cloud",custom_particle:{type:"minecraft:block",block_state:{Name:"minecraft:chain"}}}`,
    `{id:"minecraft:area_effect_cloud",Particle:{type:"minecraft:entity_effect"},potion_contents:{potion:"minecraft:long_swiftness"}}`,
  ]);
}

// --- Block entities ------------------------------------------------------------------------------
const oldItem = `{id:"minecraft:chain",count:1,components:{"minecraft:custom_name":'{"text":"k"}'}}`;
for (const v of [3820, 4060, 4289, 4900]) {
  blockEntities(`vaults-${v}`, v, [
    `{id:"minecraft:vault",x:0,y:0,z:0,config:{key_item:${oldItem},loot_table:"minecraft:chests/a"},server_data:{items_to_eject:[${oldItem},${oldItem}],total_ejections_needed:2},shared_data:{display_item:${oldItem}}}`,
    `{id:"minecraft:vault",x:0,y:1,z:0,config:{key_item:"x"},server_data:"x",shared_data:4}`,
    `{id:"minecraft:vault",x:0,y:2,z:0,server_data:{items_to_eject:[1,2]}}`,
    `{id:"minecraft:trial_spawner",x:0,y:3,z:0,spawn_data:{entity:{id:"minecraft:zombie"}},spawn_potentials:[{weight:1,data:{entity:{id:"minecraft:chicken"}}}],total_mobs:4f}`,
  ]);
}
blockEntities("banner-layers", 3700, [
  `{id:"minecraft:banner",x:0,y:0,z:0,Patterns:["bo",{Pattern:"bo",Color:4},{Pattern:5},{Color:"x"}]}`,
  `{id:"minecraft:banner",x:0,y:1,z:0,Patterns:[1,2]}`,
  `{id:"minecraft:banner",x:0,y:2,z:0,Patterns:"x"}`,
]);
const clicks = [
  `{"action":"open_file","value":"/a"}`, `{"action":"open_file"}`, `{"action":"open_url","value":"https://example.com"}`, `{"action":"open_url","value":"ftp://a"}`,
  `{"action":"change_page","value":"3"}`, `{"action":"change_page","value":"x"}`, `{"action":"change_page","value":"-3"}`, `{"action":"copy_to_clipboard","value":"c"}`,
  `{"action":"run_command","value":"/say \\u00a7a"}`, `{"action":"run_command","value":"/say a"}`, `{"action":"suggest_command","value":"\\n"}`,
];
const hovers = [
  `{"action":"show_text","value":"a"}`, `{"action":"show_text","contents":[{"text":"a","clickEvent":{"action":"open_file","value":"b"}},"c"]}`,
  `{"action":"show_item","value":"{id:\\"minecraft:stone\\",Count:1b}"}`, `{"action":"show_item","value":"bad"}`, `{"action":"show_item","contents":"minecraft:stone"}`,
  `{"action":"show_entity","value":"{id:\\"minecraft:cow\\",name:\\"x\\"}"}`, `{"action":"show_entity","contents":{"type":"minecraft:cow","id":"00000001-0002-0003-0004-000000000005","name":"n"}}`,
  `{"action":"show_achievement","value":"x"}`, `{"action":"other","value":[1,"a",{"text":"z"}]}`,
];
const snbtText = (json) => `'${json.replaceAll("\\", "\\\\").replaceAll("'", "\\'")}'`;
for (const v of [1343, 2500, 3700, 4200, 4290]) {
  entities(`texts-${v}`, v, [
    ...clicks.map((c) => `{id:"minecraft:cow",CustomName:${snbtText(`{"text":"t","clickEvent":${c}}`)}}`),
    ...hovers.map((h) => `{id:"minecraft:cow",CustomName:${snbtText(`{"text":"t","hoverEvent":${h}}`)}}`),
    `{id:"minecraft:cow",CustomName:${snbtText(`["a",1,true,{"text":"b","extra":["c",[],{"extra":[{"text":"d"}]}]}]`)}}`,
    `{id:"minecraft:cow",CustomName:${snbtText(`["a",{"nothing":1},{"text":"b","hoverEvent":{"action":"show_text","value":[{"text":"c"},{"text":"d"}]}}]`)}}`,
  ]);
}

// --- Chunks --------------------------------------------------------------------------------------
const airs = `{Name:"minecraft:air"}`;
add("new-village-odd-references", { type: "chunk", snbt: level({ v: 1919, nbt: `Structures:{References:5,Starts:{Village:{id:"Village"},New_Village:{id:"New_Village",Children:[{id:"minecraft:new_village"}]}}}` }) });
add("new-village-references", { type: "chunk", snbt: level({ v: 1919, nbt: `Structures:{References:{Village:[L;1L],New_Village:[L;2L]}}` }) });
const longs = (n, f = () => 0) => Array.from({ length: n }, (_, i) => f(i));
const fill = 0x1111111111111111n;
for (const v of [1960, 2500, 2700, 2831]) {
  for (const [form, value] of [
    ["ints", `[I;${longs(256, () => "286331153")}]`], ["bytes", `[B;${longs(256, () => "17b")}]`], ["longs", `[${longs(256, () => `${fill}L`)}]`],
    ["mixed", `["a",${longs(4, () => "1L")}]`], ["heights", `7`],
  ]) {
    add(`states-as-${form}-${v}`, {
      type: "chunk",
      snbt: level({ v, nbt: `Sections:[{Y:0b,Palette:[${airs},{Name:"minecraft:stone"}],BlockStates:${value}}],Heightmaps:{MOTION_BLOCKING:${value}},Biomes:${value}` }),
    });
  }
}
for (const dimension of ["minecraft:overworld", "minecraft:the_nether"]) {
  add("sections-not-maps", { type: "chunk", dimension, snbt: level({ v: 2800, nbt: `Sections:["a","b"]` }) });
  add("sections-text", { type: "chunk", dimension, snbt: level({ v: 2800, nbt: `Sections:"a",Heightmaps:4` }) });
  for (const v of [2800, 2831]) {
    for (const [name, masks] of [
      ["bytes", `{AIR:[B;1b,2b,3b],LIQUID:[B;0b]}`], ["ints", `{AIR:[I;1,2,300],LIQUID:[1L,2L]}`], ["long", `{AIR:[B;${longs(8193, () => "1b")}]}`], ["text", `{AIR:"a"}`],
      ["full", `{AIR:[B;${longs(8192, () => "-1b")}]}`],
    ]) add(`carving-masks-${name}-${v}`, { type: "chunk", dimension, snbt: level({ v, status: "carvers", nbt: `Sections:[],CarvingMasks:${masks}` }) });
  }
}
for (const starts of [`"a"`, `{}`, `[1]`]) add("renamed-starts", { type: "chunk", snbt: level({ v: 2841, nbt: `Structures:{Starts:${starts},References:4},Sections:[]` }) });
add("overreaching-ticks", {
  type: "chunk",
  snbt: `{DataVersion:2842,xPos:0,zPos:1,Status:"full",sections:[],block_ticks:["a","b"],fluid_ticks:[{x:17,y:1,z:17,i:"minecraft:water"},{x:3,y:1,z:17},{x:40,z:17}],UpgradeData:"x"}`,
});
add("overreaching-ticks", {
  type: "chunk",
  snbt: `{DataVersion:2842,xPos:0,zPos:1,Status:"full",sections:[],block_ticks:["a","b"],fluid_ticks:[{x:17,y:1,z:17,i:"minecraft:water"}],UpgradeData:{Sides:3b}}`,
});
const structureNames = ["mineshaft", "shipwreck", "ocean_ruin", "village", "ruined_portal", "endcity", "igloo", "nothing", "minecraft:mansion"];
const biomes = ["beach", "snowy_beach", "badlands", "warm_ocean", "desert", "snowy_plains", "taiga", "jungle", "meadow", "ocean", "plains"];
for (const b of biomes) {
  add(`configured-structures-${b}`, {
    type: "chunk",
    snbt: `{DataVersion:2969,xPos:0,zPos:0,Status:"full",sections:[{Y:0b,biomes:{palette:["minecraft:${b}","minecraft:plains"]}}],structures:{starts:{${structureNames.map((n) => `"${n}":{id:"${n}",ChunkX:1}`)}},References:{${structureNames.map((n, i) => `"${n}":[L;${i}L]`)},Shipwreck:[L;4L],shipwreck_a:[L;1L],Mansion:[I;3,4],mansion:[L;9L]}}}`,
  });
}
const states = [
  ["minecraft:random_patch", "minecraft:simple_state_provider", ["sweet_berry_bush", "cactus", "stone"]],
  ["minecraft:random_patch", "minecraft:weighted_state_provider", ["grass", "fern", "stone"]],
  ["minecraft:block_pile", "minecraft:simple_state_provider", ["hay_block", "melon", "snow", "stone"]],
  ["minecraft:block_pile", "minecraft:rotated_block_provider", ["hay_block", "melon", "snow"]],
  ["minecraft:block_pile", "minecraft:weighted_state_provider", ["packed_ice", "blue_ice", "jack_o_lantern", "pumpkin", "stone"]],
  ["minecraft:block_pile", "minecraft:other", ["packed_ice"]],
  ["minecraft:flower", "minecraft:plain_flower_provider", ["poppy"]],
];
const features = states.flatMap(([type, provider, names]) =>
  names.flatMap((n) => ["type", "name"].map((k) => `{${k}:"${type}",config:{state_provider:{type:"${provider}",state:{Name:"minecraft:${n}"},entries:[{weight:1,data:{Name:"minecraft:${n}"}}]}}}`)));
for (const foliage of ["acacia", "blob", "pine", "spruce", "other"])
  for (const leaves of ["oak_leaves", "birch_leaves"])
    for (const name of ["type:\"minecraft:tree\"", "name:\"minecraft:normal_tree\"", "name:\"minecraft:tree\""])
      features.push(`{${name},config:{foliage_placer:{type:"minecraft:${foliage}_foliage_placer"},leaves_provider:{state:{Name:"minecraft:${leaves}"}}}}`);
features.push(`"minecraft:tree"`, `{}`, `{type:4}`, `{type:"minecraft:block_pile",config:{state_provider:{type:"minecraft:weighted_state_provider",entries:[]}}}`);
const pool = (f) => `{id:"minecraft:jigsaw",pool_element:{element_type:"minecraft:feature_pool_element",projection:"rigid",feature:${f}}}`;
for (const v of [2690, 2700]) {
  for (let i = 0; i < features.length; i += 16)
    add(`pool-features-${v}`, { type: "chunk", snbt: level({ v, nbt: `Structures:{Starts:{village:{id:"minecraft:village",Children:[${features.slice(i, i + 16).map(pool)}]}}}` }) });
}
for (const status of ["empty", "structure_starts", "minecraft:biomes", "noise", "minecraft:full", "carvers"]) {
  for (const extra of ["", `,below_zero_retrogen:{target_status:"minecraft:full"}`, `,below_zero_retrogen:{target_status:"minecraft:empty"}`, `,blending_data:{old_noise:1b,heights:[1d,2d]}`])
    for (const v of [2842, 3440, 5121])
      add(`blending-${v}`, { type: "chunk", snbt: `{DataVersion:${v},xPos:0,zPos:0,yPos:-4,Status:"${status}",sections:[]${extra}}` });
}
// Leaves whose kinds outgrow the palette's bits, around logs, from before 1.13.
const words = (bits, f) => {
  const data = Array(64 * bits).fill(0n);
  for (let i = 0; i < 4096; i++) {
    const v = BigInt(f(i)), at = i * bits, w = at >> 6, s = BigInt(at & 63);
    data[w] |= (v << s) & 0xffffffffffffffffn;
    if ((at & 63) + bits > 64) data[w + 1] |= v >> (64n - s);
  }
  return data.map((x) => `${BigInt.asIntN(64, x)}L`).join(",");
};
const leafKinds = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak"];
const leafPalette = [airs, `{Name:"minecraft:oak_log",Properties:{axis:"y"}}`, ...leafKinds.flatMap((k) => ["true", "false"].map((p) => `{Name:"minecraft:${k}_leaves",Properties:{persistent:"${p}",decayable:"true",check_decay:"true"}}`))];
for (const v of [1466, 1490]) {
  for (const status of ["postprocessed", "decorated", "carved"]) {
    add(`leaves-${v}-${status}`, {
      type: "chunk",
      snbt: level({ v, status, nbt: `Sections:[{Y:0b,Palette:[${leafPalette}],BlockStates:[L;${words(4, (i) => (i % 97 === 0 ? 1 : i % 3 === 0 ? 0 : 2 + (i % 12)))}]},{Y:1b,Palette:[${airs},{Name:"minecraft:stone"}],BlockStates:[L;${words(4, (i) => i & 1)}]},{Y:2b,Palette:[${leafPalette[2]},${leafPalette[1]}],BlockStates:[L;${words(4, (i) => (i === 2048 ? 1 : 0))}]}]` }),
    });
  }
}

// --- Saved data, statistics, settings -------------------------------------------------------------
const saved = (name, kind, version, data) => add(name, { type: `saved_data_${kind}`, snbt: `{DataVersion:${version},data:${data}}` });
for (const v of [1343, 1451, 1452, 3000, 5000]) {
  for (const type of [`5`, `{}`, `{type:"a"}`, `{type:4,id:"b"}`, `{type:"minecraft:custom",id:"minecraft:jump"}`, `{type:"_special",id:"dummy"}`])
    saved(`criteria-${v}`, "scoreboard", v, `{Objectives:[{Name:"a",CriteriaType:${type},CriteriaName:"dummy"},{Name:"b",CriteriaName:"minecraft.custom:minecraft.jump",DisplayName:"x"},{Name:"c",CriteriaName:"stat.jump"}],PlayerScores:[]}`);
}
for (const [form, value] of [["bytes", "[B;1b,2b]"], ["ints", "[I;1,2]"], ["longs", "[L;1L,2L]"], ["list", "[1L,2L]"], ["mixed", `[1L,"a"]`], ["text", `"a"`]]) {
  saved(`forced-as-${form}`, "forced_chunks", 4200, `{Forced:${value}}`);
  saved(`raids-as-${form}`, "raids", 2500, `{Raids:${value}}`);
  saved(`raids-as-${form}`, "raids", 4308, `{Raids:${value}}`);
  saved(`tickets-as-${form}`, "forced_chunks", 4298, `{tickets:${value}}`);
  saved(`frames-as-${form}`, "map_data", 3700, `{frames:${value},banners:${value}}`);
  saved(`indices-as-${form}`, "structure_feature_indices", 1480, `{Features:${value}}`);
}
const layers = ["minecraft:overworld", "minecraft:the_nether"];
for (const v of [2550, 2700, 2830, 3440]) {
  for (const overworld of [`5`, `"x"`, `{}`, `{generator:5}`, `{generator:{type:"minecraft:flat"}}`, `{generator:{type:"minecraft:noise",biome_source:{type:"minecraft:vanilla_layered",large_biomes:1b}}}`])
    for (const raised of ["", ",has_increased_height_already:0b", ",has_increased_height_already:1b"])
      saved(`settings-${v}`, "world_gen_settings", v, `{seed:4L,bonus_chest:0b,generate_features:1b,dimensions:{"${layers[0]}":${overworld},"${layers[1]}":{type:"minecraft:the_nether"}}${raised}}`);
}
const flat = ["2;7,2x3,2;1;village", "3;7,2*3,2;1;village(size=1 distance=9),mineshaft(chance=0.1)", "3;minecraft:bedrock,3*minecraft:stone:4:5;4;a(b=c=d e),,", "3;;;", "", "3", "x;1;1;1", "1;7,2x3x4;1", "3;5*a:b:c:d;1;(=)", ";1,2;3;;;", "3;256*7,1*1,;1"];
for (const options of flat) {
  add("flat", { type: "level", snbt: `{DataVersion:1343,generatorName:"flat",generatorOptions:"${options}",generatorVersion:0}` });
  add("flat-2500", { type: "level", snbt: `{DataVersion:1500,generatorName:"flat",generatorOptions:"${options}"}` });
}
const spawner = (n, o) => `{id:"minecraft:trial_spawner",x:0,y:0,z:0,normal_config:${n},ominous_config:${o}}`;
blockEntities("trial-spawners", 4060, [spawner("{}", "{}"), spawner(`{total_mobs:6f}`, `{total_mobs:{a:{b:1}}}`)]);

// --- What the cases above don't reach, found by marking every branch --------------------------------
const chunk = (name, snbt, extra = {}) => add(name, { type: "chunk", dimension: "minecraft:overworld", generator: "minecraft:noise", snbt, ...extra });
const biomeIds = (n) => `[I;${Array.from({ length: n }, (_, i) => i % 3)}]`;
for (const dimension of ["minecraft:overworld", "minecraft:the_nether"])
  for (const n of [1024, 1536, 1537]) chunk(`biomes-${n}`, level({ v: 2730, nbt: `Sections:[],Biomes:${biomeIds(n)}` }), { dimension });
for (const [form, value] of [["bytes", "[B;1b,2b]"], ["ints", "[I;1,2]"], ["longs", "[L;1L,2L]"], ["mixed", `[1L,"a"]`]])
  for (const v of [1343, 1483, 2557, 2800])
    chunk(`chunk-lists-as-${form}`, level({ v, nbt: `Entities:${value},TileEntities:${value},TileTicks:${value},LiquidTicks:${value},ToBeTicked:${value},Sections:[]` }));
chunk("odd-ticks", `{DataVersion:2842,Status:"full",UpgradeData:"x",block_ticks:["a","b"],fluid_ticks:[{i:"minecraft:water",x:17,y:1,z:-102b},-56b,{x:40,z:17}],sections:[],xPos:0,zPos:1}`);
const leaves = `{Name:"minecraft:oak_leaves",Properties:{decayable:"true",check_decay:"false"}},{Name:"minecraft:oak_log",Properties:{axis:"y"}}`;
for (const states of [`[I;${Array(256).fill(1)}]`, `[B;${Array(256).fill("1b")}]`, `[${Array(256).fill("1L")}]`, `[${Array(256).fill("1")}]`, `["a"]`, `5`])
  chunk("leaf-states", level({ v: 1480, nbt: `Sections:[{Y:0b,Palette:[${leaves}],BlockStates:${states}}]` }));
for (const status of ["empty", "structure_starts", "biomes", "noise", "surface", "full", "nothing"])
  chunk("blending", `{DataVersion:3088,Status:"${status}",xPos:0,zPos:0,sections:[],blending_data:{old_noise:1b}}`);
saved("settings-not-a-map", "world_gen_settings", 2830, "5L");
saved("settings-bonus-bytes", "world_gen_settings", 2550, "{bonus_chest:[B;1b],generate_features:1b,seed:4L}");
saved("criteria-type-map", "scoreboard", 5000, `{Objectives:[{CriteriaType:{id:"dummy",type:{}},Name:"a"},{CriteriaType:{id:"dummy"},Name:"b"},{CriteriaType:{id:4,type:"a"},Name:"c"}]}`);
entities("odd-attributes", 3700, [`{id:"minecraft:villager",Attributes:5}`, `{id:"minecraft:bee",Attributes:[5,{Name:"minecraft:generic.follow_range",Base:48d}]}`]);
entities("odd-drop-chances", 4300, [`{id:"minecraft:horse",SaddleItem:{count:1,id:"minecraft:saddle"},drop_chances:3}`, `{id:"minecraft:pig",Saddle:1b,drop_chances:"x"}`, `{id:"minecraft:horse",saddle:{count:1,id:"minecraft:saddle"},drop_chances:[1f]}`]);
entities("modifier-uuids", 4000, [
  `{id:"minecraft:zombie",attributes:[{id:"minecraft:generic.max_health",base:20d,modifiers:[{uuid:[I;-1801535937,-1131362245,-1183092377,1203093460],name:"Baby",amount:1d,operation:"add_value"},{uuid:[I;1,2,3,4],name:"x",amount:1d,operation:"add_value"},{uuid:[I;1,2],amount:2d,operation:"add_value"}]}]}`,
]);
const worn = [100, 101, 102, 103, -106].map((slot) => `{Slot:${slot}b,id:"minecraft:stone",count:1}`);
add("player-worn", { type: "player", snbt: `{DataVersion:4300,Inventory:[${worn}]}` });
add("player-worn-early", { type: "player", snbt: `{DataVersion:3000,Inventory:[${worn.map((w) => w.replace("count:1", "Count:1b"))}]}` });
blockEntities("trial-spawner-merge", 4060, [
  spawner(`{a:{b:1,c:{d:2}},total_mobs:6f}`, `{a:{c:{e:3},f:4},total_mobs:{x:1}}`),
  spawner(`{spawn_potentials:[],spawn_range:4,items:{x:1}}`, `{items:{y:2}}`),
]);

// Spawn eggs whose entity has an ID of another age, as `/give` could make them.
for (const v of [99, 102, 105, 500, 704, 705, 1000, 1343, 1450])
  add("spawn-egg-ids", { type: "player", snbt: `{DataVersion:${v},Inventory:[${["Pig", "minecraft:pig", "pig", "minecraft:Pig", "EntityHorse", "minecraft:horse", "Nothing", "minecraft:nothing", "", "WitherBoss", "minecraft:wither"].map((id, i) => `{Slot:${i}b,Count:1b,id:"minecraft:spawn_egg",tag:{EntityTag:{id:"${id}"}}}`)},{Slot:20b,Count:1b,Damage:90s,id:"minecraft:spawn_egg"},{Slot:21b,Count:1b,Damage:90s,id:"minecraft:spawn_egg",tag:{EntityTag:{}}}]}` });

// Block numbers of any kind of number, as 1.12.2 writes `carried` and `carriedData` as shorts.
const pos = `Pos:[0d,64d,0d]`;
for (const n of ["35", "35s", "35b", "35L", "35.7f", "35.7d", "-1b", `"wool"`, `"minecraft:wool"`, "[I;35]"]) {
  const numbered = [
    `{id:"minecraft:enderman",${pos},carried:${n},carriedData:4s}`,
    `{id:"minecraft:arrow",${pos},inTile:${n},inData:4b}`,
    `{id:"minecraft:spectral_arrow",${pos},inTile:${n},inData:4b}`,
    `{id:"minecraft:falling_block",${pos},Block:${n},Data:4b}`,
    `{id:"minecraft:falling_block",${pos},TileID:${n},Data:4s}`,
    `{id:"minecraft:falling_block",${pos},Tile:${n},Data:4L}`,
    `{id:"minecraft:minecart",${pos},DisplayTile:${n},DisplayData:4,CustomDisplayTile:1b}`,
    `{id:"minecraft:snowball",${pos},inTile:${n}}`,
  ];
  entities("block-number-kinds", 1343, numbered);
  add("block-number-kinds-chunk", { type: "chunk", snbt: level({ v: 1343, nbt: `Sections:[],Entities:[${numbered}]` }) });
  add("block-number-kinds-piston", { type: "chunk", snbt: level({ v: 1343, nbt: `Sections:[],TileEntities:[{id:"minecraft:piston",x:1,y:2,z:3,blockId:${n},blockData:4s}]` }) });
}

// Block states in entities and block entities that items, spawners and hives hold.
const held = (v) => {
  const old = v < 1451;
  const state = old ? null : v < 5006 ? `{Name:"minecraft:cauldron",Properties:{level:"2"}}` : `{id:"minecraft:cauldron"}`;
  const states = old
    ? [`{id:"minecraft:falling_block",Block:"minecraft:wool",Data:4b}`, `{id:"minecraft:enderman",carried:2s,carriedData:0s}`, `{id:"minecraft:minecart",DisplayTile:"minecraft:grass",DisplayData:0}`]
    : [
        `{id:"minecraft:falling_block",BlockState:${state},TileEntityData:{id:"minecraft:jigsaw",final_state:"minecraft:grass"}}`,
        `{id:"minecraft:enderman",carriedBlockState:${state}}`,
        `{id:"minecraft:arrow",inBlockState:${state}}`,
        `{id:"minecraft:minecart",DisplayState:${state},Passengers:[{id:"minecraft:enderman",carriedBlockState:${state}}]}`,
        `{id:"minecraft:tnt",block_state:${state}}`,
        `{id:"minecraft:block_display",block_state:${state}}`,
        `{id:"minecraft:area_effect_cloud",Particle:{type:"minecraft:block",block_state:${state}}}`,
        `{id:"minecraft:nothing",block_state:${state}}`,
        `{block_state:${state}}`,
      ];
  const blocks = old
    ? [`{id:"minecraft:piston",blockId:2,blockData:0}`]
    : [`{id:"minecraft:piston",blockState:${state}}`, `{id:"minecraft:jigsaw",final_state:"minecraft:grass"}`, `{blockState:${state}}`];
  return { states, blocks };
};
const inItem = (v, key, id, data) => (v < 3820
  ? `{id:"minecraft:${id}",Count:1b,tag:{${key === "minecraft:entity_data" ? "EntityTag" : "BlockEntityTag"}:${data},custom:{EntityTag:${data}}}}`
  : `{id:"minecraft:${id}",count:1,components:{"${key}":${data},"minecraft:custom_data":{"minecraft:entity_data":${data}}}}`);
for (const v of [1343, 1500, 2586, 2700, 3700, 3820, 4189, 4440, 5005, 5006]) {
  const { states, blocks } = held(v);
  const eggs = [...states.map((s) => inItem(v, "minecraft:entity_data", "pig_spawn_egg", s)), ...blocks.map((b) => inItem(v, "minecraft:block_entity_data", "chest", b))];
  items(`states-in-items-${v}`, v, eggs);
  add(`states-in-player-items-${v}`, { type: "player", snbt: `{DataVersion:${v},Inventory:[${eggs.map((e, i) => `{Slot:${i}b,${e.slice(1)}`)}]}` });
  const chest = `{id:"minecraft:chest",x:1,y:2,z:3,Items:[${eggs.map((e, i) => `{Slot:${i}b,${e.slice(1)}`)}]}`;
  const mob = (s) => (v < 2832 ? s : `{entity:${s}}`);
  const entry = (s) => (v < 2832 ? `{Entity:${s},Weight:2}` : `{data:{entity:${s}},weight:2}`);
  const spawners = states.map((s, i) => `SpawnData:${mob(s)},SpawnPotentials:[${entry(states[(i + 1) % states.length])}]`);
  const tiles = [chest, ...spawners.map((s, i) => `{id:"minecraft:mob_spawner",x:${i},y:3,z:3,${s}}`)];
  if (v < 2844) add(`states-in-tiles-${v}`, { type: "chunk", snbt: level({ v, nbt: `Sections:[],TileEntities:[${tiles}]` }) });
  else blockEntities(`states-in-tiles-${v}`, v, tiles);
  entities(`states-in-spawner-minecarts-${v}`, v, spawners.map((s) => `{id:"minecraft:spawner_minecart",${pos},${s}}`));
}

// What a spawner's mob holds, in a block, a minecart and an item.
for (const v of [1343, 1451, 1500, 2586, 2831]) {
  const sword = v < 1451 ? `{id:"minecraft:iron_sword",Count:1b,Damage:0s}` : `{id:"minecraft:iron_sword",Count:1b,tag:{Damage:0}}`;
  const zombie = `{id:"minecraft:zombie",HandItems:[${sword},{}],ArmorItems:[{},{},{},${sword}]}`;
  for (const [name, mob] of [["plain", zombie], ["named", zombie.replace("HandItems", `CustomName:"",HandItems`)], ["ridden", `{id:"minecraft:chicken",Passengers:[${zombie}]}`]]) {
    const s = `SpawnData:${mob},SpawnPotentials:[{Entity:${mob},Weight:2}]`;
    entities(`armed-spawner-mobs-${name}-${v}`, v, [
      `{id:"minecraft:spawner_minecart",${pos},${s}}`,
      `{id:"minecraft:spawner_minecart",${pos},CustomName:"",${s}}`,
      `{id:"minecraft:minecart",${pos},Passengers:[{id:"minecraft:spawner_minecart",${s}}]}`,
      `{id:"minecraft:item",${pos},Item:{id:"minecraft:mob_spawner",Count:1b,tag:{BlockEntityTag:{id:"minecraft:mob_spawner",${s}}}}}`,
      `{id:"minecraft:item",${pos},Item:{id:"minecraft:pig_spawn_egg",Count:1b,tag:{EntityTag:${mob}}}}`,
    ]);
    if (v < 2831) add(`armed-spawner-mobs-block-${name}-${v}`, { type: "chunk", snbt: level({ v, nbt: `Sections:[],TileEntities:[{id:"minecraft:mob_spawner",x:1,y:2,z:3,${s}}]` }) });
  }
}

console.log(out.join("\n"));
