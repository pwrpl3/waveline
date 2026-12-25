# Chaquopy calls into Kotlin through reflection (e.g. the download progress listener).
-keep class com.plauto.waveline.data.Downloader$Listener { *; }
-keep class * implements com.plauto.waveline.data.Downloader$Listener { *; }
-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**

