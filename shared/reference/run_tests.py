"""참조 구현이 test-vectors와 일치하는지 확인한다. 실행: python3 shared/reference/run_tests.py"""
import json
from pathlib import Path
from calendar_ref import TODOS, events_on, merge, serialize, sync_months

V = Path(__file__).resolve().parent.parent / "test-vectors"
load = lambda n: json.loads((V / n).read_text(encoding="utf-8"))
count = 0
for c in load("merge.json"):
    assert merge(c["input"]) == c["expected"], c["name"]
    count += 1
for c in load("merge-todos.json"):
    assert merge(c["input"], TODOS) == c["expected"], c["name"]
    count += 1
for c in load("display.json"):
    for day, ids in c["expected"].items():
        assert events_on(c["events"], day) == ids, (c["name"], day)
    count += 1
for c in load("sync-months.json"):
    assert sync_months(c["centers"]) == c["expected"], c["name"]
    count += 1
s = load("serialize.json")
assert serialize(s["input"]).encode() == (V / s["expectedFile"]).read_bytes(), "serialize"
print(f"{count + 1}개 통과")
