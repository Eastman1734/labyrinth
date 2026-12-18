package dev.labyrinth.watch

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.window.OnBackInvokedDispatcher

class MainActivity : Activity() {
    private lateinit var root: AppRoot

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        // Музыка — самое первое действие при запуске (до постройки экранов), чтобы звук шёл вместе с заставкой.
        // Играет при каждом новом запуске приложения; поворот/пересоздание с сохранённым состоянием её не перезапускают.
        val music = ThemePlayer(this, R.raw.menu_theme, labyrinth.core.ChiptuneSynth.Songs.MENU, 30_500)
        if (savedInstanceState == null && prefs.music) music.start()

        root = AppRoot(this, prefs, music) { finish() }
        setContentView(root)
        root.begin()
        // targetSdk 36: onBackPressed() больше не вызывается, нужен OnBackInvokedCallback
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { if (!root.onBack()) finish() }
        }
    }

    override fun onResume() { super.onResume(); root.onResume() }

    override fun onPause() { root.onPause(); super.onPause() }

    @Deprecated("для API < 33")
    override fun onBackPressed() { if (!root.onBack()) super.onBackPressed() }
}
