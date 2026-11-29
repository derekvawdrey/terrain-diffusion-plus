package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import java.nio.*; import java.nio.file.*;
/** Capture x0 z0 size seed out.bin : real elevation (adjusted), climate(4 ch), in-game biomes, water mask. */
public class Capture {
    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]); int size = Integer.parseInt(a[1]); String dir = a[2];
        LocalTerrainProvider.init(seed);
        for (int k = 3; k + 1 < a.length; k += 2) {
        int x0 = Integer.parseInt(a[k]), z0 = Integer.parseInt(a[k + 1]);
        long t = System.nanoTime();
        LocalTerrainProvider.RiverTerrainData d = LocalTerrainProvider.getRiverTerrainData(z0, x0, z0 + size, x0 + size, true);
        System.out.printf("captured %dx%d in %d ms%n", d.width, d.height, (System.nanoTime() - t) / 1000000);
        int n = d.width * d.height;
        int ch = d.climate.length / n;
        ByteBuffer b = ByteBuffer.allocate(12 + n * 4 * (1 + 4) + n * 2 + n).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(d.width).putInt(d.height).putInt(4);
        for (float v : d.elevation) b.putFloat(v);
        for (int c = 0; c < 4; c++) for (int i = 0; i < n; i++) b.putFloat(c < ch ? d.climate[c * n + i] : 0f);
        for (short v : d.biomeIndexes) b.putShort(v);
        b.put(d.waterMask);
        Files.write(Path.of(dir, "cap-" + x0 + "-" + z0 + ".bin"), b.array());
        // coarse elevation (m) round the tile, 6 cells of margin, for the exposure field
        int cell = 256 * Integer.getInteger("td.scale", 3);
        int ci0 = Math.floorDiv(z0, cell) - 6, cj0 = Math.floorDiv(x0, cell) - 6;
        int ci1 = Math.floorDiv(z0 + size - 1, cell) + 7, cj1 = Math.floorDiv(x0 + size - 1, cell) + 7;
        com.github.xandergos.terraindiffusionmc.infinitetensor.FloatTensor sl = LocalTerrainProvider.getPipelineCoarse(ci0, cj0, ci1, cj1);
        int cH = ci1 - ci0, cW = cj1 - cj0, pl = cH * cW;
        ByteBuffer cb = ByteBuffer.allocate(16 + pl * 4).order(ByteOrder.LITTLE_ENDIAN);
        cb.putInt(ci0).putInt(cj0).putInt(cH).putInt(cW);
        for (int i = 0; i < pl; i++) { float w = sl.data[6 * pl + i]; float v = w > 1e-6f ? sl.data[i] / w : 0f; cb.putFloat(Math.signum(v) * v * v); }
        Files.write(Path.of(dir, "coarse-" + x0 + "-" + z0 + ".bin"), cb.array());
        }
        System.exit(0);
    }
}
