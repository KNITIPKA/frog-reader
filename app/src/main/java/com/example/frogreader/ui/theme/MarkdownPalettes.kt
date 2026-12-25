package com.example.frogreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.example.frogreader.data.AppTheme

/** Semantic callout accent bar, container background, and title ink for Markdown callouts. */
@Immutable
data class MarkdownCalloutColors(
    val accent: Color,
    val background: Color,
    val titleColor: Color,
)

/** Semantic syntax-highlighting and diff colors for Markdown code blocks. */
@Immutable
data class MarkdownSyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val type: Color,
    val function: Color,
    val operator: Color,
    val attribute: Color,
    val diffAdded: Color,
    val diffDeleted: Color,
    val diffAddedBg: Color,
    val diffDeletedBg: Color,
)

/** Canonical Obsidian highlight palette keys supported on [com.example.frogreader.ui.reader.ReaderColors]. */
val MARKDOWN_HIGHLIGHT_KEYS: List<String> = listOf(
    "default",
    "red",
    "orange",
    "yellow",
    "green",
    "blue",
    "purple",
)

/** Canonical Obsidian callout types supported on [com.example.frogreader.ui.reader.ReaderColors]. */
val MARKDOWN_CALLOUT_TYPES: List<String> = listOf(
    "note",
    "abstract",
    "info",
    "todo",
    "tip",
    "success",
    "question",
    "warning",
    "failure",
    "danger",
    "bug",
    "example",
    "quote",
)

/** Maps any Obsidian callout type or alias (case-insensitive) to one of [MARKDOWN_CALLOUT_TYPES]. */
fun canonicalMarkdownCalloutType(type: String?): String = when (type?.trim()?.lowercase()) {
    "abstract", "summary", "tldr",
    "резюме", "підсумок", "итог", "podsumowanie",
    "zusammenfassung", "résumé", "resumen", "resumo", "riassunto", "özet",
    "摘要", "总结", "總結", "要約", "まとめ", "요약", "ملخص" -> "abstract"

    "info",
    "інфо", "інформація", "инфо", "информация", "informacja",
    "information", "información", "informação", "informazione", "bilgi",
    "信息", "資訊", "情報", "정보", "معلومات" -> "info"

    "todo",
    "завдання", "задача", "zadanie", "aufgabe", "tâche", "tarea", "tarefa",
    "待办", "待辦", "할일" -> "todo"

    "tip", "hint", "important",
    "порада", "совет", "важливо", "важно",
    "wskazówka", "porada", "ważne",
    "tipp", "wichtig", "astuce", "conseil", "consejo", "importante",
    "dica", "consiglio", "suggerimento", "ipucu", "önemli",
    "提示", "技巧", "重要", "ヒント", "팁", "중요", "نصيحة", "مهم" -> "tip"

    "success", "check", "done",
    "успіх", "успех", "готово", "sukces", "gotowe",
    "erfolg", "erledigt", "succès", "terminé", "éxito", "hecho",
    "sucesso", "concluído", "successo", "fatto", "başarı",
    "成功", "完成", "完了", "성공", "완료", "نجاح" -> "success"

    "question", "help", "faq",
    "питання", "вопрос", "допомога", "помощь", "pytanie", "pomoc",
    "frage", "hilfe", "aide", "pregunta", "ayuda", "pergunta", "ajuda",
    "domanda", "aiuto", "soru", "yardım",
    "问题", "問題", "帮助", "幫助", "質問", "ヘルプ", "질문", "도움말",
    "سؤال", "مساعدة" -> "question"

    "warning", "caution", "attention",
    "увага", "попередження", "внимание", "предупреждение",
    "uwaga", "ostrzeżenie", "achtung", "warnung", "vorsicht",
    "avertissement", "atención", "advertencia", "aviso",
    "atenção", "attenzione", "avvertenza", "dikkat", "uyarı",
    "注意", "警告", "주의", "경고", "تحذير", "تنبيه" -> "warning"

    "failure", "fail", "missing",
    "помилка", "неудача", "échec", "fallo", "falha",
    "失败", "失敗", "실패", "فشل" -> "failure"

    "danger", "error",
    "небезпека", "небезпечно", "опасность", "опасно", "ошибка",
    "błąd", "niebezpieczeństwo", "fehler", "gefahr", "erreur",
    "peligro", "erro", "perigo", "errore", "pericolo", "hata", "tehlike",
    "错误", "錯誤", "危险", "危險", "エラー", "危険", "오류", "위험",
    "خطأ", "خطر" -> "danger"

    "bug", "баг" -> "bug"

    "example",
    "приклад", "пример", "przykład", "beispiel", "exemple",
    "ejemplo", "exemplo", "esempio", "örnek",
    "示例", "例子", "例", "예시", "예제", "مثال" -> "example"

    "quote", "cite",
    "цитата", "cytat", "zitat", "citation", "cita", "citação",
    "citazione", "alıntı", "引用", "인용", "اقتباس" -> "quote"

    else -> "note"
}

