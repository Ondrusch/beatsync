# BeatSync Android — Regras R8 / ProGuard (preserva 100% das funcionalidades)

# YoutubeDL-Android + FFmpeg + Jackson (usado internamente pelo youtubedl-android)
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.yausername.**
-dontwarn com.fasterxml.jackson.**

# Ponte JavaScript do navegador interno (BrowserExploreScreen)
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Componentes Android (Workers, Services, Receivers, Widget)
-keep class com.beatsync.app.AutoSyncWorker { *; }
-keep class com.beatsync.app.SyncTileService { *; }
-keep class com.beatsync.app.BluetoothAutoPlayReceiver { *; }
-keep class com.beatsync.app.BeatSyncWidgetProvider { *; }
-keep class com.beatsync.app.DownloadForegroundService { *; }
-keep class com.beatsync.app.MediaPlaybackService { *; }

# Modelos de dados do BeatSync
-keep class com.beatsync.app.data.** { *; }

# Dependências opcionais de rede/JVM que não existem no Android
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn java.lang.invoke.**
-dontwarn com.google.zxing.**
