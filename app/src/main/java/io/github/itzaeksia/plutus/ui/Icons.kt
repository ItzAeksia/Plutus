package io.github.itzaeksia.plutus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.model.Category

/** Plutus's own line icons, drawn on a 24 by 24 grid. */
enum class Glyph(private val lines: String) {
    // Two coin stacks under a bar: the letter pi, for Plutus.
    HOME("M3.5 5.5H20.5 M5 9.5H10 M5 13H10 M5 16.5H10 M5 20H10 M14 9.5H19 M14 13H19 M14 16.5H19 M14 20H19"),
    LIST("M4 6.5H5 M9 6.5H20 M4 12H5 M9 12H20 M4 17.5H5 M9 17.5H20"),
    SETTINGS("M4 7H13 M19 7H20 M4 17H5 M11 17H20 M16 4.5A2.5 2.5 0 1 0 16 9.5A2.5 2.5 0 1 0 16 4.5Z M8 14.5A2.5 2.5 0 1 0 8 19.5A2.5 2.5 0 1 0 8 14.5Z"),
    PLUS("M12 5V19 M5 12H19"),
    BACK("M19 12H5 M11 6L5 12L11 18"),
    CLOSE("M6 6L18 18 M18 6L6 18"),
    CHECK("M5 12.5L10 17.5L19 7"),
    CHEVRON("M9 5.5L15.5 12L9 18.5"),
    PREVIOUS("M15 5.5L8.5 12L15 18.5"),
    LOCK("M5.5 10.5H18.5V20H5.5Z M8.5 10.5V7.5A3.5 3.5 0 0 1 15.5 7.5V10.5 M12 14V16.5"),
    DOWN("M5.5 9L12 15.5L18.5 9"),
    EDIT("M4.5 19.5L5.5 15.5L16 5A2.1 2.1 0 0 1 19 8L8.5 18.5Z M14 7L17 10"),
    PAUSE("M8.5 5.5V18.5 M15.5 5.5V18.5"),
    PLAY("M7.5 5L18.5 12L7.5 19Z"),
    STOP("M12 3.5A8.5 8.5 0 1 0 12 20.5A8.5 8.5 0 1 0 12 3.5Z M6 6L18 18"),
    ARCHIVE("M3.5 5H20.5V9H3.5Z M5 9V19.5H19V9 M10 13H14"),
    DELETE("M4.5 6.5H19.5 M9.5 6.5V4H14.5V6.5 M6.5 6.5L7.5 20H16.5L17.5 6.5 M10.5 10.5V16 M13.5 10.5V16"),
    CALENDAR("M4 6H20V20H4Z M4 10.5H20 M8.5 3.5V7.5 M15.5 3.5V7.5"),
    LINK("M10 14L20 4 M14 4H20V10 M18 14V20H4V6H10"),
    CARD("M3 6H21V18.5H3Z M3 10.5H21 M6.5 15H10"),
    NOTE("M5 4H19V15L14 20H5Z M14 20V15H19 M8.5 8.5H15.5 M8.5 12H12"),
    BELL("M6 16V11A6 6 0 0 1 18 11V16L19.5 18.5H4.5Z M10 21H14 M12 5V3.5"),
    ALARM("M12 6A7 7 0 1 0 12 20A7 7 0 1 0 12 6Z M12 9.5V13L14.5 14.8 M3.5 7L7 4 M20.5 7L17 4"),
    REPEAT("M4.5 11V10A3.5 3.5 0 0 1 8 6.5H19.5 M16.5 3.5L19.5 6.5L16.5 9.5 M19.5 13V14A3.5 3.5 0 0 1 16 17.5H4.5 M7.5 14.5L4.5 17.5L7.5 20.5"),

