# CellSense ProGuard / R8 Rules

# Keep annotations & generics metadata for Hilt, Room, and Serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Kotlinx Serialization (Nav3 keys & @Serializable models)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cellsense.**$$serializer { *; }
-keepclasseswithmembers class com.cellsense.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

# Hilt / Dagger & @HiltWorker (DataRetentionWorker)
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepclassmembers class * {
    @androidx.hilt.work.AssistedInject <init>(...);
}

# Room Database & generated DAO implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Jetpack Glance AppWidgets & ActionCallbacks
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}
# Prevent R8 horizontal class merging so GlanceAppWidget.updateAll() keeps distinct javaClass per preset.
-keep class * extends com.cellsense.feature.widget.BaseCellSenseTelemetryWidget {
    public <init>();
}
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class com.cellsense.feature.widget.data.CellSenseWidgetEntryPoint { *; }
