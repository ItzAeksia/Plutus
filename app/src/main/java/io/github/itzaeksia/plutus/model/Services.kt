package io.github.itzaeksia.plutus.model

/** Common UK names to pick from while typing. Names only: prices would be out of date within months. */
data class Service(val name: String, val category: Category, val kind: Kind = Kind.SUBSCRIPTION)

object Services {
    private fun group(category: Category, kind: Kind, names: String) =
        names.split('|').map { Service(it, category, kind) }

    val all: List<Service> = listOf(
        group(Category.HOUSING, Kind.BILL, "Rent|Mortgage|Service charge|Ground rent"),
        group(Category.COUNCIL_TAX, Kind.BILL, "Council tax"),
        group(Category.ENERGY, Kind.BILL, "British Gas|E.ON Next|EDF Energy|Octopus Energy|OVO Energy|ScottishPower|So Energy|Utilita|Utility Warehouse"),
        group(Category.WATER, Kind.BILL, "Affinity Water|Anglian Water|Northern Ireland Water|Northumbrian Water|Severn Trent|South East Water|South West Water|Southern Water|Thames Water|United Utilities|Welsh Water|Wessex Water|Yorkshire Water"),
        group(Category.PHONE_INTERNET, Kind.BILL, "BT|Community Fibre|EE|giffgaff|Hyperoptic|iD Mobile|Lebara|Lyca Mobile|O2|Plusnet|Sky Broadband|Smarty|TalkTalk|Tesco Mobile|Three|Virgin Media|Vodafone|VOXI|Zen Internet"),
        group(Category.TV, Kind.BILL, "TV Licence"),
        group(Category.TV, Kind.SUBSCRIPTION, "Apple TV|Crunchyroll|Discovery+|Disney+|ITVX Premium|MUBI|Netflix|NOW|Paramount+|Sky TV|YouTube Premium"),
        group(Category.MUSIC, Kind.SUBSCRIPTION, "Amazon Music|Apple Music|Audible|Deezer|SoundCloud Go|Spotify|TIDAL|YouTube Music"),
        group(Category.GAMES, Kind.SUBSCRIPTION, "Apple Arcade|Discord Nitro|EA Play|GeForce NOW|Google Play Pass|Humble Choice|Nintendo Switch Online|PlayStation Plus|Ubisoft+|Xbox Game Pass"),
        group(Category.SOFTWARE, Kind.SUBSCRIPTION, "1Password|Adobe Creative Cloud|Bitwarden|Canva|ChatGPT|Cursor|Dropbox|Gemini|GitHub|Google One|Grok|iCloud+|Microsoft 365|NordVPN|Notion|Proton|Surfshark"),
        group(Category.READING, Kind.SUBSCRIPTION, "Financial Times|Kindle Unlimited|Medium|Readly|Substack|The Economist|The Guardian|The Telegraph|The Times"),
        group(Category.SHOPPING, Kind.SUBSCRIPTION, "Amazon Prime|Deliveroo Plus|Gousto|HelloFresh|Just Eat+|Ocado|Tesco Clubcard Plus|Uber One"),
        group(Category.FITNESS, Kind.SUBSCRIPTION, "Anytime Fitness|Better Gym|David Lloyd|Denplan|Fitbit Premium|Headspace|JD Gyms|MyFitnessPal|Nuffield Health|Peloton|PureGym|Strava|The Gym Group"),
        group(Category.TRANSPORT, Kind.BILL, "Car finance|Parking permit|Vehicle tax"),
        group(Category.TRANSPORT, Kind.SUBSCRIPTION, "AA breakdown cover|Bus pass|Green Flag|RAC breakdown cover|Railcard|Santander Cycles|Season ticket"),
        group(Category.INSURANCE, Kind.BILL, "Car insurance|Home insurance|Life insurance|Phone insurance|Travel insurance"),
        group(Category.LOANS, Kind.BILL, "Credit card|Klarna|PayPal Credit|Personal loan|Student loan"),
        group(Category.PETS_FAMILY, Kind.BILL, "Childcare|Nursery|Pet insurance|School dinners|Vet plan"),
        group(Category.CHARITY, Kind.BILL, "Charity donation"),
    ).flatten()

    /** Names starting with what's typed, then names with a later word that does. Nothing once it's typed in full. */
    fun suggest(typed: String, limit: Int = 4): List<Service> {
        val text = typed.trim()
        if (text.isEmpty() || all.any { it.name.equals(text, ignoreCase = true) }) return emptyList()
        val (first, rest) = all.partition { it.name.startsWith(text, ignoreCase = true) }
        return (first + rest.filter { it.name.contains(" $text", ignoreCase = true) }).take(limit)
    }
}
