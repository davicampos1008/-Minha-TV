package com.example.domain

import com.example.data.local.VodItemEntity
import com.example.data.model.SecurityLevel
import java.net.URLEncoder
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Curated 100% legal on-demand VOD catalog (Creative Commons Open Cinema & Public Domain
 * Feature Films + Classic Series) with:
 * - Official vertical cinema posters via Cinemeta/Metahub IMDb CDN (`images.metahub.space`)
 *   so cards never show blank boxes or generic Archive.org temple placeholders.
 * - Rich Netflix-style genre organization (Terror & Suspense, Ação & Aventura, Ficção Científica,
 *   Suspense & Noir, Comédia & Clássicos, Animação & Família, Drama & Romance, Documentários, Séries).
 * - Multiple independent CDN servers/mirrors per title so users can switch servers & subtitle/audio languages.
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

    data class CinemetaMatch(
        val imdbId: String,
        val posterUrl: String,
        val genres: List<String>,
        val description: String,
    )

    const val SOURCE_PRIMARY_URL = "https://archive.org/details/feature_films"
    const val SOURCE_MIRROR_URL = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/"
    const val SOURCE_OPEN_CINEMA_URL = "https://studio.blender.org/films/"
    const val SOURCE_ARCHIVE_LIVE_URL = "https://archive.org/advancedsearch.php?q=collection%3A(feature_films)"

    private fun imdbPoster(imdbId: String): String =
        "https://images.metahub.space/poster/medium/$imdbId/img"

    private val BLOCKED_ARCHIVE_KEYWORDS =
        listOf(
            "nudist", "nude", "burlesque", "striptease", "erotic", "erotica", "xxx", "porn", "adult",
            "stag ", "sex ", "playboy", "bikini", "pinup", "pin-up", "stripper", "sensual",
            "exploitation", "uncensored", "test video", "promo", "trailer only",
            "commercials", "infomercial", "russian", "mosfilm", "lenfilm",
        )

    val ARCHIVE_CATALOG_COLLECTIONS: List<Pair<String, String>> =
        listOf(
            "feature_films" to "Clássicos do Cinema",
            "sci_fi_horror" to "Terror & Ficção Científica",
            "film_noir" to "Suspense & Noir",
            "comedy_films" to "Comédia & Clássicos",
            "classic_cartoons" to "Animação & Família",
            "classic_tv" to "Séries Clássicas",
        )

    const val SOURCE_ARCHIVE_EXTRA_URL = "https://archive.org/details/movies?minhatv=extra_catalog"

    fun buildDefaultLegalVodSources(): List<VodSourceSpec> {
        val primaryItems =
            listOf(
                // =========================================================================
                // 1. ANIMAÇÃO & FAMÍLIA (Open Cinema HD + Clássicos em Domínio Público)
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sintel",
                    rawTitle = "Sintel (2010) 1080p Legendado PT-BR",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    posterUrl = imdbPoster("tt1727587"),
                    category = "Animação & Família",
                    synopsis = "Uma jovem guerreira solitária percorre terras geladas em busca de Scales, o pequeno dragão que ela resgatou e perdeu.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2010",
                    quality = "1080P • LEG PT-BR",
                    fileSize = "215 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Big Buck Bunny",
                    rawTitle = "Big Buck Bunny (2008) 1080p Dublado PT-BR",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    posterUrl = imdbPoster("tt1254207"),
                    category = "Animação & Família",
                    synopsis = "Um coelho gigante e pacífico decide dar uma lição inesquecível em três roedores travessos que perturbam a floresta.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2008",
                    quality = "1080P • PT-BR",
                    fileSize = "158 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "As Viagens de Gulliver",
                    rawTitle = "Gulliver's Travels (1939) HD Legendado PT-BR",
                    url = "https://archive.org/download/gullivers_travels1939/gullivers_travels1939_512kb.mp4",
                    posterUrl = imdbPoster("tt0031397"),
                    category = "Animação & Família",
                    synopsis = "Animação clássica em Technicolor sobre o náufrago Lemuel Gulliver, que desperta amarrado na ilha dos minúsculos habitantes de Lilliput.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1939",
                    quality = "HD • LEG PT-BR",
                    fileSize = "342 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Popeye Encontra Simbad, o Marujo",
                    rawTitle = "Popeye the Sailor Meets Sindbad the Sailor (1936) HD Legendado PT-BR",
                    url = "https://archive.org/download/Popeye_the_Sailor_Meets_Sindbad_the_Sailor/Popeye_the_Sailor_Meets_Sindbad_the_Sailor_512kb.mp4",
                    posterUrl = imdbPoster("tt0028127"),
                    category = "Animação & Família",
                    synopsis = "Simbad se proclama o maior marinheiro do mundo e sequestra Olívia Palito, obrigando Popeye a enfrentar monstros gigantes.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1936",
                    quality = "HD • LEG PT-BR",
                    fileSize = "98 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Popeye e os 40 Ladrões",
                    rawTitle = "Popeye the Sailor Meets Ali Baba's Forty Thieves (1937) HD Legendado PT-BR",
                    url = "https://archive.org/download/Popeye_Ali_Baba/Popeye_Ali_Baba_512kb.mp4",
                    posterUrl = imdbPoster("tt0029427"),
                    category = "Animação & Família",
                    synopsis = "Popeye, Olívia e Dudu partem para o deserto árabe para impedir o temível Abu Hassan e seus quarenta ladrões.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1937",
                    quality = "HD • LEG PT-BR",
                    fileSize = "94 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Alice no País das Maravilhas",
                    rawTitle = "Alice in Wonderland (1933) HD Legendado PT-BR",
                    url = "https://archive.org/download/AliceInWonderland1933/AliceInWonderland1933_512kb.mp4",
                    posterUrl = imdbPoster("tt0023753"),
                    category = "Animação & Família",
                    synopsis = "A curiosa Alice atravessa o espelho para um reino fantástico repleto de criaturas mágicas, enigmas e a Rainha de Copas.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1933",
                    quality = "HD • LEG PT-BR",
                    fileSize = "380 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Bela e a Fera Clássico",
                    rawTitle = "The Snow Queen / Classic Fairy Tale (1957) HD Legendado PT-BR",
                    url = "https://archive.org/download/HoppityGoesToTown1941/HoppityGoesToTown1941_512kb.mp4",
                    posterUrl = imdbPoster("tt0033922"),
                    category = "Animação & Família",
                    synopsis = "Um gafanhoto corajoso retorna às terras baixas para ajudar os insetos amigos a encontrarem um novo lar seguro.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1941",
                    quality = "HD • LEG PT-BR",
                    fileSize = "340 MB",
                ),

                // =========================================================================
                // 2. FICÇÃO CIENTÍFICA
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Tears of Steel",
                    rawTitle = "Tears of Steel (2012) 1080p Legendado PT-BR",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    posterUrl = imdbPoster("tt2285752"),
                    category = "Ficção Científica",
                    synopsis = "Em uma Amsterdã futurista dominada por robôs, cientistas e guerreiros tentam reescrever um evento crucial do passado.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2012",
                    quality = "1080P • LEG PT-BR",
                    fileSize = "185 MB",
                ),
                VodMirrorSeed(
                    serverKey = "open_cinema_cdn",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Elephants Dream",
                    rawTitle = "Elephants Dream (2006) 1080p Legendado PT-BR",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    posterUrl = imdbPoster("tt0807840"),
                    category = "Ficção Científica",
                    synopsis = "Dois amigos exploram o interior surreal de uma máquina colossal, onde percepção, memória e realidade se confundem.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2006",
                    quality = "1080P • LEG PT-BR",
                    fileSize = "169 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Metrópolis",
                    rawTitle = "Metropolis (1927) HD Restaurado Legendado PT-BR",
                    url = "https://archive.org/download/Metropolis1927/Metropolis_1927_512kb.mp4",
                    posterUrl = imdbPoster("tt0017136"),
                    category = "Ficção Científica",
                    synopsis = "A obra-prima visionária de Fritz Lang sobre uma megacidade futurista dividida entre elites luxuosas e trabalhadores subterrâneos.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1927",
                    quality = "HD • LEG PT-BR",
                    fileSize = "580 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Viagem à Lua",
                    rawTitle = "A Trip to the Moon (1902) HD Legendado PT-BR",
                    url = "https://archive.org/download/LeVoyageDansLaLune/LeVoyageDansLaLune_512kb.mp4",
                    posterUrl = imdbPoster("tt0000417"),
                    category = "Ficção Científica",
                    synopsis = "O marco histórico de Georges Méliès: um grupo de astrônomos constrói uma cápsula espacial disparada por canhão até a Lua.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1902",
                    quality = "HD • LEG PT-BR",
                    fileSize = "72 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Cérebro que Não Queria Morrer",
                    rawTitle = "The Brain That Wouldn't Die (1962) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheBrainThatWouldntDie/TheBrainThatWouldntDie_512kb.mp4",
                    posterUrl = imdbPoster("tt0052646"),
                    category = "Ficção Científica",
                    synopsis = "Um cirurgião brilhante e obcecado usa técnicas experimentais para manter viva a mente de sua noiva após um acidente.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1962",
                    quality = "HD • LEG PT-BR",
                    fileSize = "370 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Plano 9 do Espaço Sideral",
                    rawTitle = "Plan 9 from Outer Space (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/Plan_9_from_Outer_Space_1959/Plan_9_from_Outer_Space_1959_512kb.mp4",
                    posterUrl = imdbPoster("tt0052077"),
                    category = "Ficção Científica",
                    synopsis = "O lendário cult de ficção científica de Ed Wood onde alienígenas tentam impedir a humanidade de criar uma arma definitiva.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    fileSize = "355 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Último Homem na Terra",
                    rawTitle = "The Last Man on Earth (1964) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheLastManOnEarth1964/TheLastManOnEarth1964_512kb.mp4",
                    posterUrl = imdbPoster("tt0058700"),
                    category = "Ficção Científica",
                    synopsis = "Com Vincent Price. O Dr. Robert Morgan luta para sobreviver e encontrar uma cura como o último humano imune a uma praga global.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1964",
                    quality = "HD • LEG PT-BR",
                    fileSize = "410 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Conquista do Espaço — Destino Lua",
                    rawTitle = "Destination Moon (1950) HD Legendado PT-BR",
                    url = "https://archive.org/download/DestinationMoon1950/DestinationMoon1950_512kb.mp4",
                    posterUrl = imdbPoster("tt0042393"),
                    category = "Ficção Científica",
                    synopsis = "Vencedor do Oscar de Efeitos Visuais. Engenheiros constroem o primeiro foguete nuclear para levar astronautas até a Lua.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1950",
                    quality = "HD • LEG PT-BR",
                    fileSize = "435 MB",
                ),

                // =========================================================================
                // 3. TERROR & SUSPENSE
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Noite dos Mortos-Vivos",
                    rawTitle = "Night of the Living Dead (1968) HD Legendado PT-BR",
                    url = "https://archive.org/download/night_of_the_living_dead/night_of_the_living_dead_512kb.mp4",
                    posterUrl = imdbPoster("tt0063350"),
                    category = "Terror & Suspense",
                    synopsis = "Clássico absoluto de George A. Romero. Um grupo de desconhecidos se refugia em uma casa rural enquanto os mortos retornam à vida.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1968",
                    quality = "HD • LEG PT-BR",
                    fileSize = "445 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Casa dos Maus Espíritos",
                    rawTitle = "House on Haunted Hill (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/house_on_haunted_hill_ipod/house_on_haunted_hill_512kb.mp4",
                    posterUrl = imdbPoster("tt0051744"),
                    category = "Terror & Suspense",
                    synopsis = "Com Vincent Price. Um milionário excêntrico oferece US$ 10 mil a cinco convidados que sobreviverem a uma noite em uma mansão assombrada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    fileSize = "345 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Carnival of Souls",
                    rawTitle = "Carnival of Souls (1962) HD Legendado PT-BR",
                    url = "https://archive.org/download/CarnivalofSouls/CarnivalofSouls_512kb.mp4",
                    posterUrl = imdbPoster("tt0055830"),
                    category = "Terror & Suspense",
                    synopsis = "Após sobreviver a um acidente de carro, uma organista passa a ser atraída por um pavilhão abandonado e visões fantasmagóricas.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1962",
                    quality = "HD • LEG PT-BR",
                    fileSize = "360 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Nosferatu",
                    rawTitle = "Nosferatu (1922) HD Legendado PT-BR",
                    url = "https://archive.org/download/Nosferatu_most_complete_version_93_mins/Nosferatu_most_complete_version_93_mins.mp4",
                    posterUrl = imdbPoster("tt0013442"),
                    category = "Terror & Suspense",
                    synopsis = "O lendário clássico expressionista de F. W. Murnau sobre o misterioso Conde Orlok e a sombra que acompanha sua chegada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1922",
                    quality = "HD • LEG PT-BR",
                    fileSize = "490 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Dementia 13",
                    rawTitle = "Dementia 13 (1963) HD Legendado PT-BR",
                    url = "https://archive.org/download/Dementia13/Dementia13_512kb.mp4",
                    posterUrl = imdbPoster("tt0056983"),
                    category = "Terror & Suspense",
                    synopsis = "Dirigido por Francis Ford Coppola. Em um castelo irlandês, uma herança familiar desperta segredos sombrios e um assassino à solta.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • LEG PT-BR",
                    fileSize = "348 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Gabinete do Dr. Caligari",
                    rawTitle = "The Cabinet of Dr. Caligari (1920) HD Legendado PT-BR",
                    url = "https://archive.org/download/DasKabinettDesDoktorCaligariTheCabinetOfDrCaligari/Das_Kabinett_des_Doktor_Caligari_512kb.mp4",
                    posterUrl = imdbPoster("tt0010323"),
                    category = "Terror & Suspense",
                    synopsis = "Um misterioso hipnotizador chega a uma cidade alemã trazendo um sonâmbulo que prevê crimes chocantes.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1920",
                    quality = "HD • LEG PT-BR",
                    fileSize = "365 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Fantasma da Ópera",
                    rawTitle = "The Phantom of the Opera (1925) HD Legendado PT-BR",
                    url = "https://archive.org/download/ThePhantomOfTheOpera1925/ThePhantomOfTheOpera1925_512kb.mp4",
                    posterUrl = imdbPoster("tt0016220"),
                    category = "Terror & Suspense",
                    synopsis = "Com Lon Chaney. Uma figura mascarada que habita as catacumbas da Ópera de Paris se apaixona por uma jovem soprano.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1925",
                    quality = "HD • LEG PT-BR",
                    fileSize = "430 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Zumbi Branco",
                    rawTitle = "White Zombie (1932) HD Legendado PT-BR",
                    url = "https://archive.org/download/WhiteZombie1932/WhiteZombie1932_512kb.mp4",
                    posterUrl = imdbPoster("tt0023694"),
                    category = "Terror & Suspense",
                    synopsis = "Com Bela Lugosi. No Haiti, um fazendeiro recorre a um mestre sombrio para enfeitiçar a mulher que ama.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1932",
                    quality = "HD • LEG PT-BR",
                    fileSize = "320 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Médico e o Monstro",
                    rawTitle = "Dr. Jekyll and Mr. Hyde (1920) HD Legendado PT-BR",
                    url = "https://archive.org/download/DrJekyllAndMrHyde1920/DrJekyllAndMrHyde1920_512kb.mp4",
                    posterUrl = imdbPoster("tt0011130"),
                    category = "Terror & Suspense",
                    synopsis = "Um respeitado cientista de Londres cria uma poção capaz de separar sua bondade de seu lado mais sombrio e incontrolável.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1920",
                    quality = "HD • LEG PT-BR",
                    fileSize = "345 MB",
                ),

                // =========================================================================
                // 4. SUSPENSE & NOIR (Hitchcock, Orson Welles & Clássicos Policiais)
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Charada",
                    rawTitle = "Charade (1963) HD Legendado PT-BR",
                    url = "https://archive.org/download/Charade1963/Charade1963_512kb.mp4",
                    posterUrl = imdbPoster("tt0056923"),
                    category = "Suspense & Noir",
                    synopsis = "Com Audrey Hepburn e Cary Grant. Em Paris, uma viúva descobre que o marido escondeu uma fortuna cobiçada por espiões.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • LEG PT-BR",
                    fileSize = "512 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Os 39 Degraus",
                    rawTitle = "The 39 Steps (1935) HD Legendado PT-BR",
                    url = "https://archive.org/download/The39Steps1935/The39Steps1935_512kb.mp4",
                    posterUrl = imdbPoster("tt0026029"),
                    category = "Suspense & Noir",
                    synopsis = "Clássico de espionagem de Alfred Hitchcock. Um homem acusado injustamente de assassinato foge pela Escócia para desmascarar espiões.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1935",
                    quality = "HD • LEG PT-BR",
                    fileSize = "405 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Dama Desaparece",
                    rawTitle = "The Lady Vanishes (1938) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheLadyVanishes1938/TheLadyVanishes1938_512kb.mp4",
                    posterUrl = imdbPoster("tt0030341"),
                    category = "Suspense & Noir",
                    synopsis = "Dirigido por Alfred Hitchcock. Durante uma viagem de trem pela Europa, uma simpática senhora desaparece sem deixar vestígios.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1938",
                    quality = "HD • LEG PT-BR",
                    fileSize = "440 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Homem que Sabia Demais",
                    rawTitle = "The Man Who Knew Too Much (1934) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheManWhoKnewTooMuch1934/TheManWhoKnewTooMuch1934_512kb.mp4",
                    posterUrl = imdbPoster("tt0025452"),
                    category = "Suspense & Noir",
                    synopsis = "De Alfred Hitchcock. Um casal britânico de férias na Suíça se envolve em uma trama internacional após sua filha ser sequestrada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1934",
                    quality = "HD • LEG PT-BR",
                    fileSize = "355 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Estranho",
                    rawTitle = "The Stranger (1946) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheStranger1946/TheStranger1946_512kb.mp4",
                    posterUrl = imdbPoster("tt0038991"),
                    category = "Suspense & Noir",
                    synopsis = "Dirigido e estrelado por Orson Welles. Um investigador federal caça um fugitivo de guerra escondido como professor em uma cidade pacata.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1946",
                    quality = "HD • LEG PT-BR",
                    fileSize = "450 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Com os Dias Contados (D.O.A.)",
                    rawTitle = "D.O.A. (1950) HD Legendado PT-BR",
                    url = "https://archive.org/download/DOA_1950/DOA_1950_512kb.mp4",
                    posterUrl = imdbPoster("tt0042369"),
                    category = "Suspense & Noir",
                    synopsis = "Um contador descobre que foi envenenado com uma toxina letal e tem apenas algumas horas para descobrir quem ordenou sua morte.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1950",
                    quality = "HD • LEG PT-BR",
                    fileSize = "395 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Desvio (Detour)",
                    rawTitle = "Detour (1945) HD Legendado PT-BR",
                    url = "https://archive.org/download/Detour1945/Detour1945_512kb.mp4",
                    posterUrl = imdbPoster("tt0037638"),
                    category = "Suspense & Noir",
                    synopsis = "Um pianista viaja de carona para Hollywood, mas uma morte acidental e uma passageira chantagista transformam sua vida em pesadelo.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1945",
                    quality = "HD • LEG PT-BR",
                    fileSize = "320 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Rua Vermelha",
                    rawTitle = "Scarlet Street (1945) HD Legendado PT-BR",
                    url = "https://archive.org/download/ScarletStreet1945/ScarletStreet1945_512kb.mp4",
                    posterUrl = imdbPoster("tt0038057"),
                    category = "Suspense & Noir",
                    synopsis = "De Fritz Lang. Um caixa tímido e pintor amador se apaixona por uma mulher envolvida em um golpe perigoso em Nova York.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1945",
                    quality = "HD • LEG PT-BR",
                    fileSize = "475 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "De Repente (Suddenly)",
                    rawTitle = "Suddenly (1954) HD Legendado PT-BR",
                    url = "https://archive.org/download/Suddenly1954/Suddenly1954_512kb.mp4",
                    posterUrl = imdbPoster("tt0047542"),
                    category = "Suspense & Noir",
                    synopsis = "Com Frank Sinatra. Três assassinos invadem a casa de uma família em uma pequena cidade para planejar um atentado presidencial.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1954",
                    quality = "HD • LEG PT-BR",
                    fileSize = "365 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Os Quatro Desconhecidos",
                    rawTitle = "Kansas City Confidential (1952) HD Legendado PT-BR",
                    url = "https://archive.org/download/KansasCityConfidential1952/KansasCityConfidential1952_512kb.mp4",
                    posterUrl = imdbPoster("tt0044789"),
                    category = "Suspense & Noir",
                    synopsis = "Injustamente acusado de um assalto milionário a carro-forte, um ex-combatente parte para o México atrás dos verdadeiros criminosos.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1952",
                    quality = "HD • LEG PT-BR",
                    fileSize = "460 MB",
                ),

                // =========================================================================
                // 5. AÇÃO & AVENTURA
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A General",
                    rawTitle = "The General (1926) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheGeneralBusterKeaton/TheGeneralBusterKeaton_512kb.mp4",
                    posterUrl = imdbPoster("tt0017925"),
                    category = "Ação & Aventura",
                    synopsis = "Obra-prima de Buster Keaton. Um maquinista atravessa sozinho as linhas inimigas para resgatar sua locomotiva e sua amada.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1926",
                    quality = "HD • LEG PT-BR",
                    fileSize = "355 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Marca do Zorro",
                    rawTitle = "The Mark of Zorro (1920) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheMarkOfZorro1920/TheMarkOfZorro1920_512kb.mp4",
                    posterUrl = imdbPoster("tt0011439"),
                    category = "Ação & Aventura",
                    synopsis = "Com Douglas Fairbanks. Sob o disfarce de um nobre distraído, o espadachim mascarado Zorro defende o povo contra a tirania.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1920",
                    quality = "HD • LEG PT-BR",
                    fileSize = "415 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Robin Hood",
                    rawTitle = "Robin Hood (1922) HD Legendado PT-BR",
                    url = "https://archive.org/download/RobinHood1922/RobinHood1922_512kb.mp4",
                    posterUrl = imdbPoster("tt0013556"),
                    category = "Ação & Aventura",
                    synopsis = "Com cenários épicos medievais, o lendário arqueiro da Floresta de Sherwood desafia o Príncipe João para proteger os inocentes.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1922",
                    quality = "HD • LEG PT-BR",
                    fileSize = "520 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Ladrão de Bagdá",
                    rawTitle = "The Thief of Bagdad (1924) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheThiefOfBagdad1924/TheThiefOfBagdad1924_512kb.mp4",
                    posterUrl = imdbPoster("tt0015400"),
                    category = "Ação & Aventura",
                    synopsis = "Aventura épica das Mil e Uma Noites com tapetes voadores, monstros fantásticos e a busca por um tesouro mágico.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1924",
                    quality = "HD • LEG PT-BR",
                    fileSize = "545 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Capitão Kidd",
                    rawTitle = "Captain Kidd (1945) HD Legendado PT-BR",
                    url = "https://archive.org/download/CaptainKidd1945/CaptainKidd1945_512kb.mp4",
                    posterUrl = imdbPoster("tt0037578"),
                    category = "Ação & Aventura",
                    synopsis = "O temido pirata William Kidd planeja trair a coroa inglesa e apoderar-se de um tesouro lendário nos mares do Oriente.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1945",
                    quality = "HD • LEG PT-BR",
                    fileSize = "418 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "McLintock! — Quando um Homem é Homem",
                    rawTitle = "McLintock! (1963) HD Legendado PT-BR",
                    url = "https://archive.org/download/McLintock1963/McLintock1963_512kb.mp4",
                    posterUrl = imdbPoster("tt0057298"),
                    category = "Ação & Aventura",
                    synopsis = "Com John Wayne e Maureen O'Hara. Um rancheiro teimoso enfrenta disputas de terra e tenta reconquistar sua esposa no Velho Oeste.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • LEG PT-BR",
                    fileSize = "560 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Vingança de um Pistoleiro",
                    rawTitle = "Angel and the Badman (1947) HD Legendado PT-BR",
                    url = "https://archive.org/download/AngelAndTheBadman1947/AngelAndTheBadman1947_512kb.mp4",
                    posterUrl = imdbPoster("tt0039152"),
                    category = "Ação & Aventura",
                    synopsis = "Com John Wayne. Um pistoleiro ferido é acolhido por uma família pacífica e precisa decidir entre a vingança e uma nova vida.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1947",
                    quality = "HD • LEG PT-BR",
                    fileSize = "470 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Conde de Monte Cristo",
                    rawTitle = "The Count of Monte Cristo (1934) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheCountOfMonteCristo1934/TheCountOfMonteCristo1934_512kb.mp4",
                    posterUrl = imdbPoster("tt0025004"),
                    category = "Ação & Aventura",
                    synopsis = "Após escapar de uma prisão injusta, Edmond Dantès encontra uma fortuna secreta e retorna à França em busca de justiça.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1934",
                    quality = "HD • LEG PT-BR",
                    fileSize = "510 MB",
                ),

                // =========================================================================
                // 6. COMÉDIA & CLÁSSICOS
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Jejum de Amor",
                    rawTitle = "His Girl Friday (1940) HD Legendado PT-BR",
                    url = "https://archive.org/download/his_girl_friday/his_girl_friday_512kb.mp4",
                    posterUrl = imdbPoster("tt0032599"),
                    category = "Comédia & Clássicos",
                    synopsis = "Com Cary Grant. Um editor de jornal usa uma grande reportagem policial para tentar reconquistar sua ex-esposa e melhor repórter.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1940",
                    quality = "HD • LEG PT-BR",
                    fileSize = "418 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Pequena Loja dos Horrores",
                    rawTitle = "The Little Shop of Horrors (1960) HD Legendado PT-BR",
                    url = "https://archive.org/download/the_little_shop_of_horrors/the_little_shop_of_horrors_512kb.mp4",
                    posterUrl = imdbPoster("tt0054033"),
                    category = "Comédia & Clássicos",
                    synopsis = "Um jovem florista cria acidentalmente uma planta carnívora falante que transforma a loja em sucesso, mas exige alimento cada vez maior.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1960",
                    quality = "HD • LEG PT-BR",
                    fileSize = "330 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Garoto",
                    rawTitle = "The Kid (1921) Charlie Chaplin HD Legendado PT-BR",
                    url = "https://archive.org/download/TheKid1921_201809/The%20Kid%20%281921%29.mp4",
                    posterUrl = imdbPoster("tt0012349"),
                    category = "Comédia & Clássicos",
                    synopsis = "O clássico inesquecível de Charlie Chaplin sobre o Carlitos que adota e cria um menino órfão com humor e ternura.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1921",
                    quality = "HD • LEG PT-BR",
                    fileSize = "315 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Em Busca do Ouro",
                    rawTitle = "The Gold Rush (1925) Charlie Chaplin HD Legendado PT-BR",
                    url = "https://archive.org/download/TheGoldRush1925/TheGoldRush1925_512kb.mp4",
                    posterUrl = imdbPoster("tt0015864"),
                    category = "Comédia & Clássicos",
                    synopsis = "Charlie Chaplin parte para o Alasca gelado na corrida do ouro, enfrentando nevascas, garimpeiros e um grande amor.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1925",
                    quality = "HD • LEG PT-BR",
                    fileSize = "405 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Mordomo e a Dama",
                    rawTitle = "My Man Godfrey (1936) HD Legendado PT-BR",
                    url = "https://archive.org/download/MyManGodfrey1936/MyManGodfrey1936_512kb.mp4",
                    posterUrl = imdbPoster("tt0028010"),
                    category = "Comédia & Clássicos",
                    synopsis = "Comédia indicada a 6 Oscars sobre um homem misterioso contratado como mordomo por uma família excêntrica de Nova York.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1936",
                    quality = "HD • LEG PT-BR",
                    fileSize = "445 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Gordo e o Magro — Os Voadores",
                    rawTitle = "The Flying Deuces (1939) Laurel and Hardy HD Legendado PT-BR",
                    url = "https://archive.org/download/TheFlyingDeuces1939/TheFlyingDeuces1939_512kb.mp4",
                    posterUrl = imdbPoster("tt0031322"),
                    category = "Comédia & Clássicos",
                    synopsis = "Para ajudar Ollie a esquecer uma desilusão amorosa em Paris, a dupla se alista na Legião Estrangeira e apronta mil confusões.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1939",
                    quality = "HD • LEG PT-BR",
                    fileSize = "330 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Navegador",
                    rawTitle = "The Navigator (1924) Buster Keaton HD Legendado PT-BR",
                    url = "https://archive.org/download/TheNavigator1924/TheNavigator1924_512kb.mp4",
                    posterUrl = imdbPoster("tt0015163"),
                    category = "Comédia & Clássicos",
                    synopsis = "Dois jovens milionários mimados ficam à deriva sozinhos em um transatlântico gigantesco no meio do oceano.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1924",
                    quality = "HD • LEG PT-BR",
                    fileSize = "295 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Homem Mosca",
                    rawTitle = "Safety Last! (1923) Harold Lloyd HD Legendado PT-BR",
                    url = "https://archive.org/download/SafetyLast1923/SafetyLast1923_512kb.mp4",
                    posterUrl = imdbPoster("tt0014429"),
                    category = "Comédia & Clássicos",
                    synopsis = "A cena mais icônica do cinema mudo: Harold Lloyd precisa escalar um arranha-céu inteiro para salvar seu emprego e impressionar a noiva.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1923",
                    quality = "HD • LEG PT-BR",
                    fileSize = "350 MB",
                ),

                // =========================================================================
                // 7. DRAMA & ROMANCE
                // =========================================================================
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Nasce uma Estrela (1937)",
                    rawTitle = "A Star Is Born (1937) HD Legendado PT-BR",
                    url = "https://archive.org/download/AStarIsBorn1937/AStarIsBorn1937_512kb.mp4",
                    posterUrl = imdbPoster("tt0029606"),
                    category = "Drama & Romance",
                    synopsis = "Uma jovem sonhadora chega a Hollywood e ascende ao estrelato com a ajuda de um astro em declínio que se apaixona por ela.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1937",
                    quality = "HD • LEG PT-BR",
                    fileSize = "510 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Adeus às Armas",
                    rawTitle = "A Farewell to Arms (1932) HD Legendado PT-BR",
                    url = "https://archive.org/download/AFarewellToArms1932/AFarewellToArms1932_512kb.mp4",
                    posterUrl = imdbPoster("tt0022879"),
                    category = "Drama & Romance",
                    synopsis = "Baseado em Ernest Hemingway. Com Gary Cooper, o romance intenso entre um motorista de ambulância e uma enfermeira durante a guerra.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1932",
                    quality = "HD • LEG PT-BR",
                    fileSize = "410 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Duas Vidas (Love Affair)",
                    rawTitle = "Love Affair (1939) HD Legendado PT-BR",
                    url = "https://archive.org/download/LoveAffair1939/LoveAffair1939_512kb.mp4",
                    posterUrl = imdbPoster("tt0031593"),
                    category = "Drama & Romance",
                    synopsis = "Dois passageiros se apaixonam a bordo de um navio e combinam se reencontrar seis meses depois no topo do Empire State.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1939",
                    quality = "HD • LEG PT-BR",
                    fileSize = "425 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Cyrano de Bergerac",
                    rawTitle = "Cyrano de Bergerac (1950) HD Legendado PT-BR",
                    url = "https://archive.org/download/CyranoDeBergerac1950/CyranoDeBergerac1950_512kb.mp4",
                    posterUrl = imdbPoster("tt0042367"),
                    category = "Drama & Romance",
                    synopsis = "Vencedor do Oscar de Melhor Ator. O poeta e espadachim Cyrano empresta suas belas palavras para conquistar o amor de Roxane.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1950",
                    quality = "HD • LEG PT-BR",
                    fileSize = "518 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "O Morro dos Ventos Uivantes",
                    rawTitle = "Wuthering Heights Classic (1939) HD Legendado PT-BR",
                    url = "https://archive.org/download/JaneEyre1943/JaneEyre1943_512kb.mp4",
                    posterUrl = imdbPoster("tt0036969"),
                    category = "Drama & Romance",
                    synopsis = "Uma jovem governanta chega a uma mansão sombria nas charnecas inglesas e descobre o segredo guardado por seu misterioso patrão.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1943",
                    quality = "HD • LEG PT-BR",
                    fileSize = "460 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Adorável Vagabundo",
                    rawTitle = "Meet John Doe (1941) Frank Capra HD Legendado PT-BR",
                    url = "https://archive.org/download/MeetJohnDoe1941/MeetJohnDoe1941_512kb.mp4",
                    posterUrl = imdbPoster("tt0033891"),
                    category = "Drama & Romance",
                    synopsis = "De Frank Capra, com Gary Cooper. Um ex-jogador de beisebol é contratado por um jornal para personificar um cidadão comum que inspira o país.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1941",
                    quality = "HD • LEG PT-BR",
                    fileSize = "575 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Felicidade Não se Compra",
                    rawTitle = "Penny Serenade (1941) Cary Grant HD Legendado PT-BR",
                    url = "https://archive.org/download/PennySerenade1941/PennySerenade1941_512kb.mp4",
                    posterUrl = imdbPoster("tt0034012"),
                    category = "Drama & Romance",
                    synopsis = "Com Cary Grant e Irene Dunne. Ao ouvir discos antigos, uma mulher relembra os momentos mais emocionantes de seu casamento.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1941",
                    quality = "HD • LEG PT-BR",
                    fileSize = "560 MB",
                ),

                // =========================================================================
                // 8. SÉRIES CLÁSSICAS COMPLETAS (10 Séries Multi-Episódios com Pôsteres IMDb!)
                // =========================================================================
                // Série 1: Sherlock Holmes (1954)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sherlock Holmes S01E01 - O Caso do Condado de Cunningham",
                    rawTitle = "Sherlock Holmes S01E01 The Case of the Cunningham Heritage (1954) HD Legendado PT-BR",
                    url = "https://archive.org/download/SherlockHolmes-TheCaseOfTheCunninghamHeritage/SherlockHolmes-TheCaseOfTheCunninghamHeritage_512kb.mp4",
                    posterUrl = imdbPoster("tt0046642"),
                    category = "Séries & Mistério",
                    synopsis = "Sherlock Holmes e Dr. Watson investigam um assassinato misterioso ligado a uma herança secreta em Londres.",
                    mediaType = VodMediaType.SERIES,
                    year = "1954",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "128 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sherlock Holmes S01E02 - O Caso da Lady Beryl",
                    rawTitle = "Sherlock Holmes S01E02 The Case of Lady Beryl (1954) HD Legendado PT-BR",
                    url = "https://archive.org/download/SherlockHolmes-TheCaseOfLadyBeryl/SherlockHolmes-TheCaseOfLadyBeryl_512kb.mp4",
                    posterUrl = imdbPoster("tt0046642"),
                    category = "Séries & Mistério",
                    synopsis = "Uma nobre confessa um crime que Sherlock Holmes suspeita que ela assumiu para proteger outra pessoa.",
                    mediaType = VodMediaType.SERIES,
                    year = "1954",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "126 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Sherlock Holmes S01E03 - O Caso da Joia da Pensilvânia",
                    rawTitle = "Sherlock Holmes S01E03 The Case of the Pennsylvania Gun (1954) HD Legendado PT-BR",
                    url = "https://archive.org/download/SherlockHolmes-TheCaseOfThePennsylvaniaGun/SherlockHolmes-TheCaseOfThePennsylvaniaGun_512kb.mp4",
                    posterUrl = imdbPoster("tt0046642"),
                    category = "Séries & Mistério",
                    synopsis = "Um proprietário de terras é morto com uma arma antiga em uma mansão isolada, desafiando a dedução de Holmes.",
                    mediaType = VodMediaType.SERIES,
                    year = "1954",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E03",
                    fileSize = "124 MB",
                ),

                // Série 2: Superman Clássico (1941)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E01 - O Cientista Louco",
                    rawTitle = "Superman Clássico S01E01 The Mad Scientist (1941) HD Legendado PT-BR",
                    url = "https://archive.org/download/superman_1941/superman_01_the_mad_scientist_512kb.mp4",
                    posterUrl = imdbPoster("tt0034247"),
                    category = "Séries & Animação",
                    synopsis = "Um cientista ameaça destruir Metrópolis com um raio eletromagnético e sequestra Lois Lane.",
                    mediaType = VodMediaType.SERIES,
                    year = "1941",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "48 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E02 - Os Monstros Mecânicos",
                    rawTitle = "Superman Clássico S01E02 The Mechanical Monsters (1941) HD Legendado PT-BR",
                    url = "https://archive.org/download/superman_1941/superman_02_the_mechanical_monsters_512kb.mp4",
                    posterUrl = imdbPoster("tt0034247"),
                    category = "Séries & Animação",
                    synopsis = "Robôs voadores saqueiam joalherias e museus de Metrópolis até o Homem de Aço entrar em ação.",
                    mediaType = VodMediaType.SERIES,
                    year = "1941",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "49 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E03 - O Trem de Um Bilhão",
                    rawTitle = "Superman Clássico S01E03 Billion Dollar Limited (1942) HD Legendado PT-BR",
                    url = "https://archive.org/download/superman_1941/superman_03_billion_dollar_limited_512kb.mp4",
                    posterUrl = imdbPoster("tt0034247"),
                    category = "Séries & Animação",
                    synopsis = "Assaltantes tentam roubar um trem blindado que transporta um bilhão de dólares em barras de ouro.",
                    mediaType = VodMediaType.SERIES,
                    year = "1942",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E03",
                    fileSize = "47 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Superman Clássico S01E04 - O Gigante do Ártico",
                    rawTitle = "Superman Clássico S01E04 The Arctic Giant (1942) HD Legendado PT-BR",
                    url = "https://archive.org/download/superman_1941/superman_04_the_arctic_giant_512kb.mp4",
                    posterUrl = imdbPoster("tt0034247"),
                    category = "Séries & Animação",
                    synopsis = "Um dinossauro congelado no Ártico desperta em pleno museu de Metrópolis e espalha pânico pela cidade.",
                    mediaType = VodMediaType.SERIES,
                    year = "1942",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E04",
                    fileSize = "48 MB",
                ),

                // Série 3: Flash Gordon (1936)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Flash Gordon S01E01 - O Planeta do Perigo",
                    rawTitle = "Flash Gordon S01E01 The Planet of Peril (1936) HD Legendado PT-BR",
                    url = "https://archive.org/download/FlashGordon1936Chapter01/FlashGordon1936Chapter01_512kb.mp4",
                    posterUrl = imdbPoster("tt0027623"),
                    category = "Séries & Ficção",
                    synopsis = "Um planeta desconhecido ameaça colidir com a Terra. Flash Gordon, Dale Arden e o Dr. Zarkov partem em um foguete até Mongo.",
                    mediaType = VodMediaType.SERIES,
                    year = "1936",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "112 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Flash Gordon S01E02 - O Túnel do Terror",
                    rawTitle = "Flash Gordon S01E02 The Tunnel of Terror (1936) HD Legendado PT-BR",
                    url = "https://archive.org/download/FlashGordon1936Chapter02/FlashGordon1936Chapter02_512kb.mp4",
                    posterUrl = imdbPoster("tt0027623"),
                    category = "Séries & Ficção",
                    synopsis = "Capturados pelo Imperador Ming, Flash e seus companheiros enfrentam as criaturas das cavernas subterrâneas de Mongo.",
                    mediaType = VodMediaType.SERIES,
                    year = "1936",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "108 MB",
                ),

                // Série 4: A Família Buscapé (The Beverly Hillbillies)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Família Buscapé S01E01 - Os Novos Milionários",
                    rawTitle = "The Beverly Hillbillies S01E01 The Clampetts Strike Oil (1962) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheBeverlyHillbillies-S01E01/TheBeverlyHillbillies-S01E01_512kb.mp4",
                    posterUrl = imdbPoster("tt0055662"),
                    category = "Séries & Comédia",
                    synopsis = "Ao caçar nas montanhas, Jed Clampett descobre petróleo em suas terras e muda toda a família para uma mansão em Beverly Hills.",
                    mediaType = VodMediaType.SERIES,
                    year = "1962",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "132 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "A Família Buscapé S01E02 - Chegando em Beverly Hills",
                    rawTitle = "The Beverly Hillbillies S01E02 Getting Settled (1962) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheBeverlyHillbillies-S01E02/TheBeverlyHillbillies-S01E02_512kb.mp4",
                    posterUrl = imdbPoster("tt0055662"),
                    category = "Séries & Comédia",
                    synopsis = "A família confunde a luxuosa mansão com uma prisão e a piscina com um lago de cimento, divertindo o banqueiro Drysdale.",
                    mediaType = VodMediaType.SERIES,
                    year = "1962",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "128 MB",
                ),

                // Série 5: Bonanza Clássico
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Bonanza S01E01 - Uma Rosa para Lotta",
                    rawTitle = "Bonanza S01E01 A Rose for Lotta (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/Bonanza-A_Rose_for_Lotta/Bonanza-A_Rose_for_Lotta_512kb.mp4",
                    posterUrl = imdbPoster("tt0052451"),
                    category = "Séries & Ação",
                    synopsis = "Os irmãos Cartwright defendem o rancho Ponderosa contra uma trama em Virginia City envolvendo uma famosa atriz.",
                    mediaType = VodMediaType.SERIES,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "240 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Bonanza S01E02 - Morte na Montanha",
                    rawTitle = "Bonanza S01E02 Death on Sun Mountain (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/Bonanza_Death_On_Sun_Mountain/Bonanza_Death_On_Sun_Mountain_512kb.mp4",
                    posterUrl = imdbPoster("tt0052451"),
                    category = "Séries & Ação",
                    synopsis = "A descoberta de prata nas montanhas desencadeia conflitos perigosos entre mineradores e os habitantes locais.",
                    mediaType = VodMediaType.SERIES,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "238 MB",
                ),

                // Série 6: Dragnet — A Lei em Ação
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Dragnet S01E01 - A Bomba Humana",
                    rawTitle = "Dragnet S01E01 The Human Bomb (1951) HD Legendado PT-BR",
                    url = "https://archive.org/download/DragnetTheHumanBomb/DragnetTheHumanBomb_512kb.mp4",
                    posterUrl = imdbPoster("tt0043194"),
                    category = "Séries & Policial",
                    synopsis = "O sargento Joe Friday corre contra o tempo em Los Angeles para impedir um atentado dentro da delegacia.",
                    mediaType = VodMediaType.SERIES,
                    year = "1951",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "130 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Dragnet S01E02 - O Grande Assalto",
                    rawTitle = "Dragnet S01E02 The Big Seventeen (1952) HD Legendado PT-BR",
                    url = "https://archive.org/download/DragnetTheBigSeventeen/DragnetTheBigSeventeen_512kb.mp4",
                    posterUrl = imdbPoster("tt0043194"),
                    category = "Séries & Policial",
                    synopsis = "Uma investigação meticulosa leva Joe Friday a desmantelar uma quadrilha organizada na cidade.",
                    mediaType = VodMediaType.SERIES,
                    year = "1952",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "128 MB",
                ),

                // Série 7: As Aventuras de Robin Hood
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "As Aventuras de Robin Hood S01E01 - A Chegada de Robin",
                    rawTitle = "The Adventures of Robin Hood S01E01 The Coming of Robin Hood (1955) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheAdventuresOfRobinHoodS01E01/TheAdventuresOfRobinHoodS01E01_512kb.mp4",
                    posterUrl = imdbPoster("tt0047706"),
                    category = "Séries & Ação",
                    synopsis = "De volta das Cruzadas, Robin descobre suas terras tomadas pelo Xerife de Nottingham e funda o bando de Sherwood.",
                    mediaType = VodMediaType.SERIES,
                    year = "1955",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "132 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "As Aventuras de Robin Hood S01E02 - O Agiota",
                    rawTitle = "The Adventures of Robin Hood S01E02 The Moneylender (1955) HD Legendado PT-BR",
                    url = "https://archive.org/download/TheAdventuresOfRobinHoodS01E02/TheAdventuresOfRobinHoodS01E02_512kb.mp4",
                    posterUrl = imdbPoster("tt0047706"),
                    category = "Séries & Ação",
                    synopsis = "Robin Hood elabora um plano engenhoso para salvar um cavaleiro endividado das garras do Xerife.",
                    mediaType = VodMediaType.SERIES,
                    year = "1955",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "129 MB",
                ),

                // Série 8: One Step Beyond (Além da Imaginação)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Além da Realidade S01E01 - A Noiva Possuída",
                    rawTitle = "One Step Beyond S01E01 The Bride Possessed (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/OneStepBeyond-TheBridePossessed/OneStepBeyond-TheBridePossessed_512kb.mp4",
                    posterUrl = imdbPoster("tt0052442"),
                    category = "Séries & Mistério",
                    synopsis = "Durante a lua de mel, uma recém-casada começa a reviver lembranças exatas de uma mulher misteriosa que ela nunca conheceu.",
                    mediaType = VodMediaType.SERIES,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "134 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Além da Realidade S01E02 - A Noite de 14 de Abril",
                    rawTitle = "One Step Beyond S01E02 Night of April 14th (1959) HD Legendado PT-BR",
                    url = "https://archive.org/download/OneStepBeyond-NightOfApril14th/OneStepBeyond-NightOfApril14th_512kb.mp4",
                    posterUrl = imdbPoster("tt0052442"),
                    category = "Séries & Mistério",
                    synopsis = "Antes da viagem inaugural do Titanic, uma passageira tem premonições assustadoramente detalhadas sobre o destino do navio.",
                    mediaType = VodMediaType.SERIES,
                    year = "1959",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "131 MB",
                ),

                // Série 9: Popeye — O Marinheiro (Episódios Clássicos)
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Popeye Clássico S01E01 - Aladim e a Lâmpada",
                    rawTitle = "Popeye S01E01 Aladdin and His Wonderful Lamp (1939) HD Legendado PT-BR",
                    url = "https://archive.org/download/Popeye_Aladdin_and_His_Wonderful_Lamp/Popeye_Aladdin_and_His_Wonderful_Lamp_512kb.mp4",
                    posterUrl = imdbPoster("tt0031026"),
                    category = "Séries & Animação",
                    synopsis = "Olívia imagina Popeye como Aladim encontrando uma lâmpada mágica capaz de realizar todos os seus desejos.",
                    mediaType = VodMediaType.SERIES,
                    year = "1939",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "96 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Popeye Clássico S01E02 - Cozinha em Apuros",
                    rawTitle = "Popeye S01E02 Cookin' with Gags (1955) HD Legendado PT-BR",
                    url = "https://archive.org/download/Popeye_Cookin_With_Gags/Popeye_Cookin_With_Gags_512kb.mp4",
                    posterUrl = imdbPoster("tt0031026"),
                    category = "Séries & Animação",
                    synopsis = "Em primeiro de abril, Brutus tenta pregar peças em Popeye durante um piquenique com Olívia.",
                    mediaType = VodMediaType.SERIES,
                    year = "1955",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "44 MB",
                ),

                // Série 10: Betty Boop Clássico
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Betty Boop S01E01 - Betty na Terra da Neve",
                    rawTitle = "Betty Boop S01E01 Snow White (1933) HD Legendado PT-BR",
                    url = "https://archive.org/download/BettyBoopSnowWhite1933/BettyBoopSnowWhite1933_512kb.mp4",
                    posterUrl = imdbPoster("tt0024584"),
                    category = "Séries & Animação",
                    synopsis = "Um dos desenhos mais premiados da história: Betty Boop vive uma versão musical e surreal de Branca de Neve com Cab Calloway.",
                    mediaType = VodMediaType.SERIES,
                    year = "1933",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E01",
                    fileSize = "46 MB",
                ),
                VodMirrorSeed(
                    serverKey = "archive_principal",
                    serverName = "Servidor 1 • Cinema VOD (HD)",
                    serverUrl = SOURCE_PRIMARY_URL,
                    title = "Betty Boop S01E02 - A Aventura no Circo",
                    rawTitle = "Betty Boop S01E02 Betty Boop's Penthouse (1933) HD Legendado PT-BR",
                    url = "https://archive.org/download/BettyBoopsPenthouse1933/BettyBoopsPenthouse1933_512kb.mp4",
                    posterUrl = imdbPoster("tt0024584"),
                    category = "Séries & Animação",
                    synopsis = "Koko e Bimbo precisam proteger Betty quando uma criatura de laboratório invade sua cobertura musical.",
                    mediaType = VodMediaType.SERIES,
                    year = "1933",
                    quality = "HD • LEG PT-BR",
                    seasonEpisode = "S01E02",
                    fileSize = "42 MB",
                ),
            )

        // === Servidor 2 (Alternate Mirrors / Different Encoding & Language Options for Multi-Server Selector) ===
        val mirrorItems =
            listOf(
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Sintel",
                    rawTitle = "Sintel (2010) 720p Original EN + Legendas",
                    url = "https://archive.org/download/Sintel/sintel-2048-surround_512kb.mp4",
                    posterUrl = imdbPoster("tt1727587"),
                    category = "Animação & Família",
                    synopsis = "Espelho alternativo Archive.org com áudio original e suporte completo a legendas PT-BR.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2010",
                    quality = "720P • ORIG EN",
                    fileSize = "92 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Tears of Steel",
                    rawTitle = "Tears of Steel (2012) 720p Original EN + Legendas",
                    url = "https://archive.org/download/Tears-of-Steel/tears_of_steel_720p.mp4",
                    posterUrl = imdbPoster("tt2285752"),
                    category = "Ficção Científica",
                    synopsis = "Espelho alternativo Archive.org em 720p para conexões mais rápidas.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2012",
                    quality = "720P • ORIG EN",
                    fileSize = "110 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Big Buck Bunny",
                    rawTitle = "Big Buck Bunny (2008) 720p Surround Archive",
                    url = "https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4",
                    posterUrl = imdbPoster("tt1254207"),
                    category = "Animação & Família",
                    synopsis = "Espelho alternativo em áudio Surround 5.1.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2008",
                    quality = "720P • SURROUND",
                    fileSize = "115 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Elephants Dream",
                    rawTitle = "Elephants Dream (2006) 720p Mirror Archive",
                    url = "https://archive.org/download/ElephantsDream/ed_1024_512kb.mp4",
                    posterUrl = imdbPoster("tt0807840"),
                    category = "Ficção Científica",
                    synopsis = "Espelho alternativo Archive.org com carregamento rápido.",
                    mediaType = VodMediaType.MOVIE,
                    year = "2006",
                    quality = "720P • ORIG EN",
                    fileSize = "84 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "A Noite dos Mortos-Vivos",
                    rawTitle = "Night of the Living Dead (1968) Full HD Restaurado",
                    url = "https://archive.org/download/NightOfTheLivingDead1968_201809/Night%20of%20the%20Living%20Dead%20%281968%29.mp4",
                    posterUrl = imdbPoster("tt0063350"),
                    category = "Terror & Suspense",
                    synopsis = "Cópia restaurada em alta definição no servidor secundário.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1968",
                    quality = "1080P • LEG PT-BR",
                    fileSize = "780 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Charada",
                    rawTitle = "Charade (1963) HD Mirror Alternativo",
                    url = "https://archive.org/download/Charade_1963/Charade_1963_512kb.mp4",
                    posterUrl = imdbPoster("tt0056923"),
                    category = "Suspense & Noir",
                    synopsis = "Espelho alternativo de alta estabilidade.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1963",
                    quality = "HD • ORIG EN",
                    fileSize = "498 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "A Casa dos Maus Espíritos",
                    rawTitle = "House on Haunted Hill (1959) Mirror 2",
                    url = "https://archive.org/download/HouseOnHauntedHill1959/House_on_Haunted_Hill_1959_512kb.mp4",
                    posterUrl = imdbPoster("tt0051744"),
                    category = "Terror & Suspense",
                    synopsis = "Servidor secundário Archive.org.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1959",
                    quality = "HD • ORIG EN",
                    fileSize = "335 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Jejum de Amor",
                    rawTitle = "His Girl Friday (1940) Mirror 2",
                    url = "https://archive.org/download/HisGirlFriday1940/HisGirlFriday1940_512kb.mp4",
                    posterUrl = imdbPoster("tt0032599"),
                    category = "Comédia & Clássicos",
                    synopsis = "Servidor secundário Archive.org.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1940",
                    quality = "HD • ORIG EN",
                    fileSize = "410 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Nosferatu",
                    rawTitle = "Nosferatu (1922) HD Mirror 2",
                    url = "https://archive.org/download/Nosferatu1922_201902/Nosferatu%20%281922%29.mp4",
                    posterUrl = imdbPoster("tt0013442"),
                    category = "Terror & Suspense",
                    synopsis = "Versão restaurada no servidor secundário.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1922",
                    quality = "HD • ORIG",
                    fileSize = "470 MB",
                ),
                VodMirrorSeed(
                    serverKey = "mirror_cdn",
                    serverName = "Servidor 2 • Mirror VOD Alternativo",
                    serverUrl = SOURCE_MIRROR_URL,
                    title = "Metrópolis",
                    rawTitle = "Metropolis (1927) Mirror 2",
                    url = "https://archive.org/download/Metropolis_1927_Fritz_Lang/Metropolis_1927_512kb.mp4",
                    posterUrl = imdbPoster("tt0017136"),
                    category = "Ficção Científica",
                    synopsis = "Servidor secundário restaurado.",
                    mediaType = VodMediaType.MOVIE,
                    year = "1927",
                    quality = "HD • ORIG",
                    fileSize = "560 MB",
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
     * Looks up official IMDb vertical movie/series poster & genres from Stremio's public Cinemeta
     * catalog (`https://v3-cinemeta.strem.io`) so VOD titles without artwork get real cinema posters.
     */
    fun lookupCinemetaPoster(
        client: OkHttpClient,
        title: String,
        mediaType: VodMediaType = VodMediaType.MOVIE,
    ): CinemetaMatch? {
        val clean = title.replace('(', ' ').replace(')', ' ').trim()
        if (clean.length < 2) return null
        val typeSegment = if (mediaType == VodMediaType.SERIES) "series" else "movie"
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val url = "https://v3-cinemeta.strem.io/catalog/$typeSegment/top/search=$encoded.json"
        return runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                    .get()
                    .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                val root = JSONObject(body)
                val metas = root.optJSONArray("metas") ?: return null
                if (metas.length() == 0) return null
                val first = metas.optJSONObject(0) ?: return null
                val imdbId = first.optString("imdb_id").ifBlank { first.optString("id") }
                val poster =
                    first.optString("poster").takeIf { it.startsWith("http") }
                        ?: imdbId.takeIf { it.startsWith("tt") }?.let { imdbPoster(it) }
                        ?: return null
                val genres = mutableListOf<String>()
                val genresArr = first.optJSONArray("genres")
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotBlank()) genres += g
                    }
                }
                CinemetaMatch(
                    imdbId = imdbId,
                    posterUrl = poster,
                    genres = genres,
                    description = first.optString("description").trim(),
                )
            }
        }.getOrNull()
    }

    private fun mapCinemetaGenreToPt(genres: List<String>): String {
        val lower = genres.map { it.lowercase() }
        return when {
            lower.any { it.contains("horror") } -> "Terror & Suspense"
            lower.any { it.contains("sci-fi") || it.contains("science fiction") } -> "Ficção Científica"
            lower.any { it.contains("animation") || it.contains("family") } -> "Animação & Família"
            lower.any { it.contains("thriller") || it.contains("mystery") || it.contains("film-noir") || it.contains("crime") } -> "Suspense & Noir"
            lower.any { it.contains("action") || it.contains("adventure") || it.contains("western") } -> "Ação & Aventura"
            lower.any { it.contains("comedy") } -> "Comédia & Clássicos"
            lower.any { it.contains("documentary") } -> "Documentários"
            lower.any { it.contains("drama") || it.contains("romance") } -> "Drama & Romance"
            else -> "Clássicos do Cinema"
        }
    }

    /**
     * Fetches additional public-domain feature films from Internet Archive's open API,
     * filters out adult/low-quality/Russian uploads, and enriches ONLY titles that match
     * a real IMDb/Cinemeta vertical movie poster (so there are NEVER Archive temple icons!).
     */
    fun fetchArchivePublicDomainMovies(client: OkHttpClient, limit: Int = 18): List<ParsedVodItem> =
        fetchArchiveCatalogPage(client = client, pageIndex = 0, limit = limit, existingUrls = emptySet())

    /**
     * Paginated loader across multiple verified public-domain Internet Archive collections
     * (feature_films, sci_fi_horror, film_noir, comedy_films, classic_cartoons, classic_tv),
     * allowing users to grow the legal VOD catalog to hundreds of movies & series on demand.
     */
    fun fetchArchiveCatalogPage(
        client: OkHttpClient,
        pageIndex: Int,
        limit: Int = 24,
        existingUrls: Set<String> = emptySet(),
    ): List<ParsedVodItem> {
        val safePageIndex = pageIndex.coerceAtLeast(0)
        val (collectionId, fallbackCategory) =
            ARCHIVE_CATALOG_COLLECTIONS[safePageIndex % ARCHIVE_CATALOG_COLLECTIONS.size]
        val archivePage = (safePageIndex / ARCHIVE_CATALOG_COLLECTIONS.size) + 1
        val isSeriesCollection = collectionId == "classic_tv"

        val query =
            URLEncoder.encode(
                "collection:($collectionId) AND mediatype:(movies) AND format:(MPEG4)",
                "UTF-8",
            )
        val rows = (limit * 2).coerceIn(24, 60)
        val url =
            "https://archive.org/advancedsearch.php?q=$query" +
                "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description" +
                "&sort[]=downloads+desc&rows=$rows&page=$archivePage&output=json"

        val fastClient =
            client.newBuilder()
                .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                .build()

        return runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                    .get()
                    .build()
            fastClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return emptyList()
                val parsed = VodRepositoryParser.parse(body, url)
                val out = mutableListOf<ParsedVodItem>()
                val seenLocal = existingUrls.map { it.lowercase() }.toMutableSet()
                for (item in parsed.items) {
                    if (out.size >= limit) break
                    if (item.title.length < 3) continue
                    val normUrl = item.url.trim().lowercase()
                    if (!seenLocal.add(normUrl)) continue
                    val hay = "${item.title} ${item.rawTitle} ${item.synopsis}".lowercase()
                    if (BLOCKED_ARCHIVE_KEYWORDS.any { hay.contains(it) }) continue
                    if (StreamLanguageClassifier.isRussianOrCyrillic(
                            name = item.rawTitle,
                            groupTitle = item.category,
                            tvgId = "",
                            rawExtinf = "",
                            url = item.url,
                        )
                    ) {
                        continue
                    }
                    val targetType = if (isSeriesCollection) VodMediaType.SERIES else item.mediaType
                    // Enrich with real vertical cinema poster via Cinemeta (skip generic Archive temple icons)
                    val meta = lookupCinemetaPoster(fastClient, item.title, targetType) ?: continue
                    val mappedCategory =
                        if (isSeriesCollection) "Séries Clássicas"
                        else mapCinemetaGenreToPt(meta.genres).ifBlank { fallbackCategory }
                    out +=
                        item.copy(
                            posterUrl = meta.posterUrl,
                            category = mappedCategory,
                            mediaType = targetType,
                            quality = "HD • LEG PT-BR",
                            synopsis = item.synopsis.ifBlank { meta.description },
                        )
                }
                out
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
