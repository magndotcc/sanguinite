// The content OldContent.java lifts to versions that know more than 1.12.2 did, written by hand as 1.20.1 and 1.21.4 saved it:
// every block state, every item, books, armour trims, pots, bees, villagers with trades, other dimensions, and what a world keeps beside its land.
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.util.datafix.*;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

final class OldContentNewer {
    static CompoundTag n(String s) { return OldContent.n(s.replace("%ANNA%", "[I;" + String.join(",", Arrays.stream(net.minecraft.core.UUIDUtil.uuidToIntArray(OldContent.ANNA)).mapToObj(String::valueOf).toList()) + "]")); }
    final int version; final boolean components;
    OldContentNewer(int version) { this.version = version; components = version > 3837; }

    static final String ITEMS_1_20 = """
        {id:"minecraft:written_book",Count:1b,tag:{title:"Diary",filtered_title:"D",author:"Anna",generation:2,resolved:1b,pages:['{"text":"one","color":"#ff8800"}','["",{"keybind":"key.jump"},{"translate":"item.minecraft.stick","hoverEvent":{"action":"show_item","contents":{"id":"minecraft:stick","count":3}}}]','{"selector":"@p"}'],filtered_pages:{"1":'{"text":"clean"}'}}}
        {id:"minecraft:writable_book",Count:1b,tag:{pages:["a","b\\nc",""]}}
        {id:"minecraft:netherite_chestplate",Count:1b,tag:{Damage:20,Trim:{material:"minecraft:amethyst",pattern:"minecraft:silence"},Enchantments:[{id:"minecraft:protection",lvl:4s},{id:"minecraft:mending",lvl:1s}],display:{Name:'{"text":"Shell","italic":false}',Lore:['{"text":"l1"}','"l2"']},RepairCost:7,HideFlags:255}}
        {id:"minecraft:leather_boots",Count:1b,tag:{Trim:{material:"minecraft:gold",pattern:"minecraft:wild"},display:{color:1908001}}}
        {id:"minecraft:decorated_pot",Count:2b,tag:{BlockEntityTag:{id:"minecraft:decorated_pot",sherds:["minecraft:angler_pottery_sherd","minecraft:brick","minecraft:skull_pottery_sherd","minecraft:brick"]}}}
        {id:"minecraft:chiseled_bookshelf",Count:1b,tag:{BlockEntityTag:{last_interacted_slot:2,Items:[{Slot:0b,id:"minecraft:enchanted_book",Count:1b,tag:{StoredEnchantments:[{id:"minecraft:mending",lvl:1s}]}}]},BlockStateTag:{slot_0_occupied:"true"}}}
        {id:"minecraft:suspicious_stew",Count:1b,tag:{effects:[{id:"minecraft:night_vision",duration:100},{id:"minecraft:saturation"}]}}
        {id:"minecraft:goat_horn",Count:1b,tag:{instrument:"minecraft:dream_goat_horn"}}
        {id:"minecraft:bundle",Count:1b,tag:{Items:[{id:"minecraft:stone",Count:5b},{id:"minecraft:bundle",Count:1b,tag:{Items:[{id:"minecraft:egg",Count:2b}]}}]}}
        {id:"minecraft:crossbow",Count:1b,tag:{Damage:3,Charged:1b,ChargedProjectiles:[{id:"minecraft:firework_rocket",Count:1b,tag:{Fireworks:{Flight:3b,Explosions:[{Type:2b,Colors:[I;1,2]}]}}},{id:"minecraft:tipped_arrow",Count:1b,tag:{Potion:"minecraft:slowness"}}]}}
        {id:"minecraft:compass",Count:1b,tag:{LodestoneTracked:1b,LodestoneDimension:"minecraft:the_nether",LodestonePos:{X:4,Y:70,Z:-9}}}
        {id:"minecraft:compass",Count:1b,tag:{LodestoneTracked:0b}}
        {id:"minecraft:axolotl_bucket",Count:1b,tag:{Variant:4,Age:-100,Health:9f,NoAI:1b}}
        {id:"minecraft:tropical_fish_bucket",Count:1b,tag:{BucketVariantTag:117506305,Health:2f}}
        {id:"minecraft:tadpole_bucket",Count:1b,tag:{Age:50,display:{Name:'"Tad"'}}}
        {id:"minecraft:beehive",Count:1b,tag:{BlockEntityTag:{FlowerPos:{X:1,Y:2,Z:3},Bees:[{EntityData:{id:"minecraft:bee",HasNectar:1b,Health:4f},TicksInHive:30,MinOccupationTicks:600}]},BlockStateTag:{honey_level:"5"}}}
        {id:"minecraft:player_head",Count:1b,tag:{SkullOwner:{Id:[I;1,2,3,4],Name:"Somebody",Properties:{textures:[{Value:"e30=",Signature:"c2ln"}]}},BlockEntityTag:{note_block_sound:"minecraft:block.bell.use"}}}
        {id:"minecraft:player_head",Count:3b,tag:{SkullOwner:"Bert"}}
        {id:"minecraft:potion",Count:1b,tag:{Potion:"minecraft:long_invisibility",custom_potion_effects:[{id:"minecraft:darkness",amplifier:1b,duration:-1,ambient:0b,show_particles:1b,show_icon:0b}],CustomPotionColor:65280}}
        {id:"minecraft:lingering_potion",Count:1b,tag:{Potion:"minecraft:turtle_master"}}
        {id:"minecraft:filled_map",Count:1b,tag:{map:2,Decorations:[{id:"+",type:9b,x:100d,z:-200d,rot:180d}],display:{Name:'{"translate":"filled_map.mansion"}',MapColor:5393476}}}
        {id:"minecraft:shield",Count:1b,tag:{Damage:5,BlockEntityTag:{Base:11,Patterns:[{Pattern:"glb",Color:3},{Pattern:"pig",Color:0}]}}}
        {id:"minecraft:cyan_banner",Count:1b,tag:{BlockEntityTag:{id:"minecraft:banner",Patterns:[{Pattern:"moj",Color:1}]},HideFlags:32,display:{Name:'{"translate":"block.minecraft.ominous_banner","color":"gold"}'}}}
        {id:"minecraft:trident",Count:1b,tag:{Damage:9,Enchantments:[{id:"minecraft:loyalty",lvl:3s},{id:"minecraft:channeling",lvl:1s},{id:"minecraft:sweeping",lvl:2s}]}}
        {id:"minecraft:stick",Count:1b,tag:{Enchantments:[{}],CustomModelData:42,plugin:{deep:{list:[{a:1b}]}}}}
        {id:"minecraft:stone_pickaxe",Count:1b,tag:{CanDestroy:["#minecraft:logs","minecraft:oak_log[axis=y]"],CanPlaceOn:["minecraft:chest[facing=north]{Lock:\\"a\\"}"],AttributeModifiers:[{AttributeName:"minecraft:generic.max_health",Name:"hp",Amount:4d,Operation:0,UUID:[I;1,2,3,4],Slot:"offhand"}],Unbreakable:1b}}
        {id:"minecraft:light_gray_shulker_box",Count:1b,tag:{BlockEntityTag:{CustomName:'"x"',Items:[{Slot:3b,id:"minecraft:light_gray_shulker_box",Count:1b},{Slot:7b,id:"minecraft:goat_horn",Count:1b,tag:{instrument:"minecraft:seek_goat_horn"}}]}}}
        {id:"minecraft:jukebox",Count:1b,tag:{BlockEntityTag:{RecordItem:{id:"minecraft:music_disc_relic",Count:1b}}}}
        {id:"minecraft:campfire",Count:1b,tag:{BlockEntityTag:{Items:[{Slot:0b,id:"minecraft:cod",Count:1b}]},BlockStateTag:{lit:"false"}}}
        {id:"minecraft:oak_hanging_sign",Count:1b,tag:{BlockEntityTag:{front_text:{messages:['"a"','"b"','""','""'],color:"red",has_glowing_text:1b},is_waxed:1b}}}
        {id:"minecraft:command_block",Count:1b,tag:{BlockEntityTag:{Command:"say 1"}}}
        {id:"minecraft:debug_stick",Count:1b,tag:{DebugProperty:{"minecraft:oak_log":"axis"}}}
        {id:"minecraft:knowledge_book",Count:1b,tag:{Recipes:["minecraft:stick"]}}
        {id:"minecraft:painting",Count:1b,tag:{EntityTag:{variant:"minecraft:wither"}}}
        {id:"minecraft:firework_star",Count:1b,tag:{Explosion:{Type:3b,Colors:[I;1],FadeColors:[I;2],Trail:1b}}}
        """;
    static final String ITEMS_1_21 = """
        {id:"minecraft:written_book",count:1,components:{"minecraft:written_book_content":{title:{raw:"T",filtered:"F"},author:"Anna",generation:1,resolved:1b,pages:[{raw:'{"text":"p","bold":true}',filtered:'"q"'}]}}}
        {id:"minecraft:writable_book",count:1,components:{"minecraft:writable_book_content":{pages:[{raw:"a"},{raw:"b",filtered:"c"}]}}}
        {id:"minecraft:mace",count:1,components:{"minecraft:enchantments":{levels:{"minecraft:density":5,"minecraft:wind_burst":3}},"minecraft:damage":7,"minecraft:custom_name":'{"text":"Boom"}',"minecraft:lore":['"a"','{"text":"b","italic":false}'],"minecraft:rarity":"epic","minecraft:repair_cost":3}}
        {id:"minecraft:diamond_sword",count:1,components:{"minecraft:enchantments":{levels:{"minecraft:sharpness":5},show_in_tooltip:0b},"minecraft:unbreakable":{show_in_tooltip:0b},"minecraft:attribute_modifiers":{modifiers:[{type:"minecraft:attack_damage",amount:9d,operation:"add_value",slot:"mainhand",id:"my:id"}],show_in_tooltip:0b},"minecraft:can_break":{predicates:[{blocks:"#minecraft:logs"}]}}}
        {id:"minecraft:stick",count:1,components:{"minecraft:custom_model_data":{floats:[1.5f],flags:[1b],strings:["a"],colors:[255]},"minecraft:item_model":"my:model","minecraft:item_name":'"Wand"',"minecraft:enchantment_glint_override":1b,"minecraft:max_stack_size":16,"minecraft:custom_data":{a:{b:[1,2]}},"minecraft:hide_tooltip":{}}}
        {id:"minecraft:apple",count:3,components:{"minecraft:food":{nutrition:4,saturation:2.5f,can_always_eat:1b},"minecraft:consumable":{consume_seconds:0.5f,animation:"drink",sound:"minecraft:entity.generic.drink",has_consume_particles:0b,on_consume_effects:[{type:"minecraft:apply_effects",effects:[{id:"minecraft:speed",duration:100,amplifier:1b}],probability:0.5f},{type:"minecraft:clear_all_effects"},{type:"minecraft:teleport_randomly",diameter:5f}]},"minecraft:use_cooldown":{seconds:3f,cooldown_group:"my:g"},"minecraft:use_remainder":{id:"minecraft:bowl",count:1}}}
        {id:"minecraft:carved_pumpkin",count:1,components:{"minecraft:equippable":{slot:"head",asset_id:"minecraft:gold",camera_overlay:"minecraft:misc/pumpkinblur",dispensable:0b,equip_sound:"minecraft:item.armor.equip_gold",allowed_entities:["minecraft:player"]},"minecraft:glider":{},"minecraft:enchantable":{value:9},"minecraft:repairable":{items:"#minecraft:planks"},"minecraft:damage_resistant":{types:"#minecraft:is_fire"},"minecraft:death_protection":{death_effects:[]},"minecraft:tooltip_style":"my:style"}}
        {id:"minecraft:wooden_pickaxe",count:1,components:{"minecraft:tool":{rules:[{blocks:"#minecraft:mineable/pickaxe",speed:20f,correct_for_drops:1b}],default_mining_speed:2f,damage_per_block:2},"minecraft:max_damage":999}}
        {id:"minecraft:netherite_helmet",count:1,components:{"minecraft:trim":{material:"minecraft:resin",pattern:"minecraft:bolt",show_in_tooltip:0b},"minecraft:dyed_color":{rgb:255,show_in_tooltip:0b}}}
        {id:"minecraft:player_head",count:1,components:{"minecraft:profile":{name:"Somebody",id:[I;1,2,3,4],properties:[{name:"textures",value:"e30=",signature:"c2ln"}]},"minecraft:note_block_sound":"minecraft:block.bell.use"}}
        {id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":{potion:"minecraft:infested",custom_color:9,custom_name:"x",custom_effects:[{id:"minecraft:oozing",duration:20,amplifier:2b,show_icon:1b}]}}}
        {id:"minecraft:potion",count:1,components:{"minecraft:potion_contents":"minecraft:weaving"}}
        {id:"minecraft:ominous_bottle",count:1,components:{"minecraft:ominous_bottle_amplifier":3}}
        {id:"minecraft:bundle",count:1,components:{"minecraft:bundle_contents":[{id:"minecraft:dirt",count:9}]}}
        {id:"minecraft:red_shulker_box",count:1,components:{"minecraft:container":[{slot:5,item:{id:"minecraft:resin_brick",count:4}}],"minecraft:lock":{items:"minecraft:tripwire_hook",count:{min:1}}}}
        {id:"minecraft:chest",count:1,components:{"minecraft:container_loot":{loot_table:"minecraft:chests/simple_dungeon",seed:5L}}}
        {id:"minecraft:decorated_pot",count:1,components:{"minecraft:pot_decorations":["minecraft:flow_pottery_sherd","minecraft:brick","minecraft:brick","minecraft:guster_pottery_sherd"]}}
        {id:"minecraft:shield",count:1,components:{"minecraft:banner_patterns":[{pattern:"minecraft:flow",color:"lime"}],"minecraft:base_color":"pink"}}
        {id:"minecraft:compass",count:1,components:{"minecraft:lodestone_tracker":{target:{dimension:"minecraft:overworld",pos:[I;1,2,3]},tracked:0b}}}
        {id:"minecraft:filled_map",count:1,components:{"minecraft:map_id":1,"minecraft:map_decorations":{"+":{type:"minecraft:trial_chambers",x:5d,z:6d,rotation:0f}},"minecraft:map_color":7}}
        {id:"minecraft:beehive",count:1,components:{"minecraft:bees":[{entity_data:{id:"minecraft:bee"},ticks_in_hive:5,min_ticks_in_hive:600}],"minecraft:block_state":{honey_level:"3"}}}
        {id:"minecraft:axolotl_bucket",count:1,components:{"minecraft:bucket_entity_data":{Variant:3,Health:5f}}}
        {id:"minecraft:goat_horn",count:1,components:{"minecraft:instrument":"minecraft:call_goat_horn"}}
        {id:"minecraft:crossbow",count:1,components:{"minecraft:charged_projectiles":[{id:"minecraft:spectral_arrow",count:1}],"minecraft:intangible_projectile":{}}}
        {id:"minecraft:firework_rocket",count:1,components:{"minecraft:fireworks":{flight_duration:2b,explosions:[{shape:"creeper",colors:[I;5],fade_colors:[I;6],has_trail:1b,has_twinkle:1b}]}}}
        {id:"minecraft:suspicious_stew",count:1,components:{"minecraft:suspicious_stew_effects":[{id:"minecraft:poison",duration:9}]}}
        {id:"minecraft:music_disc_creator",count:1,components:{"minecraft:jukebox_playable":{song:"minecraft:creator",show_in_tooltip:0b}}}
        {id:"minecraft:oak_sign",count:1,components:{"minecraft:block_entity_data":{id:"minecraft:sign",front_text:{messages:['"s"','""','""','""'],color:"black"}}}}
        {id:"minecraft:cow_spawn_egg",count:1,components:{"minecraft:entity_data":{id:"minecraft:cow",CustomName:'"Moo"'}}}
        {id:"minecraft:firework_star",count:1,components:{"minecraft:firework_explosion":{shape:"star"}}}
        {id:"minecraft:debug_stick",count:1,components:{"minecraft:debug_stick_state":{"minecraft:oak_log":"axis"}}}
        {id:"minecraft:stone",count:99,components:{"minecraft:max_stack_size":99,"!minecraft:lore":{}}}
        """;