/** An Obsidian canvas drawn as one more page of the app: its board is the page, its cards are the app's cards. */
@Immutable
data class MarkdownCanvasPalette(
    val board: Color,
    val dot: Color,
    val card: Color,
    /** A quiet fill inside a card. See-through, so it stays in the tone of a colored one. */
    val inset: Color,
    /** Lines of tables and rules inside a card, see-through as well. */
    val line: Color,
    val group: Color,
    val ink: Color,
    val quietInk: Color,
    val edge: Color,
    /** JSON Canvas 1.0 preset accents ("1" red through "6" purple). */
    val presetColors: Map<Int, Color>,
) {
    /** A fill that carries the color its author gave a card or a label. */
    fun tinted(fill: Color, accent: Color?): Color = if (accent == null) fill else lerp(fill, accent, if (board.luminance() > .5f) .17f else .24f)

    /** The same for a group: paler, because colored cards lie on it. */
    fun groupFill(accent: Color?): Color = if (accent == null) group else lerp(group, accent, if (board.luminance() > .5f) .1f else .13f)
}

private val LightCanvasPresets = mapOf(
    1 to Color(0xFFC43446), 2 to Color(0xFFC25C10), 3 to Color(0xFF946E08),
    4 to Color(0xFF1F7848), 5 to Color(0xFF137585), 6 to Color(0xFF6B42B4),
)
private val DarkCanvasPresets = mapOf(
    1 to Color(0xFFFA7075), 2 to Color(0xFFF29E52), 3 to Color(0xFFE6C960),
    4 to Color(0xFF6ED897), 5 to Color(0xFF5ECBD8), 6 to Color(0xFFBA98F6),
)

/** Everything comes from the one [scheme] in use, so fills and inks can never belong to two different themes. */
internal fun canvasPaletteFor(scheme: ColorScheme): MarkdownCanvasPalette {
    val board = scheme.surface
    val light = board.luminance() > .5f
    // Between the page and a card in the dark, a shade under the page in the light: cards stand out on both.
    val group = if (light) lerp(board, scheme.onSurface, .05f) else lerp(board, scheme.cardSurface, .5f)
    return MarkdownCanvasPalette(
        board = board,
        dot = lerp(board, scheme.onSurfaceVariant, if (light) .3f else .26f),
        card = scheme.cardSurface,
        inset = scheme.onSurface.copy(alpha = .07f),
        line = scheme.onSurface.copy(alpha = .16f),
        group = group,
        ink = scheme.onSurface,
        quietInk = scheme.onSurfaceVariant,
        edge = ensureOpaqueThemeContrast(scheme.onSurfaceVariant, 3.2f, scheme.onSurface, listOf(board, group)),
        presetColors = if (light) LightCanvasPresets else DarkCanvasPresets,
    )
}

