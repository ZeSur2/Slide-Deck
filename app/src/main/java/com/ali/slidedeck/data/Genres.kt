package com.ali.slidedeck.data

import android.content.pm.ApplicationInfo

/** App genres used by the scanner, the quick start row and the picker filters. Order = priority when matching. */
enum class Genre(val label: String, val short: String, val accent: Long, val keys: List<String>) {
    ANIME(
        "Anime", "ANIME", 0xFFA48FD9,
        listOf(
            "crunchyroll", "aniyomi", "animepahe", "anime", "hidive", "aniwatch", "animeo", "anilist", "myanimelist",
            "kitsu", "funimation", "animixplay", "otaku", "gogoanime", "miruro", "animetosho", "animekai", "shonen",
        ),
    ),
    MANGA(
        "Manga & Books", "READ", 0xFF8BD6A0,
        listOf(
            "mihon", "tachiyomi", "komikku", "mangadex", "manga", "webtoon", "comic", "kindle", "wattpad", "pocketbook",
            "audible", "ebook", "moonreader", "librera", "koreader", "manhwa", "mangayomi", "novel", "reader", "tapas",
            "books", "kobo",
        ),
    ),
    MUSIC(
        "Music", "MUSIC", 0xFF6BC5D9,
        listOf(
            "spotify", "musicolet", "bitchord", "auris", "music", "soundcloud", "namida", "jiosaavn", "gaana", "wynk",
            "shazam", "audiomack", "tidal", "deezer", "poweramp", "metrolist", "innertune", "retromusic", "bandcamp",
            "lastfm", "radio", "podcast", "pocketcasts", "audio", "oto", "pulsar", "phonograph",
        ),
    ),
    MONEY(
        "Money & Pay", "MONEY", 0xFFE0A458,
        listOf(
            "phonepe", "gpay", "googlepay", "paytm", "bhim", "upi", "bank", "sbi", "hdfc", "icici", "kotak", "pnb",
            "cred", "groww", "zerodha", "upstox", "angelone", "paypal", "wallet", "finance", "money", "mobikwik",
            "freecharge", "navi", "slice", "insurance", "mutualfund", "stock", "trading", "coinbase", "binance",
            "wazirx", "coindcx", "axis",
        ),
    ),
    MOVIES(
        "Movies & TV", "MOVIES", 0xFFE0A458,
        listOf(
            "stremio", "nuvio", "netflix", "primevideo", "avod", "hotstar", "jiocinema", "sonyliv", "zee5", "mxplayer",
            "mxtech", "vlc", "plex", "kodi", "youtube", "mubi", "hulu", "disney", "hbo", "tubi", "voot", "xstream",
            "vimeo", "twitch", "moviebox", "cinema", "movie", "series", "tv", "iptv", "film", "video", "player", "mpv",
        ),
    ),
    SOCIAL(
        "Social", "SOCIAL", 0xFFE8837A,
        listOf(
            "instagram", "facebook", "twitter", "threads", "reddit", "snapchat", "pinterest", "tiktok", "linkedin",
            "tumblr", "mastodon", "bluesky", "bereal", "sharechat", "moj", "josh", "x",
        ),
    ),
    CHAT(
        "Chat & Mail", "CHAT", 0xFF6BC5D9,
        listOf(
            "whatsapp", "telegram", "signal", "discord", "messenger", "skype", "viber", "line", "slack", "teams", "zoom",
            "meet", "duo", "sms", "messages", "mail", "gmail", "outlook", "proton", "element", "session", "truecaller",
            "dialer", "contacts",
        ),
    ),
    GAMES(
        "Games", "GAMES", 0xFFE59BC2,
        listOf(
            "game", "games", "gaming", "pubg", "bgmi", "freefire", "minecraft", "roblox", "codm", "callofduty", "supercell", "clashofclans",
            "clash", "genshin", "honkai", "epicgames", "steam", "chess", "ludo", "carrom", "candy", "subway", "miniclip",
            "mobilelegends", "valorant", "wildrift", "fortnite", "garena", "krafton", "pokemon", "ppsspp", "dolphin",
            "retroarch", "aethersx", "drastic", "winlator", "yuzu", "citra", "lemuroid",
        ),
    ),
    BROWSERS(
        "Web", "WEB", 0xFF8FA3B8,
        listOf(
            "chrome", "firefox", "brave", "opera", "edge", "duckduckgo", "vivaldi", "kiwi", "browser", "tor", "ecosia",
            "bromite", "mull", "fennec", "sbrowser",
        ),
    ),
    PHOTO(
        "Photo & Edit", "PHOTO", 0xFFA48FD9,
        listOf(
            "camera", "gallery", "photos", "photo", "snapseed", "lightroom", "vsco", "picsart", "canva", "capcut",
            "alight", "kinemaster", "inshot", "filmora", "davinci", "premiere", "adobe", "procreate", "ibispaint",
            "sketchbook", "bandlab", "flstudio", "blender", "figma", "photoshop", "lens", "remini", "facetune",
            "b612", "snow", "vn", "vita", "scanner", "editor", "audiolab", "wallpaper",
        ),
    ),
    SHOP(
        "Shop & Food", "SHOP", 0xFFE8837A,
        listOf(
            "amazon", "flipkart", "meesho", "myntra", "ajio", "nykaa", "swiggy", "zomato", "blinkit", "zepto",
            "bigbasket", "instamart", "dominos", "mcdonald", "kfc", "pizzahut", "olx", "jiomart", "tatacliq", "snapdeal",
            "shop", "food", "grocery", "delivery",
        ),
    ),
    TRAVEL(
        "Travel & Maps", "TRAVEL", 0xFF8BD6A0,
        listOf(
            "maps", "waze", "mapmyindia", "mappls", "navigation", "gps", "uber", "ola", "rapido", "irctc", "makemytrip",
            "goibibo", "redbus", "ixigo", "cleartrip", "booking", "airbnb", "agoda", "railway", "metro", "flight", "travel",
            "taxi", "cab", "earth",
        ),
    ),
    LEARN(
        "Learning", "LEARN", 0xFF6BC5D9,
        listOf(
            "duolingo", "khan", "byju", "unacademy", "physicswallah", "udemy", "coursera", "quizlet", "anki", "memrise",
            "brainly", "photomath", "edx", "learn", "study", "school", "exam", "dictionary",
        ),
    ),
    WORK(
        "Work & Notes", "WORK", 0xFFD6DCE2,
        listOf(
            "notes", "notion", "keep", "obsidian", "evernote", "onenote", "docs", "sheets", "slides", "drive", "dropbox",
            "onedrive", "office", "word", "excel", "powerpoint", "calendar", "tasks", "todo", "todoist", "ticktick",
            "trello", "asana", "wps", "notepad", "joplin", "simplenote", "markor", "pdf", "sticky", "reminder",
        ),
    ),
    TOOLS(
        "Tools & System", "TOOLS", 0xFF8FA3B8,
        listOf(
            "termux", "github", "calculator", "settings", "clock", "files", "filemanager", "manager", "cleaner", "vpn",
            "wireguard", "proxy", "shizuku", "magisk", "lsposed", "adb", "scene", "battery", "backup", "translate",
            "torrent", "download", "flud", "1dm", "idm", "keyboard", "gboard", "launcher", "widget", "weather",
            "compass", "flashlight", "recorder", "speedtest", "wifi", "bluetooth", "nfc", "qr", "barcode",
            "authenticator", "bitwarden", "keepass", "password", "antivirus", "security", "terminal", "code",
            "vending",
        ),
    ),
    OTHER("Other", "APPS", 0xFF8FA3B8, emptyList()),
}

