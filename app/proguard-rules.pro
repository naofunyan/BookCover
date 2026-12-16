# Preserve line numbers and source filenames for readable crash stack traces (local & Sentry)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Android entry points referenced by manifest or reflection
-keep class com.naofunyan.bookcover.BookCoverApplication { *; }
-keep class com.naofunyan.bookcover.MainActivity { *; }
-keep class com.naofunyan.bookcover.service.** { *; }

# Keep enum values used with enumValueOf<T>() / valueOf() in SyncPreferences
-keepclassmembers enum com.naofunyan.bookcover.preferences.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep OnboardingStage enum used with saved stage names
-keepclassmembers enum com.naofunyan.bookcover.ui.screens.OnboardingStage {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Strip verbose, debug, and info logs in release builds so book titles/paths never leak to logcat
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