/** Internal Markdown reading-surface palette bundle keeping all hex literals in Theme.kt. */
@Immutable
internal data class MarkdownReaderPalette(
    val markdownHighlights: Map<String, Color>,
    val markdownCallouts: Map<String, MarkdownCalloutColors>,
    val markdownSyntax: MarkdownSyntaxColors,
    val codeBlockBackground: Color,
    val codeBlockBorder: Color,
    val codeHeaderBackground: Color,
    val codeHeaderText: Color,
    val tagPillBackground: Color,
    val tagPillText: Color,
    val tagPillBorder: Color,
    val kbdBackground: Color,
    val kbdBorder: Color,
    val kbdText: Color,
    val propertiesBackground: Color,
    val propertiesBorder: Color,
    val propertiesKeyText: Color,
    val unresolvedLinkText: Color,
    val embedCardBackground: Color,
    val embedCardBorder: Color,
)

private val LightMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFFFFF0A0),
        "red" to Color(0xFFFDD5D5),
        "orange" to Color(0xFFFFE0B8),
        "yellow" to Color(0xFFFDE882),
        "green" to Color(0xFFD0F0DB),
        "blue" to Color(0xFFD2E8FC),
        "purple" to Color(0xFFE7D8FA),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF2B5EA7),
            background = Color(0xFFEFF4FC),
            titleColor = Color(0xFF1D447C),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF15727E),
            background = Color(0xFFECF7F8),
            titleColor = Color(0xFF0E5660),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF22689E),
            background = Color(0xFFEEF5FB),
            titleColor = Color(0xFF174E78),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF2E61B8),
            background = Color(0xFFEFF4FD),
            titleColor = Color(0xFF1F478B),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF1A7562),
            background = Color(0xFFECF7F4),
            titleColor = Color(0xFF125749),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF246B50),
            background = Color(0xFFEDF7F1),
            titleColor = Color(0xFF1B523D),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFF8F6210),
            background = Color(0xFFFBF6E9),
            titleColor = Color(0xFF6B4909),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFFA85212),
            background = Color(0xFFFCF3EB),
            titleColor = Color(0xFF7D3C0B),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFFAC3838),
            background = Color(0xFFFCF0F0),
            titleColor = Color(0xFF822727),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFFA62639),
            background = Color(0xFFFBEFF1),
            titleColor = Color(0xFF7D1B2A),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFF9E2B68),
            background = Color(0xFFFBF0F6),
            titleColor = Color(0xFF781E4E),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFF6440A6),
            background = Color(0xFFF4F0FA),
            titleColor = Color(0xFF4A2E7E),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF5C666E),
            background = Color(0xFFF4F6F7),
            titleColor = Color(0xFF414A52),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFF7A2899),
        string = Color(0xFF1B6B46),
        number = Color(0xFF9C4908),
        comment = Color(0xFF556169),
        type = Color(0xFF0D676F),
        function = Color(0xFF1D53A6),
        operator = Color(0xFF3B4854),
        attribute = Color(0xFF982758),
        diffAdded = Color(0xFF166534),
        diffDeleted = Color(0xFF9E2626),
        diffAddedBg = Color(0xFFDCF5E5),
        diffDeletedBg = Color(0xFFFCE0E0),
    ),
    codeBlockBackground = Color(0xFFF4F6F8),
    codeBlockBorder = Color(0xFF7F8488),
    codeHeaderBackground = LightColorScheme.surfaceContainerHigh,
    codeHeaderText = Color(0xFF4F5A55),
    tagPillBackground = LightColorScheme.primaryContainer,
    tagPillText = LightColorScheme.onPrimaryContainer,
    tagPillBorder = Color(0xFF3E7B61),
    kbdBackground = LightColorScheme.surfaceContainer,
    kbdBorder = Color(0xFF7F8488),
    kbdText = LightColorScheme.onSurface,
    propertiesBackground = LightColorScheme.surface,
    propertiesBorder = Color(0xFF7F8488),
    propertiesKeyText = LightColorScheme.onSurfaceVariant,
    unresolvedLinkText = Color(0xFF546070),
    embedCardBackground = LightColorScheme.surface,
    embedCardBorder = Color(0xFF7F8488),
)

