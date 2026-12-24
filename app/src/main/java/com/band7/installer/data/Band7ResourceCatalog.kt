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
            title = "米坛社区 · 小米手环 7 专区",
            author = "推荐主站",
            description = "直达小米手环 7 资源商城（分类 90），中文小程序、表盘与工具最全",
            url = "https://www.bandbbs.cn/resources/categories/90/"
        ),
        Band7ResourceItem(
            title = "AmazfitWatchfaces · 手环 7",
            author = "表盘库",
            description = "小米手环 7 专用表盘库，按风格筛选下载 .bin",
            url = "https://amazfitwatchfaces.com/mi-band-7/"
        ),
        Band7ResourceItem(
            title = "mmk.pw · 手环 7 工具站",
            author = "melianmiko",
            description = "ToolBox 等手环 7 工具与使用文档官方页面",
            url = "https://mmk.pw/en/zepp/"
        )
    )
}