    HOUSING("M4 11L12 4L20 11 M6 9.5V20H18V9.5 M10 20V14H14V20"),
    COUNCIL("M4 9L12 4L20 9Z M6 9V17 M10 9V17 M14 9V17 M18 9V17 M4 20H20 M5 17H19"),
    ENERGY("M13 3L5.5 13.5H11.5L10.5 21L18.5 10H12.5Z"),
    WATER("M12 3.5C15 7.5 18 10.8 18 14.5A6 6 0 0 1 6 14.5C6 10.8 9 7.5 12 3.5Z M9.5 15A2.6 2.6 0 0 0 12 17.5"),
    INTERNET("M3.5 9.5A12 12 0 0 1 20.5 9.5 M6.5 13A8 8 0 0 1 17.5 13 M9.5 16.3A4 4 0 0 1 14.5 16.3 M12 19.8V20"),
    TV("M3.5 5.5H20.5V16.5H3.5Z M8.5 20H15.5 M10.5 8.8L14.5 11L10.5 13.2Z"),
    MUSIC("M9 17.5V6L19 4V15.5 M6.5 15A2.5 2.5 0 1 0 6.5 20A2.5 2.5 0 1 0 6.5 15Z M16.5 13A2.5 2.5 0 1 0 16.5 18A2.5 2.5 0 1 0 16.5 13Z"),
    GAMES("M8 7H16A5 5 0 0 1 21 12.5C21 16 20 18.5 18.2 18.5C16.5 18.5 16 16 14.5 16H9.5C8 16 7.5 18.5 5.8 18.5C4 18.5 3 16 3 12.5A5 5 0 0 1 8 7Z M8.5 10V13 M7 11.5H10 M15.5 11.5H16.5"),
    SOFTWARE("M7 18.5A4 4 0 0 1 6.5 10.6A5.5 5.5 0 0 1 17 9.5A4.5 4.5 0 0 1 17 18.5Z"),
    READING("M12 7C10 5.3 7 5 4 5.5V18.5C7 18 10 18.3 12 20C14 18.3 17 18 20 18.5V5.5C17 5 14 5.3 12 7Z M12 7V20"),
    SHOPPING("M5.5 8H18.5L19.5 20H4.5Z M8.5 10.5V7.5A3.5 3.5 0 0 1 15.5 7.5V10.5"),
    FITNESS("M3 10V14 M6 7.5V16.5 M6 12H18 M18 7.5V16.5 M21 10V14"),
    TRANSPORT("M4 12.5L6 6.5H18L20 12.5V17.5H4Z M4 12.5H20 M6.5 17.5V19.5 M17.5 17.5V19.5 M7.5 15H8 M16 15H16.5"),
    INSURANCE("M12 3.5L19.5 6V11.5C19.5 16 16.5 19 12 20.5C7.5 19 4.5 16 4.5 11.5V6Z M9 12L11.2 14.2L15.2 9.8"),
    LOANS("M12 3.5A8.5 8.5 0 1 0 12 20.5A8.5 8.5 0 1 0 12 3.5Z M9 16H15 M9 12.5H13 M10.5 16V10A2.2 2.2 0 0 1 14.7 9.2"),
    FAMILY("M12 13C9 13 6.5 15.3 6.5 17.7C6.5 19.5 8 20 9.5 19.5C11 19 13 19 14.5 19.5C16 20 17.5 19.5 17.5 17.7C17.5 15.3 15 13 12 13Z M5 11V11.5 M9 6.5V7.5 M15 6.5V7.5 M19 11V11.5"),
    CHARITY("M12 20C7 16 3.5 13 3.5 9A4.5 4.5 0 0 1 12 7A4.5 4.5 0 0 1 20.5 9C20.5 13 17 16 12 20Z"),
    BASKET("M3.5 10H20.5L18.5 19.5H5.5Z M8 10L11 4 M16 10L13 4 M9.5 13V16.5 M14.5 13V16.5"),
    MEAL("M7 3.5V20.5 M4.5 3.5V8A2.5 2.5 0 0 0 9.5 8V3.5 M17 20.5V3.5C14.5 5 13.5 8 13.5 12.5H17"),
    CLOTHES("M8.5 4L3.5 7L5.5 11L7.5 10V20H16.5V10L18.5 11L20.5 7L15.5 4A3.6 3.6 0 0 1 8.5 4Z"),
    PLANT("M12 20.5V11 M12 13C8 13 5.5 10.5 5.5 6.5C9.5 6.5 12 9 12 13Z M12 11C12 7.5 14.5 5 18.5 5C18.5 9 16 11 12 11Z M8 20.5H16"),
    TICKET("M3.5 7H20.5V10.5A1.8 1.8 0 0 0 20.5 14V17.5H3.5V14A1.8 1.8 0 0 0 3.5 10.5Z M14 7V8.5 M14 11.5V13 M14 16V17.5"),
    RECEIPT("M5.5 3.5L7.7 5L9.8 3.5L12 5L14.2 3.5L16.3 5L18.5 3.5V20.5L16.3 19L14.2 20.5L12 19L9.8 20.5L7.7 19L5.5 20.5Z M8.5 9H15.5 M8.5 12.5H15.5 M8.5 16H12"),
    CAMERA("M3.5 8H7.5L9.5 5H14.5L16.5 8H20.5V19H3.5Z M12 10A3.3 3.3 0 1 0 12 16.6A3.3 3.3 0 1 0 12 10Z"),
    PICTURE("M4 5H20V19H4Z M4 16L9 11L13 15L15.5 12.5L20 17 M15.5 8.5V8.6"),
    PIGGY("M4 12.5A6 5 0 0 1 10 7.5H14L17 5.5V8.8A5.5 5.5 0 0 1 18.8 11H20.5V15H18.5A6 6 0 0 1 16.5 16.8V19.5H14V17.8H10V19.5H7.5V17A5.6 5.6 0 0 1 4 12.5Z M15.3 11.3V11.4 M9.5 10.3H12.5"),
    OTHER("M12 3.5L14.5 9.5L20.5 12L14.5 14.5L12 20.5L9.5 14.5L3.5 12L9.5 9.5Z"),
    ;

    val image: ImageVector by lazy {
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = PathParser().parsePathString(lines).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
    }
}

val Category.glyph: Glyph
    get() = when (this) {
        Category.HOUSING -> Glyph.HOUSING
        Category.COUNCIL_TAX -> Glyph.COUNCIL
        Category.ENERGY -> Glyph.ENERGY
        Category.WATER -> Glyph.WATER
        Category.PHONE_INTERNET -> Glyph.INTERNET
        Category.TV -> Glyph.TV
        Category.MUSIC -> Glyph.MUSIC
        Category.GAMES -> Glyph.GAMES
        Category.SOFTWARE -> Glyph.SOFTWARE
        Category.READING -> Glyph.READING
        Category.SHOPPING -> Glyph.SHOPPING
        Category.FITNESS -> Glyph.FITNESS
        Category.TRANSPORT -> Glyph.TRANSPORT
        Category.INSURANCE -> Glyph.INSURANCE
        Category.LOANS -> Glyph.LOANS
        Category.PETS_FAMILY -> Glyph.FAMILY
        Category.CHARITY -> Glyph.CHARITY
        Category.GROCERIES -> Glyph.BASKET
        Category.EATING_OUT -> Glyph.MEAL
        Category.CLOTHES -> Glyph.CLOTHES
        Category.HOME -> Glyph.PLANT
        Category.FUN -> Glyph.TICKET
        Category.OTHER -> Glyph.OTHER
    }
