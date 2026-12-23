/**
 * Force Hebrew right-to-left layout.
 *
 * - Real builds (APK / Play Store): the expo-localization plugin in app.json
 *   ("forcesRTL": true) makes the app RTL from the very first launch.
 * - The calls below are a second safety net for builds. On the first launch
 *   after they change the setting, RTL applies only after the app restarts.
 * - Expo Go: it ignores forceRTL from code. The layout there is RTL only if
 *   the phone language is Hebrew (or another RTL language). Check final RTL in an APK.
 *
 * This file must be imported FIRST in src/app/_layout.tsx.
 */
import { I18nManager } from 'react-native';

if (!I18nManager.isRTL) {
  I18nManager.allowRTL(true);
  I18nManager.forceRTL(true);
}

export const isRTL = I18nManager.isRTL;