    /** Block entities: their block, then their data. `%item(...)%` is an item in the form of the version. */
    static final String TILES = """
        chiseled_bookshelf chiseled_bookshelf[facing=north,slot_1_occupied=true] last_interacted_slot:1,Items:[{Slot:1b,%item(book)%}]
        brushable_block suspicious_sand[dusted=1] LootTable:"minecraft:archaeology/desert_pyramid",LootTableSeed:9L
        brushable_block suspicious_gravel[dusted=0] item:{%item(emerald)%}
        decorated_pot decorated_pot[facing=east] sherds:["minecraft:heart_pottery_sherd","minecraft:brick","minecraft:brick","minecraft:brick"],item:{%item(diamond)%}
        campfire campfire[lit=true] Items:[{Slot:0b,%item(cod)%},{Slot:3b,%item(potato)%}],CookingTimes:[I;5,0,0,9],CookingTotalTimes:[I;600,0,0,600]
        lectern lectern[has_book=true,facing=north] Page:0,Book:{%item(writable_book)%}
        beehive bee_nest[honey_level=4] %bees%
        sculk_sensor sculk_sensor last_vibration_frequency:3
        sculk_shrieker sculk_shrieker[can_summon=true] warning_level:2
        sculk_catalyst sculk_catalyst cursors:[{pos:[I;1,2,3],charge:5,decay_delay:1,update_delay:0,facings:["up"]}]
        calibrated_sculk_sensor calibrated_sculk_sensor last_vibration_frequency:7
        jukebox jukebox[has_record=true] RecordItem:{%item(music_disc_5)%},TickCount:50L,RecordStartTick:10L,IsPlaying:1b,ticks_since_song_started:40L
        sign oak_sign[rotation=3] is_waxed:1b,front_text:{messages:['"a"','{"text":"b","clickEvent":{"action":"run_command","value":"/say x"}}','""','""'],color:"red",has_glowing_text:1b},back_text:{messages:['"back"','""','""','""'],color:"black",has_glowing_text:0b}
        hanging_sign cherry_hanging_sign[attached=true] front_text:{messages:['"h"','""','""','""'],color:"blue"},back_text:{messages:['""','""','""','""'],color:"black"}
        beacon beacon %beacon%
        conduit conduit Target:%ANNA%
        bell bell[attachment=floor]
        barrel barrel[facing=up] CustomName:'"Fish"',Items:[{Slot:26b,%item(pufferfish)%}]
        blast_furnace blast_furnace[lit=true] BurnTime:50s,CookTime:3s,CookTimeTotal:100s,RecipesUsed:{"minecraft:iron_ingot_from_blasting_iron_ore":4},Items:[{Slot:0b,%item(iron_ore)%}]
        smoker smoker Items:[{Slot:2b,%item(cooked_beef)%}]
        brewing_stand brewing_stand[has_bottle_0=true] Fuel:3b,BrewTime:9s,Items:[{Slot:0b,%item(potion)%}]
        chest chest[type=left] LootTable:"minecraft:chests/ancient_city",LootTableSeed:3L
        mob_spawner spawner SpawnData:{entity:{id:"minecraft:warden"},custom_spawn_rules:{sky_light_limit:{min_inclusive:0,max_inclusive:7},block_light_limit:0}},SpawnPotentials:[{weight:2,data:{entity:{id:"minecraft:pig",CustomName:'"P"'}}}],Delay:9s
        command_block command_block Command:"say x",auto:1b,CustomName:'"@"',LastOutput:'{"text":"o"}',powered:0b,SuccessCount:1
        structure_block structure_block[mode=save] name:"my:house",mode:"SAVE",sizeX:3,posX:0,rotation:"NONE",mirror:"NONE",integrity:1f
        jigsaw jigsaw[orientation=up_east] name:"a:b",target:"c:d",pool:"minecraft:empty",final_state:"minecraft:oak_log[axis=x]",joint:"rollable"
        end_gateway end_gateway Age:5L,ExactTeleport:0b,%gateway%
        banner white_banner[rotation=2] %banner%
        skull player_head[rotation=1] %skull%
        skull piglin_head note_block_sound:"minecraft:block.bell.use"
        enchanting_table enchanting_table CustomName:'"E"'
        shulker_box shulker_box[facing=down] Items:[{Slot:0b,%item(shulker_shell)%}],CustomName:'"S"'
        hopper hopper[facing=down] TransferCooldown:2,Items:[{Slot:4b,%item(lava_bucket)%}]
        dispenser dispenser Items:[{Slot:4b,%item(splash_potion)%}]
        comparator comparator OutputSignal:5
        piston moving_piston[facing=up] blockState:{Name:"minecraft:cherry_log",Properties:{axis:"z"}},facing:1,progress:0.5f,extending:1b,source:0b
        """;
    static final String TILES_1_21 = """
        crafter crafter[orientation=up_north] disabled_slots:[I;1,3],crafting_ticks_remaining:0,triggered:1,Items:[{Slot:0b,%item(stick)%}]
        vault vault[vault_state=active] config:{loot_table:"minecraft:chests/trial_chambers/reward",key_item:{%item(trial_key)%},activation_range:4d,deactivation_range:4.5d},server_data:{rewarded_players:[%ANNA%],state_updating_resumes_at:0L,items_to_eject:[],total_ejections_needed:0},shared_data:{display_item:{%item(emerald)%},connected_players:[],connected_particles_range:4.5d}
        trial_spawner trial_spawner[trial_spawner_state=cooldown] registered_players:[],current_mobs:[],cooldown_ends_at:99999L,next_mob_spawns_at:0L,total_mobs_spawned:2,normal_config:"minecraft:trial_chamber/breeze/normal",ominous_config:"minecraft:trial_chamber/breeze/ominous",required_player_range:14,target_cooldown_length:36000
        creaking_heart creaking_heart[axis=y]
        """;
    static final String MOBS = """
        allay Inventory:[{%item(cookie)%}],CanDuplicate:0b,DuplicationCooldown:50L,Brain:{memories:{"minecraft:liked_player":{value:%ANNA%}}}
        axolotl Variant:2,FromBucket:1b,Age:-50
        bee AngerTime:20,HasNectar:1b,HasStung:0b,CropsGrownSincePollination:3,CannotEnterHiveTicks:9,FlowerPos:{X:1,Y:2,Z:3},HivePos:{X:4,Y:5,Z:6}
        block_display block_state:{Name:"minecraft:cherry_stairs",Properties:{facing:"west"}},transformation:{translation:[0f,1f,0f],left_rotation:[0f,0f,0f,1f],scale:[2f,2f,2f],right_rotation:[0f,0f,0f,1f]},billboard:"center",glow_color_override:5,brightness:{sky:3,block:4}
        item_display item:{%item(clock)%},item_display:"gui"
        text_display text:'{"text":"Shown"}',line_width:90,background:255,text_opacity:-5b,shadow:1b,alignment:"left"
        interaction width:2f,height:3f,response:1b,attack:{player:%ANNA%,timestamp:5L}
        marker data:{a:1}
        boat Type:"cherry"
        chest_boat Type:"mangrove",Items:[{Slot:5b,%item(bread)%}]
        camel IsSitting:1b,LastPoseTick:-5L,Tame:1b,SaddleItem:{%item(saddle)%}
        cat variant:"minecraft:jellie",CollarColor:5b,Owner:%ANNA%,Sitting:1b
        cow Age:-500,LoveCause:%ANNA%,InLove:20,Leash:{X:2,Y:70,Z:2}
        donkey ChestedHorse:1b,Tame:1b,Owner:%ANNA%,Items:[{Slot:2b,%item(torch)%}]
        horse Variant:1027,Tame:1b,Owner:%ANNA%,ArmorItem:{%item(leather_horse_armor)%},SaddleItem:{%item(saddle)%}
        llama Variant:3,Strength:5,ChestedHorse:1b,DecorItem:{%item(red_carpet)%},Items:[{Slot:4b,%item(torch)%}]
        trader_llama Variant:1,Strength:2,DespawnDelay:900
        wandering_trader DespawnDelay:500,WanderTarget:{X:1,Y:2,Z:3},Offers:{Recipes:[{buy:{%item(emerald)%},sell:{%item(cactus)%},uses:1,maxUses:4,rewardExp:0b,xp:1,priceMultiplier:0.05f}]}
        villager VillagerData:{type:"minecraft:swamp",profession:"minecraft:librarian",level:4},Xp:160,Gossips:[{Type:"major_positive",Value:20,Target:%ANNA%},{Type:"trading",Value:5,Target:%ANNA%}],FoodLevel:12b,RestocksToday:1,LastRestock:77L,Inventory:[{%item(bread)%}],Offers:{Recipes:[{buy:{%item(emerald)%},buyB:{%item(book)%},sell:{%item(enchanted_book)%},uses:3,maxUses:12,rewardExp:1b,xp:5,demand:2,specialPrice:-3,priceMultiplier:0.2f}]},Brain:{memories:{"minecraft:home":{value:{dimension:"minecraft:overworld",pos:[I;1,64,2]}},"minecraft:job_site":{value:{dimension:"minecraft:overworld",pos:[I;3,64,2]}},"minecraft:meeting_point":{value:{dimension:"minecraft:overworld",pos:[I;5,64,2]}},"minecraft:last_worked_at_poi":{value:55L}}}
        zombie_villager VillagerData:{type:"minecraft:snow",profession:"minecraft:cleric",level:2},ConversionTime:500,ConversionPlayer:%ANNA%,Xp:20
        warden anger:{suspects:[{uuid:%ANNA%,anger:70}]},Brain:{memories:{"minecraft:dig_cooldown":{value:{},ttl:900L}}}
        piglin Inventory:[{%item(gold_ingot)%}],IsBaby:0b,CannotHunt:1b,TimeInOverworld:20,IsImmuneToZombification:1b
        piglin_brute IsImmuneToZombification:1b
        hoglin CannotBeHunted:1b,IsImmuneToZombification:1b
        goat HasLeftHorn:0b,HasRightHorn:1b,IsScreamingGoat:1b
        frog variant:"minecraft:cold"
        tadpole Age:900,FromBucket:1b
        fox Type:"snow",Trusted:[%ANNA%],Sleeping:0b,Sitting:1b,Crouching:0b
        panda MainGene:"playful",HiddenGene:"aggressive"
        parrot Variant:4,Owner:%ANNA%
        pufferfish PuffState:2,FromBucket:1b
        tropical_fish Variant:65794,FromBucket:1b
        turtle HomePosX:1,HomePosY:2,HomePosZ:3,TravelPosX:4,TravelPosY:5,TravelPosZ:6,HasEgg:1b
        dolphin TreasurePosX:1,TreasurePosY:2,TreasurePosZ:3,GotFish:1b,Moistness:900
        strider Saddle:1b
        pig Saddle:1b
        wolf Owner:%ANNA%,CollarColor:3b,Sitting:1b,AngerTime:0
        sheep Color:9b,Sheared:1b
        shulker Color:3b,AttachFace:0b,Peek:20b
        snow_golem Pumpkin:0b
        iron_golem PlayerCreated:1b,AngerTime:0
        mooshroom Type:"brown",stew_effects:[{id:"minecraft:blindness",duration:90}]
        phantom Size:3,AX:1,AY:2,AZ:3
        ravager AttackTick:0,StunTick:0,RoarTick:0,Wave:2,CanJoinRaid:1b
        pillager Inventory:[{%item(arrow)%}],PatrolLeader:1b,PatrolTarget:{X:1,Y:2,Z:3},Patrolling:1b
        vex LifeTicks:900,BoundX:1,BoundY:2,BoundZ:3
        zoglin IsBaby:0b
        zombified_piglin AngerTime:20,AngryAt:%ANNA%
        rabbit RabbitType:4,MoreCarrotTicks:2
        glow_squid DarkTicksRemaining:30
        glow_item_frame TileX:%X%,TileY:%Y%,TileZ:%Z%,Facing:3b,ItemRotation:5b,Fixed:1b,Item:{%item(clock)%}
        item_frame TileX:%X%,TileY:%Y%,TileZ:%Z%,Facing:1b,ItemRotation:3b,Item:{%item(clock)%}
        painting TileX:%X%,TileY:%Y%,TileZ:%Z%,facing:2b,variant:"minecraft:earth"
        leash_knot TileX:%X%,TileY:%Y%,TileZ:%Z%
        armor_stand ShowArms:1b,Small:1b,Pose:{Body:[1f,2f,3f]}
        area_effect_cloud Radius:2f,Duration:900,Potion:"minecraft:regeneration",Particle:"entity_effect",Color:5
        arrow pickup:1b,damage:3d,inBlockState:{Name:"minecraft:mud"},inGround:1b,PierceLevel:2b,ShotFromCrossbow:1b,SoundEvent:"minecraft:item.crossbow.hit"
        spectral_arrow Duration:90
        trident Trident:{%item(trident)%},DealtDamage:1b
        falling_block BlockState:{Name:"minecraft:anvil",Properties:{facing:"west"}},Time:3,HurtEntities:1b,FallHurtMax:40,FallHurtAmount:2f
        tnt fuse:80s,Fuse:80s
        item Age:-32768s,PickupDelay:32767s,Item:{%item(goat_horn)%},Thrower:%ANNA%,Owner:%ANNA%
        experience_orb Value:17s,Count:3
        firework_rocket Life:1,LifeTime:20,FireworksItem:{%item(firework_rocket)%}
        chest_minecart LootTable:"minecraft:chests/abandoned_mineshaft",LootTableSeed:4L
        hopper_minecart Enabled:0b,Items:[{Slot:1b,%item(torch)%}]
        furnace_minecart Fuel:40s,PushX:1d
        command_block_minecart Command:"say c",TrackOutput:0b
        spawner_minecart SpawnData:{entity:{id:"minecraft:cave_spider"}},Delay:30s
        minecart CustomDisplayTile:1b,DisplayState:{Name:"minecraft:barrel",Properties:{facing:"up",open:"false"}},DisplayOffset:4
        end_crystal ShowBottom:1b,BeamTarget:{X:1,Y:2,Z:3}
        ender_dragon DragonPhase:2,DragonDeathTime:0
        enderman carriedBlockState:{Name:"minecraft:grass_block",Properties:{snowy:"false"}}
        creeper powered:1b
        skeleton StrayConversionTime:-1
        zombie DrownedConversionTime:90,IsBaby:1b
        slime Size:2
        magma_cube Size:1
        ocelot Trusting:1b
        polar_bear AngerTime:0
        ghast ExplosionPower:4b
        wither Invul:50
        fireball ExplosionPower:3b,power:[0d,0d,0d]
        wither_skull dangerous:1b
        eye_of_ender Item:{%item(ender_eye)%}
        potion Item:{%item(splash_potion)%}
        snowball Item:{%item(snowball)%}
        """;
    String item(String id, String count) { return "id:\"minecraft:" + id + "\"," + (components ? "count:" + count : "Count:" + count + "b"); }
    String filled(String s) {
        s = java.util.regex.Pattern.compile("%item\\((\\w+)\\)%").matcher(s).replaceAll(m -> item(m.group(1), "2"));
        return s.replace("%bees%", components ? "flower_pos:[I;1,2,3],bees:[{entity_data:{id:\"minecraft:bee\",HasNectar:1b},ticks_in_hive:10,min_ticks_in_hive:600}]" : "FlowerPos:{X:1,Y:2,Z:3},Bees:[{EntityData:{id:\"minecraft:bee\",HasNectar:1b},TicksInHive:10,MinOccupationTicks:600}]")
            .replace("%beacon%", components || version >= 3568 ? "primary_effect:\"minecraft:haste\",secondary_effect:\"minecraft:regeneration\"" : "Primary:3,Secondary:10,Levels:4")
            .replace("%gateway%", components ? "exit_portal:[I;5,6,7]" : "ExitPortal:{X:5,Y:6,Z:7}")
            .replace("%banner%", components ? "patterns:[{pattern:\"minecraft:globe\",color:\"red\"}],CustomName:'\"B\"'" : "Patterns:[{Pattern:\"glb\",Color:14}],CustomName:'\"B\"'")
            .replace("%skull%", components ? "profile:{name:\"Somebody\",id:[I;1,2,3,4],properties:[{name:\"textures\",value:\"e30=\"}]}" : "SkullOwner:{Id:[I;1,2,3,4],Name:\"Somebody\",Properties:{textures:[{Value:\"e30=\"}]}}");
    }

