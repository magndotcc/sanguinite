// Dumps vanilla 26.4.1 fixtures for mcentity tests. Run after Bootstrap, never starts the server.
// Usage: java -cp "$(cat /tmp/mc-oracle/classpath.txt)" DumpFixtures.java OUT_DIR
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.food.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.Identifier;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;

public class DumpFixtures {
  static String hx(double d) { return Long.toUnsignedString(Double.doubleToRawLongBits(d), 16); }
  static String hx(float f) { return Integer.toUnsignedString(Float.floatToRawIntBits(f), 16); }
  static Object unsafe; static Method alloc;
  static Object getUnsafe() throws Exception {
    Field uf = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe"); uf.setAccessible(true); return uf.get(null);
  }
  static Field findField(Class<?> c, String name) {
    while (c != null) { try { return c.getDeclaredField(name); } catch (NoSuchFieldException e) { c = c.getSuperclass(); } }
    return null;
  }
  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    Path dir = Path.of(args[0]); Files.createDirectories(dir);
    // 1. Default attributes (real vanilla DefaultAttributes).
    StringBuilder a = new StringBuilder();
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
      if (!DefaultAttributes.hasSupplier(t)) continue;
      AttributeSupplier s = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) t);
      String name = BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
      for (Attribute attr : BuiltInRegistries.ATTRIBUTE) {
        var holder = BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attr);
        if (!s.hasAttribute(holder)) continue;
        a.append(name).append('\t').append(BuiltInRegistries.ATTRIBUTE.getKey(attr)).append('\t').append(hx(s.getBaseValue(holder))).append('\n');
      }
    }
    Files.writeString(dir.resolve("attributes.tsv"), a.toString());
    // 2. Synced accessor ids/serializers via static fields of each entity class (real vanilla).
    List<String> classes = Files.readAllLines(Path.of("/tmp/entity_classes.tsv"));
    StringBuilder sy = new StringBuilder();
    for (String line : classes) {
      if (line.isBlank()) continue;
      String[] p = line.split("\t");
      String cls = p[1];
      // canonical inner classes are written with . for nested; binary uses $
      try {
        Class<?> c = null;
        try { c = Class.forName(cls); }
        catch (ClassNotFoundException e) {
          String bin = cls.replace("Display.BlockDisplay", "Display$BlockDisplay").replace("Display.ItemDisplay", "Display$ItemDisplay").replace("Display.TextDisplay", "Display$TextDisplay");
          c = Class.forName(bin);
        }
        TreeMap<Integer, String> m = new TreeMap<>();
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
          for (Field f : k.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && EntityDataAccessor.class.isAssignableFrom(f.getType())) {
              f.setAccessible(true);
              EntityDataAccessor<?> acc = (EntityDataAccessor<?>) f.get(null);
              int sid = EntityDataSerializers.getSerializedId(acc.serializer());
              m.put(acc.id(), sid + ":" + f.getName());
            }
          }
        }
        StringBuilder sb = new StringBuilder();
        for (var e : m.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append(';');
        sy.append(p[0]).append('\t').append(sb).append('\n');
      } catch (Throwable t) {
        sy.append(p[0]).append("\tERR ").append(t).append('\n');
      }
    }
    Files.writeString(dir.resolve("synced_ids.tsv"), sy.toString());
    // 3. Base sizes of every entity type.
    StringBuilder sz = new StringBuilder();
    for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
      EntityDimensions d = t.getDimensions();
      sz.append(BuiltInRegistries.ENTITY_TYPE.getKey(t)).append('\t').append(hx(d.width())).append('\t').append(hx(d.height())).append('\t').append(hx(d.eyeHeight())).append('\n');
    }
    Files.writeString(dir.resolve("sizes.tsv"), sz.toString());
    // 4. Damage after armour and magic absorb, many inputs (real CombatRules).
    StringBuilder dm = new StringBuilder();
    DamageSource src = new DamageSource(net.minecraft.core.Holder.direct(new DamageType("generic", 0.0f)));
    float[] damages = {0.0f, 0.5f, 1.0f, 2.0f, 4.0f, 10.0f, 20.0f, 50.0f, 100.0f, 1000.0f};
    float[] armors = {-5.0f, 0.0f, 1.0f, 5.0f, 10.0f, 15.0f, 20.0f, 30.0f};
    float[] toughs = {0.0f, 1.0f, 2.0f, 4.0f, 8.0f, 16.0f, 32.0f};
    for (float dmg : damages) for (float armor : armors) for (float tough : toughs) {
      float got = CombatRules.getDamageAfterAbsorb(null, dmg, src, armor, tough);
      dm.append("ARM\t").append(hx(dmg)).append('\t').append(hx(armor)).append('\t').append(hx(tough)).append('\t').append(hx(got)).append('\n');
    }
    float[] protect = {0.0f, 1.0f, 4.0f, 8.0f, 12.0f, 20.0f, 25.0f, 40.0f};
    for (float dmg : damages) for (float epf : protect) {
      float got = CombatRules.getDamageAfterMagicAbsorb(dmg, epf);
      dm.append("MAG\t").append(hx(dmg)).append('\t').append(hx(epf)).append('\t').append(hx(got)).append('\n');
    }
    Files.writeString(dir.resolve("damage.tsv"), dm.toString());
    // 5. Mob effect ids and attribute modifiers.
    StringBuilder ef = new StringBuilder();
    int eid = 0;
    for (MobEffect e : BuiltInRegistries.MOB_EFFECT) {
      ef.append("ID\t").append(eid).append('\t').append(BuiltInRegistries.MOB_EFFECT.getKey(e)).append('\n');
      for (int amp = 0; amp <= 3; amp++) {
        final int cur = eid;
        final int famp = amp;
        e.createModifiers(amp, (holder, mod) -> {
          String an = holder.getRegisteredName();
          ef.append("MOD\t").append(cur).append('\t').append(famp).append('\t').append(an).append('\t').append(hx(mod.amount())).append('\t').append(mod.operation().id()).append('\n');
        });
      }
      eid++;
    }
    Files.writeString(dir.resolve("effects.tsv"), ef.toString());
    // 6. Food eat/exhaustion sequences (real FoodData).
    StringBuilder fo = new StringBuilder();
    int[][] eats = {{4, 0}, {8, 0}, {20, 0}};
    float[] mods = {0.1f, 0.3f, 0.6f, 0.8f, 1.0f, 1.2f};
    FoodData f0 = new FoodData();
    // eating sequences with saturation modifier
    for (int nu : new int[]{1, 4, 8, 20}) for (float mod : mods) {
      FoodData f = new FoodData();
      f.eat(nu, mod);
      fo.append("EAT\t").append(nu).append('\t').append(hx(mod)).append('\t').append(f.getFoodLevel()).append('\t').append(hx(f.getSaturationLevel())).append('\n');
      f.addExhaustion(4.5f);
      fo.append("EXH\t").append(hx(f.getSaturationLevel())).append('\n');
    }
    for (int i = 0; i < 20; i++) {
      FoodData f = new FoodData();
      for (int k = 0; k < i; k++) f.addExhaustion(0.5f);
      fo.append("CAP\t").append(i).append('\t').append(hx(f.getSaturationLevel())).append('\t').append(f.getFoodLevel()).append('\n');
    }
    Files.writeString(dir.resolve("food.tsv"), fo.toString());
    // 7. Experience needed per level, using a real Player instance allocated without a level.
    StringBuilder xp = new StringBuilder();
    try {
      Class<?> uc = Class.forName("sun.misc.Unsafe");
      unsafe = getUnsafe();
      alloc = uc.getMethod("allocateInstance", Class.class);
      Object player = alloc.invoke(unsafe, Class.forName("net.minecraft.server.level.ServerPlayer"));
      Field lvlF = findField(player.getClass(), "experienceLevel");
      lvlF.setAccessible(true);
      Method need = null;
      for (Class<?> k = player.getClass(); k != null; k = k.getSuperclass()) {
        try { need = k.getDeclaredMethod("getXpNeededForNextLevel"); need.setAccessible(true); break; } catch (NoSuchMethodException e) {}
      }
      long sum = 0;
      for (int lvl = 0; lvl < 100; lvl++) {
        lvlF.setInt(player, lvl);
        int n = (int) need.invoke(player);
        xp.append(lvl).append('\t').append(n).append('\t').append(sum).append('\n');
        sum += n;
      }
    } catch (Throwable t) {
      xp.append("ERR\t").append(t).append('\n');
      t.printStackTrace();
    }
    Files.writeString(dir.resolve("xp.tsv"), xp.toString());
    System.out.println("wrote fixtures to " + dir);
  }
}
