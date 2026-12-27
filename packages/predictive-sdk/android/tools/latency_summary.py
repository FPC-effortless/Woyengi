#!/usr/bin/env python3
"""Summarize retained Android latency samples without trimming observations.

Input CSV must contain exactly one column named sample_ms and at least 100 rows.
Percentiles use the nearest-rank definition: sorted[ceil(p*n)-1].
This tool does not establish a performance pass threshold or device qualification.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import sys
from pathlib import Path


def summarize(path: Path) -> dict[str, float | int]:
    with path.open("r", encoding="utf-8", newline="") as stream:
        reader = csv.reader(stream, strict=True)
        try:
            header = next(reader)
        except StopIteration as exc:
            raise ValueError("CSV must contain exactly one column named sample_ms") from exc
        if header != ["sample_ms"]:
            raise ValueError("CSV must contain exactly one column named sample_ms")
        values: list[float] = []
        for row in reader:
            line = reader.line_num
            if not row:
                raise ValueError(f"line {line}: empty CSV row")
            if len(row) != 1:
                raise ValueError(f"line {line}: unexpected extra CSV fields")
            raw = row[0]
            try:
                value = float(raw)
            except ValueError as exc:
                raise ValueError(f"line {line}: sample_ms is not numeric") from exc
            if not math.isfinite(value) or value <= 0:
                raise ValueError(f"line {line}: sample_ms must be finite and positive")
            values.append(value)
    if len(values) < 100:
        raise ValueError(f"at least 100 samples required; received {len(values)}")
    ordered = sorted(values)

    def nearest_rank(p: float) -> float:
        return ordered[math.ceil(p * len(ordered)) - 1]

    return {
        "sample_count": len(ordered),
        "min_ms": ordered[0],
        "max_ms": ordered[-1],
        "p50_ms": nearest_rank(0.50),
        "p95_ms": nearest_rank(0.95),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv_file", type=Path)
    args = parser.parse_args()
    try:
        result = summarize(args.csv_file)
    except (OSError, UnicodeError, csv.Error, ValueError) as exc:
        print(f"invalid latency samples: {exc}", file=sys.stderr)
        return 2
    print(json.dumps(result, sort_keys=True, allow_nan=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
