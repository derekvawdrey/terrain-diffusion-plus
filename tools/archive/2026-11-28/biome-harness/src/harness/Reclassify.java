package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import java.nio.*; import java.nio.file.*;
/** Reclassify in.bin x0 z0 pixelSizeM out.bin -- runs BiomeClassifier.classify with the catalog in ./config. */
public class Reclassify {
    public static void main(String[] a) throws Exception {
        for (int k = 0; k + 3 < a.length; k += 4) {
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(a[k]))).order(ByteOrder.LITTLE_ENDIAN);
            int W = b.getInt(), H = b.getInt(), C = b.getInt(); int n = W * H;
            float[] elev = new float[n]; for (int i = 0; i < n; i++) elev[i] = b.getFloat();
            float[] clim = new float[4 * n]; for (int i = 0; i < 4 * n; i++) clim[i] = b.getFloat();
            int x0 = Integer.parseInt(a[k + 1]), z0 = Integer.parseInt(a[k + 2]);
            int B = BiomeClassifier.SLOPE_INPUT_BORDER;
            int PW = W + 2 * B, PH = H + 2 * B;
            float[] pad = new float[PW * PH];
            for (int r = 0; r < PH; r++) { int sr = Math.max(0, Math.min(H - 1, r - B));
                for (int c = 0; c < PW; c++) { int sc = Math.max(0, Math.min(W - 1, c - B)); pad[r * PW + c] = elev[sr * W + sc]; } }
            float px = 30f / Integer.getInteger("td.scale", 3);
            short[] out = BiomeClassifier.classify(elev, clim, z0, x0, pad, H, W, px);
            ByteBuffer o = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (short v : out) o.putShort(v);
            Files.write(Path.of(a[k + 3]), o.array());
            System.out.println("wrote " + a[k + 3] + " fallbacks=" + BiomeClassifier.describeRuleFallbacks());
        }
        System.exit(0);
    }
}
