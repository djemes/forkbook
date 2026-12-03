"""Turns saved recipe pages into made-up ones with the same markup.

Every tag, attribute name, class, itemprop, JSON key, @type, number, unit, entity and escape stays where it is, so the
parser meets the same shapes; the words people wrote (titles, descriptions, ingredients, steps, names, credits) are
swapped for words from a small food vocabulary, and every link points at example.com. Run once, then check the import
report matches the one from the real pages.
"""
import hashlib
import re
import sys
from pathlib import Path

VOCAB = """
apple barley basil bean beet berry bread broth butter cabbage carrot celery cheese cherry chickpea chive cocoa
coconut corn cream cucumber cumin dill egg fennel fig flour garlic ginger grape herb honey kale leek lemon lentil
lime mango maple melon millet mint mushroom oat olive onion orange paprika parsley pea peach pear pepper plum
potato pumpkin radish raisin rice rosemary rye sage sesame spinach squash sugar thyme tomato turnip walnut wheat
yogurt zucchini crisp golden gentle simple warm fresh tender bright smooth rustic cozy quick hearty light sunny
fold press roll shape scatter spoon drizzle layer brush tuck toast pour swirl dust soak rinse trim slice
""".split()

# Words kept as they are: units, numbers in words, cooking verbs and the words parsers look for, in English,
# Portuguese and French. Short words (one or two letters) are always kept.
KEEP = set("""
cup cups tbsp tbs tsp tablespoon tablespoons teaspoon teaspoons ounce ounces pound pounds lbs gram grams kilogram
kilograms liter liters litre litres milliliter milliliters pinch pinches dash clove cloves can cans package packages
stick sticks slice slices piece pieces large small medium whole half quarter one two three four five six seven eight
nine ten dozen and the for with into until about each then from per plus optional divided taste room temperature
minute minutes min mins hour hours degrees step steps ingredient ingredients instructions instruction method
directions direction preparation prep cook cooking total time serves servings serving yield makes recipe notes note
oven pan bowl pot skillet tray sheet heat bake add mix stir whisk serve cool chop dice mince boil simmer fry roast
grill preheat combine place remove season salt water oil
xícara xícaras xicara colher colheres sopa chá cha gosto pitada lata latas dente dentes ingredientes ingrediente
modo preparo minutos hora horas porções porcoes rendimento forno panela tigela até ate com para sal água agua óleo
cuillère cuillères cuillere soupe café cafe pincée pincee ingrédients ingredients préparation preparation étapes
etapes personnes four sel eau huile avec pour dans les des une
deg amp nbsp quot apos hellip ndash mdash rsquo lsquo rdquo ldquo frac12 frac14 frac34 frac13 frac23
""".split())

URL = re.compile(r"(?:https?:)?(?:\\?/){2}[^\s\"'<>\\,]*(?:\\/[^\s\"'<>\\,]*)*")
KEEP_URL = re.compile(r"^(?:https?:)?(?:\\?/){2}(?:www\.)?schema\.org", re.I)
WORD = re.compile(r"[A-Za-zÀ-ÖØ-öø-ÿ]+")
TOKEN = re.compile(
    r"(?P<url>" + URL.pattern + r")|(?P<esc>\\u0026#?\w+;|\\u[0-9a-fA-F]{4}|\\.)|(?P<ent>&#?\w+;)|(?P<tag></?[A-Za-z][^>]*>)"
    r"|(?P<word>" + WORD.pattern + r")|(?P<other>.)",
    re.S,
)


def fake_url(url: str) -> str:
    if KEEP_URL.match(url):
        return url
    ext = re.search(r"\.(jpe?g|png|webp|gif|mp4|webm|m3u8|mov)\b", url, re.I)
    h = hashlib.md5(url.encode()).hexdigest()[:10]
    return f"https://example.com/{h}" + (f".{ext.group(1).lower()}" if ext else "")


