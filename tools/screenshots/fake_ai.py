"""A stand-in OpenAI-compatible AI service for checking AI in imports on the emulator: the same realistic
answers every time, no real key and no network. Forkcast's tools/screenshots/fake_ai.py, answering
Forkbook's tasks (parse_recipe, find_source, normalize_ingredients, suggest_ideas, write_recipe,
adapt_recipe) instead of a meal estimate.

  python -X utf8 tools/screenshots/fake_ai.py [--port 8765] [--fail-first N] [--status 429]

The emulator reaches it through `adb -s emulator-5554 reverse tcp:8765 tcp:8765` as http://127.0.0.1:8765.
--fail-first N answers the first N task requests with --status (429 by default), to see the waiting states.
"""
import argparse
import json
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODEL = "demo-text"

RECIPE = {
    "is_recipe": True,
    "title": "Grandma's carrot cake",
    "servings": 10,
    "prep_minutes": 20,
    "cook_minutes": 40,
    "ingredients": [
        {"text": "3 carrots, grated", "inferred": False},
        {"text": "3 eggs", "inferred": False},
        {"text": "2 cups sugar", "inferred": False},
        {"text": "2 cups all-purpose flour", "inferred": False},
        {"text": "1 cup vegetable oil", "inferred": True},
        {"text": "1 tbsp baking powder", "inferred": True},
    ],
    "steps": [
        {"text": "Heat the oven to 180 °C and grease a 22 cm tin.", "inferred": True},
        {"text": "Blend the carrots, eggs and oil until smooth.", "inferred": False},
        {"text": "Stir in the sugar, flour and baking powder.", "inferred": False},
        {"text": "Bake for 40 minutes, until a skewer comes out clean.", "inferred": False},
    ],
    "filled_in": ["servings"],
}

IDEAS = {"ideas": [
    {"name": "Thai basil chicken", "why": "Lean chicken and lots of herbs, quick on a weeknight.", "cuisine": "Thai",
     "minutes": 25, "query": "thai basil chicken recipe"},
    {"name": "Teriyaki salmon rice bowl", "why": "A filling bowl with fish, rice and crisp vegetables.", "cuisine": "Japanese",
     "minutes": 30, "query": "teriyaki salmon bowl recipe"},
    {"name": "Chicken and broccoli stir-fry", "why": "Mostly vegetables and lean meat, with a light sauce.", "cuisine": "Chinese",
     "minutes": 20, "query": "chicken broccoli stir fry recipe"},
]}

WRITTEN = {
    "title": "Thai basil chicken",
    "description": "A quick stir-fry with lots of basil.",
    "servings": 2,
    "prep_minutes": 10,
    "cook_minutes": 12,
    "cuisine": "Thai",
    "ingredients": [
        {"text": "400 g chicken thighs, sliced", "food": "chicken, thigh, meat only, raw", "usda_query": "chicken thigh", "grams": 400},
        {"text": "2 tbsp vegetable oil", "food": "oil, vegetable", "usda_query": "vegetable oil", "grams": 28},
        {"text": "3 cloves garlic", "food": "garlic, raw", "usda_query": "garlic", "grams": 9},
        {"text": "2 tbsp soy sauce", "food": "soy sauce", "usda_query": "soy sauce", "grams": 32},
        {"text": "1 tbsp sugar", "food": "sugar, granulated", "usda_query": "sugar", "grams": 12},
        {"text": "300 g cooked jasmine rice", "food": "rice, white, cooked", "usda_query": "white rice cooked", "grams": 300},
        {"text": "1 cup Thai basil leaves", "food": "basil, fresh", "usda_query": "basil fresh", "grams": 20},
    ],
    "steps": [
        {"text": "Heat the oil in a wok over high heat and fry the garlic for 30 seconds."},
        {"text": "Add the chicken and stir-fry for 6 minutes, until cooked through."},
        {"text": "Stir in the soy sauce and sugar, then the basil, and cook for 1 minute."},
        {"text": "Serve over the rice."},
    ],
}

