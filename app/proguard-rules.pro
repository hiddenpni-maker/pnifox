-keep class ir.pnifox.** { *; }
-keep class com.therealaleph.mhrv.** { *; }
-keep class ca.psiphon.** { *; }
-keep class core.** { *; }
-keep class go.** { *; }
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-dontwarn go.**
-dontwarn ca.psiphon.**
-dontwarn kotlinx.serialization.**
