import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
}

dependencies {
    testImplementation(kotlin("test"))
}

// Без jvmToolchain: берём JDK, на котором запущен Gradle (встроенный JBR Android Studio), и целимся в 17 —
// так модуль подключается к Android-приложению без загрузки тулчейнов.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "failed")
        showStandardStreams = true   // печатаем статистику фаззинга и прогонов автопилота
    }
}

// Пересобрать готовый файл темы меню (он лежит в приложении, чтобы музыка стартовала мгновенно, а не считалась на часах):
//   .\gradlew.bat :core:renderTheme
// Тест ThemeAssetTest следит, чтобы файл совпадал с тем, что строит ChiptuneSynth.
tasks.register<JavaExec>("renderTheme") {
    group = "labyrinth"
    description = "Пересобирает menu_theme.wav и victory_theme.wav в app/src/main/res/raw из ChiptuneSynth"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("labyrinth.core.RenderThemeKt")
    args(rootProject.file("app/src/main/res/raw").absolutePath)
}
