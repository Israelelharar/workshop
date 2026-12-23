/** One daily reminder, made on the phone itself. No server, no push. */
/* eslint-disable import/namespace -- the lint plugin does not see this package's enums, TypeScript does */
import * as Notifications from 'expo-notifications';

const CHANNEL = 'daily';
export const canRemind = true;

Notifications.setNotificationHandler({ handleNotification: async () => ({ shouldPlaySound: false, shouldSetBadge: false, shouldShowBanner: true, shouldShowList: true }) });

/** Returns false when notifications are blocked. */
export async function setReminder(hour: number, minute = 0): Promise<boolean> {
  await Notifications.setNotificationChannelAsync(CHANNEL, { name: 'תזכורת לתרגול', importance: Notifications.AndroidImportance.DEFAULT });
  const p = await Notifications.requestPermissionsAsync();
  if (!p.granted) return false;
  await Notifications.cancelAllScheduledNotificationsAsync();
  await Notifications.scheduleNotificationAsync({
    content: { title: 'זמן לשיר', body: 'האימון של היום מחכה. שלושה תרגילים קצרים.', data: { url: '/' } },
    trigger: { type: Notifications.SchedulableTriggerInputTypes.DAILY, hour, minute, channelId: CHANNEL },
  });
  return true;
}
export const clearReminder = () => Notifications.cancelAllScheduledNotificationsAsync();
