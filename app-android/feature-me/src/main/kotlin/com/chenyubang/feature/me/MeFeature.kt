package com.chenyubang.feature.me

/** P13 导航回调由 app 聚合，feature-me 不依赖其他页面实现。 */
data class MeActions(
    val onOpenScope: () -> Unit,
    val onOpenUserExamples: () -> Unit,
    val onOpenSelfTest: () -> Unit,
    val onOpenBackup: () -> Unit,
    val onOpenPack: () -> Unit,
    val onClear: () -> Unit,
    val onCapture: () -> Unit,
)

/**
 * feature-me 模块占位：个人中心页面簇。
 *
 * 负责页面（信息架构 v1.2 §3 页面清单，路由键见开发规范 v1.4 §5.1）：
 *  - P13 我的（路由键 `tab/me`，一级，底部标签④首屏）
 *  - P14 考试范围设置（`settings/scope`，二级）
 *  - P15 备份与恢复（`settings/backup`，二级）
 *  - P16 题库版本与更新（`settings/pack`，二级）
 *  - P26 我的题库（`me/user-examples`，二级）
 *
 * 模块职责：
 *  - P13：考试范围当前值一行、数据概览、设置分组（我的题库 / 考试范围 / 成语自测 / 备份与恢复 / 题库版本）、
 *    本机存储说明块、版本号一行、清空数据入口（触发 P23）、右下角悬浮拍照按钮。
 *  - P14：国考 / 省考（含省份多选，勾选省考时省份默认全选、省份仅为筛选维度）/ 事业编勾选；教师编置灰不可选。
 *  - P15：导出备份（存本机 / 通过系统分享面板另存网盘）与导入备份；全程不登录、不上传。
 *  - P16：题库版本号、收录说明（成语条数 / 真题条数按实际收录）、「检查题库更新」按钮与更新状态区。
 *    题库获取链路按开发规范 v1.4 §4.4：内置包为离线底座 → 每次进入成语库页/例题页自动尝试拉取一次 →
 *    失败回落内置包（版本号不变、主按钮重试）→ 无内置包时用标注 TEST 的 mock 兜底。
 *  - P26：按录入时间倒序展示全部 user_example（含未标错），点行进 P10；本版不做搜索 / 筛选 / 批量管理。
 *  - 学习统计（E2）、复习提醒（D4）只作进阶预留位，不在 MVP 实现。
 *
 * 依赖方向（开发规范 v1.4 §3 硬规则）：
 *  - 允许依赖：`:core-ui`（构件与令牌）、`:core-data`（设置、范围与题库包数据）。
 *  - 禁止依赖：任何其他 feature 模块——feature 之间不得互相依赖。
 *  - `:core-ui` 不得反向依赖本模块。
 *
 * TODO(P13–P16): 按路由表逐页接入界面与 ViewModel；
 * 视觉一律取 core-ui 令牌常量，禁止在页面里写颜色 / 字号 / 圆角 / 间距字面量。
 */
object MeFeature {
    /** 本模块负责的页面号，便于路由接线时核对归属（信息架构 v1.2 §3）。 */
    val OWNED_PAGES: List<String> = listOf("P13", "P14", "P15", "P16", "P24", "P26")
}
