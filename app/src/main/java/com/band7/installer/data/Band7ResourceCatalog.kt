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
            title = "米坛社区 · 手环 7 专区",
            author = "推荐主站",
            description = "中文小程序、表盘与玩机工具资源商城",
            url = "https://www.bandbbs.cn/resources/categories/90/"
        ),
        Band7ResourceItem(
            title = "AmazfitWatchfaces · 手环 7",
            author = "国际表盘库",
            description = "按风格筛选并下载手环 7 专用 .bin 表盘",
            url = "https://amazfitwatchfaces.com/mi-band-7/"
        ),
        Band7ResourceItem(
            title = "mmk.pw · 手环 7 工具站",
            author = "melianmiko",
            description = "ToolBox 等手环 7 实用工具与文档",
            url = "https://mmk.pw/en/zepp/"
        )
    )
}
