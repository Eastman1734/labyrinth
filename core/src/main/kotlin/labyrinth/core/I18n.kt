package labyrinth.core

/**
 * Языки интерфейса: английский, русский, испанский, французский, немецкий, португальский, итальянский,
 * китайский (упрощённый), японский, корейский. Порядок фиксирован: он же порядок колонок в таблице [Strings].
 */
enum class Lang(val code: String, val nativeName: String) {
    EN("en", "English"), RU("ru", "Русский"), ES("es", "Español"), FR("fr", "Français"), DE("de", "Deutsch"),
    PT("pt", "Português"), IT("it", "Italiano"), ZH("zh", "中文"), JA("ja", "日本語"), KO("ko", "한국어");

    companion object {
        /** Язык по коду локали («ru», «zh», «ko»…); неизвестный — английский. */
        fun fromCode(code: String?): Lang = values().firstOrNull { it.code.equals(code?.take(2), ignoreCase = true) } ?: EN
    }
}

/** Ключи строк интерфейса. Тексты — в [Strings]; тест гарантирует, что для каждого ключа есть все 10 переводов. */
enum class S {
    APP_NAME, PLAY, PLAY_FROM, PLAY_LEVEL, LEVELS, LEVELS_DONE, SETTINGS, ABOUT, SUPER_MODE, SUPER_SUB, SUPER_BEST, SUPER_STREAK,
    WATCH_ENDING, BACK, PAUSE, RESUME, RESTART, TO_MENU, TIER, BEST, NOT_DONE, LEVEL_BANNER, HOLD_STILL, ZERO_SET, TOO_STEEP,
    DONE, NEW_RECORD, TAP_TO_START, SECONDS,
    G_SOUND, G_CONTROL, G_PHYSICS, G_GRAPHICS, G_POWER, G_OTHER,
    S_LANGUAGE, S_MUSIC, S_VIBRO, S_VIBRO_THR, S_VIBRO_STR, S_SENSOR, S_AUTOZERO, S_GRAVITY, S_WALLFRIC, S_BOUNCE, S_ROLLRES,
    S_PARALLAX, S_SENSOR_RATE, S_IDLEGATE, S_WALLBRIGHT, S_LAYERS, S_DEBUG, S_RESET_SETTINGS, S_RESET_PROGRESS,
    V_AUTO, V_ON, V_OFF, V_50HZ, V_100HZ, SUB_BEST_TIMES, SUB_TAP_AGAIN,
    ABOUT_VERSION, ABOUT_AUTHORS, ABOUT_LICENSE, ABOUT_LICENSE_VALUE,
    END_TITLE, END_THE_END, END_TRY_SUPER, END_TAP,
}

/** Доступ к строкам на выбранном языке. Подстановки — {0}, {1}… (без локалезависимого String.format). */
class I18n(val lang: Lang) {
    fun t(key: S, vararg args: Any): String = Strings.text(lang, key, *args)

    /** Время прохождения: «12.3 с» / «12.3 s» / «12.3 秒»; от минуты — «1:15.0». */
    fun time(ms: Int): String = Progress.formatTime(ms, t(S.SECONDS))
}

object Strings {
    const val AUTHORS = "Alex Balin & Claude"        // имена не переводятся

    fun text(lang: Lang, key: S, vararg args: Any): String {
        var s = TABLE.getValue(key)[lang.ordinal]
        for ((i, a) in args.withIndex()) s = s.replace("{$i}", a.toString())
        return s
    }

    /** Колонки: en, ru, es, fr, de, pt, it, zh, ja, ko. */
    private fun row(vararg v: String): Array<String> { require(v.size == Lang.values().size) { "ожидалось ${Lang.values().size} переводов, получено ${v.size}: ${v.firstOrNull()}" }; return arrayOf(*v) }

