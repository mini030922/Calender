package app.calender.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** dot은 표시점, soft는 막대 바탕, text는 막대 안의 글자. 글자색은 soft 위에서만 읽힌다. */
data class Shade(val dot: Color, val soft: Color, val text: Color)

/** 끝나는 날이거나 지난 할 일. 라벨 색과 섞이지 않게 붉은색은 여기에만 쓴다. */
val DueLight = Shade(Color(0xFFC5362B), Color(0xFFC5362B), Color(0xFFFFFFFF))
val DueDark = Shade(Color(0xFFFF9A8F), Color(0xFFC5362B), Color(0xFFFFFFFF))
val dueShade: Shade @Composable get() = if (palette.dark) DueDark else DueLight

/** 일정 색. 저장할 때는 이름만 쓰고, 실제 색은 테마에 맞춰 고른다. key는 처음 정한 이름이라 지금 색과 다를 수 있다. */
enum class EventColor(val key: String?, val label: String, val light: Shade, val dark: Shade) {
    DEFAULT(null, "일반", Shade(Color(0xFF35803F), Color(0xFF35803F), Color(0xFFFFFFFF)), Shade(Color(0xFF7CC98A), Color(0xFF35803F), Color(0xFFFFFFFF))),
    BLUE("blue", "수업", Shade(Color(0xFF2E66CC), Color(0xFF2E66CC), Color(0xFFFFFFFF)), Shade(Color(0xFF8DB4F0), Color(0xFF2E66CC), Color(0xFFFFFFFF))),
    PURPLE("purple", "공부", Shade(Color(0xFF6A4FCB), Color(0xFF6A4FCB), Color(0xFFFFFFFF)), Shade(Color(0xFFB7A4F5), Color(0xFF6A4FCB), Color(0xFFFFFFFF))),
    PINK("pink", "약속", Shade(Color(0xFF0E7C86), Color(0xFF0E7C86), Color(0xFFFFFFFF)), Shade(Color(0xFF5CC5CF), Color(0xFF0E7C86), Color(0xFFFFFFFF))),
    RED("red", "시험, 마감", Shade(Color(0xFF2A3158), Color(0xFF2A3158), Color(0xFFFFFFFF)), Shade(Color(0xFFD5DBF7), Color(0xFFD5DBF7), Color(0xFF1C2247))),
    ORANGE("orange", "알바, 일", Shade(Color(0xFFF5B23E), Color(0xFFF5B23E), Color(0xFF3A2600)), Shade(Color(0xFFF5B23E), Color(0xFFF5B23E), Color(0xFF3A2600))),
    YELLOW("yellow", "기념일", Shade(Color(0xFFB4BF1E), Color(0xFFD6E04E), Color(0xFF2C3300)), Shade(Color(0xFFD6E04E), Color(0xFFD6E04E), Color(0xFF2C3300))),
    GRAY("gray", "기타", Shade(Color(0xFF5B6874), Color(0xFF5B6874), Color(0xFFFFFFFF)), Shade(Color(0xFF9BA8B4), Color(0xFF5B6874), Color(0xFFFFFFFF))),
    ;

    companion object {
        private val hints = listOf(
            RED to listOf("시험", "마감", "제출", "면접", "고사"),
            YELLOW to listOf("생일", "생신", "기념일", "결혼", "제사"),
            ORANGE to listOf("알바", "근무", "출근", "회의", "미팅"),
            BLUE to listOf("수업", "강의", "학교", "학원", "세미나"),
            PURPLE to listOf("공부", "스터디", "과제", "프로젝트", "포트폴리오"),
            PINK to listOf("약속", "저녁", "점심", "영화", "여행", "모임", "데이트"),
        )

        /** 제목에 든 말로 라벨을 추천한다. 위에 있는 라벨이 먼저다. */
        fun suggest(title: String): EventColor = hints.firstOrNull { (_, words) -> words.any { it in title } }?.first ?: DEFAULT

        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

val EventColor.shade: Shade @Composable get() = if (palette.dark) dark else light
