/**
 * What the home screen widget shows. It says when the last practice was, not "today":
 * Android redraws a widget only when the app asks, so "today" would be wrong the next morning.
 */
export type WidgetData = { line: string };
/** Only Android has the widget, see home-widget.android.tsx. */
export function updateWidget(_: WidgetData) {}
