// AGP 9.x уже содержит встроенный Kotlin для Android-модулей. Плагин kotlin("jvm") нужен только чистому модулю :core;
// если AGP тянет более новый Kotlin, Gradle автоматически поднимает версию до неё.
plugins {
    id("com.android.application") version "9.5.1" apply false
    kotlin("jvm") version "2.3.21" apply false
}
