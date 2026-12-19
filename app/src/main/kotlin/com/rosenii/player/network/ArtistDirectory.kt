package com.rosenii.player.network

/** The regions the artist directory ("热门歌手 → 查看全部") is sorted into. */
enum class ArtistRegion { Chinese, Western, JapanKorea }

/**
 * Preset well-known artists and groups: the Discover page's "热门歌手" row and the artist directory are made from
 * these names (not parsed from any chart). Each name is looked up in the chosen music source for its avatar and id.
 * Edit the lists to change who is shown; names are searched as written.
 */
object ArtistDirectory {
    val chinese: List<String> = listOf(
        "周杰伦", "林俊杰", "陈奕迅", "邓紫棋", "薛之谦", "周深", "五月天", "张学友", "王菲", "李荣浩",
        "毛不易", "汪苏泷", "田馥甄", "蔡依林", "张杰", "华晨宇", "许嵩", "刘德华", "邓丽君", "孙燕姿",
    )

    val western: List<String> = listOf(
        "Taylor Swift", "Ed Sheeran", "Justin Bieber", "Billie Eilish", "The Weeknd", "Adele", "Bruno Mars",
        "Ariana Grande", "Coldplay", "Maroon 5", "Imagine Dragons", "Dua Lipa", "Eminem", "Rihanna", "Lady Gaga",
        "Katy Perry", "Michael Jackson", "Beyoncé", "Queen", "Shawn Mendes",
    )

    val japanKorea: List<String> = listOf(
        "米津玄師", "YOASOBI", "Official髭男dism", "宇多田ヒカル", "藤井風", "Ado", "King Gnu", "あいみょん",
        "LiSA", "RADWIMPS", "星野源", "back number",
        "防弹少年团", "BLACKPINK", "IU", "NewJeans", "aespa", "G-DRAGON", "Stray Kids", "TWICE",
    )

    fun of(region: ArtistRegion): List<String> = when (region) {
        ArtistRegion.Chinese -> chinese
        ArtistRegion.Western -> western
        ArtistRegion.JapanKorea -> japanKorea
    }

    /** Every directory name once, in region order. */
    val all: List<String> get() = (chinese + western + japanKorea).distinct()

    /** The "热门歌手" row on the Discover page. */
    val hot: List<String> = listOf(
        "周杰伦", "林俊杰", "陈奕迅", "邓紫棋", "周深", "Taylor Swift", "Ed Sheeran", "The Weeknd",
        "米津玄師", "YOASOBI", "IU", "BLACKPINK",
    )
}
