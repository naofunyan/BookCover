# Preserve line numbers and source filenames for readable crash stack traces (local & Sentry)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Android entry points referenced by manifest or reflection
-keep class com.booxcover.app.BooxCoverApplication { *; }
-keep class com.booxcover.app.MainActivity { *; }
-keep class com.booxcover.app.LegacyUiActivity { *; }
-keep class com.booxcover.app.service.** { *; }

# Keep enum values used with enumValueOf<T>() / valueOf() in SyncPreferences
-keepclassmembers enum com.booxcover.app.preferences.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep OnboardingStage enum used with saved stage names
-keepclassmembers enum com.booxcover.app.ui.screens.OnboardingStage {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Strip verbose and debug logs in release builds so book titles/paths never leak to logcat
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
