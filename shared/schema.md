# 데이터 스키마와 병합 규칙 (schemaVersion 1)

이 문서가 데이터 형식과 병합 규칙의 정본입니다. 두 앱은 `test-vectors/`의 모든 케이스를 통과해야 합니다. 규칙이 모호하면 `reference/calendar_ref.py`의 동작을 따릅니다.

## 1. 파일

`Calender_data` 저장소의 `data/YYYY-MM.json`. 한 달에 파일 하나입니다.

```json
{
  "schemaVersion": 1,
  "month": "2026-03",
  "events": [
    {
      "id": "3f2c9a1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f",
      "title": "치과 예약",
      "date": "2026-03-14",
      "endDate": "2026-03-14",
      "startTime": "14:30",
      "endTime": "15:30",
      "allDay": false,
      "note": "",
      "createdAt": "2026-03-01T02:10:00.000Z",
      "updatedAt": "2026-03-02T09:00:00.000Z",
      "deleted": false
    }
  ]
}
```

일정은 시작 날짜(`date`)가 속한 달의 파일에 둡니다. 다음 달로 이어지는 일정도 시작한 달에만 둡니다. 파일은 비더라도 지우지 않고 `events: []`로 남깁니다.

## 2. 필드

| 필드 | 형식 | 규칙 |
|---|---|---|
| `id` | UUID v4 소문자 | 바뀌지 않음 |
| `title`, `note` | 문자열 | 없으면 빈 문자열 |
| `date` | `YYYY-MM-DD` | 시작 날짜 |
| `endDate` | `YYYY-MM-DD` | 종료 날짜, 그날 포함. 읽을 때 없으면 `date`와 같음 |
| `startTime`, `endTime` | `HH:mm` 또는 `null` | 종일이면 둘 다 `null` |
| `allDay` | 참/거짓 | |
| `createdAt`, `updatedAt` | UTC, 밀리초 3자리 고정 | 문자열로 비교해도 시간순이 됨 |
| `deleted` | 참/거짓 | 삭제 표시 |
| `movedTo` | `YYYY-MM` | 다른 달로 옮겨서 생긴 삭제 표시에만 있음. 옮겨 간 달 |

나중에 추가한 선택 필드입니다. 없으면 기본값으로 보고, 기본값이면 쓰지 않습니다.

| 필드 | 형식 | 규칙 |
|---|---|---|
| `color` | 문자열 | `blue`, `purple`, `pink`, `red`, `orange`, `yellow`, `gray`. 없으면 기본색. 앱에 보이는 라벨 이름은 순서대로 수업, 공부, 약속, 시험·마감, 알바·일, 기념일, 기타, 기본색은 일반. 모르는 이름은 기본색으로 표시하고 값은 보존 |
| `reminders` | 정수 배열, 오름차순 | 시작 몇 분 전에 알릴지. 종일 일정은 시작 날짜 오전 9시 기준. 없으면 알림 없음 |

- 파일에 쓰는 순서와 병합은 모르는 필드와 같습니다(기본 필드 뒤에 이름순, 필드마다 따로 병합). 그래서 이 필드를 모르는 버전과 파일 내용이 같습니다.
- 알림은 기기마다 따로 울립니다.
- 날짜와 시각은 사용자의 로컬 시각 그대로이며 시간대 변환을 하지 않습니다.
- 종료 시점은 시작 시점보다 빠를 수 없습니다.
- 일정을 고칠 때 `updatedAt`은 `max(현재 시각, 이전 updatedAt + 1ms)`입니다. 기기 시계가 뒤로 가도 값이 줄지 않습니다.
- 모르는 필드는 일정과 파일 최상위 모두 그대로 보존합니다.

### 2.1 리마인더 (`data/todos.json`)

체크하는 할 일은 월 파일이 아니라 `{"schemaVersion": 1, "todos": [...]}` 파일 하나에 둡니다.

| 필드 | 형식 | 규칙 |
|---|---|---|
| `id`, `title`, `createdAt`, `updatedAt`, `deleted` | 일정과 같음 | |
| `date` | `YYYY-MM-DD` 또는 `null` | 있으면 그날의 할 일, `null`이면 공용 |
| `dueDate` | `YYYY-MM-DD` 또는 `null` | 공용의 종료 날짜. `date`가 있으면 항상 `null` |
| `done`, `doneAt` | 참/거짓, UTC 시각 또는 `null` | 완료 여부와 완료한 시각 |

