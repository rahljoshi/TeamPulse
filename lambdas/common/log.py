import json


def log_event(name, **fields):
    print(json.dumps({"event": name, **fields}, default=str), flush=True)