FITTED = dict(WRITTEN, servings=3, changes=[
    "400 g chicken thighs → 400 g chicken breast",
    "2 tbsp vegetable oil → 1 tbsp vegetable oil",
    "2 servings → 3 servings",
])
FITTED["ingredients"] = [dict(WRITTEN["ingredients"][0], text="400 g chicken breast, sliced", food="chicken, breast, meat only, raw",
                              usda_query="chicken breast")] + \
    [dict(WRITTEN["ingredients"][1], text="1 tbsp vegetable oil", grams=14)] + WRITTEN["ingredients"][2:]

SEARCH = {"dish": "Carrot cake", "creator": "ana.cooks", "site": None, "query": "ana.cooks carrot cake recipe"}


def hints(user_text):
    """One hint per numbered line, with a plain English name; grams only where a line has an amount."""
    items = []
    for line in user_text.splitlines():
        head, _, rest = line.partition(". ")
        if not head.strip().isdigit() or not rest:
            continue
        words = [w for w in rest.replace(",", " ").split() if w.isalpha()]
        name = " ".join(words[-2:]) if words else rest
        item = {"line": int(head), "food": name, "usda_query": name}
        if any(c.isdigit() for c in rest):
            item["grams"] = 100
        items.append(item)
    return {"items": items}


class Handler(BaseHTTPRequestHandler):
    failures_left = 0
    status = 429

    def _send(self, body, code=200):
        data = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):  # noqa: N802 (http.server's naming)
        if self.path.rstrip("/").endswith("/models"):
            self._send({"object": "list", "data": [{"id": MODEL, "object": "model", "owned_by": "demo"}]})
        else:
            self.send_error(404)

    def do_POST(self):  # noqa: N802
        body = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))) or b"{}")
        if not self.path.rstrip("/").endswith("/chat/completions"):
            self.send_error(404)
            return
        messages = body.get("messages", [])
        system = next((m["content"] for m in messages if m.get("role") == "system"), "")
        user = next((m["content"] for m in messages if m.get("role") == "user"), "")
        schema = body.get("response_format", {}).get("json_schema", {}).get("name", "")
        if user.startswith("Reply with the single word"):
            answer = "ok"
        elif Handler.failures_left > 0:
            Handler.failures_left -= 1
            self._send({"error": {"message": "Demo: busy, try again", "type": "rate_limit"}}, Handler.status)
            return
        elif schema == "suggest_ideas":
            answer = json.dumps(IDEAS)
        elif schema == "write_recipe":
            answer = json.dumps(WRITTEN)
        elif schema == "adapt_recipe":
            answer = json.dumps(FITTED)
        elif schema == "find_source" or "web search" in system:
            answer = json.dumps(SEARCH)
        elif schema == "normalize_ingredients" or "USDA food database" in system:
            answer = json.dumps(hints(user))
        else:
            recipe = dict(RECIPE)
            if user.startswith("Mode: correct"):
                recipe["servings"] = 12
                recipe["filled_in"] = []
            answer = json.dumps(recipe)
        time.sleep(2)  # long enough to see "Waiting for …"
        self._send({
            "id": "demo", "object": "chat.completion", "created": int(time.time()), "model": MODEL,
            "choices": [{"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "content": answer}}],
            "usage": {"prompt_tokens": 900, "completion_tokens": 300, "total_tokens": 1200},
        })

    def log_message(self, fmt, *args):
        print("fake_ai:", fmt % args)


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--port", type=int, default=8765)
    p.add_argument("--fail-first", type=int, default=0)
    p.add_argument("--status", type=int, default=429)
    a = p.parse_args()
    Handler.failures_left = a.fail_first
    Handler.status = a.status
    ThreadingHTTPServer(("127.0.0.1", a.port), Handler).serve_forever()
