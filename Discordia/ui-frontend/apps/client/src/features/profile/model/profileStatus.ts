import type {UserProfile} from '@discordia/contracts';
import {colors} from '@discordia/design-system';

export const defaultStatusOption = {
  label: 'En línea',
  state: 'online' as const,
  color: colors.success,
};

export const statusOptions: readonly {
  label: string;
  state: UserProfile['state'];
  color: string;
}[] = [
  defaultStatusOption,
  {label: 'Ausente', state: 'idle', color: colors.warning},
  {label: 'No molestar', state: 'do-not-disturb', color: colors.danger},
  {label: 'Invisible', state: 'hidden', color: colors.pending},
];

export function statusOptionForState(state: UserProfile['state'] | undefined) {
  return (
    statusOptions.find(option => option.state === state) ?? defaultStatusOption
  );
}
