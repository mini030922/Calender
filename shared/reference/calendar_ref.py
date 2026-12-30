"""병합·표시 규칙의 참조 구현. 앱에 들어가는 코드가 아니라 schema.md의 규칙을 실행해 보는 기준이다."""
import json
from calendar import monthrange
from datetime import date, datetime, timedelta

SCHEMA_VERSION = 1
PURGE_DAYS = 90


class Kind:
    """일정과 리마인더는 묶음과 파일 나누는 방법만 다르고 병합 규칙은 같다."""

    def __init__(self, array, groups, key_order, file_of, sort_key, sets=()):
        self.sets = sets
        self.array, self.groups, self.key_order = array, groups, key_order
        self.file_of, self.sort_key = file_of, sort_key
        self.special = {f for _, g in groups for f in g} | {"id", "createdAt", "updatedAt", "deleted", "movedTo"}


EVENTS = Kind(
    "events", [("time", ("date", "endDate", "startTime", "endTime", "allDay"))],
    ("id", "title", "date", "endDate", "startTime", "endTime", "allDay", "note", "createdAt", "updatedAt", "deleted", "movedTo"),
    lambda e: e["date"][:7], lambda e: (e["date"], e["startTime"] or "", e["id"]))

# 리마인더는 파일 하나("todos")에 모두 들어 있다.
TODOS = Kind(
    "todos", [("when", ("date", "dueDate")), ("done", ("done", "doneAt"))],
    ("id", "title", "date", "dueDate", "done", "doneAt", "createdAt", "updatedAt", "deleted"),
    lambda e: "todos", lambda e: (e["createdAt"], e["id"]))

# 반복 일정은 시작한 달과 상관없이 항상 필요하므로 파일 하나("repeats")에 둔다.
REPEATS = Kind(
    "repeats", [("time", ("date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays"))],
    ("id", "title", "date", "endDate", "startTime", "endTime", "allDay", "freq", "every", "weekdays", "until", "skip", "note", "createdAt", "updatedAt", "deleted"),
    lambda e: "repeats", lambda e: (e["createdAt"], e["id"]), sets=("skip",))


