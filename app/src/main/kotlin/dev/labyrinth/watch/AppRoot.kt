package dev.labyrinth.watch

import android.content.Context
import android.graphics.Color
import android.widget.FrameLayout
import dev.labyrinth.watch.ListMenuView.Item
import dev.labyrinth.watch.ListMenuView.Kind
import labyrinth.core.ChiptuneSynth
import labyrinth.core.DifficultyPalette
import labyrinth.core.I18n
import labyrinth.core.Lang
import labyrinth.core.LevelCatalog
import labyrinth.core.LevelDef
import labyrinth.core.Progress
import labyrinth.core.S
import labyrinth.core.Strings
import labyrinth.core.SuperMode
import java.util.Locale

/**
 * Корень приложения: заставка → главное меню → {уровни, «Супер-игра», настройки, о программе, финал} → игра ↔ пауза.
 * Язык — 10 языков (по системе или вручную); все тексты строятся из таблицы ядра [Strings] при каждом показе экрана,
 * поэтому смена языка перерисовывает меню на лету. Все ручки «ощущения» — только в «Настройках».
 *
 * Музыка: тема меню играет один раз при запуске (её стартует MainActivity до постройки экранов); победная — в финальном
 * мультике после прохождения всех 30 уровней.
 */
class AppRoot(context: Context, private val prefs: Prefs, private val music: ThemePlayer, private val quit: () -> Unit) : FrameLayout(context) {

    private enum class Screen { LOGO, MAIN, LEVELS, SETTINGS, ABOUT, GAME, PAUSE, ENDING }

    private var i18n: I18n = resolveLang()
    private val game = GameView(context, prefs)
    private val menu = ListMenuView(context)
    private val logo = LogoView(context)
    private val cutscene = CutsceneView(context)
    private val victory = ThemePlayer(context, R.raw.victory_theme, ChiptuneSynth.Songs.VICTORY, 20_500)
    private val progress = Progress.parse(prefs.progress)

    private var screen = Screen.LOGO
    private var menuParent = Screen.MAIN              // куда возвращает «назад» из уровней/настроек/о программе (главное меню или пауза)
    private var running = false
    private var resetProgressArmedUntil = 0L
    private var superRunSeed = 0L
    private var pendingEnding = false
    private val autoAdvance = Runnable { if (screen == Screen.LOGO) toMain() }
    private val nextLevelRunnable = Runnable { goNext() }

    init {
        setBackgroundColor(Color.BLACK)
        addView(game); addView(menu); addView(cutscene); addView(logo)
        game.visibility = GONE; menu.visibility = GONE; cutscene.visibility = GONE
        game.onWin = { def, ms -> handleWin(def, ms) }
        game.onTapPause = { showPause() }
        logo.setOnClickListener { if (screen == Screen.LOGO) toMain() }
        applyLanguage()
    }

    private fun tr(key: S, vararg args: Any) = i18n.t(key, *args)

    // ---- язык --------------------------------------------------------------------------------------------------
    private fun resolveLang(): I18n =
        I18n(if (prefs.lang == "auto") Lang.fromCode(Locale.getDefault().language) else Lang.fromCode(prefs.lang))

    /** Применить язык из настроек: пересобрать всё, что показывает текст. */
    private fun applyLanguage() {
        i18n = resolveLang()
        game.i18n = i18n
        cutscene.i18n = i18n
        logo.hint = tr(S.TAP_TO_START)
        when (screen) {
            Screen.MAIN -> show(tr(S.APP_NAME), mainItems(), keepScroll = true)
            Screen.LEVELS -> show(tr(S.LEVELS), levelItems(), keepScroll = true, dim = menuParent == Screen.PAUSE)
            Screen.SETTINGS -> show(tr(S.SETTINGS), settingsItems(), keepScroll = true, dim = menuParent == Screen.PAUSE)
            Screen.ABOUT -> show(tr(S.ABOUT), aboutItems(), keepScroll = true, dim = menuParent == Screen.PAUSE)
            Screen.PAUSE -> show(tr(S.PAUSE), pauseItems(), keepScroll = true, dim = true)
            else -> {}
        }
    }

    // ---- жизненный цикл ------------------------------------------------------------------------------------
    fun begin() {
        screen = Screen.LOGO
        logo.visibility = VISIBLE
        logo.start()
        removeCallbacks(autoAdvance)
        postDelayed(autoAdvance, LOGO_MS)
    }

    fun onResume() {
        running = true
        if (screen == Screen.GAME) game.start()
        if (screen == Screen.ENDING) toMain()          // из фоновой работы мультик не возобновляем
    }

    fun onPause() { running = false; game.stop(); cutscene.stop(); music.stop(); victory.stop() }

