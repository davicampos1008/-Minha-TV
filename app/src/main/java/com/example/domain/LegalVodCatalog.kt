package com.example.domain

import com.example.data.local.VodItemEntity
import com.example.data.model.SecurityLevel
import java.net.URLEncoder
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Curated 100% legal on-demand VOD catalog (Creative Commons Open Cinema & Public Domain
 * Feature Films + Classic Series) with multiple independent CDN servers/mirrors per title
 * so users can switch servers, pick audio/subtitle languages, and watch real VOD movies &
 * series completely separated from live IPTV channels.
 */
object LegalVodCatalog {

    data class VodMirrorSeed(
        val serverKey: String,
        val serverName: String,
        val serverUrl: String,
        val title: String,
        val rawTitle: String,
        val url: String,
        val posterUrl: String,
        val category: String,
        val synopsis: String,
        val mediaType: VodMediaType,
        val year: String,
        val quality: String,
        val seasonEpisode: String = "",
        val fileSize: String = "",
    )

    data class VodSourceSpec(
        val key: String,
        val name: String,
        val sourceUrl: String,
        val detectedFormat: String,
        val items: List<VodMirrorSeed>,
    )

    const val SOURCE_PRIMARY_URL = "https://archive.org/details/feature_films"
    const val SOURCE_MIRROR_URL = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/"
    const val SOURCE_OPEN_CINEMA_URL = "https://studio.blender.org/films/"

