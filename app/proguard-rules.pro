# Proguard rules for TulsuSchedule
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class ru.tulsu.schedule.data.model.** { *; }
