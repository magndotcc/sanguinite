package mcentityfixtures;

import java.lang.instrument.Instrumentation;

/** Both changes a recording needs to repeat. */
public final class BrainAgent {
    public static void premain(String args, Instrumentation i) {
        i.addTransformer(new SeedAgent());
        i.addTransformer(new OrderAgent());
    }
}
