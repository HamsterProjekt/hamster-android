#!/usr/bin/env python3
"""Generate golden test data from the desktop Hamster parser.

The Android app re-implements the Markdown format of
HamsterProjekt/hamster (src/hamster/storage/markdown.py). This script runs
the desktop code over a corpus and writes what it reads and writes to
app/src/test/resources/golden.json; FormatParityTest checks that the Kotlin
port gives the same answers.

Usage:
    python3 tools/generate_golden.py [path/to/hamster/src]

The default path is ../hamster/src (the repositories side by side).
"""

import json
import os
import sys
import types

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "..", "hamster", "src"))
sys.path.insert(0, SRC)

import warnings
warnings.simplefilter("ignore", SyntaxWarning)

from hamster.lib import datetime as dt  # noqa: E402

# The real configuration needs GSettings; the format only needs the day start.
stub = types.ModuleType("hamster.lib.configuration")
stub.conf = types.SimpleNamespace(day_start=dt.time(5, 30))
sys.modules["hamster.lib.configuration"] = stub

from hamster.lib.fact import Fact, FactError  # noqa: E402
from hamster.storage import markdown  # noqa: E402

DAY = dt.hday(2026, 11, 11)
REF = dt.datetime(2026, 11, 11, 14, 0)

LINES = [
    "09:00 - 10:30 coding@work, login bug, #backend #billable",
    "10:30 - 11:00 email@work",
    "11:00 meeting@work",
    "11:00 meeting",
    "9:15 - 9:45 standup@work",
    "9.15-9.45 standup@work",
    "0915 standup@work",
    "0915-0945 standup@work",
    "09:00 30 run@sport",
    "09:00 - -- 5 km run@sport",
    "09:00 5 km run@sport",
    "23:30 - 00:30 late@work",
    "00:30 - 01:00 night@work",
    "04:00 - 06:00 early@work",
    "2026-11-10 22:00 - 23:00 yesterday@work",
    "2026-11-10 22:00 - 2026-11-12 01:00 long@work",
    "2026-11-10 holiday@life",
    "2026-11-10 2026-11-12 trip@life",
    "09:00 - 10:00 a@b@c",
    "09:00 - 10:00 activity, description with #tag inside, #other",
    "09:00 - 10:00 activity, description, more, #t1 #t2",
    "09:00 - 10:00 activity,, #tag",
    "09:00 - 10:00 activity #nottag",
    "09:00 - 10:00 activity@cat,, notes, #a, #b",
    "09:00 - 10:00 Café@Ünïcode, beskrivelse æøå",
    "09:00 -15 relative",
    "-15 relative start",
    "10.00@cat",
    "10:00@cat",
    "just text",
    "2019-2025 range",
    "12:00 2019-12-05 is a date",
    "  09:00   -   10:00    spaced@out  ,   desc  ",
    "09:00 - 10:00",
    "25:00 bad hour",
    "09:60 bad minute",
]

FACTS = [
    Fact(activity="coding", category="work", start=dt.datetime(2026, 11, 11, 9, 0), end=dt.datetime(2026, 11, 11, 10, 30)),
    Fact(activity="meeting", start=dt.datetime(2026, 11, 11, 11, 0)),
    Fact(activity="12 monkeys", category="film", start=dt.datetime(2026, 11, 11, 20, 0)),
    Fact(activity="5 km run", start=dt.datetime(2026, 11, 11, 9, 0)),
    Fact(activity="notes", description="line one\nline two\n\nline four", start=dt.datetime(2026, 11, 11, 9, 0), end=dt.datetime(2026, 11, 11, 9, 30)),
    Fact(activity="tagged", description="see #ticket123", tags=["ticket123", "billable"], start=dt.datetime(2026, 11, 11, 9, 0)),
    Fact(activity="night", start=dt.datetime(2026, 11, 12, 1, 0), end=dt.datetime(2026, 11, 12, 2, 0)),
    Fact(activity="cross", start=dt.datetime(2026, 11, 11, 23, 0), end=dt.datetime(2026, 11, 12, 6, 0)),
    Fact(activity="comma, inside", start=dt.datetime(2026, 11, 11, 9, 0)),
    Fact(activity="bad tag", tags=["a#b"], start=dt.datetime(2026, 11, 11, 9, 0)),
    Fact(activity="desc, with comma", description="x", start=dt.datetime(2026, 11, 11, 9, 0)),
    Fact(activity="other day", start=dt.datetime(2026, 11, 9, 9, 0), end=dt.datetime(2026, 11, 9, 10, 0)),
]

