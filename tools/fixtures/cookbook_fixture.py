"""
Makes the test cookbook for Phase 5.3: 20 recipes written for these tests, laid out like a real book (title page,
contents, chapter openers, running headers, page numbers, an index), as

  tools/fixtures/weeknight_kitchen.pdf          a PDF with a text layer
  tools/fixtures/weeknight_kitchen_scanned.pdf  three of its pages as pictures only, for OCR
  core/importer/src/test/resources/cookbook/weeknight_kitchen.txt
                                                the pages' lines as laid out, pages split by a form feed

Run: python -X utf8 tools/fixtures/cookbook_fixture.py   (needs Pillow for the scanned sample)
"""
import os
import textwrap

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
BOOK = "THE WEEKNIGHT KITCHEN"
LINES_PER_PAGE = 46
WRAP = 78

# Each recipe: title, headnote, serves line, time line, ingredient groups, steps, options.
# style: "headings" (Ingredients / Method), "caps" (INGREDIENTS / METHOD), "plain" (no headings),
# "pt" (Ingredientes / Modo de preparo), "need" (You will need / How to make it).
RECIPES = [
    ("Soups", [
        dict(title="Roasted Tomato Soup", style="headings", numbered=True,
             note="Roasting the tomatoes first gives this soup a deep, sweet flavor. It keeps for three days in the fridge and freezes well.",
             serves="Serves 4", time="Prep 15 min · Cook 50 min",
             groups=[(None, ["1 kg ripe tomatoes, halved", "1 red onion, cut into wedges", "4 garlic cloves, unpeeled",
                             "3 tbsp olive oil", "500 ml vegetable stock", "1 tsp sugar", "Salt and pepper"])],
             steps=["Heat the oven to 200°C. Spread the tomatoes, onion and garlic on a tray, drizzle with the oil and roast for 40 minutes, until soft and a little charred.",
                    "Squeeze the garlic out of its skins. Tip everything into a pan with the stock and sugar and simmer for 10 minutes.",
                    "Blend until smooth, season to taste and serve hot."]),
        dict(title="Red Lentil and Coconut Soup", style="plain", numbered=False,
             note="A store-cupboard soup that is ready in half an hour.",
             serves="Serves 4", time="Ready in 30 min",
             groups=[(None, ["1 tbsp vegetable oil", "1 onion, chopped", "2 tsp curry powder", "200 g red lentils",
                             "400 ml can coconut milk", "700 ml vegetable stock", "1 lime, juiced"])],
             steps=["Warm the oil in a large pan and soften the onion for 5 minutes. Stir in the curry powder and cook for a minute more.",
                    "Add the lentils, coconut milk and stock. Bring to a boil, then simmer for 20 minutes, stirring now and then, until the lentils have fallen apart.",
                    "Stir in the lime juice and season with salt before serving."]),
        dict(title="Chicken Noodle Soup", style="headings", numbered=True, fill_before=30,
             note="The soup we make whenever someone in the house has a cold. Use any small pasta if you have no egg noodles.",
             serves="Serves 6", time="Prep 20 min · Cook 1 hr",
             groups=[(None, ["2 tbsp butter", "1 onion, diced", "2 carrots, sliced", "2 celery sticks, sliced",
                             "2 garlic cloves, crushed", "2 litres chicken stock", "500 g chicken thighs, skinless",
                             "1 bay leaf", "150 g egg noodles", "2 tbsp chopped parsley"])],
             steps=["Melt the butter in a large pot over medium heat. Add the onion, carrots and celery and cook gently for 10 minutes, until soft but not brown.",
                    "Add the garlic and cook for 1 minute. Pour in the stock, add the chicken and the bay leaf and bring to a simmer.",
                    "Cover and simmer for 30 minutes, then lift out the chicken, shred it with two forks and return it to the pot.",
                    "Add the noodles and cook for 6 to 8 minutes, until tender. Remove the bay leaf.",
                    "Stir in the parsley, taste for salt and pepper and ladle into warm bowls."]),
        dict(title="Sopa de Feijão Preto", style="pt", numbered=True,
             note="Uma sopa simples e encorpada, ótima para os dias frios.",
             serves="Rende 6 porções", time="Preparo 1 h",
             groups=[(None, ["500 g de feijão preto cozido", "1 cebola picada", "3 dentes de alho", "2 colheres de sopa de azeite",
                             "1 litro de caldo de legumes", "1 colher de chá de cominho"])],
             steps=["Aqueça o azeite e refogue a cebola e o alho até dourar.",
                    "Junte o feijão, o caldo e o cominho e cozinhe por 20 minutos.",
                    "Bata metade da sopa no liquidificador, volte para a panela e acerte o sal."]),
        dict(title="Leek and Potato Soup", style="plain", numbered=True, share=True,
             note=None, serves="Serves 4", time="Cook 35 min",
             groups=[(None, ["30 g butter", "3 leeks, sliced", "2 medium potatoes, diced", "1 litre chicken stock", "100 ml double cream"])],
             steps=["Melt the butter and cook the leeks gently for 10 minutes.",
                    "Add the potatoes and stock and simmer for 20 minutes, until the potatoes are soft.",
                    "Blend, stir in the cream and season well."]),
    ]),
    ("Mains", [
        dict(title="Lemon Chicken Thighs", style="headings", numbered=True,
             note="Crisp skin, a bright sauce and only one pan to wash.",
             serves="Serves 4", time="Prep 10 min · Cook 40 min",
             groups=[(None, ["8 bone-in chicken thighs", "2 lemons", "4 garlic cloves, sliced", "2 tbsp olive oil",
                             "1 tbsp honey", "1 tsp dried oregano", "150 ml chicken stock"])],
             steps=["Heat the oven to 200°C. Season the chicken all over with salt and pepper.",
                    "Brown the thighs skin side down in the oil in an ovenproof pan for 8 minutes, until the skin is golden.",
                    "Turn them over, add the garlic, the juice of one lemon, the honey, oregano and stock, and tuck slices of the second lemon around the chicken.",
                    "Roast for 25 minutes and spoon the juices over before serving."]),
        dict(title="Spaghetti with Garlic and Chili", style="plain", numbered=False, share=True,
             note="Midnight pasta.", serves="Serves 2", time="Ready in 15 min",
             groups=[(None, ["200 g spaghetti", "4 tbsp olive oil", "3 garlic cloves, thinly sliced", "1 tsp chili flakes", "2 tbsp chopped parsley"])],
             steps=["Cook the spaghetti in plenty of salted boiling water until just tender.",
                    "Meanwhile warm the oil with the garlic and chili over a low heat until the garlic just turns golden.",
                    "Toss the drained pasta in the oil with a splash of the cooking water and the parsley."]),
        dict(title="Black Bean Tacos", style="headings", numbered=True,
             note="A fresh salsa makes these. Warm the tortillas in a dry pan just before you fill them.",
             serves="Makes 8 tacos", time="Ready in 25 min",
             groups=[("For the beans", ["2 x 400 g cans black beans, drained", "1 tbsp olive oil", "1 tsp ground cumin", "1 tsp smoked paprika"]),
                     ("For the salsa", ["3 tomatoes, finely chopped", "1/2 red onion, finely chopped", "1 small bunch coriander, chopped", "1 lime, juiced"]),
                     ("To serve", ["8 small corn tortillas", "100 g feta, crumbled"])],
             steps=["Warm the oil in a pan, add the beans and spices and cook for 5 minutes, crushing some of the beans with a fork.",
                    "Mix all the salsa ingredients in a bowl and season with salt.",
                    "Fill the warm tortillas with the beans, salsa and feta."]),
        dict(title="Sheet-Pan Sausages and Peppers", style="plain", numbered=False,
             note="Everything goes on one tray and into the oven while you set the table.",
             serves="Serves 4", time="Cook 35 min",
             groups=[(None, ["8 pork sausages", "3 peppers, cut into strips", "2 red onions, cut into wedges", "2 tbsp olive oil", "1 tsp fennel seeds"])],
             steps=["Heat the oven to 220°C. Toss the peppers and onions with the oil and fennel seeds on a large tray and nestle the sausages among them.",
                    "Roast for 30 to 35 minutes, turning the sausages halfway, until they are browned and the vegetables are soft and sticky."]),
        dict(title="Salmon with Honey and Soy", style="need", numbered=True,
             note="Ten minutes under the grill. Serve with rice and something green.",
             serves="Serves 2", time="Ready in 20 min",
             groups=[(None, ["2 salmon fillets", "2 tbsp soy sauce", "1 tbsp honey", "1 tsp grated ginger", "1 tsp sesame seeds"])],
             steps=["Heat the grill to high and line a tray with foil.",
                    "Mix the soy sauce, honey and ginger, and brush most of it over the salmon.",
                    "Grill for 8 to 10 minutes, brushing with the rest halfway, then scatter with the sesame seeds."]),
        dict(title="Mushroom Risotto", style="headings", numbered=True, fill_before=28,
             note="Risotto asks for twenty minutes of your attention and pays you back. Keep the stock hot in a pan next to the rice.",
             serves="Serves 4", time="Prep 10 min · Cook 35 min",
             groups=[(None, ["1.2 litres vegetable stock", "2 tbsp olive oil", "40 g butter", "1 onion, finely chopped",
                             "300 g chestnut mushrooms, sliced", "2 garlic cloves, crushed", "300 g risotto rice",
                             "125 ml dry white wine", "50 g parmesan, grated"])],
             steps=["Keep the stock at a bare simmer in a small pan.",
                    "Heat the oil and half the butter in a wide pan and fry the mushrooms over a high heat until golden. Lift them out with a spoon.",
                    "Lower the heat, add the onion and cook for 5 minutes, then add the garlic and the rice and stir for 2 minutes, until the grains look glassy.",
                    "Pour in the wine and let it bubble away. Add the stock a ladle at a time, stirring and letting each ladle be absorbed before adding the next, for about 20 minutes.",
                    "When the rice is tender but still has a little bite, stir in the mushrooms, the rest of the butter and the parmesan. Cover and rest for 2 minutes before serving."]),
        dict(title="Chickpea Curry", style="caps", numbered=True,
             note="Mild enough for children; add a fresh chili if you like it hot.",
             serves="Serves 4", time="Ready in 30 min",
             groups=[(None, ["1 tbsp oil", "1 onion, chopped", "2 tbsp curry paste", "2 x 400 g cans chickpeas, drained",
                             "400 g can chopped tomatoes", "200 ml coconut milk", "100 g baby spinach"])],
             steps=["Fry the onion in the oil for 5 minutes, then stir in the curry paste for a minute.",
                    "Add the chickpeas, tomatoes and coconut milk and simmer for 15 minutes.",
                    "Stir in the spinach until it wilts, and serve with rice or flatbreads."]),
        dict(title="Beef and Broccoli Stir-Fry", style="headings", numbered=True,
             note=None, serves="Serves 3", time="Ready in 20 min",
             groups=[(None, ["300 g beef steak, thinly sliced", "1 head broccoli, in small florets", "2 tbsp soy sauce",
                             "1 tbsp oyster sauce", "1 tsp cornflour", "2 tbsp vegetable oil", "2 garlic cloves, sliced"])],
             steps=["Mix the soy sauce, oyster sauce and cornflour with 3 tbsp water.",
                    "Stir-fry the beef in half the oil over a very high heat for 2 minutes, then tip it onto a plate.",
                    "Stir-fry the broccoli and garlic in the rest of the oil for 3 minutes, return the beef, add the sauce and toss until glossy."]),
    ]),
    ("Sides and Salads", [
        dict(title="Greek Salad", style="plain", numbered=False,
             note="Only worth making when the tomatoes are good.",
             serves="Serves 4", time="Ready in 10 min",
             groups=[(None, ["4 ripe tomatoes, cut into chunks", "1 cucumber, thickly sliced", "1 small red onion, thinly sliced",
                             "100 g kalamata olives", "200 g feta", "3 tbsp extra virgin olive oil", "1 tsp dried oregano"])],
             steps=["Put the tomatoes, cucumber, onion and olives in a wide bowl and season with salt.",
                    "Lay the feta on top in one piece, drizzle with the oil and sprinkle with the oregano."]),
        dict(title="Garlic green beans", style="headings", numbered=False, share=True,
             note=None, serves="Serves 4", time="Ready in 10 min",
             groups=[(None, ["400 g green beans, trimmed", "1 tbsp butter", "2 garlic cloves, sliced"])],
             steps=["Boil the beans for 4 minutes and drain them well.",
                    "Melt the butter with the garlic, add the beans and toss for a minute."]),
        dict(title="Crispy Roast Potatoes", style="plain", numbered=True,
             note="The secret is shaking them in the pan so the edges rough up.",
             serves="Serves 6", time="Cook 1 hr 10 min",
             groups=[(None, ["1.5 kg floury potatoes, peeled", "5 tbsp sunflower oil", "1 tsp flaky salt"])],
             steps=["Heat the oven to 220°C with the oil in a roasting tin.",
                    "Cut the potatoes into large chunks and boil for 8 minutes. Drain, then shake them in the pan to rough up the edges.",
                    "Tip them carefully into the hot oil, turn to coat and roast for 50 to 60 minutes, turning twice, until deep golden.",
                    "Sprinkle with the salt and serve at once."]),
        dict(title="Cucumber Yogurt Salad", style="headings", numbered=True,
             note="Cool and quick, with anything spicy.",
             serves="Serves 4", time="Ready in 10 min",
             groups=[(None, ["2 cucumbers", "1 tsp salt"]),
                     ("For the dressing", ["250 g Greek yogurt", "1 garlic clove, grated", "2 tbsp chopped mint", "1 tbsp lemon juice"])],
             steps=["Halve the cucumbers, scoop out the seeds and slice. Toss with the salt and leave in a sieve for 10 minutes.",
                    "Mix the dressing, fold in the cucumber and chill until needed."]),
    ]),
    ("Baking", [
        dict(title="Banana Bread", style="headings", numbered=True,
             note="Use the blackest bananas you can find; they make the sweetest loaf.",
             serves="Makes 1 loaf", time="Prep 15 min · Bake 1 hr",
             groups=[(None, ["3 very ripe bananas", "75 g butter, melted", "150 g light brown sugar", "1 egg, beaten",
                             "1 tsp vanilla extract", "1 tsp baking soda", "225 g plain flour", "1 pinch salt"])],
             steps=["Heat the oven to 175°C and line a 900 g loaf tin with baking paper.",
                    "Mash the bananas in a bowl, then stir in the butter, sugar, egg and vanilla.",
                    "Sprinkle over the baking soda and salt, then mix in the flour until just combined.",
                    "Pour into the tin and bake for 55 to 60 minutes, until a skewer comes out clean. Cool in the tin for 10 minutes."]),
        dict(title="Oatmeal Cookies", style="plain", numbered=True,
             note="Chewy in the middle, crisp at the edge.",
             serves="Makes 24", time="Bake 12 min",
             groups=[(None, ["115 g soft butter", "150 g brown sugar", "1 egg", "120 g plain flour", "1/2 tsp baking soda",
                             "1 tsp cinnamon", "150 g rolled oats", "75 g raisins"])],
             steps=["Heat the oven to 180°C and line two trays.",
                    "Beat the butter and sugar until fluffy, then beat in the egg.",
                    "Stir in the flour, baking soda and cinnamon, then the oats and raisins.",
                    "Roll into walnut-sized balls, space them well apart and bake for 10 to 12 minutes."]),
        dict(title="Pão de Queijo", style="pt", numbered=True,
             note="O lanche mineiro de todas as tardes.",
             serves="Rende 30 unidades", time="Forno 25 min",
             groups=[(None, ["500 g de polvilho azedo", "250 ml de leite", "125 ml de óleo", "2 ovos", "200 g de queijo meia cura ralado", "1 colher de chá de sal"])],
             steps=["Ferva o leite com o óleo e o sal e escalde o polvilho, mexendo bem.",
                    "Deixe amornar, junte os ovos um a um e depois o queijo, sovando até a massa ficar lisa.",
                    "Faça bolinhas, coloque numa assadeira e asse a 200°C por 25 minutos."]),
    ]),
]