    /** true — обработано; false — выходить из приложения. */
    fun onBack(): Boolean = when (screen) {
        Screen.LOGO -> { toMain(); true }
        Screen.MAIN -> false
        Screen.LEVELS, Screen.SETTINGS, Screen.ABOUT -> { if (menuParent == Screen.PAUSE) showPause() else toMain(); true }
        Screen.GAME -> { showPause(); true }
        Screen.PAUSE -> { resumeGame(); true }
        Screen.ENDING -> { toMain(); true }
    }

    // ---- переходы ------------------------------------------------------------------------------------------
    private fun toMain() {
        removeCallbacks(autoAdvance); removeCallbacks(nextLevelRunnable)
        screen = Screen.MAIN; menuParent = Screen.MAIN
        keepScreenOn = false
        game.stop(); game.visibility = GONE
        cutscene.stop(); cutscene.visibility = GONE; victory.stop()
        if (logo.visibility == VISIBLE) { logo.visibility = GONE; logo.release() }
        show(tr(S.APP_NAME), mainItems())
    }

    private fun show(title: String, items: List<Item>, scrollTo: Int = 0, dim: Boolean = false, keepScroll: Boolean = false) {
        menu.visibility = VISIBLE
        menu.setBackgroundColor(if (dim) 0xE6000000.toInt() else Color.BLACK)
        menu.setContent(title, items, scrollTo, keepScroll)
    }

    private fun startLevel(def: LevelDef, transition: GameView.Transition) {
        music.stop(); victory.stop()
        removeCallbacks(nextLevelRunnable)
        android.util.Log.i("Labyrinth", "SETTINGS ${prefs.summary()}")
        screen = Screen.GAME
        keepScreenOn = true
        menu.visibility = GONE; cutscene.stop(); cutscene.visibility = GONE; game.visibility = VISIBLE
        game.applySettings()
        game.i18n = i18n
        game.showLevel(def, transition)
        if (running) game.start()
    }

    private fun startSuper() {
        superRunSeed = System.nanoTime()
        startLevel(SuperMode.level(superRunSeed, 1), GameView.Transition.FLIP_IN)
    }

    private fun showPause() {
        removeCallbacks(nextLevelRunnable)
        screen = Screen.PAUSE; menuParent = Screen.PAUSE
        keepScreenOn = false
        game.stop()
        show(tr(S.PAUSE), pauseItems(), dim = true)
    }

    private fun resumeGame() {
        screen = Screen.GAME
        keepScreenOn = true
        menu.visibility = GONE
        game.applySettings()
        game.start()
    }

    private fun openLevels() { screen = Screen.LEVELS; show(tr(S.LEVELS), levelItems(), scrollTo = levelScrollIndex(), dim = menuParent == Screen.PAUSE) }
    private fun openSettings() { screen = Screen.SETTINGS; show(tr(S.SETTINGS), settingsItems(), dim = menuParent == Screen.PAUSE) }
    private fun openAbout() { screen = Screen.ABOUT; show(tr(S.ABOUT), aboutItems(), dim = menuParent == Screen.PAUSE) }

    /** Финал: пиксельный мультик с победной музыкой. */
    private fun startEnding() {
        removeCallbacks(nextLevelRunnable)
        music.stop(); victory.stop()
        game.stop(); game.visibility = GONE; menu.visibility = GONE
        screen = Screen.ENDING
        keepScreenOn = true
        prefs.endingSeen = true
        cutscene.i18n = i18n
        cutscene.visibility = VISIBLE
        cutscene.onFinished = { toMain() }
        if (prefs.music) victory.start()
        cutscene.start()
    }

    private fun handleWin(def: LevelDef, ms: Int): GameView.WinResult {
        removeCallbacks(nextLevelRunnable)
        postDelayed(nextLevelRunnable, WIN_PAUSE_MS)
        if (def.isSuper) {
            val n = def.superIndex
            val record = n > prefs.superBest
            if (record) prefs.superBest = n
            return GameView.WinResult(record, tr(S.SUPER_STREAK, n))
        }
        val record = progress.record(def.index, ms)
        prefs.progress = progress.serialize()
        if (progress.completedCount() >= LevelCatalog.COUNT && !prefs.endingSeen) pendingEnding = true
        return GameView.WinResult(record, if (record) tr(S.NEW_RECORD) else tr(S.DONE))
    }

    private fun goNext() {
        if (screen != Screen.GAME) return
        val cur = game.level
        if (cur.isSuper) { game.showLevel(SuperMode.level(superRunSeed, cur.superIndex + 1), GameView.Transition.FLIP); return }
        if (pendingEnding) { pendingEnding = false; startEnding(); return }
        val next = cur.index + 1
        if (next < LevelCatalog.COUNT) game.showLevel(LevelCatalog.byIndex(next), GameView.Transition.FLIP) else toMain()
    }

