# Glance는 위젯을 WorkManager 작업으로 그리고, WorkManager는 아래 클래스를 이름으로 찾아 만든다.
# 함께 오는 규칙에 생성자가 빠져 있어서 그대로 두면 최적화 때 지워지고 위젯이 로딩에서 멈춘다.
-keepclassmembers class * extends androidx.work.InputMerger { public <init>(); }
-keepclassmembers class * extends androidx.work.ListenableWorker { public <init>(android.content.Context, androidx.work.WorkerParameters); }
-keepclassmembers class * extends androidx.room.RoomDatabase { public <init>(); }
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }

# Glance는 위젯과 동작을 클래스 이름으로 저장한다. 업데이트 뒤에도 같은 이름이어야 서로 뒤바뀌지 않는다.
-keepnames class * extends androidx.glance.appwidget.GlanceAppWidget
-keepnames class * implements androidx.glance.appwidget.action.ActionCallback

# WorkManager도 예약한 작업을 클래스 이름으로 저장한다.
-keepnames class * extends androidx.work.ListenableWorker
