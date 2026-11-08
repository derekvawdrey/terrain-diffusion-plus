package com.github.xandergos.terraindiffusionmc.pipeline;

import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.hydrology.HydrologyParallel;
import com.github.xandergos.terraindiffusionmc.infinitetensor.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Java port of terrain_diffusion/inference/world_pipeline.py WorldPipeline.
 *
 * <p>Three stages: coarse (20-step DPM-Solver++), latent (2 flow-matching steps),
 * decoder (1 flow-matching step).  All pixel coordinates are native-resolution space.
 */
public final class WorldPipeline implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(WorldPipeline.class);

    static final int LATENT_COMPRESSION = WorldPipelineModelConfig.latentCompression();
    static final float SIGMA_DATA = EDMScheduler.SIGMA_DATA;

    static final int COARSE_TILE_SIZE   = 64;
    static final int COARSE_TILE_STRIDE = 48;
    static final int LATENT_TILE_SIZE   = 64;
    static final int DECODER_TILE_SIZE  = 256;

    /**
     * Latent pixels covered by one coarse cell. The coarse stage is defined at one pixel per
     * 32 latent pixels ({@code 32 * LATENT_COMPRESSION} native pixels, the stride used by
     * {@link #computeClimate}), and the latent stage's conditioning window walks the coarse
     * tensor in whole cells, so every latent window geometry has to be a multiple of this.
     */
    static final int LATENT_PX_PER_COARSE_CELL = 32;

    /**
     * Window strides for the two expensive stages. The default overlap generates each latent
     * pixel four times and each decoder pixel about twice, and blends the copies; the reduced
     * setting trades some of that blending margin for less inference. See
     * {@link TerrainDiffusionConfig#windowOverlap()} -- the choice changes generated terrain, so
     * it is read once here and belongs to a world for its lifetime.
     *
     * <p>Only the decoder stride is configurable. A latent tile is addressed by window index and
     * its coarse conditioning window advances by whole coarse cells per index (see
     * {@link #buildLatentStage()}), so a latent stride that is not a multiple of
     * {@link #LATENT_PX_PER_COARSE_CELL} slides the conditioning away from the terrain it
     * describes, cumulatively with distance from the origin. 48 did exactly that: half a coarse
     * cell (3.8 km at scale 1) per tile index, so far-out terrain was conditioned on an entirely
     * different part of the coarse map. The only other legal value is 64, which removes latent
     * blending altogether.
     */
    static final int LATENT_TILE_STRIDE = 32;
    static final int DECODER_TILE_STRIDE;
    static {
        boolean reduced = TerrainDiffusionConfig.windowOverlap() == TerrainDiffusionConfig.WindowOverlap.REDUCED;
        DECODER_TILE_STRIDE = reduced ? 224 : 192;
    }

    static final float[] MODEL_MEANS = WorldPipelineModelConfig.coarseMeans();
    static final float[] MODEL_STDS = WorldPipelineModelConfig.coarseStds();

    static final float[] COND_MEANS = {14.99f, 11.65f, 15.87f, 619.26f, 833.12f, 69.40f, 0.66f};
    static final float[] COND_STDS  = {21.72f, 21.78f, 10.40f, 452.29f, 738.09f, 34.59f, 0.47f};

    static final float LOWFREQ_MEAN  = -31.4f;
    static final float LOWFREQ_STD   = 38.6f;
    static final float RESIDUAL_MEAN = WorldPipelineModelConfig.residualMean();
    static final float RESIDUAL_STD  = WorldPipelineModelConfig.residualStd();

    static final float[] COND_SNR  = WorldPipelineModelConfig.conditioningSnr();
    static final int COARSE_POOLING = WorldPipelineModelConfig.coarsePooling();
    static final float[] COND_VALS;  // log(COND_SNR / 8)
    static {
        if (COARSE_POOLING != 1) {
            throw new IllegalStateException("coarse_pooling=" + COARSE_POOLING + " is not supported in the Java pipeline yet");
        }
        COND_VALS = new float[COND_SNR.length];
        for (int i = 0; i < COND_SNR.length; i++) COND_VALS[i] = (float) Math.log(COND_SNR[i] / 8.0);
    }

    // mp_concat scales for 6 tensors of sizes [16, 16, 4, 16, 5, 1] → 58 total
    static final int[] COND_DIMS = {16, 16, 4, 16, 5, 1};
    static final float[] MP_CONCAT_SCALES;
    static final float[] HISTOGRAM_RAW;
    static {
        int sumN = 0; for (int n : COND_DIMS) sumN += n;
        int k = COND_DIMS.length;
        float C = (float) Math.sqrt((double) sumN * k);
        MP_CONCAT_SCALES = new float[k];
        for (int i = 0; i < k; i++) MP_CONCAT_SCALES[i] = C / (float) Math.sqrt(COND_DIMS[i]) / k;
        float[] configuredHistogramRaw = WorldPipelineModelConfig.histogramRaw();
        HISTOGRAM_RAW = configuredHistogramRaw != null ? configuredHistogramRaw : new float[]{0f, 0f, 0f, 0f, 0f};
    }

    private final OnnxModel coarseModel;
    private final OnnxModel baseModel;
    private final OnnxModel decoderModel;
    private final boolean ownModels;
    private volatile SyntheticMapFactory syntheticMapFactory;
    private volatile long seed;

    private final MemoryTileStore tileStore;
    private final long cacheLimitBytes = TerrainDiffusionConfig.pipelineTensorCacheMaxBytes();

    final InfiniteTensor coarse;
    final InfiniteTensor latents;
    final InfiniteTensor residual;

    /**
     * Uses shared models from PipelineModels (e.g. from mod init).
     * Does not close models on close(). Seed is 64-bit (Python: {@code seed & 0xFFFFFFFFFFFFFFFF}).
     */
    public WorldPipeline(long seed, PipelineModels models) {
        this.seed = seed & 0xFFFFFFFFFFFFFFFFL;
        this.coarseModel = models.getCoarseModel();
        this.baseModel = models.getBaseModel();
        this.decoderModel = models.getDecoderModel();
        this.ownModels = false;
        this.syntheticMapFactory = new SyntheticMapFactory(this.seed);
        this.tileStore = new MemoryTileStore();
        this.coarse = buildCoarseStage();
        this.latents = buildLatentStage();
        this.residual = buildDecoderStage();
    }

    /** Loads its own models (e.g. for tests). Caller must close. */
    public WorldPipeline(long seed) {
        this.seed = seed & 0xFFFFFFFFFFFFFFFFL;
        ModelAssetManager.ensureAssetsReady();
        this.coarseModel = new OnnxModel(ModelAssetManager.resolveAssetPath("coarse_model.onnx"), "coarse");
        this.baseModel = new OnnxModel(ModelAssetManager.resolveAssetPath("base_model.onnx"), "base");
        this.decoderModel = new OnnxModel(ModelAssetManager.resolveAssetPath("decoder_model.onnx"), "decoder");
        this.ownModels = true;
        this.syntheticMapFactory = new SyntheticMapFactory(this.seed);
        this.tileStore = new MemoryTileStore();
        this.coarse = buildCoarseStage();
        this.latents = buildLatentStage();
        this.residual = buildDecoderStage();
    }

    /** Lightweight seed change (Python change_seed): update seed and synthetic map, clear tile caches. Models stay loaded. */
    public void setSeed(long newSeed) {
        long s = newSeed & 0xFFFFFFFFFFFFFFFFL;
        if (s == this.seed) return;
        this.seed = s;
        this.syntheticMapFactory = new SyntheticMapFactory(s);
        tileStore.clearAllCaches();
        GaussianNoisePatch.clearCache();
    }

    // =========================================================================
    // Coarse Stage
    // =========================================================================

    private InfiniteTensor buildCoarseStage() {
        int S = COARSE_TILE_SIZE, ST = COARSE_TILE_STRIDE;
        float[] ww = linearWeightWindow(S);
        TensorWindow outWin = new TensorWindow(new int[]{7, S, S}, new int[]{7, ST, ST});
        return tileStore.getOrCreate("base_coarse_map", new Integer[]{7, null, null},
                (wi, args) -> coarseTile(wi, ww), outWin,
                new InfiniteTensor[]{}, new TensorWindow[]{}, cacheLimitBytes);
    }

    private FloatTensor coarseTile(int[] wi, float[] ww) {
        int S = COARSE_TILE_SIZE, ST = COARSE_TILE_STRIDE;
        int i = wi[1], j = wi[2];
        int i1 = i * ST, j1 = j * ST;

        // Synthetic map conditioning: channels [elev_sqrt, temp, tempStd, precip, precipStd]
        // Python call: synthetic_map_factory(j1, i1, j2, i2)
        // Coordinates are intentionally swapped
        float[][][] syn = syntheticMapFactory.sample(j1, i1, j1 + S, i1 + S);

        // Modify temp channel (index 1): where <= 20, scale toward 20
        for (int r = 0; r < S; r++)
            for (int c = 0; c < S; c++) {
                float v = syn[1][r][c];
                if (v <= 20f) syn[1][r][c] = (v - 20f) * 1.25f + 20f;
            }

        // Normalize with MODEL_MEANS/STDS indices [0,2,3,4,5]
        int[] meanIdx = {0, 2, 3, 4, 5};
        float[] condImg = new float[5 * S * S];
        for (int ch = 0; ch < 5; ch++) {
            float mean = MODEL_MEANS[meanIdx[ch]], std = MODEL_STDS[meanIdx[ch]];
            for (int px = 0; px < S * S; px++)
                condImg[ch * S * S + px] = (syn[ch][px / S][px % S] - mean) / std;
        }

        // Conditioning noise: Gaussian noise (5, S, S)
        float[] condNoise = new float[5 * S * S];
        GaussianNoisePatch.generateInto(seed, i1, j1, S, S, 5, S, S, condNoise, 0);

        // cond_img_mixed = cos(t_cond) * normalized + sin(t_cond) * noise
        float[] condMixed = new float[5 * S * S];
        for (int ch = 0; ch < 5; ch++) {
            float cosT = (float) Math.cos(Math.atan(COND_SNR[ch]));
            float sinT = (float) Math.sin(Math.atan(COND_SNR[ch]));
            for (int px = 0; px < S * S; px++) {
                condMixed[ch * S * S + px] = cosT * condImg[ch * S * S + px]
                        + sinT * condNoise[ch * S * S + px];
            }
        }

        // Initial sample: (6, S, S) noise * sigma_max
        EDMScheduler sched = new EDMScheduler(20);
        float[] sample = new float[6 * S * S];
        GaussianNoisePatch.generateInto(seed + 1, i1, j1, S, S, 6, S, S, sample, 0);
        for (int k = 0; k < sample.length; k++) sample[k] *= sched.sigmas[0];

        // 20-step DPM-Solver++
        float[][] condInputs = new float[5][1];
        long[][] condShapes  = new long[5][1];
        for (int ci = 0; ci < 5; ci++) { condInputs[ci] = new float[]{COND_VALS[ci]}; condShapes[ci] = new long[]{1}; }

        LOG.debug("Coarse model called for chunk ({}, {}) tile pixels [{}, {}]-[{}, {}] (20 steps)", i, j, i1, j1, i1 + S, j1 + S);
        for (int step = 0; step < 20; step++) {
            float sigma  = sched.sigmas[step];
            float cnoise = EDMScheduler.trigflowPreconditionNoise(sigma);
            float[] scaledIn = EDMScheduler.preconditionInputs(sample, sigma);

            float[] xIn = new float[11 * S * S];
            System.arraycopy(scaledIn, 0, xIn, 0, 6 * S * S);
            System.arraycopy(condMixed, 0, xIn, 6 * S * S, 5 * S * S);

            float[] modelOut = coarseModel.runModel(
                    xIn, new long[]{1, 11, S, S}, new float[]{cnoise}, condInputs, condShapes);
            sample = sched.step(modelOut, sample);
        }

        // Denormalize: sample / sigma_data → raw, then * STDS + MEANS
        float[] out = new float[6 * S * S];
        for (int ch = 0; ch < 6; ch++)
            for (int px = 0; px < S * S; px++)
                out[ch * S * S + px] = (sample[ch * S * S + px] / SIGMA_DATA) * MODEL_STDS[ch] + MODEL_MEANS[ch];

        // ch1 = ch0 - ch1 (convert to p5)
        for (int px = 0; px < S * S; px++)
            out[S * S + px] = out[px] - out[S * S + px];

        // Output: (7, S, S) = [6 channels * weight | weight]
        FloatTensor result = new FloatTensor(new int[]{7, S, S});
        for (int ch = 0; ch < 6; ch++)
            for (int px = 0; px < S * S; px++)
                result.data[ch * S * S + px] = out[ch * S * S + px] * ww[px];
        System.arraycopy(ww, 0, result.data, 6 * S * S, S * S);
        return result;
    }

    // =========================================================================
    // Latent Stage
    // =========================================================================

    private InfiniteTensor buildLatentStage() {
        int S = LATENT_TILE_SIZE, ST = LATENT_TILE_STRIDE, cell = LATENT_PX_PER_COARSE_CELL;
        // A latent window is indexed, not located: InfiniteTensor feeds window index w to the
        // coarse dependency window as well, so the conditioning cells must advance in step with
        // the tile itself. The 4x4 window is centred on the tile's own two cells by offset -1.
        if (ST % cell != 0 || S != 2 * cell) {
            throw new IllegalStateException("Latent window geometry must be cell-aligned: size "
                    + S + " must be 2 * " + cell + " and stride " + ST + " a multiple of " + cell);
        }
        int coarseStride = ST / cell;
        TensorWindow outWin = new TensorWindow(new int[]{6, S, S}, new int[]{6, ST, ST});
        TensorWindow coarseWin = new TensorWindow(
                new int[]{7, 4, 4}, new int[]{7, coarseStride, coarseStride}, new int[]{0, -1, -1});
        float[] ww = linearWeightWindow(S);
        float tInit = (float) Math.atan(EDMScheduler.SIGMA_MAX / SIGMA_DATA);

        InfiniteTensor initLatent = tileStore.getOrCreateBatched(
                "init_latent_map", new Integer[]{6, null, null},
                (wis, args) -> latentBatch(wis, null, args.get(0), tInit, 5819, ww),
                outWin, new InfiniteTensor[]{coarse}, new TensorWindow[]{coarseWin},
                cacheLimitBytes, 4);

        float interT = (float) Math.atan(0.35f / SIGMA_DATA);
        return tileStore.getOrCreateBatched(
                "step_latent_map_0", new Integer[]{6, null, null},
                (wis, args) -> latentBatch(wis, args.get(0), args.get(1), interT, 5820, ww),
                outWin, new InfiniteTensor[]{initLatent, coarse}, new TensorWindow[]{outWin, coarseWin},
                cacheLimitBytes, 4);
    }

    private List<FloatTensor> latentBatch(List<int[]> wis, List<FloatTensor> prevSamples,
                                           List<FloatTensor> coarseSlices, float t,
                                           int seedOffset, float[] ww) {
        int S = LATENT_TILE_SIZE, ST = LATENT_TILE_STRIDE;
        int batch = wis.size();
        float cosT = (float) Math.cos(t), sinT = (float) Math.sin(t);

        // Intermediate storage: xT per batch element (needed for output step)
        float[][] xTArr = new float[batch][5 * S * S];

        float[] modelInBatch   = new float[batch * 5 * S * S];
        float[] condInputBatch = new float[batch * 58];

        for (int b = 0; b < batch; b++) {
            int[] ctx = wis.get(b);
            int i1 = ctx[1] * ST, j1 = ctx[2] * ST;

            // Build conditioning from coarse slice (7, 4, 4)
            float[] cond58 = buildLatentConditioning(coarseSlices.get(b));
            System.arraycopy(cond58, 0, condInputBatch, b * 58, 58);

            // Build sample (unnormalized prev output or zeros)
            float[] sample = new float[5 * S * S];
            if (prevSamples != null) {
                FloatTensor ps = prevSamples.get(b);
                for (int ch = 0; ch < 5; ch++)
                    for (int px = 0; px < S * S; px++) {
                        float w = ps.data[5 * S * S + px];
                        sample[ch * S * S + px] = (w > 1e-6f) ? ps.data[ch * S * S + px] / w * SIGMA_DATA : 0f;
                    }
            }

            // z = noise * sigma_data; x_t = cos(t)*sample + sin(t)*z
            float[] noise = new float[5 * S * S];
            GaussianNoisePatch.generateInto(seed + seedOffset, i1, j1, S, S, 5, S, S, noise, 0);
            float[] xT = new float[5 * S * S];
            for (int k = 0; k < 5 * S * S; k++) {
                float z = noise[k] * SIGMA_DATA;
                xT[k] = cosT * sample[k] + sinT * z;
            }
            xTArr[b] = xT;

            // model_in = xT / sigma_data
            for (int k = 0; k < 5 * S * S; k++)
                modelInBatch[b * 5 * S * S + k] = xT[k] / SIGMA_DATA;
        }

        String chunkList = wis.stream().map(w -> "(" + w[1] + "," + w[2] + ")").collect(Collectors.joining(", "));
        LOG.debug("Base model called for {} chunks: {}", batch, chunkList);

        float[] noiseLabels = new float[batch];
        for (int b = 0; b < batch; b++) noiseLabels[b] = t;

        float[] predBatch = baseModel.runModel(
                modelInBatch, new long[]{batch, 5, S, S},
                noiseLabels, new float[][]{condInputBatch}, new long[][]{{batch, 58}});

        // Build outputs: pred = -raw_model_out; sample = cos(t)*xT - sin(t)*sigma_data*pred
        List<FloatTensor> results = new ArrayList<>(batch);
        for (int b = 0; b < batch; b++) {
            float[] xT = xTArr[b];
            float[] newSample = new float[5 * S * S];
            for (int k = 0; k < 5 * S * S; k++) {
                float pred = -predBatch[b * 5 * S * S + k];  // base model output is negated
                newSample[k] = (cosT * xT[k] - sinT * SIGMA_DATA * pred) / SIGMA_DATA;
            }

            FloatTensor out = new FloatTensor(new int[]{6, S, S});
            for (int ch = 0; ch < 5; ch++)
                for (int px = 0; px < S * S; px++)
                    out.data[ch * S * S + px] = newSample[ch * S * S + px] * ww[px];
            System.arraycopy(ww, 0, out.data, 5 * S * S, S * S);
            results.add(out);
        }
        return results;
    }

    /** Build 58-dim conditioning vector from a (7,4,4) coarse tile slice. */
    private float[] buildLatentConditioning(FloatTensor coarseSlice) {
        int N = 4 * 4;
        // Unnormalize: cond[:-1] / cond[-1] for each pixel
        float[] condFlat = new float[6 * N];
        for (int ch = 0; ch < 6; ch++)
            for (int px = 0; px < N; px++) {
                float w = coarseSlice.data[6 * N + px];
                condFlat[ch * N + px] = (w > 1e-6f) ? coarseSlice.data[ch * N + px] / w : 0f;
            }

        // Append mask channel (all ones = (1 - mean) / std normalized)
        float[] condImg7 = new float[7 * N];
        System.arraycopy(condFlat, 0, condImg7, 0, 6 * N);
        float maskNorm = (1.0f - COND_MEANS[6]) / COND_STDS[6];
        for (int px = 0; px < N; px++) condImg7[6 * N + px] = maskNorm;

        // Normalize all 7 channels
        for (int ch = 0; ch < 6; ch++)
            for (int px = 0; px < N; px++) {
                float v = (condFlat[ch * N + px] - COND_MEANS[ch]) / COND_STDS[ch];
                condImg7[ch * N + px] = Float.isNaN(v) ? 0f : v;
            }

        // Extract components
        float[] meansCrop    = new float[16]; System.arraycopy(condImg7, 0,      meansCrop, 0, 16);
        float[] p5Crop       = new float[16]; System.arraycopy(condImg7, 16,     p5Crop,    0, 16);
        float[] maskCrop     = new float[16]; System.arraycopy(condImg7, 6 * 16, maskCrop,  0, 16);
        float[] climateMeans = new float[4];
        for (int ch = 0; ch < 4; ch++) {
            float sum = 0;
            for (int r = 1; r < 3; r++) for (int c = 1; c < 3; c++)
                sum += condImg7[(2 + ch) * 16 + r * 4 + c];
            climateMeans[ch] = sum / 4f;
            if (Float.isNaN(climateMeans[ch])) climateMeans[ch] = 0f;
        }

        float noiseLevelNorm = (0f - 0.5f) * (float) Math.sqrt(12.0);
        float[] histRaw = HISTOGRAM_RAW;

        // mp_concat
        float[] out = new float[58];
        int off = 0;
        off = appendScaled(out, off, meansCrop,    MP_CONCAT_SCALES[0]);
        off = appendScaled(out, off, p5Crop,       MP_CONCAT_SCALES[1]);
        off = appendScaled(out, off, climateMeans, MP_CONCAT_SCALES[2]);
        off = appendScaled(out, off, maskCrop,     MP_CONCAT_SCALES[3]);
        off = appendScaled(out, off, histRaw,      MP_CONCAT_SCALES[4]);
        out[off] = noiseLevelNorm * MP_CONCAT_SCALES[5];
        return out;
    }

    // =========================================================================
    // Decoder Stage
    // =========================================================================

    private InfiniteTensor buildDecoderStage() {
        int S = DECODER_TILE_SIZE, ST = DECODER_TILE_STRIDE, lc = LATENT_COMPRESSION;
        // Same indexed-window trap as the latent stage: the decoder reads latents through a
        // window derived by integer division, so both size and stride must divide evenly.
        if (S % lc != 0 || ST % lc != 0) {
            throw new IllegalStateException("Decoder window geometry must be latent-aligned: size "
                    + S + " and stride " + ST + " must both be multiples of " + lc);
        }
        TensorWindow outWin  = new TensorWindow(new int[]{2, S, S},  new int[]{2, ST, ST});
        TensorWindow inpWin  = new TensorWindow(new int[]{6, S/lc, S/lc}, new int[]{6, ST/lc, ST/lc});
        float[] ww = linearWeightWindow(S);
        float t = (float) Math.atan(EDMScheduler.SIGMA_MAX / SIGMA_DATA);

        return tileStore.getOrCreateBatched("init_residual_map", new Integer[]{2, null, null},
                (wis, args) -> decoderBatch(wis, args.get(0), t, ww),
                outWin, new InfiniteTensor[]{latents}, new TensorWindow[]{inpWin},
                cacheLimitBytes, TerrainDiffusionConfig.decoderBatchSize());
    }

    private List<FloatTensor> decoderBatch(List<int[]> wis, List<FloatTensor> latentSlices,
                                            float t, float[] ww) {
        int S = DECODER_TILE_SIZE, ST = DECODER_TILE_STRIDE, lc = LATENT_COMPRESSION;
        int Slc = S / lc;
        int batch = wis.size();
        float cosT = (float) Math.cos(t), sinT = (float) Math.sin(t);

        // Intermediate storage: xT per batch element (needed for output step)
        float[][] xTArr = new float[batch][];

        float[] modelInBatch = new float[batch * 5 * S * S];
        for (int b = 0; b < batch; b++) {
            int[] wi = wis.get(b);
            int i1 = wi[1] * ST, j1 = wi[2] * ST;
            FloatTensor latentSlice = latentSlices.get(b);

            // Unnormalize latents channels 0..3 (4 channels)
            float[] latFlat = new float[4 * Slc * Slc];
            for (int ch = 0; ch < 4; ch++)
                for (int px = 0; px < Slc * Slc; px++) {
                    float w = latentSlice.data[5 * Slc * Slc + px];
                    latFlat[ch * Slc * Slc + px] = (w > 1e-6f) ? latentSlice.data[ch * Slc * Slc + px] / w : 0f;
                }

            // Nearest-neighbor upsample (4, Slc, Slc) → (4, S, S)
            float[] upsampled = nearestUpsample(latFlat, 4, Slc, Slc, S, S);

            // One flow-matching step (sample starts at zero)
            float[] noise = new float[S * S];
            GaussianNoisePatch.generateInto(seed + 5819, i1, j1, S, S, 1, S, S, noise, 0);
            float[] xT = new float[S * S];
            for (int k = 0; k < S * S; k++) xT[k] = sinT * noise[k] * SIGMA_DATA;  // sample=0
            xTArr[b] = xT;

            // model_in = concat([xT/sigma_data (1,S,S), upsampled (4,S,S)]) → (5,S,S)
            int base = b * 5 * S * S;
            for (int k = 0; k < S * S; k++) modelInBatch[base + k] = xT[k] / SIGMA_DATA;
            System.arraycopy(upsampled, 0, modelInBatch, base + S * S, 4 * S * S);
        }

        String chunkList = wis.stream().map(w -> "(" + w[1] + "," + w[2] + ")").collect(Collectors.joining(", "));
        LOG.debug("Decoder model called for {} chunks: {}", batch, chunkList);

        float[] noiseLabels = new float[batch];
        for (int b = 0; b < batch; b++) noiseLabels[b] = t;

        float[] rawPredBatch = decoderModel.runModel(
                modelInBatch, new long[]{batch, 5, S, S}, noiseLabels, null, null);

        // sample = cos(t)*xT - sin(t)*sigma_data*(-rawPred); then / sigma_data
        List<FloatTensor> results = new ArrayList<>(batch);
        for (int b = 0; b < batch; b++) {
            float[] xT = xTArr[b];
            int predBase = b * S * S;
            FloatTensor result = new FloatTensor(new int[]{2, S, S});
            for (int px = 0; px < S * S; px++) {
                float pred = -rawPredBatch[predBase + px];  // decoder model output is negated
                float newSample = (cosT * xT[px] - sinT * SIGMA_DATA * pred) / SIGMA_DATA;
                result.data[px] = newSample * ww[px];
            }
            System.arraycopy(ww, 0, result.data, S * S, S * S);
            results.add(result);
        }
        return results;
    }

    // =========================================================================
    // Public API
    // =========================================================================

    /** Returns the current world seed. */
    public long getSeed() {
        return seed;
    }

    /** Returns the total count of newly computed tensor windows since startup. */
    public long getTotalComputedWindowCount() {
        return tileStore.getTotalComputedWindowCount();
    }

    /** Retained window counts per stage, for {@code /td-status}. */
    public String cacheStatusLine() {
        return tileStore.statusLine();
    }

    /** Clears all retained tensor windows without unloading ONNX model sessions. */
    public void clearCaches() {
        tileStore.clearAllCaches();
    }

    /**
     * Returns a coarse tensor slice with shape [7, ci1-ci0, cj1-cj0].
     * Coordinates are in coarse index units (1 unit = 256 native pixels).
     * Channel 6 is the blend weight; channels 0–5 are weighted sums.
     */
    public FloatTensor getCoarseSlice(int ci0, int cj0, int ci1, int cj1) {
        return coarse.getSlice(new int[]{0, ci0, cj0}, new int[]{7, ci1, cj1});
    }

    /**
     * Low-frequency elevation in metres at latent resolution (no residual stage).
     * Coordinates are in latent pixel units (1 unit = {@link #LATENT_COMPRESSION} native pixels).
     * This is the latent stage's low-frequency plane unnormalized and squared into the same
     * metre domain as full-resolution elevation; it carries the large-scale drainage structure
     * used for coarse cross-tile river continuity.
     *
     * @return flat array of (li1-li0) * (lj1-lj0) metres
     */
    public float[] getLatentElevation(int li0, int lj0, int li1, int lj1) {
        int lH = li1 - li0, lW = lj1 - lj0;
        FloatTensor latSlice = latents.getSlice(new int[]{0, li0, lj0}, new int[]{6, li1, lj1});
        float[] elevation = new float[lH * lW];
        HydrologyParallel.forEachIndex(0, lH * lW, idx -> {
            float w = latSlice.data[5 * lH * lW + idx];
            float v = (w > 1e-6f) ? latSlice.data[4 * lH * lW + idx] / w : 0f;
            v = v * LOWFREQ_STD + LOWFREQ_MEAN;
            elevation[idx] = (float) (Math.signum(v) * v * v);
        });
        return elevation;
    }

    /**
     * Five-plane climate field at latent resolution, for the coarse drainage pass.
     * Plane 0 = lapse-rate-corrected temperature (baseline + beta * elevation, elevation
     * clamped at 0), plane 1 = channel 3, plane 2 = precipitation mm, plane 3 =
     * precipitation cv, plane 4 = lapse-rate beta. Same coarse source and mapping as
     * {@link #computeClimate}, but evaluated at latent-pixel centres with the given
     * low-frequency elevation (metres, same window).
     *
     * @param latentElevation metres per latent pixel of the same window
     * @return flat array of 5 * (li1 - li0) * (lj1 - lj0)
     */
    public float[] getLatentClimate(int li0, int lj0, int li1, int lj1, float[] latentElevation,
                                    int blocksPerNativePixel) {
        int H = li1 - li0, W = lj1 - lj0;
        int n = Math.multiplyExact(H, W);
        int lc = LATENT_COMPRESSION;
        int S = 32 * lc;

        int i1 = Math.multiplyExact(li0, lc);
        int j1 = Math.multiplyExact(lj0, lc);
        int i2 = Math.multiplyExact(li1, lc);
        int j2 = Math.multiplyExact(lj1, lc);

        int ci1 = Math.floorDiv(i1, S);
        int cj1 = Math.floorDiv(j1, S);
        int ci2 = -Math.floorDiv(-i2, S);
        int cj2 = -Math.floorDiv(-j2, S);

        int win = 15, pad = (win - 1) / 2 + 1;
        FloatTensor coarseSlice = coarse.getSlice(
                new int[]{0, ci1 - pad, cj1 - pad}, new int[]{7, ci2 + pad, cj2 + pad});
        int cH = ci2 + pad - (ci1 - pad);
        int cW = cj2 + pad - (cj1 - pad);
        int coarsePlane = cH * cW;
        float[][] coarseMap = new float[6][coarsePlane];
        HydrologyParallel.forEachIndex(0, 6 * coarsePlane, index -> {
            int ch = index / coarsePlane;
            int px = index - ch * coarsePlane;
            float w = coarseSlice.data[6 * coarsePlane + px];
            coarseMap[ch][px] = (w > 1e-6f) ? coarseSlice.data[ch * coarsePlane + px] / w : 0f;
        });

        float[] coarseElev = new float[coarsePlane];
        HydrologyParallel.forEachIndex(0, coarsePlane, px -> {
            float v = Math.max(0f, coarseMap[0][px]);
            coarseElev[px] = v * v;
        });

        // lbt row r / column c is the regression window centred on coarse cell
        // (ci1 - pad + r + (win - 1) / 2, ...) = (ci1 + r - 1, cj1 + c - 1).
        float[][][] lbt = LaplacianUtils.localBaselineTemperature(
                to2D(coarseMap[2], cH, cW), to2D(coarseElev, cH, cW), win, 0.02f,
                ci1 - pad, cj1 - pad, (float) S * Math.max(1, blocksPerNativePixel));
        int lH = lbt[0].length, lW = lbt[0][0].length;

        float[] climate = new float[5 * n];
        HydrologyParallel.forEachRow(0, H, W, r -> {
            int li = li0 + r;
            int q = Math.floorDiv(li * lc + lc / 2, S);
            int localRow = q - ci1 + 1;
            for (int c = 0; c < W; c++) {
                int qCol = Math.floorDiv((lj0 + c) * lc + lc / 2, S);
                int localCol = qCol - cj1 + 1;
                int coarseIndex = (q - (ci1 - pad)) * cW + (qCol - (cj1 - pad));
                int idx = r * W + c;
                float beta = lbt[1][localRow][localCol];
                climate[idx] = lbt[0][localRow][localCol] + beta * Math.max(0f, latentElevation[idx]);
                climate[n + idx] = coarseMap[3][coarseIndex];
                climate[2 * n + idx] = coarseMap[4][coarseIndex];
                climate[3 * n + idx] = coarseMap[5][coarseIndex];
                climate[4 * n + idx] = beta;
            }
        });
        return climate;
    }

    /**
     * Get elevation and climate for a bounding box.
     *
     * @return float[2]: [0] = elev (H*W flat), [1] = climate (5*H*W flat, or null)
     */
    public float[][] get(int i1, int j1, int i2, int j2, boolean withClimate) {
        return get(i1, j1, i2, j2, withClimate, 1);
    }

    /**
     * As {@link #get(int, int, int, int, boolean)}, for a world where one native pixel spans
     * {@code blocksPerNativePixel} blocks. Elevation is unaffected; the climate stage needs it
     * to sample the region field in block coordinates (see
     * {@link LaplacianUtils#localBaselineTemperature}).
     */
    public float[][] get(int i1, int j1, int i2, int j2, boolean withClimate, int blocksPerNativePixel) {
        long start = System.nanoTime();
        float[] elevFlat = computeElev(i1, j1, i2, j2);
        long afterElev = System.nanoTime();
        int H = i2 - i1, W = j2 - j1;
        float[] climate = withClimate
                ? computeClimate(i1, j1, i2, j2, elevFlat, H, W, blocksPerNativePixel) : null;
        LOG.debug("WorldPipeline.get {}x{} (ms): elev(inference+laplacian)={} climate={}",
                H, W, (afterElev - start) / 1_000_000L, (System.nanoTime() - afterElev) / 1_000_000L);
        return new float[][]{elevFlat, climate};
    }

    // =========================================================================
    // Elevation
    // =========================================================================

    private float[] computeElev(int i1, int j1, int i2, int j2) {
        int lc = LATENT_COMPRESSION;
        float sigma = 5.0f;
        int ks = ((int) (sigma * 2) / 2) * 2 + 1;
        int padLr = ks / 2 + 1;
        int padHr = padLr * lc;

        // Align padding to lc-pixel grid
        int pi1 = Math.floorDiv(i1 - padHr, lc) * lc;
        int pj1 = Math.floorDiv(j1 - padHr, lc) * lc;
        int pi2 = -Math.floorDiv(-(i2 + padHr), lc) * lc;
        int pj2 = -Math.floorDiv(-(j2 + padHr), lc) * lc;
        int pH = pi2 - pi1, pW = pj2 - pj1;

        long tStart = System.nanoTime();
        // Residual slice (2, pH, pW)
        FloatTensor resSlice = residual.getSlice(new int[]{0, pi1, pj1}, new int[]{2, pi2, pj2});
        long tResidual = System.nanoTime();
        float[][] residualP = new float[pH][pW];
        HydrologyParallel.forEachRow(0, pH, pW, r -> {
            for (int c = 0; c < pW; c++) {
                float w = resSlice.data[pH * pW + r * pW + c];
                float v = (w > 1e-6f) ? resSlice.data[r * pW + c] / w : 0f;
                residualP[r][c] = v * RESIDUAL_STD + RESIDUAL_MEAN;
            }
        });

        // Latent slice (6, lH, lW)
        int lH = pH / lc, lW = pW / lc;
        FloatTensor latSlice = latents.getSlice(
                new int[]{0, pi1 / lc, pj1 / lc}, new int[]{6, pi2 / lc, pj2 / lc});
        float[][] lowfreqP = new float[lH][lW];
        HydrologyParallel.forEachRow(0, lH, lW, r -> {
            for (int c = 0; c < lW; c++) {
                float w = latSlice.data[5 * lH * lW + r * lW + c];
                float v = (w > 1e-6f) ? latSlice.data[4 * lH * lW + r * lW + c] / w : 0f;
                lowfreqP[r][c] = v * LOWFREQ_STD + LOWFREQ_MEAN;
            }
        });

        long tLatent = System.nanoTime();
        float[][] newLowres = LaplacianUtils.laplacianDenoise(residualP, lowfreqP, sigma);
        long tDenoise = System.nanoTime();
        float[][] elevP = LaplacianUtils.laplacianDecode(residualP, newLowres);
        long tDecode = System.nanoTime();

        int oi = i1 - pi1, oj = j1 - pj1, H = i2 - i1, W = j2 - j1;
        float[] flat = new float[H * W];
        HydrologyParallel.forEachRow(0, H, W, r -> {
            for (int c = 0; c < W; c++) {
                float es = elevP[oi + r][oj + c];
                flat[r * W + c] = (float) (Math.signum(es) * es * es);
            }
        });
        LOG.debug("WorldPipeline.computeElev {}x{} (ms): residualStage={} latentStage={} denoise={} decode={} square={}",
                H, W, (tResidual - tStart) / 1_000_000L, (tLatent - tResidual) / 1_000_000L,
                (tDenoise - tLatent) / 1_000_000L, (tDecode - tDenoise) / 1_000_000L,
                (System.nanoTime() - tDecode) / 1_000_000L);
        return flat;
    }

    // =========================================================================
    // Climate
    // =========================================================================

    private float[] computeClimate(int i1, int j1, int i2, int j2,
                                    float[] elevFlat, int H, int W, int blocksPerNativePixel) {
        int lc = LATENT_COMPRESSION;
        int S = 32 * lc;  // native pixels per coarse pixel in stride sense

        int ci1 = Math.floorDiv(i1, S);
        int cj1 = Math.floorDiv(j1, S);
        int ci2 = -Math.floorDiv(-i2, S);
        int cj2 = -Math.floorDiv(-j2, S);

        // One more coarse cell than the regression needs: the cubic climate sampler reads a 4x4
        // neighbourhood, and clamping at a slice edge would differ between neighbouring tiles.
        int win = 15, pad = (win - 1) / 2 + 1 + EXTRA_CLIMATE_PAD;

        FloatTensor coarseSlice = coarse.getSlice(
                new int[]{0, ci1 - pad, cj1 - pad}, new int[]{7, ci2 + pad, cj2 + pad});
        int cH = ci2 + pad - (ci1 - pad);
        int cW = cj2 + pad - (cj1 - pad);

        // Unnormalize all 6 coarse channels
        float[][] coarseMap = new float[6][cH * cW];
        int coarsePlane = cH * cW;
        HydrologyParallel.forEachIndex(0, 6 * coarsePlane, index -> {
            int ch = index / coarsePlane;
            int px = index - ch * coarsePlane;
            float w = coarseSlice.data[6 * coarsePlane + px];
            coarseMap[ch][px] = (w > 1e-6f)
                    ? coarseSlice.data[ch * coarsePlane + px] / w : 0f;
        });

        // Coarse elevation (undo sqrt): max(0, v)^2  — ocean pixels clamp to 0, matching Python
        float[] coarseElev = new float[cH * cW];
        HydrologyParallel.forEachIndex(0, cH * cW, px -> {
            float v = Math.max(0f, coarseMap[0][px]);
            coarseElev[px] = v * v;
        });

        // Windowed lapse-rate regression
        float[][][] lbt = LaplacianUtils.localBaselineTemperature(
                to2D(coarseMap[2], cH, cW), to2D(coarseElev, cH, cW), win, 0.02f,
                ci1 - pad, cj1 - pad, (float) S * Math.max(1, blocksPerNativePixel));
        int lH = lbt[0].length, lW = lbt[0][0].length;

        // Central coarse (crop pad pixels from each side)
        int cenPad = win / 2;
        int cenH = cH - 2 * cenPad, cenW = cW - 2 * cenPad;
        float[][][] centralCoarse = new float[6][cenH][cenW];
        for (int ch = 0; ch < 6; ch++) {
            float[][] full = to2D(coarseMap[ch], cH, cW);
            centralCoarse[ch] = cropArray(full, cenPad, cenPad, cenH, cenW);
        }

        // Cubic B-spline upsample to native resolution. Bilinear interpolation creased every
        // climate field along the 512-block coarse cell edges, so each biome threshold traced
        // straight segments and parallelograms aligned to that grid (independent map review).
        float[] climate = new float[5 * H * W];
        HydrologyParallel.forEachRow(0, H, W, r -> {
            // fractional index into lbt/centralCoarse arrays (Python's u = (ii+0.5)/S - ci1 + 0.5 at the
            // original one-cell margin; each extra cell of padding shifts the arrays' origin by one)
            float gridY    = (i1 + r + 0.5f) / S - ci1 + 0.5f + EXTRA_CLIMATE_PAD;
            float cenGridY = gridY;
            for (int c = 0; c < W; c++) {
                float gridX    = (j1 + c + 0.5f) / S - cj1 + 0.5f + EXTRA_CLIMATE_PAD;
                float cenGridX = gridX;

                float tBase = bsplineSample2D(lbt[0], lH, lW, gridY, gridX);
                float beta  = bsplineSample2D(lbt[1], lH, lW, gridY, gridX);
                float tempReal = tBase + beta * Math.max(0f, elevFlat[r * W + c]);

                climate[r * W + c]             = tempReal;
                climate[H * W + r * W + c]     = bsplineSample2D(centralCoarse[3], cenH, cenW, cenGridY, cenGridX);
                climate[2 * H * W + r * W + c] = bsplineSample2D(centralCoarse[4], cenH, cenW, cenGridY, cenGridX);
                climate[3 * H * W + r * W + c] = bsplineSample2D(centralCoarse[5], cenH, cenW, cenGridY, cenGridX);
                climate[4 * H * W + r * W + c] = beta;
            }
        });
        return climate;
    }

    // =========================================================================
    // Static helpers
    // =========================================================================

    static float[] linearWeightWindow(int size) {
        float[] w = new float[size * size];
        float mid = (size - 1) / 2.0f, eps = 1e-3f;
        for (int r = 0; r < size; r++) {
            float wy = 1f - (1f - eps) * Math.min(1f, Math.abs(r - mid) / mid);
            for (int c = 0; c < size; c++) {
                float wx = 1f - (1f - eps) * Math.min(1f, Math.abs(c - mid) / mid);
                w[r * size + c] = wy * wx;
            }
        }
        return w;
    }

    static int appendScaled(float[] out, int off, float[] arr, float scale) {
        for (float v : arr) out[off++] = v * scale;
        return off;
    }

    static float[] nearestUpsample(float[] src, int C, int sH, int sW, int dH, int dW) {
        float[] dst = new float[C * dH * dW];
        HydrologyParallel.forEachIndex(0, C * dH, index -> {
                int c = index / dH;
                int r = index - c * dH;
                int sr = r * sH / dH;
                for (int col = 0; col < dW; col++)
                    dst[c * dH * dW + r * dW + col] = src[c * sH * sW + sr * sW + col * sW / dW];
        });
        return dst;
    }

    static float[][] to2D(float[] flat, int H, int W) {
        float[][] a = new float[H][W];
        HydrologyParallel.forEachRow(0, H, W, r ->
                System.arraycopy(flat, r * W, a[r], 0, W));
        return a;
    }

    static float[][] cropArray(float[][] src, int r0, int c0, int H, int W) {
        float[][] out = new float[H][W];
        HydrologyParallel.forEachRow(0, H, W, r ->
                System.arraycopy(src[r + r0], c0, out[r], 0, W));
        return out;
    }

    /**
     * Uniform cubic B-spline sample at fractional grid position (gy, gx): C2-smooth, never
     * overshoots its control values, edges clamped. Iso-lines of the result are smooth curves
     * instead of the cell-aligned polylines a bilinear field produces.
     */
    /** Coarse cells of climate context beyond what the bilinear sampler used to need. */
    private static final int EXTRA_CLIMATE_PAD = 1;



    static float bsplineSample2D(float[][] src, int H, int W, float gy, float gx) {
        float y = Math.max(0f, Math.min(H - 1f, gy));
        float x = Math.max(0f, Math.min(W - 1f, gx));
        int y0 = (int) Math.floor(y), x0 = (int) Math.floor(x);
        float ty = y - y0, tx = x - x0;
        float[] wy = bsplineWeights(ty), wx = bsplineWeights(tx);
        float sum = 0f;
        for (int a = 0; a < 4; a++) {
            float[] row = src[Math.max(0, Math.min(H - 1, y0 - 1 + a))];
            float rowSum = 0f;
            for (int b = 0; b < 4; b++) rowSum += wx[b] * row[Math.max(0, Math.min(W - 1, x0 - 1 + b))];
            sum += wy[a] * rowSum;
        }
        return sum;
    }

    private static float[] bsplineWeights(float t) {
        float t2 = t * t, t3 = t2 * t, u = 1f - t;
        return new float[]{u * u * u / 6f, (3f * t3 - 6f * t2 + 4f) / 6f, (-3f * t3 + 3f * t2 + 3f * t + 1f) / 6f, t3 / 6f};
    }

    static float bilinearSample2D(float[][] src, int H, int W, float gy, float gx) {
        float y = Math.max(0f, Math.min(H - 1f, gy));
        float x = Math.max(0f, Math.min(W - 1f, gx));
        int y0 = (int) y, y1 = Math.min(H - 1, y0 + 1);
        int x0 = (int) x, x1 = Math.min(W - 1, x0 + 1);
        float wy = y - y0, wx = x - x0;
        return (1-wy)*(1-wx)*src[y0][x0] + (1-wy)*wx*src[y0][x1]
             + wy*(1-wx)*src[y1][x0] + wy*wx*src[y1][x1];
    }

    @Override
    public void close() {
        if (ownModels) {
            coarseModel.close();
            baseModel.close();
            decoderModel.close();
        }
    }
}