private val BeigeMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFFF2DA86),
        "red" to Color(0xFFF3C8C2),
        "orange" to Color(0xFFF4CF9E),
        "yellow" to Color(0xFFEED87B),
        "green" to Color(0xFFC8E2C6),
        "blue" to Color(0xFFC6DBE9),
        "purple" to Color(0xFFDDCCE6),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF2C588C),
            background = Color(0xFFE7ECF0),
            titleColor = Color(0xFF1F426B),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF1E6770),
            background = Color(0xFFE5EFEF),
            titleColor = Color(0xFF144F57),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF275E87),
            background = Color(0xFFE6EDF2),
            titleColor = Color(0xFF1B4769),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF32589C),
            background = Color(0xFFE9ECF3),
            titleColor = Color(0xFF234178),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF226A58),
            background = Color(0xFFE6EFEA),
            titleColor = Color(0xFF175042),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF2B6443),
            background = Color(0xFFE7EFE6),
            titleColor = Color(0xFF1F4C32),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFF82590E),
            background = Color(0xFFF5ECD4),
            titleColor = Color(0xFF614107),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFF964912),
            background = Color(0xFFF7E7D5),
            titleColor = Color(0xFF70350A),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFF99342F),
            background = Color(0xFFF7E3DC),
            titleColor = Color(0xFF752521),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFF942636),
            background = Color(0xFFF7E1DF),
            titleColor = Color(0xFF701B27),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFF8B2B5C),
            background = Color(0xFFF5E2E7),
            titleColor = Color(0xFF6A1E45),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFF5E3C8C),
            background = Color(0xFFEFE6F1),
            titleColor = Color(0xFF462B6B),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF6A5B4B),
            background = Color(0xFFECE2D3),
            titleColor = Color(0xFF4F4235),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFF6C2B7E),
        string = Color(0xFF235A37),
        number = Color(0xFF84420A),
        comment = Color(0xFF5A4C3E),
        type = Color(0xFF16575F),
        function = Color(0xFF224A86),
        operator = Color(0xFF42362B),
        attribute = Color(0xFF84284C),
        diffAdded = Color(0xFF1B5630),
        diffDeleted = Color(0xFF8A2521),
        diffAddedBg = Color(0xFFD6E6CE),
        diffDeletedBg = Color(0xFFF1D2C9),
    ),
    codeBlockBackground = Color(0xFFEBE0D0),
    codeBlockBorder = Color(0xFF7E6C58),
    codeHeaderBackground = Color(0xFFE3D6C4),
    codeHeaderText = Color(0xFF594A3A),
    tagPillBackground = Color(0xFFE8D7C2),
    tagPillText = BeigeColorScheme.onPrimaryContainer,
    tagPillBorder = BeigeColorScheme.primary,
    kbdBackground = Color(0xFFEAE0D0),
    kbdBorder = Color(0xFF7E6C58),
    kbdText = BeigeColorScheme.onSurface,
    propertiesBackground = BeigeColorScheme.surfaceContainer,
    propertiesBorder = Color(0xFF7E6C58),
    propertiesKeyText = Color(0xFF5E4E3E),
    unresolvedLinkText = Color(0xFF605142),
    embedCardBackground = BeigeColorScheme.surfaceContainer,
    embedCardBorder = Color(0xFF7E6C58),
)

