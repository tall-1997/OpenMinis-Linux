package com.openminis.app.ui.tokens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 圆角令牌 —— 这套 UI 之前没有圆角约束层，18 个不同取值散在 50+ 个文件里：
 * 改一处视觉节奏要翻遍全项目，新代码也不知道「该用几」。
 *
 * 实测分布（改造前）：12dp 42 次 / 10dp 42 次 / 8dp 39 次 / 6dp 15 次 /
 * 16dp 15 次 / 14dp 13 次 / 4dp 8 次 / 2dp 7 次 / 24dp 4 次 / 18dp 4 次，
 * 其余 0/1/3/5/17/20/28/32/999 各 1-6 次。
 *
 * 这不是「有人乱写」——10dp 是输入框族、14dp 是图标底板族，各自成体系。
 * 缺的是把它们**命名**，让「哪族用哪档」成为可查的契约，而不是口口相传。
 *
 * 取值阶梯：
 *   2  → 极细圆角（分隔装饰、极小 chip）
 *   4  → 小标签、角标
 *   6  → 紧凑 chip
 *   8  → 小卡片、菜单项
 *   10 → 输入框族（composer、工具卡内框）—— 既有主力档
 *   12 → 标准卡片（设置卡片、列表容器）—— 既有主力档
 *   14 → 图标底板、图片缩略 —— 既有族
 *   16 → 中卡片、弹层
 *   20 → 大卡片
 *   24 → Sheet
 *   28 → 全屏弹层
 *
 * 圆形与胶囊不要在这里造：项目已用 Compose 官方
 * [androidx.compose.foundation.shape.CircleShape]，保持一种写法。
 *
 * 新代码一律从这里取，不要再写 `RoundedCornerShape(N.dp)`。
 * 存量迁移是渐进的：先在新增/改动处用令牌，别为了统一去批量重写正在用的文件。
 */
object MinisShape {

    /** 极细圆角：分隔装饰、极小 chip。 */
    val Hairline = RoundedCornerShape(2.dp)  // token-literal-ok: 圆角令牌定义值

    /** 小标签、角标。 */
    val Badge = RoundedCornerShape(4.dp)  // token-literal-ok: 圆角令牌定义值

    /** 紧凑 chip。 */
    val Chip = RoundedCornerShape(6.dp)  // token-literal-ok: 圆角令牌定义值

    /** 小卡片、菜单项。 */
    val Small = RoundedCornerShape(8.dp)  // token-literal-ok: 圆角令牌定义值

    /** 输入框族：composer 内框、工具卡内框。既有主力档。 */
    val Field = RoundedCornerShape(10.dp)  // token-literal-ok: 圆角令牌定义值

    /** 标准卡片：设置卡片、列表容器。既有主力档。 */
    val Card = RoundedCornerShape(12.dp)  // token-literal-ok: 圆角令牌定义值

    /** 图标底板、图片缩略。既有族。 */
    val Tile = RoundedCornerShape(14.dp)  // token-literal-ok: 圆角令牌定义值

    /** 中卡片、弹层。 */
    val Medium = RoundedCornerShape(16.dp)  // token-literal-ok: 圆角令牌定义值

    /** 大卡片。 */
    val Large = RoundedCornerShape(20.dp)  // token-literal-ok: 圆角令牌定义值

    /** Sheet。 */
    val Sheet = RoundedCornerShape(24.dp)  // token-literal-ok: 圆角令牌定义值

    /** 全屏弹层。 */
    val Fullscreen = RoundedCornerShape(28.dp)  // token-literal-ok: 圆角令牌定义值

    // ─── 单边变体 ──────────────────────────────────────────────────────────
    // 列表首/末行、可展开卡片的「焊接边」需要只圆一侧，避免高亮或涟漪从
    // 直角处溢出。这些是形状语义，不是随手取值，所以单独命名而不是让业务
    // 代码临时拼 RoundedCornerShape(topStart = ..., topEnd = ...)。

    /** 列表首行：只圆顶部。 */
    val CardTop = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)  // token-literal-ok: 圆角令牌定义值

    /** 列表末行：只圆底部。 */
    val CardBottom = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)  // token-literal-ok: 圆角令牌定义值

    /** 可展开卡片折叠态：只圆顶部（与 [Card] 衔接）。 */
    val MediumTop = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)  // token-literal-ok: 圆角令牌定义值

    /** 可展开卡片折叠态：只圆底部。 */
    val MediumBottom = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)  // token-literal-ok: 圆角令牌定义值
}