    // ---- содержимое меню -----------------------------------------------------------------------------------
    private fun mainItems(): List<Item> = buildList {
        add(Item(Kind.ROW, tr(S.PLAY), sub = {
            val i = progress.nextUnfinished()
            if (progress.completedCount() == 0) tr(S.PLAY_FROM, LevelCatalog.byIndex(0).label) else tr(S.PLAY_LEVEL, LevelCatalog.byIndex(i).label)
        }, onTap = { startLevel(LevelCatalog.byIndex(progress.nextUnfinished()), GameView.Transition.FLIP_IN) }))
        add(Item(Kind.ROW, tr(S.LEVELS), sub = { tr(S.LEVELS_DONE, progress.completedCount(), LevelCatalog.COUNT) }, onTap = { menuParent = Screen.MAIN; openLevels() }))
        add(Item(Kind.ROW, tr(S.SUPER_MODE), sub = { if (prefs.superBest > 0) tr(S.SUPER_BEST, prefs.superBest) else tr(S.SUPER_SUB) }, onTap = { startSuper() }))
        add(Item(Kind.ROW, tr(S.SETTINGS), onTap = { menuParent = Screen.MAIN; openSettings() }))
        add(Item(Kind.ROW, tr(S.ABOUT), onTap = { menuParent = Screen.MAIN; openAbout() }))
        if (progress.completedCount() >= LevelCatalog.COUNT || prefs.endingSeen) add(Item(Kind.ROW, tr(S.WATCH_ENDING), onTap = { startEnding() }))
    }

    private fun pauseItems(): List<Item> = buildList {
        add(Item(Kind.ROW, tr(S.RESUME), onTap = { resumeGame() }))
        add(Item(Kind.ROW, tr(S.RESTART), sub = { tr(S.PLAY_LEVEL, game.level.label) },
            onTap = { menu.visibility = GONE; screen = Screen.GAME; keepScreenOn = true; game.applySettings(); game.restart(); game.start() }))
        if (!game.level.isSuper) add(Item(Kind.ROW, tr(S.LEVELS), onTap = { openLevels() }))
        add(Item(Kind.ROW, tr(S.SETTINGS), onTap = { openSettings() }))
        add(Item(Kind.ROW, tr(S.TO_MENU), onTap = { toMain() }))
    }

    private fun levelScrollIndex(): Int {
        val target = if (menuParent == Screen.PAUSE && !game.level.isSuper) game.level.index else progress.nextUnfinished()
        return 1 + (target / LevelCatalog.PER_TIER + 1) + target
    }

    private fun levelItems(): List<Item> {
        val list = ArrayList<Item>()
        list += Item(Kind.ROW, tr(S.BACK), onTap = { onBack() })
        for (tier in 0 until LevelCatalog.TIERS) {
            list += Item(Kind.HEADER, tr(S.TIER, tier + 1, LevelCatalog.ringsForTier(tier)))
            for (def in LevelCatalog.levels.filter { it.tier == tier }) {
                list += Item(Kind.ROW, def.label, accent = DifficultyPalette.accent(def.difficulty),
                    sub = { progress.bestMs(def.index)?.let { tr(S.BEST, i18n.time(it)) } ?: tr(S.NOT_DONE) },
                    onTap = { startLevel(def, GameView.Transition.FLIP_IN) })
            }
        }
        return list
    }

    private fun aboutItems(): List<Item> {
        val version = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        return listOf(
            Item(Kind.ROW, tr(S.BACK), onTap = { onBack() }),
            Item(Kind.ROW, tr(S.APP_NAME), sub = { tr(S.ABOUT_VERSION, version) }),
            Item(Kind.HEADER, tr(S.ABOUT_AUTHORS)),
            Item(Kind.ROW, Strings.AUTHORS),
            Item(Kind.HEADER, tr(S.ABOUT_LICENSE)),
            Item(Kind.ROW, tr(S.ABOUT_LICENSE_VALUE)),
        )
    }