private val MidnightMarkdownReaderPalette = MarkdownReaderPalette(
    markdownHighlights = mapOf(
        "default" to Color(0xFF6E5A18),
        "red" to Color(0xFF9B3C3C),
        "orange" to Color(0xFF884F1C),
        "yellow" to Color(0xFF6D5F16),
        "green" to Color(0xFF236942),
        "blue" to Color(0xFF2C5F94),
        "purple" to Color(0xFF6B4C9C),
    ),
    markdownCallouts = mapOf(
        "note" to MarkdownCalloutColors(
            accent = Color(0xFF72A8F2),
            background = Color(0xFF101824),
            titleColor = Color(0xFF9BC2F8),
        ),
        "abstract" to MarkdownCalloutColors(
            accent = Color(0xFF5CC8D4),
            background = Color(0xFF0E1C1F),
            titleColor = Color(0xFF8ADCE5),
        ),
        "info" to MarkdownCalloutColors(
            accent = Color(0xFF68B2E8),
            background = Color(0xFF0F1A22),
            titleColor = Color(0xFF94CAF2),
        ),
        "todo" to MarkdownCalloutColors(
            accent = Color(0xFF78A4F5),
            background = Color(0xFF111826),
            titleColor = Color(0xFFA2C0F9),
        ),
        "tip" to MarkdownCalloutColors(
            accent = Color(0xFF5CD0B4),
            background = Color(0xFF0E1D1A),
            titleColor = Color(0xFF8BE2CC),
        ),
        "success" to MarkdownCalloutColors(
            accent = Color(0xFF6ED494),
            background = Color(0xFF0F1E16),
            titleColor = Color(0xFF98E4B4),
        ),
        "question" to MarkdownCalloutColors(
            accent = Color(0xFFE4BA62),
            background = Color(0xFF1E190E),
            titleColor = Color(0xFFF0D18D),
        ),
        "warning" to MarkdownCalloutColors(
            accent = Color(0xFFED9E58),
            background = Color(0xFF21160E),
            titleColor = Color(0xFFF5BA84),
        ),
        "failure" to MarkdownCalloutColors(
            accent = Color(0xFFF28282),
            background = Color(0xFF221212),
            titleColor = Color(0xFFF8A6A6),
        ),
        "danger" to MarkdownCalloutColors(
            accent = Color(0xFFF47B8E),
            background = Color(0xFF231115),
            titleColor = Color(0xFFF9A2B0),
        ),
        "bug" to MarkdownCalloutColors(
            accent = Color(0xFFEC82BA),
            background = Color(0xFF22121B),
            titleColor = Color(0xFFF5A7D0),
        ),
        "example" to MarkdownCalloutColors(
            accent = Color(0xFFB898F0),
            background = Color(0xFF191424),
            titleColor = Color(0xFFCEB7F7),
        ),
        "quote" to MarkdownCalloutColors(
            accent = Color(0xFF9CA3AB),
            background = Color(0xFF17191B),
            titleColor = Color(0xFFC4CCD4),
        ),
    ),
    markdownSyntax = MarkdownSyntaxColors(
        keyword = Color(0xFFC9A4F8),
        string = Color(0xFF7DD89E),
        number = Color(0xFFF2B872),
        comment = Color(0xFF97A2AB),
        type = Color(0xFF72D2DB),
        function = Color(0xFF85BCF8),
        operator = Color(0xFFC4CCD4),
        attribute = Color(0xFFF299B8),
        diffAdded = Color(0xFF7BE0A0),
        diffDeleted = Color(0xFFFF9B98),
        diffAddedBg = Color(0xFF143321),
        diffDeletedBg = Color(0xFF3B191B),
    ),
    codeBlockBackground = MidnightColorScheme.surfaceContainer,
    codeBlockBorder = Color(0xFF667369),
    codeHeaderBackground = MidnightColorScheme.surfaceContainerHigh,
    codeHeaderText = Color(0xFFB4C0B5),
    tagPillBackground = Color(0xFF172B20),
    tagPillText = Color(0xFF8AE0A8),
    tagPillBorder = Color(0xFF54966C),
    kbdBackground = MidnightColorScheme.surfaceContainerHigh,
    kbdBorder = Color(0xFF667369),
    kbdText = MidnightColorScheme.onSurface,
    propertiesBackground = MidnightColorScheme.surfaceContainerLowest,
    propertiesBorder = Color(0xFF667369),
    propertiesKeyText = Color(0xFFA3B0A2),
    unresolvedLinkText = Color(0xFF98A69B),
    embedCardBackground = MidnightColorScheme.surfaceContainerLowest,
    embedCardBorder = Color(0xFF667369),
)

