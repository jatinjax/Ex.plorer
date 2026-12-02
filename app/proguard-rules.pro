# ProGuard / R8 rules for Ex.plorer (com.ex.plorer) release build

# Preserve clean stack traces for Google Play Console crash reporting
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# junrar (RAR archive parser) & transitive SLF4J API
-keep class com.github.junrar.** { *; }
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**

# Apache Commons Compress + Tukaani XZ (7-Zip archive extract/compress)
-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.io.**
-dontwarn java.nio.file.**

# Room persisted storage index database & generated implementations
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.example.data.index.** { *; }
