# Sift uses no reflection-based serialization. Keep component classes referenced from the manifest
# (R8 does this automatically) and strip logging in release.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