private fun themeContrastRatio(foreground: Color, background: Color): Float {
    val fg = foreground.compositeOver(background).luminance()
    val bg = background.luminance()
    return (maxOf(fg, bg) + 0.05f) / (minOf(fg, bg) + 0.05f)
}

private fun ensureOpaqueThemeContrast(
    preferred: Color,
    minimum: Float,
    fallback: Color,
    backgrounds: List<Color>,
): Color {
    val primaryBackdrop = backgrounds.first()
    val opaquePreferred = if (preferred.alpha >= 1f) preferred else preferred.compositeOver(primaryBackdrop)
    if (backgrounds.all { themeContrastRatio(opaquePreferred, it) >= minimum }) {
        return opaquePreferred
    }
    return if (fallback.alpha >= 1f) fallback else fallback.compositeOver(primaryBackdrop)
}

/**
 * Resolves semantic Markdown reading-surface colors for [theme] and [chromeScheme].
 *
 * Beige ([AppTheme.SEPIA]) always uses its fixed warm palette, even when Material You is active.
 * Dynamic Light and Midnight retain calibrated semantic hues (highlights, callouts, syntax) for
 * the fixed reading paper while deriving neutral code/card containers and tag pills from
 * [chromeScheme] so fixed forest/sage chrome never leaks into Material You.
 */
internal fun markdownReaderPaletteFor(
    theme: AppTheme,
    chromeScheme: ColorScheme,
): MarkdownReaderPalette {
    if (theme == AppTheme.SEPIA) return BeigeMarkdownReaderPalette
    val fixedScheme = colorSchemeFor(theme)
    val base = if (theme.isDark()) MidnightMarkdownReaderPalette else LightMarkdownReaderPalette
    if (chromeScheme == fixedScheme && theme != AppTheme.DUSK) return base

    val pageBackground = theme.readingPageBackground
    val dark = theme.isDark()
    val codeBg = chromeScheme.surfaceContainerLow
    val codeHeaderBg = chromeScheme.surfaceContainerHigh
    val kbdBg = if (dark) chromeScheme.surfaceContainerHigh else chromeScheme.surfaceContainerLow
    val cardBg = chromeScheme.surfaceContainerLow
    val tagBg = chromeScheme.primaryContainer

    val codeBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(codeBg, codeHeaderBg, pageBackground),
    )
    val cardBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(cardBg, pageBackground),
    )
    val kbdBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.outline,
        minimum = 3f,
        fallback = chromeScheme.onSurfaceVariant,
        backgrounds = listOf(kbdBg, pageBackground),
    )
    val tagBorder = ensureOpaqueThemeContrast(
        preferred = chromeScheme.primary,
        minimum = 3f,
        fallback = chromeScheme.onPrimaryContainer,
        backgrounds = listOf(tagBg, pageBackground),
    )

    return base.copy(
        codeBlockBackground = codeBg,
        codeBlockBorder = codeBorder,
        codeHeaderBackground = codeHeaderBg,
        codeHeaderText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(codeHeaderBg),
        ),
        tagPillBackground = tagBg,
        tagPillText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onPrimaryContainer,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(tagBg),
        ),
        tagPillBorder = tagBorder,
        kbdBackground = kbdBg,
        kbdBorder = kbdBorder,
        kbdText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurface,
            minimum = 4.5f,
            fallback = fixedScheme.onSurface,
            backgrounds = listOf(kbdBg),
        ),
        propertiesBackground = cardBg,
        propertiesBorder = cardBorder,
        propertiesKeyText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = chromeScheme.onSurface,
            backgrounds = listOf(cardBg),
        ),
        unresolvedLinkText = ensureOpaqueThemeContrast(
            preferred = chromeScheme.onSurfaceVariant,
            minimum = 4.5f,
            fallback = fixedScheme.onSurfaceVariant,
            backgrounds = listOf(pageBackground),
        ),
        embedCardBackground = cardBg,
        embedCardBorder = cardBorder,
    )
}
