package com.github.xandergos.terraindiffusionmc.hydrology;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The output of {@link FluvialRiverNetwork#runPriorityFloodFast} -- filled surface, downstream
 * links <em>and</em> pop order, bit for bit -- computed without replaying the global heap.
 *
 * <p>The sequential flood pops cells in non-decreasing filled value (a pushed key is
 * {@code max(elevation, popped)}, never below the popped one), so its pop sequence is the
 * cells grouped into <em>levels</em> of equal filled value, in increasing order, and only the
 * order <em>inside</em> a level depends on the heap. That splits the work:
 *
 * <ol>
 *   <li><b>Filled surface.</b> It is the minimax path value from the seeds, i.e. the
 *   morphological reconstruction by erosion of {@code (seeds ? elevation : +inf)} under the
 *   elevation, which Vincent's hybrid algorithm (one forward and one backward raster scan plus
 *   a FIFO fix-up) computes without a heap. It runs on order-preserving integer keys of the
 *   floats, so every filled value is one of the input floats, exactly as {@code Math.max}
 *   selects it.</li>
 *   <li><b>Levels.</b> One parallel sort of {@code (filledKey, index)} puts each level in a
 *   contiguous run.</li>
 *   <li><b>Order inside a level.</b> When the heap reaches level {@code f} it already holds
 *   every level cell that has a strictly lower neighbour (each such neighbour popped earlier
 *   and claimed it) plus the seeds at {@code f}; from there it pops the smallest index, claims
 *   that cell's unclaimed level neighbours, and so on. Replaying exactly that with a small
 *   index heap per level reproduces the sequence and the downstream link of every cell first
 *   claimed inside its level. Levels never interact, so they run in parallel.</li>
 *   <li><b>Every other downstream link.</b> A cell with a strictly lower neighbour is claimed
 *   by whichever of those neighbours popped first: the one with the smallest
 *   {@code (filledKey, rankInLevel)}.</li>
 * </ol>
 *
 * <p>Returns null (the caller then floods sequentially) when the elevation holds a NaN, whose
 * {@code Math.max} propagation the integer keys do not model. Checked against the sequential
 * flood by {@link FloodReconstructionCheck}.
 */
final class FloodReconstruction {

    private FloodReconstruction() {
    }

    private static final int[] DR = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int[] DC = {-1, 0, 1, -1, 1, -1, 0, 1};

    /** Order-preserving int image of a non-NaN float (the high half of the flood's packed key). */
    static int key(float value) {
        int bits = Float.floatToIntBits(value);
        return bits ^ ((bits >> 31) & 0x7FFFFFFF);
    }

    static float fromKey(int key) {
        return Float.intBitsToFloat(key ^ ((key >> 31) & 0x7FFFFFFF));
    }