    private fun settingsItems(): List<Item> {
        fun changed() { game.applySettings(); menu.refresh() }
        fun num(label: String, get: () -> Double, set: (Double) -> Unit, min: Double, max: Double, step: Double, fmt: String) =
            Item(Kind.STEPPER, label, sub = { fmt.format(get()) }, onStep = { dir ->
                val steps = Math.round((get() - min) / step).toInt() + dir
                set((min + steps * step).coerceIn(min, max)); changed()
            })
        fun flag(label: String, get: () -> Boolean, set: (Boolean) -> Unit, on: String = tr(S.V_ON), off: String = tr(S.V_OFF)) =
            Item(Kind.STEPPER, label, sub = { if (get()) on else off }, onStep = { set(!get()); changed() }, onTap = { set(!get()); changed() })

        val langOptions = listOf("auto") + Lang.values().map { it.code }
        val language = Item(Kind.STEPPER, tr(S.S_LANGUAGE), sub = {
            if (prefs.lang == "auto") tr(S.V_AUTO) else Lang.fromCode(prefs.lang).nativeName
        }, onStep = { dir ->
            val i = langOptions.indexOf(prefs.lang).coerceAtLeast(0)
            prefs.lang = langOptions[(i + dir + langOptions.size) % langOptions.size]
            applyLanguage()
        })

        return listOf(
            Item(Kind.ROW, tr(S.BACK), onTap = { onBack() }),
            language,
            Item(Kind.HEADER, tr(S.G_SOUND)),
            flag(tr(S.S_MUSIC), { prefs.music }, { prefs.music = it; if (!it) { music.stop(); victory.stop() } }),
            flag(tr(S.S_VIBRO), { prefs.vibro }, { prefs.vibro = it }),
            num(tr(S.S_VIBRO_THR), { prefs.vibroThreshold }, { prefs.vibroThreshold = it }, 200.0, 1500.0, 100.0, "%.0f"),
            num(tr(S.S_VIBRO_STR), { prefs.vibroStrength.toDouble() }, { prefs.vibroStrength = it.toInt() }, 1.0, 5.0, 1.0, "%.0f"),
            Item(Kind.HEADER, tr(S.G_CONTROL)),
            flag(tr(S.S_SENSOR), { prefs.calm }, { prefs.calm = it }, on = "CALM", off = "LIVE"),
            flag(tr(S.S_AUTOZERO), { prefs.autoZero }, { prefs.autoZero = it }),
            Item(Kind.HEADER, tr(S.G_PHYSICS)),
            num(tr(S.S_GRAVITY), { prefs.gravity }, { prefs.gravity = it }, 0.5, 4.0, 0.1, "%.1f"),
            num(tr(S.S_WALLFRIC), { prefs.wallFriction }, { prefs.wallFriction = it }, 0.0, 0.30, 0.01, "%.2f"),
            num(tr(S.S_BOUNCE), { prefs.restitution }, { prefs.restitution = it }, 0.0, 0.80, 0.05, "%.2f"),
            num(tr(S.S_ROLLRES), { prefs.rolling }, { prefs.rolling = it }, 0.0, 0.030, 0.002, "%.3f"),
            Item(Kind.HEADER, tr(S.G_GRAPHICS)),
            num(tr(S.S_PARALLAX), { prefs.parallax }, { prefs.parallax = it }, 0.0, 4.0, 0.2, "%.1f"),
            Item(Kind.HEADER, tr(S.G_POWER)),
            flag(tr(S.S_SENSOR_RATE), { prefs.sensorEco }, { prefs.sensorEco = it }, on = tr(S.V_50HZ), off = tr(S.V_100HZ)),
            flag(tr(S.S_IDLEGATE), { prefs.idleGate }, { prefs.idleGate = it }),
            num(tr(S.S_LAYERS), { prefs.layers.toDouble() }, { prefs.layers = it.toInt() }, 2.0, 4.0, 1.0, "%.0f"),
            Item(Kind.STEPPER, tr(S.S_WALLBRIGHT), sub = { "${Math.round(prefs.wallBrightness * 100)}%" }, onStep = { dir ->
                val steps = Math.round((prefs.wallBrightness - 0.4) / 0.1).toInt() + dir
                prefs.wallBrightness = (0.4 + steps * 0.1).coerceIn(0.4, 1.0); changed()
            }),
            Item(Kind.HEADER, tr(S.G_OTHER)),
            flag(tr(S.S_DEBUG), { prefs.debug }, { prefs.debug = it }),
            Item(Kind.ROW, tr(S.S_RESET_SETTINGS), onTap = { prefs.resetSettings(); applyLanguage(); changed() }),
            Item(Kind.ROW, tr(S.S_RESET_PROGRESS), sub = { if (System.currentTimeMillis() < resetProgressArmedUntil) tr(S.SUB_TAP_AGAIN) else tr(S.SUB_BEST_TIMES) }, onTap = {
                val now = System.currentTimeMillis()
                if (now < resetProgressArmedUntil) { prefs.resetProgress(); progress.clear(); resetProgressArmedUntil = 0L }
                else resetProgressArmedUntil = now + 4_000
                menu.refresh()
            }),
        )
    }

    private companion object {
        const val LOGO_MS = 3_200L
        const val WIN_PAUSE_MS = 2_300L
    }
}
