package app.calender.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** dot은 표시점, soft는 막대 바탕, text는 막대 안과 달력 칸의 글자. */
data class Shade(val dot: Color, val soft: Color, val text: Color)

/** 일정 색. 저장할 때는 이름만 쓰고, 실제 색은 테마에 맞춰 고른다. */
enum class EventColor(val key: String?, val label: String, val light: Shade, val dark: Shade) {
    DEFAULT(null, "기본", Shade(Color(0xFF1E6B52), Color(0xFFDCEEE6), Color(0xFF154D3B)), Shade(Color(0xFF7FCBAE), Color(0xFF1F3F33), Color(0xFFBFE6D6))),
    BLUE("blue", "파랑", Shade(Color(0xFF1F5FBF), Color(0xFFDDE8FA), Color(0xFF1B4A91)), Shade(Color(0xFF8DB4F0), Color(0xFF1E3152), Color(0xFFC3D8FA))),
    PURPLE("purple", "보라", Shade(Color(0xFF7A4CC2), Color(0xFFEAE1F8), Color(0xFF5A3597)), Shade(Color(0xFFB99AF0), Color(0xFF35264F), Color(0xFFDCCBFA))),
    PINK("pink", "분홍", Shade(Color(0xFFC2407F), Color(0xFFFADFEB), Color(0xFF94295D)), Shade(Color(0xFFF09AC0), Color(0xFF4A2236), Color(0xFFFAC9DF))),
    RED("red", "빨강", Shade(Color(0xFFC8372D), Color(0xFFFBE1DE), Color(0xFF9A261E)), Shade(Color(0xFFF08A80), Color(0xFF4C2320), Color(0xFFFAC8C2))),
    ORANGE("orange", "주황", Shade(Color(0xFFC4640F), Color(0xFFFCE6D2), Color(0xFF8A4304)), Shade(Color(0xFFF0A868), Color(0xFF47301A), Color(0xFFFAD7B5))),
    YELLOW("yellow", "노랑", Shade(Color(0xFFB08A10), Color(0xFFF8EBBF), Color(0xFF6B5000)), Shade(Color(0xFFE0C050), Color(0xFF3F3614), Color(0xFFF3E2A0))),
    GRAY("gray", "회색", Shade(Color(0xFF6E757D), Color(0xFFE6E9EB), Color(0xFF454A51)), Shade(Color(0xFF9BA2AA), Color(0xFF2F3438), Color(0xFFD5DADF))),
    ;

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

val EventColor.shade: Shade @Composable get() = if (palette === DarkPalette) dark else light
