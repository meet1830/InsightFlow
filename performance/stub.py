"""Offline Gemini protocol fixture. Never forward requests or log prompt bodies."""
import json
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock

mode = "normal"
calls = 0
lock = Lock()


def reply(data):
    # F022 C1 and I1 fixtures. Each request carries its own check history.
    base = dict(usedRefs=[], assumptions=[])
    if data["question"].startswith("Investigate yearly"):
        if data.get("observations"):
            return dict(base, type="FINISH", inScope=True, findings=[
                dict(check=1, row=2, column=2, earlierRow=1)])
        return dict(base, type="CHECK", purpose="Compare yearly order counts",
                    inScope=True, parameters=[dict(type="TIMESTAMP", value="2025-01-01T00:00+05:30")], sql=(
                        "SELECT date_trunc('year',timezone('Asia/Kolkata',created_at)) "
                        "AS period, count(*) AS volume FROM public.orders WHERE created_at>=? GROUP BY 1 ORDER BY 1"))
    if data["question"].startswith("Count distinct orders"):
        return dict(base, type="SQL", parameters=[], sql=(
            "SELECT count(DISTINCT i.order_id) AS purchases FROM public.order_items i"))
    raise ValueError("Unknown fixture")


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def send(self, value, status=200):
        body = json.dumps(value).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_GET(self):
        self.send(dict(mode=mode, calls=calls))

    def do_POST(self):
        global mode, calls
        if self.path.startswith("/mode/"):
            new = self.path.split("/")[-1]
            if new not in ("normal", "slow", "429", "503", "timeout", "invalid"):
                return self.send({}, 400)
            mode = new
            return self.do_GET()
        with lock:
            calls += 1
            current = mode
        try:
            request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            data = json.loads(request["contents"][-1]["parts"][0]["text"])
            answer = reply(data)
        except (ValueError, IndexError, KeyError, TypeError):
            return self.send({"error": {"code": 400, "message": "Unknown fixture"}}, 400)
        if current in ("429", "503"):
            return self.send({"error": {"code": int(current), "message": "Synthetic outage",
                                        "status": "UNAVAILABLE" if current == "503"
                                        else "RESOURCE_EXHAUSTED"}}, int(current))
        time.sleep({"slow": 3, "timeout": 20}.get(current, .5))
        text = "{" if current == "invalid" else json.dumps(answer)
        self.send(dict(candidates=[dict(content=dict(role="model", parts=[dict(text=text)]),
                                        finishReason="STOP", index=0)],
                       usageMetadata=dict(promptTokenCount=12, candidatesTokenCount=8,
                                          totalTokenCount=20)))


if __name__ == "__main__":
    ThreadingHTTPServer(("", 8000), Handler).serve_forever()