    static FluvialRiverNetwork.PriorityFlood run(float[] elevation, int height, int width, float seaLevel) {
        int n = height * width;
        int[] mask = new int[n];
        boolean[] seed = new boolean[n];
        boolean[] hasNaN = {false};
        HydrologyParallel.forEachRow(0, height, width, r -> {
            int base = r * width;
            boolean edgeRow = r == 0 || r == height - 1;
            for (int c = 0; c < width; c++) {
                int i = base + c;
                float e = elevation[i];
                if (Float.isNaN(e)) hasNaN[0] = true;
                mask[i] = key(e);
                seed[i] = edgeRow || c == 0 || c == width - 1 || e <= seaLevel;
            }
        });
        if (hasNaN[0]) return null;

        int[] fill = reconstructByErosion(mask, seed, height, width);

        // Levels: sort (fillKey, index). Signed high half, unsigned low half -> lexicographic.
        long[] packed = new long[n];
        HydrologyParallel.forEachIndex(0, n, i -> packed[i] = ((long) fill[i] << 32) | (i & 0xFFFFFFFFL));
        Arrays.parallelSort(packed);

        int[] order = new int[n];
        int[] rank = new int[n];
        int[] downstream = new int[n];
        Arrays.fill(downstream, -1);
        // Run boundaries: singleton levels are final as sorted; longer runs replay their heap.
        List<int[]> runs = new ArrayList<>();
        int start = 0;
        for (int p = 1; p <= n; p++) {
            if (p == n || (int) (packed[p] >>> 32) != (int) (packed[start] >>> 32)) {
                if (p - start > 1) runs.add(new int[]{start, p});
                start = p;
            }
        }
        HydrologyParallel.forEachIndex(0, n, p -> order[p] = (int) packed[p]);
        boolean[] claimed = new boolean[n];
        boolean[] failed = {false};
        HydrologyParallel.forEachTask(runs.size(), task -> {
            int[] run = runs.get(task);
            if (!replayLevel(run[0], run[1], order, fill, seed, claimed, rank, downstream, height, width)) {
                failed[0] = true;
            }
        });
        if (failed[0]) {
            throw new IllegalStateException("flood reconstruction left a level cell unreached");
        }

        // Cells claimed from below: the first-popped strictly lower neighbour.
        HydrologyParallel.forEachRow(0, height, width, r -> {
            for (int c = 0; c < width; c++) {
                int i = r * width + c;
                if (seed[i]) continue;
                int f = fill[i];
                int best = -1;
                int bestKey = 0;
                int bestRank = 0;
                for (int k = 0; k < 8; k++) {
                    int nr = r + DR[k];
                    int nc = c + DC[k];
                    if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                    int q = nr * width + nc;
                    int fq = fill[q];
                    if (fq >= f) continue;
                    if (best < 0 || fq < bestKey || (fq == bestKey && rank[q] < bestRank)) {
                        best = q;
                        bestKey = fq;
                        bestRank = rank[q];
                    }
                }
                if (best >= 0) downstream[i] = best;
            }
        });

        float[] filled = new float[n];
        HydrologyParallel.forEachIndex(0, n, i -> filled[i] = fromKey(fill[i]));
        return new FluvialRiverNetwork.PriorityFlood(filled, downstream, order, n);
    }

