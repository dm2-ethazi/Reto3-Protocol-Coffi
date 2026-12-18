package com.protocolcoffi.anuario.ui.i18n

import android.content.Context
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Varita
import java.text.Normalizer
import java.util.Locale

/**
 * Traduce los campos dinámicos del personaje siguiendo exactamente las reglas de la app Java:
 * - Rol: profesorado, alumnado, otros/resto se traducen; desconocidos se dejan tal cual.
 * - Género: male/man/boy y female/woman/girl se traducen; otros valores se dejan tal cual.
 * - Patronus: los 12 conocidos se traducen; otros valores se dejan tal cual.
 * - Varita: se traducen las etiquetas (Madera, Núcleo, Longitud); valores y «cm» se dejan tal cual.
 */
object CharacterFieldLocalizer {

    /** Roles con traducción. */
    internal enum class RoleKey { STAFF, STUDENT, OTHER }
    /** Géneros con traducción. */
    internal enum class GenderKey { MALE, FEMALE }
    /** Patronus con traducción. */
    internal enum class PatronusKey {
        STAG, DOE, OTTER, TERRIER, PHOENIX, CAT, WOLF, DOG, HARE, SWAN, LYNX, BOAR
    }

    /** Reconoce el rol que llega de la API. */
    internal fun roleKey(raw: String?): RoleKey? = when (normalizeToken(raw)) {
        "profesorado", "profesor", "profesora", "staff", "teacher", "faculty" -> RoleKey.STAFF
        "alumnado", "alumno", "alumna", "estudiante", "student" -> RoleKey.STUDENT
        "otros", "otro", "resto", "other", "others" -> RoleKey.OTHER
        else -> null
    }

    /** Reconoce el género que llega de la API. */
    internal fun genderKey(raw: String?): GenderKey? = when (normalizeToken(raw)) {
        "male", "man", "boy", "hombre", "masculino" -> GenderKey.MALE
        "female", "woman", "girl", "mujer", "femenino" -> GenderKey.FEMALE
        else -> null
    }

    /** Reconoce el patronus que llega de la API. */
    internal fun patronusKey(raw: String?): PatronusKey? = when (normalizeToken(raw)) {
        "stag", "ciervo" -> PatronusKey.STAG
        "doe", "cierva" -> PatronusKey.DOE
        "otter", "nutria" -> PatronusKey.OTTER
        "terrier", "jack russell terrier" -> PatronusKey.TERRIER
        "phoenix", "fenix" -> PatronusKey.PHOENIX
        "cat", "gato", "gata" -> PatronusKey.CAT
        "wolf", "lobo", "loba" -> PatronusKey.WOLF
        "dog", "perro", "perra" -> PatronusKey.DOG
        "hare", "liebre" -> PatronusKey.HARE
        "swan", "cisne" -> PatronusKey.SWAN
        "lynx", "lince" -> PatronusKey.LYNX
        "boar", "jabali" -> PatronusKey.BOAR
        else -> null
    }

    /** Traduce los roles reconocidos (`profesorado`, `alumnado`, `otros`) manteniendo el resto igual. */
    fun localizeRole(context: Context, raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (roleKey(trimmed)) {
            RoleKey.STAFF -> context.getString(R.string.role_staff)
            RoleKey.STUDENT -> context.getString(R.string.role_student)
            RoleKey.OTHER -> context.getString(R.string.role_other)
            null -> trimmed
        }
    }

    /** Traduce los valores de género reconocidos manteniendo otros valores sin alterar. */
    fun localizeGender(context: Context, raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (genderKey(trimmed)) {
            GenderKey.MALE -> context.getString(R.string.gender_male)
            GenderKey.FEMALE -> context.getString(R.string.gender_female)
            null -> trimmed
        }
    }

    /** Traduce los 12 patronus conocidos manteniendo el texto original en otros casos. */
    fun localizePatronus(context: Context, raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (patronusKey(trimmed)) {
            PatronusKey.STAG -> context.getString(R.string.patronus_stag)
            PatronusKey.DOE -> context.getString(R.string.patronus_doe)
            PatronusKey.OTTER -> context.getString(R.string.patronus_otter)
            PatronusKey.TERRIER -> context.getString(R.string.patronus_terrier)
            PatronusKey.PHOENIX -> context.getString(R.string.patronus_phoenix)
            PatronusKey.CAT -> context.getString(R.string.patronus_cat)
            PatronusKey.WOLF -> context.getString(R.string.patronus_wolf)
            PatronusKey.DOG -> context.getString(R.string.patronus_dog)
            PatronusKey.HARE -> context.getString(R.string.patronus_hare)
            PatronusKey.SWAN -> context.getString(R.string.patronus_swan)
            PatronusKey.LYNX -> context.getString(R.string.patronus_lynx)
            PatronusKey.BOAR -> context.getString(R.string.patronus_boar)
            null -> trimmed
        }
    }

    /** Formatea la varita traduciendo las etiquetas de madera, núcleo y longitud. */
    fun formatWand(context: Context, varita: Varita?): String? {
        if (varita == null) return null
        val parts = buildList {
            varita.madera?.takeIf { it.isNotBlank() }?.let {
                add("${context.getString(R.string.wand_wood_label)}: $it")
            }
            varita.nucleo?.takeIf { it.isNotBlank() }?.let {
                add("${context.getString(R.string.wand_core_label)}: $it")
            }
            varita.longitudCm?.let {
                val formatted = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                add("${context.getString(R.string.wand_length_label)}: $formatted cm")
            }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** Quita tildes, mayúsculas y espacios de los extremos para comparar valores. */
    private fun normalizeToken(raw: String?): String {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
    }
}