MONTHS = [
    """# 2026-11

## 2026-11-11

- 09:00 - 10:30 coding@work, login bug, #backend #billable
- 10:30 - 11:00 email@work
- 11:00 meeting@work
  A description that does not fit on the line (several lines,
  or text the one-line syntax cannot express) goes here, indented.
""",
    """Some notes before the days.


## 2026-11-02

Free text kept as is.
- not a fact
* 08:00 - 09:00 star@item

- 09:00 - 10:00 gap@test
  continued

  after a blank line
- 10:00 next

## 2026-11-31

## 2026-11-03
""",
    """# 2026-11
""",
    """""",
    """## 2026-11-05   extra heading text\r
\r
- 09:00 - 10:00 crlf@file\r
""",
]

INDEXES = [
    """# Activities

- an activity without category
- ~~retired~~

## work

- coding
- ~~retired activity~~
- Coding

## Work

- email

# Tags

- backend
- ~~old~~
""",
    "",
    "# Activities\n\n## empty\n\n# Tags\n",
]


def iso(value):
    return value.strftime("%Y-%m-%dT%H:%M") if value else None


def fact_json(fact):
    if fact is None:
        return None
    return {
        "activity": fact.activity,
        "category": fact.category,
        "description": fact.description,
        "tags": list(fact.tags),
        "start": iso(fact.start_time),
        "end": iso(fact.end_time),
    }


def main():
    parsed = []
    for line in LINES:
        fact = Fact.parse(line, default_day=DAY, ref=REF)
        # relative times are read from the clock (parse_fact does not pass ref on): not comparable
        relative = " -15" in line or line.startswith("-")
        item = None if relative else fact_json(markdown.parse_item(["- " + line], DAY))
        parsed.append({"input": line, "fact": None if relative else fact_json(fact), "item": item, "checkItem": not relative, "checkFact": not relative})

    formatted = []
    for fact in FACTS:
        try:
            lines = markdown.format_item(fact, fact.date)
        except FactError:
            lines = None
        formatted.append({"fact": fact_json(fact), "day": fact.date.strftime("%Y-%m-%d"), "lines": lines})

    months = []
    for text in MONTHS:
        month = markdown._Month((2026, 11))
        markdown.parse_month(text, month)
        months.append({
            "input": text,
            "facts": [fact_json(f) for f in month.facts],
            "output": markdown.format_month(month),
        })

    indexes = []
    for text in INDEXES:
        storage = object.__new__(markdown.Storage)
        storage._categories, storage._activities, storage._tags = [], [], []
        storage._by_id = {}
        storage.directory = "/nonexistent"
        markdown._read, real_read = (lambda path: text), markdown._read
        try:
            storage._load_index()
        finally:
            markdown._read = real_read
        indexes.append({"input": text, "output": storage._format_index()})

    out = os.path.join(HERE, "..", "app", "src", "test", "resources", "golden.json")
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"day": "2026-11-11", "ref": iso(REF), "dayStart": "05:30",
                   "parsed": parsed, "formatted": formatted, "months": months, "indexes": indexes},
                  f, ensure_ascii=False, indent=1)
        f.write("\n")
    print("wrote", os.path.normpath(out))


if __name__ == "__main__":
    main()
