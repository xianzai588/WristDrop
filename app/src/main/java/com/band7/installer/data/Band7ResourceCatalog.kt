package com.band7.installer.data

enum class ResourceCategory(val label: String) {
    SITE("官方专区")
}

data class Band7ResourceItem(
    val title: String,
    val author: String,
    val description: String,
    val url: String,
    val category: ResourceCategory = ResourceCategory.SITE
)

/**
 * Minimal, honest, verified directory of active Xiaomi Smart Band 7 resource portals.
 * Removed stale/unverified 2023 GitHub release links that have not been runtime-tested
 * on Band 7 firmware 2.2.0.1.
 */
object Band7ResourceCatalog {
    val items: List<Band7ResourceItem> = listOf(
        Band7ResourceItem(
            title = "米坛社区",
            author = "bandbbs.cn",
            description = "手环 7 小程序、表盘与工具（分类 90）",
            url = "https://www.bandbbs.cn/resources/categories/90/"
        ),
        Band7ResourceItem(
            title = "AmazfitWatchfaces",
            author = "amazfitwatchfaces.com",
            description = "手环 7 专用表盘库",
            url = "https://amazfitwatchfaces.com/mi-band-7/"
        ),
        Band7ResourceItem(
            title = "mmk.pw",
            author = "melianmiko",
            description = "ToolBox 工具与文档",
            url = "https://mmk.pw/en/zepp/"
        )
    )
}
