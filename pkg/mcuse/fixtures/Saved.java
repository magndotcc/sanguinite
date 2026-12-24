package mcentityfixtures;

import java.util.List;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Players' files with the greatest and smallest numbers: what vanilla writes of them again, read once and not ticked; `-` when it refuses to read them. */
final class Saved {
    static final String[] NAMES = {"Air", "Fire", "TicksFrozen", "HurtTime", "DeathTime", "invulnerable_time", "PortalCooldown", "SleepTimer", "foodLevel", "foodTickTimer", "foodSaturationLevel",
        "foodExhaustionLevel", "Health", "AbsorptionAmount", "XpLevel", "XpP", "XpTotal", "XpSeed", "Score", "SelectedItemSlot", "fall_distance", "playerGameType", "last_hurt_by_player_memory_time",
        "ticks_since_last_hurt_by_mob", "current_impulse_context_reset_grace_time", "warden", "raid_omen"};
    static final String[] VALUES = {"2147483647", "2147483646", "-2147483648", "-1", "32767s", "-32768s", "3.4028234E38f", "-3.4028234E38f", "1.7E308d", "-1.7E308d"};

    static void playerfiles() {
        for (String v : VALUES) for (int k = 0; k <= NAMES.length; k++) {
            StringBuilder b = new StringBuilder("{");
            for (int q = 0; q < NAMES.length; q++) {
                if (q != k && k != NAMES.length) continue;
                String n = NAMES[q];
                if (k == NAMES.length && (n.equals("Health") || n.equals("DeathTime") || n.equals("SelectedItemSlot"))) continue;
                if (n.equals("warden")) b.append("warden_spawn_tracker:{ticks_since_last_warning:" + v + ",warning_level:" + v + ",cooldown_ticks:" + v + "},");
                else if (n.equals("raid_omen")) b.append("raid_omen_position:[I;2147483647,-2147483648,2147483647],active_effects:[{id:\"minecraft:raid_omen\",duration:1}],");
                else b.append(n + ":" + v + ",");
            }
            again(b.append("}").toString());
        }
        for (String one : ODD) again("{" + one + "}");
        for (String name : new String[] {"Health", "AbsorptionAmount", "foodSaturationLevel", "foodExhaustionLevel", "XpP", "fall_distance", "Air", "foodLevel", "XpLevel", "Score"})
            for (String v : new String[] {"nan_f", "inf_f", "-inf_f", "nan_d", "inf_d", "-inf_d"}) again("{" + name + ":\"" + v + "\"}");
    }

