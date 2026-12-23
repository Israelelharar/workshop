import { Pressable, Text, View } from 'react-native';

/** Shown instead of a crash. Uses nothing from the app, because the app is what failed. */
export function ErrorBoundary({ error, retry }: { error: Error; retry: () => Promise<void> }) {
  console.error(error);
  return (
    <View role="alert" style={{ flex: 1, alignItems: 'center', justifyContent: 'center', gap: 16, padding: 24, backgroundColor: '#FFC72E' }}>
      <Text style={{ fontSize: 22, fontWeight: '700', color: '#17120E', textAlign: 'center' }}>משהו השתבש במסך הזה</Text>
      <Text style={{ fontSize: 17, color: '#4A390A', textAlign: 'center' }}>התרגולים השמורים לא נמחקו.</Text>
      <Pressable role="button" onPress={() => retry()} style={{ backgroundColor: '#17120E', minHeight: 50, paddingHorizontal: 28, justifyContent: 'center' }}>
        <Text style={{ color: '#FFC72E', fontSize: 17, fontWeight: '600' }}>לנסות שוב</Text>
      </Pressable>
    </View>
  );
}