- 병합은 일정과 같은 필드별 규칙입니다. `date`와 `dueDate`가 한 묶음, `done`과 `doneAt`이 한 묶음입니다.
- 오늘 목록에는 공용 전부, 오늘 날짜의 할 일, 지난 날짜의 끝내지 않은 할 일이 나옵니다. 종료 날짜가 지난 공용은 끝냈을 때만 숨깁니다.
- 파일 안에서는 `createdAt`, `id` 순으로 정렬합니다. 필드 순서는 `id`, `title`, `date`, `dueDate`, `done`, `doneAt`, `createdAt`, `updatedAt`, `deleted`이고 모르는 필드는 그 뒤에 이름순입니다.
- 앱에서 끝내지 않은 것이 위, 끝낸 것이 맨 아래입니다. 끝내도 지우지 않습니다.

### 2.2 반복 일정 (`data/repeats.json`)

시작한 달과 상관없이 항상 필요하므로 월 파일이 아니라 `{"schemaVersion": 1, "repeats": [...]}` 파일 하나에 둡니다. 규칙만 저장하고 날짜별 회차는 앱이 계산합니다(4.1절). 0.6 이하의 앱은 이 파일을 모르며 건드리지 않습니다.

일정과 같은 필드(`movedTo` 제외)에 다음을 더합니다. `date`와 `endDate`는 첫 회차입니다.

| 필드 | 형식 | 규칙 |
|---|---|---|
| `freq` | 문자열 | `daily`, `weekly`, `monthly`, `yearly`. 모르는 값은 보존하고 표시하지 않음 |
| `every` | 1 이상의 정수 | 간격. 격주는 `weekly`와 `2` |
| `weekdays` | 정수 배열, 오름차순 | `weekly`의 요일. 0이 일요일. 비면 `date`의 요일. 다른 `freq`에서는 빈 배열 |
| `until` | `YYYY-MM-DD` 또는 `null` | 회차가 시작할 수 있는 마지막 날짜, 그날 포함 |
| `skip` | 날짜 배열, 오름차순 | 뺀 회차의 시작 날짜 |

- 병합에서 `date`, `endDate`, `startTime`, `endTime`, `allDay`, `freq`, `every`, `weekdays`가 한 묶음이고 `until`은 따로 봅니다. `skip`은 양쪽에서 넣고 뺀 날짜를 모두 반영하며 충돌이 없습니다.
- 정렬은 `createdAt`, `id` 순입니다. 필드 순서는 `id`, `title`, `date`, `endDate`, `startTime`, `endTime`, `allDay`, `freq`, `every`, `weekdays`, `until`, `skip`, `note`, `createdAt`, `updatedAt`, `deleted`이고 모르는 필드는 그 뒤에 이름순입니다.
- 일반 일정과 반복 일정은 서로 바꿀 때 기존 기록을 삭제 표시하고 새 `id`로 만듭니다.

## 3. 직렬화

UTF-8(BOM 없음), 들여쓰기 2칸, 줄바꿈 LF, 파일 끝 줄바꿈 1개. 한글과 `/`는 이스케이프하지 않습니다. 필드 순서는 `id`, `title`, `date`, `endDate`, `startTime`, `endTime`, `allDay`, `note`, `createdAt`, `updatedAt`, `deleted`, `movedTo`이고, 모르는 필드는 그 뒤에 이름순으로 둡니다. 일정은 `date`, `startTime`(`null` 먼저), `id` 순으로 정렬합니다.

## 4. 날짜별 표시

- `date`부터 `endDate`까지 모든 날에 표시합니다.
- 시간이 있는 여러 날 일정이 00:00에 끝나면 끝나는 날에는 표시하지 않습니다.
- 하루 안의 순서는 종일, 시작 시각, `id` 순입니다. 전날부터 이어진 일정의 시작 시각은 00:00으로 봅니다.

### 4.1 반복 회차

- 회차의 `id`는 `반복 id@시작 날짜`이고 파일에 쓰지 않습니다. 길이는 첫 회차와 같습니다.
- `weekly`의 간격은 일요일로 시작하는 주 단위로, `date`가 속한 주부터 셉니다.
- `monthly`와 `yearly`에서 그 날짜가 없는 달은 마지막 날로 합니다(31일, 2월 29일).
- 한 회차를 고치면 범위에 따라 이렇게 저장합니다. 자세한 동작은 `repeat-edit.json`을 따릅니다.
  - 이 일정만: `skip`에 날짜를 넣고, 고친 내용은 일반 일정으로 만듭니다.
  - 이후 모두: `until`을 전날로 하고, 고친 내용은 새 반복으로 만듭니다. 첫 회차면 모두와 같습니다.
  - 모두: 기록을 고칩니다. 날짜를 옮겼으면 시작과 `skip`도 같은 만큼 옮깁니다.

