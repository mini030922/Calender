package app.calender.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.calender.R

/** 화면 맨 위의 색 머리. 달의 색을 상태 표시줄까지 채우고 큰 숫자를 얹는다. 높이가 정해져 있어 글자 크기 설정은 조금만 따른다. */
@Composable
fun ColorHeader(month: Int, number: Int, unit: String, name: String, onClick: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    val dark = palette.dark
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.1f))) {
        Row(
            Modifier.fillMaxWidth().background(MonthColor.head(month, dark)).statusBarsPadding().height(96.dp).padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sub = MonthColor.headSub(month, dark)
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .then(if (onClick == null) Modifier else Modifier.clickable(onClickLabel = "다른 달로 이동", onClick = onClick))
                    .padding(horizontal = 8.dp).semantics(mergeDescendants = true) { heading(); contentDescription = name },
            ) {
                Text("$number", Modifier.alignByBaseline(), color = Color.White, style = Type.number, maxLines = 1)
                Text(unit, Modifier.alignByBaseline().padding(start = 8.dp), color = sub, style = Type.numberUnit, maxLines = 1)
                if (onClick != null) Icon(painterResource(R.drawable.ic_expand), null, Modifier.align(Alignment.CenterVertically).padding(start = 4.dp, top = 18.dp).size(20.dp), tint = sub)
            }
            Spacer(Modifier.weight(1f))
            actions()
        }
    }
}
