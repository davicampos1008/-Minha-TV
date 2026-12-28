# Keep Moshi @JsonClass generated adapters and models
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.Json <fields>;
}
-keepclassmembers class com.example.data.model.** { *; }

# Keep Room entities/DAOs and SQLite helpers
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.local.** { *; }

# Keep FileProvider, AndroidX Startup, and Media3/ExoPlayer reflection entry points
-keep class androidx.core.content.FileProvider { *; }
-keep class * implements androidx.startup.Initializer { *; }
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep OkHttp / Coil / Conscrypt optional reflection warnings suppressed
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn coil.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
