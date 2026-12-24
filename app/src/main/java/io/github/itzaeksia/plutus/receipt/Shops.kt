package io.github.itzaeksia.plutus.receipt

import io.github.itzaeksia.plutus.model.Category

/**
 * Big UK names, so a logo with a misread letter still gives the right shop, and what's usually bought there.
 * Everywhere else is worked out from the receipt.
 */
object Shops {
    private val byCategory = mapOf(
        Category.GROCERIES to "Aldi|Amazon Fresh|Asda|Co-op|Costco|Farmfoods|Iceland|Lidl|M&S|Marks & Spencer|Morrisons|Nisa|Ocado|Sainsbury's|Spar|Tesco|Waitrose",
        Category.EATING_OUT to "Burger King|Caffè Nero|Costa|Dishoom|Domino's|Five Guys|Greggs|KFC|McDonald's|Nando's|Pizza Express|Pizza Hut|Pret A Manger|Starbucks|Subway|Taco Bell|Wagamama|Wetherspoon",
        Category.CLOTHES to "Clarks|H&M|JD Sports|Matalan|New Look|Next|Primark|River Island|Sports Direct|Superdrug|Savers|The Perfume Shop|TK Maxx|Zara",
        Category.HOME to "B&M|B&Q|Bensons|Dunelm|Home Bargains|Homebase|IKEA|Screwfix|The Range|Toolstation|Wickes|Wilko|Poundland|Poundstretcher",
        Category.FITNESS to "Boots|Holland & Barrett",
        Category.TRANSPORT to "Halfords",
        Category.PETS_FAMILY to "Pets at Home|Smyths Toys",
        Category.FUN to "Decathlon|Waterstones|Card Factory",
        Category.SHOPPING to "Argos|Currys|Harrods|John Lewis|Ryman|Post Office|WHSmith",
    )
    private val categories: Map<String, Category> =
        byCategory.flatMap { (category, names) -> names.split('|').map { it to category } }.toMap()

    val names: List<String> = categories.keys.toList()

    fun category(shop: String): Category? = categories.entries.firstOrNull { it.key.equals(shop.trim(), ignoreCase = true) }?.value
}
