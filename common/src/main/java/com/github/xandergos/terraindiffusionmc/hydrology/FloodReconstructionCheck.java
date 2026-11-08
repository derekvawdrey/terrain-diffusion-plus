package com.github.xandergos.terraindiffusionmc.hydrology;

import com.github.xandergos.terraindiffusionmc.pipeline.FastNoiseLite;

import java.util.Random;

/**
 * Checks {@link FloodReconstruction} against {@link FluvialRiverNetwork#runPriorityFloodFast}
 * array for array -- filled surface bits, downstream links and the full pop order -- on terrain
 * built to stress the parts that can go wrong: exact ties (elevations quantised to 1 m, 10 m
 * and 100 m, so most cells sit on shared levels), large flat lakes, sub-sea-level inland pits,
 * signed zeros, and narrow and odd-shaped grids. Exits non-zero on the first mismatch.
 */
public final class FloodReconstructionCheck {

    private FloodReconstructionCheck() {
    }

    /** Null when identical, otherwise a description of the first difference. */
    static String compare(FluvialRiverNetwork.PriorityFlood expected, FluvialRiverNetwork.PriorityFlood actual) {
        float[] fe = expected.filledSurface(), fa = actual.filledSurface();
        int n = fe.length;
        for (int i = 0; i < n; i++) {
            if (Float.floatToRawIntBits(fe[i]) != Float.floatToRawIntBits(fa[i])) {
                return "filled[" + i + "] " + fe[i] + " vs " + fa[i];
            }
        }
        int[] de = expected.downstream(), da = actual.downstream();
        for (int i = 0; i < n; i++) {
            if (de[i] != da[i]) return "downstream[" + i + "] " + de[i] + " vs " + da[i];
        }
        if (expected.orderSize() != actual.orderSize()) {
            return "orderSize " + expected.orderSize() + " vs " + actual.orderSize();
        }
        int[] oe = expected.order(), oa = actual.order();
        for (int i = 0; i < expected.orderSize(); i++) {
            if (oe[i] != oa[i]) return "order[" + i + "] " + oe[i] + " vs " + oa[i];
        }
        return null;
    }

    public static void main(String[] args) {
        int[][] shapes = {{3, 3}, {7, 50}, {50, 7}, {64, 64}, {129, 257}, {500, 500}, {1153, 1153}, {2304, 2304}};
        float[] quanta = {0f, 1f, 10f, 100f};
        int cases = 0;
        long seqNanos = 0, recNanos = 0;
        for (int[] shape : shapes) {
            for (float q : quanta) {
                for (long seed = 1; seed <= 2; seed++) {
                    float[] elevation = terrain(shape[0], shape[1], seed, q);
                    long t0 = System.nanoTime();
                    FluvialRiverNetwork.PriorityFlood expected =
                            FluvialRiverNetwork.runPriorityFloodFast(elevation, shape[0], shape[1]);
                    long t1 = System.nanoTime();
                    FluvialRiverNetwork.PriorityFlood actual =
                            FloodReconstruction.run(elevation, shape[0], shape[1], 0.0f);
                    long t2 = System.nanoTime();
                    if (shape[0] * shape[1] >= 1_000_000) {
                        seqNanos += t1 - t0;
                        recNanos += t2 - t1;
                    }
                    String difference = compare(expected, actual);
                    cases++;
                    if (difference != null) {
                        System.out.printf("MISMATCH %dx%d quantum=%s seed=%d: %s%n", shape[0], shape[1], q, seed, difference);
                        System.exit(1);
                    }
                }
            }
        }
        System.out.printf("%d cases identical; large grids: sequential %d ms, reconstruction %d ms%n",
                cases, seqNanos / 1_000_000, recNanos / 1_000_000);
        System.out.println("ALL CHECKS PASSED");
    }

    private static float[] terrain(int height, int width, long seed, float quantum) {
        FastNoiseLite noise = new FastNoiseLite((int) seed);
        noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2);
        noise.SetFractalType(FastNoiseLite.FractalType.FBm);
        noise.SetFractalOctaves(5);
        noise.SetFrequency(0.004f);
        Random random = new Random(seed);
        float[] e = new float[height * width];
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                float v = noise.GetNoise(c, r) * 900f + 250f;
                e[r * width + c] = v;
            }
        }
        // Flat plateaus and basins: exactly equal values over areas.
        for (int k = 0; k < 6; k++) {
            int r0 = random.nextInt(height), c0 = random.nextInt(width);
            int rr = 1 + random.nextInt(Math.max(1, height / 6)), cc = 1 + random.nextInt(Math.max(1, width / 6));
            float level = e[r0 * width + c0];
            for (int r = r0; r < Math.min(height, r0 + rr); r++)
                for (int c = c0; c < Math.min(width, c0 + cc); c++) e[r * width + c] = level;
        }
        // Inland sub-sea pits (seeds in the interior) and signed zeros.
        for (int k = 0; k < 4; k++) {
            int i = random.nextInt(height * width);
            e[i] = -5f - random.nextInt(20);
        }
        for (int k = 0; k < Math.min(50, height * width / 4); k++) {
            e[random.nextInt(height * width)] = random.nextBoolean() ? 0.0f : -0.0f;
        }
        if (quantum > 0f) {
            for (int i = 0; i < e.length; i++) {
                if (e[i] != 0f) e[i] = Math.round(e[i] / quantum) * quantum;
            }
        }
        return e;
    }
}