    final class Land {
        final int x, z, low, rows; final TreeMap<Integer, int[]> cells = new TreeMap<>(); final Map<Integer, List<String>> names = new HashMap<>(); final ListTag tiles = new ListTag(), folk = new ListTag(); String[] biomes = { "minecraft:plains" };
        Land(int x, int z, int low, int rows) { this.x = x; this.z = z; this.low = low; this.rows = rows; }
        void set(int bx, int y, int bz, String state) {
            int[] c = cells.computeIfAbsent(y >> 4, k -> new int[4096]); List<String> p = names.computeIfAbsent(y >> 4, k -> new ArrayList<>(List.of("{Name:\"minecraft:air\"}")));
            int i = p.indexOf(state); if (i < 0) { i = p.size(); p.add(state); } c[(y & 15) << 8 | bz << 4 | bx] = i;
        }
        void tile(int bx, int y, int bz, String state, CompoundTag t) { set(bx, y, bz, state); t.putInt("x", x * 16 + bx); t.putInt("y", y); t.putInt("z", z * 16 + bz); t.putBoolean("keepPacked", false); tiles.add(t); }
        CompoundTag tag() {
            CompoundTag t = OldContent.n("{DataVersion:" + version + ",xPos:" + x + ",zPos:" + z + ",yPos:" + low + ",Status:\"minecraft:full\",LastUpdate:5L,InhabitedTime:4321L,isLightOn:1b,Heightmaps:{},structures:{starts:{},References:{}},block_ticks:[],fluid_ticks:[],PostProcessing:[]}");
            ListTag sections = new ListTag();
            for (int y = low; y < low + rows; y++) {
                CompoundTag s = new CompoundTag(), b = new CompoundTag(), q = new CompoundTag(); s.putByte("Y", (byte) y); List<String> p = names.getOrDefault(y, List.of("{Name:\"minecraft:air\"}"));
                ListTag l = new ListTag(); for (String k : p) l.add(OldContent.n(k)); b.put("palette", l); if (p.size() > 1) b.putLongArray("data", packed(cells.get(y), Math.max(4, 32 - Integer.numberOfLeadingZeros(p.size() - 1)))); s.put("block_states", b);
                ListTag g = new ListTag(); for (String k : biomes) g.add(StringTag.valueOf(k)); q.put("palette", g); if (biomes.length > 1) { int[] c = new int[64]; for (int i = 0; i < 64; i++) c[i] = (i * 7 + y & 0xff) % biomes.length; q.putLongArray("data", packed(c, 32 - Integer.numberOfLeadingZeros(biomes.length - 1))); } s.put("biomes", q); sections.add(s);
            }
            t.put("sections", sections); t.put("block_entities", tiles); return t;
        }
    }
    static long[] packed(int[] c, int bits) { int per = 64 / bits; long[] out = new long[(c.length + per - 1) / per]; for (int i = 0; i < c.length; i++) out[i / per] |= (long) c[i] << i % per * bits; return out; }

