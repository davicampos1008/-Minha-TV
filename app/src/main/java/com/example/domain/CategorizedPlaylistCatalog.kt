package com.example.domain

import com.example.data.local.PlaylistSourceEntity

enum class PlaylistLanguageSection(
    val title: String,
    val shortBadge: String,
) {
    PORTUGUESE("Português • Subcategorias", "PT-BR"),
    OTHER_LANGUAGES("Outras Línguas", "Outros idiomas"),
}

data class CategorizedPlaylistEntry(
    val id: String,
    val name: String,
    val subcategory: String,
    val url: String,
    val section: PlaylistLanguageSection,
    val languageFilter: LanguageFilterOption,
    val note: String,
    val autoSyncOnFirstBoot: Boolean = false,
)

/**
 * Curated, legal, public open-source IPTV playlists (iptv-org & Free-TV) organized into:
 * 1. Português — split into subcategories (Brasil Geral, Estados SP/RJ/MG, Portugal, Filmes, Séries, Animação, Esportes, Notícias, Documentários, Clássicos, Free-TV).
 * 2. Outras Línguas — separated by category, country, and international index.
 */
object CategorizedPlaylistCatalog {

    val ALL_ENTRIES: List<CategorizedPlaylistEntry> =
        listOf(
            // -------- 1. PORTUGUÊS (SUBCATEGORIAS) --------
            CategorizedPlaylistEntry(
                id = "pt_br_geral",
                name = "PT • Brasil (Geral)",
                subcategory = "Brasil Geral",
                url = "https://iptv-org.github.io/iptv/countries/br.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.ALL,
                note = "Canais abertos públicos do Brasil (iptv-org)",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_idioma_por",
                name = "PT • Idioma Português",
                subcategory = "Idioma Português",
                url = "https://iptv-org.github.io/iptv/languages/por.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.ALL,
                note = "Todos os canais públicos em português (iptv-org)",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_portugal",
                name = "PT • Portugal",
                subcategory = "Portugal",
                url = "https://iptv-org.github.io/iptv/countries/pt.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.ALL,
                note = "Canais abertos públicos de Portugal (iptv-org)",
            ),
            CategorizedPlaylistEntry(
                id = "pt_br_sp",
                name = "PT • Entretenimento (PT / LEG)",
                subcategory = "Entretenimento",
                url = "https://iptv-org.github.io/iptv/categories/entertainment.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais de entretenimento e variedades em Português",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_br_rj",
                name = "PT • Música (PT / LEG)",
                subcategory = "Música",
                url = "https://iptv-org.github.io/iptv/categories/music.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais musicais em Português",
            ),
            CategorizedPlaylistEntry(
                id = "pt_br_mg",
                name = "PT • Infantil & Kids (PT / LEG)",
                subcategory = "Infantil",
                url = "https://iptv-org.github.io/iptv/categories/kids.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais infantis em Português",
            ),
            CategorizedPlaylistEntry(
                id = "pt_filmes",
                name = "PT • Filmes Ao Vivo (PT / LEG)",
                subcategory = "Filmes & Séries",
                url = "https://iptv-org.github.io/iptv/categories/movies.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais de TV de filmes em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_series",
                name = "PT • Séries (PT / LEG)",
                subcategory = "Séries",
                url = "https://iptv-org.github.io/iptv/categories/series.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais de séries filtrados em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_animacao",
                name = "PT • Animação (PT / LEG)",
                subcategory = "Animação",
                url = "https://iptv-org.github.io/iptv/categories/animation.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Animação e desenhos filtrados em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_documentarios",
                name = "PT • Documentários (PT / LEG)",
                subcategory = "Documentários",
                url = "https://iptv-org.github.io/iptv/categories/documentary.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Documentários filtrados em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_esportes",
                name = "PT • Esportes (PT / LEG)",
                subcategory = "Esportes",
                url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Esportes filtrados em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_noticias",
                name = "PT • Notícias (PT / LEG)",
                subcategory = "Notícias",
                url = "https://iptv-org.github.io/iptv/categories/news.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Notícias filtradas em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_classicos",
                name = "PT • Clássicos (PT / LEG)",
                subcategory = "Clássicos",
                url = "https://iptv-org.github.io/iptv/categories/classic.m3u",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Clássicos filtrados em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),
            CategorizedPlaylistEntry(
                id = "pt_freetv",
                name = "PT • Free-TV Curada (PT / LEG)",
                subcategory = "Free-TV Curada",
                url = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
                section = PlaylistLanguageSection.PORTUGUESE,
                languageFilter = LanguageFilterOption.PT_AND_SUBTITLED,
                note = "Canais testados do Free-TV em Português e Legendados",
                autoSyncOnFirstBoot = true,
            ),

            // -------- 2. OUTRAS LÍNGUAS (SEPARADAS POR CATEGORIA / PAÍS) --------
            CategorizedPlaylistEntry(
                id = "other_filmes",
                name = "Outras Línguas • Filmes",
                subcategory = "Filmes",
                url = "https://iptv-org.github.io/iptv/categories/movies.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Canais internacionais de filmes (outros idiomas)",
            ),
            CategorizedPlaylistEntry(
                id = "other_series",
                name = "Outras Línguas • Séries",
                subcategory = "Séries",
                url = "https://iptv-org.github.io/iptv/categories/series.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Canais internacionais de séries (outros idiomas)",
            ),
            CategorizedPlaylistEntry(
                id = "other_classicos",
                name = "Outras Línguas • Clássicos",
                subcategory = "Clássicos",
                url = "https://iptv-org.github.io/iptv/categories/classic.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Canais internacionais clássicos",
            ),
            CategorizedPlaylistEntry(
                id = "other_documentarios",
                name = "Outras Línguas • Documentários",
                subcategory = "Documentários",
                url = "https://iptv-org.github.io/iptv/categories/documentary.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Documentários internacionais",
            ),
            CategorizedPlaylistEntry(
                id = "other_animacao",
                name = "Outras Línguas • Animação",
                subcategory = "Animação",
                url = "https://iptv-org.github.io/iptv/categories/animation.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Animação e desenhos internacionais",
            ),
            CategorizedPlaylistEntry(
                id = "other_esportes",
                name = "Outras Línguas • Esportes",
                subcategory = "Esportes",
                url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Esportes internacionais",
            ),
            CategorizedPlaylistEntry(
                id = "other_noticias",
                name = "Outras Línguas • Notícias",
                subcategory = "Notícias",
                url = "https://iptv-org.github.io/iptv/categories/news.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Notícias internacionais",
            ),
            CategorizedPlaylistEntry(
                id = "other_us",
                name = "Outras Línguas • Estados Unidos (US)",
                subcategory = "Estados Unidos (US)",
                url = "https://iptv-org.github.io/iptv/countries/us.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.ALL,
                note = "Canais públicos dos EUA (iptv-org)",
            ),
            CategorizedPlaylistEntry(
                id = "other_ar",
                name = "Outras Línguas • Argentina (AR)",
                subcategory = "Argentina (AR)",
                url = "https://iptv-org.github.io/iptv/countries/ar.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.ALL,
                note = "Canais públicos da Argentina (iptv-org)",
            ),
            CategorizedPlaylistEntry(
                id = "other_spa",
                name = "Outras Línguas • Espanhol (ES)",
                subcategory = "Espanhol (ES)",
                url = "https://iptv-org.github.io/iptv/languages/spa.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.ALL,
                note = "Canais públicos em espanhol (iptv-org)",
            ),
            CategorizedPlaylistEntry(
                id = "other_freetv",
                name = "Outras Línguas • Free-TV Internacional",
                subcategory = "Free-TV Internacional",
                url = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Canais curados internacionais do Free-TV",
            ),
            CategorizedPlaylistEntry(
                id = "other_index_cat",
                name = "Outras Línguas • Índice por Categoria",
                subcategory = "Índice por Categoria",
                url = "https://iptv-org.github.io/iptv/index.category.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Índice iptv-org agrupado por categoria",
            ),
            CategorizedPlaylistEntry(
                id = "other_index_country",
                name = "Outras Línguas • Índice por País",
                subcategory = "Índice por País",
                url = "https://iptv-org.github.io/iptv/index.country.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Índice iptv-org agrupado por país",
            ),
            CategorizedPlaylistEntry(
                id = "other_index_lang",
                name = "Outras Línguas • Índice por Idioma",
                subcategory = "Índice por Idioma",
                url = "https://iptv-org.github.io/iptv/index.language.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Índice iptv-org agrupado por idioma",
            ),
            CategorizedPlaylistEntry(
                id = "other_index_global",
                name = "Outras Línguas • Índice Global iptv-org",
                subcategory = "Índice Global",
                url = "https://iptv-org.github.io/iptv/index.m3u",
                section = PlaylistLanguageSection.OTHER_LANGUAGES,
                languageFilter = LanguageFilterOption.OTHER_ONLY,
                note = "Índice completo internacional (iptv-org)",
            ),
        )

