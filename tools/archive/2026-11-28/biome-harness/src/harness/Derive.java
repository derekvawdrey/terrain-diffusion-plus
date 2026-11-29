package harness;
import com.github.xandergos.terraindiffusionmc.pipeline.BiomeClassifier;
import com.github.xandergos.terraindiffusionmc.biome.*;
import java.nio.*; import java.nio.file.*; import java.lang.reflect.*;
/** Derive in.bin x0 z0 step out.bin : per sampled pixel the rule variables (16 floats). */
public class Derive {
    public static void main(String[] a) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Path.of(a[0]))).order(ByteOrder.LITTLE_ENDIAN);
        int W = b.getInt(), H = b.getInt(), C = b.getInt(); int n = W * H;
        float[] elev = new float[n]; for (int i = 0; i < n; i++) elev[i] = b.getFloat();
        float[] clim = new float[4 * n]; for (int i = 0; i < 4 * n; i++) clim[i] = b.getFloat();
        int x0 = Integer.parseInt(a[1]), z0 = Integer.parseInt(a[2]), step = Integer.parseInt(a[3]);
        int B = BiomeClassifier.SLOPE_INPUT_BORDER; int PW = W + 2 * B, PH = H + 2 * B;
        float[] pad = new float[PW * PH];
        for (int r = 0; r < PH; r++) { int sr = Math.max(0, Math.min(H - 1, r - B));
            for (int c = 0; c < PW; c++) { int sc = Math.max(0, Math.min(W - 1, c - B)); pad[r * PW + c] = elev[sr * W + sc]; } }
        Method m = BiomeClassifier.class.getDeclaredMethod("landformAndRawSlope", float[].class, int.class, int.class, float.class);
        m.setAccessible(true);
        float[][] sl = (float[][]) m.invoke(null, pad, H, W, 30f / Integer.getInteger("td.scale", 3));
        int sw = W / step, sh = H / step, F = 17;
        ByteBuffer o = ByteBuffer.allocate(12 + sw * sh * F * 4).order(ByteOrder.LITTLE_ENDIAN);
        o.putInt(sw).putInt(sh).putInt(F);
        for (int r = 0; r < sh; r++) for (int c = 0; c < sw; c++) {
            int rr = r * step + step / 2, cc = c * step + step / 2, i = rr * W + cc;
            BiomeClassifier.CoarseProbe p = BiomeClassifier.probeCoarsePixel(elev[i], clim[i], clim[n + i], clim[2 * n + i], clim[3 * n + i], sl[0][i], x0 + cc, z0 + rr);
            TerrainClimateSample s = p.sample(); TerrainBiomeNoiseSample q = p.noise();
            float[] v = {s.elevationM(), s.temperatureC(), s.precipitationMm(), s.moisture(), s.treeCoverage(), s.slope(),
                s.snowy() ? 1 : 0, s.bareSlope() ? 1 : 0, s.growingSeasonDays(), q.regionNoise(), q.variantNoise(), q.cherryNoise(), q.paleNoise(), q.clearingNoise(), q.flowerNoise(), p.winner(), s.temperatureSeasonality()};
            for (float f : v) o.putFloat(f);
        }
        Files.write(Path.of(a[4]), o.array());
        System.exit(0);
    }
}
