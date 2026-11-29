import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
public class BeltProbe {
    public static void main(String[] a) {
        // coverage of the region field, and belt weight with old (0.20/0.35) and new (0.02/0.15) bounds
        int n = 0, oldFull = 0, oldPart = 0, newFull = 0, newPart = 0;
        for (int x = -200000; x < 200000; x += 997) for (int z = -200000; z < 200000; z += 991) {
            float v = BiomeClassifier.sampleRegionNoise(x, z); n++;
            if (v > 0.35f) oldFull++; if (v > 0.20f) oldPart++; if (v > 0.15f) newFull++; if (v > 0.02f) newPart++;
        }
        System.out.printf("samples %d: old partial %.1f%% full %.1f%%; new partial %.1f%% full %.1f%%%n", n, 100.0*oldPart/n, 100.0*oldFull/n, 100.0*newPart/n, 100.0*newFull/n);
        int[][] pts = {{3660,7950},{22660,13950},{23660,17950},{22660,16950},{2660,10950},{3660,10950}};
        for (int[] p : pts) System.out.printf("  %d,%d region %.3f%n", p[0], p[1], BiomeClassifier.sampleRegionNoise(p[0], p[1]));
        // nearest full-belt points to the test area
        for (int r = 2000; r <= 40000; r += 2000) {
            for (int k = 0; k < 16; k++) {
                double t = k * Math.PI / 8; int x = 3660 + (int)(r*Math.cos(t)), z = 7950 + (int)(r*Math.sin(t));
                if (BiomeClassifier.sampleRegionNoise(x, z) > 0.2f) { System.out.printf("  full belt near test area at %d,%d (r=%d, region %.2f)%n", x, z, r, BiomeClassifier.sampleRegionNoise(x,z)); return; }
            }
        }
    }
}
