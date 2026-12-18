package com.openminis.app.ui.tokens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

/**
 * 圆角的**语义层**——在 [MinisDimens] 的数值档位之上命名用途。
 *
 * 为什么要这一层：`MinisDimens` 早已有完整圆角阶梯
 * （radiusXs 2 / radiusXs2 4 / radiusSm3 6 / radiusSm 8 / radiusMd3 10 /
 * radiusMd 12 / radiusLg3 14 / radiusLg 16 / radiusXl 18 / radiusXl2 20 /
 * radiusXxl 24 / radiusHuge 28 / radiusHuge2 32 / radiusPill 999，含 Compact
 * 变体），但它只回答「有几档」，不回答「这个元素该用哪档」。结果是 161 处
 * 字面量绕过令牌直接写 `RoundedCornerShape(12.dp)` —— 数值对了，语义没落地，
 * 换 Compact 时也不会跟着缩。
 *
 * 这一层补的就是那个缺失的映射：**读语义名，值仍来自 dimens**。
 *
 * 用法（在 @Composable 内）：
 * ```
 * Surface(shape = MinisShape.card) { ... }
 * ```
 *
 * 必须 @Composable：dimens 来自 CompositionLocal，Compact 变体要靠它生效。
 * 非 Composable 上下文（如模块级 val）请直接用 `RoundedCornerShape(N.dp)`
 * 并说明原因。
 *
 * 注意：这里刻意**不**重新定义数值。改档位只改 MinisDimens，这一层跟着变。
 */
object MinisShape {

    /** 极细圆角：分隔装饰、极小 chip。→ radiusXs (2) */
    val hairline: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusXs.dp)

    /** 小标签、角标。→ radiusXs2 (4) */
    val badge: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusXs2.dp)

    /** 紧凑 chip。→ radiusSm3 (6) */
    val chip: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusSm3.dp)

    /** 小卡片、菜单项、缩略图。→ radiusSm (8) */
    val small: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusSm.dp)

    /** 输入框族：composer 内框、工具卡内框。→ radiusMd3 (10) */
    val field: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusMd3.dp)

    /** 标准卡片：设置卡片、列表容器。→ radiusMd (12) */
    val card: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusMd.dp)

    /** 图标底板、图片缩略。→ radiusLg3 (14) */
    val tile: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusLg3.dp)

    /** 中卡片、弹层、气泡。→ radiusLg (16) */
    val medium: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusLg.dp)

    /** 大卡片。→ radiusXl2 (20) */
    val large: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusXl2.dp)

    /** Sheet。→ radiusXxl (24) */
    val sheet: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusXxl.dp)

    /** 全屏弹层。→ radiusHuge (28) */
    val fullscreen: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusHuge.dp)

    // ─── 单边变体 ──────────────────────────────────────────────────────────
    // 列表首/末行、可展开卡片的「焊接边」需要只圆一侧，避免高亮或涟漪从
    // 直角处溢出。这些是形状语义，不是随手取值。

    /** 列表首行：只圆顶部（radiusMd 12）。 */
    val cardTop: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusMd.dp
            return RoundedCornerShape(topStart = r, topEnd = r)
        }

    /** 列表末行：只圆底部（radiusMd 12）。 */
    val cardBottom: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusMd.dp
            return RoundedCornerShape(bottomStart = r, bottomEnd = r)
        }

    /** 可展开卡片折叠态：只圆顶部（radiusLg 16）。 */
    val mediumTop: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusLg.dp
            return RoundedCornerShape(topStart = r, topEnd = r)
        }

    /** 可展开卡片折叠态：只圆底部（radiusLg 16）。 */
    val mediumBottom: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusLg.dp
            return RoundedCornerShape(bottomStart = r, bottomEnd = r)
        }

    /** 列表首行（14dp 族）：只圆顶部。→ radiusLg3 */
    val tileTop: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusLg3.dp
            return RoundedCornerShape(topStart = r, topEnd = r)
        }

    /** 列表末行（14dp 族）：只圆底部。→ radiusLg3 */
    val tileBottom: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() {
            val r = Minis.dimens.radiusLg3.dp
            return RoundedCornerShape(bottomStart = r, bottomEnd = r)
        }

    /** 超大圆角：大号胶囊按钮。→ radiusHuge2 (32) */
    val huge: RoundedCornerShape
        @Composable @ReadOnlyComposable
        get() = RoundedCornerShape(Minis.dimens.radiusHuge2.dp)
}
