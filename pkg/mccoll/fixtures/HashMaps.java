// Records what Java's own HashMap does, above all with computeIfAbsent. Run: pkg/mccoll/fixtures/run.sh
//
//   case KIND CAPACITY   a new map; CAPACITY -1 is `new HashMap()`
//   keys A B ..          the keys; steps and orders name them by their place here
//   STEP=OLD:ORDER       after every step: the value it gave (- for none) and the keys as the map walks them
// Steps: `p K V` put, `r K` remove, `c K V` computeIfAbsent, `n K` computeIfAbsent whose function gives null,
// `x` clear, `i D R` iterator removal of keys whose place leaves R after division by D, `y` new HashMap(map).
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.util.*;

public class HashMaps {
    static final Random R = new Random(20261224);
    static int madeByCompute, madeByPut, trees, flattened, lateGrowth, grownWhenThere, grownByCrowd;

    /** Something with this hashCode. */
    static Object key(String kind, int hash, int salt) {
        switch (kind) {
            case "long": return ((long) salt << 32) | ((salt ^ hash) & 0xFFFFFFFFL);
            case "uuid": {
                long most = R.nextLong(), x = ((long) salt << 32) | ((salt ^ hash) & 0xFFFFFFFFL);
                return new UUID(most, most ^ x);
            }
            default: {
                // Pairs of the same hash, so that many strings share one; `hash` picks the start.
                StringBuilder s = new StringBuilder("k" + (hash & 1023) + "_");
                for (int i = 0; i < 5; i++) s.append(new String[] { "Aa", "BB", "C#" }[Math.floorMod(salt / (int) Math.pow(3, i), 3)]);
                return s.toString();
            }
        }
    }

    static String text(Object k) { return k instanceof UUID u ? u.getMostSignificantBits() + ":" + u.getLeastSignificantBits() : k.toString(); }

    static Object[] table(HashMap<?, ?> m) throws Exception {
        Field f = HashMap.class.getDeclaredField("table");
        f.setAccessible(true);
        return (Object[]) f.get(m);
    }

    static int treesIn(HashMap<?, ?> m) throws Exception {
        int n = 0;
        Object[] t = table(m);
        if (t != null) for (Object o : t) if (o != null && o.getClass().getSimpleName().equals("TreeNode")) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        try (PrintWriter out = new PrintWriter(args[0], "UTF-8")) {
            int[] capacities = { -1, -1, 0, 1, 2, 16, 64, 128 };
            for (int c = 0; c < 96; c++) {
                String kind = new String[] { "long", "uuid", "string" }[c % 3];
                int capacity = capacities[c / 3 % capacities.length];
                // Few buckets to many: how many different hashes there are, and in how many low bits they agree.
                int hashes = new int[] { 2, 5, 12, 40 }[c / 24], agree = new int[] { 16, 64, 256, 1024 }[R.nextInt(4)], start = R.nextInt(64);
                int count = 24 + R.nextInt(90);
                LinkedHashSet<Object> pool = new LinkedHashSet<>();
                for (int tries = 0; pool.size() < count && tries < 5000; tries++) {
                    int j = R.nextInt(hashes);
                    int hash = start + (j % 3) + j / 3 * agree;
                    if (R.nextInt(8) == 0) hash = R.nextInt();
                    pool.add(key(kind, hash, R.nextInt(kind.equals("string") ? 243 : 1 << 30) - (kind.equals("string") ? 0 : 1 << 29)));
                }
                List<Object> keys = new ArrayList<>(pool);
                Map<Object, Integer> place = new HashMap<>();
                out.println("case " + kind + " " + capacity);
                StringBuilder all = new StringBuilder("keys");
                for (Object k : keys) { place.put(k, place.size()); all.append(' ').append(text(k)); }
                out.println(all);
                HashMap<Object, Integer> m = capacity < 0 ? new HashMap<>() : new HashMap<>(capacity);
                int style = c / 3 % 4; // only computes, mostly computes, half and half, mostly puts
                boolean growing = true;
                for (int s = 0; s < 320; s++) {
                    if (R.nextInt(60) == 0) growing = !growing;
                    int k = R.nextInt(keys.size()), v = R.nextInt(1000), before = table(m) == null ? 0 : table(m).length, had = treesIn(m), size = m.size();
                    boolean there = m.containsKey(keys.get(k));
                    String step; Object old = null;
                    int op = R.nextInt(100);
                    if (op < (growing ? 80 : 25)) {
                        if (R.nextInt(100) < new int[] { 100, 85, 50, 15 }[style]) {
                            if (R.nextInt(25) == 0) { step = "n " + k; old = m.computeIfAbsent(keys.get(k), q -> null); }
                            else { step = "c " + k + " " + v; old = m.computeIfAbsent(keys.get(k), q -> v); }
                        } else { step = "p " + k + " " + v; old = m.put(keys.get(k), v); }
                    } else if (op < 97) { step = "r " + k; old = m.remove(keys.get(k)); }
                    else if (op == 97 && R.nextInt(4) == 0) { step = "x"; m.clear(); }
                    else if (op == 98) {
                        int d = 3 + R.nextInt(5), rest = R.nextInt(d);
                        step = "i " + d + " " + rest;
                        for (Iterator<Object> i = m.keySet().iterator(); i.hasNext();) if (place.get(i.next()) % d == rest) i.remove();
                    } else { step = "y"; m = new HashMap<>(m); }
                    int now = treesIn(m), length = table(m) == null ? 0 : table(m).length;
                    boolean compute = step.startsWith("c") || step.startsWith("n");
                    if (now > had && !step.equals("y")) { if (compute) madeByCompute++; else madeByPut++; }
                    if (now < had && !step.equals("x")) flattened++;
                    if (now > 0) trees++;
                    if (compute && before > 0 && length > before) { if (size > before * 3 / 4) { if (there) grownWhenThere++; else lateGrowth++; } else grownByCrowd++; }
                    StringBuilder order = new StringBuilder();
                    for (Object x : m.keySet()) order.append(' ').append(place.get(x));
                    out.println(step + "=" + (old == null ? "-" : old) + ":" + order.toString().trim());
                }
            }
        }
        System.err.println("steps with trees " + trees + ", trees made by computeIfAbsent " + madeByCompute + ", by put " + madeByPut + ", trees that became lists " + flattened
            + "; computeIfAbsent grew late for a new key " + lateGrowth + ", for one that was there " + grownWhenThere + ", for a crowded bucket " + grownByCrowd);
        if (madeByCompute < 20 || madeByPut < 20 || flattened < 20 || lateGrowth < 20 || grownWhenThere < 5 || grownByCrowd < 20) throw new AssertionError("a path is hardly reached");
    }
}
