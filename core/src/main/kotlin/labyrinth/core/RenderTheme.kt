package labyrinth.core

import java.io.File

/**
 * Собирает готовые файлы тем для приложения: `gradlew :core:renderTheme`
 * (или java … RenderThemeKt <папка res/raw>). Пишет menu_theme.wav и victory_theme.wav.
 */
fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: error("укажите папку app/src/main/res/raw"))
    dir.mkdirs()
    for ((name, song) in listOf("menu_theme.wav" to ChiptuneSynth.Songs.MENU, "victory_theme.wav" to ChiptuneSynth.Songs.VICTORY)) {
        val f = File(dir, name)
        f.writeBytes(ChiptuneSynth.toWav(ChiptuneSynth.render(song)))
        println("записано ${f.length()} байт: ${f.path}")
    }
}
