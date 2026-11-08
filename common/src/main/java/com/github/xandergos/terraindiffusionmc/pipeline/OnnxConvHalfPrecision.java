package com.github.xandergos.terraindiffusionmc.pipeline;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rewrites an (already constant-folded) ONNX model so that every standard {@code Conv} with
 * constant weights runs in float16, with everything else left in float32:
 *
 * <pre>
 *   x(f32) -> Cast(f16) -> Conv(W f16, B f16) -> Cast(f32) -> y(f32)
 * </pre>
 *
 * <p><b>Why only Conv.</b> Converting the whole graph to float16 is ~14% faster again, but it
 * also runs EDM2's magnitude-preserving normalisations (ReduceL2/Pow/Sqrt) in half precision,
 * which costs ~4x the output error; converting those too breaks the model outright (11% RMS
 * error). Conv-only keeps the per-call error at the level of the existing CPU-vs-GPU float32
 * discrepancy (3.7e-4 vs 3.4e-4 RMS on unit-variance outputs) while the convolutions -- nearly
 * all of the FLOPs -- get float16 tensor cores. Measured on an RTX 3090 Ti with ORT 1.24 and
 * {@code prefer_nhwc}: base model 39.5 -> 25.8 ms per batch of 4.
 *
 * <p>The rewrite works directly on the protobuf wire format so no ONNX/protobuf library is
 * needed on the Minecraft classpath. Everything it does not understand is copied byte for
 * byte; anything that would make the rewrite unsafe (subgraph attributes, external tensor
 * data, models over 2 GiB) makes it refuse, and the caller keeps the float32 model.
 * Float-to-half conversion is round-to-nearest-even, identical to numpy's {@code astype}.
 */
final class OnnxConvHalfPrecision {

    private OnnxConvHalfPrecision() {
    }

    /** The model could not be rewritten safely; the float32 model should be used as is. */
    static final class UnsupportedModelException extends IOException {
        UnsupportedModelException(String message) {
            super(message);
        }
    }

    private static final int WT_VARINT = 0;
    private static final int WT_I64 = 1;
    private static final int WT_LEN = 2;
    private static final int WT_I32 = 5;

    private static final int TENSOR_FLOAT = 1;
    private static final int TENSOR_FLOAT16 = 10;
    private static final String NAME_PREFIX = "__td_conv16_";

    /** One protobuf field located inside the mapped file. */
    private record Field(int number, int wireType, int start, int valueStart, int end) {
    }

    private static final class TensorInfo {
        Field field;
        String name;
        int dataType = 0;
        int dataLocation = 0;
        boolean external;
        final List<Field> dims = new ArrayList<>();
        final List<Long> dimValues = new ArrayList<>();
        Field rawData;
        final List<Field> floatData = new ArrayList<>();
        boolean otherPayload;

        long elementCount() {
            long n = 1;
            for (long d : dimValues) n *= d;
            return n;
        }

        boolean convertible() {
            if (dataType != TENSOR_FLOAT || external || dataLocation != 0 || otherPayload) return false;
            long n = elementCount();
            if (rawData != null) return floatData.isEmpty() && (rawData.end - rawData.valueStart) == n * 4;
            long have = 0;
            for (Field f : floatData) {
                have += f.wireType == WT_LEN ? (f.end - f.valueStart) / 4 : 1;
            }
            return have == n;
        }
    }

    private static final class NodeInfo {
        Field field;
        final List<String> inputs = new ArrayList<>();
        final List<String> outputs = new ArrayList<>();
        String opType = "";
        String domain = "";
        boolean hasSubgraph;
    }

