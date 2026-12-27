package cn.mmusic.app.ui.movie

import cn.mmusic.app.data.movie.MovieCategory

/** 影视分类树：与 mxone 模板二级分类对应。 */
object MovieCategories {
    val roots = listOf(
        MovieCategory(1, "电影"),
        MovieCategory(2, "连续剧"),
        MovieCategory(3, "综艺"),
        MovieCategory(4, "动漫"),
    )

    private val children = mapOf(
        1 to listOf(
            MovieCategory(6, "动作片"), MovieCategory(7, "喜剧片"),
            MovieCategory(8, "爱情片"), MovieCategory(9, "科幻片"),
            MovieCategory(10, "恐怖片"), MovieCategory(11, "剧情片"),
            MovieCategory(12, "战争片"), MovieCategory(20, "记录片"),
            MovieCategory(43, "冒险片"), MovieCategory(45, "奇幻片"),
            MovieCategory(46, "悬疑片"), MovieCategory(47, "灾难片"),
            MovieCategory(48, "犯罪片"), MovieCategory(49, "经典片"),
            MovieCategory(53, "动画片"), MovieCategory(44, "其他电影"),
        ),
        2 to listOf(
            MovieCategory(13, "国产剧"), MovieCategory(14, "香港剧"),
            MovieCategory(15, "韩国剧"), MovieCategory(16, "欧美剧"),
            MovieCategory(21, "台湾剧"), MovieCategory(22, "日本剧"),
            MovieCategory(23, "海外剧"), MovieCategory(24, "泰国剧"),
            MovieCategory(35, "短剧"),
        ),
        3 to listOf(
            MovieCategory(25, "大陆综艺"), MovieCategory(26, "港台综艺"),
            MovieCategory(27, "日韩综艺"), MovieCategory(28, "欧美综艺"),
            MovieCategory(51, "其他综艺"),
        ),
        4 to listOf(
            MovieCategory(29, "国产动漫"), MovieCategory(30, "日韩动漫"),
            MovieCategory(31, "欧美动漫"), MovieCategory(32, "港台动漫"),
            MovieCategory(33, "海外动漫"), MovieCategory(52, "其他动漫"),
        ),
    )

    fun childrenOf(parentId: Int): List<MovieCategory> = children[parentId].orEmpty()
}
