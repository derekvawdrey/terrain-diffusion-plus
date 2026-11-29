package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import com.github.xandergos.terraindiffusionmc.hydrology.HydrologyProvider;
import java.nio.*; import java.nio.file.*;
/** Probe seed scale tileSize halo outDir x z [x z ...] : generate tiles (core origin x,z), print timings and
 *  separate elevation / water / biome checksums, dump elevation, biome, water surface (i16) and water mask (u8). */
public class Probe {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]); int scale = Integer.parseInt(a[1]), size = Integer.parseInt(a[2]), halo = Integer.parseInt(a[3]);
        Path out = Path.of(a[4]); Files.createDirectories(out);
        LocalTerrainProvider.init(seed);
        LocalTerrainProvider p = LocalTerrainProvider.getInstance();
        for (int k = 5; k + 1 < a.length; k += 2) {
            int x = Integer.parseInt(a[k]), z = Integer.parseInt(a[k + 1]);
            long t = System.nanoTime();
            HydrologyProvider.HydrologyTile tile = p.generateHydrologyTileUncached(z, x, size, halo, scale, false);
            long ms = (System.nanoTime() - t) / 1000000;
            long he = 1125899906842597L, hw = 1125899906842597L, hb = 1125899906842597L;
            for (short v : tile.adjustedElevation) he = he * 31 + v;
            for (byte v : tile.waterMask) hw = hw * 31 + v;
            for (short v : tile.waterSurface) hw = hw * 31 + v;
            for (short v : tile.biomeIndexes) hb = hb * 31 + v;
            System.out.printf("PROBE %d %d size %d: %d ms elev=%016x water=%016x biome=%016x fallbacks=%s%n", x, z, size, ms, he, hw, hb,
                    BiomeClassifier.describeRuleFallbacks());
            int n = tile.width * tile.height;
            ByteBuffer b = ByteBuffer.allocate(8 + n * 7).order(ByteOrder.LITTLE_ENDIAN);
            b.putInt(tile.width).putInt(tile.height);
            for (short v : tile.adjustedElevation) b.putShort(v);
            for (short v : tile.biomeIndexes) b.putShort(v);
            for (short v : tile.waterSurface) b.putShort(v);
            b.put(tile.waterMask);
            Files.write(out.resolve("tile-" + x + "-" + z + ".bin"), b.array());
        }
        System.exit(0);
    }
}
