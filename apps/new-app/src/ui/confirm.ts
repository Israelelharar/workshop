import { Alert, Platform } from 'react-native';

/** Asks before anything that cannot be undone. */
export function confirm(title: string, text: string, yes: string): Promise<boolean> {
  if (Platform.OS === 'web') return Promise.resolve(window.confirm(`${title}\n\n${text}`));
  return new Promise((done) => Alert.alert(title, text, [
    { text: 'ביטול', style: 'cancel', onPress: () => done(false) },
    { text: yes, style: 'destructive', onPress: () => done(true) },
  ], { cancelable: true, onDismiss: () => done(false) }));
}
export function say(title: string, text: string) {
  if (Platform.OS === 'web') window.alert(`${title}\n\n${text}`);
  else Alert.alert(title, text, [{ text: 'הבנתי' }]);
}
