import { Column, Text } from '@expo/ui/jetpack-compose';
import { background, cornerRadius, fillMaxSize, openURL, paddingAll } from '@expo/ui/jetpack-compose/modifiers';
import { createWidget } from 'expo-widgets';

import type { WidgetData } from './home-widget';

/** Runs outside the app: only what is written inside this function exists there. */
const Practice = (props: WidgetData, env: { colorScheme?: 'light' | 'dark' }) => {
  'widget';
  const dark = env.colorScheme === 'dark';
  return (
    <Column verticalArrangement="center" horizontalAlignment="start" modifiers={[fillMaxSize(), background(dark ? '#17120E' : '#FFC72E'), cornerRadius(4), paddingAll(16), openURL('kolmefutach://')]}>
      <Text color={dark ? '#FFC72E' : '#17120E'} style={{ fontSize: 17, fontWeight: 'bold' }}>קול מפותח</Text>
      <Text color={dark ? '#D8C79B' : '#4A390A'} style={{ fontSize: 14 }}>{props.line}</Text>
      <Text color={dark ? '#FFFDF5' : '#17120E'} style={{ fontSize: 15, fontWeight: 'bold' }}>לאימון של היום</Text>
    </Column>
  );
};
const widget = createWidget('PracticeWidget', Practice, { line: 'עוד לא תרגלת' });

export function updateWidget(data: WidgetData) { widget.updateSnapshot(data); }
