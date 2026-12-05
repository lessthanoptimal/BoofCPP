# R8 and ProGuard apply these rules to any app that depends on BoofCPP. Its JNI code finds the classes, fields and
# methods below by name, so they must not be renamed or removed. A missing name throws an exception, which reaches the
# caller
-keep class org.boofcpp.** { *; }
-keep class boofcv.struct.image.ImageBase, boofcv.struct.image.Gray*, boofcv.struct.convolve.Kernel*,
    boofcv.struct.PackedSetsPoint2D_I32, boofcv.struct.BlockIndexLength, boofcv.struct.ConnectRule,
    boofcv.struct.ConfigLength, boofcv.struct.border.BorderType { *; }
-keep class boofcv.factory.disparity.Config*, boofcv.factory.disparity.DisparityError,
    boofcv.factory.transform.census.CensusVariants { *; }
-keep class org.ddogleg.struct.DogArray, org.ddogleg.struct.DogArray_I32 { *; }

# HookSelector sets BoofCV's BOverride fields by name, calls its hook interfaces through a Proxy, which R8 can't see,
# and names image types with getSimpleName()
-keep class boofcv.**.BOverride* { public static <fields>; }
-keep interface boofcv.**.BOverride*$* { *; }
-keepnames class boofcv.struct.image.**

# BoofCV's GConvertImage finds ConvertImage's methods by name, which the threshold and disparity hooks reach
-keepclassmembers class boofcv.core.image.ConvertImage { public static *; }