    static String state(BlockState s) {
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); StringBuilder b = new StringBuilder(); s.getValues().forEach(v -> b.append(b.length() == 0 ? "" : ",").append(v.property().getName()).append(":\"").append(v.valueName()).append('"'));
        return "{Name:\"" + id + "\"" + (b.length() == 0 ? "" : ",Properties:{" + b + "}") + "}";
    }
    /** `block[a=b]` with the rest as the block has it. */
    static String state(String text) {
        String[] w = text.split("[\\[\\],]"); Block b = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(w[0])); CompoundTag t = OldContent.n(state(b.defaultBlockState())); if (!BuiltInRegistries.BLOCK.getKey(b).getPath().equals(w[0])) throw new IllegalStateException(text);
        for (int i = 1; i < w.length; i++) t.getCompoundOrEmpty("Properties").putString(w[i].split("=")[0], w[i].split("=")[1]); return t.toString();
    }
    String named(String s) { return version >= 4325 ? s : s.replace("\"minecraft:iron_chain\"", "\"minecraft:chain\"").replace("\"minecraft:short_grass\"", version < 3700 ? "\"minecraft:grass\"" : "\"minecraft:short_grass\""); }

    List<Land> over() throws Exception {
        List<Land> out = new ArrayList<>(); List<String> states = new ArrayList<>(); for (Block b : BuiltInRegistries.BLOCK) for (BlockState s : b.getStateDefinition().getPossibleStates()) if (!s.isAir()) states.add(named(state(s)));
        int per = 22 * 512; for (int c = 0; c * per < states.size(); c++) { Land l = new Land(0, c, -4, 24); for (int i = c * per; i < Math.min(states.size(), c * per + per); i++) { int k = i - c * per; l.set(k % 8 * 2, -64 + k / 64 * 2, k / 8 % 8 * 2, states.get(i)); } out.add(l); }
        List<CompoundTag> items = new ArrayList<>(); for (var i : BuiltInRegistries.ITEM.keySet()) if (!i.getPath().equals("air")) items.add(n("{" + item(i.getPath().equals("iron_chain") ? "chain" : i.getPath().equals("short_grass") && version < 3700 ? "grass" : i.getPath(), "1") + "}")); items.addAll(special());
        int at = 0; for (int cx = 1; at < items.size(); cx++) {
            Land c = new Land(cx, 0, -4, 24); c.biomes = new String[] { "minecraft:desert", "minecraft:lush_caves", "minecraft:cherry_grove", "minecraft:deep_dark", "minecraft:meadow" }; out.add(c);
            for (int k = 0; k < 25 && at < items.size(); k++) { ListTag in = new ListTag(); for (int s = 0; s < 27 && at < items.size(); s++) { CompoundTag i = items.get(at++).copy(); i.putByte("Slot", (byte) s); in.add(i); } CompoundTag t = n("{id:\"minecraft:barrel\"}"); t.put("Items", in); c.tile(k % 5 * 3, 64, k / 5 * 3, state("barrel[facing=up]"), t); }
        }
        Land t = new Land(1, 1, -4, 24); int k = 0; for (String line : (TILES + (components ? TILES_1_21 : "")).strip().split("\n")) {
            String[] w = line.strip().split(" ", 3); int x = k % 5 * 3, z = k / 5 % 5 * 3, y = 64 + k / 25 * 4; k++; t.set(x, y - 1, z, state("stone")); t.tile(x, y, z, state(w[1]), n("{id:\"minecraft:" + w[0] + "\"" + (w.length > 2 ? "," + filled(w[2]) : "") + "}"));
        }
        out.add(t);
        Map<String, String> more = new HashMap<>(); for (String l : MOBS.strip().split("\n")) { String[] w = l.strip().split(" ", 2); more.put(w[0], w[1]); }
        Land m = null; int c = 0;
        for (String id : OldContent.kinds(References.ENTITY, version)) {
            String key = id.replace("minecraft:", ""); if (key.equals("player")) continue; if (c % 25 == 0) { m = new Land(2 + c / 25, 1, -4, 24); out.add(m); }
            double x = m.x * 16 + 1.5 + c % 5 * 3, y = 100, z = 17.5 + c / 5 % 5 * 3; c++; m.folk.add(mob(key, more.getOrDefault(key, ""), x, y, z));
        }
        CompoundTag boat = mob("chest_boat".equals("") ? "" : components ? "cherry_boat" : "boat", components ? "" : "Type:\"birch\"", m.x * 16 + 8.5, 120, 24.5); boat.put("Passengers", OldContent.list(List.of(mob("villager", more.get("villager"), m.x * 16 + 8.5, 121, 24.5), mob("wolf", more.get("wolf"), m.x * 16 + 8.5, 121, 24.5)))); m.folk.add(boat);
        return out;
    }
    List<CompoundTag> special() { List<CompoundTag> out = new ArrayList<>(); for (String s : (components ? ITEMS_1_21 : ITEMS_1_20).strip().split("\n")) out.add(n(s.strip())); return out; }

    CompoundTag mob(String key, String more, double x, double y, double z) {
        String u = "[I;286331153,858997760,-2147483648," + OldContent.seed++ + "]"; more = filled(more).replace("%X%", "" + (int) Math.floor(x)).replace("%Y%", "" + (int) y).replace("%Z%", "" + (int) Math.floor(z));
        CompoundTag t = n("{id:\"minecraft:" + key + "\",Pos:[" + x + "d," + y + "d," + z + "d],Motion:[0d,0d,0d],Rotation:[90f,0f],UUID:" + u + ",FallDistance:0f,Fire:-1s,Air:300s,OnGround:1b,Invulnerable:1b,PortalCooldown:0,NoGravity:1b,Tags:[\"kept\"],CustomName:'{\"text\":\"The " + key + "\"}',CustomNameVisible:1b,Glowing:1b,TicksFrozen:5" + (more.isEmpty() ? "" : "," + more) + "}");
        if (alive(key)) t.merge(n("{Health:3f,HurtTime:0s,DeathTime:0s,AbsorptionAmount:2f,NoAI:1b,PersistenceRequired:1b,CanPickUpLoot:1b,LeftHanded:1b,ArmorItems:[{" + item("leather_boots", "1") + "},{},{},{" + item("carved_pumpkin", "1") + "}],HandItems:[{" + item("stone_sword", "1") + "},{" + item("shield", "1") + "}],ArmorDropChances:[2f,0.085f,0.085f,0f],HandDropChances:[0.5f,0.085f]," + (components ? "active_effects:[{id:\"minecraft:wind_charged\",amplifier:1b,duration:9999,show_particles:0b}],attributes:[{id:\"minecraft:movement_speed\",base:0.3d,modifiers:[{id:\"my:x\",amount:0.5d,operation:\"add_value\"}]}]" : "ActiveEffects:[{Id:33,Amplifier:1b,Duration:9999,ShowParticles:0b}],Attributes:[{Name:\"minecraft:generic.movement_speed\",Base:0.3d,Modifiers:[{Name:\"x\",Amount:0.5d,Operation:0,UUID:[I;1,2,3,4]}]}]") + "}"));
        return t;
    }
    static boolean alive(String key) {
        if (key.equals("armor_stand")) return false; var type = BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.Identifier.parse(key.equals("creaking_transient") ? "creaking" : key)); return type.isPresent() && net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type.get());
    }

    CompoundTag player() {
        ListTag inv = new ListTag(), ender = new ListTag(); int i = 0; for (CompoundTag t : special()) { t.putByte("Slot", (byte) (i < 36 ? i : i - 36)); (i++ < 36 ? inv : ender).add(t); }
        inv.add(n("{Slot:-106b," + item("shield", "1") + "}")); inv.add(n("{Slot:102b," + item("elytra", "1") + "}"));
        CompoundTag p = n("{DataVersion:" + version + ",UUID:%ANNA%,Pos:[8.5d,320d,8.5d],Motion:[0d,0d,0d],Rotation:[90f,10f],Dimension:\"minecraft:overworld\",Health:13f,HurtTime:0s,DeathTime:0s,AbsorptionAmount:3f,Fire:-20s,Air:300s,OnGround:1b,FallDistance:0f,foodLevel:15,foodSaturationLevel:2f,foodExhaustionLevel:1f,foodTickTimer:0,XpLevel:12,XpTotal:200,XpP:0.5f,XpSeed:99,Score:4,SelectedItemSlot:3,playerGameType:1,previousPlayerGameType:0,seenCredits:1b,SpawnX:9,SpawnY:64,SpawnZ:9,SpawnAngle:45f,SpawnForced:1b,SpawnDimension:\"minecraft:the_nether\",LastDeathLocation:{dimension:\"minecraft:the_end\",pos:[I;7,8,9]},enteredNetherPosition:{x:1d,y:2d,z:3d},warden_spawn_tracker:{ticks_since_last_warning:5,warning_level:2,cooldown_ticks:100},abilities:{flying:1b,mayfly:1b,instabuild:1b,invulnerable:1b,mayBuild:1b,flySpeed:0.05f,walkSpeed:0.1f},recipeBook:{isGuiOpen:1b,isFilteringCraftable:0b,recipes:[\"minecraft:stick\",\"minecraft:cherry_planks\"],toBeDisplayed:[\"minecraft:stick\"]}}");
        p.put("Inventory", inv); p.put("EnderItems", ender); return p;
    }

    /** Land of the other dimensions, and what a world keeps beside its land. */
    void beside(Path world, int to) throws Exception {
        for (String dim : List.of("DIM-1", "DIM1")) {
            Land l = new Land(0, 0, 0, 16); l.biomes = new String[] { dim.equals("DIM1") ? "minecraft:end_highlands" : "minecraft:warped_forest" }; for (int i = 0; i < 256; i++) l.set(i & 15, 60, i >> 4, state(dim.equals("DIM1") ? "end_stone" : "warped_nylium"));
            l.tile(3, 61, 3, state("chest[facing=west]"), n("{id:\"minecraft:chest\",Items:[{Slot:0b," + item("netherite_ingot", "3") + "}]}")); if (dim.equals("DIM-1")) for (int y = 61; y < 64; y++) l.set(8, y, 8, state("nether_portal[axis=x]"));
            CompoundTag own = OldContent.n("{DataVersion:" + version + ",Position:[I;0,0]}"); own.put("Entities", OldContent.list(List.of(mob(dim.equals("DIM1") ? "shulker" : "piglin", "", 5.5, 61, 5.5))));
            OldContent.region(world.resolve(dim + "/region"), Map.of(new ChunkPos(0, 0), OldContent.fix(DataFixTypes.CHUNK, l.tag(), version, to, dim))); OldContent.region(world.resolve(dim + "/entities"), Map.of(new ChunkPos(0, 0), OldContent.fix(DataFixTypes.ENTITY_CHUNK, own, version, to)));
        }
        for (Object[] d : DATA) if (components || !d[0].toString().contains("random_sequences")) OldContent.write(world.resolve((String) d[0]), OldContent.fix((DataFixTypes) d[1], n("{DataVersion:" + version + ",data:" + d[2] + "}"), version, to));
    }
    static final Object[][] DATA = {
        { "data/command_storage_my.dat", DataFixTypes.SAVED_DATA_COMMAND_STORAGE, "{contents:{\"a/b\":{x:1b,y:[\"s\"]},c:{}}}" },
        { "data/random_sequences.dat", DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES, "{salt:5,include_world_seed:1b,include_sequence_id:1b,sequences:{\"minecraft:blocks/gravel\":{source:[L;123L,456L]}}}" },
        { "data/chunks.dat", DataFixTypes.SAVED_DATA_FORCED_CHUNKS, "{Forced:[L;8589934593L,-1L]}" },
        { "data/raids.dat", DataFixTypes.SAVED_DATA_RAIDS, "{NextAvailableID:4,Tick:900,Raids:[{Id:3,Started:1b,Active:1b,TicksActive:500L,BadOmenLevel:2,GroupsSpawned:1,PreRaidTicks:0,PostRaidTicks:0,TotalHealth:90f,NumGroups:5,Status:\"ongoing\",CX:4000,CY:64,CZ:4000,HeroesOfTheVillage:[]}]}" },
    };
    static final String LEVEL = "{DataVersion:3465,version:19133,LevelName:\"old\",initialized:1b,WasModded:0b,GameType:1,hardcore:0b,allowCommands:1b,Difficulty:2b,DifficultyLocked:1b,SpawnX:8,SpawnY:150,SpawnZ:8,SpawnAngle:30f,Time:5000L,DayTime:30000L,LastPlayed:1690000000000L,raining:1b,rainTime:90000,thundering:0b,thunderTime:80000,clearWeatherTime:0,BorderCenterX:10d,BorderCenterZ:-10d,BorderSize:900000d,BorderSafeZone:6d,BorderWarningBlocks:7d,BorderWarningTime:16d,BorderDamagePerBlock:0.3d,BorderSizeLerpTime:0L,BorderSizeLerpTarget:900000d,WanderingTraderSpawnDelay:1200,WanderingTraderSpawnChance:50,WanderingTraderId:[I;9,9,9,9],ServerBrands:[\"vanilla\"],ScheduledEvents:[{Name:\"my:f\",TriggerTime:999999L,Callback:{Type:\"minecraft:function\",Name:\"my:f\"}}],"
        + "CustomBossEvents:{\"my:bar\":{Name:'{\"text\":\"Boss\"}',Color:\"red\",Overlay:\"notched_6\",Value:3,Max:9,Visible:1b,DarkenScreen:1b,PlayBossMusic:0b,CreateWorldFog:0b,Players:[]}},DataPacks:{Enabled:[\"vanilla\"],Disabled:[\"bundle\"]},DragonFight:{NeedsStateScanning:0b,DragonKilled:1b,PreviouslyKilled:1b,ExitPortalLocation:{X:0,Y:64,Z:0},Gateways:[I;3,5,7]},"
        + "GameRules:{doFireTick:\"false\",keepInventory:\"true\",randomTickSpeed:\"0\",mobGriefing:\"false\",doDaylightCycle:\"false\",spawnRadius:\"3\",maxCommandChainLength:\"77\",playersSleepingPercentage:\"40\",doMobSpawning:\"false\",doInsomnia:\"false\",universalAnger:\"true\"},"
        + "WorldGenSettings:{seed:1234L,generate_features:0b,bonus_chest:0b,dimensions:{\"minecraft:overworld\":{type:\"minecraft:overworld\",generator:{type:\"minecraft:noise\",settings:\"minecraft:overworld\",biome_source:{type:\"minecraft:multi_noise\",preset:\"minecraft:overworld\"}}},\"minecraft:the_nether\":{type:\"minecraft:the_nether\",generator:{type:\"minecraft:noise\",settings:\"minecraft:nether\",biome_source:{type:\"minecraft:multi_noise\",preset:\"minecraft:nether\"}}},\"minecraft:the_end\":{type:\"minecraft:the_end\",generator:{type:\"minecraft:noise\",settings:\"minecraft:end\",biome_source:{type:\"minecraft:the_end\"}}}}}}";
}
