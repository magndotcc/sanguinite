#!/usr/bin/env node
// Records what vanilla tells a client of entities as they are read from NBT, the synced data that is not as its kind has it, for entity_data_tests.blood:
//   node pkg/bmc/testing/record_entity_data.mjs OUT          a minute
// OUT is ~/.cache/bmc-ref/fixtures/bmc/entity_data.tsv; it never enters the repo. A line: the entity in SNBT, a tab, then the values
// of ClientboundSetEntityDataPacket in hex with the 255 at their end, without the entity's number; `gone` for one that is removed by what it read.
import fs from 'fs'
import os from 'os'
import path from 'path'
import { LEVELS, change, living, probe } from './record_vanilla.mjs'

const NAME = '{text:"Bo",color:"red",bold:1b}', kinds = Object.keys(JSON.parse(fs.readFileSync('/tmp/mc-ref-26/generated/reports/registries.json'))['minecraft:entity_type'].entries)
// The first cannot be made from NBT, and a wither needs more of a level than the probe's has.
const NONE = ['minecraft:player', 'minecraft:fishing_bobber', 'minecraft:wither']
const PLAIN = kinds.filter(k => !NONE.includes(k)).map(k => `{id:"${k}"}`)
const OWN = [
  `{id:"minecraft:cow",CustomName:${NAME},CustomNameVisible:1b,Silent:1b,NoGravity:1b,Glowing:1b,TicksFrozen:77,Air:12s,Health:3.5f,Age:-200}`,
  '{id:"minecraft:command_block_minecart",Command:"say hi",LastOutput:{text:"done",color:"gray"},TrackOutput:1b}', '{id:"minecraft:command_block_minecart",Command:"say ü €"}',
  '{id:"minecraft:minecart",DisplayState:{Name:"minecraft:gold_block"},DisplayOffset:9}',
  '{id:"minecraft:furnace_minecart",Fuel:100s}',
  `{id:"minecraft:text_display",text:${NAME},line_width:99,background:-65536,text_opacity:-100b,shadow:1b,see_through:1b,alignment:"right"}`, '{id:"minecraft:text_display",text:"plain",default_background:1b,alignment:"left"}',
  '{id:"minecraft:block_display",block_state:{Name:"minecraft:oak_stairs",Properties:{facing:"east",half:"top"}},transformation:{translation:[1f,-2.5f,3f],scale:[2f,0.5f,-1f],left_rotation:[0f,0.70710677f,0f,0.70710677f],right_rotation:[0f,0f,1f,0f]},brightness:{sky:9,block:3},view_range:2.5f,shadow_radius:1.5f,shadow_strength:0.5f,width:3f,height:4f,glow_color_override:1193046,billboard:"center",start_interpolation:3,interpolation_duration:20,teleport_duration:7}',
  '{id:"minecraft:block_display",transformation:{translation:[0f,0f,0f],scale:[1f,1f,1f],left_rotation:{axis:[0f,1f,0f],angle:1.5707964f},right_rotation:[0f,0f,0f,1f]},billboard:"vertical"}',
  '{id:"minecraft:item_display",item:{id:"minecraft:diamond_sword",count:1,components:{"minecraft:damage":7}},item_display:"thirdperson_lefthand",billboard:"horizontal"}',
  '{id:"minecraft:interaction",width:2.5f,height:0.5f,response:1b}',
  '{id:"minecraft:painting",variant:"minecraft:wither",facing:1b,block_pos:[I;0,-60,0]}', '{id:"minecraft:painting",variant:"minecraft:kebab",facing:3b,block_pos:[I;0,-60,0]}',
  '{id:"minecraft:item_frame",Item:{id:"minecraft:clock",count:1},ItemRotation:5b,Facing:4b,block_pos:[I;0,-60,0]}', '{id:"minecraft:glow_item_frame",Facing:1b,block_pos:[I;0,-60,0]}',
  '{id:"minecraft:mannequin",profile:{name:"Somebody"},description:{text:"stands",italic:1b},hidden_layers:["cape","hat"],main_hand:"left",pose:"crouching",immovable:1b}', '{id:"minecraft:mannequin",profile:"Somebody",hide_description:1b,pose:"sleeping"}',
  '{id:"minecraft:mannequin",profile:{id:[I;1,2,3,4],name:"Alex",properties:[{name:"textures",value:"abc",signature:"sig"}],texture:"minecraft:stone",cape:"minecraft:dirt",elytra:"minecraft:iron_block",model:"slim"}}',
  '{id:"minecraft:area_effect_cloud",Radius:2.5f,WaitTime:5,custom_particle:{type:"minecraft:flame"}}', '{id:"minecraft:area_effect_cloud",custom_particle:{type:"minecraft:dust",color:[1.0f,0.5f,0.0f],scale:2.0f}}',
  '{id:"minecraft:area_effect_cloud",custom_particle:{type:"minecraft:block",block_state:"minecraft:stone"}}', '{id:"minecraft:area_effect_cloud",custom_particle:{type:"minecraft:dragon_breath"}}', '{id:"minecraft:area_effect_cloud",potion_contents:{potion:"minecraft:swiftness"}}', '{id:"minecraft:area_effect_cloud",potion_contents:{custom_color:1193046},Radius:1f}',
  '{id:"minecraft:armor_stand",ShowArms:1b,Small:1b,NoBasePlate:1b,Marker:1b,Pose:{Head:[10f,20f,30f],Body:[1f,2f,3f],LeftArm:[4f,5f,6f],RightArm:[7f,8f,9f],LeftLeg:[11f,12f,13f],RightLeg:[14f,15f,16f]}}',
  '{id:"minecraft:villager",VillagerData:{type:"minecraft:snow",profession:"minecraft:librarian",level:4}}', '{id:"minecraft:zombie_villager",VillagerData:{type:"minecraft:desert",profession:"minecraft:farmer",level:2}}',
  '{id:"minecraft:cat",variant:"minecraft:jellie",sound_variant:"minecraft:royal",CollarColor:5b,Owner:[I;1,2,3,4],Sitting:1b}', '{id:"minecraft:wolf",variant:"minecraft:ashen",sound_variant:"minecraft:sad",CollarColor:11b,Owner:[I;1,2,3,4],anger_end_time:900L}',
  '{id:"minecraft:cow",variant:"minecraft:warm",sound_variant:"minecraft:moody"}', '{id:"minecraft:pig",variant:"minecraft:cold",sound_variant:"minecraft:mini"}', '{id:"minecraft:chicken",variant:"minecraft:cold",sound_variant:"minecraft:picky"}',
  '{id:"minecraft:frog",variant:"minecraft:cold"}', '{id:"minecraft:zombie_nautilus",variant:"minecraft:warm"}', '{id:"minecraft:fox",Type:"snow",Sleeping:1b,Trusted:[[I;1,2,3,4]]}', '{id:"minecraft:fox",Sitting:1b,Crouching:1b}',
  '{id:"minecraft:mooshroom",Type:"brown"}', '{id:"minecraft:salmon",type:"large"}', '{id:"minecraft:shulker",Color:10b,Peek:30b,AttachFace:3b}', '{id:"minecraft:sheep",Color:5b,Sheared:1b}',
  '{id:"minecraft:llama",Variant:3,Strength:5,ChestedHorse:1b}', '{id:"minecraft:axolotl",Variant:4,FromBucket:1b}', '{id:"minecraft:rabbit",RabbitType:99}', '{id:"minecraft:horse",Variant:771,Tame:1b,EatingHaystack:1b,Bred:1b}', '{id:"minecraft:donkey",ChestedHorse:1b}',
  '{id:"minecraft:tropical_fish",Variant:252642561,FromBucket:1b}', '{id:"minecraft:parrot",Variant:4,Owner:[I;1,2,3,4]}', '{id:"minecraft:panda",MainGene:"playful",HiddenGene:"weak"}', '{id:"minecraft:goat",HasLeftHorn:0b,IsScreamingGoat:1b}',
  '{id:"minecraft:bee",HasNectar:1b,HasStung:1b,anger_end_time:900L}', '{id:"minecraft:turtle",has_egg:1b}', '{id:"minecraft:armadillo",state:"scared"}', '{id:"minecraft:sniffer"}', '{id:"minecraft:camel",LastPoseTick:-77L}', '{id:"minecraft:strider",Age:-10}',
  '{id:"minecraft:creeper",powered:1b,ignited:1b}', '{id:"minecraft:slime",Size:5}', '{id:"minecraft:magma_cube",Size:3}', '{id:"minecraft:phantom",size:4}', '{id:"minecraft:ghast",ExplosionPower:3b}', '{id:"minecraft:zombie",IsBaby:1b,DrownedConversionTime:77}',
  '{id:"minecraft:enderman",carriedBlockState:{Name:"minecraft:grass_block",Properties:{snowy:"false"}}}', '{id:"minecraft:piglin",IsBaby:1b,IsImmuneToZombification:1b}', '{id:"minecraft:hoglin",IsImmuneToZombification:1b}', '{id:"minecraft:pillager",Inventory:[]}',
  '{id:"minecraft:iron_golem",PlayerCreated:1b}', '{id:"minecraft:snow_golem",Pumpkin:0b}', '{id:"minecraft:copper_golem",weather_state:"weathered"}', '{id:"minecraft:creaking"}', '{id:"minecraft:sulfur_cube",Size:2,equipment:{body:{id:"minecraft:gold_block",count:1}}}',
  '{id:"minecraft:vex",life_ticks:20}', '{id:"minecraft:bat",BatFlags:1b}', '{id:"minecraft:allay",Inventory:[]}', '{id:"minecraft:pufferfish",PuffState:2}', '{id:"minecraft:evoker",SpellTicks:20}', '{id:"minecraft:guardian"}',
  '{id:"minecraft:falling_block",BlockState:{Name:"minecraft:anvil"}}', '{id:"minecraft:tnt",fuse:12s,block_state:{Name:"minecraft:stone"}}', '{id:"minecraft:end_crystal",ShowBottom:0b,beam_target:[I;1,2,3]}', '{id:"minecraft:experience_orb",Value:77s}',
  '{id:"minecraft:item",Item:{id:"minecraft:stone",count:5,components:{"minecraft:custom_name":"Rock"}}}', '{id:"minecraft:snowball",Item:{id:"minecraft:egg",count:1}}', '{id:"minecraft:splash_potion",Item:{id:"minecraft:splash_potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:healing"}}}}',
  '{id:"minecraft:arrow",crit:1b,PierceLevel:2b,inGround:1b,item:{id:"minecraft:tipped_arrow",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:poison"}}}}', '{id:"minecraft:trident",item:{id:"minecraft:trident",count:1}}',
  '{id:"minecraft:firework_rocket",FireworksItem:{id:"minecraft:firework_rocket",count:1,components:{"minecraft:fireworks":{flight_duration:3b}}},ShotAtAngle:1b}', '{id:"minecraft:fireball",Item:{id:"minecraft:stone",count:1}}', '{id:"minecraft:wither_skull",dangerous:1b}', '{id:"minecraft:eye_of_ender",Item:{id:"minecraft:stone",count:1}}',
  '{id:"minecraft:ominous_item_spawner",item:{id:"minecraft:arrow",count:2}}', '{id:"minecraft:cushion",color:"red"}', '{id:"minecraft:oak_boat"}', '{id:"minecraft:ender_dragon",DragonPhase:3}'
]

