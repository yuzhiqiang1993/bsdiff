package com.yzq.bsdiff.sample.common.theme

import androidx.compose.ui.graphics.Color

/**
 * 「坍缩标尺 · Ratio Scale」精密计量仪色板。
 */
object ScaleColors {
    val Canvas = Color(0xFFF7F8FA)
    val Surface = Color(0xFFFFFFFF)
    val Trough = Color(0xFFEDF0F5)
    val Hairline = Color(0xFFD9DFE8)

    val InkPrimary = Color(0xFF181B22)
    val InkSecondary = Color(0xFF596273)
    val InkTick = Color(0xFF8690A0)

    /** 唯一主强调色：计量钴蓝（配白字对比度 5.27:1）。 */
    val Cobalt = Color(0xFF3868C8)
    val CobaltSoft = Color(0xFFE8EFFA)
    val CobaltOnSoft = Color(0xFF274FA3)

    /** 清透绿（验证通过 / Diff 段，文字 #137A4A 在瓷白底上稳过 AA 4.5:1）。 */
    val GreenFill = Color(0xFF23AD71)
    val GreenText = Color(0xFF137A4A)
    val GreenSoft = Color(0xFFE3F6ED)

    /** 暖琥珀（Extra 段 / 膨胀标尺，配深碳字 #181B22 保持纯正琥珀色相）。 */
    val AmberFill = Color(0xFFECA024)
    val AmberSoft = Color(0xFFFEF4DE)

    /** 正红（中止取消 / 损坏篡改拦截）。 */
    val Red = Color(0xFFD63838)
    val RedSoft = Color(0xFFFDECEC)
}
