"""병합·표시 규칙의 참조 구현. 앱에 들어가는 코드가 아니라 schema.md의 규칙을 실행해 보는 기준이다."""
import json
from datetime import date, datetime, timedelta

SCHEMA_VERSION = 1
PURGE_DAYS = 90


class Kind:
    """일정과 리마인더는 묶음과 파일 나누는 방법만 다르고 병합 규칙은 같다."""

    def __init__(self, array, groups, key_order, file_of, sort_key):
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


def ts(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def fmt(t):
    return t.strftime("%Y-%m-%dT%H:%M:%S.") + f"{t.microsecond // 1000:03d}Z"


def normalize(ev, kind=EVENTS):
    ev = dict(ev)
    if kind is EVENTS:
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
        if vl == vr or vl == vb:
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