def ts(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def fmt(t):
    return t.strftime("%Y-%m-%dT%H:%M:%S.") + f"{t.microsecond // 1000:03d}Z"


def normalize(ev, kind=EVENTS):
    ev = dict(ev)
    if kind is not TODOS:
        ev.setdefault("endDate", ev["date"])
    ev["updatedAt"] = fmt(ts(ev["updatedAt"]))
    ev["createdAt"] = fmt(ts(ev["createdAt"]))
    return ev


def content(ev):
    return {k: v for k, v in ev.items() if k not in ("updatedAt", "movedTo")}


def canon(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True)


def ordered(ev, kind=EVENTS):
    out = {k: ev[k] for k in kind.key_order if k in ev}
    out.update({k: ev[k] for k in sorted(ev) if k not in out})
    return out


def serialize(file, kind=EVENTS):
    head = {k: file[k] for k in ("schemaVersion", "month") if k in file}
    head.update({k: file[k] for k in sorted(file) if k not in ("schemaVersion", "month", kind.array)})
    head[kind.array] = [ordered(e, kind) for e in sorted(file[kind.array], key=kind.sort_key)]
    return json.dumps(head, ensure_ascii=False, indent=2) + "\n"


def collapse(copies):
    """같은 id의 원격 레코드 여러 개 중 하나를 고른다."""
    return max(copies, key=lambda e: (e["updatedAt"], not e["deleted"], e["date"] or "", canon(e)))


def merge_fields(b, l, r, kind):
    """셋 다 있고 양쪽이 모두 바뀐 살아 있는 레코드의 필드 병합."""
    local_later = l["updatedAt"] > r["updatedAt"]
    out, conflicts = {"id": r["id"]}, []
    keys = {k for e in (b, l, r) for k in e} - kind.special
    groups = kind.groups + [(k, (k,)) for k in sorted(keys)]
    for name, fields in groups:
        pick = lambda e: {f: e[f] for f in fields if f in e}
        vb, vl, vr = pick(b), pick(l), pick(r)
        if name in kind.sets:
            # 목록은 넣고 뺀 것을 양쪽 모두 반영한다. 충돌이 없다.
            sb, sl, sr = (set(e.get(name) or []) for e in (b, l, r))
            chosen = {name: sorted((sb | sl | sr) - (sb - sl) - (sb - sr))}
        elif vl == vr or vl == vb:
            chosen = vr
        elif vr == vb:
            chosen = vl
        else:
            chosen = vl if local_later else vr
            conflicts.append({"id": r["id"], "field": name, "kept": "local" if local_later else "remote"})
        out.update(chosen)
    out["createdAt"] = min(l["createdAt"], r["createdAt"])
    out["deleted"] = False
    return out, conflicts


def stamp(out, l, r):
    """병합 결과의 updatedAt. 양쪽 어느 것과도 다르면 둘보다 반드시 커야 한다."""
    if content(out) == content(r):
        return dict(r)
    if content(out) == content(l) and l["updatedAt"] > r["updatedAt"]:
        return dict(l)
    out = dict(out)
    out["updatedAt"] = fmt(ts(max(l["updatedAt"], r["updatedAt"])) + timedelta(milliseconds=1))
    return out


def merge_record(b, l, r, kind):
    if l is None:
        l = b
    if l is None:
        return r, []
    if r is None:
        if b is None:
            return (None if l["deleted"] else l), []
        # 원격에서 삭제된 뒤 기록까지 정리됨
        if content(l) == content(b) or l["deleted"]:
            return None, []
        return l, [{"id": l["id"], "field": "deleted", "kept": "local"}]
    if content(l) == content(r):
        return r, []
    if b is None:
        local_wins = (l["updatedAt"], l["deleted"]) > (r["updatedAt"], r["deleted"])
        return (l if local_wins else r), [{"id": r["id"], "field": "record",
                                           "kept": "local" if local_wins else "remote"}]
    if content(l) == content(b):
        return r, []
    if content(r) == content(b):
        return stamp(l, l, r), []
    if l["deleted"] or r["deleted"]:
        local_wins = (l["updatedAt"], l["deleted"]) > (r["updatedAt"], r["deleted"])
        return (l if local_wins else r), ([] if l["deleted"] == r["deleted"] else
                [{"id": r["id"], "field": "deleted", "kept": "local" if local_wins else "remote"}])
    out, conflicts = merge_fields(b, l, r, kind)
    return stamp(out, l, r), conflicts


def merge(inp, kind=EVENTS):
    month_of = kind.file_of
    base = {e["id"]: normalize(e, kind) for e in inp["base"]}
    local = {e["id"]: normalize(e, kind) for e in inp["local"]}
    base_months = {month_of(e) for e in base.values()}
    fetched, blocked = {}, set()
    for m, f in inp["remote"].items():
        if f is None and m in base_months or f is not None and f["schemaVersion"] > SCHEMA_VERSION:
            blocked.add(m)
        else:
            f = f or {"schemaVersion": SCHEMA_VERSION, **({"month": m} if kind is EVENTS else {}), kind.array: []}
            fetched[m] = {**f, kind.array: [normalize(e, kind) for e in f[kind.array]]}
    files = {}
    for m, f in fetched.items():
        groups = {}
        for e in f[kind.array]:
            groups.setdefault(e["id"], []).append(e)
        files[m] = {i: collapse(c) for i, c in groups.items()}
    before = {m: {i: dict(e) for i, e in f.items()} for m, f in files.items()}

    result, conflicts, need, held = {}, [], set(), []
    for i in sorted(set(base) | set(local) | {i for f in files.values() for i in f}):
        b, l = base.get(i), local.get(i, base.get(i))
        copies = [f[i] for f in files.values() if i in f]
        r = collapse(copies) if copies else None
        changed = l is not None and (b is None or content(l) != content(b))
        newer = r is not None and b is not None and r["updatedAt"] > b["updatedAt"]
        wanted = {month_of(e) for e in (l, b) if e is not None}
        if r is not None and r.get("movedTo"):
            wanted.add(r["movedTo"])
        missing = wanted - set(fetched)
        if missing:
            if l is not None:
                result[i] = l
                if changed or newer:
                    held.append(i)
                    need |= missing - blocked
            continue
        w, c = merge_record(b, l, r, kind)
        conflicts += c
        if w is None:
            continue
        w = dict(w)
        if not w["deleted"]:
            w.pop("movedTo", None)
        result[i] = w
        target = month_of(w)
        if i not in files[target] or files[target][i] != w:
            files[target][i] = w
        for m, f in files.items():
            if m != target and i in f and not f[i]["deleted"]:
                old = {**f[i], "deleted": True, "updatedAt": w["updatedAt"]}
                if not w["deleted"]:
                    old["movedTo"] = target
                f[i] = old

    limit = fmt(ts(inp["now"]) - timedelta(days=PURGE_DAYS))
    push = {}
    for m in sorted(files):
        if files[m] == before[m]:
            continue
        for i in [i for i, e in files[m].items() if e["deleted"] and e["updatedAt"] <= limit
                  and before[m].get(i) == e]:
            del files[m][i]
            if i in result and result[i]["deleted"] and month_of(result[i]) == m:
                del result[i]
        push[m] = json.loads(serialize({**fetched[m], kind.array: list(files[m].values())}, kind))
    return {"local": [ordered(e, kind) for e in sorted(result.values(), key=kind.sort_key)], "push": push,
            "conflicts": sorted(conflicts, key=lambda c: (c["id"], c["field"])),
            "heldIds": held, "needMonths": sorted(need), "blockedMonths": sorted(blocked)}


def visible_on(ev, day):
    if ev["deleted"]:
        return False
    end = ev.get("endDate", ev["date"])
    if not ev["allDay"] and end > ev["date"] and ev["endTime"] == "00:00":
        end = (date.fromisoformat(end) - timedelta(days=1)).isoformat()
    return ev["date"] <= day <= end


def events_on(events, day):
    """그날 목록: 종일 먼저, 그다음 그날 기준 시작 시각순. 전날부터 이어진 일정은 00:00으로 본다."""
    key = lambda e: (not e["allDay"], "" if e["allDay"] else (e["startTime"] if e["date"] == day else "00:00"), e["id"])
    return [e["id"] for e in sorted((e for e in events if visible_on(e, day)), key=key)]


def add_months(m, n):
    y, k = divmod(int(m[:4]) * 12 + int(m[5:]) - 1 + n, 12)
    return f"{y:04d}-{k + 1:02d}"


def sync_months(centers):
    return sorted({add_months(c, n) for c in centers for n in range(-6, 7)})


# ---- 반복 일정 (schema.md 2.2, 4.1)

RULE = ("freq", "every", "weekdays", "until", "skip")
day_of = date.fromisoformat


def sunday(d):
    return d - timedelta(days=(d.weekday() + 1) % 7)


def months(d):
    return d.year * 12 + d.month - 1


def plus_months(d, n):
    y, m = divmod(months(d) + n, 12)
    return date(y, m + 1, min(d.day, monthrange(y, m + 1)[1]))


def starts_on(r, day):
    """day에 새로 시작하는 회차가 있는지."""
    first, every = day_of(r["date"]), max(1, r["every"])
    if day < first or r["until"] and day > day_of(r["until"]) or day.isoformat() in r["skip"]:
        return False
    if r["freq"] == "daily":
        return (day - first).days % every == 0
    if r["freq"] == "weekly":
        days = r["weekdays"] or [(first.weekday() + 1) % 7]
        return (day.weekday() + 1) % 7 in days and (sunday(day) - sunday(first)).days // 7 % every == 0
    n = months(day) - months(first)
    step = {"monthly": every, "yearly": every * 12}.get(r["freq"])
    return step is not None and n % step == 0 and day == plus_months(first, n)


def occurrences(r, start, end):
    """start부터 end까지 하루라도 보이는 회차. id는 "반복 id@시작 날짜"다."""
    if r["deleted"]:
        return []
    start, end = day_of(start), day_of(end)
    length = day_of(r["endDate"]) - day_of(r["date"])
    out, day = [], max(start - length, day_of(r["date"]))
    while day <= end:
        if starts_on(r, day):
            e = {k: v for k, v in r.items() if k not in RULE}
            e.update(id=f"{r['id']}@{day}", date=day.isoformat(), endDate=(day + length).isoformat())
            if any(visible_on(e, (day + timedelta(days=n)).isoformat()) and start <= day + timedelta(days=n) <= end for n in range(length.days + 1)):
                out.append(e)
        day += timedelta(days=1)
    return out


def snap(r):
    """매주 반복의 시작 날짜를 고른 요일로 맞춘다."""
    r = {**r, "weekdays": sorted(set(r["weekdays"])) if r["freq"] == "weekly" else []}
    if r["freq"] != "weekly" or not r["weekdays"]:
        return r
    first = day_of(r["date"])
    n = next(n for n in range(7) if ((first + timedelta(days=n)).weekday() + 1) % 7 in r["weekdays"])
    move = lambda d: (day_of(d) + timedelta(days=n)).isoformat()
    return {**r, "date": move(r["date"]), "endDate": move(r["endDate"])}


def edit_repeat(r, day, edited, scope, new_id):
    """day 회차를 고치거나(edited) 지울 때(None) 저장할 기록. edited의 freq가 null이면 반복을 없앤다는 뜻이다."""
    this = day_of(day)
    single = lambda: {**{k: v for k, v in edited.items() if k not in RULE}, "id": new_id}
    earlier = (this - timedelta(days=1)).isoformat()
    before = any(o["date"] < day for o in occurrences(r, r["date"], earlier)) if r["date"] < day else False
    if scope == "after" and not before:
        scope = "all"
    if scope == "one":
        return {"repeats": [{**r, "skip": sorted({*r["skip"], day})}], "events": [single()] if edited else []}
    delta = day_of(edited["date"]) - this if edited else timedelta()
    shift = lambda days: sorted((day_of(d) + delta).isoformat() for d in days)
    if scope == "after":
        old = {**r, "until": earlier}
        if not edited:
            return {"repeats": [old], "events": []}
        if not edited["freq"]:
            return {"repeats": [old], "events": [single()]}
        return {"repeats": [old, snap({**edited, "id": new_id, "skip": shift(d for d in r["skip"] if d > day)})], "events": []}
    if not edited:
        return {"repeats": [{**r, "deleted": True}], "events": []}
    if not edited["freq"]:
        return {"repeats": [{**r, "deleted": True}], "events": [single()]}
    first, to, unit = day_of(r["date"]), day_of(edited["date"]), {"monthly": 1, "yearly": 12}.get(edited["freq"])
    start = first + delta
    if unit and edited["freq"] == r["freq"]:
        start = first if not delta else plus_months(to, months(first) - months(this))
    elif unit:
        n = max(0, (months(to) - months(first)) // unit * unit)
        start = plus_months(to, -n)
        if start < first and n > 0:
            start = plus_months(to, unit - n)
    length = day_of(edited["endDate"]) - to
    made = lambda s: snap({**edited, "id": r["id"], "date": s.isoformat(), "endDate": (s + length).isoformat(), "skip": shift(r["skip"])})
    # 간격을 바꿔도 지금 고친 회차가 남도록 시작 주나 시작 날짜를 맞춘다.
    if not unit:
        step = timedelta(days=7 if edited["freq"] == "weekly" else 1)
        for n in range(edited["every"]):
            if starts_on(made(start + step * n), to):
                start += step * n
                break
    return {"repeats": [made(start)], "events": []}
