# Drift Launcher — R8 / ProGuard keep rules (release minification)
# Appended to the Android SDK proguard-android-optimize.txt configuration.

# Preserve generics, annotations, enclosing/inner classes, Kotlin metadata, and readable stack traces
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeInvisibleAnnotations, AnnotationDefault, SourceFile, LineNumberTable
-keep class kotlin.Metadata { *; }

# Respect AndroidX @Keep annotations
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Manifest entry points: MainActivity and LauncherNotificationListener
-keep public class com.madebykozo.driftlauncher.MainActivity {
    public <init>();
    public *;
    protected *;
}
-keep public class com.madebykozo.driftlauncher.service.LauncherNotificationListener {
    public <init>();
    public *;
    protected *;
}
-keep class com.madebykozo.driftlauncher.service.LauncherNotificationListener$* { *; }

# Domain models & enums (DataStore string enum serialization & Compose state stability)
-keep class com.madebykozo.driftlauncher.model.** { *; }
-keepclassmembers enum com.madebykozo.driftlauncher.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    public static kotlin.enums.EnumEntries getEntries();
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Haptic feedback controller & vibration drivers
-keep class com.madebykozo.driftlauncher.haptics.** { *; }

# AndroidX DataStore & Preferences (including embedded protobuf reflection)
-keep class androidx.datastore.** { *; }
-keep class androidx.datastore.preferences.** { *; }
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
    public static ** parseFrom(...);
    public static ** getDefaultInstance();
}

# Android AppWidget host / provider / view framework contracts
-keep class android.appwidget.** { *; }
-keep class * extends android.appwidget.AppWidgetHost { *; }
-keep class * extends android.appwidget.AppWidgetHostView { *; }
-keep class * extends android.appwidget.AppWidgetProviderInfo { *; }

# AndroidX Graphics Shapes (M3 Expressive RoundedPolygon / Morph geometry)
-keep class androidx.graphics.shapes.** { *; }

# Kotlin Coroutines (Main dispatcher & ServiceLoader entry points under R8 full mode)
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Compose, Material 3 & Android framework Parcelable / Serializable contracts
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
