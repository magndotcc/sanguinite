// Finds inputs where vanilla's answers show that it uses `Math`, not `StrictMath`: heights of dripstone from
// `SpeleothemUtils.getSpeleothemHeight` in Mojang's jar, and sines and cosines of angles as features draw them.
// Run it on an Intel processor, with the JVM's own defaults (no -XX:-UseLibmIntrinsic):
//   tools/java -Xmx1g -cp "$(cat /tmp/mc-oracle/classpath.txt)" pkg/mcfeat/tools/MathFacts.java OUT
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public class MathFacts {
    static double strict(double far, double radius, double scale, double blunt) {
        double r = Math.max(far, blunt) / radius * 0.384;
        double shape = 0.75 * StrictMath.pow(r, 1.3333333333333333) - StrictMath.pow(r, 0.6666666666666666) - 0.3333333333333333 * StrictMath.log(r);
        return Math.max(scale * shape, 0.0) / 0.384 * radius;
    }

    public static void main(String[] args) throws Exception {
        Method height = Class.forName("net.minecraft.world.level.levelgen.feature.SpeleothemUtils")
                .getDeclaredMethod("getSpeleothemHeight", double.class, double.class, double.class, double.class);
        height.setAccessible(true);
        StringBuilder out = new StringBuilder("far radius scale bluntness -> height bits\n");
        Random random = new Random(5);
        for (int found = 0, tries = 0; found < 12; tries++) {
            double far = random.nextInt(8), radius = 3 + random.nextInt(17), scale = 0.4f + random.nextFloat(), blunt = 0.3f + random.nextFloat() * 0.6f;
            double v = (double) height.invoke(null, far, radius, scale, blunt);
            boolean differs = v != strict(far, radius, scale, blunt);
            // A few of the plain ones too.
            if (!differs && tries >= 3) continue;
            found++;
            out.append(String.format("[%sL, %sL, %sL, %sL, %sL] %b%n", Double.doubleToLongBits(far), Double.doubleToLongBits(radius), Double.doubleToLongBits(scale), Double.doubleToLongBits(blunt), Double.doubleToLongBits(v), differs));
        }
        out.append("angle -> sin cos bits\n");
        for (int found = 0, tries = 0; found < 12; tries++) {
            double angle = random.nextFloat() * (float) Math.PI;
            double sin = Math.sin(angle), cos = Math.cos(angle);
            boolean differs = sin != StrictMath.sin(angle) || cos != StrictMath.cos(angle);
            if (!differs && tries >= 3) continue;
            found++;
            out.append(String.format("[%sL, %sL, %sL] %b%n", Double.doubleToLongBits(angle), Double.doubleToLongBits(sin), Double.doubleToLongBits(cos), differs));
        }
        Files.writeString(Path.of(args[0]), out.toString());
    }
}