def fake_word(w: str) -> str:
    low = w.lower()
    if len(w) <= 2 or low in KEEP:
        return w
    new = VOCAB[int(hashlib.md5(low.encode()).hexdigest(), 16) % len(VOCAB)]
    if w.isupper():
        return new.upper()
    if w[0].isupper():
        return new.capitalize()
    return new


def scramble(text: str) -> str:
    out = []
    for m in TOKEN.finditer(text):
        kind = m.lastgroup
        s = m.group()
        if kind == "url":
            out.append(fake_url(s))
        elif kind == "word":
            out.append(fake_word(s))
        elif kind == "tag":
            out.append(tag(s))
        else:
            out.append(s)
    return "".join(out)


TEXT_ATTRS = {"content", "alt", "title", "aria-label", "data-title", "value", "label", "data-alt", "data-caption"}
URL_ATTRS = {"href", "src", "srcset", "data-src", "data-srcset", "poster", "action", "data-lazy-src", "data-pin-media"}
ATTR = re.compile(r"""([^\s=/>]+)(\s*=\s*)("[^"]*"|'[^']*'|[^\s>]+)""")


def tag(s: str) -> str:
    def attr(m):
        name, eq, val = m.group(1), m.group(2), m.group(3)
        q = val[0] if val[0] in "\"'" else ""
        inner = val[1:-1] if q else val
        low = name.lower()
        if low in ("srcset", "data-srcset"):
            inner = ", ".join(" ".join([fake_url(p.split()[0])] + p.split()[1:]) for p in inner.split(",") if p.strip())
        elif low in URL_ATTRS:
            if inner and not inner.startswith(("#", "javascript:")):
                inner = fake_url(inner)
        elif low in TEXT_ATTRS:
            inner = scramble(inner)
        return f"{name}{eq}{q}{inner}{q}"

    head = re.match(r"</?[A-Za-z][\w:-]*", s).group()
    return head + ATTR.sub(attr, s[len(head):])


# JSON (and JS) string literals: keys stay, the values of a few structural keys stay, the rest is scrambled.
STRING = re.compile(r'"((?:[^"\\]|\\.)*)"(\s*:)?', re.S)
KEEP_VALUES = {"@type", "@context", "inLanguage", "encodingFormat", "@language"}


def script(body: str) -> str:
    out, pos, last_key = [], 0, None
    for m in STRING.finditer(body):
        out.append(body[pos:m.start()])
        content, colon = m.group(1), m.group(2)
        if colon:
            last_key = content
            out.append(m.group())
        else:
            # A value belongs to the last key seen, also inside an array ("@type": ["Recipe", "NewsArticle"]).
            kept = last_key in KEEP_VALUES
            out.append('"' + (content if kept else scramble(content)) + '"')
        pos = m.end()
    out.append(body[pos:])
    return "".join(out)


PART = re.compile(r"(<script\b[^>]*>)(.*?)(</script>)|(<style\b[^>]*>.*?</style>)|(<!--.*?-->)|(<[A-Za-z/!][^>]*>)", re.S | re.I)


def page(html: str) -> str:
    first, rest = html.split("\n", 1)  # line 1 is the "<!-- source url -->" comment: kept
    out, pos = [], 0
    for m in PART.finditer(rest):
        out.append(scramble_text(rest[pos:m.start()]))
        if m.group(1):
            out.append(tag(m.group(1)) + script(m.group(2)) + m.group(3))
        elif m.group(4) or m.group(5):
            pass  # styles and comments: dropped
        elif m.group(6).startswith("<!"):
            out.append(m.group(6))
        else:
            out.append(tag(m.group(6)))
        pos = m.end()
    out.append(scramble_text(rest[pos:]))
    return first + "\n" + "".join(out)


def scramble_text(t: str) -> str:
    return scramble(t) if t.strip() else t


if __name__ == "__main__":
    for path in map(Path, sys.argv[1:]):
        src = path.read_text(encoding="utf-8")
        path.write_text(page(src), encoding="utf-8", newline="")
        print("done", path.name)