    /**
     * Writes the rewritten model to {@code target}.
     *
     * @return the number of Conv nodes converted
     */
    static int rewrite(Path source, Path target) throws IOException {
        try (FileChannel channel = FileChannel.open(source, StandardOpenOption.READ)) {
            long size = channel.size();
            if (size > Integer.MAX_VALUE) {
                throw new UnsupportedModelException("model is larger than 2 GiB (" + size + " bytes)");
            }
            MappedByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, size);
            return rewrite(buffer, target);
        }
    }

    private static int rewrite(ByteBuffer buf, Path target) throws IOException {
        List<Field> modelFields = parseFields(buf, 0, buf.limit());
        Field graph = null;
        for (Field f : modelFields) {
            if (f.number == 7) {
                if (graph != null || f.wireType != WT_LEN) throw new UnsupportedModelException("unexpected graph field");
                graph = f;
            }
        }
        if (graph == null) throw new UnsupportedModelException("model has no graph");

        List<Field> graphFields = parseFields(buf, graph.valueStart, graph.end);
        List<NodeInfo> nodes = new ArrayList<>();
        Map<String, TensorInfo> initializers = new HashMap<>();
        Map<String, Integer> uses = new HashMap<>();
        Set<String> declaredInputs = new HashSet<>();
        for (Field f : graphFields) {
            switch (f.number) {
                case 1 -> {
                    NodeInfo node = parseNode(buf, f);
                    if (node.hasSubgraph) throw new UnsupportedModelException("graph contains subgraph attributes");
                    nodes.add(node);
                    for (String in : node.inputs) {
                        if (!in.isEmpty()) uses.merge(in, 1, Integer::sum);
                    }
                }
                case 5 -> {
                    TensorInfo tensor = parseTensor(buf, f);
                    initializers.put(tensor.name, tensor);
                }
                case 11, 12 -> {
                    String name = valueInfoName(buf, f);
                    if (name != null) {
                        // A graph output, or an initializer re-declared as a graph input, pins
                        // the float32 type of that name.
                        uses.merge(name, 1, Integer::sum);
                        if (f.number == 11) declaredInputs.add(name);
                    }
                }
                case 15 -> throw new UnsupportedModelException("sparse initializers are not supported");
                default -> {
                }
            }
        }
        for (NodeInfo node : nodes) {
            for (String out : node.outputs) {
                if (out.startsWith(NAME_PREFIX)) throw new UnsupportedModelException("model already rewritten");
            }
        }

        // Pick the convertible convolutions and count how each initializer is used by them.
        Set<NodeInfo> converted = new HashSet<>();
        Map<String, Integer> convertedUses = new HashMap<>();
        for (NodeInfo node : nodes) {
            if (!node.opType.equals("Conv") || !(node.domain.isEmpty() || node.domain.equals("ai.onnx"))) continue;
            if (node.inputs.size() < 2 || node.inputs.size() > 3 || node.outputs.size() != 1) continue;
            boolean ok = true;
            for (int k = 1; k < node.inputs.size(); k++) {
                String in = node.inputs.get(k);
                if (in.isEmpty()) continue;
                TensorInfo t = initializers.get(in);
                if (t == null || !t.convertible()) {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            converted.add(node);
            for (int k = 1; k < node.inputs.size(); k++) {
                String in = node.inputs.get(k);
                if (!in.isEmpty()) convertedUses.merge(in, 1, Integer::sum);
            }
        }
        if (converted.isEmpty()) throw new UnsupportedModelException("no convertible Conv nodes");

        // Initializers used only as converted Conv weights become float16 in place; the rest keep
        // their float32 copy and gain a float16 sibling.
        Set<String> inPlace = new HashSet<>();
        Map<String, String> halfName = new HashMap<>();
        List<TensorInfo> extraHalf = new ArrayList<>();
        for (Map.Entry<String, Integer> e : convertedUses.entrySet()) {
            String name = e.getKey();
            if (e.getValue().equals(uses.get(name)) && !declaredInputs.contains(name)) {
                inPlace.add(name);
                halfName.put(name, name);
            } else {
                halfName.put(name, NAME_PREFIX + "w_" + extraHalf.size());
                extraHalf.add(initializers.get(name));
            }
        }

        // Assemble the new graph body as a list of pieces with known lengths.
        List<Piece> graphPieces = new ArrayList<>();
        int convIndex = 0;
        int nodeCursor = 0;
        for (Field f : graphFields) {
            if (f.number == 1) {
                NodeInfo node = nodes.get(nodeCursor++);
                if (!converted.contains(node)) {
                    graphPieces.add(new Slice(buf, f.start, f.end));
                    continue;
                }
                String k = Integer.toString(convIndex++);
                String castIn = NAME_PREFIX + "in_" + k;
                String convOut = NAME_PREFIX + "out_" + k;
                graphPieces.add(lengthDelimited(1, castNode(NAME_PREFIX + "cast_in_" + k, node.inputs.get(0), castIn, TENSOR_FLOAT16)));
                graphPieces.add(lengthDelimited(1, convNode(buf, node, castIn, halfName, convOut)));
                graphPieces.add(lengthDelimited(1, castNode(NAME_PREFIX + "cast_out_" + k, convOut, node.outputs.get(0), TENSOR_FLOAT)));
            } else if (f.number == 5) {
                TensorInfo tensor = parseTensor(buf, f);
                if (inPlace.contains(tensor.name)) {
                    graphPieces.add(new HalfTensor(buf, tensor, tensor.name));
                } else {
                    graphPieces.add(new Slice(buf, f.start, f.end));
                }
            } else {
                graphPieces.add(new Slice(buf, f.start, f.end));
            }
        }
        for (TensorInfo tensor : extraHalf) {
            graphPieces.add(new HalfTensor(buf, tensor, halfName.get(tensor.name)));
        }
        long graphLength = 0;
        for (Piece p : graphPieces) graphLength += p.length();
        if (graphLength > Integer.MAX_VALUE) throw new UnsupportedModelException("rewritten graph exceeds 2 GiB");

        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(target), 8 << 20)) {
            byte[] scratch = new byte[1 << 20];
            for (Field f : modelFields) {
                if (f.number != 7) {
                    new Slice(buf, f.start, f.end).write(out, scratch);
                    continue;
                }
                writeVarint(out, (7L << 3) | WT_LEN);
                writeVarint(out, graphLength);
                for (Piece p : graphPieces) p.write(out, scratch);
            }
        }
        return converted.size();
    }

    // ---------------------------------------------------------------------------------------------
    // New node construction
    // ---------------------------------------------------------------------------------------------

    private static byte[] castNode(String name, String input, String output, int to) throws IOException {
        Bytes node = new Bytes();
        node.string(1, input);
        node.string(2, output);
        node.string(3, name);
        node.string(4, "Cast");
        Bytes attribute = new Bytes();
        attribute.string(1, "to");
        attribute.varintField(3, to);
        attribute.varintField(20, 2); // AttributeProto.INT
        node.message(5, attribute.toByteArray());
        return node.toByteArray();
    }

    private static byte[] convNode(ByteBuffer buf, NodeInfo node, String castIn, Map<String, String> halfName,
                                   String convOut) throws IOException {
        Bytes out = new Bytes();
        out.string(1, castIn);
        for (int k = 1; k < node.inputs.size(); k++) {
            String in = node.inputs.get(k);
            out.string(1, in.isEmpty() ? in : halfName.get(in));
        }
        out.string(2, convOut);
        for (Field f : parseFields(buf, node.field.valueStart, node.field.end)) {
            if (f.number == 1 || f.number == 2) continue;
            out.slice(buf, f.start, f.end);
        }
        return out.toByteArray();
    }

    private static Piece lengthDelimited(int fieldNumber, byte[] payload) throws IOException {
        Bytes b = new Bytes();
        b.message(fieldNumber, payload);
        return new Raw(b.toByteArray());
    }

    // ---------------------------------------------------------------------------------------------
    // Output pieces
    // ---------------------------------------------------------------------------------------------

    private interface Piece {
        long length();

        void write(OutputStream out, byte[] scratch) throws IOException;
    }

    private record Raw(byte[] bytes) implements Piece {
        public long length() {
            return bytes.length;
        }

        public void write(OutputStream out, byte[] scratch) throws IOException {
            out.write(bytes);
        }
    }

    private record Slice(ByteBuffer buf, int start, int end) implements Piece {
        public long length() {
            return end - start;
        }

        public void write(OutputStream out, byte[] scratch) throws IOException {
            ByteBuffer view = buf.duplicate();
            view.position(start).limit(end);
            while (view.hasRemaining()) {
                int n = Math.min(scratch.length, view.remaining());
                view.get(scratch, 0, n);
                out.write(scratch, 0, n);
            }
        }
    }

    /** A float32 initializer re-emitted as a float16 TensorProto, converted while writing. */
    private static final class HalfTensor implements Piece {
        private final ByteBuffer buf;
        private final TensorInfo tensor;
        private final byte[] header;
        private final long elements;
        private final long payloadLength;

        HalfTensor(ByteBuffer buf, TensorInfo tensor, String name) throws IOException {
            this.buf = buf;
            this.tensor = tensor;
            this.elements = tensor.elementCount();
            Bytes h = new Bytes();
            for (Field d : tensor.dims) h.slice(buf, d.start, d.end);
            h.varintField(2, TENSOR_FLOAT16);
            h.string(8, name);
            h.tag(9, WT_LEN);
            h.varint(elements * 2);
            byte[] fields = h.toByteArray();
            long messageLength = fields.length + elements * 2;
            Bytes outer = new Bytes();
            outer.tag(5, WT_LEN);
            outer.varint(messageLength);
            byte[] prefix = outer.toByteArray();
            this.header = new byte[prefix.length + fields.length];
            System.arraycopy(prefix, 0, header, 0, prefix.length);
            System.arraycopy(fields, 0, header, prefix.length, fields.length);
            this.payloadLength = elements * 2;
        }

        public long length() {
            return header.length + payloadLength;
        }

        public void write(OutputStream out, byte[] scratch) throws IOException {
            out.write(header);
            int capacity = scratch.length / 2;
            int filled = 0;
            for (FloatSource src = new FloatSource(buf, tensor); src.hasNext(); ) {
                short h = floatToHalf(src.next());
                scratch[filled * 2] = (byte) h;
                scratch[filled * 2 + 1] = (byte) (h >>> 8);
                if (++filled == capacity) {
                    out.write(scratch, 0, filled * 2);
                    filled = 0;
                }
            }
            if (filled > 0) out.write(scratch, 0, filled * 2);
        }
    }

    /** Iterates the float values of a tensor stored as raw_data or (packed or not) float_data. */
    private static final class FloatSource {
        private final ByteBuffer buf;
        private final List<int[]> ranges = new ArrayList<>();
        private int rangeIndex;
        private int position;
        private int end;

        FloatSource(ByteBuffer source, TensorInfo tensor) {
            this.buf = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            if (tensor.rawData != null) {
                ranges.add(new int[]{tensor.rawData.valueStart, tensor.rawData.end});
            } else {
                for (Field f : tensor.floatData) ranges.add(new int[]{f.valueStart, f.end});
            }
            advance();
        }

        private void advance() {
            while (rangeIndex < ranges.size()) {
                int[] r = ranges.get(rangeIndex++);
                if (r[1] > r[0]) {
                    position = r[0];
                    end = r[1];
                    return;
                }
            }
            position = end = 0;
        }

        boolean hasNext() {
            return position < end;
        }

        float next() {
            float v = buf.getFloat(position);
            position += 4;
            if (position >= end) advance();
            return v;
        }
    }

    /** IEEE 754 binary32 -> binary16, round to nearest even (numpy's {@code astype(float16)}). */
    static short floatToHalf(float value) {
        int bits = Float.floatToRawIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int exponent = (bits >>> 23) & 0xff;
        int mantissa = bits & 0x7fffff;
        if (exponent == 0xff) {
            return (short) (sign | 0x7c00 | (mantissa != 0 ? 0x200 | (mantissa >>> 13) : 0));
        }
        int e = exponent - 127 + 15;
        if (e >= 0x1f) return (short) (sign | 0x7c00);
        if (e <= 0) {
            if (e < -10) return (short) sign;
            int full = mantissa | 0x800000;
            int shift = 14 - e;
            int half = full >>> shift;
            int remainder = full & ((1 << shift) - 1);
            int halfway = 1 << (shift - 1);
            if (remainder > halfway || (remainder == halfway && (half & 1) != 0)) half++;
            return (short) (sign | half);
        }
        int half = (e << 10) | (mantissa >>> 13);
        int remainder = mantissa & 0x1fff;
        if (remainder > 0x1000 || (remainder == 0x1000 && (half & 1) != 0)) half++;
        return (short) (sign | half);
    }

    // ---------------------------------------------------------------------------------------------
    // Protobuf parsing
    // ---------------------------------------------------------------------------------------------

    private static List<Field> parseFields(ByteBuffer buf, int start, int end) throws IOException {
        List<Field> fields = new ArrayList<>();
        int[] pos = {start};
        while (pos[0] < end) {
            int fieldStart = pos[0];
            long tag = readVarint(buf, pos, end);
            int number = (int) (tag >>> 3);
            int wireType = (int) (tag & 7);
            int valueStart;
            switch (wireType) {
                case WT_VARINT -> {
                    valueStart = pos[0];
                    readVarint(buf, pos, end);
                }
                case WT_I64 -> {
                    valueStart = pos[0];
                    pos[0] += 8;
                }
                case WT_LEN -> {
                    long len = readVarint(buf, pos, end);
                    valueStart = pos[0];
                    if (len < 0 || valueStart + len > end) throw new UnsupportedModelException("truncated field");
                    pos[0] = (int) (valueStart + len);
                }
                case WT_I32 -> {
                    valueStart = pos[0];
                    pos[0] += 4;
                }
                default -> throw new UnsupportedModelException("unsupported wire type " + wireType);
            }
            if (pos[0] > end) throw new UnsupportedModelException("truncated field");
            fields.add(new Field(number, wireType, fieldStart, valueStart, pos[0]));
        }
        return fields;
    }

    private static NodeInfo parseNode(ByteBuffer buf, Field nodeField) throws IOException {
        NodeInfo node = new NodeInfo();
        node.field = nodeField;
        for (Field f : parseFields(buf, nodeField.valueStart, nodeField.end)) {
            switch (f.number) {
                case 1 -> node.inputs.add(string(buf, f));
                case 2 -> node.outputs.add(string(buf, f));
                case 4 -> node.opType = string(buf, f);
                case 7 -> node.domain = string(buf, f);
                case 5 -> {
                    for (Field a : parseFields(buf, f.valueStart, f.end)) {
                        if (a.number == 6 || a.number == 11) node.hasSubgraph = true;
                    }
                }
                default -> {
                }
            }
        }
        return node;
    }

    private static TensorInfo parseTensor(ByteBuffer buf, Field tensorField) throws IOException {
        TensorInfo t = new TensorInfo();
        t.field = tensorField;
        for (Field f : parseFields(buf, tensorField.valueStart, tensorField.end)) {
            switch (f.number) {
                case 1 -> {
                    t.dims.add(f);
                    int[] pos = {f.valueStart};
                    if (f.wireType == WT_LEN) {
                        while (pos[0] < f.end) t.dimValues.add(readVarint(buf, pos, f.end));
                    } else {
                        t.dimValues.add(readVarint(buf, pos, f.end));
                    }
                }
                case 2 -> t.dataType = (int) readVarint(buf, new int[]{f.valueStart}, f.end);
                case 4 -> t.floatData.add(f);
                case 8 -> t.name = string(buf, f);
                case 9 -> t.rawData = f;
                case 13 -> t.external = true;
                case 14 -> t.dataLocation = (int) readVarint(buf, new int[]{f.valueStart}, f.end);
                case 3, 5, 6, 7, 10, 11 -> t.otherPayload = true;
                default -> {
                }
            }
        }
        if (t.name == null) t.name = "";
        return t;
    }

    private static String valueInfoName(ByteBuffer buf, Field valueInfo) throws IOException {
        for (Field f : parseFields(buf, valueInfo.valueStart, valueInfo.end)) {
            if (f.number == 1 && f.wireType == WT_LEN) return string(buf, f);
        }
        return null;
    }

    private static String string(ByteBuffer buf, Field f) {
        byte[] bytes = new byte[f.end - f.valueStart];
        buf.duplicate().position(f.valueStart).get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static long readVarint(ByteBuffer buf, int[] pos, int end) throws IOException {
        long result = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (pos[0] >= end) throw new UnsupportedModelException("truncated varint");
            byte b = buf.get(pos[0]++);
            result |= (long) (b & 0x7f) << shift;
            if ((b & 0x80) == 0) return result;
        }
        throw new UnsupportedModelException("malformed varint");
    }

    private static void writeVarint(OutputStream out, long value) throws IOException {
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }

    /** Small growable protobuf writer for the handful of new messages. */
    private static final class Bytes {
        private final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();

        void tag(int number, int wireType) throws IOException {
            writeVarint(out, ((long) number << 3) | wireType);
        }

        void varint(long value) throws IOException {
            writeVarint(out, value);
        }

        void varintField(int number, long value) throws IOException {
            tag(number, WT_VARINT);
            varint(value);
        }

        void string(int number, String value) throws IOException {
            message(number, value.getBytes(StandardCharsets.UTF_8));
        }

        void message(int number, byte[] payload) throws IOException {
            tag(number, WT_LEN);
            varint(payload.length);
            out.write(payload);
        }

        void slice(ByteBuffer buf, int start, int end) {
            byte[] bytes = new byte[end - start];
            buf.duplicate().position(start).get(bytes);
            out.write(bytes, 0, bytes.length);
        }

        byte[] toByteArray() {
            return out.toByteArray();
        }
    }

    /** {@code OnnxConvHalfPrecision <in.onnx> <out.onnx>}: offline rewrite, for testing. */
    public static void main(String[] args) throws IOException {
        long start = System.nanoTime();
        int n = rewrite(Path.of(args[0]), Path.of(args[1]));
        System.out.printf("converted %d Conv nodes in %d ms%n", n, (System.nanoTime() - start) / 1_000_000);
    }
}
