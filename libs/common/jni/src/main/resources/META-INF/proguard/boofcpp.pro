# R8 and ProGuard apply these rules to any app that depends on BoofCPP. Its JNI code finds the classes, fields and
# methods below by name, so they must not be renamed or removed. BoofCV catches the exception a missing name causes
# and quietly uses its Java code instead
-keep class org.boofcpp.** { *; }
-keep class boofcv.struct.image.ImageBase, boofcv.struct.image.Gray*, boofcv.struct.convolve.Kernel*,
    boofcv.struct.PackedSetsPoint2D_I32, boofcv.struct.BlockIndexLength, boofcv.struct.ConnectRule,
    boofcv.struct.border.BorderType { *; }
-keep class boofcv.factory.disparity.Config*, boofcv.factory.disparity.DisparityError,
    boofcv.factory.transform.census.CensusVariants { *; }
-keep class org.ddogleg.struct.DogArray, org.ddogleg.struct.DogArray_I32 { *; }