    val TABLE: Map<S, Array<String>> = mapOf(
        S.APP_NAME to row("Labyrinth", "Лабиринт", "Laberinto", "Labyrinthe", "Labyrinth", "Labirinto", "Labirinto", "迷宫", "迷路", "미로"),
        S.PLAY to row("Play", "Играть", "Jugar", "Jouer", "Spielen", "Jogar", "Gioca", "开始游戏", "プレイ", "플레이"),
        S.PLAY_FROM to row("from level {0}", "с уровня {0}", "desde el nivel {0}", "dès le niveau {0}", "ab Level {0}", "do nível {0}", "dal livello {0}", "从第{0}关开始", "ステージ{0}から", "{0}단계부터"),
        S.PLAY_LEVEL to row("level {0}", "уровень {0}", "nivel {0}", "niveau {0}", "Level {0}", "nível {0}", "livello {0}", "第{0}关", "ステージ{0}", "{0}단계"),
        S.LEVELS to row("Levels", "Уровни", "Niveles", "Niveaux", "Level", "Níveis", "Livelli", "关卡", "ステージ", "레벨"),
        S.LEVELS_DONE to row("{0} of {1} done", "пройдено {0} из {1}", "{0} de {1} superados", "{0} sur {1} réussis", "{0} von {1} geschafft", "{0} de {1} concluídos", "{0} di {1} completati", "已通关 {0}/{1}", "クリア {0}/{1}", "{0}/{1} 클리어"),
        S.SETTINGS to row("Settings", "Настройки", "Ajustes", "Réglages", "Einstellungen", "Ajustes", "Impostazioni", "设置", "設定", "설정"),
        S.ABOUT to row("About", "О программе", "Acerca de", "À propos", "Info", "Sobre", "Info", "关于", "アプリ情報", "정보"),
        S.SUPER_MODE to row("Super game", "Супер-игра", "Súper juego", "Super-jeu", "Super-Spiel", "Super jogo", "Super gioco", "超级模式", "スーパーモード", "슈퍼 모드"),
        S.SUPER_SUB to row("endless hardest mazes", "бесконечные лабиринты", "laberintos sin fin", "labyrinthes infinis", "endlose Labyrinthe", "labirintos sem fim", "labirinti infiniti", "无尽高难迷宫", "無限の高難度迷路", "끝없는 미로"),
        S.SUPER_BEST to row("best streak {0}", "рекорд серии {0}", "mejor racha {0}", "meilleure série {0}", "Rekordserie {0}", "melhor sequência {0}", "serie record {0}", "最长连续 {0}", "最高連続 {0}", "최고 연속 {0}"),
        S.SUPER_STREAK to row("Streak {0}", "Серия {0}", "Racha {0}", "Série {0}", "Serie {0}", "Sequência {0}", "Serie {0}", "连续 {0}", "連続 {0}", "연속 {0}"),
        S.WATCH_ENDING to row("Watch the ending", "Смотреть финал", "Ver el final", "Voir la fin", "Ende ansehen", "Ver o final", "Guarda il finale", "观看结局", "エンディング", "엔딩 보기"),
        S.BACK to row("‹ Back", "‹ Назад", "‹ Atrás", "‹ Retour", "‹ Zurück", "‹ Voltar", "‹ Indietro", "‹ 返回", "‹ 戻る", "‹ 뒤로"),
        S.PAUSE to row("Pause", "Пауза", "Pausa", "Pause", "Pause", "Pausa", "Pausa", "暂停", "一時停止", "일시정지"),
        S.RESUME to row("Resume", "Продолжить", "Continuar", "Reprendre", "Weiter", "Continuar", "Riprendi", "继续", "再開", "계속"),
        S.RESTART to row("Restart", "Заново", "Reiniciar", "Recommencer", "Neustart", "Reiniciar", "Ricomincia", "重新开始", "やり直す", "다시 시작"),
        S.TO_MENU to row("To menu", "В меню", "Al menú", "Au menu", "Zum Menü", "Ao menu", "Al menu", "返回菜单", "メニューへ", "메뉴로"),
        S.TIER to row("Tier {0} · {1} rings", "Ступень {0} · {1} колец", "Etapa {0} · {1} anillos", "Palier {0} · {1} anneaux", "Stufe {0} · {1} Ringe", "Etapa {0} · {1} anéis", "Fase {0} · {1} anelli", "第{0}阶段 · {1}环", "第{0}段階 · {1}リング", "{0}단계 · {1}링"),
        S.BEST to row("best {0}", "лучшее {0}", "mejor {0}", "meilleur {0}", "Bestzeit {0}", "melhor {0}", "migliore {0}", "最佳 {0}", "ベスト {0}", "최고 {0}"),
        S.NOT_DONE to row("not completed", "не пройден", "sin superar", "non réussi", "nicht geschafft", "não concluído", "non completato", "未通关", "未クリア", "미클리어"),
        S.LEVEL_BANNER to row("Level {0}", "Уровень {0}", "Nivel {0}", "Niveau {0}", "Level {0}", "Nível {0}", "Livello {0}", "第{0}关", "ステージ{0}", "{0}단계"),
        S.HOLD_STILL to row("hold still…", "держите ровно…", "mantén firme…", "ne bougez pas…", "ruhig halten…", "segure firme…", "tieni fermo…", "请保持不动…", "動かさないで…", "가만히 계세요…"),
        S.ZERO_SET to row("zero set", "ноль принят", "cero fijado", "zéro défini", "Nullpunkt gesetzt", "zero definido", "zero impostato", "已校准", "基準を設定", "기준 설정됨"),
        S.TOO_STEEP to row("tilt too steep", "слишком крутой наклон", "inclinación excesiva", "inclinaison trop forte", "zu stark geneigt", "inclinação excessiva", "inclinazione eccessiva", "倾斜过大", "傾きすぎです", "너무 기울었어요"),
        S.DONE to row("Done!", "Готово!", "¡Listo!", "Bravo !", "Geschafft!", "Pronto!", "Fatto!", "完成！", "クリア！", "완료!"),
        S.NEW_RECORD to row("New record!", "Новый рекорд!", "¡Nuevo récord!", "Nouveau record !", "Neuer Rekord!", "Novo recorde!", "Nuovo record!", "新纪录！", "新記録！", "신기록!"),
        S.TAP_TO_START to row("tap to start", "коснитесь, чтобы начать", "toca para empezar", "touchez pour commencer", "zum Start tippen", "toque para começar", "tocca per iniziare", "点按开始", "タップして開始", "탭하여 시작"),
        S.SECONDS to row("s", "с", "s", "s", "s", "s", "s", "秒", "秒", "초"),
        S.G_SOUND to row("Sound & haptics", "Звук и вибро", "Sonido y vibración", "Son et vibration", "Ton & Haptik", "Som e vibração", "Audio e vibrazione", "声音与振动", "サウンドと振動", "소리 및 진동"),
        S.G_CONTROL to row("Controls", "Управление", "Control", "Commandes", "Steuerung", "Controle", "Controlli", "操控", "操作", "조작"),
        S.G_PHYSICS to row("Physics", "Физика", "Física", "Physique", "Physik", "Física", "Fisica", "物理", "物理", "물리"),
        S.G_GRAPHICS to row("Graphics", "Графика", "Gráficos", "Graphismes", "Grafik", "Gráficos", "Grafica", "画面", "グラフィック", "그래픽"),
        S.G_POWER to row("Power", "Энергия", "Energía", "Énergie", "Energie", "Energia", "Energia", "省电", "省電力", "전원"),
        S.G_OTHER to row("Other", "Прочее", "Otros", "Autres", "Sonstiges", "Outros", "Altro", "其他", "その他", "기타"),
        S.S_LANGUAGE to row("Language", "Язык", "Idioma", "Langue", "Sprache", "Idioma", "Lingua", "语言", "言語", "언어"),
        S.S_MUSIC to row("Music", "Музыка", "Música", "Musique", "Musik", "Música", "Musica", "音乐", "音楽", "음악"),
        S.S_VIBRO to row("Haptics on hits", "Вибро при ударах", "Vibración al chocar", "Vibration aux chocs", "Vibration bei Stößen", "Vibração nas batidas", "Vibrazione agli urti", "撞击振动", "衝突時の振動", "충돌 진동"),
        S.S_VIBRO_THR to row("Haptic threshold, px/s", "Порог вибро, px/с", "Umbral vibración, px/s", "Seuil vibration, px/s", "Vibrationsschwelle, px/s", "Limite vibração, px/s", "Soglia vibrazione, px/s", "振动阈值 px/s", "振動のしきい値 px/s", "진동 기준 px/s"),
        S.S_VIBRO_STR to row("Haptic strength", "Сила вибро", "Fuerza de vibración", "Force vibration", "Vibrationsstärke", "Força da vibração", "Forza vibrazione", "振动强度", "振動の強さ", "진동 세기"),
        S.S_SENSOR to row("Sensor: LIVE or CALM", "Датчик: LIVE или CALM", "Sensor: LIVE o CALM", "Capteur : LIVE ou CALM", "Sensor: LIVE oder CALM", "Sensor: LIVE ou CALM", "Sensore: LIVE o CALM", "传感器：LIVE 或 CALM", "センサー：LIVE / CALM", "센서: LIVE 또는 CALM"),
        S.S_AUTOZERO to row("Auto-zero at start", "Автонуль на старте", "Autocero al inicio", "Auto-zéro au départ", "Auto-Nullpunkt", "Zero automático", "Azzeramento auto", "起始自动校准", "開始時に自動校正", "시작 시 자동 보정"),
        S.S_GRAVITY to row("Gravity ×", "Тяжесть ×", "Gravedad ×", "Gravité ×", "Schwerkraft ×", "Gravidade ×", "Gravità ×", "重力 ×", "重力 ×", "중력 ×"),
        S.S_WALLFRIC to row("Wall friction", "Трение о стенку", "Fricción de pared", "Frottement du mur", "Wandreibung", "Atrito da parede", "Attrito parete", "墙壁摩擦", "壁の摩擦", "벽 마찰"),
        S.S_BOUNCE to row("Bounciness", "Упругость", "Elasticidad", "Élasticité", "Elastizität", "Elasticidade", "Elasticità", "弹性", "反発", "탄성"),
        S.S_ROLLRES to row("Rolling resistance", "Сопротивление качению", "Resistencia a rodar", "Résistance au roulement", "Rollwiderstand", "Resistência ao rolar", "Resistenza al rotolamento", "滚动阻力", "転がり抵抗", "구름 저항"),
        S.S_PARALLAX to row("Parallax ×", "Паралакс ×", "Paralaje ×", "Parallaxe ×", "Parallaxe ×", "Paralaxe ×", "Parallasse ×", "视差 ×", "視差 ×", "시차 ×"),
        S.S_SENSOR_RATE to row("Sensor rate", "Частота датчиков", "Frecuencia sensores", "Fréquence capteurs", "Sensorrate", "Taxa dos sensores", "Frequenza sensori", "传感器频率", "センサー頻度", "센서 주기"),
        S.S_IDLEGATE to row("Stop frames at rest", "Стоп кадров в покое", "Parar cuadros en reposo", "Pause images au repos", "Stopp bei Ruhe", "Parar quadros parado", "Stop frame a riposo", "静止时停帧", "静止時はコマ停止", "정지 시 프레임 중지"),
        S.S_WALLBRIGHT to row("Wall brightness", "Яркость стен", "Brillo de paredes", "Luminosité des murs", "Wandhelligkeit", "Brilho das paredes", "Luminosità pareti", "墙壁亮度", "壁の明るさ", "벽 밝기"),
        S.S_LAYERS to row("Wall layers", "Слои стенок", "Capas de pared", "Couches de mur", "Wandschichten", "Camadas da parede", "Strati parete", "墙壁层数", "壁のレイヤー数", "벽 레이어 수"),
        S.S_DEBUG to row("Diagnostics in game", "Диагностика в игре", "Diagnóstico en juego", "Diagnostic en jeu", "Diagnose im Spiel", "Diagnóstico no jogo", "Diagnostica in gioco", "游戏内诊断", "ゲーム内診断", "게임 내 진단"),
        S.S_RESET_SETTINGS to row("Reset settings", "Сбросить настройки", "Restablecer ajustes", "Réinitialiser réglages", "Standardwerte", "Redefinir ajustes", "Ripristina impostazioni", "重置设置", "設定をリセット", "설정 초기화"),
        S.S_RESET_PROGRESS to row("Reset progress", "Сбросить прогресс", "Borrar progreso", "Effacer progression", "Fortschritt löschen", "Apagar progresso", "Cancella progressi", "重置进度", "進行状況を消去", "진행 초기화"),
        S.V_AUTO to row("Auto", "Авто", "Auto", "Auto", "Auto", "Auto", "Auto", "自动", "自動", "자동"),
        S.V_ON to row("on", "вкл", "sí", "oui", "an", "sim", "on", "开", "オン", "켜짐"),
        S.V_OFF to row("off", "выкл", "no", "non", "aus", "não", "off", "关", "オフ", "꺼짐"),
        S.V_50HZ to row("50 Hz ECO", "50 Гц ЭКО", "50 Hz ECO", "50 Hz ECO", "50 Hz ECO", "50 Hz ECO", "50 Hz ECO", "50 Hz 节能", "50 Hz 省電力", "50 Hz 절전"),
        S.V_100HZ to row("100 Hz", "100 Гц", "100 Hz", "100 Hz", "100 Hz", "100 Hz", "100 Hz", "100 Hz", "100 Hz", "100 Hz"),
        S.SUB_BEST_TIMES to row("best times", "лучшие времена", "mejores tiempos", "meilleurs temps", "Bestzeiten", "melhores tempos", "migliori tempi", "最佳时间", "ベストタイム", "최고 기록"),
        S.SUB_TAP_AGAIN to row("tap again", "нажмите ещё раз", "toca otra vez", "touchez encore", "nochmal tippen", "toque de novo", "tocca ancora", "再点一次", "もう一度タップ", "한 번 더 탭"),
        S.ABOUT_VERSION to row("Version {0}", "Версия {0}", "Versión {0}", "Version {0}", "Version {0}", "Versão {0}", "Versione {0}", "版本 {0}", "バージョン {0}", "버전 {0}"),
        S.ABOUT_AUTHORS to row("Authors", "Авторы", "Autores", "Auteurs", "Autoren", "Autores", "Autori", "作者", "作者", "제작자"),
        S.ABOUT_LICENSE to row("License", "Лицензия", "Licencia", "Licence", "Lizenz", "Licença", "Licenza", "许可", "ライセンス", "라이선스"),
        S.ABOUT_LICENSE_VALUE to row("$1 per copy", "1 доллар за копию", "1 dólar por copia", "1 dollar par copie", "1 Dollar pro Kopie", "1 dólar por cópia", "1 dollaro a copia", "每份 1 美元", "1部につき1ドル", "사본당 1달러"),
        S.END_TITLE to row("All levels complete!", "Все уровни пройдены!", "¡Todos los niveles superados!", "Tous les niveaux réussis !", "Alle Level geschafft!", "Todos os níveis concluídos!", "Tutti i livelli completati!", "全部通关！", "全ステージクリア！", "모든 레벨 클리어!"),
        S.END_THE_END to row("The End", "Конец", "Fin", "Fin", "Ende", "Fim", "Fine", "完", "おわり", "끝"),
        S.END_TRY_SUPER to row("Try the Super game!", "Попробуйте Супер-игру!", "¡Prueba el Súper juego!", "Essayez le Super-jeu !", "Probier das Super-Spiel!", "Experimente o Super jogo!", "Prova il Super gioco!", "试试超级模式！", "スーパーモードに挑戦！", "슈퍼 모드에 도전!"),
        S.END_TAP to row("tap to continue", "коснитесь, чтобы продолжить", "toca para continuar", "touchez pour continuer", "zum Fortfahren tippen", "toque para continuar", "tocca per continuare", "点按继续", "タップして続行", "탭하여 계속"),
    )
}
