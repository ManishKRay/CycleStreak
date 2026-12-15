# CycleStreak R8 / ProGuard future-proof release rules

# Preserve Room entities, DAOs, and generated implementations
-keep class com.example.data.*Entity { *; }
-keep class com.example.data.*Dao { *; }
-keep class com.example.data.TrackerDatabase* { *; }

# Preserve domain models & enums used in state and CSV/PDF exports
-keep class com.example.domain.** { *; }

# Preserve source file & line numbers for clean release diagnostics
-keepattributes SourceFile,LineNumberTable
