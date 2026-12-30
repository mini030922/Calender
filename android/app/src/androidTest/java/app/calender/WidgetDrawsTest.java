package app.calender;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.time.LocalDate;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * 위젯을 실제로 붙여 내용이 그려지는지 본다. 최적화된 앱에서도 돌아야 하므로 앱 코드를 부르지 않는 자바로 쓴다.
 */
@RunWith(AndroidJUnit4.class)
public class WidgetDrawsTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    private final Context app = inst.getTargetContext();
    private AppWidgetHost host;

    @Before
    public void allowBinding() {
        inst.getUiAutomation().adoptShellPermissionIdentity("android.permission.BIND_APPWIDGET");
    }

    @Test
    public void bothWidgetsDraw() {
        String month = LocalDate.now().getMonthValue() + "월";
        // 첫 위젯이 뜨면서 데이터베이스가 만들어진다.
        waitFor(bind("app.calender.widget.AgendaWidgetReceiver"), LocalDate.now().getDayOfMonth() + "일");
        insertEvent("위젯확인");
        AppWidgetHostView agenda = bind("app.calender.widget.AgendaWidgetReceiver");
        waitFor(agenda, LocalDate.now().getDayOfMonth() + "일");
        waitFor(agenda, "위젯확인");

        // 1쪽에 오늘 일정과 리마인더가 나오고, 탭을 누르면 달력으로 바뀐다.
        insertTodo("할일확인");
        AppWidgetHostView pages = bind("app.calender.widget.MonthWidgetReceiver");
        waitFor(pages, "위젯확인");
        waitFor(pages, "할일확인");
        // 연결하지 않은 앱에서는 동기화 버튼이 연결하라고 알려 준다.
        inst.runOnMainSync(() -> assertTrue("동기화 버튼", click(pages, "동기화")));
        waitFor(pages, "앱에서 연결 필요");
        inst.runOnMainSync(() -> assertTrue("캘린더 탭", click(pages, "달력")));
        waitFor(pages, month);
    }

    private void insertTodo(String title) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(app.getDatabasePath("calendar.db").getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            ContentValues v = new ContentValues();
            v.put("id", "todo");
            v.put("title", title);
            v.put("done", 0);
            v.put("createdAt", "2026-01-01T00:00:00.000Z");
            v.put("updatedAt", "2026-01-01T00:00:00.000Z");
            v.put("deleted", 0);
            v.put("dirty", 1);
            db.insertWithOnConflict("todos", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    private static boolean click(View v, String label) {
        if (label.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) {
            for (View p = v; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) if (p.hasOnClickListeners()) return p.performClick();
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (click(((ViewGroup) v).getChildAt(i), label)) return true;
        return false;
    }

    private void insertEvent(String title) {
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(app.getDatabasePath("calendar.db").getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            ContentValues v = new ContentValues();
            v.put("id", "test");
            v.put("title", title);
            v.put("date", LocalDate.now().toString());
            v.put("endDate", LocalDate.now().toString());
            v.put("allDay", 1);
            v.put("note", "");
            v.put("createdAt", "2026-01-01T00:00:00.000Z");
            v.put("updatedAt", "2026-01-01T00:00:00.000Z");
            v.put("deleted", 0);
            v.put("dirty", 1);
            db.insertWithOnConflict("events", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    private AppWidgetHostView bind(String receiver) {
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        AppWidgetHostView[] out = new AppWidgetHostView[1];
        inst.runOnMainSync(() -> {
            if (host == null) {
                host = new AppWidgetHost(app, 7);
                host.startListening();
            }
            int id = host.allocateAppWidgetId();
            Bundle size = new Bundle();
            size.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 340);
            size.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 340);
            size.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 340);
            size.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 340);
            assertTrue("위젯 연결", manager.bindAppWidgetIdIfAllowed(id, new ComponentName(app.getPackageName(), receiver), size));
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
            assertNotNull(info);
            out[0] = host.createView(app, id, info);
        });
        return out[0];
    }

    private void waitFor(AppWidgetHostView view, String text) {
        String[] seen = {""};
        long end = SystemClock.uptimeMillis() + 60_000;
        while (SystemClock.uptimeMillis() < end) {
            inst.runOnMainSync(() -> {
                float d = app.getResources().getDisplayMetrics().density;
                int px = View.MeasureSpec.makeMeasureSpec((int) (340 * d), View.MeasureSpec.EXACTLY);
                view.measure(px, px);
                view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
                seen[0] = texts(view);
            });
            if (seen[0].contains(text)) {
                Log.i("WidgetDrawsTest", "그려짐: " + seen[0]);
                return;
            }
            SystemClock.sleep(500);
        }
        throw new AssertionError("위젯에 '" + text + "'이 없음. 보이는 글자: [" + seen[0] + "]");
    }

    private static String texts(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + "|";
        StringBuilder s = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) s.append(texts(((ViewGroup) v).getChildAt(i)));
        return s.toString();
    }
}