HEADINGS = {
    "headings": ("Ingredients", "Method"),
    "caps": ("INGREDIENTS", "METHOD"),
    "pt": ("Ingredientes", "Modo de preparo"),
    "need": ("You will need", "How to make it"),
    "plain": (None, None),
}


def wrap(text, indent=""):
    return textwrap.wrap(text, WRAP, subsequent_indent=indent) or [""]


def recipe_lines(r):
    """(text, bold) lines for one recipe."""
    out = [(r["title"], True)]
    if r.get("note"):
        out += [(l, False) for l in wrap(r["note"])]
    out.append((r["serves"], False))
    out.append((r["time"], False))
    ing, met = HEADINGS[r["style"]]
    if ing:
        out.append((ing, True))
    for group, items in r["groups"]:
        if group:
            out.append((group, True))
        out += [(i, False) for i in items]
    if met:
        out.append((met, True))
    for n, step in enumerate(r["steps"], 1):
        text = f"{n}. {step}" if r["numbered"] else step
        out += [(l, False) for l in wrap(text, "   " if r["numbered"] else "")]
    return out


def layout():
    """Pages, each a list of (text, bold) lines without the running header and the page number."""
    pages = [[("THE WEEKNIGHT KITCHEN", True), ("Twenty recipes for busy evenings", False), ("", False), ("A test book for Forkbook", False)]]
    contents = [("Contents", True)]
    pages.append(contents)  # filled once the page numbers are known
    places = []
    for chapter, recipes in RECIPES:
        pages.append([(chapter, True)] + [(l, False) for l in wrap(
            f"The recipes in this chapter are the ones we come back to every week. None of them needs more than an hour, "
            f"and most use what is already in the cupboard. Read each recipe through once before you start, and taste as you go: "
            f"salt and acid are what make plain food sing.")] + [("", False)] + [(l, False) for l in wrap(
            "A note on ovens: every oven runs differently, so treat the times as a guide and trust your eyes and nose.")])
        current = None
        for r in recipes:
            lines = recipe_lines(r)
            room = LINES_PER_PAGE - (len(current) if current is not None else LINES_PER_PAGE)
            if r.get("share") and current is not None and room >= len(lines) + 2:
                current += [("", False)] + lines
            else:
                current = list(lines)
                if r.get("fill_before"):
                    # A recipe that starts low on a page and runs onto the next.
                    pages.append([(l, False) for l in wrap("Leftovers keep for three days in a sealed box in the fridge. Cool them quickly and reheat until piping hot.")])
                    current = pages[-1]
                    current += [("", False)] * (r["fill_before"] - len(current)) + lines
                else:
                    pages.append(current)
            places.append((r["title"], len(pages)))
            while len(current) > LINES_PER_PAGE:
                rest = current[LINES_PER_PAGE:]
                del current[LINES_PER_PAGE:]
                current = rest
                pages.append(current)
    words = ["Basil, 12", "Beans, black, 14, 19", "Butter, 9, 11, 25, 27", "Chicken, 9, 13", "Chickpeas, 20", "Feta, 14, 23",
             "Garlic, 7, 9, 13, 15", "Lemon, 13, 28", "Lentils, red, 8", "Mushrooms, 18", "Potatoes, 11, 24", "Salmon, 17", "Tomatoes, 7, 23"]
    pages.append([("Index", True)] + [(w, False) for w in words])
    for title, page in places:
        contents.append((f"{title} {'.' * max(3, 60 - len(title))} {page}", False))
    return pages