    val PORTUGUESE_ENTRIES: List<CategorizedPlaylistEntry> =
        ALL_ENTRIES.filter { it.section == PlaylistLanguageSection.PORTUGUESE }

    val OTHER_LANGUAGE_ENTRIES: List<CategorizedPlaylistEntry> =
        ALL_ENTRIES.filter { it.section == PlaylistLanguageSection.OTHER_LANGUAGES }

    fun findEntryForSource(source: PlaylistSourceEntity): CategorizedPlaylistEntry? {
        val byName = ALL_ENTRIES.firstOrNull { it.name.equals(source.name, ignoreCase = true) }
        if (byName != null) return byName
        val url = source.sourceUrl?.trim().orEmpty()
        if (url.isBlank()) return null
        val sameUrl = ALL_ENTRIES.filter { it.url.equals(url, ignoreCase = true) }
        return if (sameUrl.size == 1) sameUrl.first() else null
    }

    fun classifySourceSection(source: PlaylistSourceEntity): PlaylistLanguageSection? {
        findEntryForSource(source)?.let { return it.section }
        if (source.name.startsWith("PT •", ignoreCase = true)) return PlaylistLanguageSection.PORTUGUESE
        if (source.name.startsWith("Outras Línguas •", ignoreCase = true)) return PlaylistLanguageSection.OTHER_LANGUAGES
        return null
    }

