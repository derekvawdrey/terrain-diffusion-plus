package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import com.github.xandergos.terraindiffusionmc.pipeline.ExposureField;
import com.github.xandergos.terraindiffusionmc.pipeline.ExposureFieldAccess;
import java.nio.*; import java.nio.file.*;
/** Reclassify3 in.bin coarse.bin x0 z0 out.bin ... : classify with the exposure field built from the captured coarse map. */
public class Reclassify3 {
    public static void main(String[] a) throws Exception {
        int scale = Integer.getInteger("td.scale", 3);
        for (int k = 0; k + 4 < a.length; k += 5) {
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(a[k]))).order(ByteOrder.LITTLE_ENDIAN);
            int W = b.getInt(), H = b.getInt(), C = b.getInt(); int n = W * H;
            float[] elev = new float[n]; for (int i = 0; i < n; i++) elev[i] = b.getFloat();
            float[] clim = new float[4 * n]; for (int i = 0; i < 4 * n; i++) clim[i] = b.getFloat();
            ByteBuffer cb = ByteBuffer.wrap(Files.readAllBytes(Path.of(a[k + 1]))).order(ByteOrder.LITTLE_ENDIAN);
            int ci0 = cb.getInt(), cj0 = cb.getInt(), cH = cb.getInt(), cW = cb.getInt();
            float[] ce = new float[cH * cW]; for (int i = 0; i < ce.length; i++) ce[i] = cb.getFloat();
            ExposureField field = ExposureField.fromCoarseElevation(ce, cH, cW, ci0, cj0, 256f * scale, 256f * 30f);
            int x0 = Integer.parseInt(a[k + 2]), z0 = Integer.parseInt(a[k + 3]);
            int B = BiomeClassifier.SLOPE_INPUT_BORDER, PW = W + 2 * B, PH = H + 2 * B;
            float[] pad = new float[PW * PH];
            for (int r = 0; r < PH; r++) { int sr = Math.max(0, Math.min(H - 1, r - B));
                for (int c = 0; c < PW; c++) { int sc = Math.max(0, Math.min(W - 1, c - B)); pad[r * PW + c] = elev[sr * W + sc]; } }
            float px = 30f / scale;
            short[] out = BiomeClassifier.classify(elev, clim, z0, x0, pad, H, W, px, field);
            int rep = Integer.getInteger("td.repeat", 0);
            if (rep > 0) {
                long best = Long.MAX_VALUE, bestNull = Long.MAX_VALUE;
                for (int k2 = 0; k2 < rep; k2++) {
                    long t0 = System.nanoTime(); BiomeClassifier.classify(elev, clim, z0, x0, pad, H, W, px, field);
                    best = Math.min(best, System.nanoTime() - t0);
                }
                System.out.printf("TIME %s classify min of %d: %.1f ms%n", a[k], rep, best / 1e6);
            }
            if (Boolean.getBoolean("td.dumpExposure")) {
                // exposure plane for maps: classify's own plane is private; recompute through the public pieces
                ByteBuffer eo = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
                float[] ex = ExposureFieldAccess.plane(field, elev, pad, z0, x0, H, W, px);
                for (int i = 0; i < n; i++) eo.putFloat(ex == null ? 0f : ex[i]);
                Files.write(Path.of(a[k + 4] + ".exposure"), eo.array());
            }
            ByteBuffer o = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (short v : out) o.putShort(v);
            Files.write(Path.of(a[k + 4]), o.array());
            System.out.println("wrote " + a[k + 4] + " fallbacks=" + BiomeClassifier.describeRuleFallbacks());
        }
        System.exit(0);
    }
}
