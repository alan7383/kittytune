"""Prints why an app closed and where, from the reports macOS keeps of it."""
import json
import sys

for path in sys.argv[1:]:
    try:
        report = json.loads(open(path).read().split("\n", 1)[1])
    except (OSError, ValueError, IndexError) as error:
        print(path, error)
        continue
    print("---", path, report.get("exception"), report.get("termination"), report.get("asi"))
    images = report.get("usedImages", [])

    def show(frames, most):
        for frame in frames[:most]:
            print("   ", images[frame["imageIndex"]].get("name"), frame.get("symbol", hex(frame["imageOffset"]))[:200])

    show(report.get("lastExceptionBacktrace", []), 40)
    for thread in report.get("threads", []):
        if thread.get("triggered"):
            print("  thread", thread.get("name") or thread.get("queue"))
            show(thread["frames"], 60)