    /**
     * Prefixes channel group titles cleanly so Português subcategories and Outras Línguas
     * are visually separated inside any playlist.
     */
    fun formatCategorizedGroupTitle(
        rawGroup: String,
        classification: LanguageClassification,
        entry: CategorizedPlaylistEntry? = null,
    ): String {
        val cleanGroup = rawGroup.trim().ifBlank { entry?.subcategory ?: "Geral" }
        val alreadyPrefixed =
            cleanGroup.startsWith("PT •", ignoreCase = true) ||
                cleanGroup.startsWith("LEG •", ignoreCase = true) ||
                cleanGroup.startsWith("Outras Línguas •", ignoreCase = true)
        if (alreadyPrefixed) return cleanGroup

        return when {
            entry?.section == PlaylistLanguageSection.PORTUGUESE ->
                if (classification.isSubtitled && !classification.isPortuguese) "LEG • $cleanGroup"
                else "PT • $cleanGroup"
            entry?.section == PlaylistLanguageSection.OTHER_LANGUAGES ->
                "Outras Línguas • $cleanGroup"
            classification.isPortuguese -> "PT • $cleanGroup"
            classification.isSubtitled -> "LEG • $cleanGroup"
            else -> "Outras Línguas • $cleanGroup"
        }
    }
}
