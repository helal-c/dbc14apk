#!/usr/bin/env python3
"""Compare real captured frame times; never fabricate FPS from runtime duration."""
import argparse
import csv
import json
import math
from pathlib import Path
import statistics

def read_frames(path):
    values = []
    with Path(path).open(newline="", encoding="utf-8-sig") as f:
        reader = csv.DictReader(f)
        if not reader.fieldnames or "frame_ms" not in reader.fieldnames:
            raise ValueError("CSV must contain a frame_ms column.")
        for row in reader:
            x = float(row["frame_ms"])
            if not math.isfinite(x) or not 0 < x <= 60000:
                raise ValueError("Invalid frame duration.")
            values.append(x)
    if len(values) < 300:
        raise ValueError("Collect at least 300 frames after warm-up.")
    return values

def percentile(sorted_frames, p):
    rank = (len(sorted_frames)-1)*p
    i = int(rank)
    return sorted_frames[i] + (sorted_frames[min(i+1,len(sorted_frames)-1)]-sorted_frames[i])*(rank-i)

def metrics(values):
    sorted_frames = sorted(values)
    slow = sorted_frames[-max(1, math.ceil(len(values)*0.01)):]
    return {"frames": len(values), "seconds": sum(values)/1000,
            "fps": 1000/statistics.mean(values),
            "one_percent_low_fps": 1000/statistics.mean(slow),
            "p95_frame_ms": percentile(sorted_frames,.95),
            "p99_frame_ms": percentile(sorted_frames,.99),
            "frames_over_33ms_percent": 100*sum(x>33.333 for x in values)/len(values),
            "frames_over_50ms_percent": 100*sum(x>50 for x in values)/len(values)}

def compare(base, direct):
    a,b = metrics(base), metrics(direct)
    duration_ratio = b["seconds"]/a["seconds"]
    return {"baseline": a, "direct": b,
            "fps_change_percent": 100*(b["fps"]/a["fps"]-1),
            "one_percent_low_change_percent": 100*(b["one_percent_low_fps"]/a["one_percent_low_fps"]-1),
            "duration_match": 0.9 <= duration_ratio <= 1.1,
            "note": "Comparable only with same phone, driver, settings, scene, warm-up and thermal conditions; repeat three times."}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("baseline");p.add_argument("direct")
    args=p.parse_args()
    try:
        print(json.dumps(compare(read_frames(args.baseline), read_frames(args.direct)), indent=2))
    except (OSError, ValueError, TypeError) as e:
        p.error(str(e))
if __name__=="__main__":
    main()