def page_lines(number, lines, chapter):
    header = BOOK if number % 2 == 0 else chapter.upper()
    return [(header, False), ("", False)] + lines + [("", False), (str(number), False)]


def all_pages():
    pages = layout()
    chapter = BOOK
    named = []
    for i, lines in enumerate(pages, 1):
        for chap, _ in RECIPES:
            if lines and lines[0][0] == chap:
                chapter = chap
        named.append(page_lines(i, lines, chapter) if i > 2 else lines)
    return named


def pdf_escape(s):
    return s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


def write_pdf(path, pages):
    objects = []

    def add(body):
        objects.append(body)
        return len(objects)

    font = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    bold = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
    pages_id = len(objects) + 1
    objects.append(None)
    kids = []
    for lines in pages:
        ops = ["BT"]
        y = 800
        for text, is_bold in lines:
            if text:
                ops.append(f"/{'F2' if is_bold else 'F1'} {12 if is_bold else 10} Tf 1 0 0 1 50 {y} Tm ({pdf_escape(text)}) Tj")
            y -= 16
        ops.append("ET")
        stream = "\n".join(ops).encode("cp1252")
        content = add(b"<< /Length %d >>\nstream\n" % len(stream) + stream + b"\nendstream")
        kids.append(add(f"<< /Type /Page /Parent {pages_id} 0 R /MediaBox [0 0 595 842] /Contents {content} 0 R "
                        f"/Resources << /Font << /F1 {font} 0 R /F2 {bold} 0 R >> >> >>".encode()))
    objects[pages_id - 1] = f"<< /Type /Pages /Kids [{' '.join(f'{k} 0 R' for k in kids)}] /Count {len(kids)} >>".encode()
    catalog = add(f"<< /Type /Catalog /Pages {pages_id} 0 R >>".encode())
    out = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = []
    for i, body in enumerate(objects, 1):
        offsets.append(len(out))
        out += f"{i} 0 obj\n".encode() + body + b"\nendobj\n"
    xref = len(out)
    out += f"xref\n0 {len(objects) + 1}\n0000000000 65535 f \n".encode()
    out += b"".join(f"{o:010d} 00000 n \n".encode() for o in offsets)
    out += f"trailer\n<< /Size {len(objects) + 1} /Root {catalog} 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode()
    with open(path, "wb") as f:
        f.write(out)


