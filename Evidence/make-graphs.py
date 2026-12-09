"""
Draws the report graphs from YOUR team's own evidence files.

Run it from the repository root, after running the evidence steps:

    py -m pip install matplotlib        (once)
    py tests\\make-graphs.py

Reads
    evidence/performance-and-integration/benchmark.csv                 (PerformanceBenchmark output)
    evidence/performance-and-integration/junit-reports/*.xml           (JUnit console launcher, --reports-dir)
Writes (PNG, same folder as benchmark.csv)
    throughput.png                  throughput against worker threads, with the 4.3 prediction
    latency-vs-threads.png          mean latency against worker threads
    local-vs-remote-latency.png     local call against remote call, with the 4.4 model
    test-results-by-class.png       passed, failed and skipped tests per test class
    test-time-by-class.png          time spent per test class (only if the report has times)

Options:  --cpu 4 --io 6   the CPU ms and wait ms per request that the benchmark was run with (default 4 and 6)
          --evidence DIR   evidence folder (default: evidence)
          --label TEXT     text printed in the corner of every graph (the sample graphs use REFERENCE SAMPLE)
"""
import argparse
import datetime
import glob
import os
import sys
import xml.etree.ElementTree as ET

try:
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
except ImportError:
    sys.exit("matplotlib is not installed. Run:  py -m pip install matplotlib")

BLUE, GREY, ORANGE, RED, GREEN = "#1f5fa8", "#888888", "#d98c1f", "#b03030", "#3a8f4c"
LABEL = ""   # set with --label; printed in the corner of every graph


def read_text(path):
    """Reads a text file saved as UTF-8, UTF-8 with BOM, or UTF-16 (PowerShell's default for Out-File)."""
    raw = open(path, "rb").read()
    if raw[:2] in (b"\xff\xfe", b"\xfe\xff"):
        return raw.decode("utf-16")
    return raw.decode("utf-8-sig")


def parse_benchmark(path):
    lines = [l.strip() for l in read_text(path).splitlines() if l.strip()]
    result = {"local": None, "remote": None, "threads": []}
    mode = None
    for line in lines:
        if line.startswith("call_type,"):
            mode = "calls"
        elif line.startswith("threads,"):
            mode = "threads"
        elif mode == "calls":
            name, latency, _throughput = line.split(",")[:3]
            result[name] = float(latency)
        elif mode == "threads":
            t, tp, lat = line.split(",")[:3]
            result["threads"].append((int(t), float(tp), float(lat)))
    return result


def footer(fig, source):
    stamp = datetime.date.today().isoformat()
    prefix = (LABEL + " | ") if LABEL else ""
    fig.text(0.99, 0.005, "%sSource: %s, drawn %s" % (prefix, source, stamp), ha="right", va="bottom", fontsize=6.5,
             color="#b03030" if LABEL else "#666666")


def save(fig, path):
    fig.tight_layout(rect=(0, 0.02, 1, 1))
    fig.savefig(path, dpi=150)
    plt.close(fig)
    print("  wrote", path)


def thread_axis(ax, threads):
    ax.set_xscale("log", base=2)
    ax.set_xticks(threads)
    ax.set_xticklabels([str(t) for t in threads])
    ax.minorticks_off()
    ax.set_xlabel("Worker threads")
    ax.grid(alpha=0.3)


