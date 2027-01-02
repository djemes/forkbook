package app.forkbook.core.domain.taste

/** Foods [FoodWords] knows and that are none of its kinds, so a recipe made of them isn't "not sure". English, then Portuguese. */
internal object PlainFoods {
    val WORDS: List<String> = words(
        """
        water, sparkling water, ice, salt, pepper, sugar, brown sugar, powdered sugar, oil, olive oil, vegetable oil, canola oil, avocado oil, coconut oil,
        sunflower oil, cooking spray, nonstick spray, shortening, vinegar, balsamic glaze, baking powder, baking soda, yeast, cornstarch, starch, arrowroot, cocoa, cocoa powder,
        cacao, vanilla, vanilla extract, extract, maple syrup, syrup, molasses, agave, stevia, sweetener, jam, jelly, marmalade, mustard, ketchup, hot sauce, sriracha, tabasco, salsa,
        tomato sauce, tomato paste, tomato puree, passata, marinara, marinara sauce, vegetable broth, vegetable stock, mushroom broth, applesauce, cranberry sauce,
        rice, brown rice, wild rice, quinoa, oat, rolled oat, oatmeal, polenta, cornmeal, grits, millet, barley, rye, tapioca, popcorn, corn, hominy, potato, sweet potato, yam, cassava,
        onion, red onion, shallot, garlic, leek, scallion, green onion, spring onion, chive, ginger, carrot, celery, celeriac, tomato, lettuce, romaine, spinach, kale, chard, collard green,
        cabbage, bok choy, brussels sprout, broccoli, broccolini, cauliflower, zucchini, courgette, cucumber, pickle, bell pepper, chili, chile, chilli, jalapeno, habanero, serrano, poblano,
        eggplant, aubergine, squash, butternut squash, pumpkin, beet, beetroot, radish, turnip, parsnip, rutabaga, fennel, artichoke, asparagus, arugula, rocket, watercress, endive, okra, pea, snow pea,
        snap pea, mushroom, seaweed, nori, kelp, sprout, salad, green, vegetable, herb, fruit, avocado, olive, caper, lemon, lime, orange, grapefruit, apple, pear, peach, nectarine, plum, prune, apricot,
        cherry, grape, raisin, currant, sultana, berry, strawberry, blueberry, raspberry, blackberry, cranberry, banana, plantain, mango, pineapple, papaya, kiwi, melon, watermelon, cantaloupe, fig, date,
        pomegranate, passion fruit, guava, rhubarb, acai, lychee, zest, juice, lemonade,
        basil, parsley, cilantro, coriander, mint, dill, rosemary, thyme, sage, tarragon, marjoram, oregano, bay leaf, bay leaves, cumin, paprika, turmeric, cinnamon, clove, cardamom, allspice, star anise, anise,
        fennel seed, mustard seed, celery seed, caraway, saffron, sumac, chili powder, chili flake, red pepper flake, cayenne, curry powder, curry, garam masala, italian seasoning, seasoning, spice, peppercorn, five spice,
        onion powder, garlic powder, lemongrass, galangal, curry leaf, curry leaves, horseradish, wasabi, tamarind, chipotle, adobo, liquid smoke, msg,
        sunflower seed, pumpkin seed, pepita, chia, chia seed, flax, flaxseed, flax seed, hemp seed, hemp heart, poppy seed, psyllium, nutritional yeast, xanthan gum, pectin,
        wine, red wine, white wine, beer, sherry, rum, brandy, vodka, whiskey, bourbon, tequila, liqueur, mirin, sake, port, coffee, espresso, tea, matcha, soda, cola, food coloring,
        parchment paper, foil, aluminum foil, skewer, toothpick, kitchen twine,
        agua, gelo, sal, pimenta, pimenta do reino, acucar, acucar mascavo, rapadura, oleo, azeite, azeite de dende, dende, vinagre, fermento, fermento em po, bicarbonato, maisena, amido, amido de milho, polvilho,
        polvilho doce, polvilho azedo, goma, goma de tapioca, cacau, cacau em po, baunilha, essencia, essencia de baunilha, melado, adocante, geleia, mostarda, molho de tomate, molho de pimenta, extrato de tomate,
        polpa de tomate, tomate pelado, caldo de legumes, caldo de vegetais, vinagrete,
        arroz, arroz integral, aveia, flocos de aveia, fuba, quinoa, cevada, centeio, milho, milho verde, canjica, batata, batata doce, batata palha, mandioca, aipim, macaxeira, mandioquinha, batata baroa, inhame, cara,
        cebola, cebola roxa, alho, alho poro, cebolinha, gengibre, cenoura, aipo, salsao, tomate, alface, espinafre, couve, couve flor, repolho, acelga, brocolis, abobrinha, pepino, picles, pimentao, pimenta dedo de moca,
        pimenta malagueta, berinjela, abobora, moranga, beterraba, rabanete, nabo, aspargo, alcachofra, rucula, agriao, chuchu, quiabo, jilo, maxixe, vagem, ervilha, cogumelo, champignon, shiitake, shimeji, palmito, alga,
        verdura, legume, folha, fruta, abacate, azeitona, alcaparra, limao, laranja, tangerina, maca, pera, pessego, ameixa, damasco, cereja, uva, uva passa, passas, morango, mirtilo, framboesa, amora, banana, banana da terra,
        manga, abacaxi, mamao, kiwi, melao, melancia, figo, tamara, roma, maracuja, goiaba, goiabada, caju, acerola, jabuticaba, raspas, suco,
        manjericao, salsa, salsinha, cheiro verde, coentro, hortela, endro, alecrim, tomilho, salvia, estragao, manjerona, louro, folha de louro, cominho, paprica, curcuma, acafrao, acafrao da terra, canela, cravo, cravo da india,
        cardamomo, pimenta siria, anis, erva doce, colorau, urucum, tempero, especiaria, tempero baiano, lemon pepper, ervas, ervas finas, raiz forte, tamarindo, fumaca liquida,
        semente de girassol, semente de abobora, chia, linhaca, semente, levedura nutricional,
        vinho, vinho branco, vinho tinto, cerveja, cachaca, conhaque, rum, licor, cafe, cha, refrigerante, corante, papel manteiga, papel aluminio, palito
        """,
    )

    private fun words(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}
