/** Browsers cannot wake up by themselves, so there are no reminders there and the setting is not shown. */
export const canRemind = false;
export const setReminder = async (_hour: number, _minute = 0) => false;
export const clearReminder = async () => {};