def graph_throughput(data, cpu, io, out_dir, source):
    th = [r[0] for r in data["threads"]]
    tp = [r[1] for r in data["threads"]]
    per_thread = 1000.0 / (cpu + io)
    cpu_limit = 1000.0 / cpu
    pred = [min(t * per_thread, cpu_limit) for t in th]
    fig, ax = plt.subplots(figsize=(8, 5))
    ax.plot(th, pred, "--", color=GREY, marker="s", label="Predicted (4.3): min(threads x %.0f, %.0f)" % (per_thread, cpu_limit))
    ax.plot(th, tp, "-o", color=BLUE, linewidth=2, label="Measured")
    ax.axhline(per_thread, color=ORANGE, linestyle=":", label="%.0f req/s: one thread (4.3 i)" % per_thread)
    ax.axhline(cpu_limit, color=RED, linestyle=":", label="%.0f req/s: CPU limit (4.3 ii)" % cpu_limit)
    for x, y in zip(th, tp):
        ax.annotate("%.0f" % y, (x, y), textcoords="offset points", xytext=(0, 10 if y > cpu_limit * 1.02 else -18),
                    ha="center", fontsize=9, color=BLUE, fontweight="bold")
    thread_axis(ax, th)
    ax.set_ylabel("Throughput (requests per second)")
    ax.set_ylim(0, max(max(tp), cpu_limit) * 1.2)
    ax.set_title("Throughput vs worker threads\n(%g ms CPU + %g ms wait per request)" % (cpu, io), fontsize=11)
    ax.legend(loc="lower right", fontsize=8)
    footer(fig, source)
    save(fig, os.path.join(out_dir, "throughput.png"))


def graph_latency(data, cpu, io, out_dir, source):
    th = [r[0] for r in data["threads"]]
    lat = [r[2] for r in data["threads"]]
    fig, ax = plt.subplots(figsize=(8, 5))
    ax.plot(th, lat, "-o", color=BLUE, linewidth=2, label="Measured mean latency")
    ax.axhline(cpu + io, color=GREY, linestyle="--", label="%g ms: one request with no queueing" % (cpu + io))
    for x, y in zip(th, lat):
        ax.annotate("%.1f" % y, (x, y), textcoords="offset points", xytext=(0, 9), ha="center", fontsize=9, color=BLUE, fontweight="bold")
    thread_axis(ax, th)
    ax.set_ylabel("Mean latency per request (ms)")
    ax.set_ylim(0, max(lat) * 1.2)
    ax.set_title("Mean latency vs worker threads\n(latency rises once the CPU is saturated and requests queue)", fontsize=11)
    ax.legend(loc="upper left", fontsize=8)
    footer(fig, source)
    save(fig, os.path.join(out_dir, "latency-vs-threads.png"))


def graph_local_remote(data, out_dir, source):
    local, remote = data.get("local"), data.get("remote")
    if local is None or remote is None:
        print("  skipped local-vs-remote-latency.png: benchmark.csv has no local/remote rows")
        return
    fig, ax = plt.subplots(figsize=(7, 5))
    bars = ax.bar(["Local call", "Remote call\n(RMI, loopback)"], [local, remote], color=[GREEN, BLUE], width=0.5)
    ax.set_yscale("log")
    ax.axhline(2.0, color=RED, linestyle="--", label="4.4 model: 2.0 ms per call over a real network")
    for b, v in zip(bars, [local, remote]):
        ax.annotate("%.3g ms" % v, (b.get_x() + b.get_width() / 2, v), textcoords="offset points", xytext=(0, 6),
                    ha="center", fontsize=10, fontweight="bold")
    ax.set_ylabel("Mean latency per call (ms, log scale)")
    ax.set_title("Local vs remote call latency\n(remote was about %.0f times slower than local in this run)" % (remote / local), fontsize=11)
    ax.grid(axis="y", alpha=0.3)
    ax.legend(loc="center left", fontsize=8)
    footer(fig, source)
    save(fig, os.path.join(out_dir, "local-vs-remote-latency.png"))


def read_junit(report_dir):
    classes = {}
    for path in glob.glob(os.path.join(report_dir, "*.xml")):
        for case in ET.parse(path).getroot().iter("testcase"):
            name = case.get("classname", "?").split(".")[-1]
            c = classes.setdefault(name, {"passed": 0, "failed": 0, "skipped": 0, "time": 0.0, "has_time": False})
            if case.find("failure") is not None or case.find("error") is not None:
                c["failed"] += 1
            elif case.find("skipped") is not None:
                c["skipped"] += 1
            else:
                c["passed"] += 1
            if case.get("time") is not None:
                c["time"] += float(case.get("time"))
                c["has_time"] = True
    return classes


