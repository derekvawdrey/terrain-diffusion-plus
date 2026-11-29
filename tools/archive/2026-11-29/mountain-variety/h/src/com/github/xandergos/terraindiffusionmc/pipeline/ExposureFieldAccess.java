package com.github.xandergos.terraindiffusionmc.pipeline;
public final class ExposureFieldAccess {
    public static float[] plane(ExposureField f, float[] elev, float[] pad, int i0, int j0, int H, int W, float px) {
        return ExposureField.exposurePlane(f, elev, pad, i0, j0, H, W, px);
    }
}
