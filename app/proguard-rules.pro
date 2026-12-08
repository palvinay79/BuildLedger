# Keep line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve @Keep annotated Firebase / Firestore data classes and members
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keepattributes *Annotation*

# Preserve Firestore POJOs and @IgnoreExtraProperties models
-keep @com.google.firebase.firestore.IgnoreExtraProperties class * { *; }
-keep class com.example.data.auth.UserProfileDocument { *; }

# Preserve Room entities, converters, and database constructor
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep class com.example.data.local.Converters { *; }

# Preserve WorkManager CoroutineWorker constructor invoked via reflection
-keep class com.example.domain.notifications.NotificationCheckWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Preserve enum values() / valueOf() used in Room TypeConverters and Firestore sync
-keepclassmembers enum com.example.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve AdMob / UMP native ad view classes
-keep class com.google.android.gms.ads.** { *; }
-keep class com.google.android.ump.** { *; }
-keep class com.example.ads.TouchClippedAdContainer { *; }
