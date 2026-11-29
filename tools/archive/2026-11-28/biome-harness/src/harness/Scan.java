package harness;
import com.github.xandergos.terraindiffusionmc.api.TerrainDiffusionApi;
import com.github.xandergos.terraindiffusionmc.pipeline.*;
import java.io.*;
public class Scan {
    public static void main(String[] a) throws Exception {
        LocalTerrainProvider.init(Long.parseLong(a[0]));
        int R = Integer.parseInt(a[1]), step = Integer.parseInt(a[2]);
        try (PrintWriter w = new PrintWriter(a[3])) {
            for (int x = -R; x <= R; x += step) for (int z = -R; z <= R; z += step) {
                float e = TerrainDiffusionApi.coarseElevationAt(x, z);
                if (!(e > 1500)) continue;
                var c = TerrainDiffusionApi.climateAt(x, z, e);
                w.printf("%d,%d,%.0f,%.2f,%.0f,%.3f%n", x, z, e, c.temperatureC(), c.precipitationMm(), BiomeClassifier.sampleRegionNoise(x, z));
            }
        }
        System.exit(0);
    }
}
