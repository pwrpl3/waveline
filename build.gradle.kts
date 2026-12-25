// Top-level build file: plugin versions only.
// Chaquopy 17.2 supports AGP 8.9-8.13 and 9.0-9.5; AGP 8.13 keeps the classic
// "kotlin-android" setup, which is the most widely tested combination with Chaquopy.
plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("com.chaquo.python") version "17.2.0" apply false
}
