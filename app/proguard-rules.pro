# osmdroid ships optional integrations we don't use.
-dontwarn org.osmdroid.**
# Strip verbose/debug logging from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
