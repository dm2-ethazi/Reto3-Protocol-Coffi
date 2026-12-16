package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.ui.i18n.AppLanguages
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer.GenderKey
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer.PatronusKey
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer.RoleKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CharacterFieldLocalizerTest {

    @Test fun supportsAllTwelveLanguagesAndNormalizesLocales() {
        assertEquals(12, AppLanguages.all.size)
        listOf("es", "en", "eu", "ca", "gl", "fr", "de", "it", "pt", "ja", "ru", "zh").forEach { tag ->
            assertEquals(tag, AppLanguages.normalize(tag))
            assertEquals(tag, AppLanguages.normalize("${tag.uppercase()}-XX"))
        }
        assertEquals("es", AppLanguages.normalize("ko"))
        assertEquals("es", AppLanguages.normalize(null))
        assertEquals("日本語", AppLanguages.byTag("ja").nativeName)
        assertEquals("Euskara", AppLanguages.byTag("eu").nativeName)
    }

    @Test fun mapsRolesAccordingToJavaAppRules() {
        assertEquals(RoleKey.STAFF, CharacterFieldLocalizer.roleKey("profesorado"))
        assertEquals(RoleKey.STAFF, CharacterFieldLocalizer.roleKey("Staff"))
        assertEquals(RoleKey.STUDENT, CharacterFieldLocalizer.roleKey("alumnado"))
        assertEquals(RoleKey.STUDENT, CharacterFieldLocalizer.roleKey("student"))
        assertEquals(RoleKey.OTHER, CharacterFieldLocalizer.roleKey("otros"))
        assertEquals(RoleKey.OTHER, CharacterFieldLocalizer.roleKey("resto"))
        assertNull(CharacterFieldLocalizer.roleKey("Auror"))
    }

    @Test fun mapsBinaryGendersAndLeavesUnknownUnchanged() {
        listOf("male", "Man", "boy", "hombre").forEach {
            assertEquals(GenderKey.MALE, CharacterFieldLocalizer.genderKey(it))
        }
        listOf("female", "Woman", "girl", "mujer").forEach {
            assertEquals(GenderKey.FEMALE, CharacterFieldLocalizer.genderKey(it))
        }
        assertNull(CharacterFieldLocalizer.genderKey("Male (most likely)"))
        assertNull(CharacterFieldLocalizer.genderKey("Unknown"))
    }

    @Test fun mapsAllTwelveKnownPatronusAndLeavesUnknownUnchanged() {
        val pairs = listOf(
            "stag" to PatronusKey.STAG,
            "Ciervo" to PatronusKey.STAG,
            "doe" to PatronusKey.DOE,
            "cierva" to PatronusKey.DOE,
            "otter" to PatronusKey.OTTER,
            "nutria" to PatronusKey.OTTER,
            "terrier" to PatronusKey.TERRIER,
            "phoenix" to PatronusKey.PHOENIX,
            "Fénix" to PatronusKey.PHOENIX,
            "cat" to PatronusKey.CAT,
            "gato" to PatronusKey.CAT,
            "wolf" to PatronusKey.WOLF,
            "lobo" to PatronusKey.WOLF,
            "dog" to PatronusKey.DOG,
            "perro" to PatronusKey.DOG,
            "hare" to PatronusKey.HARE,
            "liebre" to PatronusKey.HARE,
            "swan" to PatronusKey.SWAN,
            "cisne" to PatronusKey.SWAN,
            "lynx" to PatronusKey.LYNX,
            "lince" to PatronusKey.LYNX,
            "boar" to PatronusKey.BOAR,
            "jabalí" to PatronusKey.BOAR
        )
        pairs.forEach { (raw, expected) ->
            assertEquals(raw, expected, CharacterFieldLocalizer.patronusKey(raw))
        }
        assertNull(CharacterFieldLocalizer.patronusKey("Dragon"))
    }
}
