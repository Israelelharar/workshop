#!/usr/bin/env bash
# First on-device check for "מקלדת שלי". Needs adb + USB debugging.
set -e
APK="${1:-app/build/outputs/apk/release/app-release.apk}"
adb install -r "$APK" || { echo "If install fails with a signature error: adb uninstall il.elharar.keyboard  (deletes learned words)"; exit 1; }
adb shell ime enable il.elharar.keyboard/.MyKeyboardService
adb shell ime set il.elharar.keyboard/.MyKeyboardService
adb shell am start -n il.elharar.keyboard/.SettingsActivity
cat <<'TXT'
Manual checklist (write down: app, what you did, expected, what happened):
 1. Hebrew order with system language Hebrew: top row starts ק ר א on the LEFT.
 2. Fast two-thumb typing in WhatsApp: no missing letters.
 3. Suggestions: type "תוד" -> "תודה" in the middle; tap it.
 4. Autocorrect: "דלום" + space -> "שלום"; backspace -> "דלום".
 5. Drag on space bar moves cursor in Hebrew text in the expected direction.
 6. Glide: slide ש-ל-ו-ם.
 7. Emoji panel + search "לב".
 8. Mic: disclosure, permission from settings, red chip, result inserted.
 9. Password field: no suggestions, toolbar tools say "disabled".
10. Rashi theme + "send as image" in WhatsApp.
TXT