    /// What else a player's file holds, right and wrong. "nan_f" and the like stand for numbers that text cannot say.
    static final String[] ODD = {"", "Invulnerable:1b", "Silent:1b", "NoGravity:1b", "Glowing:1b", "HasVisualFire:1b", "CustomName:\"x\"", "CustomNameVisible:1b", "data:{a:1}", "data:{}", "Tags:[\"b\",\"a\",\"b\"]", "Tags:[]", "Tags:[1,2]",
        "last_hurt_by_player:[I;1,2,3,4]", "last_hurt_by_player:[I;1,2,3,4],last_hurt_by_player_memory_time:2147483647", "last_hurt_by_mob:[I;1,2,3,4],ticks_since_last_hurt_by_mob:-2147483648", "last_hurt_by_mob:[I;1,2,3]", "seenCredits:1b",
        "playerGameType:0", "playerGameType:1", "playerGameType:2", "playerGameType:3", "playerGameType:4", "playerGameType:\"creative\"", "playerGameType:1,previousPlayerGameType:0", "previousPlayerGameType:3", "previousPlayerGameType:-1", "previousPlayerGameType:9",
        "entered_nether_pos:[1.5d,2.5d,3.5d]", "entered_nether_pos:[1.5d,2.5d]", "last_explosion_impact_pos:[1.5d,2.5d,3.5d]", "last_explosion_impact_pos:[1,2,3]", "current_explosion_impact_pos:[1.5d,2.5d,3.5d],current_impulse_context_reset_grace_time:5", "current_impulse_context_reset_grace_time:5",
        "raid_omen_position:[I;1,2,3]", "raid_omen_position:[I;1,2]", "post_effects:[\"minecraft:creeper\",\"a:b\"]", "post_effects:[\"A b\"]", "FallFlying:1b", "Motion:[10d,-10d,10d]", "Motion:[10.1d,-10.1d,1d]", "Motion:[1d,2d]", "Motion:[1f,2f,3f]",
        "respawn:{dimension:\"minecraft:overworld\",pos:[I;1,2,3],yaw:90f,pitch:10f,forced:1b}", "respawn:{dimension:\"minecraft:the_nether\",pos:[I;1,2,3],yaw:0f,pitch:0f}", "respawn:{dimension:\"minecraft:overworld\",pos:[I;1,2,3]}", "respawn:{dimension:\"minecraft:overworld\",pos:[I;1,2,3],yaw:181f,pitch:0f}",
        "respawn:{dimension:\"a:b\",pos:[I;1,2,3],yaw:0f,pitch:0f}", "respawn:{pos:[I;1,2,3],yaw:0f,pitch:0f}", "LastDeathLocation:{dimension:\"minecraft:the_end\",pos:[I;1,2,3]}", "LastDeathLocation:{dimension:\"a:b\",pos:[I;1,2,3]}", "LastDeathLocation:{pos:[I;1,2,3]}",
        "warden_spawn_tracker:{warning_level:3}", "warden_spawn_tracker:{warning_level:3,cooldown_ticks:-1}", "warden_spawn_tracker:{warning_level:\"x\",cooldown_ticks:4}", "warden_spawn_tracker:5", "abilities:{flying:1b}", "abilities:{flySpeed:0.2f,walkSpeed:0.3f,mayfly:1b,flying:1b,invulnerable:1b,instabuild:1b,mayBuild:0b}",
        "ShoulderEntityLeft:{id:\"minecraft:parrot\",Variant:2}", "ShoulderEntityRight:{}", "ShoulderEntityLeft:{id:\"minecraft:cow\"}", "spawn_extra_particles_on_fall:1b", "locator_bar_icon:{color:255}", "locator_bar_icon:{style:\"a:b\"}", "locator_bar_icon:5",
        "SelectedItemSlot:0", "SelectedItemSlot:8", "SelectedItemSlot:9", "XpSeed:7", "Health:0f", "Health:21f", "Health:\"a\"", "foodLevel:\"a\",XpLevel:[1],Air:{}", "Fire:40000", "HurtTime:70000,DeathTime:-70000", "SleepTimer:50s", "DeathTime:19s", "Unknown:1",
        "AbsorptionAmount:7f,attributes:[{id:\"minecraft:max_absorption\",base:4d}]", "Health:35f,attributes:[{id:\"minecraft:max_health\",base:40d}]", "attributes:[{id:\"minecraft:movement_speed\",base:5d}]", "attributes:[{id:\"minecraft:none\",base:5d},{id:\"minecraft:armor\",base:5d}]",
        "active_effects:[{id:\"minecraft:speed\",duration:100,amplifier:1b},{id:\"minecraft:luck\",duration:-1}]", "active_effects:[{id:\"minecraft:none\"},{id:\"minecraft:luck\",duration:-1}]", "sleeping_pos:[I;1,64,1]",
        "Inventory:[{Slot:0b,id:\"minecraft:stone\",count:5},{Slot:35b,id:\"minecraft:dirt\"},{Slot:36b,id:\"minecraft:dirt\"},{Slot:-1b,id:\"minecraft:dirt\"},{Slot:2b,id:\"a:b\"},{Slot:3b,id:\"minecraft:dirt\",count:100}]",
        "EnderItems:[{Slot:26b,id:\"minecraft:stone\"},{Slot:27b,id:\"minecraft:stone\"}]", "equipment:{head:{id:\"minecraft:iron_helmet\"},offhand:{id:\"minecraft:stone\",count:3},mainhand:{id:\"minecraft:stone\"},body:{id:\"minecraft:stone\"}}",
        "Rotation:[\"nan_f\",0f]", "Rotation:[0f,\"inf_f\"]", "Pos:[\"nan_d\",0d,0d]", "Pos:[\"inf_d\",0d,0d]", "Motion:[\"inf_d\",\"-inf_d\",0d]", "last_explosion_impact_pos:[\"nan_d\",0d,0d]", "entered_nether_pos:[\"inf_d\",0d,0d]", "respawn:{dimension:\"minecraft:overworld\",pos:[I;1,2,3],yaw:\"nan_f\",pitch:0f}"};

    static net.minecraft.nbt.Tag odd(net.minecraft.nbt.Tag t) {
        if (t instanceof net.minecraft.nbt.StringTag x) {
            String v = x.value();
            if (!v.matches("nan_[fd]|-?inf_[fd]")) return t;
            double d = v.startsWith("nan") ? Double.NaN : v.startsWith("-") ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
            return v.endsWith("f") ? net.minecraft.nbt.FloatTag.valueOf((float) d) : net.minecraft.nbt.DoubleTag.valueOf(d);
        }
        if (t instanceof CompoundTag c) for (String key : List.copyOf(c.keySet())) c.put(key, odd(c.get(key)));
        if (t instanceof net.minecraft.nbt.ListTag l) for (int i = 0; i < l.size(); i++) l.set(i, odd(l.get(i)));
        return t;
    }

    static String hex(CompoundTag c) throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.NbtIo.write(c, new java.io.DataOutputStream(bytes));
        return java.util.HexFormat.of().formatHex(bytes.toByteArray());
    }

    static void again(String text) {
        Play.level.clear(Uses.seed++);
        Rig.made = new java.util.ArrayList<>();
        ServerPlayer p = Play.player(GameType.SURVIVAL, 0.5, 64.0, 0.5, 0.0f, 0.0f);
        String had = "";
        try {
            RigLevel.put(ServerPlayer.class, "recipeBook", p, new net.minecraft.stats.ServerRecipeBook((id, out) -> { }));
            CompoundTag in = (CompoundTag) odd(TagParser.parseCompoundFully(text));
            had = hex(in);
            var wrong = net.minecraft.util.ProblemReporter.DISCARDING;
            p.load(net.minecraft.world.level.storage.TagValueInput.create(wrong, Play.level.registryAccess(), in));
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(wrong, Play.level.registryAccess());
            p.saveWithoutId(out);
            Play.cases++;
            Play.out.println("file " + had + " " + hex(out.buildResult()) + " " + text);
        } catch (net.minecraft.ReportedException e) {
            Play.cases++;
            Play.out.println("file " + had + " - " + text);
        } catch (Exception e) { throw new IllegalStateException(text, e); }
    }
}
