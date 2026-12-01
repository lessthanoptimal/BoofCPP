package org.boofcpp.feature;

import boofcv.abst.feature.detect.extract.ConfigExtract;
import boofcv.abst.feature.detect.extract.NonMaxSuppression;
import boofcv.struct.image.GrayF32;
import boofcv.struct.ListIntPoint2D;
import georegression.struct.packed.PackedArrayPoint2D_I16;

import java.util.Objects;

/// Native non-maximum suppression by blocks, BoofCV's NonMaxBlock, created by BoofCV's FactoryFeatureExtractor through
/// BOverrideFactoryFeatureExtractor with [#create]. From a radius of 4 up it searches in two passes, which finds the same
/// points faster.
///
/// The native code collects the points, then they're added to the storage after the search: copied straight into a
/// PackedArrayPoint2D_I16, which assumes opAdd appends to it, otherwise passed to opAdd one at a time in the order found
///
/// BOOFCPP_OVERRIDE BOverrideFactoryFeatureExtractor.nonmax
public class NativeNonMaxBlock<Storage> implements NonMaxSuppression<Storage> {
    private final boolean strict, detectMinimums, detectMaximums;
    private int radius, border;
    private float thresholdMin, thresholdMax;

    private Add<Storage> opAdd = ( a, b, c ) -> {throw new RuntimeException("Must specified storage access");};
    private Reset<Storage> opReset = ( a ) -> {throw new RuntimeException("Must specified storage access");};

    // Number of minimums and maximums the last search found
    private final int[] counts = new int[2];
    // x, y pairs of points copied from the native code, for storage other than PackedArrayPoint2D_I16
    private short[] points = new short[0];
    private final long nativePtr;

    /// @param strict Strict or relaxed rule, ConfigExtract.useStrictRule
    public NativeNonMaxBlock( boolean strict, boolean detectMinimums, boolean detectMaximums ) {
        this.strict = strict;
        this.detectMinimums = detectMinimums;
        this.detectMaximums = detectMaximums;
        nativePtr = nativeinit();
    }

    /// BoofCPPStrict's hook, configured as BoofCV's factory configures its NonMaxBlock
    public static <Storage> NativeNonMaxBlock<Storage> create( ConfigExtract config, float intensityScale ) {
        var alg = new NativeNonMaxBlock<Storage>(config.useStrictRule, config.detectMinimums, config.detectMaximums);
        alg.setSearchRadius(config.radius);
        alg.setThresholdMaximum(config.threshold/intensityScale);
        alg.setThresholdMinimum(-config.threshold/intensityScale);
        alg.setIgnoreBorder(config.ignoreBorder);
        return alg;
    }

    @Override public void storageAccess( Add<Storage> opAdd, Reset<Storage> opReset ) {
        this.opAdd = opAdd;
        this.opReset = opReset;
    }

    @Override public void process( GrayF32 intensity,
                                   ListIntPoint2D candidateMin, ListIntPoint2D candidateMax,
                                   Storage foundMin, Storage foundMax ) {
        if (detectMinimums)
            Objects.requireNonNull(foundMin);
        if (detectMaximums)
            Objects.requireNonNull(foundMax);
        nativeprocess(nativePtr, intensity, strict, detectMinimums, detectMaximums, radius, thresholdMin, thresholdMax,
                border, counts);
        if (foundMin != null)
            copy(false, counts[0], foundMin);
        if (foundMax != null)
            copy(true, counts[1], foundMax);
    }

    /// Resets 'found', then adds the last search's maximums or minimums
    @SuppressWarnings("unchecked")
    private void copy( boolean maximums, int count, Storage found ) {
        opReset.reset(found);
        if (found instanceof PackedArrayPoint2D_I16) {
            var packed = (PackedArrayPoint2D_I16)found;
            packed.resize(count);
            nativecopy(nativePtr, maximums, packed.getArray().data);
            return;
        }
        if (points.length < 2*count)
            points = new short[2*count];
        nativecopy(nativePtr, maximums, points);
        for (int i = 0; i < count; i++)
            opAdd.add(found, points[2*i], points[2*i + 1]);
    }

    @Override public boolean getUsesCandidates() {return false;}

    @Override public float getThresholdMinimum() {return thresholdMin;}

    @Override public float getThresholdMaximum() {return thresholdMax;}

    @Override public void setThresholdMinimum( float threshold ) {this.thresholdMin = threshold;}

    @Override public void setThresholdMaximum( float threshold ) {this.thresholdMax = threshold;}

    @Override public void setIgnoreBorder( int border ) {this.border = border;}

    @Override public int getIgnoreBorder() {return border;}

    @Override public void setSearchRadius( int radius ) {this.radius = radius;}

    @Override public int getSearchRadius() {return radius;}

    @Override public boolean canDetectMaximums() {return detectMaximums;}

    @Override public boolean canDetectMinimums() {return detectMinimums;}

    @Override protected void finalize() throws Throwable {
        nativedestroy(nativePtr);
        super.finalize();
    }

    private static native long nativeinit();

    private static native void nativedestroy( long ptr );

    private static native void nativeprocess( long ptr, GrayF32 intensity, boolean strict, boolean detectMinimums,
                                              boolean detectMaximums, int radius, float thresholdMin,
                                              float thresholdMax, int border, int[] counts );

    private static native void nativecopy( long ptr, boolean maximums, short[] dst );
}
