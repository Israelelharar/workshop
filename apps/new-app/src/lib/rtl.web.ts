/** Browser: the page itself is Hebrew, right to left. The layout wraps the app with dir="rtl" too. */
if (typeof document !== 'undefined') {
  document.documentElement.dir = 'rtl';
  document.documentElement.lang = 'he';
}
export const isRTL = true;