object Genres {
    private val splitter = Regex("[^a-z0-9]+")

    /** Package name and label are matched against keyword lists; the Play Store category is the fallback. */
    fun classify(packageName: String, label: String, category: Int): Genre {
        val hay = "$packageName $label".lowercase()
        val tokens = hay.split(splitter).filter { it.isNotEmpty() }.toSet()
        for (g in Genre.values()) {
            if (g == Genre.OTHER) continue
            for (k in g.keys) {
                // Short keys must be a whole word (so "tv" never matches "stream"); long keys can sit inside a word.
                val hit = if (k.length >= 5) hay.contains(k) else k in tokens
                if (hit) return g
            }
        }
        return when (category) {
            ApplicationInfo.CATEGORY_GAME -> Genre.GAMES
            ApplicationInfo.CATEGORY_AUDIO -> Genre.MUSIC
            ApplicationInfo.CATEGORY_VIDEO -> Genre.MOVIES
            ApplicationInfo.CATEGORY_IMAGE -> Genre.PHOTO
            ApplicationInfo.CATEGORY_SOCIAL -> Genre.SOCIAL
            ApplicationInfo.CATEGORY_NEWS -> Genre.MANGA
            ApplicationInfo.CATEGORY_MAPS -> Genre.TRAVEL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> Genre.WORK
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> Genre.TOOLS
            else -> Genre.OTHER
        }
    }
}