def graph_tests(classes, out_dir, source):
    names = sorted(classes)
    passed = [classes[n]["passed"] for n in names]
    failed = [classes[n]["failed"] for n in names]
    skipped = [classes[n]["skipped"] for n in names]
    fig, ax = plt.subplots(figsize=(8, 0.6 * len(names) + 2.2))
    y = range(len(names))
    ax.barh(y, passed, color=GREEN, label="Passed")
    ax.barh(y, failed, left=passed, color=RED, label="Failed")
    ax.barh(y, skipped, left=[p + f for p, f in zip(passed, failed)], color=GREY, label="Skipped")
    for i, n in enumerate(names):
        total = passed[i] + failed[i] + skipped[i]
        ax.annotate(" %d of %d passed" % (passed[i], total), (total, i), va="center", fontsize=9)
    ax.set_yticks(list(y))
    ax.set_yticklabels(names)
    ax.invert_yaxis()
    ax.set_xlabel("Number of tests")
    ax.set_xlim(0, max(p + f + s for p, f, s in zip(passed, failed, skipped)) * 1.35)
    tp, tf, ts = sum(passed), sum(failed), sum(skipped)
    ax.set_title("Test results by class: %d passed, %d failed, %d skipped" % (tp, tf, ts), fontsize=11)
    ax.legend(loc="lower right", fontsize=8)
    ax.grid(axis="x", alpha=0.3)
    footer(fig, source)
    save(fig, os.path.join(out_dir, "test-results-by-class.png"))


def graph_test_time(classes, out_dir, source):
    timed = {n: c["time"] for n, c in classes.items() if c["has_time"]}
    if not timed:
        print("  skipped test-time-by-class.png: the report has no times")
        return
    names = sorted(timed, key=lambda n: timed[n])
    fig, ax = plt.subplots(figsize=(8, 0.6 * len(names) + 2.2))
    ax.barh(names, [timed[n] for n in names], color=BLUE)
    for i, n in enumerate(names):
        ax.annotate(" %.2f s" % timed[n], (timed[n], i), va="center", fontsize=9)
    ax.set_xlabel("Time (seconds)")
    ax.set_xlim(0, max(timed.values()) * 1.25)
    ax.set_title("Time spent per test class (total %.2f s)" % sum(timed.values()), fontsize=11)
    ax.grid(axis="x", alpha=0.3)
    footer(fig, source)
    save(fig, os.path.join(out_dir, "test-time-by-class.png"))


def main():
    ap = argparse.ArgumentParser(description="Draw report graphs from the evidence files")
    ap.add_argument("--evidence", default="evidence")
    ap.add_argument("--cpu", type=float, default=4.0)
    ap.add_argument("--io", type=float, default=6.0)
    ap.add_argument("--label", default="", help="text printed in the corner of every graph, for example REFERENCE SAMPLE")
    args = ap.parse_args()
    global LABEL
    LABEL = args.label

    out_dir = os.path.join(args.evidence, "performance-and-integration")
    csv_path = os.path.join(out_dir, "benchmark.csv")
    report_dir = os.path.join(out_dir, "junit-reports")
    made = 0

    if os.path.exists(csv_path):
        data = parse_benchmark(csv_path)
        if data["threads"]:
            graph_throughput(data, args.cpu, args.io, out_dir, "benchmark.csv")
            graph_latency(data, args.cpu, args.io, out_dir, "benchmark.csv")
            made += 2
        else:
            print("  benchmark.csv has no thread rows")
        graph_local_remote(data, out_dir, "benchmark.csv")
        made += 1
    else:
        print("  %s not found: run the benchmark first" % csv_path)

    if glob.glob(os.path.join(report_dir, "*.xml")):
        classes = read_junit(report_dir)
        graph_tests(classes, out_dir, "junit-reports")
        graph_test_time(classes, out_dir, "junit-reports")
        made += 1
    else:
        print("  no JUnit XML in %s: run the tests with --reports-dir (see run-evidence.ps1 step 8)" % report_dir)

    print("Done: %d graph(s) drawn." % made)


if __name__ == "__main__":
    main()