## 5. 병합

일정마다 세 값을 비교합니다. **기준**은 마지막 동기화 때의 사본, **로컬**은 현재 로컬 값, **원격**은 방금 받은 값입니다. 변경 여부는 `updatedAt`과 `movedTo`를 뺀 내용으로 판단합니다.

**5.1 원격 값 고르기.** 같은 `id`가 여러 달에 있으면 `updatedAt`이 큰 쪽, 같으면 삭제되지 않은 쪽, 그다음 `date`가 늦은 쪽을 고릅니다.

**5.2 비교**

| 로컬 | 원격 | 결과 |
|---|---|---|
| 그대로 | 바뀜 | 원격 |
| 바뀜 | 그대로 | 로컬 |
| 수정 | 수정 | 필드별 병합 |
| 삭제 | 수정 (또는 반대) | `updatedAt`이 큰 쪽. 같으면 삭제 |
| 그대로 | 기준은 있는데 기록이 없음 | 로컬에서도 제거. 원격에서 삭제된 뒤 정리된 것 |
| 수정 | 기준은 있는데 기록이 없음 | 로컬을 살려 다시 올림 |
| 있음 | 있음, 기준 없음 | 레코드 전체를 `updatedAt`이 큰 쪽으로. 같으면 삭제, 그다음 원격 |

**5.3 필드별 병합**
- `date`, `endDate`, `startTime`, `endTime`, `allDay`는 한 묶음입니다. `title`, `note`, 모르는 필드는 각각 따로 봅니다.
- 한쪽만 바꾼 필드는 바꾼 쪽을 씁니다. 양쪽이 다르게 바꿨으면 `updatedAt`이 큰 쪽, 같으면 원격을 쓰고 충돌 로그에 남깁니다.
- `createdAt`은 이른 쪽입니다.
- 결과가 원격과 같으면 원격을 그대로 씁니다. 결과가 로컬과 같고 로컬의 `updatedAt`이 더 크면 로컬을 그대로 씁니다. 그 외에는 `updatedAt`을 둘 중 큰 값 + 1ms로 합니다.

**5.4 달을 옮긴 일정**
- 새 달에 일정을 쓰고, 이전 달의 살아 있는 사본은 `deleted: true`, `movedTo: 새 달`, `updatedAt: 새 레코드와 같은 값`으로 바꿉니다.
- 원격 값이 `movedTo`가 붙은 삭제 표시이고 그 달을 아직 받지 않았다면 삭제로 처리하지 않습니다. 그 달을 받아 다시 병합합니다(`needMonths`). 로컬에 없던 일정이면 무시합니다.

**5.5 안전장치**
- 기준 사본이 있는 달의 파일이 통째로 없거나 `schemaVersion`이 더 높으면 그 달은 읽지도 올리지도 않고 사용자에게 알립니다(`blockedMonths`). JSON을 해석할 수 없는 파일도 같습니다.
- 받지 않은 달이 필요한 일정은 로컬 값을 유지하고 보류합니다(`heldIds`).

**5.6 정리.** 삭제한 지 90일 지난 삭제 표시는 그 달 파일을 다른 이유로 올릴 때 함께 지웁니다. 정리만을 위해 올리지는 않습니다.

## 6. 테스트 데이터

| 파일 | 내용 |
|---|---|
| `merge.json` | `input`(now, base, local, remote)과 `expected`. `remote`에서 빠진 달은 받지 않은 달, `null`은 저장소에 없는 파일 |
| `merge-todos.json` | 리마인더 병합. 형식은 같고 `remote`의 이름은 항상 `todos` |
| `merge-repeats.json` | 반복 일정 병합. `remote`의 이름은 항상 `repeats` |
| `repeat.json` | 규칙과 범위, 보여야 하는 회차 |
| `repeat-edit.json` | 한 회차를 고치거나 지웠을 때 저장할 기록 |
| `display.json` | 날짜별로 보여야 하는 일정 `id` 순서 |
| `sync-months.json` | 기준 달 목록과 동기화 대상 달 |
| `serialize.json`, `serialize-expected.json` | 입력과, 바이트까지 같아야 하는 출력 파일 |

`merge.json`을 비교할 때 객체의 필드 순서는 무시하고 배열 순서는 지킵니다.

참조 구현 확인: `python3 shared/reference/run_tests.py`