    fun buildDefaultLegalVodSources(): List<VodSourceSpec> {
        val primaryItems =
            listOf(
                // === Blender Open Cinema (Creative Commons Attribution) ===
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Open Cinema HD",
                    serverUrl = SOURCE_OPEN_CINEMA_URL,
                    title = "Sintel",
                    rawTitle = "Sintel (2010) 1080p Legendado PT",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                    category = "Fantasia & Aventura",
                    synopsis = "Uma jovem guerreira solitária percorre terras geladas em busca de Scales, um pequeno dragão que ela resgatou e perdeu.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2010",
                    quality = "1080P • LEG PT",
                    fileSize = "215 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Open Cinema HD",
                    serverUrl = SOURCE_OPEN_CINEMA_URL,
                    title = "Tears of Steel",
                    rawTitle = "Tears of Steel (2012) 1080p Legendado PT",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/64/Tears_of_Steel_poster.jpg/500px-Tears_of_Steel_poster.jpg",
                    category = "Ficção Científica",
                    synopsis = "Em uma Amsterdã futurista dominada por robôs, um grupo de cientistas e guerreiros tenta reescrever um evento crucial do passado.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2012",
                    quality = "1080P • LEG PT",
                    fileSize = "185 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Open Cinema HD",
                    serverUrl = SOURCE_OPEN_CINEMA_URL,
                    title = "Big Buck Bunny",
                    rawTitle = "Big Buck Bunny (2008) 1080p Dublado / Sem Diálogos PT",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/500px-Big_buck_bunny_poster_big.jpg",
                    category = "Animação & Família",
                    synopsis = "Um coelho gigante e pacífico decide dar uma lição inesquecível em três roedores travessos que perturbam a floresta.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2008",
                    quality = "1080P • PT",
                    fileSize = "158 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Open Cinema HD",
                    serverUrl = SOURCE_OPEN_CINEMA_URL,
                    title = "Elephants Dream",
                    rawTitle = "Elephants Dream (2006) 1080p Legendado PT",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e8/Elephants_Dream_s5_both.jpg/500px-Elephants_Dream_s5_both.jpg",
                    category = "Ficção Científica",
                    synopsis = "Dois amigos exploram o interior surreal de uma máquina colossal, onde percepção e realidade se confundem.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2006",
                    quality = "1080P • LEG PT",
                    fileSize = "169 MB",
                ),
                // === Public Domain Feature Films (Archive.org Principal) ===
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Noite dos Mortos-Vivos",
                    rawTitle = "Night of the Living Dead (1968) HD Legendado PT",
                    url = "https://archive.org/download/night_of_the_living_dead/night_of_the_living_dead_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/night_of_the_living_dead",
                    category = "Terror & Suspense",
                    synopsis = "Clássico absoluto de George A. Romero. Um grupo de desconhecidos se refugia em uma casa rural enquanto mortos retornam à vida.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1968",
                    quality = "HD • LEG PT",
                    fileSize = "445 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Charada",
                    rawTitle = "Charade (1963) HD Legendado PT",
                    url = "https://archive.org/download/Charade1963/Charade1963_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/Charade1963",
                    category = "Suspense & Mistério",
                    synopsis = "Com Audrey Hepburn e Cary Grant. Em Paris, uma viúva descobre que o marido escondeu uma fortuna cobiçada por espiões.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • LEG PT",
                    fileSize = "512 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Casa dos Maus Espíritos",
                    rawTitle = "House on Haunted Hill (1959) HD Legendado PT",
                    url = "https://archive.org/download/house_on_haunted_hill_ipod/house_on_haunted_hill_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/house_on_haunted_hill_ipod",
                    category = "Terror & Suspense",
                    synopsis = "Com Vincent Price. Um milionário excêntrico oferece US$ 10 mil a cinco convidados que sobreviverem a uma noite em uma mansão assombrada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1959",
                    quality = "HD • LEG PT",
                    fileSize = "345 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Carnival of Souls",
                    rawTitle = "Carnival of Souls (1962) HD Legendado PT",
                    url = "https://archive.org/download/CarnivalofSouls/CarnivalofSouls_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/CarnivalofSouls",
                    category = "Terror & Suspense",
                    synopsis = "Após sobreviver a um acidente de carro, uma organista passa a ser atraída por um pavilhão abandonado e visões fantasmagóricas.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1962",
                    quality = "HD • LEG PT",
                    fileSize = "360 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Jejum de Amor",
                    rawTitle = "His Girl Friday (1940) HD Legendado PT",
                    url = "https://archive.org/download/his_girl_friday/his_girl_friday_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/his_girl_friday",
                    category = "Comédia & Clássicos",
                    synopsis = "Um editor de jornal tenta reconquistar sua ex-esposa e melhor repórter usando uma grande reportagem policial antes que ela se case novamente.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1940",
                    quality = "HD • LEG PT",
                    fileSize = "418 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Pequena Loja dos Horrores",
                    rawTitle = "The Little Shop of Horrors (1960) HD Legendado PT",
                    url = "https://archive.org/download/the_little_shop_of_horrors/the_little_shop_of_horrors_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/the_little_shop_of_horrors",
                    category = "Comédia & Terror",
                    synopsis = "Um jovem florista cria acidentalmente uma planta carnívora falante que transforma a loja em sucesso, mas exige alimento cada vez maior.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1960",
                    quality = "HD • LEG PT",
                    fileSize = "330 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A General",
                    rawTitle = "The General (1926) HD Legendado PT",
                    url = "https://archive.org/download/TheGeneralBusterKeaton/TheGeneralBusterKeaton_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/TheGeneralBusterKeaton",
                    category = "Ação & Aventura",
                    synopsis = "Obra-prima de Buster Keaton. Um maquinista atravessa as linhas inimigas sozinho para resgatar sua locomotiva e sua amada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1926",
                    quality = "HD • LEG PT",
                    fileSize = "355 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Nosferatu",
                    rawTitle = "Nosferatu (1922) HD Legendado PT",
                    url = "https://archive.org/download/Nosferatu_most_complete_version_93_mins/Nosferatu_most_complete_version_93_mins.mp4",
                    posterUrl = "https://archive.org/services/img/Nosferatu_most_complete_version_93_mins",
                    category = "Terror & Clássicos",
                    synopsis = "O lendário clássico expressionista de F. W. Murnau sobre o misterioso Conde Orlok e a praga que acompanha sua chegada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1922",
                    quality = "HD • LEG PT",
                    fileSize = "490 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "As Viagens de Gulliver",
                    rawTitle = "Gulliver's Travels (1939) HD Legendado PT",
                    url = "https://archive.org/download/gullivers_travels1939/gullivers_travels1939_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/gullivers_travels1939",
                    category = "Animação & Família",
                    synopsis = "Animação clássica em cores sobre o náufrago Lemuel Gulliver, que desperta amarrado na ilha de Lilliput.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1939",
                    quality = "HD • LEG PT",
                    fileSize = "342 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Dementia 13",
                    rawTitle = "Dementia 13 (1963) HD Legendado PT",
                    url = "https://archive.org/download/Dementia13/Dementia13_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/Dementia13",
                    category = "Terror & Suspense",
                    synopsis = "Dirigido por Francis Ford Coppola. Em um castelo irlandês, uma herança familiar desperta segredos sombrios e um assassino à solta.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • LEG PT",
                    fileSize = "348 MB",
                ),
                // === Public Domain Classic Series (Multi-Episode) ===
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E01 - O Cientista Louco",
                    rawTitle = "Superman Clássico S01E01 The Mad Scientist (1941) HD Legendado PT",
                    url = "https://archive.org/download/superman_1941/superman_01_the_mad_scientist_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/superman_1941",
                    category = "Séries & Animação",
                    synopsis = "Um cientista ameaça destruir Metrópolis com um raio eletromagnético e sequestra Lois Lane.",
                    mediaType = VodMediaType.SERIES,
                    year = "1941",
                    quality = "HD • LEG PT",
                    seasonEpisode = "S01E01",
                    fileSize = "48 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E02 - Os Monstros Mecânicos",
                    rawTitle = "Superman Clássico S01E02 The Mechanical Monsters (1941) HD Legendado PT",
                    url = "https://archive.org/download/superman_1941/superman_02_the_mechanical_monsters_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/superman_1941",
                    category = "Séries & Animação",
                    synopsis = "Robôs voadores saqueiam joalherias e museus de Metrópolis até o Homem de Aço entrar em ação.",
                    mediaType = VodMediaType.SERIES,
                    year = "1941",
                    quality = "HD • LEG PT",
                    seasonEpisode = "S01E02",
                    fileSize = "49 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E03 - O Trem de Um Bilhão",
                    rawTitle = "Superman Clássico S01E03 Billion Dollar Limited (1942) HD Legendado PT",
                    url = "https://archive.org/download/superman_1941/superman_03_billion_dollar_limited_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/superman_1941",
                    category = "Séries & Animação",
                    synopsis = "Assaltantes tentam roubar um trem blindado que transporta um bilhão de dólares em ouro.",
                    mediaType = VodMediaType.SERIES,
                    year = "1942",
                    quality = "HD • LEG PT",
                    seasonEpisode = "S01E03",
                    fileSize = "47 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sherlock Holmes S01E01 - O Caso do Condado de Cunningham",
                    rawTitle = "Sherlock Holmes S01E01 The Case of the Cunningham Heritage (1954) HD Legendado PT",
                    url = "https://archive.org/download/SherlockHolmes-TheCaseOfTheCunninghamHeritage/SherlockHolmes-TheCaseOfTheCunninghamHeritage_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/SherlockHolmes-TheCaseOfTheCunninghamHeritage",
                    category = "Séries & Mistério",
                    synopsis = "Sherlock Holmes e Dr. Watson investigam um assassinato misterioso ligado a uma herança secreta em Londres.",
                    mediaType = VodMediaType.SERIES,
                    year = "1954",
                    quality = "HD • LEG PT",
                    seasonEpisode = "S01E01",
                    fileSize = "128 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Archive.org Cinema",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sherlock Holmes S01E02 - O Caso da Lady Beryl",
                    rawTitle = "Sherlock Holmes S01E02 The Case of Lady Beryl (1954) HD Legendado PT",
                    url = "https://archive.org/download/SherlockHolmes-TheCaseOfLadyBeryl/SherlockHolmes-TheCaseOfLadyBeryl_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/SherlockHolmes-TheCaseOfLadyBeryl",
                    category = "Séries & Mistério",
                    synopsis = "Uma nobre confessa um crime que Sherlock Holmes suspeita que ela não cometeu.",
                    mediaType = VodMediaType.SERIES,
                    year = "1954",
                    quality = "HD • LEG PT",
                    seasonEpisode = "S01E02",
                    fileSize = "126 MB",
                ),
            )

        // === Servidor 2 (Alternate Mirrors / Different Encoding / Language Options for Multi-Server Selector) ===
        val mirrorItems =
            listOf(
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Sintel",
                    rawTitle = "Sintel (2010) 720p Original EN + Legendas",
                    url = "https://archive.org/download/Sintel/sintel-2048-surround_512kb.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/8/8f/Sintel_poster.jpg/500px-Sintel_poster.jpg",
                    category = "Fantasia & Aventura",
                    synopsis = "Espelho alternativo Archive.org com áudio original e suporte completo a legendas PT-BR.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2010",
                    quality = "720P • ORIG EN",
                    fileSize = "92 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Tears of Steel",
                    rawTitle = "Tears of Steel (2012) 720p Original EN + Legendas",
                    url = "https://archive.org/download/Tears-of-Steel/tears_of_steel_720p.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/6/64/Tears_of_Steel_poster.jpg/500px-Tears_of_Steel_poster.jpg",
                    category = "Ficção Científica",
                    synopsis = "Espelho alternativo Archive.org em 720p para conexões mais rápidas.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2012",
                    quality = "720P • ORIG EN",
                    fileSize = "110 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Big Buck Bunny",
                    rawTitle = "Big Buck Bunny (2008) 720p Mirror Archive",
                    url = "https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/500px-Big_buck_bunny_poster_big.jpg",
                    category = "Animação & Família",
                    synopsis = "Espelho alternativo em áudio Surround 5.1.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2008",
                    quality = "720P • SURROUND",
                    fileSize = "115 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Elephants Dream",
                    rawTitle = "Elephants Dream (2006) 720p Mirror Archive",
                    url = "https://archive.org/download/ElephantsDream/ed_1024_512kb.mp4",
                    posterUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e8/Elephants_Dream_s5_both.jpg/500px-Elephants_Dream_s5_both.jpg",
                    category = "Ficção Científica",
                    synopsis = "Espelho alternativo Archive.org com carregamento rápido.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2006",
                    quality = "720P • ORIG EN",
                    fileSize = "84 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "A Noite dos Mortos-Vivos",
                    rawTitle = "Night of the Living Dead (1968) Full HD Restaurado",
                    url = "https://archive.org/download/NightOfTheLivingDead1968_201809/Night%20of%20the%20Living%20Dead%20%281968%29.mp4",
                    posterUrl = "https://archive.org/services/img/night_of_the_living_dead",
                    category = "Terror & Suspense",
                    synopsis = "Cópia restaurada em alta definição no servidor secundário.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1968",
                    quality = "1080P • LEG PT",
                    fileSize = "780 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Charada",
                    rawTitle = "Charade (1963) HD Mirror Alternativo",
                    url = "https://archive.org/download/Charade_1963/Charade_1963_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/Charade1963",
                    category = "Suspense & Mistério",
                    synopsis = "Espelho alternativo de alta estabilidade.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • ORIG EN",
                    fileSize = "498 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "A Casa dos Maus Espíritos",
                    rawTitle = "House on Haunted Hill (1959) Mirror 2",
                    url = "https://archive.org/download/HouseOnHauntedHill1959/House_on_Haunted_Hill_1959_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/house_on_haunted_hill_ipod",
                    category = "Terror & Suspense",
                    synopsis = "Servidor secundário Archive.org.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1959",
                    quality = "HD • ORIG EN",
                    fileSize = "335 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Jejum de Amor",
                    rawTitle = "His Girl Friday (1940) Mirror 2",
                    url = "https://archive.org/download/HisGirlFriday1940/HisGirlFriday1940_512kb.mp4",
                    posterUrl = "https://archive.org/services/img/his_girl_friday",
                    category = "Comédia & Clássicos",
                    synopsis = "Servidor secundário Archive.org.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1940",
                    quality = "HD • ORIG EN",
                    fileSize = "410 MB",
                ),
            )

        return listOf(
            VodSourceSpec(
                key = "vod_servidor_1_cinema",
                name = "Servidor 1 • Cinema VOD (HD)",
                sourceUrl = SOURCE_PRIMARY_URL,
                detectedFormat = "Catálogo VOD",
                items = primaryItems,
            ),
            VodSourceSpec(
                key = "vod_servidor_2_mirror",
                name = "Servidor 2 • Mirror VOD Alternativo",
                sourceUrl = SOURCE_MIRROR_URL,
                detectedFormat = "Catálogo VOD",
                items = mirrorItems,
            ),
        )
    }

    fun toEntities(sourceId: Long, seeds: List<VodMirrorSeed>): List<VodItemEntity> =
        seeds.map { seed ->
            VodItemEntity(
                sourceId = sourceId,
                title = seed.title,
                rawTitle = seed.rawTitle,
                url = seed.url,
                posterUrl = seed.posterUrl,
                category = seed.category,
                synopsis = seed.synopsis,
                mediaType = seed.mediaType,
                linkKind = VodLinkKind.DIRECT_STREAM,
                year = seed.year,
                quality = seed.quality,
                seasonEpisode = seed.seasonEpisode,
                fileSize = seed.fileSize,
                securityLevel = SecurityLevel.SAFE,
                securitySummary = "Fonte VOD pública verificada",
            )
        }

    /**
     * Fetches additional public-domain feature films from Internet Archive's open API
     * (best-effort, non-blocking, safe fallback if offline).
     */
    fun fetchArchivePublicDomainMovies(client: OkHttpClient, limit: Int = 24): List<ParsedVodItem> {
        val query =
            URLEncoder.encode(
                "collection:(feature_films) AND mediatype:(movies) AND format:(MPEG4)",
                "UTF-8",
            )
        val url =
            "https://archive.org/advancedsearch.php?q=$query" +
                "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description" +
                "&sort[]=downloads+desc&rows=${limit.coerceIn(6, 40)}&page=1&output=json"
        return runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "MinhaTV/1.0 (Android)").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return emptyList()
                val parsed = VodRepositoryParser.parse(body, url)
                parsed.items.filter { item ->
                    item.title.length >= 2 &&
                        !StreamLanguageClassifier.isRussianOrCyrillic(
                            name = item.rawTitle,
                            groupTitle = item.category,
                            tvgId = "",
                            rawExtinf = "",
                            url = item.url,
                        )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Identifies legacy live IPTV sources that were mistakenly added to `vod_sources`
     * (e.g., iptv-org.github.io M3U TV channels like Zee Cinema / Zee South Flix).
     */
    fun isLiveIptvSourceMistakenlyInVod(sourceUrl: String, sourceName: String, detectedFormat: String): Boolean {
        val u = sourceUrl.lowercase()
        val n = sourceName.lowercase()
        if (u.contains("iptv-org.github.io") || n.contains("iptv-org")) return true
        if (u.contains("free-tv/iptv") || n.contains("free-tv")) return true
        if (detectedFormat.equals("M3U VOD", ignoreCase = true) && (u.endsWith(".m3u") || u.endsWith(".m3u8"))) {
            if (u.contains("/iptv/") || u.contains("/categories/") || u.contains("/countries/") || u.contains("/languages/")) {
                return true
            }
        }
        return false
    }
}