    /**
     * Replays the heap over one level, the cells {@code order[from..to)} (ascending index). Writes
     * their pop sequence back into that range, their rank, and the downstream link of each cell
     * first claimed by a level neighbour.
     */
    private static boolean replayLevel(int from, int to, int[] order, int[] fill, boolean[] seed,
                                       boolean[] claimed, int[] rank, int[] downstream,
                                       int height, int width) {
        int size = to - from;
        int level = fill[order[from]];
        int[] cells = Arrays.copyOfRange(order, from, to);
        // Already in the heap when the level starts: seeds and cells with a lower neighbour.
        int[] heap = new int[size];
        int heapSize = 0;
        for (int cell : cells) {
            if (seed[cell] || hasLowerNeighbour(cell, level, fill, height, width)) {
                claimed[cell] = true;
                heap[heapSize++] = cell; // ascending, so already a valid min-heap
            }
        }
        int popped = 0;
        while (heapSize > 0) {
            int idx = heap[0];
            heap[0] = heap[--heapSize];
            siftDown(heap, heapSize, 0);
            rank[idx] = popped;
            order[from + popped++] = idx;
            int r = idx / width;
            int c = idx - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int q = nr * width + nc;
                if (fill[q] != level || claimed[q]) continue;
                claimed[q] = true;
                downstream[q] = idx;
                heap[heapSize] = q;
                siftUp(heap, heapSize++);
            }
        }
        return popped == size;
    }

    private static boolean hasLowerNeighbour(int cell, int level, int[] fill, int height, int width) {
        int r = cell / width;
        int c = cell - r * width;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k];
            int nc = c + DC[k];
            if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
            if (fill[nr * width + nc] < level) return true;
        }
        return false;
    }

    private static void siftUp(int[] heap, int i) {
        int v = heap[i];
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (heap[parent] <= v) break;
            heap[i] = heap[parent];
            i = parent;
        }
        heap[i] = v;
    }

    private static void siftDown(int[] heap, int size, int i) {
        int v = heap[i];
        while (true) {
            int child = 2 * i + 1;
            if (child >= size) break;
            if (child + 1 < size && heap[child + 1] < heap[child]) child++;
            if (heap[child] >= v) break;
            heap[i] = heap[child];
            i = child;
        }
        heap[i] = v;
    }

    /**
     * Vincent (1993) hybrid grayscale reconstruction by erosion, 8-connected: the least
     * {@code f >= mask} with {@code f = mask} at the seeds and {@code f(p) <= max(mask(p), f(q))}
     * for neighbours, i.e. each cell's lowest spill path to a seed.
     */
    static int[] reconstructByErosion(int[] mask, boolean[] seed, int height, int width) {
        int n = height * width;
        int[] f = new int[n];
        for (int i = 0; i < n; i++) f[i] = seed[i] ? mask[i] : Integer.MAX_VALUE;

        // Forward raster scan over the causal half-neighbourhood.
        for (int r = 0; r < height; r++) {
            int base = r * width;
            for (int c = 0; c < width; c++) {
                int i = base + c;
                int v = f[i];
                if (r > 0) {
                    int up = i - width;
                    if (c > 0) v = Math.min(v, f[up - 1]);
                    v = Math.min(v, f[up]);
                    if (c < width - 1) v = Math.min(v, f[up + 1]);
                }
                if (c > 0) v = Math.min(v, f[i - 1]);
                f[i] = Math.max(mask[i], v);
            }
        }
        // Backward scan; queue every cell that can still lower a backward neighbour.
        int[] queue = new int[n];
        boolean[] queued = new boolean[n];
        int head = 0, tail = 0, count = 0;
        for (int r = height - 1; r >= 0; r--) {
            int base = r * width;
            for (int c = width - 1; c >= 0; c--) {
                int i = base + c;
                int v = f[i];
                boolean hasDown = r < height - 1;
                if (hasDown) {
                    int down = i + width;
                    if (c < width - 1) v = Math.min(v, f[down + 1]);
                    v = Math.min(v, f[down]);
                    if (c > 0) v = Math.min(v, f[down - 1]);
                }
                if (c < width - 1) v = Math.min(v, f[i + 1]);
                v = Math.max(mask[i], v);
                f[i] = v;
                boolean push = false;
                if (hasDown) {
                    int down = i + width;
                    if (c < width - 1 && f[down + 1] > v && f[down + 1] > mask[down + 1]) push = true;
                    if (!push && f[down] > v && f[down] > mask[down]) push = true;
                    if (!push && c > 0 && f[down - 1] > v && f[down - 1] > mask[down - 1]) push = true;
                }
                if (!push && c < width - 1 && f[i + 1] > v && f[i + 1] > mask[i + 1]) push = true;
                if (push) {
                    queue[tail] = i;
                    tail = tail + 1 == n ? 0 : tail + 1;
                    count++;
                    queued[i] = true;
                }
            }
        }
        // FIFO propagation until stable.
        while (count > 0) {
            int p = queue[head];
            head = head + 1 == n ? 0 : head + 1;
            count--;
            queued[p] = false;
            int fp = f[p];
            int r = p / width;
            int c = p - r * width;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k];
                int nc = c + DC[k];
                if (nr < 0 || nr >= height || nc < 0 || nc >= width) continue;
                int q = nr * width + nc;
                int fq = f[q];
                if (fq > fp && fq != mask[q]) {
                    f[q] = Math.max(fp, mask[q]);
                    if (!queued[q]) {
                        queued[q] = true;
                        queue[tail] = q;
                        tail = tail + 1 == n ? 0 : tail + 1;
                        count++;
                    }
                }
            }
        }
        return f;
    }
}