def write_scanned(path, pages):
    """Pictures of pages, with no text layer, slightly tilted like a phone scan."""
    from PIL import Image, ImageDraw, ImageFont
    regular = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 30)
    heavy = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", 36)
    images = []
    for lines in pages:
        img = Image.new("L", (1654, 2339), 248)
        d = ImageDraw.Draw(img)
        y = 120
        for text, is_bold in lines:
            d.text((140, y), text, fill=30, font=heavy if is_bold else regular)
            y += 46
        images.append(img.rotate(0.6, fillcolor=248, expand=False).convert("RGB"))
    images[0].save(path, save_all=True, append_images=images[1:], resolution=200)


def main():
    pages = all_pages()
    write_pdf(os.path.join(HERE, "weeknight_kitchen.pdf"), pages)
    text_dir = os.path.join(ROOT, "core", "importer", "src", "test", "resources", "cookbook")
    os.makedirs(text_dir, exist_ok=True)
    with open(os.path.join(text_dir, "weeknight_kitchen.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\f".join("\n".join(t for t, _ in p if t) for p in pages) + "\n")
    with open(os.path.join(text_dir, "weeknight_kitchen_titles.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(r["title"] for _, rs in RECIPES for r in rs) + "\n")
    # Three pages from the soups chapter: the chapter opener and two recipes.
    write_scanned(os.path.join(HERE, "weeknight_kitchen_scanned.pdf"), pages[2:5])
    print(f"{len(pages)} pages, {sum(len(rs) for _, rs in RECIPES)} recipes")


if __name__ == "__main__":
    main()
