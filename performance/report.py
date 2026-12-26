"""Summarize completed runs, retaining raw time series for offline comparison."""
import csv
import json
import math
import sys
import urllib.parse
import urllib.request
from collections import defaultdict
from pathlib import Path


def series(folder, start, end):
    cache = folder / "metrics.json"
    if cache.exists():
        return json.loads(cache.read_text())
    query = '{__name__=~"insightflow_.*|hikaricp_connections_.*|process_cpu_usage|jvm_memory_used_bytes|jvm_gc_pause_seconds_sum|up"}'
    params = urllib.parse.urlencode(dict(query=query, start=start, end=end, step=2))
    with urllib.request.urlopen("http://127.0.0.1:29090/api/v1/query_range?" + params,
                                timeout=15) as response:
        data = json.load(response)["data"]["result"]
    assert data and any(row["metric"]["__name__"] == "insightflow_investigation_queue_size"
                        for row in data), "No benchmark metrics"
    cache.write_text(json.dumps(data))
    return data


def summarize(folders):
    samples = defaultdict(list)
    maxima = defaultdict(float)
    duration = 0
    total = defaultdict(int)
    failures = 0
    rejections = defaultdict(int)
    for folder in folders:
        assert (folder / "complete").exists(), f"Incomplete run {folder}"
        run = json.loads((folder / "run.json").read_text())
        start = run["start"]/1000 + run["warmup"]
        end = start + run["measure"]
        duration += run["measure"]
        for file in folder.glob("*.csv"):
            with file.open() as source:
                for name, value, failed, timestamp in csv.reader(source):
                    if name in ("warmup-rejected", "rejected"):
                        rejections[name] += 1
                        continue
                    if failed == "true":
                        failures += 1
                        continue
                    samples[name].append(float(value))
                    if start <= int(timestamp)/1000 < end:
                        total[name] += 1
        for row in series(folder, start, end):
            metric = row["metric"]
            name = metric["__name__"]
            if name in ("hikaricp_connections_active", "hikaricp_connections_pending",
                        "insightflow_investigation_queue_size", "insightflow_sse_connections_active",
                        "insightflow_investigation_workers_active", "process_cpu_usage"):
                key = name + " " + metric.get("pool", "")
                maxima[key] = max(maxima[key], *(float(v) for _, v in row["values"]))
    print("Seconds", duration, "failures", failures)
    print("Queue rejections during warm-up", rejections["warmup-rejected"],
          "during measurement", rejections["rejected"])
    print("operation samples p50 p95 completed/s")
    for name, values in sorted(samples.items()):
        values.sort()
        rate = "-" if name.startswith(("reads-", "max-stall")) else round(total[name]/duration, 3)
        print(name, len(values), *(values[math.ceil(len(values)*q)-1] for q in (.5,.95)), rate)
        if len(values) < 20:
            print("  sparse", values)
    for name, peak in sorted(maxima.items()):
        print(name, round(peak, 4))


if __name__ == "__main__":
    summarize([Path(arg) for arg in sys.argv[1:]])
