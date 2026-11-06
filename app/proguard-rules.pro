# Room
-keep class androidx.room.RoomDatabase { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.thecorner.**$$serializer { *; }
-keepclasseswithmembers class com.thecorner.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Hilt / Dagger
-keep class dagger.hilt.** { *; }