const out = path.resolve(process.argv[2]), work = path.join(os.homedir(), '.cache/bmc-ws/bmc-entity-data'), dir = path.join(work, 'run')
fs.mkdirSync(work, { recursive: true })
const run = probe(work, s => living(change(s, "                for (int dz = -1; dz <= 1; dz++) {\n                    for (int dx = -1; dx <= 1; dx++) {\n                        write(", `                {
                    var lines = new ArrayList<String>();
                    for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(System.getProperty("dump"), "entities.txt"))) {
                        String[] said = new String[2];
                        // Twice, as chance would show then.
                        for (int k = 0; k < 2; k++) {
                            CompoundTag tag = net.minecraft.nbt.TagParser.parseCompoundFully(line);
                            net.minecraft.nbt.ListTag at = new net.minecraft.nbt.ListTag(); for (double d : new double[]{0.5, -60.0, 0.5}) at.add(net.minecraft.nbt.DoubleTag.valueOf(d)); tag.put("Pos", at);
                            try {
                                var e = net.minecraft.world.entity.EntityType.loadEntityRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, access, tag), fake, net.minecraft.world.entity.EntitySpawnReason.LOAD, x -> x);
                                if (e == null) { said[k] = "!none"; continue; }
                                // Gone by what it read, before anybody hears of it.
                                if (e.isRemoved()) { said[k] = "gone"; continue; }
                                var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), access);
                                var values = e.getEntityData().getNonDefaultValues();
                                if (values != null) for (var v : values) v.write(buf);
                                buf.writeByte(255);
                                said[k] = io.netty.buffer.ByteBufUtil.hexDump(buf);
                            } catch (Throwable t) { var c = t; while (c.getCause() != null) c = c.getCause(); said[k] = "!" + c + " at " + c.getStackTrace()[0]; }
                        }
                        lines.add(line + "\\t" + (said[0].equals(said[1]) ? said[0] : "!chance " + said[0] + " " + said[1]));
                    }
                    java.nio.file.Files.write(java.nio.file.Path.of(System.getProperty("dump"), "said.tsv"), lines);
                }
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        write(`)))
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(path.join(dir, 'dump'), { recursive: true })
fs.writeFileSync(path.join(dir, 'features.jsonl'), JSON.stringify({ id: 'structured-0.0', input: { seed: '42', ...LEVELS.the_end, ops: [['structured', 0, 0]], shared: true } }) + '\n')
fs.writeFileSync(path.join(dir, 'dump/entities.txt'), [...PLAIN, ...OWN].join('\n') + '\n')
try { run(dir) } catch (e) { console.log(String(e.stderr ?? e).slice(0, 3000)); process.exit(1) }
const all = fs.readFileSync(path.join(dir, 'dump/said.tsv'), 'utf8').trimEnd().split('\n'), bad = all.filter(l => l.split('\t')[1][0] === '!')
if (bad.length) { console.log('not recorded, so nothing is written:\n' + bad.join('\n')); process.exit(1) }
fs.mkdirSync(path.dirname(out), { recursive: true }); fs.writeFileSync(out, all.join('\n') + '\n')
console.log(all.length, 'entities written')
