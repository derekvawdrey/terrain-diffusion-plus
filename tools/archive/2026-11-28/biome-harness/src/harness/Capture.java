package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.LocalTerrainProvider;
import java.nio.*; import java.nio.file.*;
/** Capture x0 z0 size seed out.bin : real elevation (adjusted), climate(4 ch), in-game biomes, water mask. */
public class Capture {
    public static void main(String[] a) throws Exception {
        int x0 = Integer.parseInt(a[0]), z0 = Integer.parseInt(a[1]), size = Integer.parseInt(a[2]);
        long seed = Long.parseLong(a[3]);
        LocalTerrainProvider.init(seed);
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
        Files.write(Path.of(a[4]), b.array());
        System.exit(0);
    }
}
