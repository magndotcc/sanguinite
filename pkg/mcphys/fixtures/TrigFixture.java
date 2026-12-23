package mcphysfixtures;

import java.io.*;
import java.nio.file.*;
import java.util.function.*;

/** `Math.sin` and `Math.cos` of this JVM (x86-64), which differ from `StrictMath` in the last bit. */
public final class TrigFixture {
    public static void main(String[] args) throws Exception {
        Support.Rng r = new Support.Rng(99);
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "trig.jsonl")) {
            for (int c = 0; c < 100; c++) {
                ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
                DataOutputStream i = new DataOutputStream(in), o = new DataOutputStream(out);
                for (int k = 0; k < 1000; k++) {
                    double reach = new double[]{1.6, 6.4, 100, 90000, 1e-6, 1e-9}[c % 6];
                    double x = c % 2 == 0 ? (float) r.range(-reach, reach) : r.range(-reach, reach);
                    if (k < 129 && c == 0) x = (k - 64) * Math.PI / 32;
                    if (k == 200) x = -0.0;
                    // Where the whole turns have to be taken off with many digits of pi.
                    if (c >= 60) x = switch (c % 4) { case 0 -> r.range(-1e6, 1e6); case 1 -> Double.longBitsToDouble(r.next()); case 2 -> (r.chance(0.5) ? -1 : 1) * Math.exp(r.range(11, 700)); default -> Math.rint(r.range(-1e7, 1e7)) * Math.PI / 4; };
                    if (c == 60 && k < 8) x = new double[]{90112, -90112, Math.nextDown(90112.0), 1 / 0.0, -1 / 0.0, 0 / 0.0, Double.MAX_VALUE, 6381956970095103.0 * 0x1p797}[k];
                    i.writeDouble(x); o.writeDouble(Math.sin(x)); o.writeDouble(Math.cos(x));
                }
                w.line("t" + c, in, out);
            }
        }
        double[] odd = {0, -0.0, 1, -1, 2, -2, 3, -3, .5, -.5, 1.5, -1.5, Double.MIN_VALUE, -Double.MIN_VALUE, 1e-310, -3e-320, Double.MIN_NORMAL, Double.MAX_VALUE, -Double.MAX_VALUE,
            1 / 0.0, -1 / 0.0, 0 / 0.0, 1e300, 1e-300, -1e300, 0x1p52, 0x1p53, 0x1p53 + 2, -(0x1p52 + 1), 4503599627370495.5, 1074, -1074, 1075, -1075, 1023, 1024, -1022,
            0.9999999999999999, 1.0000000000000002, -0.9999999999999999, 17, 1e17, -1e17, 0.96875, 1.0625, 0.997, 4096, 4095.5, -4096, 1 / 3.0, 2.4, 0.4166666666666667};
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "power.jsonl")) {
            for (int c = 0; c < 200; c++) {
                ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
                DataOutputStream i = new DataOutputStream(in), o = new DataOutputStream(out);
                for (int k = 0; k < 1000; k++) {
                    double x, y;
                    int special = c * 1000 + k;
                    if (special < odd.length * odd.length) { x = odd[special / odd.length]; y = odd[special % odd.length]; }
                    else switch (c % 8) {
                        case 0 -> { x = r.unit(); y = r.range(-4, 4); }
                        case 1 -> { x = (float) r.range(0, 100); y = (float) r.range(-3, 3); }
                        case 2 -> { x = Double.longBitsToDouble(r.next()); y = r.range(-5, 5); }
                        case 3 -> { x = r.range(0, 3); y = Double.longBitsToDouble(r.next()); }
                        case 4 -> { x = r.range(0.96, 1.07); y = r.below(100000) - 50000; }
                        case 5 -> { x = r.range(-20, 20); y = r.below(700) - 350; }
                        case 6 -> { x = r.range(0, 1); y = r.pick(new Double[]{2.4, 1 / 2.4, 0.25, 1.5, 4 / 3.0, 2 / 3.0, 3.0, 4.0, 5.0, 2.0, 0.5}); }
                        // By the largest and the smallest numbers there are.
                        default -> { x = Math.exp(r.range(-3, 3)) * (r.chance(0.2) ? -1 : 1); y = (r.below(2) * 2 - 1 + r.range(-0.06, 0.06)) * 745 / Math.abs(Math.log(Math.abs(x))); if (x < 0) y = Math.rint(y); }
                    }
                    i.writeDouble(x); i.writeDouble(y); o.writeDouble(Math.pow(x, y)); o.writeDouble(Math.log(x));
                }
                w.line("p" + c, in, out);
            }
        }
        // The other functions the JVM has its own code for, everywhere and close to where they change their way.
        DoubleUnaryOperator[] own = {Math::tan, Math::exp, Math::log10, Math::cbrt, Math::tanh};
        double[][] turns = {{0x1p-55, 0x1p-29, 0x1p-5, 0x1.9p13, Math.PI / 2, Math.PI, Math.PI / 32}, {0x1p-54, 709.782712893384, -708.396418532264, -745.1332191019411, -744.4, 1024, -1024},
            {1, 2, 10, 0.1, Double.MIN_NORMAL, 1000, 0x1p-1060}, {1, 8, 0.125, Double.MIN_NORMAL, 0x1p-1060, 27, 2}, {0x1p-64, 0x1p-4, 32, 22, 1, 0.5, 0x1p-20}};
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "jvm.jsonl")) {
            for (int f = 0; f < own.length; f++) for (int part = 0; part < 40; part++) {
                ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
                DataOutputStream i = new DataOutputStream(in), o = new DataOutputStream(out);
                i.writeByte(f);
                for (int k = 0; k < 1000; k++) {
                    double x = part == 0 && k < odd.length ? odd[k] : k % 4 == 0 ? r.pick(new Double[]{1.0, -1.0}) * turns[f][r.below(7)] * (1 + r.range(-1, 1) * Math.exp(r.range(-36, -1))) : k % 4 == 1 ? r.range(-7, 7) : any(r);
                    if (f == 2 && x < 0 && k % 16 != 0) x = -x;
                    i.writeDouble(x); o.writeDouble(own[f].applyAsDouble(x));
                }
                w.line("j" + f + "." + part, in, out);
            }
        }
        DoubleUnaryOperator[] one = {StrictMath::sin, StrictMath::cos, StrictMath::tan, StrictMath::asin, StrictMath::acos, StrictMath::atan, StrictMath::cbrt, StrictMath::exp, StrictMath::expm1,
            StrictMath::log, StrictMath::log10, StrictMath::log1p, StrictMath::sinh, StrictMath::cosh, StrictMath::tanh};
        DoubleBinaryOperator[] two = {StrictMath::pow, StrictMath::hypot, StrictMath::atan2};
        try (Support.Out w = new Support.Out(Paths.get(args[0]), "strict.jsonl")) {
            for (int f = 0; f < 18; f++) for (int part = 0; part < (f < 15 ? 5 : 15); part++) {
                ByteArrayOutputStream in = new ByteArrayOutputStream(), out = new ByteArrayOutputStream();
                DataOutputStream i = new DataOutputStream(in), o = new DataOutputStream(out);
                i.writeByte(f);
                for (int k = 0; k < 1000; k++) {
                    double x = part == 0 && k < odd.length ? odd[k] : any(r), y = any(r);
                    if (f >= 15) {
                        int special = part * 1000 + k;
                        if (special < odd.length * odd.length) { x = odd[special / odd.length]; y = odd[special % odd.length]; }
                        else if (f == 15 && k % 3 == 0) { x = 1 + r.range(-1, 1) * Math.exp(r.range(-25, -1)); y = r.range(-700, 700) / Math.log(x); }
                        else if (f == 15 && k % 3 == 1) { x = r.range(-9, 9); y = r.below(400) - 200; }
                    }
                    i.writeDouble(x);
                    if (f >= 15) i.writeDouble(y);
                    o.writeDouble(f < 15 ? one[f].applyAsDouble(x) : two[f - 15].applyAsDouble(x, y));
                }
                w.line("s" + f + "." + part, in, out);
            }
        }
    }
    static double any(Support.Rng r) {
        return switch (r.below(7)) {
            case 0 -> r.range(-1, 1);
            case 1 -> r.range(-20, 20);
            case 2 -> r.range(-800, 800);
            case 3 -> Double.longBitsToDouble(r.next());
            case 4 -> r.range(-1, 1) * Math.exp(r.range(-60, 0));
            case 5 -> r.range(-1e6, 1e6);
            default -> (r.chance(0.5) ? 1 : -1) * Math.exp(r.range(-745, 709));
        };
    }
}
