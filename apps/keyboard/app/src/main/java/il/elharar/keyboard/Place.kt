package il.elharar.keyboard

import android.view.inputmethod.EditorInfo

/**
 * Where something was asked or half written, so that it never comes up in another chat or app. [field]: the app and its field;
 * [visit]: which time the app gave the keyboard a field (closing and opening the keyboard is still the same one); [text]: what was in the field.
 */
class Place(val field: String, val visit: Int, val text: String) {
    /** SURE: may be shown. MAYBE: the user is asked, without a word of what it is (all the chats of an app are one field, and look the same while empty). */
    enum class Same { NO, MAYBE, SURE }

    /** [now] = where the keyboard is; its text is null if the app doesn't answer. */
    fun same(field: String, visit: Int, now: () -> String?): Same {
        if (field != this.field) return Same.NO
        val t = now()
        return when {
            t != null && t == text && (visit == this.visit || t.isNotBlank()) -> Same.SURE
            visit == this.visit || t != null && t.isBlank() && text.isBlank() -> Same.MAYBE
            else -> Same.NO
        }
    }
    companion object { fun field(i: EditorInfo?) = "${i?.packageName}/${i?.fieldId}/${i?.inputType}" }
}
