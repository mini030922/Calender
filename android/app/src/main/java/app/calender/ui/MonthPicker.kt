package app.calender.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.calender.R
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MonthPickerDialog(current: YearMonth, today: LocalDate, onClose: () -> Unit, onPick: (YearMonth) -> Unit) {
    Dialog(onClose) { MonthPicker(current, today, onPick) }
}

/** 해를 넘기고 달을 누르면 바로 이동한다. */
@Composable
fun MonthPicker(current: YearMonth, today: LocalDate, onPick: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(current.year) }
    val p = palette
    Surface(shape = RoundedCornerShape(24.dp), color = p.bg) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { year-- }, enabled = year > 1970) { Icon(painterResource(R.drawable.ic_expand), "이전 해", Modifier.rotate(90f), tint = p.ink) }
                Text("${year}년", Modifier.weight(1f), color = p.ink, style = Type.heading, textAlign = TextAlign.Center)
                IconButton(onClick = { year++ }, enabled = year < 2169) { Icon(painterResource(R.drawable.ic_expand), "다음 해", Modifier.rotate(-90f), tint = p.ink) }
            }
            for (row in 0 until 4) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 1..3) {
                    val m = YearMonth.of(year, row * 3 + col)
                    val here = m == current
                    Box(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (here) p.accent else Color.Transparent)
                            .selectable(here) { onPick(m) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${m.monthValue}월", color = if (here) p.onAccent else if (m == YearMonth.from(today)) p.accent else p.ink, style = Type.bodyStrong)
                    }
                }
            }
        }
    }
}
