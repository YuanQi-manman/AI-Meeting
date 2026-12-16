"""Run a small, authenticated HTTP workload against a local AI Meeting test instance."""

import argparse
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
import json
from math import ceil
from pathlib import Path
from threading import Barrier
from time import perf_counter
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import HTTPCookieProcessor, Request, build_opener
from uuid import uuid4


class Client:
    def __init__(self, base):
        self.base = base
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        name = "perf_" + uuid4().hex[:16]
        self.csrf = self.request("/api/auth/csrf")
        self.request("/api/auth/register", {
            "username": name, "displayName": "Benchmark", "password": uuid4().hex
        })
        self.csrf = self.request("/api/auth/csrf")

    def request(self, path, data=None, status=200):
        req = Request(self.base + path)
        if data is not None:
            req.data = json.dumps(data).encode("utf-8")
            req.add_header("Content-Type", "application/json")
            req.add_header(self.csrf["headerName"], self.csrf["token"])
        with self.open(req, path) as response:
            if response.status != status:
                raise RuntimeError(f"{path}: expected HTTP {status}, received {response.status}")
            return json.load(response)

    def stream(self, path):
        req = Request(self.base + path + "/events", headers={"Accept": "text/event-stream"})
        return self.open(req, path + "/events")

    def open(self, request, path):
        try:
            return self.http.open(request, timeout=20)
        except HTTPError as response:
            with response:
                try:
                    code = json.loads(response.read(4096)).get("code", "")
                except (ValueError, AttributeError):
                    code = ""
            raise RuntimeError(f"HTTP {response.code} {code} on {path}") from None


def wait_for_state(stream, expected, started, metrics, operation):
    event, data = "", []
    progress_seen = False
    deadline = started + 25
    while perf_counter() < deadline:
        line = stream.readline()
        if not line:
            raise RuntimeError("SSE closed before the expected state")
        line = line.decode("utf-8").rstrip("\r\n")
        if line.startswith("event:"):
            event = line[6:].strip()
        elif line.startswith("data:"):
            data.append(line[5:].lstrip())
        elif not line:
            elapsed = (perf_counter() - started) * 1000
            if event == "progress" and not progress_seen:
                metrics[operation + "_first_progress_ms"].append(elapsed)
                progress_seen = True
            if event == "state":
                payload = json.loads("\n".join(data))
                state = payload.get("status")
                if state == expected:
                    if not progress_seen:
                        raise RuntimeError(f"No progress event received for {operation}")
                    metrics[operation + "_ready_sse_ms"].append(elapsed)
                    return
                if state and state.endswith("_FAILED"):
                    raise RuntimeError(f"Unexpected task state {state}")
            event, data = "", []
    raise TimeoutError(f"Timed out waiting for {expected}")


def timed(metrics, name, call):
    started = perf_counter()
    value = call()
    metrics[name].append((perf_counter() - started) * 1000)
    return value


def interview(client, metrics):
    started = perf_counter()
    created = timed(metrics, "create_http_ms", lambda: client.request("/api/interviews", {
        "requestId": str(uuid4()), "title": "Performance baseline", "tags": ["java", "spring"],
        "difficulty": "MID", "questionCount": 3, "followUps": False
    }, status=202))
    path = "/api/interviews/" + created["id"]
    with client.stream(path) as stream:
        if stream.headers.get_content_type() != "text/event-stream":
            raise RuntimeError("Expected SSE content type")
        wait_for_state(stream, "ACTIVE", started, metrics, "prepare")
        for index in range(3):
            session = client.request(path)
            started = perf_counter()
            timed(metrics, "answer_http_ms", lambda: client.request(path + "/answers", {
                "questionId": session["currentQuestionId"], "requestId": str(uuid4()),
                "answer": "需要结合具体场景说明原因、适用条件与验证方法。"
            }, status=202))
            state = "COMPLETED" if index == 2 else "ACTIVE"
            operation = "final_answer_and_report" if index == 2 else "answer"
            wait_for_state(stream, state, started, metrics, operation)
    report = timed(metrics, "report_http_ms", lambda: client.request(path + "/report"))
    if len(report["questions"]) != 3:
        raise RuntimeError("Expected a report with three scored questions")


def summarize(values):
    ordered = sorted(values)
    return {
        "samples": len(values),
        "p50_ms": round(ordered[ceil(0.50 * len(ordered)) - 1], 2),
        "p95_ms": round(ordered[ceil(0.95 * len(ordered)) - 1], 2),
        "max_ms": round(ordered[-1], 2),
    }


def phase(clients, iterations, run):
    gate = Barrier(len(clients) + 1)

    def worker(client):
        metrics = defaultdict(list)
        errors = []
        gate.wait()
        for _ in range(iterations):
            try:
                run(client, metrics)
            except Exception as error:
                errors.append(f"{type(error).__name__}: {error}")
        return metrics, errors

    measurements = defaultdict(list)
    failures = []
    with ThreadPoolExecutor(max_workers=len(clients)) as executor:
        tasks = [executor.submit(worker, client) for client in clients]
        started = perf_counter()
        gate.wait()
        for task in tasks:
            samples, errors = task.result()
            failures.extend(errors)
            for name, values in samples.items():
                measurements[name].extend(values)
    seconds = perf_counter() - started
    attempted = len(clients) * iterations
    completed = attempted - len(failures)
    return {
        "attempts": attempted, "completed": completed, "errors": len(failures),
        "seconds": round(seconds, 3), "completed_per_second": round(completed / seconds, 2),
        "timings": {name: summarize(values) for name, values in sorted(measurements.items())},
        "failure_detail": failures,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:18081")
    parser.add_argument("--clients", nargs="+", type=int, default=[1, 4, 12])
    parser.add_argument("--interviews", type=int, default=5)
    parser.add_argument("--history-requests", type=int, default=50)
    parser.add_argument("--output", type=Path, default=Path("target/perf-baseline.json"))
    args = parser.parse_args()
    target = urlsplit(args.url)
    if target.scheme != "http" or target.hostname not in {"localhost", "127.0.0.1", "::1"}:
        parser.error("Use a local disposable test app")
    if min(args.clients) < 1 or max(args.clients) > 20 or min(args.interviews, args.history_requests) < 1:
        parser.error("Use 1–20 clients and positive iteration counts")
    clients = [Client(args.url.rstrip("/")) for _ in range(max(args.clients))]
    interview(clients[0], defaultdict(list))
    results = []
    for concurrency in args.clients:
        active = clients[:concurrency]
        interviews = phase(active, args.interviews, interview)
        history = phase(active, args.history_requests, lambda client, metrics: timed(
            metrics, "history_http_ms", lambda: client.request("/api/interviews?status=COMPLETED&page=0&size=20")
        ))
        results.append({"clients": concurrency, "interviews": interviews, "history": history})
        print(f"{concurrency} clients: {interviews['completed']}/{interviews['attempts']} interviews, "
              f"{history['completed']}/{history['attempts']} history requests", flush=True)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(results, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return int(any(run["interviews"]["errors"] or run["history"]["errors"] for run in results))


if __name__ == "__main__":
    raise SystemExit(main())
